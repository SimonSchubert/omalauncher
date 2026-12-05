package dev.omalauncher.linux

import android.content.Context
import android.os.FileObserver
import android.util.Log
import androidx.annotation.AnyThread
import dev.omalauncher.BuildConfig
import dev.omalauncher.storage.PhoneFolders
import dev.omalauncher.PickActivity
import dev.omalauncher.R
import dev.omalauncher.ui.files.mimeOf
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.runtime.battery
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.FileProvider
import dev.omalauncher.system.postLinuxNotification
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.Policy
import dev.omalauncher.upgrade.writeAtomically
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import dev.omalauncher.widgets.runtime.Aap
import dev.omalauncher.widgets.runtime.AirPods
import dev.omalauncher.widgets.runtime.PhoneCalendar
import dev.omalauncher.widgets.runtime.PhoneLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

private const val TAG = "phone"

/**
 * Only what the launcher was already allowed: nothing here asks for a permission; a widget's tap does that. A
 * request is a file in the runtime dir's phone/ (<id>.req, the command and its arguments, each ended by a NUL, so a
 * text can span lines), the answer <id>.done: `ok` and then the JSON, or `usage: ...`, `denied: ...` or `error: ...`,
 * which the script tells apart by exit code; like owl-send's inbox. <id>.ack, made as soon as a request is seen,
 * tells the script the launcher is listening, so it waits longer for a slow answer.
 */
class PhoneBridge(
    private val context: Context,
    private val proot: Proot,
    private val location: PhoneLocation,
    /**
     * Whether a home screen is up right now ([dev.omalauncher.widgets.WidgetEngine.visible]): [location] and
     * [calendar] both read "while a widget showing them is on screen" per their own class docs, so neither answers
     * while the launcher's away, no matter how fast a script asks.
     */
    private val visible: () -> Boolean,
    private val calendar: PhoneCalendar,
    private val airpods: () -> AirPods,
    private val folders: PhoneFolders,
    private val link: () -> ComputerLink,
    private val deviceSync: () -> DeviceSync,
    private val scope: CoroutineScope,
) {
    private val inbox = File(proot.runtimeDir, "phone")
    private var observer: FileObserver? = null
    /**
     * [SystemClock.elapsedRealtime] when `calendar` last answered: a script looping it can't pull the calendar more
     * often than [CALENDAR_EVERY_MS]. Elapsed-realtime, not the wall clock: a backward clock adjustment (NTP after
     * being offline, a manual date change) mustn't make `now - lastCalendarAt` negative and deny a legitimate caller
     * until the stale wall-clock timestamp is caught up to.
     */
    private var lastCalendarAt = 0L

    fun managed(): List<Managed> {
        val bin = File(proot.rootfs, "usr/local/bin")
        return listOf(
            Managed.asset(context, SCRIPT, File(bin, COMMAND), Policy.Owned, executable = true),
            // Agents told about `phone` in 0.20, and AGENTS.md files edited since, still call it that.
            Managed.text(File(bin, OLD_COMMAND), Policy.Owned, executable = true) {
                "#!/bin/sh\n# omalauncher: phone was the name of omalauncher until 0.20\nexec $COMMAND \"$@\"\n"
            },
        )
    }

    @AnyThread
    fun start() {
        if (observer != null) return
        inbox.mkdirs()
        inbox.listFiles()?.forEach { it.delete() }
        observer =
            object : FileObserver(inbox, CLOSE_WRITE or MOVED_TO) {
                override fun onEvent(
                    event: Int,
                    path: String?,
                ) {
                    if (path == null || !path.endsWith(".req") || '/' in path) return
                    val id = path.removeSuffix(".req")
                    runCatching { File(inbox, "$id.ack").createNewFile() }
                    scope.launch { receive(id) }
                }
            }.also { it.startWatching() }
    }

    private suspend fun receive(id: String) {
        val request = File(inbox, "$id.req")
        val args = withContext(Dispatchers.IO) { runCatching { request.readText() }.getOrNull().also { request.delete() } }?.removeSuffix("\u0000")?.split('\u0000') ?: return
        val reply =
            try {
                when (args[0]) {
                    "location" -> location()
                    "calendar" -> calendar(args.getOrNull(1))
                    "battery" -> battery()
                    "share" -> share(args.drop(1).filter { it.isNotEmpty() })
                    "version" -> Answer.Ok(Obj(mapOf("version" to Str(BuildConfig.VERSION_NAME), "versionCode" to Num(BuildConfig.VERSION_CODE.toDouble()), "commands" to Lst(COMMANDS.map(::Str)))))
                    "notify" -> notify(args.getOrNull(1).orEmpty(), args.getOrNull(2)?.takeIf { it.isNotEmpty() })
                    "airpods" -> airpods(args.getOrNull(1)?.takeIf { it.isNotEmpty() }, args.getOrNull(2))
                    "folders" -> withContext(Dispatchers.IO) { folders() }
                    "ls" -> withContext(Dispatchers.IO) { ls(args.getOrNull(1).orEmpty()) }
                    "get" -> withContext(Dispatchers.IO) { get(args.drop(1)) }
                    "put" -> withContext(Dispatchers.IO) { put(args.drop(1)) }
                    "pick" -> pick(args.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: Proot.GUEST_DOWNLOADS)
                    "link" -> link().handle(args.drop(1), deviceSync())
                    "devices" -> link().devices(args.drop(1), deviceSync())
                    else -> Answer.Usage("unknown command '${args[0]}'")
                }
            } catch (e: Exception) {
                Log.w(TAG, "phone ${args[0]} failed", e)
                Answer.Error("${args[0]} failed: ${e.message}")
            }
        val text = reply.text
        withContext(Dispatchers.IO) {
            if (File(inbox, "$id.ack").exists()) runCatching { writeAtomically(File(inbox, "$id.done"), (text + "\n").toByteArray()) }
        }
    }

    private suspend fun location(): Answer {
        location.recheck()
        val v = location.updates().settle(LOCATION_MS) { !it.flag("granted") || it.flag("available") }
        return when {
            v == null || !v.flag("granted") -> Answer.Denied(NOT_ALLOWED.format("location"))
            !v.flag("available") -> Answer.Error("no location yet; is location on, and the launcher in front?")
            else -> Answer.Ok(v.without("granted", "available"))
        }
    }

    /**
     * [PhoneCalendar]'s own doc says it's read "while a widget showing them is on screen, like every android
     * source" — same intent as [location], which this was missing. A script asking in a loop isn't once in a
     * while either, and calendars don't change by the second, so answers are also at least [CALENDAR_EVERY_MS]
     * apart regardless of who's asking.
     */
    private suspend fun calendar(days: String?): Answer {
        if (!visible()) return Answer.Denied(NOT_IN_FRONT)
        val n = if (days.isNullOrEmpty()) DAYS else days.toIntOrNull()?.takeIf { it in 1..MAX_DAYS } ?: return Answer.Usage("days: 1 to $MAX_DAYS")
        val now = SystemClock.elapsedRealtime()
        if (now - lastCalendarAt < CALENDAR_EVERY_MS) return Answer.Denied(TOO_SOON.format("calendar", CALENDAR_EVERY_MS / 1000))
        // Reserved before the read, not after: two calls arriving together must not both slip past the check above
        // while the first is still suspended below. Rolled back on a denial that never touched the provider, so an
        // ungranted/retried call doesn't cost the next genuine one its whole window.
        val before = lastCalendarAt
        lastCalendarAt = now
        val events = calendar.read(n, MAX_EVENTS) ?: run {
            lastCalendarAt = before
            return Answer.Denied(NOT_ALLOWED.format("calendar"))
        }
        // calendar.read() just suspended for a real provider query (up to MAX_DAYS/MAX_EVENTS worth); the launcher
        // could have left the foreground during that wait, same gap issue #08's fix closed for location().
        if (!visible()) return Answer.Denied(NOT_IN_FRONT)
        return Answer.Ok(Lst(events))
    }

    private fun notify(
        title: String,
        text: String?,
    ): Answer {
        if (title.isBlank()) return Answer.Usage("notify: a title")
        val posted = context.postLinuxNotification(title, text)
        return if (posted) Answer.Ok(null) else Answer.Denied(NO_NOTIFICATIONS)
    }

    private fun battery(): Answer {
        val saver = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        val v = battery(context) as Obj
        return Answer.Ok(Obj(v.fields + ("saver" to bool(saver))))
    }

    /** Only files Linux sees, through the launcher's FileProvider, which can't reach the launcher's own. */
    private suspend fun share(paths: List<String>): Answer {
        if (paths.isEmpty()) return Answer.Usage("share: one or more files")
        val uris = ArrayList<Uri>()
        val mimes = HashSet<String>()
        for (path in paths) {
            val file = withContext(Dispatchers.IO) { proot.guestFile(path)?.takeIf { it.isFile } }
            val uri = file?.let { runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", it) }.getOrNull() } ?: return Answer.Error("share: $path can't be handed to Android")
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
            Answer.Ok(null)
        } catch (e: ActivityNotFoundException) {
            Answer.Error("share: no app to share with")
        }
    }

    private fun folders(): Answer = Answer.Ok(Lst(folders.folders().map { Obj(mapOf("name" to Str(it.name))) }))

    private fun ls(path: String): Answer {
        if (path.isEmpty()) return folders()
        val doc = folders.find(path) ?: return noSuch(path)
        val docs = if (doc.isDir) folders.list(doc) else listOf(doc)
        return Answer.Ok(
            Lst(
                docs.map {
                    Obj(mapOf("name" to Str(it.name), "dir" to bool(it.isDir), "size" to Num(it.size.toDouble()), "modified" to Num((it.modified / 1000).toDouble())))
                },
            ),
        )
    }

    private fun get(args: List<String>): Answer {
        if (args.size < 2) return Answer.Usage("get: <folder>/<path>... <linux path>")
        val all = folders.folders()
        val docs = args.dropLast(1).map { folders.find(it, all) ?: return noSuch(it) }
        val dest = proot.guestFs.normalize(args.last())
        val destFile = proot.guestFile(dest) ?: return Answer.Error("get: $dest is out of Linux")
        val into = destFile.isDirectory
        if (docs.size > 1 && !into) return Answer.Usage("get: $dest isn't a folder")
        val written = ArrayList<Value>()
        for (doc in docs) {
            val (file, path) = if (into) File(destFile, doc.name) to proot.guestFs.child(dest, doc.name) else destFile to dest
            if (file.parentFile?.isDirectory != true) return Answer.Error("get: no folder ${dest.substringBeforeLast('/')}")
            folders.copyIn(doc, file)
            written += Str(path)
        }
        return Answer.Ok(Lst(written))
    }

    private fun put(args: List<String>): Answer {
        if (args.size < 2) return Answer.Usage("put: <linux path>... <folder>[/path]")
        val sources = args.dropLast(1).map { p -> (proot.guestFile(p)?.takeIf { it.exists() } ?: return Answer.Error("put: $p can't be read from Linux")) }
        val dest = args.last().trim('/')
        val all = folders.folders()
        val there = folders.find(dest, all)
        val written = ArrayList<Value>()
        if (there?.isDir == true) {
            for (src in sources) written += Str(folders.copyOut(src, there).path)
        } else {
            val parent = dest.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let { folders.find(it, all) }
            if (sources.size > 1 || parent == null || !parent.isDir) return noSuch(dest)
            written += Str(folders.copyOut(sources[0], parent, dest.substringAfterLast('/')).path)
        }
        return Answer.Ok(Lst(written))
    }

    private suspend fun pick(dir: String): Answer {
        val into = withContext(Dispatchers.IO) { proot.guestFile(dir)?.takeIf { it.isDirectory || (dir == Proot.GUEST_DOWNLOADS && it.mkdirs()) } } ?: return Answer.Usage("pick: $dir isn't a folder")
        val picked = PickActivity.picked()
        try {
            context.startActivity(Intent(context, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            return Answer.Error("pick: no file picker")
        }
        val uris = withTimeoutOrNull(PICK_MS) { picked.await() } ?: emptyList()
        if (uris.isEmpty()) return Answer.Error("nothing picked")
        val paths = withContext(Dispatchers.IO) { uris.map { Str(proot.guestFs.child(dir, folders.copyIn(it, into).name)) } }
        return Answer.Ok(Lst(paths))
    }

    private fun noSuch(path: String): Answer {
        val name = path.trim('/').substringBefore('/')
        return if (folders.folders().none { it.name == name }) {
            Answer.Denied("no phone folder '$name'; `omalauncher folders` lists them, and the launcher's settings (permissions) add one")
        } else {
            Answer.Error("no $path")
        }
    }

    private suspend fun airpods(
        word: String?,
        arg: String?,
    ): Answer {
        if (word != null && word !in CONTROLS) return Answer.Usage("airpods: one of ${CONTROLS.joinToString(", ")}")
        val pods = airpods()
        pods.recheck()
        if (!pods.supported) return Answer.Error("this phone can't link to AirPods (Android 16 QPR3 or later)")
        if (!pods.granted) return Answer.Denied(NOT_ALLOWED.format("Bluetooth"))
        if (!pods.enabled) return Answer.Error("Bluetooth is off")
        val updates = pods.updates()
        val v = updates.settle(AIRPODS_MS) { it.flag("connected") && (it.has("left") || it.has("right") || it.has("headset")) }
        if (v == null || !v.flag("connected")) return Answer.Error("no AirPods connected")
        if (word == null) return Answer.Ok(v.without("supported", "granted"))
        pods.control(word, arg?.takeIf { it.isNotEmpty() }?.let(::argument))
        // A listening mode comes back from the AirPods; the other settings stand as sent at once.
        val after = updates.settle(CONTROL_MS) { it != v } ?: v
        return Answer.Ok(after.without("supported", "granted"))
    }

    internal sealed class Answer(
        val text: String,
    ) {
        class Ok(
            value: Value?,
        ) : Answer("ok" + (value?.let { "\n" + (Json.write(it) ?: "null") } ?: ""))

        /** Nothing to say: exit code 1. */
        class Error(
            message: String,
        ) : Answer("error: $message")

        /** Wrong arguments: exit code 2. */
        class Usage(
            message: String,
        ) : Answer("usage: $message")

        /** Not allowed: exit code 3. */
        class Denied(
            message: String,
        ) : Answer("denied: $message")
    }

    private companion object {
        const val COMMAND = "omalauncher"
        const val OLD_COMMAND = "phone"
        const val SCRIPT = "$COMMAND.sh"
        val COMMANDS = listOf("location", "calendar", "airpods", "battery", "notify", "share", "folders", "ls", "get", "put", "pick", "devices", "version")
        const val NO_NOTIFICATIONS = "the launcher may not post notifications; turn them on in its settings (permissions), or the \"agents and scripts\" ones in Android's"
        const val NOT_ALLOWED = "the launcher isn't allowed the %s; a widget that shows it asks, or Android's settings for the app"
        const val TOO_SOON = "the %s was just read; wait at least %d seconds and ask again"
        const val NOT_IN_FRONT = "the launcher isn't on screen, so no widget could be showing this; bring it to the front and ask again"
        const val LOCATION_MS = 10_000L
        /** A minute's plenty for a widget's own refresh, and too slow to be worth polling for. */
        const val CALENDAR_EVERY_MS = 60_000L
        const val AIRPODS_MS = 12_000L
        const val CONTROL_MS = 2_000L
        /** Under the script's 2 minutes, so a picker left open says nothing was picked. */
        const val PICK_MS = 110_000L
        const val DAYS = 14
        const val MAX_DAYS = 366
        const val MAX_EVENTS = 1000
        val CONTROLS = Aap.MODES + listOf("next", "conversation", "oneBud", "earDetection", "adaptiveLevel")

        fun argument(text: String): Value =
            when (text) {
                "on" -> bool(true)
                "off" -> bool(false)
                else -> Json.parseOrText(text)
            }

        fun Value.flag(key: String) = ((this as? Obj)?.fields?.get(key) as? Bool)?.v == true

        fun Value.has(key: String) = (this as? Obj)?.fields?.get(key).let { it != null && it != Null && !(it is Num && it.v.isNaN()) }

        fun Value.without(vararg keys: String): Value = (this as? Obj)?.let { o -> Obj(o.fields - keys.toSet()) } ?: this

        suspend fun <T> Flow<T>.settle(
            ms: Long,
            done: (T) -> Boolean,
        ): T? {
            var last: T? = null
            return withTimeoutOrNull(ms) { onEach { last = it }.first(done) } ?: last
        }
    }
}
