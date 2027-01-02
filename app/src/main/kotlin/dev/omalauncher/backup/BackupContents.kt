package dev.omalauncher.backup

import dev.omalauncher.linux.LinuxAppList
import kotlin.reflect.KClass

enum class BackupPart(
    val id: String,
    val folders: List<String> = emptyList(),
    val singleFiles: List<String> = emptyList(),
) {
    Home("home", listOf("home", "widgets", "widget-state", "widget-picked"), listOf("launcher-managed.json")),
    Keys("keys"),
    Style("style", listOf("style", "themes", "backgrounds")),
    Settings("settings", singleFiles = listOf("voice/settings.json")),
    LinuxApps("linux-apps", singleFiles = listOf(LinuxAppList.FILE)),
    ;

    val roots get() = folders + singleFiles

    companion object {
        fun ofFile(path: String) = entries.firstOrNull { path in it.singleFiles || path.substringBefore('/') in it.folders }
    }
}

object BackupContents {
    const val DIR = "backup"

    private val widgetCaches = setOf(".errors", ".check", ".inbox", ".preview", ".review", ".removed")

    val leftOutFiles =
        setOf(
            DIR,
            "arch", "tmp", "tmp-discarded", "xdg", "sys", "proc", "keymap.xkb", "bwrap-shim", "launcher-font",
            "rootfs-steps.json", "setup-agents", "updates.json", "managed.json",
            "omarchy", "link", "voice", "voip-calls.json", "shader-guard.json", "announcements.json", "halloffame.txt",
        )

    class Prefs(
        private val part: BackupPart? = null,
        val keys: Map<String, BackupPart> = emptyMap(),
        val leftOut: Set<String> = emptySet(),
        private val leftOutPrefix: String? = null,
        private val cleared: Set<String> = emptySet(),
        private val types: Map<String, KClass<*>> = emptyMap(),
    ) {
        fun partOf(key: String): BackupPart? = keys[key] ?: part?.takeUnless { key in leftOut || (leftOutPrefix != null && key.startsWith(leftOutPrefix)) }

        fun checkType(
            key: String,
            value: Any,
        ) {
            val type = types[key] ?: return
            require(type.isInstance(value)) { "$key is a ${value.javaClass.simpleName}, not a ${type.simpleName}" }
        }

        fun clearedWith(parts: Set<BackupPart>) = if (part in parts) cleared else emptySet()
    }

    val prefs =
        mapOf(
            "launcher" to
                Prefs(
                    keys =
                        mapOf(
                            "home_layout_written" to BackupPart.Home,
                            "gesture_swipe_up" to BackupPart.Style,
                            "gestures_in_style" to BackupPart.Style,
                            "terminal_font" to BackupPart.Style,
                            "terminal_text" to BackupPart.Style,
                            "language" to BackupPart.Settings,
                            "proot_cpu_pinning" to BackupPart.Settings,
                        ),
                    leftOut =
                        setOf(
                            "setup_done", "linux_stopped", "home_role_asked", "gpu_wanted", "gpu_checked_build", "gpu_needs_retry_env",
                            "gpu_device", "strip_height_px", "strip_width_px", "pending_android_widget_id", "pending_android_widget_page",
                            "pending_android_widget_provider", "pending_android_widget_screen",
                        ),
                    types =
                        mapOf(
                            "home_layout_written" to String::class,
                            "gesture_swipe_up" to String::class,
                            "gestures_in_style" to Boolean::class,
                            "terminal_font" to String::class,
                            "terminal_text" to String::class,
                            "language" to String::class,
                            "proot_cpu_pinning" to Boolean::class,
                        ),
                ),
            "shortcuts" to Prefs(BackupPart.Home, types = mapOf("items" to String::class, "folders" to String::class)),
            "widget_grid" to Prefs(BackupPart.Home, leftOutPrefix = "portrait_rows_", types = mapOf("layout" to String::class)),
            "themes" to
                Prefs(
                    BackupPart.Style,
                    leftOut = setOf("rendered_by"),
                    cleared = setOf("rendered_by"),
                    types =
                        listOf("theme", "background", "corners", "last_animated").associateWith { String::class } +
                            listOf("mono_icons", "bare_app_icons", "recent_apps", "framed_system_bars").associateWith { Boolean::class },
                ),
            "modes" to Prefs(BackupPart.Settings, types = mapOf("dnd" to String::class, "torch" to Int::class)),
            "editor" to Prefs(keys = mapOf("wrap" to BackupPart.Settings), leftOut = setOf("recent"), types = mapOf("wrap" to Boolean::class)),
            "speech" to Prefs(BackupPart.Settings, types = listOf("tinyasr", "parakeet", "supertonic").associateWith { Boolean::class }),
            "announcements" to Prefs(BackupPart.Settings, types = mapOf("off" to Boolean::class, "dismissed" to Set::class)),
        )

    val leftOutPrefs = setOf("app_usage", "github", "link", "calls", "steps", "screen_agent", "assistant", "permissions_refused", "android_app_widgets")

    fun savesFile(path: String): Boolean {
        if (BackupPart.entries.any { path in it.singleFiles }) return true
        val parts = path.split('/')
        if (parts.size < 2 || parts.any { it.isEmpty() || it == "." || it == ".." }) return false
        val name = parts[1]
        return when (parts[0]) {
            "widgets" -> name !in widgetCaches && !name.endsWith(".tmp")
            "widget-state" -> parts.size == 2 && name.endsWith(".json")
            "style", "home" -> name != "errors.txt" && !name.startsWith(".")
            "themes", "backgrounds", "widget-picked" -> !name.endsWith(".part")
            else -> false
        }
    }
}
