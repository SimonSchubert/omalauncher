package dev.omalauncher.pp.widgets.render

internal class KeptPath<P : Any>(
    val path: P,
) {
    var coords = FloatArray(0)
        private set
    var size = 0
        private set
    var moved = false
        private set
    private var points: Any? = null
    private var closed = false

    fun isFor(
        points: Any,
        closed: Boolean,
    ) = points === this.points && closed == this.closed

    fun unchanged() {
        moved = false
    }

    fun take(
        points: Any,
        closed: Boolean,
        coords: FloatArray,
        size: Int,
    ): Boolean {
        val built = this.points != null
        this.points = points
        if (built && closed == this.closed && size == this.size && startsLike(coords, size)) {
            moved = false
            return false
        }
        moved = built
        this.closed = closed
        if (this.coords.size < size) this.coords = FloatArray(maxOf(size, 2 * this.coords.size))
        coords.copyInto(this.coords, endIndex = size)
        this.size = size
        return true
    }

    private fun startsLike(
        other: FloatArray,
        size: Int,
    ): Boolean {
        for (k in 0 until size) if (coords[k] != other[k]) return false
        return true
    }
}

internal class OpPaths<P : Any>(
    private val max: Int,
    private val newPath: () -> P,
) {
    private val each = ArrayList<KeptPath<P>>()
    private var pass = -1L
    private var used = 0

    fun next(pass: Long): KeptPath<P> {
        if (pass != this.pass) {
            this.pass = pass
            used = 0
        }
        val i = used++
        return when {
            i < each.size -> each[i]
            i < max -> KeptPath(newPath()).also { each += it }
            else -> KeptPath(newPath())
        }
    }
}
