package dev.omalauncher.pp

import java.io.File

object Sources {
    private val main = File("src/main")

    fun file(path: String): File = File(main, path).also { check(it.exists()) { "$it is missing" } }

    fun kotlin(): Sequence<File> = file("kotlin").walkTopDown().filter { it.extension == "kt" }
}
