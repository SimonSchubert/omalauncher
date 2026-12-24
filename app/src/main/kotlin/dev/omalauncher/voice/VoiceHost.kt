package dev.omalauncher.voice

import androidx.annotation.MainThread
import dev.omalauncher.linux.Agent
import dev.omalauncher.linux.AgentStore
import dev.omalauncher.linux.Bootstrap
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.system.ScreenApps

interface HasVoiceHost {
    val voiceHost: VoiceHost
}

interface VoiceHost {
    val voice: VoiceSession
    val speaker: Speaker
    val agents: AgentStore
    val bootstrap: Bootstrap
    val screenApps: ScreenApps
    val openableLinuxApps: List<LinuxApp>

    @get:MainThread
    val voiceInFront: Boolean

    @MainThread
    fun voiceAside(): Boolean

    fun openVoice()

    fun backToVoice()

    fun pickAgents()

    fun logIn(agent: Agent)

    fun launch(app: LinuxApp)
}
