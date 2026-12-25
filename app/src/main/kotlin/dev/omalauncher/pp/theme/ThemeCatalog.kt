package dev.omalauncher.pp.theme

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.pp.R
import dev.omalauncher.pp.net.httpGet
import dev.omalauncher.pp.storage.LauncherData
import dev.omalauncher.pp.upgrade.writeAtomically
import dev.omalauncher.pp.widgets.Market
import dev.omalauncher.pp.widgets.lang.sha256Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.time.Instant

private const val TAG = "theme-catalog"

internal enum class ThemeSort { LISTED, NEWEST, RATING }

internal fun sortThemes(
    themes: List<CatalogTheme>,
    sort: ThemeSort,
): List<CatalogTheme> {
    if (sort == ThemeSort.LISTED) return themes
    fun value(theme: CatalogTheme) =
        when (sort) {
            ThemeSort.NEWEST -> theme.created
            ThemeSort.RATING -> theme.stars
            ThemeSort.LISTED -> null
        }
    return themes.sortedWith(compareBy<CatalogTheme> { value(it) == null }.thenByDescending { value(it) ?: 0 })
}

class CatalogTheme(
    val title: String,
    val repo: ThemeRepo,
    /** The marketplace's screenshots: [thumb] is 480 px wide, [preview] 1200. */
    val thumb: String,
    val preview: String,
    val created: Long? = null,
    val stars: Long? = null,
    val wallpapers: List<String>? = null,
    val bytes: Long? = null,
    val colorsFile: String? = "colors.toml",
)

class CatalogDetails(
    val colors: Map<String, String>?,
    val wallpapers: List<String>?,
    val bytes: Long?,
) {
    val isLight get() = colors?.get("mode") == "light"
}

/**
 * themes.omarchy.org, from the widget store's themes.json: its CI reads the marketplace's catalog and asks GitHub for each repo's
 * stars, creation date and files every few hours.
 */
class ThemeCatalog(
    private val cacheDir: File,
) {
    var entries by mutableStateOf<List<CatalogTheme>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<ThemeError?>(null)
        private set

    private val cached get() = File(cacheDir, "theme-catalog.json")
    private val images get() = File(cacheDir, "theme-previews")

    suspend fun refresh() {
        if (loading) return
        loading = true
        error = null
        try {
            if (entries.isEmpty()) entries = withContext(Dispatchers.IO) { readCached() }
            val json = withContext(Dispatchers.IO) { String(httpGet(CATALOG)) }
            val parsed = parse(json)
            if (parsed.isEmpty()) throw ThemeFailure(R.string.store_theme_page_changed)
            entries = parsed
            withContext(Dispatchers.IO) {
                writeAtomically(cached, json.toByteArray())
                // Launchers before themes.json kept their own copy of omarchy.org/themes.
                File(cacheDir, "theme-catalog.html").delete()
                LauncherData.deleteTree(File(cacheDir, "theme-catalog"))
            }
        } catch (e: Exception) {
            Log.w(TAG, "refresh failed", e)
            error = if (e is ThemeFailure) ThemeError(e.reason) else ThemeError(null, e.message ?: e.toString())
        } finally {
            loading = false
        }
    }

    private fun readCached() = runCatching { parse(cached.readText()) }.getOrDefault(emptyList())

    fun entryFor(repo: ThemeRepo): CatalogTheme? =
        entries
            .ifEmpty { readCached() }
            .firstOrNull { it.repo.label.equals(repo.label, ignoreCase = true) }

    private val wallpapers get() = File(cacheDir, "theme-wallpapers")

    suspend fun wallpaper(
        theme: CatalogTheme,
        path: String,
    ): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val repo = theme.repo
                val ext = path.substringAfterLast('.').lowercase()
                check(ext in IMAGE_EXTENSIONS) { "not an image: $path" }
                val file = File(wallpapers, sha256Hex("${repo.label.lowercase()}/$path".toByteArray()).take(32) + ".$ext")
                if (!file.isFile) {
                    val url = "https://raw.githubusercontent.com/${repo.owner}/${repo.repo}/HEAD/" + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                    writeAtomically(file, httpGet(url, readTimeout = 60_000))
                }
                file
            }.onFailure { Log.w(TAG, "no wallpaper $path for ${theme.title}", it) }.getOrNull()
        }

    suspend fun thumb(theme: CatalogTheme): File? = screenshot(theme, theme.thumb)

    suspend fun preview(theme: CatalogTheme): File? = screenshot(theme, theme.preview)

    private suspend fun screenshot(
        theme: CatalogTheme,
        url: String,
    ): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(images, checkNotNull(screenshotFile(url)) { "odd screenshot $url" })
                if (!file.isFile) writeAtomically(file, httpGet(url))
                file
            }.onFailure { Log.w(TAG, "no screenshot for ${theme.title}", it) }.getOrNull()
        }

    private val details = HashMap<String, CatalogDetails>()

    suspend fun details(theme: CatalogTheme): CatalogDetails =
        withContext(Dispatchers.IO) {
            val key = theme.repo.label.lowercase()
            synchronized(details) { details[key] }?.let { return@withContext it }
            val repo = theme.repo
            val colors =
                theme.colorsFile?.let { name ->
                    runCatching {
                        val text = String(httpGet("https://raw.githubusercontent.com/${repo.owner}/${repo.repo}/HEAD/$name"))
                        if (name == "colors.toml") ThemeColors.resolve(ThemeColors.parse(text)) else ThemeColors.fromAlacritty(text)?.let(ThemeColors::resolve)
                    }.onFailure { Log.w(TAG, "no colors for ${theme.title}", it) }.getOrNull()
                }
            val out = CatalogDetails(colors, theme.wallpapers, theme.bytes)
            if (colors != null || theme.colorsFile == null) synchronized(details) { details[key] = out }
            out
        }

    companion object {
        const val PAGE = "https://themes.omarchy.org/"
        private const val CATALOG = Market.BASE + "themes.json"
        private const val PREVIEWS = "https://cdn.themes.omarchy.org/v1/previews/"
        private val SCREENSHOT = Regex("^[A-Za-z0-9_-][A-Za-z0-9._-]*/[0-9a-f]+/[0-9]+\\.webp$")
        private val COLORS_FILES = setOf("colors.toml", "alacritty.toml")

        /** The cache's file name for a screenshot on the marketplace's CDN: theme, commit and width. Null for any other address. */
        fun screenshotFile(url: String): String? =
            url
                .takeIf { it.startsWith(PREVIEWS) }
                ?.removePrefix(PREVIEWS)
                ?.takeIf { SCREENSHOT.matches(it) }
                ?.replace('/', '-')

        /** themes.json, written by the widget store's tools/themes.py. */
        fun parse(json: String): List<CatalogTheme> {
            val themes = JSONObject(json).getJSONArray("themes")
            return (0 until themes.length())
                .mapNotNull { i -> runCatching { entry(themes.getJSONObject(i)) }.getOrNull() }
                .distinctBy { it.repo.label.lowercase() }
        }

        private fun entry(o: JSONObject): CatalogTheme? {
            val repo = ThemeRepo.parse(o.getString("repo")) ?: return null
            val thumb = o.getString("thumb").takeIf { screenshotFile(it) != null } ?: return null
            val preview = o.getString("preview").takeIf { screenshotFile(it) != null } ?: return null
            // "bytes" says its files were read; without it, its wallpapers and colors file are unknown.
            val read = o.has("bytes")
            val wallpapers =
                o.optJSONArray("wallpapers")?.let { a -> (0 until a.length()).map { a.getString(it) } }
            return CatalogTheme(
                title = o.getString("title").trim(),
                repo = repo,
                thumb = thumb,
                preview = preview,
                created = o.optString("created").takeIf { it.isNotEmpty() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                stars = if (o.has("stars")) o.getLong("stars") else null,
                wallpapers = if (read) wallpapers.orEmpty() else null,
                bytes = if (read) o.getLong("bytes") else null,
                colorsFile = if (read) o.optString("colors").takeIf { it in COLORS_FILES } else "colors.toml",
            )
        }
    }
}
