package dev.omalauncher.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

internal val CLI_APPS =
    setOf(
        "aerc",
        "asciiquarium",
        "astroterm",
        "atac",
        "bastet",
        "broot",
        "btm",
        "btop",
        "bulletty",
        "calc",
        "calcurse",
        "castero",
        "chess-tui",
        "cliamp",
        "cmatrix",
        "cmus",
        "cotp",
        "diskonaut",
        "elinks",
        "felix",
        "gdu",
        "genact",
        "glances",
        "glow",
        "gomuks",
        "gurk",
        "htop",
        "irssi",
        "kak",
        "lazygit",
        "lf",
        "links",
        "lynx",
        "mc",
        "moon-buggy",
        "musikcube",
        "mutt",
        "ncdu",
        "ncmpcpp",
        "neomutt",
        "nethack",
        "newsboat",
        "nnn",
        "nudoku",
        "nyancat",
        "poketex",
        "posting",
        "profanity",
        "pulsemixer",
        "qalc",
        "ranger",
        "rebels-in-the-sky",
        "rtorrent",
        "sc-im",
        "spotify_player",
        "taskim",
        "termscp",
        "termusic",
        "tty-clock",
        "ttyper",
        "tv",
        "twt",
        "vd",
        "weechat",
        "wiki-tui",
        "zellij",
    )

private const val SYSTEM_BIN = "usr/bin"

private val OWN_BINS = listOf("usr/local/bin", "root/.local/bin")

private val WRAPPED_BY_LAUNCHER = setOf("btop")

private fun ownPrograms(command: String) = if (command in WRAPPED_BY_LAUNCHER) emptyList() else OWN_BINS.map { "$it/$command" }

private fun File.existsOrIsLink() = Files.exists(toPath(), LinkOption.NOFOLLOW_LINKS)

private val LinuxApp.command get() = exec.substringBefore(' ').substringAfterLast('/')

private val LinuxApp.isCli get() = id in CLI_APPS && command == id

private val ICONS_IN_PACKAGES = mapOf("neomutt" to "/usr/share/neomutt/logo/neomutt-256.png")

internal fun iconFile(
    rootfs: File,
    app: LinuxApp,
): File? {
    val known = app.command.takeIf { it in CLI_APPS }
    val names =
        listOfNotNull(
            app.icon,
            known,
            ICONS_IN_PACKAGES[known],
            known?.let { bundledIcon("cli-$it") },
            bundledIcon("cli").takeIf { app.terminal || known != null },
        )
    return names.firstNotNullOfOrNull { resolveLinuxIcon(rootfs, it) }
}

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
    val unlisted = CLI_APPS.filter { it !in entryIds && it !in commands && hasCommand(rootfs, it) }
    return installed + unlisted.map { command -> LinuxApp(command, command, terminal = true, id = command, wmClass = null, icon = command) }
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
        if (owner != null) return AppRemoval.Package(owner).takeIf { owner !in LAUNCHER_PACKAGES.protected }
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
