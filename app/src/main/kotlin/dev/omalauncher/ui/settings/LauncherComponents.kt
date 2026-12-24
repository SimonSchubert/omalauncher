package dev.omalauncher.ui.settings

import dev.omalauncher.R

internal val LAUNCHER_COMPONENTS =
    SHARED_COMPONENTS +
        listOf(
            Component(
                "Mesa",
                R.string.licenses_use_mesa,
                "mit",
                "Copyright (C) 1999-2007 Brian Paul and the Mesa contributors. Mesa 26.2.4 with omalauncher's " +
                    "zink patch. Most files are MIT; the rest are under the permissive licenses in Mesa's licenses/ directory.",
                "https://mesa3d.org",
                source = "https://github.com/SimonSchubert/omalauncher/tree/main/scripts/mesa",
            ),
            Component(
                "wayland-protocols",
                R.string.licenses_use_wayland,
                "mit",
                "Copyright © 2008-2013 Kristian Høgsberg\nCopyright © 2010-2013 Intel Corporation\n" +
                    "Copyright © 2013 Rafael Antognolli\nCopyright © 2013 Jasper St. Pierre\nCopyright © 2014 Jonas Ådahl\n" +
                    "Copyright © 2014 Jason Ekstrand\nCopyright © 2014-2015 Collabora, Ltd.\nCopyright © 2015 Red Hat Inc.",
                "https://gitlab.freedesktop.org/wayland/wayland-protocols",
            ),
            Component(
                "Omarchy",
                R.string.licenses_use_omarchy,
                "mit",
                "Copyright (c) David Heinemeier Hansson",
                "https://github.com/omacom/omarchy",
            ),
            Component(
                "Digital eye",
                R.string.licenses_use_digital_eye,
                "mit",
                "Copyright (c) 2026 daniil43ru",
                "https://github.com/SimonSchubert/omarchy-widgets/tree/main/faces/daniil43ru/digital-eye",
            ),
            Component(
                "JetBrains Mono",
                R.string.licenses_use_jetbrains_mono,
                "ofl-1.1",
                "Copyright 2020 The JetBrains Mono Project Authors (https://github.com/JetBrains/JetBrainsMono). Licensed under the SIL Open Font License 1.1.",
                "https://www.jetbrains.com/lp/mono/",
            ),
            Component("ZXing", R.string.licenses_use_zxing, "apache-2.0", "Copyright 2007-2025 ZXing authors", "https://github.com/zxing/zxing"),
        )
