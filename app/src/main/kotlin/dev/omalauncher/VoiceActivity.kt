package dev.omalauncher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.ui.settings.SettingsPage
import dev.omalauncher.ui.voice.VoiceScreen
import dev.omalauncher.voice.VoiceSession
import dev.omalauncher.widgets.editByVoicePrompt

class VoiceActivity : InstantActivity() {
    private var opens by mutableIntStateOf(0)

    private var shown by mutableStateOf(false)

    override fun create(savedInstanceState: Bundle?) {
        if (!runtime.bootstrap.wanted) {
            finishAndRemoveTask()
            return
        }
        if (runtime.linuxStopped) {
            runtime.openSettings(SettingsPage.Linux)
            finishAndRemoveTask()
            return
        }
        // Android can bring this back in a new process before home, which starts the rest.
        runtime.start()
        opens = 1
        // Android brings it back from Recents with the intent it was first opened with.
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        runtime.voice.openedAnew(if (again) null else about(intent))
        setInstantContent {
            VoiceScreen(runtime, opens = opens, shown = shown, onExit = ::backInstantly)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opens++
        runtime.voice.openedAnew(about(intent))
    }

    private fun about(intent: Intent): VoiceSession.About? {
        val name = intent.getStringExtra(EXTRA_EDIT) ?: return null
        val spec = runtime.widgets.specs.firstOrNull { it.file.name == name } ?: return null
        return VoiceSession.About(getString(R.string.voice_note_edit, spec.name), editByVoicePrompt(spec))
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing || shown) return
        shown = true
        runtime.voice.opened()
    }

    override fun onStop() {
        if (shown) {
            shown = false
            runtime.voice.closed()
        }
        super.onStop()
    }

    companion object {
        private const val EXTRA_EDIT = "edit"

        fun edit(
            context: Context,
            name: String,
        ): Intent = Intent(context, VoiceActivity::class.java).putExtra(EXTRA_EDIT, name)
    }
}
