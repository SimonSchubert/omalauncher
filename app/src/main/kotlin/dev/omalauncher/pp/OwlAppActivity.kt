package dev.omalauncher.pp

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.omalauncher.pp.ui.ImagePicker
import dev.omalauncher.pp.ui.WidgetAsks
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.holdsKeys
import dev.omalauncher.pp.ui.home.OwlAppWithTerminals
import dev.omalauncher.pp.ui.showStatusBar
import dev.omalauncher.pp.widgets.render.LocalInputFocus

class OwlAppActivity : LauncherActivity() {
    private var name: String? = null
    private val asks = WidgetAsks(this)
    private val imagePicker = ImagePicker(this) { runtime }

    override fun create(savedInstanceState: Bundle?) {
        val name = intent.data?.schemeSpecificPart
        if (name == null || runtime.widgets.appInstance(name) == null) {
            finishAndRemoveTask()
            return
        }
        this.name = name
        setInstantContent {
            LaunchedEffect(name) { runtime.widgets.appCloses.collect { if (it == name) closeInstantly() } }
            val (spec, inst) =
                runtime.widgets.appInstance(name) ?: run {
                    LaunchedEffect(Unit) { closeInstantly() }
                    return@setInstantContent
                }
            val icon = runtime.looks.owlIcon(spec, mono = false)
            LaunchedEffect(spec.name, icon, Palette.accent) { describeTask(spec.name, icon?.asAndroidBitmap()) }
            val statusBar = inst.showsStatusBar()
            LaunchedEffect(statusBar) { showStatusBar(this@OwlAppActivity, statusBar) }
            BackHandler { if (!inst.goUp()) backInstantly() }
            CompositionLocalProvider(LocalInputFocus provides true) { Box(Modifier.holdsKeys()) { OwlAppWithTerminals(runtime, spec, inst) } }
        }
    }

    override fun onStart() {
        super.onStart()
        name?.let(runtime.widgets::appStarted)
        runtime.screenStarted()
    }

    override fun onResume() {
        super.onResume()
        runtime.keyboard.imagePicker = imagePicker
        asks.resumed(runtime)
    }

    override fun onPause() {
        super.onPause()
        runtime.keyboard.releaseHeld()
        if (runtime.keyboard.imagePicker === imagePicker) runtime.keyboard.imagePicker = null
        asks.paused(runtime)
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK && runtime.terminals.active != null && runtime.keyboard.handle(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onStop() {
        super.onStop()
        name?.let(runtime.widgets::appStopped)
        runtime.screenStopped()
    }

    companion object {
        fun intent(
            context: Context,
            name: String,
        ): Intent = Intent(context, OwlAppActivity::class.java).setData(Uri.fromParts("owl", name, null))
    }
}
