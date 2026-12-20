package dev.omalauncher.pp.widgets.render

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import android.system.OsConstants
import android.util.Log
import android.view.View
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import dev.omalauncher.pp.upgrade.Versioned
import dev.omalauncher.pp.upgrade.strings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private const val VERSION = 1
private const val SETTLE_MILLIS = 1000L

@MainThread
internal class ShaderGuard(
    private val file: File,
    private val system: String,
    private val pid: Int,
    crashedInNativeCode: (pid: Int) -> Boolean,
) {
    private val blocked = mutableSetOf<String>()
    private val unproven = mutableSetOf<String>()
    private val started = mutableSetOf<String>()

    init {
        val saved = runCatching { Versioned.readFile(file, VERSION) }.getOrNull()
        if (saved != null && saved.optString("system") == system) {
            blocked += saved.optJSONArray("blocked")?.strings().orEmpty()
            val suspects = saved.optJSONArray("unproven")?.strings().orEmpty()
            if (suspects.isNotEmpty()) {
                if (crashedInNativeCode(saved.optInt("pid"))) blocked += suspects
                save()
            }
        }
    }

    fun blocks(code: String) = hash(code) in blocked

    fun startDrawing(code: String): Boolean {
        if (!started.add(code)) return false
        unproven += hash(code)
        save()
        return true
    }

    fun drawn(code: String) {
        if (unproven.remove(hash(code))) save()
    }

    private fun save() {
        val data =
            JSONObject()
                .put("system", system)
                .put("pid", pid)
                .put("blocked", JSONArray(blocked))
                .put("unproven", JSONArray(unproven))
        try {
            val next = File(file.path + ".tmp")
            next.writeText(Versioned.write(VERSION, data))
            if (!next.renameTo(file)) Log.w("widgets", "can't replace ${file.name}")
        } catch (e: IOException) {
            Log.w("widgets", "can't save ${file.name}", e)
        }
    }

    private fun hash(code: String) = MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        fun of(context: Context) =
            ShaderGuard(File(context.filesDir, "shader-guard.json"), Build.FINGERPRINT, Process.myPid()) { pid ->
                Build.VERSION.SDK_INT >= 30 &&
                    context
                        .getSystemService(ActivityManager::class.java)
                        .getHistoricalProcessExitReasons(context.packageName, pid, 1)
                        .any { isNativeCrash(it.reason, it.status) }
            }
    }
}

@RequiresApi(30)
internal fun isNativeCrash(
    reason: Int,
    status: Int,
) = reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
    (reason == ApplicationExitInfo.REASON_SIGNALED && status in setOf(OsConstants.SIGSEGV, OsConstants.SIGABRT, OsConstants.SIGBUS))

@RequiresApi(30)
internal fun ShaderGuard.watchFirstDraw(
    code: String,
    view: View,
) {
    if (!startDrawing(code)) return
    view.viewTreeObserver.registerFrameCommitCallback {
        view.postDelayed({ drawn(code) }, SETTLE_MILLIS)
    }
    view.postInvalidateOnAnimation()
}
