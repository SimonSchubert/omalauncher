package dev.omalauncher.pp.ui.voice

import android.graphics.Canvas
import android.graphics.Paint
import dev.omalauncher.pp.ui.terminal.AsciiArt
import dev.omalauncher.pp.ui.terminal.gradient
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

internal class OrbArt(
    side: Int,
) : AsciiArt(side, side, 1f) {
    var fill = 0f
    var loud = 0f
    var wobble = 0f
    var swell = 0f
    var glow = 0f
    var drift = 0f
    var ripple = 0f
    var turn = 0f
    var hollow = 0f
    var listening = false
    var working = false
    var pulses = FloatArray(0)
    var pulseCount = 0
    var scale = 1f

    val under: AsciiArt = Layer(side)

    private val reach = (cols / 2f - 0.5f) * REACH

    val sphere get() = reach * scale * CORE

    val outer get() = reach * scale

    override fun frame(t: Float) {
        clear()
        under.chars.fill(' ')
        val outer = reach * scale
        val core = outer * CORE * (1f + 0.035f * swell)
        val a = wobble + 0.04f * loud
        val spin = turn * DEG
        val lx = if (working) cos(spin) * 0.75f else -0.5f
        val ly = if (working) sin(spin) * 0.45f - 0.35f else -0.6f
        val lz = sqrt(max(0f, 1f - lx * lx - ly * ly))
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val px = dx(x)
                val py = dy(y)
                val d = sqrt(px * px + py * py)
                if (d > outer + 0.5f) continue
                val angle = atan2(py, px)
                val edge = core * (1f + a * (0.6f * sin(3f * angle + 2f * drift) + 0.4f * sin(5f * angle - drift)))
                var level = 0f
                var char = ' '
                var body = -1f
                if (d < edge) {
                    val nx = px / edge
                    val ny = py / edge
                    val nz = sqrt(max(0f, 1f - nx * nx - ny * ny))
                    val shine = if (listening) loud * 0.2f * sin(d * 0.6f - drift * 6f) else 0f
                    val lit = (max(0f, nx * lx + ny * ly + nz * lz) + shine).coerceIn(0f, 1f)
                    val solid = fill * (0.08f + 0.92f * lit)
                    val shell = ((d / edge - 1f) / (SHELL * (1f + 1.5f * loud)) + 1f).coerceIn(0f, 1f)
                    val open = fill * (0.05f + shell * shell * (0.6f + 0.4f * loud) * (0.75f + 0.25f * lit))
                    level = (solid + (open - solid) * hollow).coerceAtMost(1f)
                    body = level
                }
                val rim = 1f - abs(d - core) / RING
                if (rim > 0f) {
                    val ring = (1f - fill) * 0.5f * rim
                    if (ring > level) {
                        level = ring
                        char = '▒'
                    }
                }
                if (d >= edge && glow > HAZE) {
                    val haze = (glow - HAZE) * (1f - (d - edge) / (HALO * RING))
                    if (haze > level && (x + y) % 2 == 0) {
                        level = haze
                        char = '░'
                    }
                }
                if (listening) {
                    for (k in 0..1) {
                        val p = (ripple + k * 0.5f) % 1f
                        val near = 1f - abs(d - (outer - (outer - core) * p)) / RING
                        val wave = near * 6.75f * p * p * (1f - p) * (0.25f + 0.55f * loud)
                        if (wave > level) {
                            level = wave
                            char = ' '
                        }
                    }
                }
                for (i in 0 until pulseCount) {
                    val p = pulses[i]
                    val near = 1f - abs(d - (core + (outer - core) * p)) / RING
                    val wave = near * 0.8f * (1f - p) * (1f - p)
                    if (wave > level) {
                        level = wave
                        char = ' '
                    }
                }
                if (working) {
                    val near = 1f - abs(d - outer * SPINNER) / RING
                    if (near > 0f) {
                        val behind = ((spin - angle) % TAU + TAU) % TAU
                        if (behind < TAIL) {
                            val head = near * (1f - behind / TAIL)
                            if (head > level) {
                                level = head
                                char = ' '
                            }
                        }
                    }
                }
                if (level <= 0.02f) continue
                when {
                    level == body -> dither(x, y, level)
                    char != ' ' -> put(x, y, char, level)
                    else -> put(x, y, BLOCKS[(level * BLOCKS.length).toInt().coerceAtMost(BLOCKS.length - 1)], level)
                }
            }
        }
    }

    private fun dither(
        x: Int,
        y: Int,
        level: Float,
    ) {
        val scaled = level * BANDS
        val band = scaled.toInt().coerceAtMost(BANDS - 1)
        val i = y * cols + x
        if (band > 0) {
            under.chars[i] = BLOCKS.last()
            under.light[i] = band / BANDS.toFloat()
        }
        val step = ((scaled - band) * BLOCKS.length + 0.5f).toInt()
        if (step > 0) put(x, y, BLOCKS[step - 1], (band + 1) / BANDS.toFloat())
    }

    private class Layer(
        side: Int,
    ) : AsciiArt(side, side, 1f) {
        override fun frame(t: Float) = Unit
    }

    private companion object {
        const val BANDS = 5
        const val REACH = 0.9f
        const val CORE = 0.8f
        const val SHELL = 0.18f
        const val SPINNER = 0.92f
        const val RING = 0.5f
        const val HAZE = 0.1f
        const val HALO = 5f
        const val TAU = 6.2831855f
        const val DEG = TAU / 360f
        const val TAIL = TAU * 0.7f
    }
}

internal class OrbPixels(
    private val cell: Float,
    private val layers: List<AsciiArt>,
) {
    private val paint = Paint()
    private var verts = FloatArray(0)
    private var colors = IntArray(0)

    fun draw(
        canvas: Canvas,
        left: Float,
        top: Float,
        ramp: List<Int>,
    ) {
        val most = layers.sumOf { it.chars.size } * DOTS
        if (colors.size < most * 6) {
            verts = FloatArray(most * 12)
            colors = IntArray(most * 6)
        }
        val dot = cell / 2
        var quads = 0
        for (layer in layers) {
            for (i in layer.chars.indices) {
                val k = BLOCKS.indexOf(layer.chars[i])
                if (k < 0) continue
                val color = gradient(ramp, layer.light[i])
                val x0 = left + i % layer.cols * cell
                val y0 = top + i / layer.cols * cell
                for (d in 0 until DOTS) {
                    if (BAYER[d] > k) continue
                    val l = x0 + d % 2 * dot
                    val t = y0 + d / 2 * dot
                    val r = l + dot
                    val b = t + dot
                    val v = quads * 12
                    verts[v] = l; verts[v + 1] = t; verts[v + 2] = r; verts[v + 3] = t; verts[v + 4] = l; verts[v + 5] = b
                    verts[v + 6] = r; verts[v + 7] = t; verts[v + 8] = r; verts[v + 9] = b; verts[v + 10] = l; verts[v + 11] = b
                    colors.fill(color, quads * 6, quads * 6 + 6)
                    quads++
                }
            }
        }
        if (quads == 0) return
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, quads * 12, verts, 0, null, 0, colors, 0, null, 0, 0, paint)
    }

    private companion object {
        const val DOTS = 4
        val BAYER = intArrayOf(0, 2, 3, 1)
    }
}

private const val BLOCKS = "░▒▓█"
