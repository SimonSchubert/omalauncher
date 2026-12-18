package dev.omalauncher.ui.voice

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.MainThread
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import dev.omalauncher.Runtime
import dev.omalauncher.ui.Overlay
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession
import kotlin.math.hypot
import kotlin.math.roundToInt

class FloatingBubble(
    private val context: Context,
    private val runtime: () -> Runtime?,
) {
    private val main = Handler(Looper.getMainLooper())
    private val orb = Overlay(context, movable = true, onTouch = ::touch)
    private val bin = Overlay(context, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
    private val density = context.resources.displayMetrics.density
    private val side get() = (BubbleSize.SIDE.value * density).roundToInt()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private var pressed by mutableStateOf(false)
    private var overBin by mutableStateOf(false)
    private var talk: (() -> Unit)? = null

    private var right = true
    private var down = BubbleSize.START
    private var x = 0
    private var y = 0
    private var startRawX = 0f
    private var startRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private var held = false
    private var settling: ValueAnimator? = null

    private val hold =
        Runnable {
            held = true
            pressed = false
            orb.haptic(HapticFeedbackConstants.LONG_PRESS)
            open()
        }

    val shown get() = orb.shown

    @MainThread
    fun show() {
        if (orb.shown) return
        val rt = runtime() ?: return
        bin.show { Bin() }
        bin.visible(false)
        orb.show { Bubble(rt) }
        snap(animate = false)
    }

    @MainThread
    fun hide() {
        main.removeCallbacks(hold)
        settling?.cancel()
        pressed = false
        dragging = false
        bin.hide()
        orb.hide()
    }

    @MainThread
    fun turned() {
        if (orb.shown && !dragging) snap(animate = false)
    }

    @MainThread
    fun peek(hidden: Boolean): Boolean {
        if (!orb.shown) return false
        orb.visible(!hidden)
        return true
    }

    @MainThread
    fun destroy() {
        hide()
        orb.destroy()
        bin.destroy()
    }

    private fun screen(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        val bounds = context.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        return bounds.width() to bounds.height()
    }

    private fun edges(): Triple<Int, Int, Int> {
        val (w, h) = screen()
        val near = -(side * BubbleSize.OVERHANG).roundToInt()
        val far = w - side + (side * BubbleSize.OVERHANG).roundToInt()
        return Triple(near, far, (h - side).coerceAtLeast(0))
    }

    private fun snap(animate: Boolean) {
        val (near, far, bottom) = edges()
        val toX = if (right) far else near
        val toY = (down * bottom).roundToInt().coerceIn(0, bottom)
        settling?.cancel()
        if (!animate) return moveTo(toX, toY)
        val fromX = x
        val fromY = y
        settling =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = SNAP_MS
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val f = it.animatedValue as Float
                    moveTo((fromX + (toX - fromX) * f).roundToInt(), (fromY + (toY - fromY) * f).roundToInt())
                }
                start()
            }
    }

    private fun moveTo(
        nx: Int,
        ny: Int,
    ) {
        x = nx
        y = ny
        orb.place(nx, ny)
    }

    private fun open() {
        val rt = runtime() ?: return
        if (rt.voice.phase == VoiceSession.Phase.Off) rt.openVoice() else rt.backToVoice()
    }

    private fun touch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settling?.cancel()
                startRawX = e.rawX
                startRawY = e.rawY
                startX = x
                startY = y
                dragging = false
                held = false
                pressed = true
                main.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - startRawX
                val dy = e.rawY - startRawY
                if (!dragging && !held && hypot(dx, dy) > slop) {
                    dragging = true
                    pressed = false
                    main.removeCallbacks(hold)
                    bin.visible(true)
                }
                if (dragging) {
                    val (near, far, bottom) = edges()
                    moveTo((startX + dx).roundToInt().coerceIn(near, far), (startY + dy).roundToInt().coerceIn(0, bottom))
                    val over = nearBin()
                    if (over && !overBin) orb.haptic(HapticFeedbackConstants.CLOCK_TICK)
                    overBin = over
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                main.removeCallbacks(hold)
                pressed = false
                if (dragging) {
                    dragging = false
                    val drop = overBin
                    overBin = false
                    bin.visible(false)
                    if (drop) runtime()?.voice?.end()
                    val (near, far, bottom) = edges()
                    right = x > (near + far) / 2
                    down = if (bottom > 0) y.toFloat() / bottom else BubbleSize.START
                    snap(animate = true)
                } else if (!held && e.actionMasked == MotionEvent.ACTION_UP) {
                    tap()
                }
            }
        }
        return true
    }

    private fun nearBin(): Boolean {
        val (bx, by) = bin.center() ?: return false
        val reach = side * BubbleSize.DROP_REACH
        return hypot(x + side / 2f - bx, y + side / 2f - by) < reach
    }

    private fun tap() {
        val rt = runtime() ?: return
        if (rt.voice.phase == VoiceSession.Phase.Off || rt.voice.typing) open() else talk?.invoke()
    }

    private val noResults =
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry =
                object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) = open()
                }
        }

    @Composable
    private fun Bubble(rt: Runtime) {
        val speaker = rt.speaker
        val speech = remember { Speech(context.applicationContext) { speaker.locale } }
        DisposableEffect(speech) { onDispose { speech.cancel() } }
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides noResults) {
            val t = rememberTalk(rt.voice, speech)
            SideEffect { talk = t }
            BubbleOrb(rt.voice, speech, speaker, pressed)
        }
    }

    @Composable
    private fun Bin() {
        PixelBin(overBin, Modifier.padding(bottom = BIN_GAP).size(BubbleSize.BIN))
    }

    private companion object {
        val BIN_GAP = 24.dp
        const val SNAP_MS = 250L
    }
}
