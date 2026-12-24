package dev.omalauncher

import java.io.File

object Sources {
    private val roots = listOf(File("src/main"), File("../core/src/main"))

    fun file(path: String): File =
        roots.map { File(it, path) }.filter { it.exists() }.let { found ->
            check(found.size == 1) { "$path is in ${found.size} of $roots" }
            found.single()
        }

    fun folders(path: String): List<File> = roots.map { File(it, path) }.filter { it.isDirectory }

    fun kotlin(): Sequence<File> = folders("kotlin").asSequence().flatMap { it.walkTopDown() }.filter { it.extension == "kt" }
}
