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
