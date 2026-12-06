package com.arise.rcn1.output

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.arise.rcn1.controller.ControllerHub
import com.arise.rcn1.mapping.ProfileStore
import com.arise.rcn1.mapping.TouchControl
import com.arise.rcn1.mapping.TouchKind
import com.arise.rcn1.mapping.VirtualButtons
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.min

/**
 * Full-screen overlay drawn on top of the game: drag circles onto the game's own on-screen
 * buttons / joystick, pick which RC-N1 input drives each one, then Save.
 */
@SuppressLint("ViewConstructor")
class LayoutEditorView(
    ctx: Context,
    private val store: ProfileStore,
    private val hub: ControllerHub,
    private val onClose: () -> Unit,
) : FrameLayout(ctx) {
    private val d = resources.displayMetrics.density
    private val profile = store.activeProfile
    private val controls = profile.touch.toMutableList()
    private var selected: String? = controls.firstOrNull()?.id
    private val canvasView = Board()
    private val info = TextView(ctx)

    private val buttonSources: List<String> = store.hardware.value.buttons.map { it.id } + VirtualButtons.all()

    init {
        setBackgroundColor(0x66000000)
        addView(canvasView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (6 * d).toInt())
            background = GradientDrawable().apply { setColor(0xF2111214.toInt()); cornerRadius = 14 * d }
        }
        fun btn(label: String, accent: Boolean = false, f: () -> Unit) = TextView(ctx).apply {
            text = label; textSize = 13f; setTextColor(if (accent) 0xFF4C8DFF.toInt() else Color.WHITE)
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            setOnClickListener { f(); refresh() }
        }.also { bar.addView(it) }
        btn("+ Button") { add(TouchKind.BUTTON, buttonSources.first()) }
        btn("+ Stick") { add(TouchKind.JOYSTICK, "L") }
        btn("+ Look") { add(TouchKind.LOOK, "R") }
        btn("Input ›") { cycleSource() }
        btn("Kind ›") { cycleKind() }
        btn("−") { resize(0.85f) }
        btn("+") { resize(1.18f) }
        btn("Speed ›") { cycleSpeed() }
        btn("Delete") { selected?.let { id -> controls.removeAll { it.id == id } }; selected = controls.firstOrNull()?.id }
        btn("Cancel") { onClose() }
        btn("Save", accent = true) {
            store.upsert(profile.copy(touch = controls.toList()))
            hub.log("Saved touch layout for \"${profile.name}\" (${controls.size} controls)")
            onClose()
        }
        val scroll = HorizontalScrollView(ctx).apply { addView(bar); isHorizontalScrollBarEnabled = false }
        addView(scroll, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = (12 * d).toInt() })
        info.setTextColor(0xFFB8BEC8.toInt()); info.textSize = 12f
        info.setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
        info.background = GradientDrawable().apply { setColor(0xE6111214.toInt()); cornerRadius = 10 * d }
        addView(info, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = (16 * d).toInt() })
        refresh()
        postTick()
    }

    private fun postTick() { postDelayed({ if (isAttachedToWindow) { canvasView.invalidate(); postTick() } }, 33) }

    private fun sel(): Int = controls.indexOfFirst { it.id == selected }

    private fun add(kind: TouchKind, src: String) {
        val r = if (kind == TouchKind.BUTTON) 0.06f else 0.12f
        val c = TouchControl(UUID.randomUUID().toString().take(6), kind, 0.5f, 0.5f, r, src)
        controls += c; selected = c.id
    }

    private fun cycleSource() {
        val i = sel(); if (i < 0) return
        val c = controls[i]
        val list = if (c.kind == TouchKind.BUTTON) buttonSources else listOf("L", "R")
        controls[i] = c.copy(source = list[(list.indexOf(c.source) + 1) % list.size])
    }

    private fun cycleKind() {
        val i = sel(); if (i < 0) return
        val c = controls[i]
        val k = TouchKind.entries[(c.kind.ordinal + 1) % TouchKind.entries.size]
        val src = if (k == TouchKind.BUTTON) buttonSources.first() else if (c.source == "R") "R" else "L"
        controls[i] = c.copy(kind = k, source = src)
    }

    private fun cycleSpeed() {
        val i = sel(); if (i < 0) return
        val steps = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f)
        val c = controls[i]
        controls[i] = c.copy(lookSpeed = steps[(steps.indexOfFirst { it >= c.lookSpeed - 0.01f }.coerceAtLeast(0) + 1) % steps.size])
    }

    private fun resize(f: Float) {
        val i = sel(); if (i < 0) return
        controls[i] = controls[i].copy(radius = (controls[i].radius * f).coerceIn(0.02f, 0.4f))
    }

    private fun label(c: TouchControl): String = when (c.kind) {
        TouchKind.BUTTON -> store.hardware.value.buttons.firstOrNull { it.id == c.source }?.label ?: VirtualButtons.label(c.source)
        else -> if (c.source == "R") "Right stick" else "Left stick"
    }

    private fun refresh() {
        val i = sel()
        info.text = if (i < 0) "Profile \"${profile.name}\" · add a control, then drag it onto the game's button"
        else controls[i].let { "${it.kind.label} · input: ${label(it)}" + if (it.kind == TouchKind.LOOK) " · speed ${it.lookSpeed}x" else "" }
        canvasView.invalidate()
    }

    private inner class Board : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 11 * d; textAlign = Paint.Align.CENTER }
        private var dragId: String? = null
        private var offX = 0f; private var offY = 0f

        override fun onDraw(cv: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val m = min(w, h)
            val frame = hub.frame.value
            for (c in controls) {
                val x = c.x * w; val y = c.y * h; val r = c.radius * m
                val live = frame != null && when (c.kind) {
                    TouchKind.BUTTON -> frame.pressed(c.source)
                    else -> false
                }
                fill.color = if (live) 0x804C8DFF.toInt() else 0x33FFFFFF
                cv.drawCircle(x, y, r, fill)
                ring.color = if (c.id == selected) 0xFF4C8DFF.toInt() else 0xCCFFFFFF.toInt()
                ring.pathEffect = if (c.kind == TouchKind.LOOK) android.graphics.DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f) else null
                cv.drawCircle(x, y, r, ring)
                if (c.kind != TouchKind.BUTTON && frame != null) {
                    val sx = if (c.source == "R") frame.tuned[2] else frame.tuned[0]
                    val sy = if (c.source == "R") frame.tuned[3] else frame.tuned[1]
                    fill.color = 0xFF4C8DFF.toInt()
                    cv.drawCircle(x + sx * r, y - sy * r, 6 * d, fill)
                }
                cv.drawText(label(c), x, y + r + 14 * d, text)
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val w = width.toFloat(); val h = height.toFloat(); val m = min(w, h)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val hit = controls.lastOrNull { hypot(e.x - it.x * w, e.y - it.y * h) <= maxOf(it.radius * m, 24 * d) }
                    dragId = hit?.id
                    if (hit != null) { selected = hit.id; offX = e.x - hit.x * w; offY = e.y - hit.y * h; refresh() }
                }
                MotionEvent.ACTION_MOVE -> {
                    val i = controls.indexOfFirst { it.id == dragId }
                    if (i >= 0) {
                        controls[i] = controls[i].copy(
                            x = ((e.x - offX) / w).coerceIn(0f, 1f), y = ((e.y - offY) / h).coerceIn(0f, 1f))
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragId = null
            }
            return true
        }
    }
}
