package com.arise.rcn1.mapping

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign

/** Gamepad state produced by the mapping. Y axes are "up = positive" here. */
data class PadState(
    val lx: Float = 0f, val ly: Float = 0f,
    val rx: Float = 0f, val ry: Float = 0f,
    val lt: Float = 0f, val rt: Float = 0f,
    val hatX: Int = 0, val hatY: Int = 0,
    val buttons: Set<PadButton> = emptySet(),
)

class InputFrame(
    val timeNs: Long,
    /** Raw DJI channel values (364..1684), by AxisId ordinal. */
    val raw: IntArray,
    /** Calibrated -1..1 before profile tuning. */
    val calibrated: FloatArray,
    /** After dead-zone / curve / sensitivity / inversion. */
    val tuned: FloatArray,
    /** Physical (rule based) and virtual (axis threshold) buttons. */
    val buttons: Map<String, Boolean>,
    val pad: PadState,
) {
    fun axis(a: AxisId) = tuned[a.ordinal]
    fun pressed(id: String) = buttons[id] == true
}

object MappingEngine {

    fun calibrate(raw: Int, c: AxisCalibration): Float {
        val v = if (raw >= c.center) (raw - c.center).toFloat() / max(1, c.max - c.center)
        else (raw - c.center).toFloat() / max(1, c.center - c.min)
        return v.coerceIn(-1f, 1f)
    }

    fun tune(v: Float, t: AxisTuning): Float {
        var x = if (t.invert) -v else v
        val a = abs(x)
        if (a <= t.deadzone) return 0f
        x = sign(x) * ((a - t.deadzone) / (1f - t.deadzone)).coerceIn(0f, 1f)
        if (t.curve != 1f) x = sign(x) * abs(x).pow(t.curve)
        return (x * t.sensitivity).coerceIn(-1f, 1f)
    }

    fun evalButtons(rules: List<ButtonRule>, payloads: Map<Int, ByteArray>): MutableMap<String, Boolean> {
        val out = HashMap<String, Boolean>(rules.size + 10)
        for (r in rules) {
            out[r.id] = r.conditions.isNotEmpty() && r.conditions.all { c ->
                val p = payloads[c.cmdId] ?: return@all false
                c.offset < p.size && (p[c.offset].toInt() and c.mask) == c.value
            }
        }
        return out
    }

    fun map(
        timeNs: Long,
        raw: IntArray,
        payloads: Map<Int, ByteArray>,
        hw: HardwareConfig,
        profile: Profile,
    ): InputFrame {
        val cal = FloatArray(AxisId.entries.size)
        val tuned = FloatArray(AxisId.entries.size)
        for (a in AxisId.entries) {
            cal[a.ordinal] = calibrate(raw[a.ordinal], hw.cal(a))
            tuned[a.ordinal] = tune(cal[a.ordinal], profile.tuningFor(a))
        }
        val buttons = evalButtons(hw.buttons, payloads)
        val th = profile.virtualThreshold
        for (a in AxisId.entries) {
            buttons["${a.short}+"] = tuned[a.ordinal] >= th
            buttons["${a.short}-"] = tuned[a.ordinal] <= -th
        }

        var lx = 0f; var ly = 0f; var rx = 0f; var ry = 0f; var lt = 0f; var rt = 0f
        var dx = 0f; var dy = 0f
        for (b in profile.axisBindings) {
            val v = tuned[b.source.ordinal]
            val part = when (b.part) {
                AxisPart.FULL -> v
                AxisPart.POSITIVE -> max(0f, v)
                AxisPart.NEGATIVE -> max(0f, -v)
            }
            when (b.target) {
                PadAxis.LS_X -> lx += part
                PadAxis.LS_Y -> ly += part
                PadAxis.RS_X -> rx += part
                PadAxis.RS_Y -> ry += part
                PadAxis.L2 -> lt = max(lt, if (b.part == AxisPart.FULL) (part + 1f) / 2f else part)
                PadAxis.R2 -> rt = max(rt, if (b.part == AxisPart.FULL) (part + 1f) / 2f else part)
                PadAxis.DPAD_X -> dx += part
                PadAxis.DPAD_Y -> dy += part
            }
        }
        var hatX = if (dx >= th) 1 else if (dx <= -th) -1 else 0
        var hatY = if (dy >= th) 1 else if (dy <= -th) -1 else 0

        val pad = HashSet<PadButton>()
        for (b in profile.buttonBindings) {
            if (buttons[b.source] != true) continue
            when (b.target) {
                PadButton.DPAD_UP -> hatY = 1
                PadButton.DPAD_DOWN -> hatY = -1
                PadButton.DPAD_LEFT -> hatX = -1
                PadButton.DPAD_RIGHT -> hatX = 1
                PadButton.L2 -> { lt = 1f; pad += b.target }
                PadButton.R2 -> { rt = 1f; pad += b.target }
                else -> pad += b.target
            }
        }
        if (lt > 0.5f) pad += PadButton.L2
        if (rt > 0.5f) pad += PadButton.R2

        return InputFrame(
            timeNs, raw.copyOf(), cal, tuned, buttons,
            PadState(
                lx.coerceIn(-1f, 1f), ly.coerceIn(-1f, 1f), rx.coerceIn(-1f, 1f), ry.coerceIn(-1f, 1f),
                lt.coerceIn(0f, 1f), rt.coerceIn(0f, 1f), hatX, hatY, pad,
            ),
        )
    }
}
