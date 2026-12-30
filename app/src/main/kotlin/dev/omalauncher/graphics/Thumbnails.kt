package dev.omalauncher.graphics

import android.util.LruCache
import androidx.annotation.WorkerThread
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

object Thumbnails {
    private class Entry(
        val stamp: Pair<Long, Long>,
        val image: ImageBitmap,
    )

    private const val MAX_BYTES = 24 * 1024 * 1024

    private val cache =
        object : LruCache<String, Entry>(MAX_BYTES) {
            override fun sizeOf(
                key: String,
                value: Entry,
            ) = value.image.width * value.image.height * 4
        }

    private fun key(
        name: String,
        width: Int,
    ) = "$width:$name"

    fun cached(
        name: String,
        width: Int,
    ): ImageBitmap? = cache.get(key(name, width))?.image

    @WorkerThread
    fun load(
        name: String,
        file: File,
        width: Int,
    ): ImageBitmap? {
        val stamp = file.lastModified() to file.length()
        cache.get(key(name, width))?.takeIf { it.stamp == stamp }?.let { return it.image }
        val image = decodeSampled(file, width, 0, MAX_BYTES.toLong())?.asImageBitmap()
        if (image == null) cache.remove(key(name, width)) else cache.put(key(name, width), Entry(stamp, image))
        return image
    }
}
