package dev.omalauncher.wayland

/**
 * An Android surface has a few buffers that take turns, so the one a frame draws into shows the window as it was a
 * frame or two ago. Android may free a buffer and put a new, empty one at the same address.
 */
internal class BufferDamage {
    private val ids = LongArray(SIZE)
    private val canaries = LongArray(SIZE)

    private val pending = Array(SIZE) { IntArray(4) }

    private val used = LongArray(SIZE)
    private var clock = 0L

    fun repaint(
        id: Long,
        canary: Long,
        dirty: IntArray,
        width: Int,
        height: Int,
    ) {
        var at = -1
        for (i in 0 until SIZE) {
            if (used[i] == 0L) continue
            val p = pending[i]
            if (p[0] >= p[2] || p[1] >= p[3]) {
                dirty.copyInto(p)
            } else {
                p[0] = minOf(p[0], dirty[0])
                p[1] = minOf(p[1], dirty[1])
                p[2] = maxOf(p[2], dirty[2])
                p[3] = maxOf(p[3], dirty[3])
            }
            if (ids[i] == id) at = i
        }
        if (at >= 0 && canaries[at] == canary) {
            pending[at].copyInto(dirty)
        } else {
            if (at < 0) at = (0 until SIZE).minBy { used[it] }
            ids[at] = id
            dirty[0] = 0
            dirty[1] = 0
            dirty[2] = width
            dirty[3] = height
        }
        pending[at].fill(0)
        used[at] = ++clock
    }

    fun drawn(
        id: Long,
        canary: Long,
    ) {
        for (i in 0 until SIZE) if (used[i] != 0L && ids[i] == id) canaries[i] = canary
    }

    private companion object {
        /** An Android surface has three buffers, usually. */
        const val SIZE = 8
    }
}
