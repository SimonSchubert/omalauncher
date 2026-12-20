package dev.omalauncher.pp.graphics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.createBitmap

fun iconMask(
    drawable: Drawable,
    size: Int,
): Bitmap {
    val bmp = createBitmap(size, size)
    val canvas = Canvas(bmp)
    val adaptive = drawable as? AdaptiveIconDrawable
    val mono = if (Build.VERSION.SDK_INT >= 33) adaptive?.monochrome else null
    val layer = mono ?: adaptive?.foreground
    if (layer != null) {
        // Adaptive layers are 108dp with a 72dp safe zone; scale so the safe zone fills the bitmap.
        val inset = size / 4
        layer.setBounds(-inset, -inset, size + inset, size + inset)
        layer.draw(canvas)
    } else {
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
    }
    if (mono == null) brightnessToAlpha(bmp)
    return bmp.extractAlpha().also { bmp.recycle() }
}

fun bitmapMask(source: Bitmap): Bitmap {
    val bmp = source.copy(Bitmap.Config.ARGB_8888, true)
    brightnessToAlpha(bmp)
    return bmp.extractAlpha().also { bmp.recycle() }
}

/** A black logo has no brightness to scale (Revolut's shortcuts: a black arrow on a white backdrop). */
private fun brightnessToAlpha(bmp: Bitmap) {
    val w = bmp.width
    val h = bmp.height
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    val changed =
        when (PixelsNative.iconMask(pixels, BLACK_LOGO)) {
            1 -> true
            0 -> false
            else -> brightnessToAlpha(pixels)
        }
    if (changed) bmp.setPixels(pixels, 0, w, 0, 0, w, h)
}

/** cpp/pixels.c does the same. */
internal fun brightnessToAlpha(pixels: IntArray): Boolean {
    val values = IntArray(pixels.size)
    var max = 1
    for (i in pixels.indices) {
        val p = pixels[i]
        val lum = (0.3 * ((p shr 16) and 0xff) + 0.59 * ((p shr 8) and 0xff) + 0.11 * (p and 0xff)).toInt()
        val v = (p ushr 24) * lum / 255
        values[i] = v
        if (v > max) max = v
    }
    if (max < BLACK_LOGO) return false
    for (i in pixels.indices) pixels[i] = ((values[i] * 255 / max) shl 24) or 0xffffff
    return true
}

internal const val BLACK_LOGO = 16
