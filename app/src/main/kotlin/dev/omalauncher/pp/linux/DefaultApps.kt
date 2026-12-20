package dev.omalauncher.pp.linux

import dev.omalauncher.pp.upgrade.Managed
import dev.omalauncher.pp.upgrade.Policy
import java.io.File

const val FILES_COMMAND = "omarchy-files"

const val VOICE_COMMAND = "omarchy-voice"

const val TERMINAL_COMMAND = "foot"

const val OMATERMINAL_COMMAND = "omaterminal"

const val EDIT_COMMAND = "omarchy-edit"

private fun entry(
    name: String,
    exec: String,
    terminal: Boolean = true,
    icon: String? = null,
) = buildString {
    append("[Desktop Entry]\nType=Application\nName=$name\nExec=$exec\nTerminal=$terminal\n")
    if (icon != null) append("Icon=$icon\n")
}

/** A file in ~/.local/share/applications overrides the package's entry of the same name, as XDG specifies. */
private val CURATED =
    mapOf(
        "foot" to entry("Terminal", TERMINAL_COMMAND, terminal = false, icon = "foot"),
        "btop" to entry("btop", "btop", icon = "btop"),
        "omarchy-files" to entry("Files", FILES_COMMAND, terminal = false, icon = bundledIcon("files")),
        "micro" to entry("Editor", EDIT_COMMAND, terminal = false, icon = bundledIcon("editor")),
        "omarchy-voice" to entry("Voice", VOICE_COMMAND, terminal = false, icon = bundledIcon("voice")),
        "cliamp" to entry("Cliamp", "cliamp", icon = bundledIcon("cliamp")),
    )

private val OMATERMINAL = OMATERMINAL_COMMAND to entry("omaterminal", OMATERMINAL_COMMAND, terminal = false, icon = bundledIcon("omaterminal"))

private val HIDDEN = listOf("avahi-discover", "bssh", "bvnc", "footclient", "foot-server", "vim", "nvim", "yazi")

/**
 * Chromium and VS Code refuse to start as root without these, and the guest only has root: tapping their
 * icon did nothing. Both read a flags file: Arch's chromium launcher, and the `code` wrapper of the AUR's
 * visual-studio-code-bin (Arch Linux ARM packages no VS Code). VS Code also wants its data directory
 * named, so it gets the one it uses anyway.
 */
private val ROOT_FLAGS =
    mapOf(
        "chromium-flags.conf" to "--no-sandbox\n",
        "code-flags.conf" to "--no-sandbox\n--user-data-dir=${Proot.GUEST_HOME}/.config/Code\n",
    )

fun rootFlags(home: File): List<Managed> = ROOT_FLAGS.map { (name, content) -> Managed.text(File(home, ".config/$name"), Policy.Seeded) { content } }

fun defaultApps(
    applications: File,
    omaterminal: Boolean,
): List<Managed> {
    val hidden = HIDDEN.associateWith { "[Desktop Entry]\nType=Application\nName=$it\nNoDisplay=true\n" }
    val curated = if (omaterminal) CURATED + OMATERMINAL else CURATED
    return (curated + hidden).map { (id, content) -> Managed.text(File(applications, "$id.desktop"), Policy.Seeded) { content } }
}
