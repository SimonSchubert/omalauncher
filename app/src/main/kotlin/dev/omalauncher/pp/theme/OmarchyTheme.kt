package dev.omalauncher.pp.theme

import java.io.File
import java.nio.file.Files

/** In the order omarchy-theme-switcher looks for a preview. */
internal val IMAGE_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp")

/** The number Omarchy puts in front of a background's name, to order them. */
private val NUMBERED = Regex("^[0-9]+-")

/** What omarchy-theme-set lets a theme name be; it names directories and goes into prefs. */
private val THEME_NAME = Regex("^[a-z0-9_][a-z0-9._+-]*$")

/**
 * What a theme installed from a repo may not hand to Linux, as in
 * omarchy-theme-set: these run code. A terminal config names the program the
 * terminal starts (our foot.ini includes the theme's), and Lua is loaded by
 * Neovim; any .lua is left out too.
 */
private val DENIED_FROM_REPO = setOf("alacritty.toml", "foot.ini", "ghostty.conf", "kitty.conf", "vscode.json")

internal fun titleOf(name: String) = name.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

/** Symlinks in a user's theme are skipped: one made in Linux points at a guest path, which means something else on the Android side. */
private fun File.isLink() = Files.isSymbolicLink(toPath())

class OmarchyTheme(
    val name: String,
    /** Its directories, lowest first: Omarchy's, then the user's, which overrides it file by file like omarchy-theme-set. */
    val dirs: List<File>,
    val colors: Map<String, String>,
    val own: File? = null,
    val fromRepo: Boolean = false,
    private val extraBackgrounds: File? = null,
) {
    val title get() = titleOf(name)
    val isLight get() = colors["mode"] == "light"

    /** Like omarchy-theme-switcher: a preview image of any case and type, the user's over Omarchy's, else the first background. */
    val preview: File by lazy {
        dirs.asReversed().firstNotNullOfOrNull { dir ->
            dir
                .listFiles { f -> f.nameWithoutExtension.equals("preview", ignoreCase = true) && f.extension.lowercase() in IMAGE_EXTENSIONS && f.isFile && !f.isLink() }
                ?.minByOrNull { IMAGE_EXTENSIONS.indexOf(it.extension.lowercase()) }
                ?: File(dir, ThemeDirs.CATALOG_PREVIEW).takeIf { dir == own && it.isFile && !it.isLink() }
        } ?: backgrounds().firstOrNull() ?: File(dirs.last(), "preview.png")
    }

    /** The extra backgrounds first, then the theme's: omarchy-theme-set sorts by path, and theirs sort first. */
    fun backgrounds(): List<File> {
        val merged = LinkedHashMap<String, File>()
        for (dir in dirs) images(File(dir, "backgrounds")).forEach { merged[it.name] = it }
        return images(extraBackgrounds) + merged.values.sortedBy { it.name }
    }

    /** Omarchy renumbers a theme's backgrounds when one joins (4.5's Tokyo Night: 1-quattro.webp is now 2-quattro.webp). */
    fun backgroundNamed(name: String): File? {
        val all = backgrounds()
        all.firstOrNull { it.name == name }?.let { return it }
        val rest = name.replaceFirst(NUMBERED, "").takeIf { it != name } ?: return null
        return all.singleOrNull { it.name.replaceFirst(NUMBERED, "") == rest }
    }

    fun isExtraBackground(file: File) = extraBackgrounds != null && file.parentFile == extraBackgrounds

    /** The files Linux gets in ~/.local/state/omarchy/current/theme. */
    fun guestFiles(): Map<String, File> {
        val files = LinkedHashMap<String, File>()
        for (dir in dirs) {
            val strict = fromRepo && dir == own
            for (f in dir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!f.isFile || f.isLink() || f.extension == "png" || f.name.startsWith('.')) continue
                if (strict && (f.name in DENIED_FROM_REPO || f.extension == "lua")) continue
                files[f.name] = f
            }
        }
        return files
    }

    private fun images(dir: File?): List<File> =
        dir
            ?.listFiles { f -> f.extension.lowercase() in IMAGE_EXTENSIONS && f.isFile && !f.isLink() }
            .orEmpty()
            .sortedBy { it.name }
}

/** As on Omarchy, the user's themes in ~/.config/omarchy/themes add themes or override parts of one. */
class ThemeDirs(
    val builtIn: File,
    val user: File,
    val backgrounds: File,
) {
    fun scan(onError: (String, Throwable) -> Unit = { _, _ -> }): List<OmarchyTheme> =
        (names(builtIn) + names(user))
            .distinct()
            .mapNotNull { name -> runCatching { load(name)?.also { it.preview } }.onFailure { onError(name, it) }.getOrNull() }
            .sortedBy { it.name }

    fun load(name: String): OmarchyTheme? {
        if (!isValidName(name)) return null
        val dirs = listOf(File(builtIn, name), File(user, name)).filter { it.isDirectory && !it.isLink() }
        val colors = colors(dirs) ?: return null
        val own = File(user, name).takeIf { it in dirs }
        return OmarchyTheme(
            name,
            dirs,
            colors,
            own = own,
            fromRepo = own != null && isFromRepo(own),
            extraBackgrounds = File(backgrounds, name),
        )
    }

    /** A theme older than colors.toml has its palette in alacritty.toml, as omarchy-theme-set reads it. */
    private fun colors(dirs: List<File>): Map<String, String>? = dirs.asReversed().firstNotNullOfOrNull { colorsOf(it) }

    fun hasColors(name: String) = listOf(builtIn, user).any { File(it, "$name/colors.toml").isFile || File(it, "$name/alacritty.toml").isFile }

    private fun names(dir: File) = dir.listFiles { f -> f.isDirectory && !f.isLink() }.orEmpty().map { it.name }

    companion object {
        fun isValidName(name: String) = THEME_NAME.matches(name)

        fun colorsOf(dir: File): Map<String, String>? {
            val toml = File(dir, "colors.toml")
            if (toml.isFile && !toml.isLink()) return ThemeColors.load(toml)
            val alacritty = File(dir, "alacritty.toml")
            if (alacritty.isFile && !alacritty.isLink()) return ThemeColors.fromAlacritty(alacritty.readText())?.let(ThemeColors::resolve)
            return null
        }

        fun sourceOf(theme: OmarchyTheme): ThemeRepo? =
            theme.own?.let { runCatching { File(it, SOURCE_MARKER).readText() }.getOrNull() }?.let(ThemeRepo::parse)

        /** Written by the launcher into a theme it installed, with the URL it came from. */
        const val SOURCE_MARKER = ".omalauncher-source"

        /** Written by the launcher into a theme it installed from the catalog: the theme's screenshot on themes.omarchy.org. */
        const val CATALOG_PREVIEW = ".omalauncher-preview"

        /**
         * Whether a user's theme came from someone else's repo: cloned with
         * git in Linux, like omarchy-theme-install, or installed by the
         * launcher. Its files are then held to [DENIED_FROM_REPO].
         */
        fun isFromRepo(dir: File) = File(dir, ".git").exists() || File(dir, SOURCE_MARKER).exists()
    }
}
