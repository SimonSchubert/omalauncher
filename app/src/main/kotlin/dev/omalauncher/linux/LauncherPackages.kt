package dev.omalauncher.linux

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
