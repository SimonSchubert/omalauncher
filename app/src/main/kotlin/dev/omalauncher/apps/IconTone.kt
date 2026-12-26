package dev.omalauncher.apps

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal class IconTone(
    val argb: Int,
    val hue: Double?,
    val light: Double,
)

private const val BUCKETS = 24
private const val GREY_BELOW_CHROMA = 0.16
private const val MIN_COLOURED_TENTHS = 1

internal fun iconTone(pixels: IntArray): IconTone? {
    val weight = DoubleArray(BUCKETS)
    var opaque = 0
    var coloured = 0
    var greyR = 0.0
    var greyG = 0.0
    var greyB = 0.0
    for (p in pixels) {
        if ((p ushr 24) < 128) continue
        opaque++
        val r = (p shr 16 and 0xff) / 255.0
        val g = (p shr 8 and 0xff) / 255.0
        val b = (p and 0xff) / 255.0
        greyR += r
        greyG += g
        greyB += b
        val chroma = maxOf(r, g, b) - minOf(r, g, b)
        if (chroma < GREY_BELOW_CHROMA) continue
        coloured++
        weight[(hueOf(r, g, b) / (360.0 / BUCKETS)).toInt() % BUCKETS] += chroma
    }
    if (opaque == 0) return null
    if (coloured * 10 < opaque * MIN_COLOURED_TENTHS) {
        val r = greyR / opaque
        val g = greyG / opaque
        val b = greyB / opaque
        return IconTone(argbOf(r, g, b), null, (maxOf(r, g, b) + minOf(r, g, b)) / 2)
    }
    val bucketWithNeighbours = (0 until BUCKETS).maxBy { weight[it] * 2 + weight[(it + 1) % BUCKETS] + weight[(it + BUCKETS - 1) % BUCKETS] }
    var sr = 0.0
    var sg = 0.0
    var sb = 0.0
    var sx = 0.0
    var sy = 0.0
    var sw = 0.0
    for (p in pixels) {
        if ((p ushr 24) < 128) continue
        val r = (p shr 16 and 0xff) / 255.0
        val g = (p shr 8 and 0xff) / 255.0
        val b = (p and 0xff) / 255.0
        val chroma = maxOf(r, g, b) - minOf(r, g, b)
        if (chroma < GREY_BELOW_CHROMA) continue
        val h = hueOf(r, g, b)
        val bucket = (h / (360.0 / BUCKETS)).toInt() % BUCKETS
        if (abs((bucket - bucketWithNeighbours + BUCKETS + BUCKETS / 2) % BUCKETS - BUCKETS / 2) > 1) continue
        sr += r * chroma
        sg += g * chroma
        sb += b * chroma
        sx += cos(Math.toRadians(h)) * chroma
        sy += sin(Math.toRadians(h)) * chroma
        sw += chroma
    }
    val r = sr / sw
    val g = sg / sw
    val b = sb / sw
    val hue = (Math.toDegrees(atan2(sy, sx)) + 360) % 360
    return IconTone(argbOf(r, g, b), Math.round(hue * 10) / 10.0, (maxOf(r, g, b) + minOf(r, g, b)) / 2)
}

private fun hueOf(
    r: Double,
    g: Double,
    b: Double,
): Double {
    val max = maxOf(r, g, b)
    val c = max - minOf(r, g, b)
    if (c == 0.0) return 0.0
    val h =
        when (max) {
            r -> ((g - b) / c).mod(6.0)
            g -> (b - r) / c + 2
            else -> (r - g) / c + 4
        }
    return h * 60
}

private fun argbOf(
    r: Double,
    g: Double,
    b: Double,
) = (0xff shl 24) or ((r * 255).roundToInt() shl 16) or ((g * 255).roundToInt() shl 8) or (b * 255).roundToInt()

private val tones = WeakHashMap<ImageBitmap, IconTone?>()

internal fun toneOfIconAt32px(icon: ImageBitmap): IconTone? =
    synchronized(tones) {
        if (icon in tones) return tones[icon]
        val small = Bitmap.createScaledBitmap(icon.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }, 32, 32, true)
        val pixels = IntArray(32 * 32)
        small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        iconTone(pixels).also { tones[icon] = it }
    }
