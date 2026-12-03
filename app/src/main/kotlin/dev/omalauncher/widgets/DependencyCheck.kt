package dev.omalauncher.widgets

import dev.omalauncher.linux.shellQuote
import dev.omalauncher.linux.LinuxDistro

internal object DependencyCheck {
    class Missing(
        val packages: Set<String>,
        val programs: Set<String>,
    )

    /** pacman -T prints the packages that aren't installed. Names come from widget files: quoted. */
    fun script(
        packages: Collection<String>,
        programs: Collection<String>,
        distro: LinuxDistro? = LinuxDistro.Arch,
    ): String =
        packageCheck(packages, distro) +
            (if (programs.isEmpty()) "" else "for c in ${programs.joinToString(" ") { shellQuote(it) }}; do command -v \"\$c\" >/dev/null || echo \"bin \$c\"; done; ") +
            "true"

    private fun packageCheck(packages: Collection<String>, distro: LinuxDistro?): String {
        if (packages.isEmpty()) return ""
        val names = packages.joinToString(" ", transform = ::shellQuote)
        return if (distro == LinuxDistro.Alpine) {
            "for p in $names; do apk info -e -- \"\$p\" >/dev/null || echo \"pkg \$p\"; done; "
        } else {
            "pacman -T $names | sed 's/^/pkg /'; "
        }
    }

    fun parse(out: String): Missing {
        val lines = out.lines().map { it.trim() }
        return Missing(
            lines.filter { it.startsWith("pkg ") }.map { it.removePrefix("pkg ") }.toSet(),
            lines.filter { it.startsWith("bin ") }.map { it.removePrefix("bin ") }.toSet(),
        )
    }
}
