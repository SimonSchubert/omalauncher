package dev.omalauncher.pp.widgets

import dev.omalauncher.pp.jobs.Jobs
import dev.omalauncher.pp.jobs.JobsFile
import dev.omalauncher.pp.theme.StyleStore

internal object AgentGuide {
    /** Global instructions of agents that don't read ~/AGENTS.md or ~/CLAUDE.md from a project of their own: Codex, OpenCode, Qwen Code, and Claude Code outside ~. */
    val GLOBAL_FILES = listOf(".claude/CLAUDE.md", ".codex/AGENTS.md", ".config/opencode/AGENTS.md", ".qwen/QWEN.md")

    private val GLOBAL_POINTER =
        """
        # OmaLauncher++

        This Linux runs inside an Android launcher, OmaLauncher++ (a fork of Omalauncher), as Arch Linux ARM under
        proot. Before working on the phone, its home screen, widgets or apps (`.owl` files), or on why something
        doesn't work in this Linux (there is no systemd), read ~/${WidgetEngine.GUEST_GUIDE}: the launcher keeps it up to date.
        """.trimIndent() + "\n"

    private const val LINUX_SECTION = "\n\n## This Linux"

    private val GUIDE =
        """
        # OmaLauncher++

        This Arch system runs inside an Android launcher, OmaLauncher++ (a fork of Omalauncher); its source is at
        https://github.com/johannSo/omalauncher.pp, should you need to understand how the launcher works.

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

        /sdcard is the phone's own storage, but it shows only the files Linux put there itself: save files for the
        user's other apps in /sdcard/Download or /sdcard/Documents (pictures in /sdcard/Pictures). The user's other
        files are in the phone folders they let Linux reach, which have no path: `omalauncher folders` lists them,
        `omalauncher ls`, `get` and `put` list and copy files in and out, and `omalauncher pick` lets the user choose
        any file on the phone. What the user shares to Linux from another app's share sheet is saved in ~/Downloads,
        text and links as a shared-<date>-<time>.txt file.

        xdg-open opens http(s) links in Android's browser; `omarchy-edit <file>` opens a file in the launcher's
        editor and `omarchy-files [folder]` its file manager; GUI apps (Wayland) open as windows on the launcher.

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

        ## The launcher's look and home

        The launcher's look (theme, the wallpapers of home and the lock screen, an image or an animated one each, tile
        spacing and borders, corners, the system bars' colors, the terminals' font) is ~/${StyleStore.GUEST_DIR}/${StyleStore.FILE}; ${StyleStore.DEFAULTS} next to it lists
        every setting with its default and range. Changes show within a second; ${StyleStore.ERRORS} there says what
        was ignored and why.

        Where everything on home is (pages in order, faces, widgets, pinned apps and folders, each tile's cell) is
        ~/${HomeStore.GUEST_DIR}/${HomeStore.FILE}; edit it to move, resize or pin things or reorder pages;
        ${HomeStore.ERRORS} next to it says what was left out and why. docs/home.md in the widgets folder explains it.

        ## The launcher's MCP server and agent jobs

        The launcher is also an MCP server, `omalauncher-mcp` (already added to Claude Code, Codex, OpenCode,
        Copilot, Crush and Cursor's configs), with tools that check a change before applying it: get_home_layout,
        set_home_layout, list_pages and set_widget_look (one widget's own opacity and outline); list_widgets,
        read_widget, write_widget and check_owl; list_themes, get_theme and set_theme; get_style and
        set_style_value; list_apps and open_app; show_toast. Prefer them to editing the files when they're
        available.

        Scheduled agent jobs (a prompt run by a coding agent, headless, daily at 07:00 or on any schedule) are
        ~/${Jobs.GUEST_DIR}/${JobsFile.NAME}; README.md next to it explains the file, the permissions a job runs
        with, and where each job's output and status go (status.json there is what widgets read).

        ## The phone

        The phone's approximate location, its calendar, the AirPods connected to it, its battery, what its
        air pressure, light, temperature and humidity sensors read and the steps walked today are
        `omalauncher location`, `omalauncher calendar [days]`, `omalauncher airpods`, `omalauncher battery`,
        `omalauncher environment` and `omalauncher steps`
        (JSON; `omalauncher --help` says more), where the launcher was allowed them.
        `omalauncher notify <title> [text]` puts a notification on the phone, to tell the user something they should
        know while away, such as a long task being done; `omalauncher share <file>...` opens Android's share sheet for files, to send them on
        with an app the user picks. `omalauncher version` prints the launcher's version and the commands it has.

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

    fun guide(limits: BuildLimits) = GUIDE.replaceFirst(LINUX_SECTION, "\n\n" + limits.abilities + LINUX_SECTION.drop(1)) + limits.guide

    fun guideCopy(limits: BuildLimits) =
        guide(limits).replaceFirst(
            "\n\n## What you can do here",
            "\n\nThe launcher keeps this file up to date until it's edited; ~/${WidgetEngine.GUEST_GUIDE} always matches the installed " +
                "launcher, so where the two differ, that one is right.\n\n## What you can do here",
        )
}
