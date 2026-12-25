package dev.omalauncher.pp.backup

import dev.omalauncher.pp.linux.LinuxAppList

enum class BackupPart(
    val id: String,
    val folders: List<String> = emptyList(),
    val singleFiles: List<String> = emptyList(),
) {
    Home("home", listOf("home", "widgets", "widget-state", "widget-picked"), listOf("launcher-managed.json")),
    Keys("keys"),
    Style("style", listOf("style", "themes", "backgrounds")),
    Settings("settings", listOf("apps", "focus", "jobs"), listOf("voice/settings.json")),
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
            "snapshots", "arch.restore", "arch.old", "linux-off", "steps.json",
        )

    class Prefs(
        private val part: BackupPart? = null,
        val keys: Map<String, BackupPart> = emptyMap(),
        val leftOut: Set<String> = emptySet(),
        private val leftOutPrefix: String? = null,
        private val cleared: Set<String> = emptySet(),
    ) {
        fun partOf(key: String): BackupPart? = keys[key] ?: part?.takeUnless { key in leftOut || (leftOutPrefix != null && key.startsWith(leftOutPrefix)) }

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
                    leftOut = setOf("setup_done", "linux_stopped", "home_role_asked", "gpu_wanted", "gpu_checked_build", "gpu_needs_retry_env", "gpu_device", "strip_height_px", "strip_width_px", "gpu_driver_sha256", "widget_values_from_apps"),
                ),
            "shortcuts" to Prefs(BackupPart.Home),
            "widget_grid" to Prefs(BackupPart.Home, leftOutPrefix = "portrait_rows_"),
            "themes" to Prefs(BackupPart.Style, leftOut = setOf("rendered_by"), cleared = setOf("rendered_by")),
            "modes" to Prefs(BackupPart.Settings),
            "editor" to Prefs(keys = mapOf("wrap" to BackupPart.Settings), leftOut = setOf("recent")),
            "speech" to Prefs(BackupPart.Settings),
            "announcements" to Prefs(BackupPart.Settings),
            "private_space" to Prefs(BackupPart.Settings),
        )

    val leftOutPrefs = setOf("app_usage", "github", "link", "calls", "steps", "screen_agent", "assistant", "permissions_refused", "app_widgets", "focus", "jobs")

    fun savesFile(path: String): Boolean {
        if (BackupPart.entries.any { path in it.singleFiles }) return true
        val parts = path.split('/')
        if (parts.size < 2 || parts.any { it.isEmpty() || it == "." || it == ".." }) return false
        val name = parts[1]
        return when (parts[0]) {
            "widgets" -> name !in widgetCaches && !name.endsWith(".tmp")
            "widget-state" -> parts.size == 2 && name.endsWith(".json")
            "style", "home" -> name != "errors.txt" && !name.startsWith(".")
            "apps", "focus", "jobs" -> !name.startsWith(".") && !name.endsWith(".tmp")
            "themes", "backgrounds", "widget-picked" -> !name.endsWith(".part")
            else -> false
        }
    }
}
