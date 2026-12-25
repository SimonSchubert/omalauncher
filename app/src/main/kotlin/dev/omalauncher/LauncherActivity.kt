package dev.omalauncher

abstract class LauncherActivity : InstantActivity() {
    protected val runtime get() = (application as App).runtime
}
