package dev.omalauncher.ui.terminal

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import androidx.annotation.MainThread
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip

@MainThread
internal class GlyphAtlas private constructor(
    private val key: Any,
    private val cellW: Int,
    private val cellH: Int,
) {
    var bitmap: Bitmap = createBitmap(START, START)
        private set
    private var canvas = Canvas(bitmap)

    val paint = Paint().apply { isFilterBitmap = false }

    var generation = 0
        private set

    private val users = ArrayList<() -> Unit>()

    private var x = 0
    private var y = 0

    private val singles = LongIntMap()
    private val clusters = Array(8) { HashMap<String, Int>() }
    private var pixels = IntArray(0)

    init {
        start()
    }

    private fun start() {
        canvas.drawRect(0f, 0f, WHITE.toFloat(), WHITE.toFloat(), Paint().apply { color = Color.WHITE })
        x = WHITE + GAP
        y = 0
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    fun leave(moved: () -> Unit) {
        users -= moved
        if (users.isEmpty() && shared[key] === this) shared.remove(key)
    }

    private fun moved() {
        generation++
        for (user in users) user()
    }

    private fun startOver() {
        singles.clear()
        clusters.forEach { it.clear() }
        // A new one, not this one erased: rows other terminals drew show the old one until they're drawn again.
        bitmap = createBitmap(bitmap.width, bitmap.height)
        canvas = Canvas(bitmap)
        start()
        moved()
    }

    private fun bits(
        face: Int,
        span: Int,
    ) = face shl 1 or (span - 1)

    private fun key(
        cp: Int,
        face: Int,
        span: Int,
    ) = cp.toLong() shl 3 or bits(face, span).toLong()

    /** Called for every cell drawn: it allocates nothing. */
    fun find(
        cp: Int,
        text: String?,
        face: Int,
        span: Int,
    ): Int = if (text == null) singles[key(cp, face, span)] else clusters[bits(face, span)][text] ?: -1

    fun add(
        cp: Int,
        text: String?,
        face: Int,
        span: Int,
        draw: (Canvas, Float, Float, Float) -> Unit,
    ): Int {
        val w = cellW * span
        if (w + GAP > MAX || cellH + GAP > MAX) return -1
        if (x + w > bitmap.width) {
            x = 0
            y += cellH + GAP
        }
        if (y + cellH > bitmap.height) {
            grow()
            return add(cp, text, face, span, draw)
        }
        val sx = x
        val sy = y
        canvas.withClip(sx, sy, sx + w, sy + cellH) { draw(this, sx.toFloat(), sy.toFloat(), w.toFloat()) }
        x = sx + w + GAP
        var packed = sx shl 14 or sy
        if (colored(sx, sy, w)) packed = packed or COLORED
        if (text == null) singles[key(cp, face, span)] = packed else clusters[bits(face, span)][text] = packed
        return packed
    }

    private fun colored(
        sx: Int,
        sy: Int,
        w: Int,
    ): Boolean {
        val n = w * cellH
        if (pixels.size < n) pixels = IntArray(n)
        val px = pixels
        bitmap.getPixels(px, 0, w, sx, sy, w, cellH)
        for (i in 0 until n) {
            val c = px[i]
            val r = c shr 16 and 0xff
            val g = c shr 8 and 0xff
            val b = c and 0xff
            if (r != g || g != b) return true
        }
        return false
    }

    private fun grow() {
        val size = bitmap.width * 2
        if (size > MAX) {
            startOver()
            return
        }
        val bigger = createBitmap(size, size)
        val c = Canvas(bigger)
        c.drawBitmap(bitmap, 0f, 0f, null)
        // Not recycled: rows already drawn this frame still show the old one until they're drawn again.
        bitmap = bigger
        canvas = c
        x = 0
        y = size / 2
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        moved()
    }

    companion object {
        private val shared = HashMap<Any, GlyphAtlas>()

        fun join(
            key: Any,
            cellWidth: Int,
            cellHeight: Int,
            moved: () -> Unit,
        ): GlyphAtlas = shared.getOrPut(key) { GlyphAtlas(key, cellWidth, cellHeight) }.also { it.users += moved }

        const val COLORED = 1 shl 28
        private const val START = 512
        private const val MAX = 4096
        private const val GAP = 1

        private const val WHITE = 4
        const val WHITE_TEX = 2f

        fun slotX(packed: Int) = packed shr 14 and 0x3fff

        fun slotY(packed: Int) = packed and 0x3fff
    }
}

internal class LongIntMap {
    private var keys = LongArray(256)
    private var values = IntArray(256)
    private var used = BooleanArray(256)
    private var size = 0

    operator fun get(key: Long): Int {
        var i = index(key, keys.size)
        while (used[i]) {
            if (keys[i] == key) return values[i]
            i = (i + 1) and (keys.size - 1)
        }
        return -1
    }

    operator fun set(
        key: Long,
        value: Int,
    ) {
        if ((size + 1) * 2 > keys.size) rehash()
        var i = index(key, keys.size)
        while (used[i]) {
            if (keys[i] == key) {
                values[i] = value
                return
            }
            i = (i + 1) and (keys.size - 1)
        }
        used[i] = true
        keys[i] = key
        values[i] = value
        size++
    }

    fun clear() {
        used.fill(false)
        size = 0
    }

    private fun index(
        key: Long,
        n: Int,
    ): Int {
        val h = key * -0x61c8864680b583ebL
        return (h xor (h ushr 32)).toInt() and (n - 1)
    }

    private fun rehash() {
        val oldKeys = keys
        val oldValues = values
        val oldUsed = used
        keys = LongArray(oldKeys.size * 2)
        values = IntArray(oldKeys.size * 2)
        used = BooleanArray(oldKeys.size * 2)
        size = 0
        for (i in oldKeys.indices) if (oldUsed[i]) set(oldKeys[i], oldValues[i])
    }
}
