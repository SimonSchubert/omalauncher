package dev.omalauncher.widgets

import androidx.annotation.WorkerThread
import dev.omalauncher.upgrade.writeAtomically
import java.io.File

@WorkerThread
internal fun writeWidget(
    dir: File,
    name: String,
    bytes: ByteArray,
) {
    dir.mkdirs()
    writeAtomically(File(dir, name), bytes)
}
