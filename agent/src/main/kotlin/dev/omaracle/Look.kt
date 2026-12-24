package dev.omaracle

import dev.omalauncher.theme.Palette

const val TERMINAL_FONT = "JetBrains Mono"

val COLORS =
    mapOf(
        "background" to "#1a1b26",
        "foreground" to "#c0caf5",
        "accent" to "#7aa2f7",
        "cursor" to "#c0caf5",
        "red" to "#f7768e",
        "green" to "#9ece6a",
        "yellow" to "#e0af68",
        "blue" to "#7aa2f7",
        "magenta" to "#bb9af7",
        "cyan" to "#7dcfff",
        "bright_magenta" to "#bb9af7",
        "color0" to "#15161e",
        "color1" to "#f7768e",
        "color2" to "#9ece6a",
        "color3" to "#e0af68",
        "color4" to "#7aa2f7",
        "color5" to "#bb9af7",
        "color6" to "#7dcfff",
        "color7" to "#a9b1d6",
        "color8" to "#414868",
        "color9" to "#f7768e",
        "color10" to "#9ece6a",
        "color11" to "#e0af68",
        "color12" to "#7aa2f7",
        "color13" to "#bb9af7",
        "color14" to "#7dcfff",
        "color15" to "#c0caf5",
    )

fun applyColors() = Palette.apply(COLORS)
