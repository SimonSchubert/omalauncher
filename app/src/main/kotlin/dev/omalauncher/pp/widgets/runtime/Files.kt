package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.system.FolderWatches
import dev.omalauncher.pp.system.readUpTo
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
        var watch: FolderWatches.Watch? = null
        var watched: File? = null

        fun watch(file: File?) {
            val folder = file?.parentFile
            if (watched == file && folder != null && watch?.covers(folder) == true) return
            watch?.close()
            watched = file
            watch = folder?.let { FolderWatches.ofApp.watch(it) { event, name -> if (name == file.name || event and FolderWatches.GONE != 0) changed.trySend(Unit) } }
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
                    force = withTimeoutOrNull(if (watch != null) 30_000L else 5_000L) { changed.receive() } != null
                    if (force) delay(100)
                }
            }
        awaitClose {
            loop.cancel()
            watch?.close()
        }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

private fun read(file: File): String =
    runCatching {
        if (!file.isFile) return ""
        String(file.inputStream().use { it.readUpTo(MAX_FILE_BYTES) }, Charsets.UTF_8).trimEnd()
    }.getOrDefault("")
