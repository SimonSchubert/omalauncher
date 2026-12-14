package dev.omalauncher.apps

import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.annotation.MainThread
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal fun launchFlags(
    animated: Boolean,
    extra: Int = 0,
) = Intent.FLAG_ACTIVITY_NEW_TASK or extra or (if (animated) 0 else Intent.FLAG_ACTIVITY_NO_ANIMATION)

internal fun tapStillFresh(
    tappedAt: Long,
    now: Long,
) = tappedAt != 0L && now - tappedAt in 0..AppOpenAnimation.TAP_FRESH_MS

class AppOpenAnimation {
    private var view = WeakReference<View>(null)
    private var x = 0f
    private var y = 0f
    private var tappedAt = 0L

    @MainThread
    fun touched(
        view: View,
        event: MotionEvent,
    ) {
        if (event.actionMasked != MotionEvent.ACTION_UP) return
        this.view = WeakReference(view)
        x = event.x
        y = event.y
        tappedAt = event.eventTime
    }

    @MainThread
    fun options(animated: Boolean): Bundle? {
        if (!animated) return null
        val source = view.get()?.takeIf { it.isAttachedToWindow && tapStillFresh(tappedAt, SystemClock.uptimeMillis()) } ?: return null
        val size = (ICON_DP * source.resources.displayMetrics.density).roundToInt()
        return ActivityOptions.makeClipRevealAnimation(source, x.roundToInt() - size / 2, y.roundToInt() - size / 2, size, size).toBundle()
    }

    companion object {
        const val TAP_FRESH_MS = 1000L
        private const val ICON_DP = 56
    }
}
