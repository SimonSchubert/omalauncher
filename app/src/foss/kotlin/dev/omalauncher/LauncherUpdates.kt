package dev.omalauncher

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import dev.omalauncher.net.GitHubRelease

class LauncherUpdates(
    context: Context,
) {
    private val release = GitHubRelease(context, repo = "SimonSchubert/omalauncher")

    val available get() = release.newer != null

    val checking get() = release.checking

    val failed = false

    val version get() = release.newer

    fun check(force: Boolean = false) = release.check(force)

    @Suppress("UNUSED_PARAMETER")
    fun start(launcher: ActivityResultLauncher<IntentSenderRequest>) = release.open()

    @Suppress("UNUSED_PARAMETER")
    fun onResult(resultCode: Int) {}
}
