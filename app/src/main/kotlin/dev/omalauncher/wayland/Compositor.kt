package dev.omalauncher.wayland

import java.util.concurrent.atomic.AtomicInteger

class CompositorResource(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_compositor"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> client.register(Surface(client, args.newId(), version))
            1 -> client.register(Region(client, args.newId(), version))
        }
    }
}

class Region(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_region"

    var ops: List<IntArray> = emptyList()
        private set

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> destroy()
            1, 2 -> ops = ops + intArrayOf(if (opcode == 1) 1 else 0, args.int(), args.int(), args.int(), args.int())
        }
    }
}

internal fun regionContains(
    ops: List<IntArray>,
    x: Float,
    y: Float,
): Boolean {
    var inside = false
    for (op in ops) {
        if (x >= op[1] && y >= op[2] && x < op[1] + op[3] && y < op[2] + op[4]) inside = op[0] == 1
    }
    return inside
}

interface SurfaceRole {
    fun onCommit()
}

class PixelStore(
    val width: Int,
    val height: Int,
    val opaque: Boolean,
) {
    var ptr = Native.storeAlloc(width, height)
        private set

    private var damage: IntArray? = null

    fun addDamage(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
    ) {
        val d = damage
        damage =
            if (d == null) {
                intArrayOf(x, y, x + w, y + h)
            } else {
                intArrayOf(minOf(d[0], x), minOf(d[1], y), maxOf(d[2], x + w), maxOf(d[3], y + h))
            }
    }

    fun takeDamage(): IntArray? = damage.also { damage = null }

    @Synchronized
    fun free() {
        Native.storeFree(ptr)
        ptr = 0
    }
}

class Surface(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_surface"

    private var pendingBuffer: ShmBuffer? = null
    private var pendingAttach = false
    private var pendingScale = 1
    private var pendingInput: List<IntArray>? = null
    private var pendingInputSet = false

    @Volatile
    private var inputRegion: List<IntArray>? = null

    private val pendingDamage = ArrayList<IntArray>()
    private val pendingBufferDamage = ArrayList<IntArray>()
    private val pendingFrames = mutableListOf<Int>()
    private val frames = mutableListOf<Int>()

    @Volatile
    var store: PixelStore? = null
        private set

    var bufferScale = 1
        private set

    var bufferWidth = 0
        private set
    var bufferHeight = 0
        private set

    val width get() = bufferWidth / bufferScale
    val height get() = bufferHeight / bufferScale

    val hasContent get() = bufferWidth > 0

    /** wxWidgets' GL views (PrusaSlicer's 3D view) are a subsurface with an empty input region, for input to go to the widget beneath. */
    fun takesInput(
        x: Float,
        y: Float,
    ) = inputRegion?.let { regionContains(it, x, y) } ?: true

    var role: SurfaceRole? = null

    @Volatile
    var destroyed = false
        private set

    val children = ArrayList<Subsurface>()

    private var enteredOutput = false

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> destroy()
            1 -> { // attach
                pendingBuffer = client.get<ShmBuffer>(args.obj())
                pendingAttach = true
            }
            2 -> pendingDamage += intArrayOf(args.int(), args.int(), args.int(), args.int())
            3 -> pendingFrames += args.newId()
            4 -> Unit // set_opaque_region
            5 -> { // set_input_region; the region as it is now, not as it changes later
                pendingInput = args.obj().takeIf { it != 0 }?.let { client.get<Region>(it)?.ops ?: emptyList() }
                pendingInputSet = true
            }
            6 -> commit()
            7 -> Unit // buffer transform
            8 -> pendingScale = args.int().coerceIn(1, 4)
            9 -> pendingBufferDamage += intArrayOf(args.int(), args.int(), args.int(), args.int())
        }
    }

    private fun commit() {
        val scaleChanged = pendingScale != bufferScale
        bufferScale = pendingScale
        if (pendingInputSet) {
            pendingInputSet = false
            inputRegion = pendingInput
        }
        if (pendingAttach) {
            pendingAttach = false
            // A buffer destroyed since the attach counts as none, as in libwayland.
            val buffer = pendingBuffer?.takeIf { client.objects[it.id] === it }
            pendingBuffer = null
            if (buffer == null) {
                bufferWidth = 0
                bufferHeight = 0
                replaceStore(null)
            } else {
                bufferWidth = buffer.width
                bufferHeight = buffer.height
                upload(buffer, full = scaleChanged)
            }
        }
        pendingDamage.clear()
        pendingBufferDamage.clear()
        frames += pendingFrames
        pendingFrames.clear()
        children.forEach { it.applyPosition() }
        if (!enteredOutput) {
            enteredOutput = true
            client.server.outputsOf(client).forEach { send(event(0).obj(it.id)) }
        }
        role?.onCommit()
        client.server.surfaceCommitted(this)
    }

    private fun upload(
        buffer: ShmBuffer,
        full: Boolean,
    ) {
        val opaque = buffer.format == 1
        val current = store
        val fresh = current == null || current.width != buffer.width || current.height != buffer.height || current.opaque != opaque
        val target = if (fresh) PixelStore(buffer.width, buffer.height, opaque) else current!!
        val rects = if (fresh || full) listOf(intArrayOf(0, 0, buffer.width, buffer.height)) else damageRects(buffer)
        buffer.pool.ref()
        client.defer {
            if (rects.isNotEmpty()) {
                val flat = IntArray(rects.size * 4)
                rects.forEachIndexed { i, r -> r.copyInto(flat, i * 4) }
                synchronized(target) {
                    if (target.ptr != 0L && buffer.copyTo(target, flat, rects.size)) {
                        for (r in rects) target.addDamage(r[0], r[1], r[2], r[3])
                    }
                }
            }
            buffer.pool.unref()
            buffer.release()
            if (fresh) {
                if (!destroyed && bufferWidth == target.width && bufferHeight == target.height) replaceStore(target) else target.free()
            }
            client.server.contentChanged(this)
        }
    }

    private fun damageRects(buffer: ShmBuffer): List<IntArray> {
        val s = bufferScale
        // Clients damage "everything" with INT32_MAX sizes.
        val all =
            pendingBufferDamage.map { r -> LongArray(4) { r[it].toLong() } } +
                pendingDamage.map { r -> LongArray(4) { r[it].toLong() * s } }
        return all.mapNotNull { r ->
            val x = r[0].coerceIn(0, buffer.width.toLong())
            val y = r[1].coerceIn(0, buffer.height.toLong())
            val right = (r[0] + r[2]).coerceIn(x, buffer.width.toLong())
            val bottom = (r[1] + r[3]).coerceIn(y, buffer.height.toLong())
            if (right > x && bottom > y) intArrayOf(x.toInt(), y.toInt(), (right - x).toInt(), (bottom - y).toInt()) else null
        }
    }

    private fun replaceStore(next: PixelStore?) {
        val old = store
        store = next
        old?.free()
    }

    fun flushFrames(timeMs: Int) {
        frames.forEach { cb ->
            client.send(Event(cb, 0).uint(timeMs))
            client.send(Event(1, 1).uint(cb))
        }
        frames.clear()
    }

    val wantsFrame get() = frames.isNotEmpty()

    override fun onDestroy() {
        destroyed = true
        val renderer = client.server.toplevelOf(this)?.renderer
        (frames + pendingFrames).forEach { client.send(Event(1, 1).uint(it)) }
        frames.clear()
        pendingFrames.clear()
        children.toList().forEach { it.parentDestroyed() }
        replaceStore(null)
        bufferWidth = 0
        role = null
        client.server.surfaceDestroyed(this)
        renderer?.requestFrame()
    }
}

class ShmResource(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_shm"

    init {
        send(event(0).uint(0)) // argb8888
        send(event(0).uint(1)) // xrgb8888
    }

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        if (opcode == 0) {
            val newId = args.newId()
            val fd = args.fd()
            val size = args.int()
            if (fd < 0) return client.postError(id, INVALID_FD, "create_pool without an fd")
            if (size <= 0) {
                Native.close(fd)
                return client.postError(id, INVALID_STRIDE, "invalid pool size $size")
            }
            val pool = ShmPool(client, newId, fd, size)
            if (pool.ptr == 0L) {
                Native.close(fd)
                return client.postError(id, INVALID_FD, "can't map the pool")
            }
            client.register(pool)
        }
    }

    companion object {
        const val INVALID_FORMAT = 0
        const val INVALID_STRIDE = 1
        const val INVALID_FD = 2
    }
}

class ShmPool(
    client: Client,
    id: Int,
    private val fd: Int,
    size: Int,
) : Resource(client, id, 1) {
    override val iface = "wl_shm_pool"

    @Volatile
    var size = size
        private set

    @Volatile
    var ptr = Native.mmap(fd, size)
        private set

    private val refs = AtomicInteger(1)

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> {
                val newId = args.newId()
                val offset = args.int()
                val width = args.int()
                val height = args.int()
                val stride = args.int()
                val format = args.uint()
                if (format != 0 && format != 1) return client.postError(id, ShmResource.INVALID_FORMAT, "unsupported format $format")
                if (width <= 0 || height <= 0 || stride < width.toLong() * 4 || offset < 0 || offset.toLong() + stride.toLong() * height > size) {
                    return client.postError(id, ShmResource.INVALID_STRIDE, "invalid buffer ${width}x$height stride $stride offset $offset")
                }
                ref()
                client.register(ShmBuffer(client, newId, this, offset, width, height, stride, format))
            }
            1 -> destroy()
            2 -> {
                val newSize = args.int()
                if (newSize > size) synchronized(this) {
                    val grown = Native.mmap(fd, newSize)
                    if (grown == 0L) return client.postError(id, ShmResource.INVALID_FD, "can't map the pool")
                    Native.munmap(ptr, size)
                    ptr = grown
                    size = newSize
                }
            }
        }
    }

    override fun onDestroy() = unref()

    fun ref() {
        refs.incrementAndGet()
    }

    fun unref() {
        if (refs.decrementAndGet() == 0) {
            synchronized(this) {
                Native.munmap(ptr, size)
                ptr = 0
            }
            Native.close(fd)
        }
    }
}

class ShmBuffer(
    client: Client,
    id: Int,
    val pool: ShmPool,
    private val offset: Int,
    val width: Int,
    val height: Int,
    private val stride: Int,
    val format: Int,
) : Resource(client, id, 1) {
    override val iface = "wl_buffer"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        if (opcode == 0) destroy()
    }

    fun copyTo(
        store: PixelStore,
        flat: IntArray,
        count: Int,
    ): Boolean =
        synchronized(pool) {
            // A buggy client can resize a pool smaller than a buffer.
            if (pool.ptr == 0L || offset + stride.toLong() * height > pool.size) return false
            Native.storeCopy(pool.ptr, offset, stride, format, store.ptr, flat, count) == 0
        }

    fun release() {
        if (client.alive) send(event(0))
    }

    override fun onDestroy() = pool.unref()
}

class SubcompositorResource(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_subcompositor"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> destroy()
            1 -> {
                val newId = args.newId()
                val surface = client.get<Surface>(args.obj()) ?: return
                val parent = client.get<Surface>(args.obj()) ?: return
                if (surface === parent || surface.isAncestorOf(parent)) return client.postError(id, 0, "subsurface would be its own ancestor")
                if (surface.role is Subsurface) return client.postError(id, 0, "the surface is a subsurface already")
                if (parent.depth() + 1 + surface.height() > MAX_NESTING) return client.postError(id, 0, "subsurfaces nested too deep")
                client.register(Subsurface(client, newId, surface, parent))
            }
        }
    }

    private fun Surface.isAncestorOf(other: Surface): Boolean = children.any { it.surface === other || it.surface.isAncestorOf(other) }

    private fun Surface.depth(): Int = generateSequence(this) { (it.role as? Subsurface)?.parent }.take(MAX_NESTING + 2).count() - 1

    private fun Surface.height(): Int = children.maxOfOrNull { it.surface.height() + 1 } ?: 0
}

class Subsurface(
    client: Client,
    id: Int,
    val surface: Surface,
    parent: Surface,
) : Resource(client, id, 1),
    SurfaceRole {
    override val iface = "wl_subsurface"

    var parent: Surface? = parent
        private set

    var x = 0
        private set
    var y = 0
        private set
    var below = false
        private set
    private var pendingX = 0
    private var pendingY = 0

    init {
        surface.role = this
        parent.children += this
    }

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> destroy()
            1 -> {
                pendingX = args.int()
                pendingY = args.int()
            }
            2 -> below = false // place_above
            3 -> below = true // place_below
            4, 5 -> Unit // set_sync / set_desync
        }
    }

    override fun onCommit() = Unit

    /** wl_subsurface: the position is double-buffered state of the parent surface. */
    fun applyPosition() {
        x = pendingX
        y = pendingY
    }

    fun parentDestroyed() {
        parent?.children?.remove(this)
        parent = null
    }

    override fun onDestroy() {
        val renderer = parent?.let { client.server.toplevelOf(it) }?.renderer
        parent?.children?.remove(this)
        if (surface.role === this) surface.role = null
        renderer?.requestFrame()
    }
}
