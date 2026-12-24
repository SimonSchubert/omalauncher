package dev.omalauncher.voice

import android.app.Activity
import androidx.annotation.MainThread
import dev.omalauncher.linux.Agent
import dev.omalauncher.linux.AgentStore
import dev.omalauncher.linux.Bootstrap
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.system.ScreenApps

interface HasVoiceHost {
    val voiceHost: VoiceHost

    val homeScreen: Class<out Activity>
}

interface VoiceHost {
    val voice: VoiceSession
    val speaker: Speaker
    val agents: AgentStore
    val bootstrap: Bootstrap
    val screenApps: ScreenApps
    val openableLinuxApps: List<LinuxApp>

    val openSettings: (() -> Unit)? get() = null

    val updateWaiting: Boolean get() = false

    @get:MainThread
    val voiceInFront: Boolean

    @MainThread
    fun voiceAside(): Boolean

    val voiceReady: Boolean get() = true

    @MainThread
    fun startForAssist(): Boolean

    fun openVoice()

    fun backToVoice()

    fun pickAgents()

    fun logIn(agent: Agent)

    fun launch(app: LinuxApp)
}
