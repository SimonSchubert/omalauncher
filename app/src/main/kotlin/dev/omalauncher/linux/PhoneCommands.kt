package dev.omalauncher.linux

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import androidx.core.content.FileProvider
import dev.omalauncher.PickActivity
import dev.omalauncher.storage.PhoneFolders
import dev.omalauncher.storage.mimeOf
import dev.omalauncher.system.postLinuxNotification
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import dev.omalauncher.widgets.runtime.PhoneCalendar
import dev.omalauncher.widgets.runtime.PhoneLocation
import dev.omalauncher.widgets.runtime.battery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class PhoneCommands(
    private val context: Context,
    private val proot: Proot,
    private val location: PhoneLocation,
    private val visible: () -> Boolean,
    private val calendar: PhoneCalendar,
    private val folders: PhoneFolders,
    private val screen: () -> ScreenCommands,
) {
    val all: Map<String, PhoneCommand> =
        linkedMapOf(
            "location" to { _ -> location() },
            "calendar" to { args -> calendar(args.getOrNull(0)) },
            "battery" to { _ -> battery() },
            "notify" to { args -> notify(args.getOrNull(0).orEmpty(), args.getOrNull(1)?.takeIf { it.isNotEmpty() }) },
            "share" to { args -> share(args.filter { it.isNotEmpty() }) },
            "folders" to { _ -> withContext(Dispatchers.IO) { folders() } },
            "ls" to { args -> withContext(Dispatchers.IO) { ls(args.getOrNull(0).orEmpty()) } },
            "get" to { args -> withContext(Dispatchers.IO) { get(args) } },
            "put" to { args -> withContext(Dispatchers.IO) { put(args) } },
            "pick" to { args -> pick(args.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: Proot.GUEST_DOWNLOADS) },
            "screen" to { args -> withContext(Dispatchers.Default) { screen().run(args) } },
        )

    private suspend fun location(): PhoneAnswer {
        if (!visible()) return PhoneAnswer.Denied(NOT_IN_FRONT.format("location"))
        location.recheck()
        val v = location.updates().settle(LOCATION_MS) { !it.flag("granted") || it.flag("available") }
        if (!visible()) return PhoneAnswer.Denied(NOT_IN_FRONT.format("location"))
        return when {
            v == null || !v.flag("granted") -> PhoneAnswer.Denied(NOT_ALLOWED.format("location"))
            !v.flag("available") -> PhoneAnswer.Error("no location yet; is location on?")
            else -> PhoneAnswer.Ok(v.without("granted", "available"))
        }
    }

    private suspend fun calendar(days: String?): PhoneAnswer {
        val n = if (days.isNullOrEmpty()) DAYS else days.toIntOrNull()?.takeIf { it in 1..MAX_DAYS } ?: return PhoneAnswer.Usage("days: 1 to $MAX_DAYS")
        if (!visible()) return PhoneAnswer.Denied(NOT_IN_FRONT.format("calendar"))
        val events = calendar.read(n, MAX_EVENTS) ?: return PhoneAnswer.Denied(NOT_ALLOWED.format("calendar"))
        if (!visible()) return PhoneAnswer.Denied(NOT_IN_FRONT.format("calendar"))
        return PhoneAnswer.Ok(Lst(events))
    }

    private fun notify(
        title: String,
        text: String?,
    ): PhoneAnswer {
        if (title.isBlank()) return PhoneAnswer.Usage("notify: a title")
        val posted = context.postLinuxNotification(title, text)
        return if (posted) PhoneAnswer.Ok(null) else PhoneAnswer.Denied(NO_NOTIFICATIONS)
    }

    private fun battery(): PhoneAnswer {
        val saver = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        val v = battery(context) as Obj
        return PhoneAnswer.Ok(Obj(v.fields + ("saver" to bool(saver))))
    }

    /** Only files Linux sees, through the launcher's FileProvider, which can't reach the launcher's own. */
    private suspend fun share(paths: List<String>): PhoneAnswer {
        if (paths.isEmpty()) return PhoneAnswer.Usage("share: one or more files")
        val uris = ArrayList<Uri>()
        val mimes = HashSet<String>()
        for (path in paths) {
            val file = withContext(Dispatchers.IO) { proot.guestFile(path)?.takeIf { it.isFile } }
            val uri = file?.let { runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", it) }.getOrNull() } ?: return PhoneAnswer.Error("share: $path can't be handed to Android")
            uris += uri
            mimes += mimeOf(file.name) ?: "*/*"
        }
        val mime = mimes.singleOrNull() ?: mimes.map { it.substringBefore('/') }.toSet().singleOrNull()?.let { "$it/*" } ?: "*/*"
        val send =
            if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }.setType(mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // The apps in the sheet read the uris through the clip, which the chooser passes on.
                .apply { clipData = ClipData.newUri(context.contentResolver, "", uris[0]).also { c -> uris.drop(1).forEach { c.addItem(ClipData.Item(it)) } } }
        return try {
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            PhoneAnswer.Ok(null)
        } catch (e: ActivityNotFoundException) {
            PhoneAnswer.Error("share: no app to share with")
        }
    }

    private fun folders(): PhoneAnswer = PhoneAnswer.Ok(Lst(folders.folders().map { Obj(mapOf("name" to Str(it.name))) }))

    private fun ls(path: String): PhoneAnswer {
        if (path.isEmpty()) return folders()
        val doc = folders.find(path) ?: return noSuch(path)
        val docs = if (doc.isDir) folders.list(doc) else listOf(doc)
        return PhoneAnswer.Ok(
            Lst(
                docs.map {
                    Obj(mapOf("name" to Str(it.name), "dir" to bool(it.isDir), "size" to Num(it.size.toDouble()), "modified" to Num((it.modified / 1000).toDouble())))
                },
            ),
        )
    }

    private fun get(args: List<String>): PhoneAnswer {
        if (args.size < 2) return PhoneAnswer.Usage("get: <folder>/<path>... <linux path>")
        val all = folders.folders()
        val docs = args.dropLast(1).map { folders.find(it, all) ?: return noSuch(it) }
        val dest = proot.guestFs.normalize(args.last())
        val destFile = proot.guestFile(dest) ?: return PhoneAnswer.Error("get: $dest is out of Linux")
        val into = destFile.isDirectory
        if (docs.size > 1 && !into) return PhoneAnswer.Usage("get: $dest isn't a folder")
        val written = ArrayList<Value>()
        for (doc in docs) {
            val (file, path) = if (into) File(destFile, doc.name) to proot.guestFs.child(dest, doc.name) else destFile to dest
            if (file.parentFile?.isDirectory != true) return PhoneAnswer.Error("get: no folder ${dest.substringBeforeLast('/')}")
            folders.copyIn(doc, file)
            written += Str(path)
        }
        return PhoneAnswer.Ok(Lst(written))
    }

    private fun put(args: List<String>): PhoneAnswer {
        if (args.size < 2) return PhoneAnswer.Usage("put: <linux path>... <folder>[/path]")
        val sources = args.dropLast(1).map { p -> (proot.guestFile(p)?.takeIf { it.exists() } ?: return PhoneAnswer.Error("put: $p can't be read from Linux")) }
        val dest = args.last().trim('/')
        val all = folders.folders()
        val there = folders.find(dest, all)
        val written = ArrayList<Value>()
        if (there?.isDir == true) {
            for ((src, path) in sources.zip(args)) {
                written += Str(folders.copyOut(src, there, proot.guestFs.normalize(path).substringAfterLast('/'), proot.guestFs::contentOf).path)
            }
        } else {
            val parent = dest.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let { folders.find(it, all) }
            if (sources.size > 1 || parent == null || !parent.isDir) return noSuch(dest)
            written += Str(folders.copyOut(sources[0], parent, dest.substringAfterLast('/'), proot.guestFs::contentOf).path)
        }
        return PhoneAnswer.Ok(Lst(written))
    }

    private suspend fun pick(dir: String): PhoneAnswer {
        val into = withContext(Dispatchers.IO) { proot.guestFile(dir)?.takeIf { it.isDirectory || (dir == Proot.GUEST_DOWNLOADS && it.mkdirs()) } } ?: return PhoneAnswer.Usage("pick: $dir isn't a folder")
        val picked = PickActivity.picked()
        try {
            context.startActivity(Intent(context, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            return PhoneAnswer.Error("pick: no file picker")
        }
        val uris = withTimeoutOrNull(PICK_MS) { picked.await() } ?: emptyList()
        if (uris.isEmpty()) return PhoneAnswer.Error("nothing picked")
        val paths = withContext(Dispatchers.IO) { uris.map { Str(proot.guestFs.child(dir, folders.copyIn(it, into).name)) } }
        return PhoneAnswer.Ok(Lst(paths))
    }

    private fun noSuch(path: String): PhoneAnswer {
        val name = path.trim('/').substringBefore('/')
        return if (folders.folders().none { it.name == name }) {
            PhoneAnswer.Denied("no phone folder '$name'; `omalauncher folders` lists them, and the launcher's settings (permissions) add one")
        } else {
            PhoneAnswer.Error("no $path")
        }
    }

    private companion object {
        const val NO_NOTIFICATIONS = "the launcher may not post notifications; turn them on in its settings (permissions), or the \"agents and scripts\" ones in Android's"
        const val NOT_IN_FRONT = "no background %s: the launcher isn't on screen; bring it, or a terminal in it, to the front and ask again, or ask through the voice bubble"
        const val LOCATION_MS = 10_000L

        /** Under the script's 2 minutes, so a picker left open says nothing was picked. */
        const val PICK_MS = 110_000L
        const val DAYS = 14
        const val MAX_DAYS = 366
        const val MAX_EVENTS = 1000
    }
}
