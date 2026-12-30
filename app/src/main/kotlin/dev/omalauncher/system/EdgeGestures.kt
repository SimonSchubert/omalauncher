package dev.omalauncher.system

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.annotation.MainThread
import androidx.core.content.edit
import dev.omalauncher.ScreenAgent
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Edge {
    Left,
    Right,
    Bottom,
}

enum class EdgeAction {
    Back,
    Home,
    Recents,
    SplitScreen,
}

internal class EdgeGestureRecognizer(
    private val edge: Edge,
    private val thresholdPx: Float,
) {
    private var startX = 0f
    private var startY = 0f
    private var active = false
    private var triggered = false

    fun down(
        x: Float,
        y: Float,
    ) {
        startX = x
        startY = y
        active = true
        triggered = false
    }

    fun move(
        x: Float,
        y: Float,
    ): EdgeAction? {
        if (!active || triggered) return null
        val dx = x - startX
        val dy = y - startY
        return when (edge) {
            Edge.Left ->
                when {
                    dx >= thresholdPx && abs(dy) <= abs(dx) * MAX_SLOPE -> {
                        triggered = true
                        EdgeAction.Back
                    }
                    dy <= -thresholdPx * SPLIT_FACTOR && abs(dx) <= abs(dy) * 0.6f -> {
                        triggered = true
                        EdgeAction.SplitScreen
                    }
                    else -> null
                }
            Edge.Right ->
                when {
                    dx <= -thresholdPx && abs(dy) <= abs(dx) * MAX_SLOPE -> {
                        triggered = true
                        EdgeAction.Back
                    }
                    dy <= -thresholdPx * SPLIT_FACTOR && abs(dx) <= abs(dy) * 0.6f -> {
                        triggered = true
                        EdgeAction.SplitScreen
                    }
                    else -> null
                }
            Edge.Bottom -> null
        }
    }

    fun bottomReady(
        x: Float,
        y: Float,
    ): Boolean {
        if (!active || triggered || edge != Edge.Bottom) return false
        val dx = x - startX
        val dy = y - startY
        return dy <= -thresholdPx && abs(dx) <= abs(dy) * MAX_SLOPE
    }

    fun hold(): EdgeAction? {
        if (!active || triggered || edge != Edge.Bottom) return null
        triggered = true
        return EdgeAction.Recents
    }

    fun up(
        x: Float,
        y: Float,
    ): EdgeAction? {
        if (!active) return null
        val action = if (bottomReady(x, y)) EdgeAction.Home else null
        reset()
        return action
    }

    fun cancel() {
        reset()
    }

    private fun reset() {
        active = false
        triggered = false
    }

    companion object {
        private const val MAX_SLOPE = 1.5f
        private const val SPLIT_FACTOR = 2.0f
    }
}

class EdgeGestures(
    private val context: Context,
    private val perform: (Int) -> Boolean,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val threshold = THRESHOLD_DP * density
    private val views = mutableListOf<View>()

    var shown = false
        private set

    @MainThread
    fun show() {
        if (shown) return
        val metrics = context.resources.displayMetrics
        val strip = (STRIP_DP * density).roundToInt()
        val sideHeight = (metrics.heightPixels * SIDE_FRACTION).roundToInt()
        val sideOffset = (metrics.heightPixels * SIDE_OFFSET_FRACTION).roundToInt()
        val bottomWidth = (metrics.widthPixels * BOTTOM_FRACTION).roundToInt()
        addEdge(Edge.Left, strip, sideHeight, Gravity.START or Gravity.CENTER_VERTICAL, sideOffset)
        addEdge(Edge.Right, strip, sideHeight, Gravity.END or Gravity.CENTER_VERTICAL, sideOffset)
        addEdge(Edge.Bottom, bottomWidth, strip, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0)
        shown = true
    }

    @MainThread
    fun hide() {
        for (view in views) {
            runCatching { wm.removeView(view) }
        }
        views.clear()
        main.removeCallbacksAndMessages(null)
        shown = false
    }

    @MainThread
    fun turned() {
        if (!shown) return
        hide()
        show()
    }

    @MainThread
    fun destroy() = hide()

    private fun addEdge(
        edge: Edge,
        width: Int,
        height: Int,
        gravity: Int,
        offsetY: Int,
    ) {
        val recognizer = EdgeGestureRecognizer(edge, threshold)
        val view = View(context)
        var holdArmed = false
        val holdTask =
            Runnable {
                holdArmed = false
                val action = recognizer.hold() ?: return@Runnable
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                dispatch(action)
            }
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holdArmed = false
                    main.removeCallbacks(holdTask)
                    recognizer.down(event.rawX, event.rawY)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val action = recognizer.move(event.rawX, event.rawY)
                    if (action != null) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        dispatch(action)
                    } else if (edge == Edge.Bottom) {
                        if (recognizer.bottomReady(event.rawX, event.rawY)) {
                            if (!holdArmed) {
                                holdArmed = true
                                main.postDelayed(holdTask, HOLD_MS)
                            }
                        } else if (holdArmed) {
                            holdArmed = false
                            main.removeCallbacks(holdTask)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    holdArmed = false
                    main.removeCallbacks(holdTask)
                    val action = recognizer.up(event.rawX, event.rawY)
                    if (action != null) {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        dispatch(action)
                    }
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    holdArmed = false
                    main.removeCallbacks(holdTask)
                    recognizer.cancel()
                    true
                }
                else -> false
            }
        }
        val params =
            WindowManager.LayoutParams(
                width,
                height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                this.gravity = gravity
                y = offsetY
            }
        if (runCatching { wm.addView(view, params) }.isSuccess) {
            views += view
        }
    }

    private fun dispatch(action: EdgeAction) {
        if (action == EdgeAction.SplitScreen) {
            ScreenAgent.splitScreen()
            return
        }
        val code =
            when (action) {
                EdgeAction.Back -> AccessibilityService.GLOBAL_ACTION_BACK
                EdgeAction.Home -> AccessibilityService.GLOBAL_ACTION_HOME
                EdgeAction.Recents -> AccessibilityService.GLOBAL_ACTION_RECENTS
                EdgeAction.SplitScreen -> AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
            }
        perform(code)
    }

    companion object {
        private const val PREFS = "screen_agent"
        private const val KEY = "edge_gestures"
        private const val STRIP_DP = 22
        private const val THRESHOLD_DP = 36f
        private const val HOLD_MS = 220L
        private const val SIDE_FRACTION = 0.55f
        private const val SIDE_OFFSET_FRACTION = 0.12f
        private const val BOTTOM_FRACTION = 0.55f

        fun enabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

        fun setEnabled(
            context: Context,
            value: Boolean,
        ) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY, value) }
            ScreenAgent.updateEdgeGestures()
        }
    }
}
