package dev.omalauncher.pp.widgets

import androidx.annotation.WorkerThread
import java.io.File

@WorkerThread
internal fun writeWidget(
    dir: File,
    name: String,
    bytes: ByteArray,
) {
    dir.mkdirs()
    File(dir, name).writeBytes(bytes)
}
