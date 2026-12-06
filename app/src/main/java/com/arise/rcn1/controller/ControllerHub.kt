package com.arise.rcn1.controller

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import androidx.core.content.ContextCompat
import com.arise.rcn1.duml.DumlFrame
import com.arise.rcn1.duml.DumlParser
import com.arise.rcn1.mapping.AxisId
import com.arise.rcn1.mapping.InputFrame
import com.arise.rcn1.mapping.MappingEngine
import com.arise.rcn1.mapping.ProfileStore
import com.arise.rcn1.rc.RcN1Protocol
import com.arise.rcn1.service.ControllerService
import com.arise.rcn1.usb.AccessoryTransport
import com.arise.rcn1.usb.CdcTransport
import com.arise.rcn1.usb.DjiUsb
import com.arise.rcn1.usb.RcTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

enum class LinkStatus(val label: String) {
    NO_DEVICE("No controller"),
    DEVICE_FOUND("Controller detected"),
    AWAITING_PERMISSION("Waiting for USB permission"),
    PERMISSION_DENIED("USB permission denied"),
    PROBING("Handshaking"),
    CONNECTED("Connected"),
    STALLED("No response"),
    ERROR("Error"),
}

data class LinkInfo(
    val status: LinkStatus = LinkStatus.NO_DEVICE,
    val message: String = "Plug the RC-N1 into the phone and turn it on.",
    val device: String? = null,
    val transport: String? = null,
    val interfaces: List<String> = emptyList(),
    val sender: Int? = null,
)

data class LinkStats(
    val channelHz: Float = 0f,
    val stateHz: Float = 0f,
    val rttLastMs: Float = 0f,
    val rttAvgMs: Float = 0f,
    val rttMaxMs: Float = 0f,
    val processUs: Float = 0f,
    val framesOk: Long = 0,
    val crcErrors: Long = 0,
    val timeouts: Long = 0,
    val otherFrames: Long = 0,
)

fun interface FrameSink { fun onFrame(f: InputFrame) }

/**
 * Owns the USB link to the RC-N1: discovery, permission, handshake, the polling loop,
 * decoding, mapping, and fan-out of mapped frames to the outputs.
 */
class ControllerHub(private val ctx: Context, val store: ProfileStore) {
    private val usb = ctx.getSystemService(Context.USB_SERVICE) as UsbManager

    private val _link = MutableStateFlow(LinkInfo())
    val link: StateFlow<LinkInfo> = _link
    private val _frame = MutableStateFlow<InputFrame?>(null)
    val frame: StateFlow<InputFrame?> = _frame
    private val _stats = MutableStateFlow(LinkStats())
    val stats: StateFlow<LinkStats> = _stats
    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log
    private val _packets = MutableStateFlow<List<String>>(emptyList())
    val packets: StateFlow<List<String>> = _packets
    /** Latest reply payload per command id – used by the button-learning screen. */
    private val _payloads = MutableStateFlow<Map<Int, ByteArray>>(emptyMap())
    val payloads: StateFlow<Map<Int, ByteArray>> = _payloads

    val sinks = CopyOnWriteArrayList<FrameSink>()

    @Volatile private var worker: LinkWorker? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Called on the main thread when a link thread ends by itself (error, unplug, timeout). */
    private fun onWorkerExit(w: LinkWorker, unexpected: Boolean) {
        if (worker !== w) return
        worker = null
        ControllerService.stop(ctx)
        _frame.value = null
        val d = w.device
        if (unexpected && d != null && store.hardware.value.autoReconnect) {
            log("Link lost — reconnecting in 2 s")
            main.postDelayed({
                if (worker == null && usb.deviceList.values.any { it.deviceName == d.deviceName }) connect(d)
                else if (worker == null) rescan()
            }, 2000)
        }
    }
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun log(msg: String) {
        Log.i(TAG, msg)
        _log.value = (_log.value + "${timeFmt.format(Date())}  $msg").takeLast(300)
    }

    // ------------------------------------------------------------------ discovery

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> deviceOf(i)?.let { onAttached(it) }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> deviceOf(i)?.let { onDetached(it) }
                UsbManager.ACTION_USB_ACCESSORY_DETACHED -> {
                    log("USB accessory detached")
                    if (worker?.isAccessory == true) stopWorker(LinkInfo(message = "Accessory link closed."))
                }
                ACTION_PERMISSION -> {
                    val granted = i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val d = deviceOf(i)
                    val a = accessoryOf(i)
                    log("USB permission ${if (granted) "granted" else "denied"}")
                    if (!granted) {
                        _link.value = _link.value.copy(status = LinkStatus.PERMISSION_DENIED,
                            message = "Permission denied. Tap Connect to ask again.")
                    } else if (d != null) connect(d) else if (a != null) connectAccessory(a)
                }
            }
        }
    }

    fun start() {
        val f = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
            addAction(ACTION_PERMISSION)
        }
        ContextCompat.registerReceiver(ctx, usbReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        rescan(autoConnect = store.hardware.value.autoReconnect)
    }

    fun devices(): List<UsbDevice> = usb.deviceList.values.sortedByDescending { DjiUsb.isDji(it) }
    fun accessories(): List<UsbAccessory> = usb.accessoryList?.toList() ?: emptyList()

    fun rescan(autoConnect: Boolean = false) {
        if (worker != null) return
        val dji = devices().firstOrNull { DjiUsb.isDji(it) }
        val acc = accessories().firstOrNull()
        when {
            dji != null -> {
                _link.value = LinkInfo(LinkStatus.DEVICE_FOUND, "DJI USB device found.", DjiUsb.describe(dji),
                    interfaces = DjiUsb.interfaceDump(dji))
                if (autoConnect) connect(dji)
            }
            acc != null -> {
                _link.value = LinkInfo(LinkStatus.DEVICE_FOUND, "USB accessory: ${acc.manufacturer} ${acc.model}",
                    "${acc.manufacturer} ${acc.model}")
                if (autoConnect && DjiUsb.isDji(acc)) connectAccessory(acc)
            }
            devices().isNotEmpty() -> _link.value = LinkInfo(LinkStatus.NO_DEVICE,
                "USB devices present, none identified as DJI. You can still probe one from the list.")
            else -> _link.value = LinkInfo()
        }
    }

    private fun onAttached(d: UsbDevice) {
        log("Attached: ${DjiUsb.describe(d)}")
        if (worker == null) {
            if (DjiUsb.isDji(d) && store.hardware.value.autoReconnect) connect(d) else rescan()
        }
    }

    private fun onDetached(d: UsbDevice) {
        log("Detached: ${DjiUsb.describe(d)}")
        val w = worker
        if (w != null && w.deviceName == d.deviceName) stopWorker(LinkInfo(message = "Controller unplugged."))
        else if (w == null) rescan()
    }

    // ------------------------------------------------------------------ connect

    fun connect(d: UsbDevice) {
        if (!usb.hasPermission(d)) {
            _link.value = _link.value.copy(status = LinkStatus.AWAITING_PERMISSION,
                message = "Allow access in the system dialog.", device = DjiUsb.describe(d))
            log("Requesting USB permission for ${DjiUsb.describe(d)}")
            usb.requestPermission(d, permissionIntent())
            return
        }
        val cur = worker
        if (cur != null && cur.deviceName == d.deviceName && cur.running) return // already on it
        stopWorker(null)
        ControllerService.start(ctx)
        worker = LinkWorker(device = d).also { it.start() }
    }

    fun connectAccessory(a: UsbAccessory) {
        if (!usb.hasPermission(a)) {
            _link.value = _link.value.copy(status = LinkStatus.AWAITING_PERMISSION, message = "Allow accessory access.")
            usb.requestPermission(a, permissionIntent())
            return
        }
        val cur = worker
        if (cur != null && cur.isAccessory && cur.running) return
        stopWorker(null)
        ControllerService.start(ctx)
        worker = LinkWorker(accessory = a).also { it.start() }
    }

    fun disconnect() {
        stopWorker(LinkInfo(LinkStatus.NO_DEVICE, "Disconnected."))
        rescan()
    }

    private fun stopWorker(next: LinkInfo?) {
        val w = worker ?: run { if (next != null) _link.value = next; return }
        worker = null
        w.shutdown()
        _frame.value = null
        if (next != null) _link.value = next
        ControllerService.stop(ctx)
    }

    @SuppressLint("MutableImplicitPendingIntent")
    private fun permissionIntent(): PendingIntent {
        val i = Intent(ACTION_PERMISSION).setPackage(ctx.packageName)
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(ctx, 0, i, flags or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    @Suppress("DEPRECATION")
    private fun deviceOf(i: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        else i.getParcelableExtra(UsbManager.EXTRA_DEVICE)

    @Suppress("DEPRECATION")
    private fun accessoryOf(i: Intent): UsbAccessory? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
        else i.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)

    fun onForegroundApp(pkg: String) {
        val hw = store.hardware.value
        if (!hw.autoSwitchByApp || pkg == ctx.packageName) return
        val p = store.profiles.value.firstOrNull { it.packageName == pkg } ?: return
        if (p.id != hw.activeProfileId) {
            store.setActive(p.id)
            log("Auto-switched to profile \"${p.name}\" for $pkg")
        }
    }

    /** Android's view of input devices: proves whether anything is a real gamepad to other apps. */
    fun androidGamepads(): List<String> {
        val im = ctx.getSystemService(Context.INPUT_SERVICE) as InputManager
        return im.inputDeviceIds.toList().mapNotNull { id ->
            val dev = im.getInputDevice(id) ?: return@mapNotNull null
            val s = dev.sources
            val pad = s and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
                s and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
            if (!pad) null else "${dev.name}  (%04x:%04x)".format(dev.vendorId, dev.productId)
        }
    }

    // ------------------------------------------------------------------ link worker

    private inner class LinkWorker(val device: UsbDevice? = null, val accessory: UsbAccessory? = null) : Thread("rc-link") {
        val isAccessory get() = accessory != null
        val deviceName: String? = device?.deviceName
        @Volatile var running = true
            private set
        private var hadLink = false
        private var transport: RcTransport? = null
        private val buf = ByteArray(16384)

        // reply bookkeeping (worker thread only)
        private var gotChannels = false
        private var gotState = false
        private var anyDuml = 0
        private var raw = IntArray(AxisId.entries.size) { RcN1Protocol.RAW_CENTER }
        private val payloadMap = HashMap<Int, ByteArray>()
        private val recent = ArrayDeque<String>()

        private var chCount = 0; private var stCount = 0
        private var windowStart = SystemClock.elapsedRealtime()
        private var rttAvg = 0f; private var rttMax = 0f; private var rttLast = 0f
        private var framesOk = 0L; private var timeouts = 0L; private var other = 0L
        private var procUs = 0f
        private var lastUiPush = 0L

        private val parser = DumlParser { f -> onFrame(f) }

        private fun onFrame(f: DumlFrame) {
            anyDuml++
            framesOk++
            if (recent.size >= 40) recent.removeFirst()
            recent.addLast("${f.sender.hex2()}→${f.receiver.hex2()} ${f.cmdSet.hex2()}/${f.cmdId.hex2()} len=${f.length}  ${f.hex()}")
            when {
                RcN1Protocol.isChannelReply(f) -> {
                    raw = RcN1Protocol.parseChannels(f)
                    payloadMap[RcN1Protocol.CMD_GET_CHANNELS] = f.payloadCopy()
                    gotChannels = true
                    chCount++
                }
                RcN1Protocol.isStateReply(f) -> {
                    payloadMap[RcN1Protocol.CMD_GET_STATE] = f.payloadCopy()
                    gotState = true
                    stCount++
                }
                else -> {
                    other++
                    if (f.payloadSize >= 0) payloadMap[(f.cmdSet shl 8) or f.cmdId] = f.payloadCopy()
                }
            }
        }

        fun shutdown() {
            running = false
            interrupt()
            try { join(600) } catch (_: InterruptedException) {}
        }

        /** Reads until [cond] is true or [timeoutMs] elapses. Returns false on a dead link. */
        private fun pump(timeoutMs: Long, cond: () -> Boolean): Boolean {
            val end = SystemClock.uptimeMillis() + timeoutMs
            val t = transport ?: return false
            while (running && !cond()) {
                val left = (end - SystemClock.uptimeMillis()).toInt()
                if (left <= 0) return true
                val n = t.read(buf, minOf(left, 20))
                if (n < 0) return false
                if (n > 0) parser.feed(buf, n)
            }
            return true
        }

        override fun run() {
            try {
                if (!handshake()) return
                loop()
            } catch (e: Exception) {
                if (running) {
                    Log.e(TAG, "link error", e)
                    log("Link error: ${e.message}")
                    _link.value = _link.value.copy(status = LinkStatus.ERROR, message = e.message ?: e.toString())
                }
            } finally {
                try {
                    val s = _link.value.sender
                    if (s != null) transport?.write(RcN1Protocol.enableSimulator(s, on = false))
                } catch (_: Exception) {}
                transport?.close()
                transport = null
                sinks.forEach { it.onFrame(neutralFrame()) }
                val wasLive = hadLink
                main.post { onWorkerExit(this, wasLive && running) }
            }
        }

        private fun handshake(): Boolean {
            val hw = store.hardware.value
            val senders = (listOf(hw.lastSender) + RcN1Protocol.SENDER_CANDIDATES.toList()).distinct()
            if (device != null) {
                val ifs = DjiUsb.interfaceDump(device)
                _link.value = LinkInfo(LinkStatus.PROBING, "Opening USB interfaces…", DjiUsb.describe(device), interfaces = ifs)
                log("Probing ${DjiUsb.describe(device)} — ${device.interfaceCount} interface(s)")
                ifs.forEach { log("  $it") }
                val cands = DjiUsb.bulkCandidates(device)
                if (cands.isEmpty()) {
                    fail("This USB device has no bulk serial interface. If you used the cable in the phone holder, " +
                        "the RC is in accessory mode instead – see Connect › Help.")
                    return false
                }
                for (c in cands) for (s in senders) {
                    if (!running) return false
                    val t = try { CdcTransport.open(usb, device, c) } catch (e: Exception) {
                        log("  $c: ${e.message}"); continue
                    }
                    if (probe(t, s, "$c")) return true
                }
                fail(if (anyDuml > 0) "DJI frames were received but the RC never answered the stick query. " +
                    "Firmware may differ; see the packet monitor."
                else "No DUML reply on any interface. Is the RC-N1 powered on? Close DJI Fly / Assistant and retry.")
                return false
            } else {
                val a = accessory!!
                _link.value = LinkInfo(LinkStatus.PROBING, "Opening accessory link…", "${a.manufacturer} ${a.model}")
                log("Accessory: ${a.manufacturer} / ${a.model} / ${a.version} / ${a.uri}")
                for (s in senders) {
                    if (!running) return false
                    val t = try { AccessoryTransport.open(usb, a) } catch (e: Exception) {
                        fail("Cannot open accessory: ${e.message}"); return false
                    }
                    if (probe(t, s, "AOA")) return true
                }
                fail(if (anyDuml > 0) "Accessory link carries DJI frames but no stick replies – use the RC's bottom USB-C port instead."
                else "The accessory link did not answer DUML. Use the RC-N1's bottom USB-C port with a USB-C OTG cable.")
                return false
            }
        }

        private fun probe(t: RcTransport, sender: Int, label: String): Boolean {
            transport = t
            parser.reset()
            gotChannels = false
            log("  $label: probing as sender 0x%02x".format(sender))
            t.write(RcN1Protocol.enableSimulator(sender))
            repeat(4) {
                if (!t.write(RcN1Protocol.getChannels(sender))) return@repeat
                if (!pump(150) { gotChannels }) return@repeat
                if (gotChannels) {
                    log("  $label: RC-N1 answered — stick data OK")
                    store.updateHw { it.copy(lastSender = sender) }
                    _link.value = _link.value.copy(status = LinkStatus.CONNECTED, message = "Receiving live input.",
                        transport = t.kind, sender = sender, device = t.description)
                    return true
                }
            }
            t.close()
            transport = null
            return false
        }

        private fun fail(msg: String) {
            log(msg)
            _link.value = _link.value.copy(status = LinkStatus.ERROR, message = msg)
        }

        private fun loop() {
            hadLink = true
            val t = transport!!
            val sender = _link.value.sender!!
            var cycle = 0L
            var lastReply = SystemClock.uptimeMillis()
            var lastKeepAlive = lastReply
            while (running) {
                val hw = store.hardware.value
                // 1) stick channels
                gotChannels = false
                val t0 = System.nanoTime()
                if (!t.write(RcN1Protocol.getChannels(sender))) throw java.io.IOException("USB write failed")
                if (!pump(60) { gotChannels }) throw java.io.IOException("USB link closed")
                if (gotChannels) {
                    rttLast = (System.nanoTime() - t0) / 1e6f
                    rttAvg = if (rttAvg == 0f) rttLast else rttAvg * 0.95f + rttLast * 0.05f
                    rttMax = maxOf(rttMax * 0.999f, rttLast)
                    lastReply = SystemClock.uptimeMillis()
                    if (_link.value.status != LinkStatus.CONNECTED)
                        _link.value = _link.value.copy(status = LinkStatus.CONNECTED, message = "Receiving live input.")
                } else timeouts++

                // 2) button state every N cycles
                if (cycle % maxOf(1, hw.pollStateEvery) == 0L) {
                    gotState = false
                    t.write(RcN1Protocol.getState(sender))
                    pump(40) { gotState }
                }
                cycle++

                // 3) map + fan out
                if (gotChannels) {
                    val p0 = System.nanoTime()
                    val frame = MappingEngine.map(System.nanoTime(), raw, payloadMap, hw, store.activeProfile)
                    for (s in sinks) s.onFrame(frame)
                    procUs = procUs * 0.9f + (System.nanoTime() - p0) / 1000f * 0.1f
                    _frame.value = frame
                }

                val now = SystemClock.uptimeMillis()
                if (now - lastKeepAlive > 2000) { t.write(RcN1Protocol.enableSimulator(sender)); lastKeepAlive = now }
                if (now - lastReply > 1500 && _link.value.status == LinkStatus.CONNECTED) {
                    _link.value = _link.value.copy(status = LinkStatus.STALLED,
                        message = "Controller stopped answering. Is it still on?")
                    log("No reply for 1.5 s")
                }
                if (now - lastReply > 6000) throw java.io.IOException("Controller not responding for 6 s")
                if (now - lastUiPush > 250) publishStats(now)
            }
        }

        private fun publishStats(now: Long) {
            val dt = (now - windowStart).coerceAtLeast(1) / 1000f
            _stats.value = LinkStats(chCount / dt, stCount / dt, rttLast, rttAvg, rttMax, procUs,
                framesOk, parser.crcErrors, timeouts, other)
            if (now - windowStart > 1000) { windowStart = now; chCount = 0; stCount = 0 }
            _packets.value = recent.toList()
            _payloads.value = HashMap(payloadMap)
            lastUiPush = now
        }

        private fun neutralFrame(): InputFrame = MappingEngine.map(System.nanoTime(),
            IntArray(AxisId.entries.size) { RcN1Protocol.RAW_CENTER }, emptyMap(), store.hardware.value, store.activeProfile)
    }

    companion object {
        private const val TAG = "RcN1"
        const val ACTION_PERMISSION = "com.arise.rcn1.USB_PERMISSION"
    }
}

private fun Int.hex2() = "%02x".format(this)
