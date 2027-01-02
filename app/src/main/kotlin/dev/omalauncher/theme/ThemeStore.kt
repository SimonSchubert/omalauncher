package dev.omalauncher.theme

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.annotation.WorkerThread
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.R
import dev.omalauncher.apps.retrying
import dev.omalauncher.linux.Proot
import dev.omalauncher.system.assetText
import dev.omalauncher.graphics.decodeForScreen
import dev.omalauncher.upgrade.appStamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CopyOnWriteArraySet

private const val TAG = "themes"

class BundledTheme(
    val name: String,
    val colors: Map<String, String>,
) {
    val title get() = titleOf(name)
}

sealed interface ThemeInstall {
    data object Idle : ThemeInstall

    data class Running(
        val name: String,
        val megabytes: Int,
    ) : ThemeInstall

    data class Failed(
        val error: ThemeError,
    ) : ThemeInstall
}

data class ThemeError(
    @StringRes val reason: Int?,
    val detail: String = "",
)

internal class ThemeFailure(
    @StringRes val reason: Int,
) : Exception()

sealed interface ThemeDownload {
    data object Idle : ThemeDownload

    data class Running(
        val megabytes: Int,
    ) : ThemeDownload

    data class Failed(
        val message: String,
    ) : ThemeDownload
}

/** The guest sees the themes where Omarchy keeps them (~/.local/share/omarchy/themes). */
class ThemeStore(
    private val context: Context,
    proot: Proot,
    private val style: StyleStore,
    private val isLinux: () -> Boolean,
    private val onConfigChanged: () -> Unit,
) {
    private val release = OmarchyRelease(LauncherData.omarchyDir(context))
    private val dirs = themeDirs(context)
    private val guest = GuestThemeConfig(proot, release.dir)
    private val prefs = prefs(context)

    var themes by mutableStateOf<List<OmarchyTheme>>(emptyList())
        private set
    var current by mutableStateOf<OmarchyTheme?>(null)
        private set
    var background by mutableStateOf<File?>(null)
        private set
    var wallpaper by mutableStateOf<ImageBitmap?>(null)
        private set
    var download by mutableStateOf<ThemeDownload>(ThemeDownload.Idle)
        private set

    /** Written by scripts/fetch-theme-colors.sh. */
    val bundled: List<BundledTheme> by lazy {
        context.assets.list("themes").orEmpty().sorted().map { file ->
            val text = context.assetText("themes/$file")
            BundledTheme(file.removeSuffix(".toml"), ThemeColors.resolve(ThemeColors.parse(text)))
        }
    }

    val choices: List<BundledTheme> by derivedStateOf {
        val own = themes.filter { it.own != null }.associateBy { it.name }
        bundled.map { b -> own[b.name]?.let { BundledTheme(it.name, it.colors) } ?: b } +
            own.values.filter { t -> bundled.none { it.name == t.name } }.map { BundledTheme(it.name, it.colors) }
    }

    /*
     * style.toml is the one record of the theme and background. What the user
     * does here ([pick], [apply], [setBackground]) changes the style, then shows
     * it; showing ([applyPicked], [show], [showBackground]) never writes it, so
     * following an edit of the file can't write over that edit.
     */

    val picked get() = style.style[Style.THEME] ?: DEFAULT_THEME

    fun pick(theme: BundledTheme) {
        Palette.apply(theme.colors)
        style.update { it.withTheme(theme.name) }
    }

    suspend fun applyPicked(): Boolean {
        val theme = themes.firstOrNull { it.name == picked } ?: return false
        val backgrounds = theme.backgrounds()
        val bgName = style.style[Style.BACKGROUND]
        val system = bgName == SYSTEM_BACKGROUND
        val bg = if (system) null else bgName?.let(theme::backgroundNamed)
        if (bgName != null && !system && bg == null) style.report("background: \"$bgName\" isn't one of ${theme.name}'s backgrounds; showing its first")
        val target = if (system) null else bg ?: backgrounds.firstOrNull()
        when {
            theme.name != current?.name || theme.colors != current?.colors -> show(theme, target)
            target != background -> showBackground(target)
        }
        return true
    }

    fun loadPalette() {
        runCatching { ThemeColors.resolve(ThemeColors.parse(context.assetText("themes/$picked.toml"))) }
            .recoverCatching { checkNotNull(dirs.load(picked)).colors }
            .onSuccess { Palette.apply(it) }
    }

    var wallpaperShown by mutableStateOf(emptySet<WallpaperPlace>())
        private set

    var externalLiveWallpaper by mutableStateOf(false)
        private set

    val liveWallpaperActive get() = WallpaperPlace.Home in wallpaperShown

    /** Home shows Android's own wallpaper: picked as system, or another app's live wallpaper is active. */
    val systemWallpaperShown get() = style.style[Style.BACKGROUND] == SYSTEM_BACKGROUND || externalLiveWallpaper

    suspend fun refreshLiveWallpaper() {
        val (shown, external) = withContext(Dispatchers.IO) { WallpaperPlace.shown(context) to WallpaperPlace.externalLive(context) }
        wallpaperShown = shown
        externalLiveWallpaper = external
        wallpaper =
            when {
                systemWallpaperShown -> null
                !liveWallpaperActive && wallpaper == null -> decodeWallpaper(background)
                else -> wallpaper
            }
    }

    private suspend fun decodeWallpaper(file: File?) = file?.let { withContext(Dispatchers.IO) { decodeForScreen(it, context)?.asImageBitmap() } }

    /** Android doesn't let apps set a live wallpaper silently. */
    fun liveWallpaperIntent(place: WallpaperPlace): Intent {
        OmarchyWallpaperService.previewed = place
        return Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, OmarchyWallpaperService::class.java))
    }

    /** Android's own wallpaper chooser: static wallpapers or another app's live wallpaper. */
    fun systemWallpaperIntent(): Intent = Intent(Intent.ACTION_SET_WALLPAPER)

    suspend fun setWallpaper(
        place: WallpaperPlace,
        pick: WallpaperPick,
    ) {
        if (pick is WallpaperPick.Animated) prefs.edit { putString(LAST_ANIMATED, pick.file) }
        style.update { it.withWallpaper(place, pick) }
        if (place == WallpaperPlace.Home && pick is WallpaperPick.System) showBackground(null)
        if (place == WallpaperPlace.Home && pick is WallpaperPick.Image) pick.name?.let { current?.backgroundNamed(it) }?.let { showBackground(it) }
    }

    fun lockLikeHome() = style.update { it.with(Style.LOCK_WALLPAPER, null) }

    fun wallpaperOn(place: WallpaperPlace): WallpaperPick = style.style.wallpaperOn(place)

    val lockFollowsHome get() = style.style.lockFollowsHome

    fun placesShowing(file: String): List<WallpaperPlace> = WallpaperPlace.entries.filter { it in wallpaperShown && wallpaperOn(it) == WallpaperPick.Animated(file) }

    fun forgetWallpaper(file: String) = style.update { it.withoutWallpaper(file) }

    val lastAnimated: String? get() = prefs.getString(LAST_ANIMATED, null)

    val backdrop: File? get() = background.takeUnless { systemWallpaperShown || liveWallpaperActive && style.style.wallpaperOn(WallpaperPlace.Home) is WallpaperPick.Animated }

    fun imageOn(place: WallpaperPlace): File? = (style.style.wallpaperOn(place) as? WallpaperPick.Image)?.name?.let { current?.backgroundNamed(it) } ?: background

    fun hasCurrentRelease() = release.isCurrent()

    var loaded by mutableStateOf(false)
        private set

    suspend fun load() {
        try {
            restoreSaved()
        } finally {
            loaded = true
        }
    }

    private suspend fun restoreSaved() {
        themes = withContext(Dispatchers.IO) { scan() }
        val theme = themes.firstOrNull { it.name == picked } ?: return
        current = theme
        Palette.apply(theme.colors)
        if (isLinux() && prefs.getString(RENDERED_BY, null) != appStamp(context)) {
            withContext(Dispatchers.IO) { guest.render(theme) }
            prefs.edit { putString(RENDERED_BY, appStamp(context)) }
        }
        val bg =
            if (style.style[Style.BACKGROUND] == SYSTEM_BACKGROUND) null
            else style.style[Style.BACKGROUND]?.let(theme::backgroundNamed) ?: theme.backgrounds().firstOrNull()
        val stale = wallpaper != null && bg != background
        background = bg
        if (bg != null && isLinux()) withContext(Dispatchers.IO) { runCatching { guest.linkBackground(bg) } }
        refreshLiveWallpaper()
        if (stale && !liveWallpaperActive) wallpaper = if (systemWallpaperShown) null else decodeWallpaper(bg)
    }

    suspend fun reload() {
        prefs.edit { remove(RENDERED_BY) }
        load()
        onConfigChanged()
    }

    suspend fun rescan() {
        themes = withContext(Dispatchers.IO) { scan() }
    }

    private fun scan(): List<OmarchyTheme> = dirs.scan { name, e -> Log.w(TAG, "bad theme $name", e) }

    private val downloading = Mutex()

    var complete by mutableStateOf(release.isCurrent())
        private set

    /** Bundled by scripts/fetch-theme-colors.sh. */
    private val firstBackgrounds: Map<String, String> by lazy {
        runCatching { context.assetText("theme-backgrounds.txt").lines() }
            .getOrDefault(emptyList())
            .mapNotNull { line -> line.split(' ', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val prefetches = HashMap<String, Deferred<String?>>()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun prefetch(name: String): Deferred<String?> {
        prefetches[name]?.let { if (!it.isCompleted || it.getCompleted() == null) return it }
        return scope.async(Dispatchers.IO) {
            if (complete || dirs.hasColors(name)) return@async null
            try {
                release.downloadTheme(name, firstBackgrounds[name])
                null
            } catch (e: Exception) {
                Log.e(TAG, "theme $name failed", e)
                e.message ?: e.toString()
            }
        }.also { prefetches[name] = it }
    }

    suspend fun fetchPicked(): String? {
        prefetch(picked).await()?.let { return it }
        downloading.withLock {
            themes = withContext(Dispatchers.IO) { scan() }
            applyPicked()
        }
        return null
    }

    suspend fun ensureRelease(): Boolean =
        downloading.withLock {
            if (hasCurrentRelease()) return@withLock true
            // A single-theme fetch writing into the directory the release replaces could fail the swap.
            prefetches.values.toList().forEach { it.join() }
            if (!downloadThemes()) return@withLock false
            if (current == null) applyPicked() else reload()
            true
        }

    suspend fun ensureReleaseRetrying() {
        retrying(DOWNLOAD_AGAIN_MS, failed = { Log.w(TAG, "themes missing, trying again later") }) {
            check(ensureRelease()) { "the themes aren't downloaded" }
        }
    }

    private suspend fun downloadThemes(): Boolean =
        withContext(Dispatchers.IO) {
            download = ThemeDownload.Running(0)
            try {
                val files = ReleaseFiles.parse(context.assetText(RELEASE_FILES))
                check(files.ref == RELEASE) { "$RELEASE_FILES is for ${files.ref}, rerun scripts/fetch-theme-colors.sh" }
                release.download(files, picked, dirs.user) { download = ThemeDownload.Running(it) }
                themes = scan()
                complete = true
                download = ThemeDownload.Idle
                true
            } catch (e: Exception) {
                Log.e(TAG, "download failed", e)
                download = ThemeDownload.Failed(e.message ?: e.toString())
                false
            }
        }

    val catalog = ThemeCatalog(context.cacheDir)

    var installing by mutableStateOf<ThemeInstall>(ThemeInstall.Idle)
        private set

    /** Like omarchy-theme-install. What it may hand to Linux is limited; see [ThemeDirs.isFromRepo]. */
    suspend fun install(url: String) {
        if (installing is ThemeInstall.Running) return
        val repo = ThemeRepo.parse(url)
        if (repo == null) {
            installing = ThemeInstall.Failed(ThemeError(R.string.store_theme_not_github, url.trim()))
            return
        }
        val name = repo.themeName
        installing = ThemeInstall.Running(name, 0)
        val staging = File(dirs.user.parentFile, ".theme-install")
        val done =
            withContext(Dispatchers.IO) {
                runCatching {
                    LauncherData.deleteTree(staging)
                    unpackTarball(repo.tarball, staging, { installing = ThemeInstall.Running(name, it) }, maxMegabytes = 1000, maxKeptMegabytes = 400) { path ->
                        val depth = path.count { it == '/' }
                        (depth == 0 || depth == 1 && path.startsWith("backgrounds/")) && path != "unlock.png"
                    }
                    ThemeDirs.colorsOf(staging) ?: throw ThemeFailure(R.string.store_theme_no_colors)
                    File(staging, ThemeDirs.SOURCE_MARKER).writeText(repo.url + "\n")
                    val target = File(dirs.user, name)
                    val screenshot =
                        catalog.entryFor(repo)?.let { catalog.preview(it) }
                            ?: File(target, ThemeDirs.CATALOG_PREVIEW).takeIf { it.isFile }
                    runCatching { screenshot?.copyTo(File(staging, ThemeDirs.CATALOG_PREVIEW), overwrite = true) }
                        .onFailure { Log.w(TAG, "no catalog preview for $name", it) }
                    dirs.user.mkdirs()
                    LauncherData.deleteTree(target)
                    if (!staging.renameTo(target)) throw ThemeFailure(R.string.store_theme_cant_move)
                }.onFailure { runCatching { LauncherData.deleteTree(staging) } }
            }
        done.exceptionOrNull()?.let { e ->
            Log.e(TAG, "installing $url failed", e)
            installing =
                ThemeInstall.Failed(
                    when (e) {
                        is FileNotFoundException -> ThemeError(R.string.store_theme_not_on_github, repo.label)
                        is ThemeFailure -> ThemeError(e.reason)
                        else -> ThemeError(null, e.message ?: e.toString())
                    },
                )
            return
        }
        rescan()
        themes.firstOrNull { it.name == name }?.let { theme ->
            val kept = style.style[Style.BACKGROUND]?.takeIf { picked == name }?.let(theme::backgroundNamed)
            if (kept != null) show(theme, kept) else apply(theme)
        }
        installing = ThemeInstall.Idle
    }

    suspend fun update(theme: OmarchyTheme) {
        ThemeDirs.sourceOf(theme)?.let { install(it.url) }
    }

    fun clearInstallError() {
        if (installing is ThemeInstall.Failed) installing = ThemeInstall.Idle
    }

    /** Like omarchy-theme-remove. */
    suspend fun remove(theme: OmarchyTheme) {
        val own = theme.own ?: return
        withContext(Dispatchers.IO) { LauncherData.deleteTree(own) }
        rescan()
        if (current?.name != theme.name) return
        val next = themes.firstOrNull { it.name == theme.name } ?: themes.firstOrNull { it.name == DEFAULT_THEME } ?: themes.firstOrNull()
        if (next != null) {
            apply(next)
        } else {
            current = null
            bundled.firstOrNull { it.name == DEFAULT_THEME }?.let(::pick)
        }
    }

    suspend fun apply(theme: OmarchyTheme) {
        style.update { it.withTheme(theme.name) }
        show(theme, theme.backgrounds().firstOrNull())
    }

    private suspend fun show(
        theme: OmarchyTheme,
        bg: File?,
    ) {
        current = theme
        Palette.apply(theme.colors)
        showBackground(bg)
        if (!isLinux() || current !== theme) return
        withContext(Dispatchers.IO) {
            runCatching {
                guest.render(theme)
                prefs.edit { putString(RENDERED_BY, appStamp(context)) }
                onConfigChanged()
                guest.recolorTerminals(theme)
            }.onFailure { Log.e(TAG, "theme ${theme.name} not written to the guest", it) }
        }
    }

    /** The caller syncs [managed] afterwards. */
    suspend fun renderGuest() {
        val theme = current ?: return
        withContext(Dispatchers.IO) {
            guest.render(theme)
            background?.let(guest::linkBackground)
        }
        prefs.edit { putString(RENDERED_BY, appStamp(context)) }
    }

    suspend fun setBackground(file: File?) {
        style.update { it.with(Style.BACKGROUND, file?.name) }
        showBackground(file)
    }

    private suspend fun showBackground(file: File?) {
        background = file
        val decoded = if (liveWallpaperActive || systemWallpaperShown) null else decodeWallpaper(file)
        if (background != file) return
        wallpaper = decoded
        if (file != null && isLinux()) withContext(Dispatchers.IO) { guest.linkBackground(file) }
        changeListeners.forEach { it() }
    }

    suspend fun followStyle() {
        rescan()
        if (applyPicked()) return
        val name = picked
        val bundledTheme = bundled.firstOrNull { it.name == name }
        if (bundledTheme == null || complete) {
            style.report("theme: no theme named \"$name\" in ~/.local/share/omarchy/themes or ~/.config/omarchy/themes")
            return
        }
        Palette.apply(bundledTheme.colors)
        fetchPicked()?.let { style.report("theme: \"$name\" couldn't be downloaded: $it") }
    }

    /** Like omarchy-theme-bg-install, into ~/.config/omarchy/backgrounds/<theme>. Linux can't read HEIC or GIF. */
    suspend fun addBackground(uri: Uri): File? {
        val theme = current ?: return null
        return withContext(Dispatchers.IO) {
            val dir = File(dirs.backgrounds, theme.name)
            val type = context.contentResolver.getType(uri)
            val ext = when (type) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            val out = File(dir, "image-${System.currentTimeMillis()}.$ext")
            runCatching {
                dir.mkdirs()
                val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
                if (type in listOf("image/png", "image/webp", "image/jpeg")) {
                    input.use { i -> out.outputStream().use { i.copyTo(it) } }
                } else {
                    val bmp = input.use(BitmapFactory::decodeStream) ?: error("can't decode $type")
                    out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                }
                out
            }.onFailure {
                out.delete()
                Log.e(TAG, "background not added", it)
            }.getOrNull()
        }
    }

    /** If it was showing, the theme's first takes its place, as on Omarchy. */
    suspend fun removeBackground(file: File) {
        val theme = current ?: return
        if (!theme.isExtraBackground(file)) return
        withContext(Dispatchers.IO) { file.delete() }
        if (style.style[Style.LOCK_WALLPAPER] == file.name) setWallpaper(WallpaperPlace.Lock, WallpaperPick.Image())
        if (file != background) return
        style.update { it.with(Style.BACKGROUND, null) }
        showBackground(theme.backgrounds().firstOrNull())
    }

    /**
     * Guest configs for Omarchy's apps, in the current theme's colors. Before
     * [load] ran, the saved theme's: leaving them out would count as removing them.
     */
    fun managed() = guest.managed(current ?: savedTheme())

    private fun savedTheme(): OmarchyTheme? = runCatching { dirs.load(picked) }.getOrNull()

    companion object {
        /** Written by scripts/fetch-theme-colors.sh. */
        const val RELEASE_FILES = "omarchy-files.txt"

        /**
         * The Omarchy commits themes and configs come from (backgrounds: omarchy-themes-backgrounds, 4.6+). Changing
         * either updates them on every install; rerun scripts/fetch-theme-colors.sh after, for [RELEASE_FILES] and the bundled colors.
         */
        const val OMARCHY_REF = "1b37ae97a9c2f52ed8ad156182f6b6505175d10e"
        const val BACKGROUNDS_REF = "9296ce85bd77913e15ec20176d72e6d57d698295"
        const val RELEASE = "$OMARCHY_REF $BACKGROUNDS_REF"

        private val DOWNLOAD_AGAIN_MS = listOf(5_000L, 15_000L, 60_000L, 300_000L, 900_000L, 3_600_000L)
        private const val RENDERED_BY = "rendered_by"
        private const val LAST_ANIMATED = "last_animated"
        private const val DEFAULT_THEME = "tokyo-night"

        val changeListeners = CopyOnWriteArraySet<() -> Unit>()

        fun prefs(context: Context) = context.getSharedPreferences("themes", Context.MODE_PRIVATE)

        private fun themeDirs(context: Context) =
            ThemeDirs(
                File(LauncherData.omarchyDir(context), "themes"),
                LauncherData.userThemesDir(context),
                LauncherData.userBackgroundsDir(context),
            )

        class SavedWallpaper(
            val colors: Map<String, String>,
            val sources: Map<WallpaperPlace, WallpaperSource>,
        )

        /** Android can run the wallpaper service without the launcher (e.g. after a reboot). */
        @WorkerThread
        fun savedWallpaper(
            context: Context,
            places: Set<WallpaperPlace>,
        ): SavedWallpaper {
            val saved = StyleStore.read(context)
            // Unset is the default theme: first run leaves the one it showed unsaved.
            val name = saved[Style.THEME] ?: DEFAULT_THEME
            val theme = runCatching { themeDirs(context).load(name) }.getOrNull()
            val bg =
                if (saved[Style.BACKGROUND] == SYSTEM_BACKGROUND) null
                else theme?.let { saved[Style.BACKGROUND]?.let(it::backgroundNamed) ?: it.backgrounds().firstOrNull() }
            return SavedWallpaper(
                theme?.colors.orEmpty(),
                places.associateWith { place ->
                    when (val pick = saved.wallpaperOn(place)) {
                        is WallpaperPick.Animated -> WallpaperSource(bg, pick.file)
                        is WallpaperPick.System -> WallpaperSource(null, null)
                        is WallpaperPick.Image -> WallpaperSource(pick.name?.let { theme?.backgroundNamed(it) } ?: bg, null)
                    }
                },
            )
        }
    }
}
