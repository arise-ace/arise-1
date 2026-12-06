package com.arise.rcn1.output

import android.content.Context
import android.util.Log
import com.arise.rcn1.controller.ControllerHub
import com.arise.rcn1.controller.FrameSink
import com.arise.rcn1.mapping.InputFrame
import com.arise.rcn1.mapping.OutputMode
import com.arise.rcn1.mapping.PadButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class PadStatus { OFF, STARTING, RUNNING, FAILED }
data class PadInfo(val status: PadStatus = PadStatus.OFF, val message: String = "Not started")

/**
 * Real system-wide gamepad through Linux uinput. Requires root (Magisk/KernelSU "su").
 * The helper creates "RC-N1 Virtual Gamepad" (Xbox 360 layout); Android then exposes it to
 * every app as a normal InputDevice, so games with controller support use it natively.
 */
class GamepadOutput(private val ctx: Context, private val hub: ControllerHub) : FrameSink {
    private val _info = MutableStateFlow(PadInfo())
    val info: StateFlow<PadInfo> = _info

    @Volatile private var proc: Process? = null
    @Volatile private var out: OutputStreamWriter? = null
    private val lastAbs = IntArray(18) { Int.MIN_VALUE }
    private var lastKeys = emptySet<PadButton>()

    val helperPath: String get() = File(ctx.applicationInfo.nativeLibraryDir, "libuinputhelper.so").absolutePath

    fun start() {
        if (proc != null) return
        _info.value = PadInfo(PadStatus.STARTING, "Requesting root… approve the su prompt.")
        Thread({
            try {
                if (!File(helperPath).exists()) throw IllegalStateException("Helper binary missing for this ABI")
                val p = ProcessBuilder("su", "-c", helperPath).redirectErrorStream(true).start()
                val reader = BufferedReader(InputStreamReader(p.inputStream))
                var line: String? = null
                val t = Thread { line = try { reader.readLine() } catch (_: Exception) { null } }
                t.start(); t.join(30_000)
                when {
                    line == "READY" -> {
                        proc = p
                        out = OutputStreamWriter(p.outputStream)
                        lastAbs.fill(Int.MIN_VALUE); lastKeys = emptySet()
                        _info.value = PadInfo(PadStatus.RUNNING, "Virtual gamepad online")
                        hub.log("Virtual gamepad created via uinput")
                        Thread({ // watch for exit
                            try { p.waitFor() } catch (_: InterruptedException) {}
                            if (proc === p) {
                                proc = null; out = null
                                _info.value = PadInfo(PadStatus.FAILED, "Helper exited (${p.exitValue()})")
                            }
                        }, "uinput-watch").apply { isDaemon = true }.start()
                    }
                    else -> {
                        p.destroy()
                        val msg = line ?: "No answer from su (root denied, or device not rooted)"
                        _info.value = PadInfo(PadStatus.FAILED, msg)
                        hub.log("Virtual gamepad failed: $msg")
                    }
                }
            } catch (e: Exception) {
                val msg = if (e.message?.contains("su") == true || e is java.io.IOException)
                    "Root (su) not available on this phone. Use touch mapping instead." else e.message ?: e.toString()
                _info.value = PadInfo(PadStatus.FAILED, msg)
                hub.log("Virtual gamepad failed: $msg")
            }
        }, "uinput-start").start()
    }

    fun stop() {
        val p = proc ?: run { _info.value = PadInfo(); return }
        proc = null
        try { out?.write("q\n"); out?.flush() } catch (_: Exception) {}
        out = null
        try { if (!p.waitFor(500, TimeUnit.MILLISECONDS)) p.destroy() } catch (_: Exception) { p.destroy() }
        _info.value = PadInfo()
    }

    override fun onFrame(f: InputFrame) {
        val w = out ?: return
        // Profiles that use another output leave the virtual pad centred and released.
        val pad = if (hub.store.activeProfile.output == OutputMode.GAMEPAD_ROOT) f.pad else com.arise.rcn1.mapping.PadState()
        val sb = StringBuilder(96)
        fun abs(code: Int, v: Int) { if (lastAbs[code] != v) { lastAbs[code] = v; sb.append("a ").append(code).append(' ').append(v).append('\n') } }
        fun stick(v: Float) = (v * 32767f).roundToInt().coerceIn(-32768, 32767)
        abs(0, stick(pad.lx)); abs(1, stick(-pad.ly))          // Linux/Android: Y grows downward
        abs(3, stick(pad.rx)); abs(4, stick(-pad.ry))
        abs(2, (pad.lt * 255).roundToInt()); abs(5, (pad.rt * 255).roundToInt())
        abs(16, pad.hatX); abs(17, -pad.hatY)
        val keys = pad.buttons
        if (keys != lastKeys) {
            for (b in PadButton.entries) {
                if (b.linuxCode < 0) continue
                val now = b in keys; val was = b in lastKeys
                if (now != was) sb.append("k ").append(b.linuxCode).append(' ').append(if (now) 1 else 0).append('\n')
            }
            lastKeys = keys
        }
        if (sb.isEmpty()) return
        sb.append("s\n")
        try { w.write(sb.toString()); w.flush() } catch (e: Exception) {
            Log.w("GamepadOutput", "write failed", e)
            stop()
            _info.value = PadInfo(PadStatus.FAILED, "Helper pipe closed")
        }
    }
}
