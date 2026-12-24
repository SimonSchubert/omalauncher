package dev.omaracle

import dev.omalauncher.InstantActivity

abstract class AgentActivity : InstantActivity() {
    protected val runtime get() = (application as App).runtime

    override fun onStart() {
        super.onStart()
        if (application is App) runtime.screenStarted()
    }

    override fun onStop() {
        if (application is App) runtime.screenStopped()
        super.onStop()
    }
}
