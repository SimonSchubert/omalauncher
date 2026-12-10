package dev.omalauncher.ui.terminal

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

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
            listOf(
                Kind("torus", ::AsciiTorus),
                Kind("ripples", ::AsciiRipples, fillsScreen = true),
                Kind("warp", ::AsciiWarp, fillsScreen = true),
            )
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
    random: Random = Random.Default,
) : AsciiArt(cols, rows, aspect) {
    private val reach = sqrt(dx(0) * dx(0) + dy(0) * dy(0)) + 1f
    private val wobble = FloatArray(4) { random.nextFloat() * TAU }
    private val drops =
        List(DROPS) { i ->
            Drop(
                at = FIRST_DROP_S + i * DROP_EVERY_S + random.nextFloat() * DROP_EVERY_S * 0.8f,
                x = (random.nextFloat() - 0.5f) * cols * 0.85f,
                y = (random.nextFloat() - 0.5f) * rows / aspect * 0.85f,
                strength = 0.55f + 0.35f * random.nextFloat(),
            )
        }

    override fun frame(t: Float) {
        clear()
        val front = t * SPEED / WAVE + LEAD
        val active = drops.filter { t - it.at in 0f..DROP_LIFE_S }
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val px = dx(x)
                val py = dy(y)
                val r = sqrt(px * px + py * py)
                var h = 0f
                if (r < front) {
                    val angle = atan2(py, px)
                    val bend = WOBBLE * min(1f, r / 12f) * (sin(3f * angle + wobble[0] + t * 0.7f) * 0.6f + sin(5f * angle + wobble[1] - t * 0.5f) * 0.4f)
                    val edge = ((front - r) / LEAD).coerceAtMost(1f)
                    h += cos((r + bend) * WAVE - t * SPEED) * (1f - 0.55f * r / reach) * edge
                }
                for (drop in active) {
                    val age = t - drop.at
                    val ddx = px - drop.x
                    val ddy = py - drop.y
                    val d = sqrt(ddx * ddx + ddy * ddy)
                    val out = age * SPEED / DROP_WAVE - d
                    if (out < 0f || out > DROP_RINGS * TAU / DROP_WAVE) continue
                    val packet = sin(out / (DROP_RINGS * TAU / DROP_WAVE) * PI)
                    h += cos(d * DROP_WAVE - age * SPEED) * drop.strength * packet * (1f - age / DROP_LIFE_S)
                }
                if (h > FLOOR) shade(x, y, (h - FLOOR) / (1f - FLOOR))
            }
        }
    }

    private class Drop(
        val at: Float,
        val x: Float,
        val y: Float,
        val strength: Float,
    )

    private companion object {
        const val TAU = 6.2831855f
        const val PI = 3.1415927f
        const val WAVE = 0.3f
        const val LEAD = TAU / WAVE / 4f
        const val SPEED = 3.6f
        const val WOBBLE = 2.2f
        const val FLOOR = 0.3f
        const val DROPS = 40
        const val FIRST_DROP_S = 1.2f
        const val DROP_EVERY_S = 0.9f
        const val DROP_LIFE_S = 3.5f
        const val DROP_WAVE = 0.55f
        const val DROP_RINGS = 3f
    }
}

internal class AsciiWarp(
    cols: Int,
    rows: Int,
    aspect: Float,
) : AsciiArt(cols, rows, aspect) {
    private val reach = sqrt(dx(0) * dx(0) + dy(0) * dy(0))
    private val stars = (cols * rows / 16).coerceAtLeast(60)

    override fun frame(t: Float) {
        clear()
        val travelled = distance(t)
        val trail = (speed(t) * TRAIL_S).coerceAtLeast(0.004f)
        for (i in 0 until stars) {
            val phase = noise(i, 0, 0)
            val lap = floor(travelled + phase).toInt()
            val z = 1f - (travelled + phase - lap)
            if (lap < 1 || z < NEAR) continue
            val angle = noise(i, lap, 1) * TAU
            val spread = (0.08f + 0.92f * noise(i, lap, 2)) * reach * SPAWN
            val head = spread / z
            val tail = spread / min(1f, z + trail)
            if (tail > reach) continue
            val ux = cos(angle)
            val uy = sin(angle)
            val bright = (1f - z).pow(1.6f)
            val streak = streakChar(ux, uy)
            var r = if (head - tail > 1.2f) tail else head
            val end = min(head, reach)
            while (r < end) {
                shade(ux * r, uy * r, streak, bright * (0.35f + 0.65f * (r - tail) / (head - tail)))
                r += 0.6f
            }
            plot(ux * head, uy * head, RAMP[(bright * (RAMP.length - 1)).roundToInt()], bright)
        }
    }

    private fun shade(
        px: Float,
        py: Float,
        c: Char,
        level: Float,
    ) {
        val x = (cols / 2f + px).toInt()
        val y = (rows / 2f + py * aspect).toInt()
        if (x !in 0 until cols || y !in 0 until rows) return
        val i = y * cols + x
        if (chars[i] == ' ' || light[i] < level) put(x, y, c, level)
    }

    private fun plot(
        px: Float,
        py: Float,
        c: Char,
        level: Float,
    ) {
        val x = (cols / 2f + px).toInt()
        val y = (rows / 2f + py * aspect).toInt()
        put(x, y, c, level)
    }

    private fun streakChar(
        ux: Float,
        uy: Float,
    ): Char {
        val a = abs(atan2(uy, ux)) / PI * 180f
        return when {
            a < 22.5f || a > 157.5f -> '-'
            a in 67.5f..112.5f -> '|'
            (ux > 0f) == (uy > 0f) -> '\\'
            else -> '/'
        }
    }

    private fun speed(t: Float) = CRUISE * (t / RAMP_S).coerceAtMost(1f).let { MIN + (1f - MIN) * it * it }

    private fun distance(t: Float): Float {
        val ramp = t.coerceAtMost(RAMP_S)
        val ramped = CRUISE * (MIN * ramp + (1f - MIN) * ramp * ramp * ramp / (3f * RAMP_S * RAMP_S))
        return ramped + CRUISE * (t - ramp)
    }

    private companion object {
        const val TAU = 6.2831855f
        const val PI = 3.1415927f
        const val NEAR = 0.04f
        const val SPAWN = 0.18f
        const val CRUISE = 0.9f
        const val MIN = 0.35f
        const val RAMP_S = 1.2f
        const val TRAIL_S = 0.12f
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
