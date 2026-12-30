package dev.omalauncher.ui.files

internal fun uniqueKeys(paths: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return paths.map { path ->
        val before = seen.merge(path, 1, Int::plus)!! - 1
        if (before == 0) path else "$path\u0000$before"
    }
}
