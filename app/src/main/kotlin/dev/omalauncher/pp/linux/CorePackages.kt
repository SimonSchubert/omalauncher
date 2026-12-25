package dev.omalauncher.pp.linux

object CorePackages {
    const val STEP = "packages-2"

    val ALL =
        listOf(
            "foot", "ttf-dejavu", "btop", "fastfetch", "ttf-jetbrains-mono", "ttf-nerd-fonts-symbols-mono",
            "neovim", "starship", "eza", "bat", "fd", "ripgrep", "fzf", "zoxide", "tmux", "gum", "jq", "tealdeer",
            "man-db", "less", "dua-cli", "inxi", "whois", "git", "bash-completion", "pulseaudio", "pulseaudio-alsa", "micro",
            // What scripts and the Arch wiki take for granted: `hostname`, and `sudo -u` to run a service as its own user
            // (`su postgres` says the account expired, as Arch locks system accounts).
            "inetutils", "sudo",
        )

    val OPTIONAL = setOf("btop")

    /** `-Rns base` would take pacman and bash with it; pacman refuses to remove what something else requires. */
    val PROTECTED = ALL.toSet() - OPTIONAL + setOf("base", "archlinuxarm-keyring")
}
