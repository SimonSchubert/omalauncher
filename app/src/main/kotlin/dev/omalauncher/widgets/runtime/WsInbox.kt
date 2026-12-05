package dev.omalauncher.widgets.runtime

import androidx.annotation.AnyThread
import kotlinx.coroutines.channels.Channel

/** A count alone let 256 parsed 1 MB messages pile up while the main thread was busy, and the launcher run out of memory. */
internal class WsInbox<T>(
    private val max: Int,
    private val maxSize: Long,
) {
    private val items = ArrayDeque<Pair<T, Int>>()
    private var size = 0L
    private var closed = false

    private var dropped = false

    private val wake = Channel<Unit>(Channel.CONFLATED)

    @AnyThread
    fun put(
        item: T,
        itemSize: Int,
    ) {
        synchronized(this) {
            if (closed) return
            items.addLast(item to itemSize)
            size += itemSize
            while (items.size > max || (size > maxSize && items.size > 1)) {
                size -= items.removeFirst().second
                dropped = true
            }
        }
        wake.trySend(Unit)
    }

    fun close() {
        synchronized(this) { closed = true }
        wake.close()
    }

    suspend fun take(
        onDropped: () -> Unit,
        each: suspend (T) -> Unit,
    ) {
        var ending = false
        while (true) {
            val lost: Boolean
            val next =
                synchronized(this) {
                    lost = dropped
                    dropped = false
                    items.removeFirstOrNull()?.also { size -= it.second }
                }
            if (lost) onDropped()
            if (next != null) {
                each(next.first)
            } else if (ending) {
                return
            } else if (wake.receiveCatching().isFailure) {
                ending = true
            }
        }
    }
}
