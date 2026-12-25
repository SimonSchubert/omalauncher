package dev.omalauncher

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.MainThread
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.ui.voice.AssistScreen
import dev.omalauncher.voice.HasVoiceHost
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession

class AssistActivity : InstantActivity() {
    private val host get() = (application as HasVoiceHost).voiceHost

    private var opens by mutableIntStateOf(0)

    private var shown by mutableStateOf(false)

    private var talking = false

    private var earlier = 0

    override fun create(savedInstanceState: Bundle?) {
        val host = host
        if (savedInstanceState != null || !host.startForAssist()) return finish()
        if (!Speech.available(this)) return openVoice()
        val voice = host.voice
        if (voice.phase == VoiceSession.Phase.Off) {
            voice.openedAnew()
        } else if (!voice.busy && voice.unseen == null) {
            earlier = voice.transcript.size
        }
        voice.type(false)
        setInstantContent {
            LaunchedEffect(host.voiceReady, shown) { talking(host.voiceReady && shown) }
            AssistScreen(host, opens, shown, earlier, onClose = ::finish, onVoice = ::openVoice) {
                host.backToVoice()
                finish()
            }
        }
        listenUnlocked()
    }

    private fun openVoice() {
        host.openVoice()
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        listenUnlocked()
    }

    /** Android starts the assistant behind the lock screen, where it would listen unseen. */
    private fun listenUnlocked() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) {
            opens++
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    opens++
                }

                override fun onDismissCancelled() = finish()

                override fun onDismissError() = finish()
            },
        )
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
        finish()
    }

    @MainThread
    private fun talking(on: Boolean) {
        if (on == talking) return
        talking = on
        if (on) host.voice.opened() else host.voice.closed()
    }

    companion object {
        var front by mutableStateOf<AssistActivity?>(null)
            @MainThread get
            private set

        @MainThread
        fun aside(): Boolean {
            val open = front ?: return false
            open.finish()
            return true
        }

        fun chosen(context: Context) = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)

        fun choose(context: Context) {
            val pages = listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)
            pages.firstOrNull { runCatching { context.startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
        }
    }
}
