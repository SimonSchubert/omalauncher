package dev.omalauncher.pp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.pp.ui.voice.VoiceScreen
import dev.omalauncher.pp.SettingsPage
import dev.omalauncher.pp.voice.VoiceSession
import dev.omalauncher.pp.widgets.editByVoicePrompt

class VoiceActivity : LauncherActivity() {
    private var opens by mutableIntStateOf(0)

    private var shown by mutableStateOf(false)

    override fun create(savedInstanceState: Bundle?) {
        if (!runtime.bootstrap.wanted) {
            finishAndRemoveTask()
            return
        }
        if (runtime.bootstrap.isOff) {
            runtime.openSettings(SettingsPage.Linux)
            finishAndRemoveTask()
            return
        }
        // Android can bring this back in a new process before home, which starts the rest.
        runtime.start()
        if (!intent.backToSession) {
            opens = 1
            // Android brings it back from Recents with the intent it was first opened with.
            val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
            runtime.voice.openedAnew(if (again) null else about(intent))
        }
        setInstantContent {
            VoiceScreen(runtime, opens = opens, shown = shown)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (application !is App) return
        if (intent.backToSession) return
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
        front = this
        if (isFinishing || shown) return
        shown = true
        runtime.voice.opened()
    }

    override fun onStop() {
        if (front === this) front = null
        if (shown) {
            shown = false
            runtime.voice.closed()
        }
        super.onStop()
    }

    private val Intent.backToSession get() = getBooleanExtra(EXTRA_BACK, false)

    companion object {
        private const val EXTRA_EDIT = "edit"

        private const val EXTRA_BACK = "back"

        var front by mutableStateOf<VoiceActivity?>(null)
            @MainThread get
            private set

        fun back(context: Context): Intent = Intent(context, VoiceActivity::class.java).putExtra(EXTRA_BACK, true)

        fun edit(
            context: Context,
            name: String,
        ): Intent = Intent(context, VoiceActivity::class.java).putExtra(EXTRA_EDIT, name)
    }
}
