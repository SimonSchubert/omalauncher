package dev.omalauncher.linux

/** `-Rns base` would take pacman and bash with it; pacman refuses to remove what something else requires. */
private val SYSTEM_PACKAGES = setOf("base", "archlinuxarm-keyring")

class CorePackages(
    val step: String,
    val packages: List<String>,
    val optional: Set<String> = emptySet(),
) {
    val protected: Set<String> = packages.toSet() - optional + SYSTEM_PACKAGES
}

val LAUNCHER_PACKAGES =
    CorePackages(
        step = "packages-2",
        packages =
            listOf(
                "foot", "ttf-dejavu", "btop", "fastfetch", "ttf-jetbrains-mono", "ttf-nerd-fonts-symbols-mono",
                "neovim", "starship", "eza", "bat", "fd", "ripgrep", "fzf", "zoxide", "tmux", "gum", "jq", "tealdeer",
                "man-db", "less", "dua-cli", "inxi", "whois", "git", "bash-completion", "pulseaudio", "pulseaudio-alsa", "micro",
                // What scripts and the Arch wiki take for granted: `hostname`, and `sudo -u` to run a service as its own user
                // (`su postgres` says the account expired, as Arch locks system accounts).
                "inetutils", "sudo",
            ),
        optional = setOf("btop"),
    )
