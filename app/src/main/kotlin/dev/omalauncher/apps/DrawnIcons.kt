package dev.omalauncher.apps

import java.time.LocalDate

internal class DrawnIcons {
    data class Look(val pack: String?, val day: LocalDate?)

    private val looks = HashMap<String, Look>()

    fun outdated(
        key: String,
        look: Look,
    ) = looks[key] != look

    fun drew(
        key: String,
        look: Look,
    ) {
        looks[key] = look
    }

    fun keepOnly(present: Set<String>) {
        looks.keys.retainAll(present)
    }

    fun clear() = looks.clear()
}
