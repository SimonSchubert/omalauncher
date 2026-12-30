package dev.omalauncher.upgrade

import android.util.Log
import java.io.File

/** [sync] always writes the whole set, since anything left out is treated as removed. */
class Provisioner(
    filesDir: File,
    manifest: String,
    private val sources: List<() -> List<Managed>>,
    cache: File? = null,
    private val stamp: (() -> String)? = null,
) {
    private val files = ManagedFiles(filesDir, File(filesDir, manifest), cache)

    /** Call after anything that changes the desired set. */
    @Synchronized
    fun sync() {
        runCatching { files.sync(sources.flatMap { it() }, stamp?.invoke()) }.onFailure { Log.e("provision", "sync failed", it) }
    }

    /** A new rootfs holds none of the recorded files; forget them rather than treat them as deleted by the user. */
    @Synchronized
    fun forgetAll() = files.forgetAll()
}
