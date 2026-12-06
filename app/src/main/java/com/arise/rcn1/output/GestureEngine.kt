package com.arise.rcn1.output

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import com.arise.rcn1.controller.ControllerHub
import com.arise.rcn1.controller.FrameSink
import com.arise.rcn1.mapping.AxisId
import com.arise.rcn1.mapping.InputFrame
import com.arise.rcn1.mapping.OutputMode
import com.arise.rcn1.mapping.TouchKind
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Turns mapped controller input into multi-touch gestures with
 * AccessibilityService.dispatchGesture(). This works without root in any game that has
 * on-screen controls. Every active "finger" is a continued stroke
 * (StrokeDescription.continueStroke, API 26+); each dispatch is one short time slice that
 * carries all fingers, and the next slice is sent when the previous one completes.
 */
class GestureEngine(private val svc: AccessibilityService, private val hub: ControllerHub) : FrameSink {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var latest: InputFrame? = null
    @Volatile var enabled = true
    private var busy = false
    private var scheduled = false

    private class Finger(val stroke: GestureDescription.StrokeDescription, val x: Float, val y: Float)
    private class Want(val ax: Float, val ay: Float, val tx: Float, val ty: Float)

    private var active = HashMap<String, Finger>()
    private val lookOffset = HashMap<String, FloatArray>()

    override fun onFrame(f: InputFrame) {
        latest = f
        synchronized(this) {
            if (busy || scheduled) return
            scheduled = true
        }
        handler.post { synchronized(this) { scheduled = false }; pump() }
    }

    fun releaseAll() {
        handler.post { lookOffset.clear(); latest = null; pump() }
    }

    private fun screen(): Rect {
        val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds
        else DisplayMetrics().let { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it); Rect(0, 0, it.widthPixels, it.heightPixels) }
    }

    private fun stick(src: String, f: InputFrame): Pair<Float, Float> =
        if (src == "R") f.axis(AxisId.RX) to f.axis(AxisId.RY) else f.axis(AxisId.LX) to f.axis(AxisId.LY)

    private fun desired(frameMs: Long): Map<String, Want> {
        val f = latest ?: return emptyMap()
        val prof = hub.store.activeProfile
        if (!enabled || prof.output != OutputMode.TOUCH) return emptyMap()
        val s = screen()
        val w = s.width().toFloat(); val h = s.height().toFloat(); val m = min(w, h)
        fun cx(v: Float) = v.coerceIn(1f, w - 2f)
        fun cy(v: Float) = v.coerceIn(1f, h - 2f)
        val out = HashMap<String, Want>()
        for (c in prof.touch) {
            val ax = cx(c.x * w); val ay = cy(c.y * h); val r = c.radius * m
            when (c.kind) {
                TouchKind.BUTTON -> if (f.pressed(c.source)) out[c.id] = Want(ax, ay, ax, ay)
                TouchKind.JOYSTICK -> {
                    val (sx, sy) = stick(c.source, f)
                    if (hypot(sx, sy) > 0.02f) out[c.id] = Want(ax, ay, cx(ax + sx * r), cy(ay - sy * r))
                }
                TouchKind.LOOK -> {
                    val (sx, sy) = stick(c.source, f)
                    if (hypot(sx, sy) <= 0.02f) { lookOffset.remove(c.id); continue }
                    val off = lookOffset.getOrPut(c.id) { FloatArray(2) }
                    // full deflection sweeps ~5 radii per second, scaled by lookSpeed
                    val k = 5f * r * c.lookSpeed * frameMs / 1000f
                    off[0] += sx * k; off[1] -= sy * k
                    if (hypot(off[0], off[1]) > r) {
                        // finger reached the edge of the drag area: lift now, re-centre next slice
                        lookOffset.remove(c.id); continue
                    }
                    out[c.id] = Want(ax, ay, cx(ax + off[0]), cy(ay + off[1]))
                }
            }
        }
        return out
    }

    private val callback = object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(g: GestureDescription?) { synchronized(this@GestureEngine) { busy = false }; pump() }
        override fun onCancelled(g: GestureDescription?) {
            // A real finger on the screen or another gesture interrupted us: start over.
            synchronized(this@GestureEngine) { busy = false }
            active.clear()
            handler.postDelayed({ pump() }, 30)
        }
    }

    private fun pump() {
        synchronized(this) { if (busy) return }
        val dur = hub.store.hardware.value.touchFrameMs.toLong().coerceIn(8, 100)
        val want = desired(dur)
        if (want.isEmpty() && active.isEmpty()) return
        val maxStrokes = GestureDescription.getMaxStrokeCount()
        val b = GestureDescription.Builder()
        val next = HashMap<String, Finger>()
        var count = 0
        for ((id, fg) in active) {
            val w = want[id]
            val moved = w != null && (abs(w.tx - fg.x) > 0.5f || abs(w.ty - fg.y) > 0.5f)
            val p = Path().apply { moveTo(fg.x, fg.y); if (moved) lineTo(w!!.tx, w.ty) }
            val sd = try { fg.stroke.continueStroke(p, 0, dur, w != null) } catch (e: Exception) { null } ?: continue
            b.addStroke(sd); count++
            if (w != null) next[id] = if (moved) Finger(sd, w.tx, w.ty) else Finger(sd, fg.x, fg.y)
        }
        for ((id, w) in want) {
            if (id in active || count >= maxStrokes) continue
            val p = Path().apply {
                moveTo(w.ax, w.ay)
                if (abs(w.tx - w.ax) > 0.5f || abs(w.ty - w.ay) > 0.5f) lineTo(w.tx, w.ty)
            }
            val sd = GestureDescription.StrokeDescription(p, 0, dur, true)
            b.addStroke(sd); count++
            next[id] = Finger(sd, w.tx, w.ty)
        }
        active = next
        if (count == 0) return
        synchronized(this) { busy = true }
        val ok = try { svc.dispatchGesture(b.build(), callback, handler) } catch (e: Exception) { false }
        if (!ok) {
            synchronized(this) { busy = false }
            active.clear()
        }
    }
}
