package dev.omalauncher.pp

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.window.SplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.doOnPreDraw
import dev.omalauncher.pp.ui.KeyIndicated
import dev.omalauncher.pp.ui.LauncherDirection
import dev.omalauncher.pp.ui.keyPressed
import dev.omalauncher.pp.ui.keysRoot
import dev.omalauncher.pp.ui.keysFocused
import dev.omalauncher.pp.ui.keysStartAgain
import dev.omalauncher.pp.ui.movesFocus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.SystemBarsEffect
import dev.omalauncher.pp.ui.applySystemBars
import java.util.Collections
import java.util.WeakHashMap
import dev.omalauncher.pp.system.AppLanguage

abstract class InstantActivity : ComponentActivity() {
    private var hidden by mutableStateOf(false)
    private var leaving = false
    private var background: Drawable? = null

    protected val runtime get() = (application as App).runtime

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this)
    }

    /** While a backup or device transfer runs, Android gives the process a plain Application, and a Recents card can still start the screen in it. */
    final override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (application !is App) {
            finish()
            return
        }
        create(savedInstanceState)
    }

    protected abstract fun create(savedInstanceState: Bundle?)

    protected fun setInstantContent(content: @Composable () -> Unit) {
        applySystemBars(this, Palette.isLight)
        setContent {
            SystemBarsEffect(this)
            if (!hidden) KeyIndicated { LauncherDirection { Box(Modifier.keysRoot()) { content() } } }
        }
    }

    // Lint flags super.dispatchKeyEvent: ComponentActivity marks its override @RestrictTo, but Activity's is public API.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (down) keyPressed(window.decorView)
        if (down && movesFocus(event.keyCode) && keysStartAgain(window.decorView)) return true
        if (down && event.isPrintingKey && !keysFocused(window.decorView)) keysStartAgain(window.decorView)
        return super.dispatchKeyEvent(event) || escapeAsBack(event)
    }

    /** Android shows no starting window, in a color fixed in the theme, for a translucent activity. */
    protected fun openOverPrevious(onShown: () -> Unit) {
        window.setBackgroundDrawable(Palette.background.toArgb().toDrawable())
        val decor = window.decorView
        decor.doOnPreDraw {
            decor.viewTreeObserver.registerFrameCommitCallback {
                decor.post {
                    if (Build.VERSION.SDK_INT >= 30 && !leaving) setTranslucent(false)
                    onShown()
                }
            }
        }
    }

    fun closeInstantly() = leave { finishAndRemoveTask() }

    fun backInstantly() = leave { moveTaskToBack(true) }

    /** Android animates a task closing or going to the back whatever the app asks. */
    private fun leave(then: () -> Unit) {
        if (leaving) return
        leaving = true
        if (Build.VERSION.SDK_INT < 30) return then()
        setTranslucent(true)
        // Until the system has made it see-through, an empty window shows black.
        window.decorView.postDelayed({
            hidden = true
            background = window.decorView.background
            window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            window.decorView.postOnAnimation(then)
        }, SEE_THROUGH_MS)
    }

    protected fun describeTask(
        label: String,
        appIcon: Bitmap?,
    ) {
        val icon = appIcon ?: taskIcon(label, Palette.background.toArgb(), Palette.accent.toArgb())
        val description =
            if (Build.VERSION.SDK_INT >= 37) {
                ActivityManager.TaskDescription
                    .Builder()
                    .setLabel(label)
                    .setIcon(Icon.createWithBitmap(icon))
                    .setPrimaryColor(Palette.background.toArgb())
                    .build()
            } else {
                // Builder.setIcon(Icon) is API 37+; the bitmap constructor still works before that.
                @Suppress("DEPRECATION")
                ActivityManager.TaskDescription(label, icon, Palette.background.toArgb())
            }
        setTaskDescription(description)
    }

    override fun onRestart() {
        super.onRestart()
        if (!leaving || isFinishing) return
        leaving = false
        background?.let(window::setBackgroundDrawable)
        hidden = false
        if (Build.VERSION.SDK_INT >= 30) setTranslucent(false)
    }

    companion object {
        private const val SEE_THROUGH_MS = 80L

        fun startInstantly(
            context: Context,
            intent: Intent,
        ) {
            val options = if (Build.VERSION.SDK_INT >= 33) ActivityOptions.makeBasic().setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR).toBundle() else null
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), options)
        }
    }
}

/** Android leaves Esc unhandled. The emulator's keyboard can report Shift held. */
internal fun ComponentActivity.escapeAsBack(event: KeyEvent): Boolean {
    if (event.keyCode != KeyEvent.KEYCODE_ESCAPE) return false
    // Only a press seen here: the Esc of Super+Esc, which left another window, lifts in this one.
    if (event.action == KeyEvent.ACTION_DOWN) {
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        escapesDown += this
        return true
    }
    if (!escapesDown.remove(this)) return false
    if (!event.isCanceled) onBackPressedDispatcher.onBackPressed()
    return true
}

private val escapesDown = Collections.newSetFromMap(WeakHashMap<ComponentActivity, Boolean>())
