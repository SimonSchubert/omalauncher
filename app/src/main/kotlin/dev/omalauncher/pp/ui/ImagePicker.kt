package dev.omalauncher.pp.ui

import android.net.Uri
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.wayland.XdgToplevel
import kotlinx.coroutines.launch

/** Android's photo picker needs no permission: it hands over only what's picked. */
class ImagePicker(
    private val activity: ComponentActivity,
    private val runtime: () -> Runtime,
) : ImageSource {
    private var target: XdgToplevel? = null
    private var keyTarget: KeyTarget? = null
    private var sink: KeyboardSink? = null

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(), ::picked)

    override fun launch() {
        keyTarget = runtime().keyboard.target
        if (keyTarget == null) target = runtime().wm.focused ?: return
        sink = activity.currentFocus as? KeyboardSink
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun picked(uris: List<Uri>) {
        val window = target
        val keyTarget = keyTarget
        if (window == null && keyTarget == null) return
        val sink = sink
        target = null
        this.keyTarget = null
        this.sink = null
        // Android delivers the result before onResume, which takes the keyboard from home's terminal tiles.
        activity.lifecycleScope.launch {
            activity.withResumed {
                val runtime = runtime()
                if (keyTarget != null && runtime.keyboard.target !== keyTarget) return@withResumed
                if (window != null && !runtime.terminals.refocus(window)) return@withResumed
                sink?.takeIf { it.isAttachedToWindow }?.let(::showKeyboard)
                if (uris.isNotEmpty()) runtime.keyboard.insertImages(uris)
            }
        }
    }

    /** Android shows the soft keyboard only once the window has focus again, a moment after it resumes. */
    private fun showKeyboard(sink: KeyboardSink) {
        if (sink.hasWindowFocus()) return sink.show()
        sink.viewTreeObserver.addOnWindowFocusChangeListener(
            object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) return
                    sink.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    sink.show()
                }
            },
        )
    }
}
