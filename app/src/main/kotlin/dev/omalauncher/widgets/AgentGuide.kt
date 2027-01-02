package dev.omalauncher.widgets

import dev.omalauncher.theme.StyleStore
import java.io.File

internal object AgentGuide {
    /** Grok, Devin, Muse Code and Kilo read Claude Code's file too, Cursor CLI finds ~/AGENTS.md from any folder in ~, and Hermes has only ~/.hermes/SOUL.md, its persona. */
    private val GLOBAL_FILES =
        listOf(
            ".claude/CLAUDE.md",
            ".codex/AGENTS.md",
            ".config/opencode/AGENTS.md",
            ".qwen/QWEN.md",
            ".copilot/copilot-instructions.md",
            ".config/crush/CRUSH.md",
            ".gemini/GEMINI.md",
            ".omp/agent/AGENTS.md",
            ".kimi-code/AGENTS.md",
            ".minimax/AGENTS.md",
            ".kiro/steering/AGENTS.md",
            ".config/amp/AGENTS.md",
            ".commandcode/AGENTS.md",
        )

    private val GLOBAL_FILES_HIDING_CLAUDE_MD = listOf(".pi/agent/AGENTS.md", ".ori/AGENTS.md")

    fun globalFiles(home: File): List<File> =
        GLOBAL_FILES.map { File(home, it) } +
            GLOBAL_FILES_HIDING_CLAUDE_MD.map { File(home, it) }.filterNot { it.resolveSibling("CLAUDE.md").exists() }

    private val GLOBAL_POINTER =
        """
        # omalauncher

        This Linux runs inside an Android launcher, omalauncher, as Arch Linux ARM under proot. Before working on
        the phone, its home screen, widgets or apps (`.owl` files), or on why something doesn't work in this Linux
        (there is no systemd), read ~/${WidgetEngine.GUEST_GUIDE}: the launcher keeps it up to date.
        """.trimIndent() + "\n"

    private const val LINUX_SECTION = "\n\n## This Linux"

    private const val STORAGE = "{storage}"

    private val GUIDE =
        """
        # omalauncher

        This Arch system runs inside an Android launcher, omalauncher; its source is at
        https://github.com/SimonSchubert/omalauncher, should you need to understand how the launcher works.

        ## This Linux

        It's Arch Linux ARM under proot, not a booted system: you are root already (no sudo needed), and there is no
        systemd (systemctl, services and timers don't work), no cron, no Docker and no kernel modules. A server, bot or
        gateway keeps running in the background, but only as long as the terminal or window it was started in stays
        open, and nothing starts it again: run it in the foreground there. An agent's own scheduler is such a program:
        Hermes's cron jobs and messaging bots only run while a window with Hermes is open.

        Install packages with pacman or yay, command-line tools with mise. A Chromium that a tool downloads
        (Playwright, an agent's browser) needs --no-sandbox, as you are root, and its libraries from pacman: nss
        at-spi2-core libcups libxcomposite libxdamage libxrandr mesa cairo pango.

        ## Files and apps

        $STORAGE
        Save files for the user's other apps in /sdcard/Download or /sdcard/Documents (pictures in /sdcard/Pictures). The user's other
        files are in the phone folders they let Linux reach, which have no path: `omalauncher folders` lists them,
        `omalauncher ls`, `get` and `put` list and copy files in and out, and `omalauncher pick` lets the user choose
        any file on the phone. What the user shares to Linux from another app's share sheet is saved in ~/Downloads,
        text and links as a shared-<date>-<time>.txt file.

        xdg-open opens http(s) links in Android's browser; `omarchy-edit <file>` opens a file in the launcher's
        editor and `omarchy-files [folder]` its file manager; `omaterminal` opens a terminal window and
        `omarchy-voice` the voice screen, where the user talks with an agent. GUI apps (Wayland) open as windows on
        the launcher.

        ## Widgets, apps and panels

        Home-screen widgets are `.owl` files in ~/${WidgetEngine.GUEST_DIR}, written in a small declarative language documented in
        README.md there (and docs/ next to it); so are apps for the app drawer (`app "name" { }`) and panels that
        swiping up or down or a double tap on home opens (`panel "name" { }`, picked with gestures.swipe-up, gestures.swipe-down and gestures.double-tap in
        ~/${StyleStore.GUEST_DIR}/${StyleStore.FILE}). When the user asks for an app, a game or a tool for the phone,
        write it as an owl app unless they ask for something else, such as a web page or a Linux program; README.md
        lists games and other examples to start from.

        The app drawer is the panel drawer.owl there: to change the drawer, edit it; .stock-drawer.owl is the drawer
        as this launcher ships it. Likewise keybar.owl (`keybar "name" { }`) is the terminal key bar over the soft
        keyboard while typing in a terminal, and .stock-keybar.owl the bar as shipped; strip.owl (`strip "name" { }`)
        is the strip of recent apps above home's prompt bar, and .stock-strip.owl the strip as shipped.

        An animated wallpaper for the lock screen or home is a `wallpaper "name" { }` file there (docs/wallpapers.md),
        picked in ${StyleStore.FILE} with wallpaper for home and lock-wallpaper for the lock screen. When the user asks for a
        live wallpaper or an animated lock screen, write one. Only the user can make the launcher Android's wallpaper, once,
        in settings › style › wallpaper; owl-check says whether they have.

        Saved files show up on the phone within a second. After saving, run `owl-check <file>`: it prints the errors
        and the path of a PNG of the tile or view, drawn with live data; look at it to check the layout. examples/
        holds more widgets to learn from or move up to use. Scripts and hooks can set a running widget's state or
        refresh it with `owl-send <file> set <state> <value>` and `owl-send <file> refresh`.

        To add a real Android app widget as its own home-screen tile, long-press empty home space,
        choose “Add Android widget”, then select and configure the provider. The widget appears as a
        standalone resizable tile; Android widgets cannot be embedded inside an OWL file. Remove its
        tile through the launcher's normal home-tile removal action.

        The launcher's store has reviewed widgets, faces, apps, panels and wallpapers by others, which only the user
        installs, on the phone. docs/sharing.md says how to publish one there or share a file as a link.
        ## The launcher's look and home

        The launcher's look (theme, the wallpapers of home and the lock screen, an image or an animated one each, tile
        spacing and borders, corners, the system bars' colors, the terminals' font) is ~/${StyleStore.GUEST_DIR}/${StyleStore.FILE}; ${StyleStore.DEFAULTS} next to it lists
        every setting with its default and range, the gestures on home among them. Changes show within a second;
        ${StyleStore.ERRORS} there says what was ignored and why.

        A theme is a folder: Omarchy's are in ~/.local/share/omarchy/themes, the user's own in ~/.config/omarchy/themes,
        where one with the same name overrides Omarchy's file by file. To make one, write
        ~/.config/omarchy/themes/<name>/colors.toml (the name in lowercase letters, digits and dashes) with the keys
        of one of Omarchy's, put images in backgrounds/ next to it, and set `theme = "<name>"` in ${StyleStore.FILE}. It
        colors the launcher, the widgets, the terminals and the Linux apps. A theme is read when it's picked: to show
        an edit to the one in use, set another, wait a second or two and set it again.

        Where everything on home is (pages in order, faces, widgets, pinned apps and folders, each tile's cell) is
        ~/${HomeStore.GUEST_DIR}/${HomeStore.FILE}; edit it to move, resize or pin things or reorder pages;
        ${HomeStore.ERRORS} next to it says what was left out and why. docs/home.md in the widgets folder explains it.

        ## The phone

        The phone's approximate location, its calendar, the AirPods connected to it, its battery, what its
        air pressure, light, temperature and humidity sensors read and the steps walked today are
        `omalauncher location`, `omalauncher calendar [days]`, `omalauncher airpods`, `omalauncher battery`,
        `omalauncher environment` and `omalauncher steps`
        (JSON; `omalauncher --help` says more), where the launcher was allowed them.
        `omalauncher notify <title> [text]` puts a notification on the phone, to tell the user something they should
        know while away, such as a long task being done; `omalauncher share <file>...` opens Android's share sheet for files, to send them on
        with an app the user picks. `omalauncher version` prints the launcher's version and the commands it has.

        `omalauncher modes` says what's on: Do Not Disturb, the ringer, the torch, battery saver, airplane mode, Wi-Fi,
        Bluetooth, location, rotation, the dark theme and the brightness. `omalauncher dnd on|off|priority|alarms|none` and
        `omalauncher torch on|off|<1-100>` switch the first and the torch; the others only the user can, in Android's
        settings. `omalauncher volume` reads the volumes and `omalauncher volume <0-100>|up|down|mute|unmute [ring|notification|alarm]`
        sets one, the media volume unless another is named. `omalauncher media` is what's playing, and
        `omalauncher media play` (pause, toggle, next, previous, open, `seek <seconds>`) controls that player.
        `omalauncher alarm` is the next alarm; setting one takes the clock app.

        `omalauncher sms` lists the text threads and `omalauncher sms thread <id>` one thread's texts;
        `omalauncher calls` the last calls; `omalauncher contacts [name]` the contacts with their numbers, to find
        whom the user means. `omalauncher sms send <number> <text>` sends a text and `omalauncher calls call <number>`
        starts a call: the user is asked first on a card, once for the messaging app and once for the phone app, and a
        no (exit 3) is final, so stop and tell them. Send only what the user asked for, to the number they meant;
        when a name matches several contacts, ask which. Where the card can't be shown (exit 3 says so),
        `omalauncher sms write <number> [text]` and `omalauncher calls dial <number>` open the messaging or phone app
        filled in, for the user to send or call themselves. Texts hold login codes and private talk: read them only
        for what the user asked, and don't pass them on.

        ## Other devices

        Connected devices (the user's other phones and Omarchy computers with the Omalauncher plugin) keep widgets,
        their `persist` values, the theme and the background the same as this phone, over SSH on the local network.
        `omalauncher devices` lists them both ways, with what syncs with each;
        `omalauncher devices sync <device> theme|background on|off` and `… widget <name> on|off` change that,
        `omalauncher devices disconnect <device>` forgets one, and `omalauncher devices connect` puts a code on the
        screen for the user to scan with the other device. Only the user can accept a device, by confirming on the
        one that scans. `omalauncher-sync call <request>…` sends one request to a device this phone follows and
        prints its JSON answer (`omalauncher-sync --help` lists them: its widgets, a widget's file or values, its
        theme…); `--device=<name>` picks one when there are several.
        """.trimIndent() + "\n"

    fun pointer(limits: BuildLimits) = GLOBAL_POINTER + "\n" + limits.abilities

    fun guide(limits: BuildLimits) = GUIDE.replaceFirst(LINUX_SECTION, "\n\n" + limits.abilities + LINUX_SECTION.drop(1)).replaceFirst(STORAGE, limits.storage) + limits.guide

    fun guideCopy(limits: BuildLimits) =
        guide(limits).replaceFirst(
            "\n\n## What you can do here",
            "\n\nThe launcher keeps this file up to date until it's edited; ~/${WidgetEngine.GUEST_GUIDE} always matches the installed " +
                "launcher, so where the two differ, that one is right.\n\n## What you can do here",
        )
}
