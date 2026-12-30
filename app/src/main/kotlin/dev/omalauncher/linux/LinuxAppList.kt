package dev.omalauncher.linux

import androidx.annotation.WorkerThread
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.strings
import dev.omalauncher.upgrade.writeAtomically
import org.json.JSONArray
import java.io.File

class LinuxAppList(
    filesDir: File,
) {
    private val file = File(filesDir, FILE)

    @WorkerThread
    fun read(): List<String> = if (file.isFile) decode(file.readText()) else emptyList()

    @WorkerThread
    fun keepOnly(names: Set<String>): List<String> {
        val before = read()
        val after = before.filter { it in names }
        if (after.isEmpty()) forget() else if (after != before) runCatching { writeAtomically(file, encode(after).toByteArray()) }
        return after
    }

    @WorkerThread
    fun forget() {
        file.delete()
    }

    companion object {
        const val FILE = "linux-apps.json"
        private const val VERSION = 1
        private val NAME = Regex("[a-z0-9@._+][a-z0-9@._+-]*")

        fun encode(names: List<String>): String = Versioned.write(VERSION, JSONArray(names))

        fun decode(text: String): List<String> =
            runCatching { (Versioned.read(text, VERSION) as? JSONArray)?.strings() }.getOrNull().orEmpty().filter(NAME::matches).distinct()
    }
}
