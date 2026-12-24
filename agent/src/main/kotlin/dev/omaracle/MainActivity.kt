package dev.omaracle

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.MainThread
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.ui.voice.VoiceScreen

class MainActivity : AgentActivity() {
    private var opens by mutableIntStateOf(0)

    private var shown by mutableStateOf(false)

    private var talking = false

    override fun create(savedInstanceState: Bundle?) {
        runtime.start()
        if (!intent.backToSession) {
            opens = 1
            runtime.voice.openedAnew()
        }
        setInstantContent {
            val state by runtime.bootstrap.state.collectAsState()
            val ready = state == LinuxState.Installed && runtime.linuxRunning
            LaunchedEffect(ready, shown) { talking(ready && shown) }
            if (ready) {
                VoiceScreen(runtime, opens = opens, shown = shown)
            } else {
                SetupScreen(runtime, state)
            }
        }
    }

    @MainThread
    private fun talking(on: Boolean) {
        if (on == talking) return
        talking = on
        if (on) runtime.voice.opened() else runtime.voice.closed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (application !is App || intent.backToSession) return
        opens++
        runtime.voice.openedAnew()
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        front = this
        shown = true
    }

    override fun onStop() {
        if (front === this) front = null
        shown = false
        talking(false)
        super.onStop()
    }

    private val Intent.backToSession get() = getBooleanExtra(EXTRA_BACK, false)

    companion object {
        private const val EXTRA_BACK = "back"

        var front by mutableStateOf<MainActivity?>(null)
            @MainThread get
            private set

        fun back(context: Context): Intent = Intent(context, MainActivity::class.java).putExtra(EXTRA_BACK, true)
    }
}
