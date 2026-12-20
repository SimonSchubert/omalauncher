package dev.omalauncher.pp.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.MainThread
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.omalauncher.pp.system.AppLanguage

class Overlay(
    private val context: Context,
    private val gravity: Int = Gravity.NO_GRAVITY,
    private val wide: Boolean = false,
    private val movable: Boolean = false,
    private val keepsScreenOn: Boolean = false,
    private val onTouch: ((MotionEvent) -> Boolean)? = null,
) : LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore get() = store

    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null

    init {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    val shown get() = view != null

    @MainThread
    fun show(content: @Composable () -> Unit) {
        if (view != null) return visible(true)
        val localized = ContextThemeWrapper(context, 0).also(AppLanguage::applyTo)
        val compose = ComposeView(localized).apply { setContent { LauncherDirection { content() } } }
        val touch = onTouch
        val v =
            object : FrameLayout(context) {
                override fun onInterceptTouchEvent(event: MotionEvent) = touch != null

                @SuppressLint("ClickableViewAccessibility")
                override fun onTouchEvent(event: MotionEvent) = touch?.invoke(event) ?: super.onTouchEvent(event)
            }.apply {
                addView(compose)
                keepScreenOn = keepsScreenOn
                setViewTreeLifecycleOwner(this@Overlay)
                setViewTreeSavedStateRegistryOwner(this@Overlay)
                setViewTreeViewModelStoreOwner(this@Overlay)
            }
        val p =
            WindowManager.LayoutParams(if (wide) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags(true), PixelFormat.TRANSLUCENT).apply {
                this.gravity = if (movable) Gravity.TOP or Gravity.START else this@Overlay.gravity
                if (!movable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = WindowInsets.Type.systemBars()
            }
        windows.addView(v, p)
        view = v
        params = p
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun haptic(kind: Int) {
        view?.performHapticFeedback(kind)
    }

    fun center(): Pair<Float, Float>? {
        val v = view?.takeIf { it.isAttachedToWindow && it.width > 0 } ?: return null
        val at = IntArray(2).also(v::getLocationOnScreen)
        return at[0] + v.width / 2f to at[1] + v.height / 2f
    }

    @MainThread
    fun place(
        x: Int,
        y: Int,
    ) {
        val v = view ?: return
        val p = params ?: return
        if (p.x == x && p.y == y) return
        p.x = x
        p.y = y
        windows.updateViewLayout(v, p)
    }

    @MainThread
    fun visible(on: Boolean) {
        val v = view ?: return
        val p = params ?: return
        v.visibility = if (on) View.VISIBLE else View.GONE
        p.flags = flags(on)
        windows.updateViewLayout(v, p)
        registry.currentState = if (on) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
    }

    @MainThread
    fun touchable(on: Boolean) {
        val v = view ?: return
        val p = params ?: return
        p.flags = flags(on)
        windows.updateViewLayout(v, p)
    }

    @MainThread
    fun hide() {
        val v = view ?: return
        view = null
        params = null
        registry.currentState = Lifecycle.State.CREATED
        runCatching { windows.removeView(v) }
    }

    @MainThread
    fun destroy() {
        hide()
        registry.currentState = Lifecycle.State.DESTROYED
        store.clear()
    }

    private fun flags(on: Boolean): Int {
        var f = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (movable) f = f or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!on) f = f or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return f
    }
}
