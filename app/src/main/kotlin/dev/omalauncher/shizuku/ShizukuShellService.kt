package dev.omalauncher.shizuku

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Privileged user service hosted inside Shizuku's process so widgets' `intent(...)` can launch
 * non-exported activities and Settings fragments via `am start` once the user grants Shizuku.
 */
@Keep
class ShizukuShellService : IShizukuShellService.Stub {
    constructor()

    @Keep
    constructor(context: Context)

    override fun destroy() {
        exitProcess(0)
    }

    override fun run(cmd: Array<String>): Int =
        try {
            Runtime.getRuntime().exec(cmd).waitFor()
        } catch (e: Exception) {
            Log.e(TAG, "shizuku exec failed: ${cmd.joinToString(" ")}", e)
            -1
        }

    companion object {
        private const val TAG = "ShizukuShellService"
    }
}
