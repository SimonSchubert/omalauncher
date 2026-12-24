package dev.omaracle

import dev.omalauncher.linux.CorePackages
import dev.omalauncher.linux.GuestCommand
import dev.omalauncher.linux.Proot
import dev.omalauncher.voice.VoiceSetup
import dev.omalauncher.voice.voicePrompt

const val COMMAND = "omaracle"

const val CONFIG_DIR = ".config/omaracle"

val AGENT_PACKAGES =
    CorePackages(
        step = "packages-1",
        packages =
            listOf(
                "fontconfig", "ttf-jetbrains-mono", "ttf-nerd-fonts-symbols-mono", "bash-completion", "fd", "ripgrep", "jq", "less", "git",
                "micro", "inetutils", "sudo", "unzip", "pulseaudio", "pulseaudio-alsa",
            ),
    )

val AGENT_VOICE =
    VoiceSetup(
        prompt = voicePrompt(itself = "Omaracle, the app you run in", command = COMMAND, misheard = "\"oh miracle\", \"oma oracle\""),
        smallFolder = "${Proot.GUEST_HOME}/$CONFIG_DIR",
        allowsAll = true,
    )

val AGENT_COMMAND = GuestCommand(COMMAND, words = ::ownWords)

private val LAUNCHER_ONLY = setOf("airpods", "environment", "steps", "devices")

private val USAGE_ENTRY = Regex("""^(usage: |       )omalauncher(-sync)? (\S+).*""")

private val DESCRIBED = Regex("""^((?:usage: |       )omalauncher \S.*?\S)( {2,})""")

private val REPLACED =
    listOf(
        "all of screen needs the launcher from\n                                  GitHub or F-Droid, with \"screen lock and\n                                  agents\" on in its settings (permissions)." to
            "all of screen needs \"screen control\" on in\n                                  Omaracle's settings.",
        "no AirPods connected, " to "",
        "The launcher says it has the request (.ack) at once; then it is only slow (AirPods\n# can take a while to link up)." to
            "Omaracle says it has the request (.ack) at once; then it is only slow.",
        "# /usr/local/bin/phone, its name until 0.20, runs this too.\n" to "",
        "calendar, AirPods, battery, sensors and steps as JSON" to "calendar and battery as JSON",
        "the launcher isn't allowed it: a widget showing it asks, or Android's\n     settings for the app (notifications: the launcher's settings, permissions;\n     a phone folder: the launcher's settings, permissions); or the user said no" to
            "Omaracle isn't allowed it: the user turns it on in Omaracle's\n     settings; or the user said no",
        "; a widget that shows it asks, or Android's settings for the app" to "; the user turns it on in Omaracle's settings",
        " (permissions)" to "",
        "the launcher" to "Omaracle",
        "The launcher" to "Omaracle",
        "this launcher" to "this app",
        "OMALAUNCHER" to "OMARACLE",
        "omalauncher" to COMMAND,
    )

fun ownWords(text: String): String {
    val kept = ArrayList<String>()
    var dropping = false
    for (line in text.lines()) {
        val entry = USAGE_ENTRY.find(line)
        if (entry != null) {
            dropping = entry.groupValues[2].isNotEmpty() || entry.groupValues[3] in LAUNCHER_ONLY
        } else if (!line.startsWith(" ")) {
            dropping = false
        }
        if (!dropping) kept += DESCRIBED.replace(line, "$1$2   ")
    }
    return REPLACED.fold(kept.joinToString("\n")) { words, (from, to) -> words.replace(from, to) }
}
