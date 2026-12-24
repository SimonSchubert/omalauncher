package dev.omalauncher

import dev.omalauncher.linux.Proot
import dev.omalauncher.voice.VoiceSetup
import dev.omalauncher.voice.voicePrompt
import dev.omalauncher.widgets.WidgetEngine

val LAUNCHER_VOICE =
    VoiceSetup(
        prompt = voicePrompt(itself = "the launcher you run in", command = "omalauncher", misheard = "\"all my launcher\", \"home alarm show\""),
        smallFolder = "${Proot.GUEST_HOME}/${WidgetEngine.GUEST_DIR}",
    )
