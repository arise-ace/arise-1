package com.arise.rcn1.usb

import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** A byte pipe to the remote controller. */
interface RcTransport : Closeable {
    val kind: String
    val description: String
    fun write(data: ByteArray): Boolean
    /** Returns bytes read, 0 on timeout, -1 if the link is gone. */
    fun read(buf: ByteArray, timeoutMs: Int): Int
}

object DjiUsb {
    /** DJI's USB vendor id (SZ DJI Technology). */
    const val DJI_VID = 0x2CA3

    fun isDji(d: UsbDevice): Boolean =
        d.vendorId == DJI_VID || (d.manufacturerName?.contains("DJI", true) == true)

    fun isDji(a: UsbAccessory): Boolean = a.manufacturer?.contains("DJI", true) == true

    fun describe(d: UsbDevice): String = buildString {
        append("%04x:%04x".format(d.vendorId, d.productId))
        d.manufacturerName?.let { append("  ").append(it) }
        d.productName?.let { append("  ").append(it) }
    }

    fun interfaceDump(d: UsbDevice): List<String> = (0 until d.interfaceCount).map { i ->
        val itf = d.getInterface(i)
        val eps = (0 until itf.endpointCount).joinToString(", ") { e ->
            val ep = itf.getEndpoint(e)
            val dir = if (ep.direction == UsbConstants.USB_DIR_IN) "IN" else "OUT"
            val type = when (ep.type) {
                UsbConstants.USB_ENDPOINT_XFER_BULK -> "bulk"
                UsbConstants.USB_ENDPOINT_XFER_INT -> "int"
                UsbConstants.USB_ENDPOINT_XFER_ISOC -> "iso"
                else -> "ctrl"
            }
            "0x%02x %s %s/%d".format(ep.address, dir, type, ep.maxPacketSize)
        }
        "if#${itf.id} class=0x%02x sub=0x%02x proto=0x%02x %s [%s]".format(
            itf.interfaceClass, itf.interfaceSubclass, itf.interfaceProtocol, itf.name ?: "", eps,
        )
    }

    /** Every interface with a bulk IN + bulk OUT endpoint pair is a candidate serial channel. */
    fun bulkCandidates(d: UsbDevice): List<CdcCandidate> {
        val out = ArrayList<CdcCandidate>()
        for (i in 0 until d.interfaceCount) {
            val itf = d.getInterface(i)
            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (e in 0 until itf.endpointCount) {
                val ep = itf.getEndpoint(e)
                if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (ep.direction == UsbConstants.USB_DIR_IN) inEp = inEp ?: ep else outEp = outEp ?: ep
            }
            if (inEp == null || outEp == null) continue
            // CDC ACM: the communication interface (class 0x02) normally precedes its data interface.
            val ctrl = (0 until d.interfaceCount).map { d.getInterface(it) }
                .lastOrNull { it.interfaceClass == UsbConstants.USB_CLASS_COMM && it.id < itf.id }
            out += CdcCandidate(itf, inEp, outEp, ctrl)
        }
        // Prefer CDC data interfaces, then vendor-specific ones.
        return out.sortedBy {
            when (it.data.interfaceClass) {
                UsbConstants.USB_CLASS_CDC_DATA -> 0
                UsbConstants.USB_CLASS_VENDOR_SPEC -> 1
                else -> 2
            }
        }
    }
}

data class CdcCandidate(val data: UsbInterface, val inEp: UsbEndpoint, val outEp: UsbEndpoint, val control: UsbInterface?) {
    override fun toString() = "if#${data.id} (class 0x%02x)".format(data.interfaceClass)
}

/**
 * Minimal CDC-ACM / vendor bulk driver on top of Android's USB Host API.
 * The RC-N1's bottom USB-C port exposes "DJI USB VCOM For Protocol" (a CDC ACM serial
 * function) when the phone/PC is the USB host.
 */
class CdcTransport private constructor(
    private val conn: UsbDeviceConnection,
    private val cand: CdcCandidate,
    device: UsbDevice,
) : RcTransport {
    override val kind = "USB host · serial ${cand}"
    override val description = DjiUsb.describe(device)
    @Volatile private var closed = false

    override fun write(data: ByteArray): Boolean {
        if (closed) return false
        var off = 0
        while (off < data.size) {
            val n = conn.bulkTransfer(cand.outEp, data, off, data.size - off, 100)
            if (n <= 0) return false
            off += n
        }
        return true
    }

    override fun read(buf: ByteArray, timeoutMs: Int): Int {
        if (closed) return -1
        val n = conn.bulkTransfer(cand.inEp, buf, buf.size, timeoutMs)
        // bulkTransfer returns -1 for both timeouts and errors; detach is detected separately.
        return if (n < 0) 0 else n
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            conn.releaseInterface(cand.data)
            cand.control?.let { conn.releaseInterface(it) }
        } catch (_: Exception) {}
        conn.close()
    }

    companion object {
        fun open(usb: UsbManager, device: UsbDevice, cand: CdcCandidate): CdcTransport {
            val conn = usb.openDevice(device) ?: throw IOException("openDevice() failed (permission revoked?)")
            if (!conn.claimInterface(cand.data, true)) {
                conn.close(); throw IOException("Cannot claim interface ${cand.data.id}")
            }
            cand.control?.let { conn.claimInterface(it, true) }
            val ctrlIndex = cand.control?.id ?: cand.data.id
            // SET_LINE_CODING 115200 8N1 and SET_CONTROL_LINE_STATE (DTR|RTS). Harmless when ignored.
            val lineCoding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0, 0, 8)
            conn.controlTransfer(0x21, 0x20, 0, ctrlIndex, lineCoding, lineCoding.size, 200)
            conn.controlTransfer(0x21, 0x22, 0x03, ctrlIndex, null, 0, 200)
            return CdcTransport(conn, cand, device)
        }
    }
}

/**
 * Android Open Accessory link. The RC-N1's phone port (the cable in the phone holder) acts as
 * USB host and switches the phone into accessory mode – this is how DJI Fly talks to it.
 * Whether the RC answers plain DUML on this link is not documented; the app probes it and
 * reports honestly if nothing comes back.
 */
class AccessoryTransport private constructor(
    private val pfd: ParcelFileDescriptor,
    accessory: UsbAccessory,
) : RcTransport {
    override val kind = "USB accessory (AOA)"
    override val description = "${accessory.manufacturer} ${accessory.model} ${accessory.version ?: ""}".trim()
    private val input = FileInputStream(pfd.fileDescriptor)
    private val output = FileOutputStream(pfd.fileDescriptor)
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var closed = false
    @Volatile private var dead = false
    private var pending: ByteArray? = null
    private var pendingOff = 0

    private val reader = Thread({
        val b = ByteArray(16384)
        try {
            while (!closed) {
                val n = input.read(b)
                if (n < 0) break
                if (n > 0) queue.put(b.copyOf(n))
            }
        } catch (_: IOException) {
        } finally { dead = true }
    }, "aoa-reader").apply { isDaemon = true; start() }

    override fun write(data: ByteArray): Boolean = try {
        output.write(data); true
    } catch (_: IOException) { false }

    override fun read(buf: ByteArray, timeoutMs: Int): Int {
        if (closed) return -1
        val chunk = pending ?: queue.poll(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            ?: return if (dead) -1 else 0
        val n = minOf(buf.size, chunk.size - pendingOff)
        System.arraycopy(chunk, pendingOff, buf, 0, n)
        if (pendingOff + n < chunk.size) { pending = chunk; pendingOff += n } else { pending = null; pendingOff = 0 }
        return n
    }

    override fun close() {
        closed = true
        try { pfd.close() } catch (_: IOException) {}
        reader.interrupt()
    }

    companion object {
        fun open(usb: UsbManager, a: UsbAccessory): AccessoryTransport {
            val pfd = usb.openAccessory(a) ?: throw IOException("openAccessory() failed")
            return AccessoryTransport(pfd, a)
        }
    }
}
