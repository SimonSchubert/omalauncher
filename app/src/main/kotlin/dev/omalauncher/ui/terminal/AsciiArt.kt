package dev.omalauncher.ui.terminal

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal abstract class AsciiArt(
    val cols: Int,
    val rows: Int,
    protected val aspect: Float,
) {
    val chars = CharArray(cols * rows) { ' ' }
    val light = FloatArray(cols * rows)

    abstract fun frame(t: Float)

    protected fun clear() = chars.fill(' ')

    protected fun put(
        x: Int,
        y: Int,
        c: Char,
        level: Float,
    ) {
        if (x !in 0 until cols || y !in 0 until rows) return
        val i = y * cols + x
        chars[i] = c
        light[i] = level.coerceIn(0f, 1f)
    }

    protected fun shade(
        x: Int,
        y: Int,
        level: Float,
    ) {
        val l = level.coerceIn(0f, 1f)
        put(x, y, RAMP[(l * (RAMP.length - 1)).roundToInt()], l)
    }

    protected fun dx(x: Int) = x + 0.5f - cols / 2f

    protected fun dy(y: Int) = (y + 0.5f - rows / 2f) / aspect

    class Kind(
        val name: String,
        val make: (Int, Int, Float) -> AsciiArt,
        val fillsScreen: Boolean = false,
    )

    companion object {
        const val RAMP = ".,-~:;=!*#\$@"

        val ALL: List<Kind> =
            listOf(Kind("torus", ::AsciiTorus), Kind("ripples", ::AsciiRipples, fillsScreen = true))
    }
}

internal class AsciiTorus(
    cols: Int,
    rows: Int,
    aspect: Float,
) : AsciiArt(cols, rows, aspect) {
    private val depth = FloatArray(cols * rows)

    override fun frame(t: Float) {
        val intro = (t / GROW_S).coerceIn(0f, 1f)
        frame(t, 0.55f + 0.45f * (1f - (1f - intro).pow(3)))
    }

    fun frame(
        t: Float,
        scale: Float,
    ) {
        clear()
        depth.fill(0f)
        val a = t * 1.1f
        val b = t * 0.55f
        val cosA = cos(a)
        val sinA = sin(a)
        val cosB = cos(b)
        val sinB = sin(b)
        val k1 = cols * K2 * 3f / (8f * (R1 + R2)) * scale
        var theta = 0f
        while (theta < TAU) {
            val cosT = cos(theta)
            val sinT = sin(theta)
            var phi = 0f
            while (phi < TAU) {
                val cosP = cos(phi)
                val sinP = sin(phi)
                val circleX = R2 + R1 * cosT
                val circleY = R1 * sinT
                val x = circleX * (cosB * cosP + sinA * sinB * sinP) - circleY * cosA * sinB
                val y = circleX * (sinB * cosP - sinA * cosB * sinP) + circleY * cosA * cosB
                val z = K2 + cosA * circleX * sinP + circleY * sinA
                val ooz = 1f / z
                val xp = (cols / 2f + k1 * ooz * x).toInt()
                val yp = (rows / 2f - k1 * ooz * y * aspect).toInt()
                if (xp in 0 until cols && yp in 0 until rows) {
                    val i = yp * cols + xp
                    if (ooz > depth[i]) {
                        depth[i] = ooz
                        val l = cosP * cosT * sinB - cosA * cosT * sinP - sinA * sinT + cosB * (cosA * sinT - cosT * sinA * sinP)
                        shade(xp, yp, (l + SQRT2) / (2f * SQRT2))
                    }
                }
                phi += PHI_STEP
            }
            theta += THETA_STEP
        }
    }

    private companion object {
        const val R1 = 1f
        const val R2 = 2f
        const val K2 = 5f
        const val TAU = 6.2831855f
        const val SQRT2 = 1.4142135f
        const val THETA_STEP = 0.07f
        const val PHI_STEP = 0.02f
        const val GROW_S = 0.8f
    }
}

internal class AsciiRipples(
    cols: Int,
    rows: Int,
    aspect: Float,
) : AsciiArt(cols, rows, aspect) {
    private val reach = sqrt(dx(0) * dx(0) + dy(0) * dy(0)) + 1f

    override fun frame(t: Float) {
        clear()
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val px = dx(x)
                val py = dy(y)
                val r = sqrt(px * px + py * py)
                val fade = 1f - r / reach
                val front = t * SPEED / WAVE - r
                if (fade <= 0f || front < 0f) continue
                val v = cos(r * WAVE - t * SPEED)
                if (v > 0.4f) shade(x, y, (v - 0.4f) / 0.6f * (0.3f + 0.7f * fade))
            }
        }
    }

    private companion object {
        const val WAVE = 0.55f
        const val SPEED = 6.5f
    }
}

internal fun noise(
    x: Int,
    y: Int,
    tick: Int,
): Float {
    var h = x * 374761393 + y * 668265263 + tick * 1442695041
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xffff) / 65536f
}
