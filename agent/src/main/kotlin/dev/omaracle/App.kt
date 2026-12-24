package dev.omaracle

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.voice.HasVoiceHost

class App :
    Application(),
    HasVoiceHost {
    val runtime by lazy { AgentRuntime(this) }

    override val voiceHost get() = runtime

    override val homeScreen get() = MainActivity::class.java

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.load(this, base)
    }

    override fun getResources(): Resources = AppLanguage.resources(baseContext, super.getResources())

    override fun onConfigurationChanged(newConfig: Configuration) {
        AppLanguage.applyDefault()
        super.onConfigurationChanged(newConfig)
    }
}
