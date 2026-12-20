package dev.omalauncher.pp.apps

import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class Batched<K, V>(
    private val scope: CoroutineScope,
    private val everyMs: Long,
    private val write: (Map<K, V>) -> Unit,
) {
    private val pending = LinkedHashMap<K, V>()
    private var waiting: Job? = null

    @MainThread
    fun put(
        key: K,
        value: V,
        now: Boolean = false,
    ) {
        pending[key] = value
        when {
            now -> flush()
            waiting == null ->
                waiting =
                    scope.launch {
                        delay(everyMs)
                        waiting = null
                        flush()
                    }
        }
    }

    @MainThread
    fun flush() {
        waiting?.cancel()
        waiting = null
        if (pending.isEmpty()) return
        val batch = LinkedHashMap(pending)
        pending.clear()
        write(batch)
    }
}
