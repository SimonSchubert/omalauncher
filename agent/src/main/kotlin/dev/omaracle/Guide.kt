package dev.omaracle

import dev.omalauncher.linux.Proot
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import java.io.File

private const val GUIDE = "$CONFIG_DIR/README.md"

private val GLOBAL_FILES = listOf(".claude/CLAUDE.md", ".codex/AGENTS.md", ".config/opencode/AGENTS.md", ".qwen/QWEN.md")

val AGENT_GUIDE =
    """
    # Omaracle

    This Arch system runs inside an Android app, Omaracle, with which the user talks to you; its source is at
    https://github.com/SimonSchubert/omalauncher, in the folders agent and core.

    ## This Linux

    It's Arch Linux ARM under proot, not a booted system: you are root already (no sudo needed), and there is no
    systemd (systemctl, services and timers don't work), no cron, no Docker and no kernel modules. A server or bot
    runs only as long as the terminal or the conversation it was started in, and nothing starts it again. There is no
    display: programs with a window don't work.

    Install packages with pacman or yay, command-line tools with mise. A Chromium that a tool downloads needs
    --no-sandbox, as you are root, and --headless.

    ## Files

    /sdcard is the phone's own storage, but it shows only the files Linux put there itself: save files for the user's
    other apps in /sdcard/Download or /sdcard/Documents (pictures in /sdcard/Pictures). The user's other files are in
    the phone folders they let Linux reach, which have no path: `omaracle folders` lists them, `omaracle ls`, `get`
    and `put` list and copy files in and out, and `omaracle pick` lets the user choose any file on the phone.
    `xdg-open` opens http(s) links in Android's browser.

    ## The phone and its apps

    `omaracle screen` lists what's on the screen, `omaracle screen shot` takes a picture of it, `omaracle screen open`
    starts an app by its name or opens a link, and `omaracle screen tap`, `type`, `scroll` and the others use the app in
    front; the user is asked once for each app. List the screen again after acting, to see what came of it.
    It needs "screen control" on in Omaracle's settings.

    `omaracle location`, `omaracle calendar [days]` and `omaracle battery` print JSON, where the user allowed it.
    `omaracle notify <title> [text]` puts a notification on the phone, to tell the user something they should know while
    away; `omaracle share <file>...` opens Android's share sheet. `omaracle --help` says more.
    """.trimIndent() + "\n"

private val POINTER =
    """
    # Omaracle

    This Linux runs inside an Android app, Omaracle, as Arch Linux ARM under proot. Before working on the phone or its
    apps, or on why something doesn't work in this Linux (there is no systemd), read ~/$GUIDE: Omaracle keeps it up to date.
    """.trimIndent() + "\n"

fun guides(proot: Proot): List<Managed> =
    listOf(Managed.text(File(proot.home, GUIDE), Policy.Owned) { AGENT_GUIDE }) +
        (listOf("AGENTS.md", "CLAUDE.md") + GLOBAL_FILES).map { Managed.text(File(proot.home, it), Policy.Seeded) { POINTER } }
