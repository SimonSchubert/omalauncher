package dev.omalauncher.pp.ui.home

import androidx.annotation.MainThread
import androidx.compose.runtime.mutableStateMapOf

class PageWallpapers<W : Any>(
    private val start: suspend (file: String, current: W?) -> W?,
    private val stop: (W) -> Unit,
) {
    private val running = mutableStateMapOf<String, W>()

    @MainThread
    fun get(file: String): W? = running[file]

    @MainThread
    fun has(file: String): Boolean = file in running

    @MainThread
    suspend fun keep(files: Set<String>) {
        for (file in running.keys - files) running.remove(file)?.let(stop)
        for (file in files) {
            val current = running[file]
            val next = start(file, current) ?: continue
            running[file] = next
            current?.let(stop)
        }
    }

    @MainThread
    fun stopAll() {
        val all = running.values.toList()
        running.clear()
        all.forEach(stop)
    }
}
