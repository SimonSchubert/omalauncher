package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.linux.Proot
import dev.omalauncher.pp.linux.killTree
import dev.omalauncher.pp.linux.shellQuote
import dev.omalauncher.pp.widgets.lang.WidgetError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

class Streams(
    private val proot: Proot,
    private val scope: CoroutineScope,
) {
    private class Entry(
        val flow: SharedFlow<String?>,
        var listeners: Int = 0,
    )

    private val entries = HashMap<String, Entry>()

    suspend fun collect(
        command: String,
        onLine: suspend (String) -> Unit,
    ) {
        val entry =
            synchronized(entries) {
                entries[command] ?: run {
                    if (entries.size >= MAX) throw WidgetError("at most $MAX different streams run at once")
                    Entry(open(command)).also { entries[command] = it }
                }
            }
        synchronized(entries) { entry.listeners++ }
        var ended = false
        try {
            entry.flow
                .takeWhile { line ->
                    ended = line == null
                    !ended
                }.collect { onLine(it!!) }
        } finally {
            synchronized(entries) {
                entry.listeners--
                if (ended) {
                    if (entries[command] === entry) entries.remove(command)
                } else if (entry.listeners == 0) {
                    scope.launch {
                        delay(LINGER)
                        synchronized(entries) { if (entry.listeners == 0 && entries[command] === entry) entries.remove(command) }
                    }
                }
            }
        }
    }

    private fun open(command: String): SharedFlow<String?> =
        processLines { proot.process("exec bash -c " + shellQuote(command)).start() }
            .catch { }
            .shareIn(scope, SharingStarted.WhileSubscribed(LINGER, 0), replay = 1)

    companion object {
        const val MAX = 4
        private const val LINGER = 5000L
    }
}

private const val WAITING_LINES = 64

internal fun processLines(start: () -> Process): Flow<String?> =
    callbackFlow<String?> {
        val process = start()
        launch(Dispatchers.IO) {
            try {
                process.inputStream.bufferedReader().useLines { lines -> lines.forEach { trySend(it) } }
                trySend(null)
            } catch (e: IOException) {
            }
            close()
        }
        awaitClose { killTree(process) }
    }.buffer(WAITING_LINES, BufferOverflow.DROP_OLDEST).flowOn(Dispatchers.IO)
