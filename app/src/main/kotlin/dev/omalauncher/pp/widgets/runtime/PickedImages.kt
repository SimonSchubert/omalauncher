package dev.omalauncher.pp.widgets.runtime

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.WorkerThread
import dev.omalauncher.pp.system.readUpTo
import dev.omalauncher.pp.widgets.lang.Lst
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import java.io.File
import java.io.OutputStream
import java.security.SecureRandom
import kotlin.math.max
import kotlin.math.roundToInt

class PickedImages(
    private val dir: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun file(src: String): File? {
        val name = src.removePrefix(PREFIX).takeIf { src.startsWith(PREFIX) && NAME.matches(it) } ?: return null
        return File(dir, name).takeIf { it.isFile }
    }

    @WorkerThread
    fun add(
        ext: String,
        write: (OutputStream) -> Unit,
    ): String? {
        dir.mkdirs()
        val name = "${randomHex()}.$ext"
        val part = File(dir, "$name.part")
        return try {
            part.outputStream().use(write)
            if (part.length() == 0L || !part.renameTo(File(dir, name))) null else PREFIX + name
        } catch (e: Exception) {
            null
        } finally {
            part.delete()
        }
    }

    @WorkerThread
    fun sweep(kept: Set<String>) {
        val old = now() - UNKEPT_MS
        for (f in dir.listFiles().orEmpty()) {
            if (f.lastModified() < old && PREFIX + f.name !in kept) f.delete()
        }
    }

    private fun randomHex(): String {
        val bytes = ByteArray(8)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PREFIX = "picked:"

        private val NAME = Regex("[0-9a-f]{16}\\.(webp|gif)")

        const val UNKEPT_MS = 24 * 60 * 60 * 1000L

        private val random = SecureRandom()

        fun mentioned(
            values: Iterable<Value>,
            into: MutableSet<String> = HashSet(),
        ): Set<String> {
            for (v in values) {
                when (v) {
                    is Str -> if (v.v.startsWith(PREFIX)) into += v.v
                    is Lst -> mentioned(v.items, into)
                    is Obj -> mentioned(v.fields.values, into)
                    else -> {}
                }
            }
            return into
        }
    }
}

@WorkerThread
fun PickedImages.import(
    resolver: ContentResolver,
    uri: Uri,
): String? {
    val head = runCatching { resolver.openInputStream(uri)?.use { it.readUpTo(64) } }.getOrNull() ?: return null
    if (isMaybeAnimated(head) && isAnimated(resolver, uri)) {
        val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        if (size in 1..MAX_ANIMATED_BYTES) {
            val ext = if (head[0] == 'G'.code.toByte()) "gif" else "webp"
            add(ext) { out -> resolver.openInputStream(uri)?.use { it.copyTo(out) } }?.let { return it }
        }
    }
    val bitmap =
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val longest = max(info.size.width, info.size.height)
                if (longest > MAX_STILL_SIDE) {
                    val scale = MAX_STILL_SIDE.toDouble() / longest
                    decoder.setTargetSize(max(1, (info.size.width * scale).roundToInt()), max(1, (info.size.height * scale).roundToInt()))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (e: Exception) {
            return null
        }
    return try {
        add("webp") { out -> bitmap.compress(webp(), STILL_QUALITY, out) }
    } finally {
        bitmap.recycle()
    }
}

private fun isAnimated(
    resolver: ContentResolver,
    uri: Uri,
): Boolean {
    var animated = false
    try {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(resolver, uri)) { _, info, _ ->
            animated = info.isAnimated
            throw HeaderRead()
        }
    } catch (_: HeaderRead) {
    } catch (_: Exception) {
    }
    return animated
}

private class HeaderRead : Exception(null, null, false, false)

@Suppress("DEPRECATION")
private fun webp() = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

private const val MAX_STILL_SIDE = 2048

private const val STILL_QUALITY = 90

private const val MAX_ANIMATED_BYTES = 8L shl 20
