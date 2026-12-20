package dev.omalauncher.pp.backup

import androidx.annotation.WorkerThread
import dev.omalauncher.pp.storage.LauncherData
import dev.omalauncher.pp.upgrade.ManagedFiles
import java.io.File
import java.io.IOException

class WidgetMerge(
    private val filesDir: File,
    private val unpacked: File,
) {
    private val theirs = File(unpacked, BackupFile.FILES)
    private val managedHere = managed(filesDir)
    private val managedThere = managed(theirs)

    private fun managed(base: File) = ManagedFiles(base, File(base, LauncherData.LAUNCHER_MANIFEST))

    @WorkerThread
    fun replaced(): List<String> =
        names(filesDir)
            .filter { name ->
                val widget = "$WIDGETS/$name"
                File(theirs, widget).isFile && (differs(widget) && !managedHere.isUntouched(File(filesDir, widget)) || differs("$STATE/$name.json"))
            }.map { it.removeSuffix(OWL) }
            .sorted()

    private fun differs(path: String): Boolean {
        val here = File(filesDir, path)
        val there = File(theirs, path)
        return here.isFile && !(there.isFile && here.readBytes().contentEquals(there.readBytes()))
    }

    @WorkerThread
    fun keepOwn() {
        for (name in names(filesDir)) {
            val widget = File(theirs, "$WIDGETS/$name")
            if (!widget.exists()) {
                if (deletedThere(name)) continue
                keep("$STATE/$name.json")
                keep("$PICKED/$name")
            }
            keep("$STATE/$name.secret")
            keep("$WIDGETS/$name")
        }
        File(filesDir, WIDGETS).list().orEmpty().filterNot { it.endsWith(OWL) }.forEach { keep("$WIDGETS/$it", BackupContents::savesFile) }
    }

    private fun deletedThere(name: String): Boolean {
        val own = listOf("$STATE/$name.json", "$STATE/$name.secret", "$PICKED/$name").any { File(filesDir, it).exists() }
        return !own && managedHere.isUntouched(File(filesDir, "$WIDGETS/$name")) && managedThere.records(File(theirs, "$WIDGETS/$name"))
    }

    private fun names(base: File) = File(base, WIDGETS).list().orEmpty().filter { it.endsWith(OWL) && BackupContents.savesFile("$WIDGETS/$it") }

    private fun keep(
        path: String,
        wanted: (String) -> Boolean = { true },
    ) {
        val from = File(filesDir, path)
        val to = File(theirs, path)
        if (!from.exists() || to.exists()) return
        val copy = File(unpacked, "copy")
        LauncherData.deleteTree(copy)
        for (file in from.walkTopDown().filter { it.isFile && wanted(it.relativeTo(filesDir).invariantSeparatorsPath) }) {
            val target = if (file == from) copy else File(copy, file.relativeTo(from).path)
            file.copyTo(target)
            target.setLastModified(file.lastModified())
        }
        if (!copy.exists()) return
        to.parentFile?.mkdirs()
        if (!copy.renameTo(to)) throw IOException("can't move $copy to $to")
    }

    private companion object {
        const val WIDGETS = "widgets"
        const val STATE = "widget-state"
        const val PICKED = "widget-picked"
        const val OWL = ".owl"
    }
}
