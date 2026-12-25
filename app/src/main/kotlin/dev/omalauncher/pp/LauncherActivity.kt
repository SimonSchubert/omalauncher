package dev.omalauncher.pp

abstract class LauncherActivity : InstantActivity() {
    protected val runtime get() = (application as App).runtime
}
