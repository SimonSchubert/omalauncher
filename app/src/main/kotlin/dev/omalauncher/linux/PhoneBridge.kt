package dev.omalauncher.linux

import android.content.Context
import android.os.FileObserver
import android.os.SystemClock
import android.util.Log
import androidx.annotation.AnyThread
import dev.omalauncher.BuildConfig
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import dev.omalauncher.upgrade.writeAtomically
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "phone"

internal const val MAX_LAST_CALL_KEYS = 64

internal fun allowedCall(
    calls: MutableMap<String, Long>,
    key: String,
    minMs: Long,
    now: Long,
): Boolean {
    val last = calls[key]
    if (last != null && now - last < minMs) return false
    calls[key] = now
    return true
}

internal fun cappedCallMap(): LinkedHashMap<String, Long> =
    object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > MAX_LAST_CALL_KEYS
    }

/**
 * Only what the launcher was already allowed: nothing here asks for a permission; a widget's tap does that. A
 * request is a file in the runtime dir's phone/ (<id>.req, the command and its arguments, each ended by a NUL, so a
 * text can span lines), the answer <id>.done: `ok` and then the JSON, or `usage: ...`, `denied: ...` or `error: ...`,
 * which the script tells apart by exit code; like owl-send's inbox. <id>.ack, made as soon as a request is seen,
 * tells the script the launcher is listening, so it waits longer for a slow answer.
 */
class PhoneBridge(
    private val context: Context,
    private val proot: Proot,
    private val commands: Map<String, PhoneCommand>,
    private val unlisted: Set<String>,
    private val scope: CoroutineScope,
) {
    private val inbox = File(proot.runtimeDir, "phone")
    private var observer: FileObserver? = null

    private val lastCall = cappedCallMap()

    private val _recentActivity = MutableStateFlow<List<Entry>>(emptyList())

    val recentActivity = _recentActivity.asStateFlow()

    data class Entry(
        val time: Long,
        val command: String,
        val result: String,
    )

    fun managed(): List<Managed> {
        val bin = File(proot.rootfs, "usr/local/bin")
        return listOf(
            Managed.asset(context, SCRIPT, File(bin, "omalauncher"), Policy.Owned, executable = true),
            // Agents told about `phone` in 0.20, and AGENTS.md files edited since, still call it that.
            Managed.text(File(bin, "phone"), Policy.Owned, executable = true) {
                "#!/bin/sh\n# omalauncher: phone was the name of omalauncher until 0.20\nexec omalauncher \"$@\"\n"
            },
        )
    }

    @AnyThread
    fun start() {
        if (observer != null) return
        inbox.mkdirs()
        inbox.listFiles()?.forEach { it.delete() }
        observer =
            object : FileObserver(inbox, CLOSE_WRITE or MOVED_TO) {
                override fun onEvent(
                    event: Int,
                    path: String?,
                ) {
                    if (path == null || !path.endsWith(".req") || '/' in path) return
                    val id = path.removeSuffix(".req")
                    runCatching { File(inbox, "$id.ack").createNewFile() }
                    scope.launch { receive(id) }
                }
            }.also { it.startWatching() }
    }

    private suspend fun receive(id: String) {
        val request = File(inbox, "$id.req")
        val args = withContext(Dispatchers.IO) { runCatching { request.readText() }.getOrNull().also { request.delete() } }?.removeSuffix("\u0000")?.split('\u0000') ?: return
        val reply =
            try {
                when (val word = args[0]) {
                    VERSION -> version()
                    else -> {
                        val limit = rateLimit(word, args)
                        if (limit != null && !allow(limit.first, limit.second)) {
                            rateLimited(word)
                        } else {
                            commands[word]?.invoke(args.drop(1)) ?: PhoneAnswer.Usage("unknown command '$word'")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "phone ${args[0]} failed", e)
                PhoneAnswer.Error("${args[0]} failed: ${e.message}")
            }
        record(args[0], reply)
        withContext(Dispatchers.IO) {
            if (File(inbox, "$id.ack").exists()) runCatching { writeAtomically(File(inbox, "$id.done"), (reply.text + "\n").toByteArray()) }
        }
    }

    private fun rateLimit(
        word: String,
        args: List<String>,
    ): Pair<String, Long>? =
        when (word) {
            "location" -> word to LOCATION_RATE_MS
            "calendar" -> word to CALENDAR_RATE_MS
            "link" -> "link:${args.getOrNull(2).orEmpty()}" to LINK_RATE_MS
            else -> null
        }

    private fun allow(
        key: String,
        minMs: Long,
        now: Long = SystemClock.elapsedRealtime(),
    ): Boolean = allowedCall(lastCall, key, minMs, now)

    private fun rateLimited(command: String) = PhoneAnswer.Denied("too many '$command' requests; wait a moment and ask again")

    private fun record(
        command: String,
        reply: PhoneAnswer,
    ) {
        val result =
            when (reply) {
                is PhoneAnswer.Ok, is PhoneAnswer.OkJson -> "ok"
                is PhoneAnswer.Denied -> "denied"
                is PhoneAnswer.Error -> "error"
                is PhoneAnswer.Usage -> "usage"
            }
        _recentActivity.update { (it + Entry(System.currentTimeMillis(), command, result)).takeLast(MAX_ACTIVITY) }
    }

    private fun version() =
        PhoneAnswer.Ok(
            Obj(mapOf("version" to Str(BuildConfig.VERSION_NAME), "versionCode" to Num(BuildConfig.VERSION_CODE.toDouble()), "commands" to Lst((commands.keys - unlisted + VERSION).map(::Str)))),
        )

    private companion object {
        const val SCRIPT = "omalauncher.sh"
        const val VERSION = "version"
        const val LOCATION_RATE_MS = 2_000L
        const val CALENDAR_RATE_MS = 2_000L
        const val LINK_RATE_MS = 500L
        const val MAX_ACTIVITY = 50
    }
}
