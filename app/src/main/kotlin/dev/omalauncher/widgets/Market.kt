package dev.omalauncher.widgets

import androidx.annotation.WorkerThread
import androidx.core.graphics.scale
import dev.omalauncher.widgets.lang.sha256Hex
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.omalauncher.R
import dev.omalauncher.net.httpGet
import dev.omalauncher.graphics.decodeImageIcon
import dev.omalauncher.graphics.decodeSampled
import dev.omalauncher.graphics.decodeSvgIcon
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.mapEntries
import dev.omalauncher.upgrade.strings
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.market.Catalog
import dev.omalauncher.widgets.market.CatalogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

data class StoreMessage(
    @StringRes val text: Int,
    val arg: String? = null,
)

sealed interface StoreSource {
    data class Loaded(
        val files: List<SourceFile>,
    ) : StoreSource

    data class Failed(
        val message: StoreMessage,
    ) : StoreSource
}

data class SourceFile(
    val name: String,
    val text: String,
)

@WorkerThread
internal fun reviewedSource(
    e: CatalogEntry,
    get: (String) -> ByteArray,
): StoreSource {
    val files =
        e.files.map { (path, sha256) ->
            val name = path.substringAfterLast('/')
            val bytes = runCatching { get(path) }.getOrNull() ?: return StoreSource.Failed(StoreMessage(R.string.store_share_unreadable, name))
            if (sha256Hex(bytes) != sha256) return StoreSource.Failed(StoreMessage(R.string.store_download_mismatch))
            SourceFile(name, bytes.decodeToString())
        }
    return StoreSource.Loaded(files)
}

@WorkerThread
internal fun reviewedWallpaper(
    bytes: ByteArray,
    sha256: String?,
): Program? {
    if (sha256Hex(bytes) != sha256) return null
    return runCatching { Compiler.compile(bytes.decodeToString()) }.getOrNull()?.takeIf { it.kind == OwlKind.Wallpaper }
}

class Market(
    private val engine: WidgetEngine,
    val kind: OwlKind,
    val drawings: StoreDrawings? = null,
) {
    companion object {
        const val REPO = "SimonSchubert/omarchy-widgets"

        /** Where the store repo's CI publishes index.json, faces.json, apps.json and the reviewed files. */
        const val BASE = "https://simonschubert.github.io/omarchy-widgets/"

        private const val VERSION = 1

        private const val PREVIEW_BYTES = 32L shl 20

        private const val FETCHED_BYTES = 8L shl 20

        private const val IMAGE_RETRY_MS = 5 * 60 * 1000L

        private const val STALE_MS = 60 * 60 * 1000L

        val STORE_LANGUAGES_TXT = setOf("de", "es", "id", "pt", "ru", "tr", "zh")

        fun catalogPath(
            file: String,
            locale: Locale,
        ): String = locale.toLanguageTag().substringBefore('-').let { if (it in STORE_LANGUAGES_TXT) "$it/$file" else file }

        fun fetchCatalog(
            file: String,
            locale: Locale,
            get: (String) -> ByteArray,
        ): ByteArray {
            val path = catalogPath(file, locale)
            return try {
                get(path)
            } catch (e: Exception) {
                if (path == file || !isNotFound(e)) throw e
                get(file)
            }
        }

        private fun isNotFound(e: Exception) = e.message?.startsWith("HTTP 404") == true
    }

    data class Installed(
        val id: String,
        val file: String,
        val version: String,
        val commands: List<String>,
        val requires: Map<String, List<String>>,
        /** The installed file's SHA-256; null in records kept before it was. */
        val sha256: String? = null,
        /** A face's other pages; none in records kept before faces had pages. */
        val pages: List<PageFile> = emptyList(),
    ) {
        val files get() = listOf(PageFile(file, sha256)) + pages
    }

    data class PageFile(
        val file: String,
        val sha256: String?,
    )

    var entries by mutableStateOf<List<CatalogEntry>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<StoreMessage?>(null)
        private set

    var refreshedAt = 0L
        private set
    val busy = mutableStateMapOf<String, Int>()
    val installed = mutableStateMapOf<String, Installed>()
    private val previews = StoreImages(PREVIEW_BYTES, FETCHED_BYTES, IMAGE_RETRY_MS)
    private val icons = HashMap<Pair<String, Int>, ImageBitmap?>()
    private val catalog = if (kind == OwlKind.Widget) "index.json" else "${kind.word}s.json"

    /** Each kind keeps its own records: an app and a widget may share an id. */
    private val record get() = File(engine.dir, if (kind == OwlKind.Widget) ".market.json" else ".market-${kind.word}s.json")

    suspend fun refresh() {
        if (loading) return
        loading = true
        error = null
        try {
            entries = withContext(Dispatchers.IO) { Catalog.parse(String(fetchCatalog(catalog, Locale.getDefault()) { httpGet(BASE + it) }), "${kind.word}s") }
            refreshedAt = System.currentTimeMillis()
        } catch (e: Exception) {
            // A catalog the store doesn't publish yet (faces.json, before the first face) is an empty one.
            if (isNotFound(e)) {
                entries = emptyList()
                refreshedAt = System.currentTimeMillis()
                return
            }
            error = StoreMessage(R.string.store_load_failed, e.message ?: e.toString())
        } finally {
            loading = false
        }
    }

    suspend fun refreshIfStale() {
        if (System.currentTimeMillis() - refreshedAt >= STALE_MS) refresh()
    }

    /** A face's later pages add `.2`, …, which no name can end with, so they never take another's file. */
    fun fileFor(
        e: CatalogEntry,
        n: Int = 1,
    ) = (if (kind == OwlKind.Widget) "market-" else "market-${kind.word}-") + "${e.author}-${e.id.substringAfter('/')}" + (if (n > 1) ".$n" else "") + ".owl"

    private var removals by mutableIntStateOf(0)

    fun installedVersion(e: CatalogEntry): Installed? =
        installed[e.id]?.takeIf { i -> removals >= 0 && i.files.any { File(engine.dir, it.file).exists() } }

    private fun pageFiles(e: CatalogEntry): List<String> {
        val i = installed[e.id]
        return (1..1 + e.pages.size).map { n -> i?.files?.getOrNull(n - 1)?.file ?: fileFor(e, n) }
    }

    fun missingPages(e: CatalogEntry): Int = if (installedVersion(e) == null) 0 else pageFiles(e).count { !File(engine.dir, it).exists() }

    fun hasUpdate(e: CatalogEntry) = e.supported && installedVersion(e)?.let { Catalog.compareVersions(e.version, it.version) > 0 } == true

    val updates get() = entries.filter { hasUpdate(it) }

    private val editedFiles = ConcurrentHashMap<String, Pair<Pair<Long, Long>, Boolean>>()

    /** One installed before installs were recorded with their hash counts as edited. */
    fun edited(e: CatalogEntry): Boolean {
        val i = installedVersion(e) ?: return false
        return i.files.any { page -> File(engine.dir, page.file).exists() && edited(page) }
    }

    private fun edited(page: PageFile): Boolean {
        val sha = page.sha256 ?: return true
        val file = File(engine.dir, page.file)
        val stamp = file.length() to file.lastModified()
        editedFiles[page.file]?.takeIf { it.first == stamp }?.let { return it.second }
        val edited = runCatching { sha256Hex(file.readBytes()) != sha }.getOrDefault(true)
        editedFiles[page.file] = stamp to edited
        return edited
    }

    fun remove(e: CatalogEntry) {
        val names = installedVersion(e)?.files?.map { it.file }?.toSet() ?: return
        for (spec in engine.specs.filter { it.file.name in names }) engine.removeWidget(spec)
        removals++
    }

    fun changedSinceApproval(e: CatalogEntry) = installedVersion(e)?.let { it.commands != e.commands || it.requires != e.requires } == true

    suspend fun install(
        e: CatalogEntry,
        page: Int,
    ): StoreMessage? {
        val update = installedVersion(e) != null
        return put(e, page, if (update) R.string.store_updating else R.string.store_installing) { exists -> !update || exists }
    }

    suspend fun addPages(e: CatalogEntry): StoreMessage? = put(e, 0, R.string.store_adding_pages) { exists -> !exists }

    private suspend fun put(
        e: CatalogEntry,
        page: Int,
        @StringRes status: Int,
        which: (Boolean) -> Boolean,
    ): StoreMessage? {
        busy[e.id] = status
        try {
            val names = pageFiles(e)
            val exists = withContext(Dispatchers.IO) { names.map { File(engine.dir, it).exists() } }
            val picked = names.indices.filter { which(exists[it]) }
            val bytes =
                withContext(Dispatchers.IO) {
                    picked.associateWith { n -> httpGet(BASE + e.files[n].path) }
                }
            if (bytes.any { (n, b) -> sha256Hex(b) != e.files[n].sha256 }) return StoreMessage(R.string.store_download_mismatch)
            val fresh = picked.filter { !exists[it] }
            if (kind == OwlKind.Widget) for (n in fresh) engine.setPage(names[n], page)
            if (kind == OwlKind.Face && fresh.isNotEmpty()) {
                val placed = names.indices.filter { exists[it] || it in picked }
                val left = engine.newFacePage() - placed.size + 1
                for ((k, n) in placed.withIndex()) engine.placeOnPage(names[n], left + k)
            }
            val written = ArrayList<Int>()
            try {
                withContext(Dispatchers.IO) {
                    for (n in picked) {
                        engine.installDependenciesWhenLoaded(names[n])
                        engine.write(names[n], bytes.getValue(n))
                        written += n
                    }
                }
            } finally {
                if (written.isNotEmpty()) record(e, names, written)
            }
            return null
        } catch (x: Exception) {
            return StoreMessage(R.string.store_install_failed, x.message ?: x.toString())
        } finally {
            busy.remove(e.id)
        }
    }

    private fun record(
        e: CatalogEntry,
        names: List<String>,
        written: List<Int>,
    ) {
        val old = installed[e.id]?.files
        val files =
            names.mapIndexed { n, name ->
                // A kept page's null hash stays null: installed before hashes were kept, it may be edited.
                val kept = old?.getOrNull(n)?.takeIf { it.file == name }
                PageFile(name, if (n in written || kept == null) e.files[n].sha256 else kept.sha256)
            }
        installed[e.id] = Installed(e.id, files[0].file, e.version, e.commands, e.requires, files[0].sha256, files.drop(1))
        save()
    }

    suspend fun preview(
        e: CatalogEntry,
        theme: String?,
        look: String? = null,
    ): ImageBitmap? = drawn(e, look, "") { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: e.previewFor(theme)?.let { image(it) }

    fun drawnLook(
        e: CatalogEntry,
        look: String,
    ): String? = look.takeIf { drawings?.draws(e) == true }

    fun drawnScreens(e: CatalogEntry): Int = e.previewData?.screens?.takeIf { drawings?.draws(e, it) == true } ?: 0

    suspend fun drawnScreen(
        e: CatalogEntry,
        screen: Int,
        look: String,
        minHeight: Int? = null,
    ): ImageBitmap? =
        drawn(e, look, minHeight?.let { "#h$it" }.orEmpty(), screen) { b ->
            if (minHeight == null) BitmapFactory.decodeByteArray(b, 0, b.size) else decodeSampled(b, 1, minHeight)
        }

    private suspend fun drawn(
        e: CatalogEntry,
        look: String?,
        shape: String,
        shot: Int = 0,
        decode: (ByteArray) -> Bitmap?,
    ): ImageBitmap? {
        val drawings = drawings ?: return null
        if (look == null || !drawings.draws(e, shot)) return null
        val key = "drawn/${drawings.fileOf(e, look, shot).name}$shape"
        previews.decoded(key)?.let { return it }
        val file = drawings.picture(e, look, shot) ?: return null
        return withContext(Dispatchers.IO) { runCatching { decode(file.readBytes())?.asImageBitmap() }.getOrNull()?.also { previews.decoded(key, it) } }
    }

    fun decodedImage(
        path: String,
        minHeight: Int? = null,
    ): ImageBitmap? = previews.decoded(imageKey(path, minHeight))

    suspend fun image(
        path: String,
        minHeight: Int? = null,
    ): ImageBitmap? {
        val key = imageKey(path, minHeight)
        previews.decoded(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            bytes(path)
                ?.let { b ->
                    runCatching { (if (minHeight == null) BitmapFactory.decodeByteArray(b, 0, b.size) else decodeSampled(b, 1, minHeight))?.asImageBitmap() }.getOrNull()
                }
                ?.also { previews.decoded(key, it) }
        }
    }

    suspend fun wallpaperToPlay(e: CatalogEntry): Program? {
        if (kind != OwlKind.Wallpaper || !e.supported) return null
        return withContext(Dispatchers.IO) { runCatching { httpGet(BASE + e.path) }.getOrNull()?.let { reviewedWallpaper(it, e.sha256) } }
    }

    suspend fun source(e: CatalogEntry): StoreSource = withContext(Dispatchers.IO) { reviewedSource(e) { httpGet(BASE + it) } }

    private fun imageKey(
        path: String,
        minHeight: Int?,
    ) = if (minHeight == null) path else "$path#h$minHeight"

    suspend fun thumbnail(
        e: CatalogEntry,
        theme: String?,
        width: Int,
        height: Int,
        top: Float?,
        look: String? = null,
    ): ImageBitmap? {
        if (top == null) drawn(e, look, "#$width:$height") { decodeThumbnail(it, width, height, null) }?.let { return it }
        val path = e.previewFor(theme) ?: return null
        val key = "$path#$width:$height:$top"
        previews.decoded(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            bytes(path)
                ?.let { runCatching { decodeThumbnail(it, width, height, top)?.asImageBitmap() }.getOrNull() }
                ?.also { previews.decoded(key, it) }
        }
    }

    private fun bytes(path: String): ByteArray? =
        previews.fetched(path) ?: if (previews.mayFetch(path)) runCatching { httpGet(BASE + path) }.getOrNull().also { previews.fetched(path, it) } else null

    suspend fun icon(
        e: CatalogEntry,
        size: Int,
        accent: Int,
    ): ImageBitmap? {
        val key = (e.icon ?: e.iconFile ?: return null) to (if (e.icon != null) accent else 0)
        synchronized(icons) { if (key in icons) return icons[key] }
        val img =
            withContext(Dispatchers.IO) {
                runCatching {
                    if (e.icon != null) decodeSvgIcon(e.icon!!, size, accent) else decodeImageIcon(httpGet(BASE + e.iconFile), size)
                }.getOrNull()?.asImageBitmap()
            }
        synchronized(icons) { icons[key] = img }
        return img
    }

    private var loaded = false

    @WorkerThread
    @Synchronized
    fun load() {
        if (loaded) return
        loaded = true
        val data = Versioned.readFile(record, VERSION) ?: return
        installed.putAll(
            data.mapEntries { id, f ->
                Installed(
                    id = id,
                    file = f.getString("file"),
                    version = f.getString("version"),
                    commands = f.optJSONArray("commands")?.strings().orEmpty(),
                    requires = f.optJSONObject("requires")?.let { r -> r.keys().asSequence().associateWith { r.optJSONArray(it)?.strings().orEmpty() } }.orEmpty(),
                    sha256 = f.optString("sha256").ifEmpty { null },
                    pages =
                        f.optJSONArray("pages")?.let { a ->
                            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { p -> PageFile(p.getString("file"), p.optString("sha256").ifEmpty { null }) }
                        }.orEmpty(),
                )
            },
        )
    }

    private fun save() {
        val data = JSONObject()
        for (i in installed.values) {
            data.put(
                i.id,
                JSONObject()
                    .put("file", i.file)
                    .put("version", i.version)
                    .put("commands", JSONArray(i.commands))
                    .put("requires", JSONObject(i.requires.mapValues { JSONArray(it.value) } as Map<*, *>))
                    .apply { i.sha256?.let { put("sha256", it) } }
                    .apply {
                        if (i.pages.isNotEmpty()) {
                            put("pages", JSONArray(i.pages.map { p -> JSONObject().put("file", p.file).apply { p.sha256?.let { put("sha256", it) } } }))
                        }
                    },
            )
        }
        runCatching { Versioned.writeFile(record, VERSION, data) }
    }
}

private fun decodeThumbnail(
    bytes: ByteArray,
    width: Int,
    height: Int,
    top: Float?,
): Bitmap? {
    // The form without isShareable is API 31+; this one works from 29 (it's ignored either way).
    @Suppress("DEPRECATION")
    val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
    try {
        val w = decoder.width
        val h = top?.let { minOf(decoder.height, (w * it).toInt().coerceAtLeast(1)) } ?: decoder.height
        val scale = minOf(1f, width.toFloat() / w, if (top == null) height.toFloat() / h else 1f)
        val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (w / (opts.inSampleSize * 2) >= w * scale) opts.inSampleSize *= 2
        val region = decoder.decodeRegion(Rect(0, 0, w, h), opts) ?: return null
        val tw = (w * scale).toInt().coerceAtLeast(1)
        val th = (h * scale).toInt().coerceAtLeast(1)
        if (region.width == tw && region.height == th) return region
        return region.scale(tw, th).also { if (it !== region) region.recycle() }
    } finally {
        decoder.recycle()
    }
}

internal class StoreImages(
    private val maxBytes: Long,
    private val maxFetchedBytes: Long,
    private val retryMs: Long,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val fetched = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var fetchedBytes = 0L
    private val failed = HashMap<String, Long>()

    private val decoded = LinkedHashMap<String, ImageBitmap>(16, 0.75f, true)
    private var decodedBytes = 0L

    private val ImageBitmap.bytes get() = width.toLong() * height * 4

    @Synchronized fun fetched(path: String): ByteArray? = fetched[path]

    @Synchronized fun mayFetch(path: String) = path !in fetched && failed[path]?.let { now() - it >= retryMs } != false

    @Synchronized fun fetched(
        path: String,
        bytes: ByteArray?,
    ) {
        if (bytes == null) {
            failed[path] = now()
            return
        }
        failed.remove(path)
        fetched.put(path, bytes)?.let { fetchedBytes -= it.size }
        fetchedBytes += bytes.size
        val eldest = fetched.values.iterator()
        while (fetchedBytes > maxFetchedBytes && fetched.size > 1) {
            fetchedBytes -= eldest.next().size
            eldest.remove()
        }
    }

    @Synchronized fun decoded(path: String) = decoded[path]

    @Synchronized fun decoded(
        path: String,
        image: ImageBitmap,
    ) {
        decoded.put(path, image)?.let { decodedBytes -= it.bytes }
        decodedBytes += image.bytes
        val eldest = decoded.values.iterator()
        while (decodedBytes > maxBytes && decoded.size > 1) {
            decodedBytes -= eldest.next().bytes
            eldest.remove()
        }
    }
}
