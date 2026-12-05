package dev.omalauncher.widgets.runtime

import android.os.FileObserver
import dev.omalauncher.system.readUpTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

private const val MAX_FILE_BYTES = 1 shl 20

/** Editors and `jq ... > tmp && mv` save by a rename, which inotify sees only on the folder. */
fun watchFile(file: File): Flow<String> = watchFile { file }

fun watchFile(locate: () -> File?): Flow<String> =
    callbackFlow {
        val changed = Channel<Unit>(Channel.CONFLATED)
        var observer: FileObserver? = null
        var watched: File? = null

        fun watch(file: File?) {
            if (observer != null && watched == file && file?.parentFile?.isDirectory == true) return
            observer?.stopWatching()
            observer = null
            watched = null
            val dir = file?.parentFile ?: return
            if (!dir.isDirectory) return
            val name = file.name
            val mask = FileObserver.CLOSE_WRITE or FileObserver.MODIFY or FileObserver.MOVED_TO or FileObserver.MOVED_FROM or FileObserver.CREATE or FileObserver.DELETE
            observer =
                object : FileObserver(dir, mask) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path == name) changed.trySend(Unit)
                    }
                }.also { it.startWatching() }
            watched = file
        }

        val loop =
            launch {
                var stamp: Pair<String, Pair<Long, Long>>? = null
                var force = true
                while (isActive) {
                    val file = locate()
                    watch(file)
                    val now = file?.let { it.path to (it.lastModified() to it.length()) }
                    if (force || now != stamp) {
                        stamp = now
                        send(file?.let(::read).orEmpty())
                    }
                    force = withTimeoutOrNull(if (observer != null) 30_000L else 5_000L) { changed.receive() } != null
                    if (force) delay(100)
                }
            }
        awaitClose {
            loop.cancel()
            observer?.stopWatching()
        }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

private fun read(file: File): String =
    runCatching {
        if (!file.isFile) return ""
        String(file.inputStream().use { it.readUpTo(MAX_FILE_BYTES) }, Charsets.UTF_8).trimEnd()
    }.getOrDefault("")
