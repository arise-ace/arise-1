package com.arise.rcn1.output

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import com.arise.rcn1.App
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * Touch-mapping output. Enabled by the user in Settings › Accessibility. It can:
 *  - inject multi-touch gestures that mirror the RC-N1 (GestureEngine),
 *  - draw the on-game layout editor and a small floating "RC" bubble (accessibility overlays
 *    need no SYSTEM_ALERT_WINDOW permission),
 *  - report the foreground app so profiles can switch automatically.
 * It does not read screen content.
 */
class RcAccessibilityService : AccessibilityService() {
    private lateinit var engine: GestureEngine
    private var bubble: View? = null
    private var editor: LayoutEditorView? = null
    private val wm get() = getSystemService(WINDOW_SERVICE) as WindowManager

    override fun onServiceConnected() {
        val app = application as App
        engine = GestureEngine(this, app.hub)
        app.hub.sinks += engine
        instance = this
        _running.value = true
        app.hub.log("Accessibility touch service connected")
        showBubble()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        _foreground.value = pkg
        (application as App).hub.onForegroundApp(pkg)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    private fun cleanup() {
        if (instance !== this) return
        (application as App).hub.sinks -= engine
        hideEditor(); hideBubble()
        instance = null
        _running.value = false
    }

    private fun overlayParams(w: Int, h: Int, focusable: Boolean) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    )

    @SuppressLint("ClickableViewAccessibility")
    fun showBubble() {
        if (bubble != null) return
        val d = resources.displayMetrics.density
        val v = TextView(this).apply {
            text = "RC"
            setTextColor(Color.WHITE)
            textSize = 12f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE616181C.toInt()); setStroke((1.5f * d).toInt(), 0xFF4C8DFF.toInt())
            }
            alpha = 0.85f
        }
        val size = (40 * d).toInt()
        val lp = overlayParams(size, size, false).apply {
            gravity = Gravity.TOP or Gravity.START; x = 0; y = (120 * d).toInt()
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) + abs(e.rawY - downY) > 12 * d) moved = true
                    lp.x = startX + (e.rawX - downX).toInt(); lp.y = startY + (e.rawY - downY).toInt()
                    wm.updateViewLayout(v, lp)
                }
                MotionEvent.ACTION_UP -> if (!moved) showEditor()
            }
            true
        }
        try { wm.addView(v, lp); bubble = v } catch (_: Exception) {}
    }

    fun hideBubble() {
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null
    }

    fun showEditor() {
        if (editor != null) return
        engine.enabled = false
        engine.releaseAll()
        val app = application as App
        val v = LayoutEditorView(this, app.store, app.hub) { hideEditor() }
        val lp = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, false)
        try { wm.addView(v, lp); editor = v } catch (_: Exception) { engine.enabled = true }
        bubble?.visibility = View.GONE
    }

    fun hideEditor() {
        editor?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        editor = null
        bubble?.visibility = View.VISIBLE
        if (::engine.isInitialized) engine.enabled = true
    }

    companion object {
        @Volatile var instance: RcAccessibilityService? = null
            private set
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        private val _foreground = MutableStateFlow<String?>(null)
        val foreground: StateFlow<String?> = _foreground
    }
}
