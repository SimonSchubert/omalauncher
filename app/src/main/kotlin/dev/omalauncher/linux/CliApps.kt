package dev.omalauncher.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

internal val CLI_APPS =
    mapOf(
        "aerc" to "aerc",
        "asciiquarium" to "Asciiquarium",
        "bastet" to "Bastet",
        "broot" to "Broot",
        "btm" to "bottom",
        "btop" to "btop",
        "calcurse" to "Calcurse",
        "castero" to "Castero",
        "cava" to "Cava",
        "cliamp" to "Cliamp",
        "cmatrix" to "CMatrix",
        "cmus" to "cmus",
        "elinks" to "ELinks",
        "gdu" to "gdu",
        "glances" to "Glances",
        "glow" to "Glow",
        "htop" to "htop",
        "irssi" to "Irssi",
        "lazydocker" to "lazydocker",
        "lazygit" to "lazygit",
        "lf" to "lf",
        "lynx" to "Lynx",
        "mc" to "Midnight Commander",
        "moon-buggy" to "Moon Buggy",
        "musikcube" to "musikcube",
        "mutt" to "Mutt",
        "ncdu" to "ncdu",
        "ncmpcpp" to "ncmpcpp",
        "neomutt" to "NeoMutt",
        "nethack" to "NetHack",
        "newsboat" to "Newsboat",
        "nnn" to "nnn",
        "nudoku" to "nudoku",
        "posting" to "Posting",
        "ranger" to "ranger",
        "sc-im" to "sc-im",
        "spf" to "superfile",
        "spotify_player" to "spotify_player",
        "tty-clock" to "tty-clock",
        "vd" to "VisiData",
        "weechat" to "WeeChat",
        "wiki-tui" to "wiki-tui",
        "zellij" to "Zellij",
    )

private const val SYSTEM_BIN = "usr/bin"

private val OWN_BINS = listOf("usr/local/bin", "root/.local/bin")

private val WRAPPED_BY_LAUNCHER = setOf("btop")

private fun ownPrograms(command: String) = if (command in WRAPPED_BY_LAUNCHER) emptyList() else OWN_BINS.map { "$it/$command" }

private fun File.existsOrIsLink() = Files.exists(toPath(), LinkOption.NOFOLLOW_LINKS)

private val LinuxApp.command get() = exec.substringBefore(' ').substringAfterLast('/')

private val LinuxApp.isCli get() = id in CLI_APPS && command == id

private fun hasCommand(
    rootfs: File,
    command: String,
) = (ownPrograms(command) + "$SYSTEM_BIN/$command").any { File(rootfs, it).existsOrIsLink() }

internal fun withCliApps(
    entries: List<LinuxApp>,
    entryIds: Set<String>,
    rootfs: File,
): List<LinuxApp> {
    val installed = entries.filter { !it.isCli || hasCommand(rootfs, it.command) }
    val commands = installed.mapTo(HashSet()) { it.command }
    val unlisted = CLI_APPS.filterKeys { it !in entryIds && it !in commands && hasCommand(rootfs, it) }
    return installed + unlisted.map { (command, name) -> LinuxApp(name, command, terminal = true, id = command, wmClass = null, icon = command) }
}

sealed interface AppRemoval {
    data class Package(
        val name: String,
    ) : AppRemoval

    data class Program(
        val file: File,
        val guestPath: String,
    ) : AppRemoval

    data class Entry(
        val file: File,
    ) : AppRemoval
}

private val LAUNCHER_COMMANDS = setOf(FILES_COMMAND, VOICE_COMMAND, TERMINAL_COMMAND, OMATERMINAL_COMMAND, EDIT_COMMAND)

class AppRemovals(
    private val rootfs: File,
    private val applications: File,
) {
    private val localDb = File(rootfs, "var/lib/pacman/local")

    private var read: Triple<Set<String>, Set<String>, Map<String, String>>? = null

    fun of(apps: List<LinuxApp>): Map<String, AppRemoval> {
        val owners = owners(apps.flatMapTo(HashSet()) { listOf(it.entryPath, it.programPath) })
        return apps.mapNotNull { app -> removal(app, owners)?.let { app.id to it } }.toMap()
    }

    private val LinuxApp.entryPath get() = "usr/share/applications/$id.desktop"

    private val LinuxApp.programPath get() = "$SYSTEM_BIN/$command"

    private fun removal(
        app: LinuxApp,
        owners: Map<String, String>,
    ): AppRemoval? {
        if (app.exec in LAUNCHER_COMMANDS || app.id.startsWith(AGENT_ENTRY)) return null
        if (app.isCli) {
            ownPrograms(app.command).firstOrNull { File(rootfs, it).existsOrIsLink() }?.let { return AppRemoval.Program(File(rootfs, it), "/$it") }
        }
        val owner = owners[app.entryPath] ?: if (app.isCli) owners[app.programPath] else null
        if (owner != null) return AppRemoval.Package(owner).takeIf { owner !in PROTECTED_PACKAGES }
        return File(applications, "${app.id}.desktop").takeIf { !app.isCli && it.existsOrIsLink() }?.let(AppRemoval::Entry)
    }

    @Synchronized
    private fun owners(paths: Set<String>): Map<String, String> {
        val packages = localDb.list().orEmpty().toSet()
        read?.let { (db, asked, found) -> if (db == packages && asked == paths) return found }
        val found = HashMap<String, String>()
        for (dir in packages) {
            val files = File(localDb, "$dir/files").takeIf { it.isFile } ?: continue
            files.forEachLine { if (it in paths) found[it] = packageName(dir) }
        }
        read = Triple(packages, paths, found)
        return found
    }
}
