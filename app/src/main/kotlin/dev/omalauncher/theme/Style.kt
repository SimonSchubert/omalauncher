package dev.omalauncher.theme

import androidx.compose.runtime.Immutable

/**
 * [key] is what agents and users write in style.toml, so renaming one takes a
 * migration (see [StyleFile.MIGRATIONS]).
 */
@Immutable
sealed class Setting<T>(
    val key: String,
    val default: T,
    val doc: String,
) {
    abstract fun decode(value: Any): T

    class Flag(
        key: String,
        default: Boolean,
        doc: String,
    ) : Setting<Boolean>(key, default, doc) {
        override fun decode(value: Any) = value as? Boolean ?: throw IllegalArgumentException("takes true or false")
    }

    class Number(
        key: String,
        default: Double,
        val range: ClosedFloatingPointRange<Double>,
        doc: String,
    ) : Setting<Double>(key, default, doc) {
        override fun decode(value: Any): Double {
            val v = value as? Double
            require(v != null && v in range) { "takes a number from ${Toml.format(range.start)} to ${Toml.format(range.endInclusive)}" }
            return v
        }
    }

    class Name(
        key: String,
        doc: String,
    ) : Setting<String?>(key, null, doc) {
        override fun decode(value: Any): String? = nonBlank(value, "takes a name in quotes")
    }

    class Count(
        key: String,
        default: Int,
        val range: IntRange,
        doc: String,
    ) : Setting<Int>(key, default, doc) {
        override fun decode(value: Any): Int {
            val v = value as? Double
            require(v != null && v == Math.rint(v) && v.toInt() in range) { "takes a whole number from ${range.first} to ${range.last}" }
            return v.toInt()
        }
    }

    class Text(
        key: String,
        default: String,
        doc: String,
    ) : Setting<String>(key, default, doc) {
        override fun decode(value: Any): String = nonBlank(value, "takes text in quotes")
    }

    class Choice(
        key: String,
        default: String,
        val options: List<String>,
        doc: String,
    ) : Setting<String>(key, default, doc) {
        override fun decode(value: Any): String {
            val v = (value as? String)?.trim()?.lowercase()
            require(v != null && v in options) { "takes ${options.joinToString(" or ") { "\"$it\"" }}" }
            return v
        }
    }

    class Picks(
        key: String,
        val options: List<String>,
        doc: String,
    ) : Setting<List<String>>(key, options, doc) {
        override fun decode(value: Any): List<String> {
            val picked = (value as? List<*>)?.map { (it as? String)?.trim()?.lowercase() }
            require(picked != null && picked.all { it in options }) {
                "takes a list of some of ${options.joinToString(", ") { "\"$it\"" }}, or []"
            }
            return options.filter { it in picked }
        }
    }

    protected fun nonBlank(
        value: Any,
        takes: String,
    ): String = (value as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException(takes)

    class Color(
        key: String,
        doc: String,
        val noneAllowed: Boolean = false,
    ) : Setting<String>(key, ColorSpec.THEME, doc) {
        override fun decode(value: Any): String {
            val v = (value as? String)?.trim()?.lowercase()
            require(v != null && ColorSpec.isValid(v, noneAllowed)) {
                "takes \"theme\"${if (noneAllowed) ", \"none\"" else ""}, a theme color (accent, red, color4, …) or \"#rrggbb\""
            }
            return v
        }
    }
}

object ColorSpec {
    const val THEME = "theme"
    const val NONE = "none"

    private val HEX = Regex("#[0-9a-f]{6}")

    val NAMES: Set<String> =
        buildSet {
            addAll(listOf("background", "foreground", "accent", "cursor", "muted", "selection", "selection_background", "selection_foreground"))
            addAll(listOf("light_foreground", "bright_foreground", "dark_foreground", "lighter_background", "dark_background", "darker_background"))
            for (c in listOf("red", "green", "yellow", "blue", "magenta", "purple", "cyan")) {
                add(c)
                add("bright_$c")
            }
            addAll(listOf("orange", "brown"))
            for (i in 0..15) add("color$i")
        }

    fun isValid(
        v: String,
        noneAllowed: Boolean,
    ) = v == THEME || (noneAllowed && v == NONE) || v in NAMES || HEX.matches(v)
}

@Immutable
class Style(
    private val values: Map<String, Any?> = emptyMap(),
) {
    @Suppress("UNCHECKED_CAST")
    operator fun <T> get(setting: Setting<T>): T = if (setting.key in values) values[setting.key] as T else setting.default

    fun <T> with(
        setting: Setting<T>,
        value: T,
    ) = Style(values + (setting.key to value))

    fun <T, S : Setting<T>> with(
        settings: List<S>,
        value: (S) -> T,
    ) = settings.fold(this) { acc, s -> acc.with(s, value(s)) }

    fun <T : Any> common(settings: List<Setting<T>>): T? = settings.map { this[it] }.distinct().singleOrNull()

    override fun equals(other: Any?) = other is Style && StyleFile.ALL.all { this[it] == other[it] }

    override fun hashCode() = StyleFile.ALL.map { this[it] }.hashCode()

    fun changed(other: Style) = StyleFile.ALL.filter { this[it] != other[it] }.map { it.key }.toSet()

    companion object {
        const val GLASS = 0.88

        val THEME = Setting.Name("theme", "The Omarchy theme, by its directory name in ~/.local/share/omarchy/themes or ~/.config/omarchy/themes (yours win).")
        val BACKGROUND = Setting.Name("background", "A file name from the theme's backgrounds/ or ~/.config/omarchy/backgrounds/<theme>/. Home doesn't show it while wallpaper names an animated one. Unset: the theme's first.")

        val APP_TILES = Setting.Flag("home.app-tiles", true, "Apps on home in a tile like a widget; false draws bare icons on the wallpaper.")
        val RECENT_APPS = Setting.Flag("home.recent-apps", true, "The strip of recently used apps above the prompt bar; what it shows is strip.owl in the widgets folder.")
        val APP_ANIMATION = Setting.Flag("home.app-animation", false, "Android apps open with an animation, growing out of where they were tapped; false opens them instantly. The launcher's own screens and owl apps always open instantly.")
        val EMPTY_PAGE_LEFT = Setting.Flag("home.empty-page-left", true, "The empty page left of home's leftmost, inviting a new face; false ends home at its own first page.")
        val EMPTY_PAGE_RIGHT =
            Setting.Flag(
                "home.empty-page-right",
                true,
                "The empty page after home's last, for new tiles; false shows it only while a tile is carried, to drop it on.",
            )
        val PARALLAX = Setting.Flag("home.parallax", true, "The wallpaper slides a little as home's pages are swiped, the Android wallpaper too; false holds it still, centered.")
        val PAGE_TURN = Setting.Choice("home.page-turn", "flat", listOf("flat", "curl"), "How home's pages turn when swiped: \"flat\" slides them across, \"curl\" bends the sheet over a spine.")
        val HOME_PAGE = Setting.Count("home.home-page", 1, -99..99, "The page home opens on and Home returns to: 1 is the first page of tiles, 0 the face left of it, -1 the one left of that. A number with no page of its own takes the first page after it, or the last page when it is past them all.")
        val COLUMNS = Setting.Count("home.columns", 6, 4..9, "Columns of home's grid. Fewer make bigger cells, and apps show their names under their icons once a cell is tall enough.")
        val FORCE_SINGLE_PAGE =
            Setting.Flag(
                "home.single-page",
                false,
                "One page even on a screen shaped like an unfolded foldable's; false shows two there, auto-detected from the screen's shape and width.",
            )
        val COVER_SCREEN =
            Setting.Flag(
                "home.cover-screen",
                true,
                "An upright grid and the bar below it on a foldable's cover screen, whose window is wider than tall while the phone stands upright; false turns the grid on its side there as in a phone's landscape.",
            )
        val UNFOLDED_LAYOUT =
            Setting.Flag(
                "home.unfolded-layout",
                false,
                "A home of its own on a foldable's unfolded inner screen, one wide page whose tiles can span the hinge, kept under [unfolded] in home/layout.toml; it starts from home's pages side by side. False shows home's pages there as home.single-page says.",
            )
        val UNFOLDED_COLUMNS = Setting.Count("home.unfolded-columns", 12, 6..12, "Columns of the unfolded inner screen's grid, with home.unfolded-layout.")

        val GAPS_IN = Setting.Number("widgets.gaps-in", 6.0, 0.0..24.0, "Space in dp between two of home's widgets (all of it, unlike Hyprland's gaps_in, which each window has on its side).")
        val GAPS_OUT = Setting.Number("widgets.gaps-out", 6.0, 0.0..48.0, "Space in dp from home's widgets and the strip to the screen's edges; the prompt bar follows it too unless prompt-bar.gaps-out says otherwise.")
        val TILE_OPACITY =
            Setting.Number(
                "widgets.opacity",
                GLASS,
                0.0..1.0,
                "How much widgets, terminal widgets among them, the prompt bar and the rails cover the wallpaper: 0 clear, 1 solid. The system bars' bands have their own.",
            )
        val TILE_FROST = Setting.Flag("widgets.frost", false, "The wallpaper behind widgets, the prompt bar and the rails blurred, like frosted glass, under widgets.opacity's tint.")

        /** owl's frost: 24, as its examples use. */
        const val TILE_FROST_DP = 24.0
        val TILE_BORDER_WIDTH = Setting.Number("widgets.border-width", 2.0, 0.0..8.0, "How thick widgets' outlines are, in dp. 0 draws none, but the focused one's.")
        val TILE_BORDER = Setting.Color("widgets.border", "The outline of widgets, the prompt bar and the rails: \"theme\" is the theme's border color.")
        val TILE_BORDER_FOCUSED = Setting.Color("widgets.border-focused", "The outline of the widget in use or being arranged: \"theme\" is the theme's accent.")

        val SCREEN_GAPS_OUT = Setting.Number("screens.gaps-out", 6.0, 0.0..48.0, "Space in dp from full-screen panels (settings, style, the stores) to the screen's edges.")
        val SCREEN_BORDER_WIDTH = Setting.Number("screens.border-width", 2.0, 0.0..8.0, "How thick full-screen panels' outlines are, in dp.")
        val SCREEN_WRAP = Setting.Flag("screens.wrap", false, "Full-screen panels (settings, style, the stores) fill the screen to its edges, their outline running along its rounded corners, instead of sitting screens.gaps-out in from them.")

        val KEYBAR_GAPS_OUT = Setting.Number("keybar.gaps-out", 6.0, 0.0..48.0, "Space in dp from the terminal key bar's frame to the screen's sides and the keyboard.")
        val KEYBAR_BORDER_WIDTH = Setting.Number("keybar.border-width", 2.0, 0.0..8.0, "How thick the terminal key bar's frame is, in dp. 0 draws none.")

        val PROMPT_BAR_GAPS_OUT = Setting.Number("prompt-bar.gaps-out", -1.0, -1.0..48.0, "Space in dp from the prompt bar to the screen's sides and to the bottom edge, which narrows it; -1, the default, is widgets.gaps-out.")
        val PROMPT_BAR_RADIUS = Setting.Number("prompt-bar.radius", -1.0, -1.0..48.0, "The prompt bar's corner radius in dp, where half its height makes it a pill; -1, the default, is 16 × corners.scale.")

        val MONOCHROME_ICONS = Setting.Flag("icons.monochrome", false, "App icons as silhouettes in the accent color, as on Omarchy, rather than in their own colors.")
        val ICON_PACK = Setting.Name("icons.pack", "An installed icon pack's package name (Arcticons: \"com.donnnno.arcticons\") whose icons Android apps take; apps it doesn't cover keep their own. Unset: apps' own icons. Works with icons.monochrome.")

        const val SMOOTH_ICONS = "smooth"
        const val PIXEL_ICONS = "pixel"
        val ICON_STYLE = Setting.Choice("icons.style", SMOOTH_ICONS, listOf(SMOOTH_ICONS, PIXEL_ICONS), "The launcher's own icons (buttons, weather, files, editor, voice and the app store) and its widgets': \"smooth\" as they always were, \"pixel\" drawn in pixels. Other apps' icons stay as they are.")

        val CORNER_SCALE = Setting.Number("corners.scale", 0.0, 0.0..2.0, "Multiplies every frame's corner radius: 0 square (Omarchy), 0.5 soft, 1 round like stock Android.")

        val STATUS_BAR = Bar("status-bar", "Android's status bar at the top of home")
        val STATUS_BAR_SHOWN = Setting.Flag("status-bar.shown", true, "Android's status bar on home; false hides it until a swipe down from the top edge.")
        val NAVIGATION_BAR = Bar("navigation-bar", "Android's gesture or button bar on home")

        const val SYSTEM_FONT = "system"

        val WALLPAPER =
            Setting.Name(
                "wallpaper",
                "An animated wallpaper on home in place of the background: a wallpaper \"name\" { } file's name in ~/.config/omalauncher/widgets, like \"wallpaper-aurora.owl\". Leave it out to show an image, which background picks. It shows once the launcher is Android's wallpaper, which only the user can set (settings › style › wallpaper).",
            )
        val LOCK_WALLPAPER =
            Setting.Name(
                "lock-wallpaper",
                "The lock screen's wallpaper: an animated one's file name, like \"wallpaper-aurora.owl\"; \"background\" for the image background picks; or the file name of another image from the folders background takes them from. Unset: the same as home. It shows once the launcher is Android's wallpaper on the lock screen too, which only the user can set (settings › style › wallpaper).",
            )

        val FONT = Setting.Text("font", SYSTEM_FONT, "The font family of the launcher's text and widgets: \"system\" is Android's monospace; fc-list :spacing=100 lists those Linux has.")
        val TERMINAL_FONT = Setting.Text("terminal.font", "JetBrains Mono", "The terminals' font family; fc-list :spacing=100 lists those installed.")
        val TERMINAL_TEXT = Setting.Number("terminal.text", 12.0, 6.0..32.0, "The terminals' em size in dp, before Android's font size: 10 smaller, 12 default, 14 larger.")
        val TERMINAL_BUILT_IN =
            Setting.Flag(
                "terminal.built-in",
                true,
                "New terminal windows in the launcher's own terminal rather than foot: the phone's keyboard as in any app, the theme and font set directly. false opens them in foot instead; foot stays installed either way, and terminals already open stay as they are.",
            )
        val TERMINAL_SUGGESTIONS = Setting.Flag("terminal.keyboard-suggestions", true,"The terminals' input as a normal text field, so the keyboard can suggest words and clipboard items, glide-type and dictate; false hides these but passes raw keys. Text reaches the terminal a word at a time. Takes effect when the keyboard next opens.")

        val TERMINAL_SPLASH =
            Setting.Picks(
                "terminal.splash",
                listOf("torus", "ripples", "warp"),
                "The animations the launcher's own terminal plays while an app opens, one picked at random each time; [] plays none and leaves the screen blank until the app draws.",
            )

        val KEYBOARD_BUTTON =
            Setting.Flag(
                "window.keyboard-button",
                true,
                "The ⌨ button in the corner of terminals and Linux apps, which shows or hides the phone's keyboard. Without it, a tap on the line with the cursor opens the keyboard (anywhere in the launcher's own terminal) and Android's back closes it.",
            )

        val SWIPE_UP =
            Setting.Text(
                "gestures.swipe-up",
                "drawer.owl",
                "The app drawer, which swiping up opens: a panel's file name in ~/.config/omalauncher/widgets, by default drawer.owl; \"none\" leaves only tapping the bar to open drawer.owl. One that's gone or doesn't compile falls back to drawer.owl, then to .stock-drawer.owl, the drawer as it ships.",
            )
        private const val GESTURE_ACTIONS =
            "\"none\" nothing, a panel's file name in ~/.config/omalauncher/widgets (\"my-panel.owl\") that panel, \"notifications\" or \"quick-settings\" Android's own, \"lock\" locks the screen (the launcher from GitHub and F-Droid, once its accessibility service is on in settings › gestures), and an app's key, as widgets get it from android.drawer (\"a:com.android.settings/.Settings\"), opens the app; a panel or app that's gone, or a panel that doesn't compile, does nothing."
        val SWIPE_DOWN = Setting.Text("gestures.swipe-down", "none", "What swiping down on home opens: $GESTURE_ACTIONS")
        val SWIPE_DOWN_LEFT =
            Setting.Text(
                "gestures.swipe-down-left",
                "same",
                "What a swipe down that starts on the left half of the screen opens instead: \"same\" what swipe-down does, or anything swipe-down takes.",
            )
        val SWIPE_DOWN_RIGHT =
            Setting.Text(
                "gestures.swipe-down-right",
                "same",
                "What a swipe down that starts on the right half of the screen opens instead: \"same\" what swipe-down does, or anything swipe-down takes.",
            )
        val DOUBLE_TAP = Setting.Text("gestures.double-tap", "none", "What a double tap on home does where no tile or face takes the taps: $GESTURE_ACTIONS")

        fun promptBarGap(style: Style) = style[PROMPT_BAR_GAPS_OUT].takeIf { it >= 0 } ?: style[GAPS_OUT]

        fun promptBarRadius(style: Style) = style[PROMPT_BAR_RADIUS].takeIf { it >= 0 } ?: 16.0 * style[CORNER_SCALE]
    }

    @Immutable
    class Bar(
        name: String,
        what: String,
    ) {
        val framed = Setting.Flag("$name.framed", false, "$what on a band of the tiles' glass; false leaves the bare wallpaper.")
        val background = Setting.Color("$name.background", "The band's color: \"theme\" is the theme's background, like the tiles.")
        val opacity = Setting.Number("$name.opacity", GLASS, 0.0..1.0, "How much the band covers the wallpaper: ${Toml.format(GLASS)} like the tiles by default (widgets.opacity), 1 solid.")
        val border = Setting.Color("$name.border", "The line on the band's side facing the widgets: \"theme\" follows widgets.border.", noneAllowed = true)
        val borderWidth = Setting.Number("$name.border-width", 2.0, 0.0..8.0, "How thick that line is, in dp; 0 draws none.")
        val all = listOf(framed, background, opacity, border, borderWidth)
    }
}

/**
 * Holds only what differs from the defaults. Keys it doesn't know are kept,
 * for a newer launcher (after a downgrade) or a typo the user can still see and fix.
 */
object StyleFile {
    /** The file's format. Bump it with a step in [MIGRATIONS] when a key is renamed or a value's meaning changes. */
    const val VERSION = 1
    const val VERSION_KEY = "version"

    /**
     * MIGRATIONS[n] turns a version n + 1 table into version n + 2, in place.
     * Adding a setting doesn't need one; renaming or reshaping one does, for
     * example `{ t -> t.remove("icons")?.let { t["icons.monochrome"] = it == "monochrome" } }`.
     */
    val MIGRATIONS: List<(MutableMap<String, Any>) -> Unit> = emptyList()

    val ALL: List<Setting<*>> =
        with(Style) {
            listOf(THEME, BACKGROUND, WALLPAPER, LOCK_WALLPAPER, FONT, APP_TILES, RECENT_APPS, APP_ANIMATION, EMPTY_PAGE_LEFT, EMPTY_PAGE_RIGHT, PARALLAX, PAGE_TURN, HOME_PAGE, COLUMNS, FORCE_SINGLE_PAGE, COVER_SCREEN, UNFOLDED_LAYOUT, UNFOLDED_COLUMNS, GAPS_IN, GAPS_OUT, TILE_OPACITY, TILE_FROST, TILE_BORDER_WIDTH, TILE_BORDER, TILE_BORDER_FOCUSED) +
                listOf(SCREEN_GAPS_OUT, SCREEN_BORDER_WIDTH, SCREEN_WRAP, KEYBAR_GAPS_OUT, KEYBAR_BORDER_WIDTH, PROMPT_BAR_GAPS_OUT, PROMPT_BAR_RADIUS, MONOCHROME_ICONS, ICON_PACK, ICON_STYLE, CORNER_SCALE) +
                listOf(STATUS_BAR_SHOWN) + STATUS_BAR.all + NAVIGATION_BAR.all + listOf(TERMINAL_BUILT_IN, TERMINAL_FONT, TERMINAL_TEXT, TERMINAL_SUGGESTIONS, TERMINAL_SPLASH, KEYBOARD_BUTTON, SWIPE_UP, SWIPE_DOWN, SWIPE_DOWN_LEFT, SWIPE_DOWN_RIGHT, DOUBLE_TAP)
        }

    private val byKey = ALL.associateBy { it.key }

    /** A file without a version was written by hand against the current defaults.toml; one below 1 reads as the first. */
    fun versionOf(table: Map<String, Any>) = ((table[VERSION_KEY] as? Double)?.toInt() ?: VERSION).coerceAtLeast(1)

    /** A newer one (after a downgrade) is left as it is. */
    fun migrate(table: MutableMap<String, Any>) {
        var v = versionOf(table)
        while (v < VERSION) {
            MIGRATIONS[v - 1](table)
            v++
        }
        table[VERSION_KEY] = maxOf(v, VERSION).toDouble()
    }

    class Decoded(
        val style: Style,
        val problems: List<String>,
    )

    fun decode(
        table: Map<String, Any>,
        previous: Style = Style(),
    ): Decoded {
        val values = HashMap<String, Any?>()
        val problems = ArrayList<String>()
        for ((key, value) in table) {
            if (key == VERSION_KEY) continue
            val setting = byKey[key]
            if (setting == null) {
                problems += "$key: not a setting; see defaults.toml"
                continue
            }
            try {
                values[key] = setting.decode(value)
            } catch (e: IllegalArgumentException) {
                values[key] = previous[setting]
                problems += "$key: ${e.message}; keeping ${previous[setting]?.let(Toml::format) ?: "it unset"}"
            }
        }
        return Decoded(Style(values), problems)
    }

    fun encode(
        table: Map<String, Any>,
        style: Style,
    ): LinkedHashMap<String, Any> {
        val out = LinkedHashMap<String, Any>()
        out[VERSION_KEY] = (table[VERSION_KEY] as? Double) ?: VERSION.toDouble()
        for ((k, v) in table) if (k != VERSION_KEY && k !in byKey) out[k] = v
        for (setting in ALL) style[setting]?.takeIf { it != setting.default }?.let { out[setting.key] = it }
        return out
    }

    const val HEADER =
        "# The launcher's style. The Style menu writes it too; settings left out have\n" +
            "# their default, and defaults.toml next to this file lists them all.\n" +
            "# Changes show on the phone within a second; errors.txt says what was ignored.\n\n"

    fun defaultsText(): String =
        buildString {
            append("# Every setting style.toml takes, at its default. Copy what you want to change into\n")
            append("# style.toml next to this file. The launcher rewrites this file on updates.\n\n")
            append("$VERSION_KEY = $VERSION\n")
            var section = ""
            for (setting in ALL) {
                val s = setting.key.substringBefore('.', "")
                if (s != section) {
                    section = s
                    append("\n[").append(s).append("]\n")
                } else {
                    append('\n')
                }
                append("# ").append(setting.doc).append('\n')
                val name = setting.key.substringAfter('.')
                val default = setting.default
                if (default == null) append("# ").append(name).append(" = \"…\"\n") else append(name).append(" = ").append(Toml.format(default)).append('\n')
            }
        }
}
