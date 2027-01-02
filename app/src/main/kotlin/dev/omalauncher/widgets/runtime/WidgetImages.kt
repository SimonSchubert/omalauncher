package dev.omalauncher.widgets.runtime

import androidx.annotation.MainThread
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.asImageBitmap
import dev.omalauncher.graphics.decodeSampled
import dev.omalauncher.widgets.lang.Program
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class WidgetImages(
    private val program: Program,
    private val services: Services,
    private val report: (String) -> Unit,
    private val retract: (String) -> Unit = {},
    private val pickedFile: (String) -> File? = { null },
) {
    var scope: CoroutineScope? = null

    private val images = mutableStateMapOf<String, WidgetImage?>()

    private val stamps = ConcurrentHashMap<String, Long>()

    /** Main thread only. */
    private val requests = HashSet<String>()

    /** Main thread only. */
    private val used = HashMap<String, Long>()

    /** Main thread only. */
    private val shown = HashMap<String, Int>()

    /** Main thread only. */
    private val waiting = LinkedHashSet<String>()

    private var reportedFull = false

    fun show(src: String) {
        shown[src] = (shown[src] ?: 0) + 1
    }

    fun hide(src: String) {
        val n = (shown[src] ?: 1) - 1
        if (n > 0) {
            shown[src] = n
            return
        }
        shown.remove(src)
        waiting.remove(src)
        if (waiting.isEmpty()) return
        scope?.launch {
            delay(UNUSED_MS)
            for (w in waiting.toList()) {
                if (w !in shown || w in requests) {
                    waiting.remove(w)
                } else if (makeRoom(w)) {
                    waiting.remove(w)
                    requests.add(w)
                    load(w)
                }
            }
        }
    }

    @MainThread
    fun decoded() = requests.all { it in images }

    fun image(src: String): WidgetImage? {
        if (src.isEmpty()) return null
        if (src.startsWith("app:")) return services.appIcon(src.removePrefix("app:"))?.let { WidgetImage.Raster(it) }
        if (src.startsWith("icon:")) return services.launcherIcon(src.removePrefix("icon:"))?.let { WidgetImage.Raster(it) }
        if (src.startsWith("mask:")) return services.launcherMask(src.removePrefix("mask:"))?.let { WidgetImage.Raster(it) }
        if (src.startsWith("pixel:")) return services.pixelIcon(src.removePrefix("pixel:"))?.let { WidgetImage.Pixels(it) }
        if (src.startsWith("media:") || src.startsWith("notification:")) {
            val art = services.androidImage(src) ?: return null
            mediaArt?.takeIf { it.first === art }?.let { return it.second }
            return WidgetImage.Raster(art.asImageBitmap()).also { mediaArt = art to it }
        }
        used[src] = android.os.SystemClock.uptimeMillis()
        if (src !in requests) {
            // Not from inside a draw: that would write state while drawing.
            scope?.launch {
                if (src in requests) return@launch
                if (!makeRoom(src)) {
                    if (src in shown) waiting.add(src)
                    return@launch
                }
                requests.add(src)
                load(src)
            }
        }
        return images[src]
    }

    private fun makeRoom(src: String): Boolean {
        val vector = isVector(src)
        val kept = requests.filter { isVector(it) == vector }
        if (kept.size < if (vector) MAX_VECTORS else MAX_IMAGES) return true
        val now = android.os.SystemClock.uptimeMillis()
        if (used.size > 4 * MAX_VECTORS) used.keys.retainAll(requests + shown.keys)
        val unused = kept.filter { it !in shown && now - (used[it] ?: 0L) >= UNUSED_MS }.minByOrNull { used[it] ?: 0L }
        if (unused != null) {
            forget { it == unused }
            return true
        }
        if (!reportedFull) {
            reportedFull = true
            report("more than ${if (vector) MAX_VECTORS else MAX_IMAGES} ${if (vector) "SVGs" else "images"} on show at once: the rest aren't drawn")
        }
        return false
    }

    private fun isVector(src: String) = images[src]?.let { it is WidgetImage.Vector } ?: src.substringBefore('?').endsWith(".svg", ignoreCase = true)

    private fun forget(which: (String) -> Boolean) {
        val gone = requests.filter(which)
        requests.removeAll(gone.toSet())
        for (src in gone) {
            (images.remove(src) as? WidgetImage.Animated)?.stopAll()
            stamps.remove(src)
            used.remove(src)
        }
    }

    /** Main thread only. */
    private var mediaArt: Pair<Bitmap, WidgetImage.Raster>? = null

    private var checked = 0L

    /** Main thread only. */
    private val loading = HashSet<String>()

    private fun load(src: String) {
        val scope = scope ?: return
        scope.launch {
            if (!loading.add(src)) return@launch
            try {
                loadNow(src)
            } finally {
                loading.remove(src)
            }
        }
    }

    private suspend fun loadNow(src: String) {
        val remote = src.startsWith("https://")
        if (remote && images[src] != null) return
        val decoded =
            withContext(Dispatchers.IO) {
                val file =
                    when {
                        src.startsWith("asset:") || remote -> null
                        src.startsWith(PickedImages.PREFIX) -> pickedFile(src) ?: return@withContext Result.success(null)
                        else -> services.guestFile(src)
                    }
                val stamp = file?.lastModified() ?: 0L
                if (!remote && stamps[src] == stamp) return@withContext null
                stamps[src] = stamp
                Result.success(runCatching { decode(src, file) }.getOrNull())
            } ?: return
        val image = decoded.getOrNull()
        val failure = if (remote) "image '$src' couldn't be downloaded, or isn't an image" else "image '$src' couldn't be loaded"
        if (image == null) report(failure) else retract(failure)
        (images.put(src, image) as? WidgetImage.Animated)?.stopAll()
    }

    private suspend fun decode(
        src: String,
        file: File?,
    ): WidgetImage? {
        val bytes =
            when {
                file != null -> {
                    if (file.length() >= MAX_FILE_BYTES) return null
                    val head = ByteArray(64)
                    val n = file.inputStream().use { it.read(head) }
                    val prefix = if (n > 0) head.copyOf(n) else ByteArray(0)
                    if (n <= 0 || !isSvg(prefix)) {
                        if (program.level >= ANIMATED_LEVEL && isMaybeAnimated(prefix)) decodeAnimated(file, MAX_IMAGE_SIDE, MAX_IMAGE_BYTES.toLong())?.let { return it }
                        return raster(decodeSampled(file, MAX_IMAGE_SIDE / 2, maxBytes = MAX_IMAGE_BYTES.toLong()))
                    }
                    file.readBytes()
                }
                src.startsWith("https://") -> if (program.level < 8) return null else services.remoteFile(src)?.readBytes() ?: return null
                else -> program.asset(src.removePrefix("asset:")) ?: return null
            }
        if (isSvg(bytes)) return if (bytes.size <= MAX_SVG_BYTES) decodeSvg(bytes)?.let { WidgetImage.Vector(it) } else null
        if (program.level >= ANIMATED_LEVEL && isMaybeAnimated(bytes)) decodeAnimated(bytes, MAX_IMAGE_SIDE, MAX_IMAGE_BYTES.toLong())?.let { return it }
        val minSide = if (src.startsWith("https://")) MAX_IMAGE_SIDE / 2 else Int.MAX_VALUE
        return raster(decodeSampled(bytes, minSide, maxBytes = MAX_IMAGE_BYTES.toLong()))
    }

    // A small PNG can hold a huge flat image; drawing one over Android's limit throws on every frame.
    private fun raster(bitmap: Bitmap?) = bitmap?.takeIf { it.byteCount <= MAX_IMAGE_BYTES }?.let { WidgetImage.Raster(it.asImageBitmap()) }

    fun recheck(kind: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        val due = now - checked >= if (kind == "cmd" || kind == "file") 0 else if (kind == "stream") STREAM_RECHECK_MS else RECHECK_MS
        if (due) {
            checked = now
            for (src in requests) if (!src.startsWith("asset:")) load(src)
        }
    }

    private companion object {
        private const val RECHECK_MS = 5_000L

        private const val STREAM_RECHECK_MS = 1_000L

        private const val MAX_IMAGES = 64

        private const val ANIMATED_LEVEL = 31

        private const val UNUSED_MS = 2_000L

        private const val MAX_VECTORS = 128

        private const val MAX_SVG_BYTES = 1 shl 20

        private const val MAX_FILE_BYTES = 8 shl 20

        private const val MAX_IMAGE_SIDE = 1080

        /** Android refuses to draw a bitmap past 100 MB. */
        private const val MAX_IMAGE_BYTES = 32 shl 20
    }
}
