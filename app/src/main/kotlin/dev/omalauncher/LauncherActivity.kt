package dev.omalauncher

abstract class LauncherActivity : InstantActivity() {
    protected val runtime get() = (application as App).runtime

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && application is App) runtime.server.clipboardChanged()
    }
}
