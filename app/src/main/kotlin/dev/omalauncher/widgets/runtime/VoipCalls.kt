package dev.omalauncher.widgets.runtime

import android.app.Notification
import android.app.Person
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.edit
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.mapObjects
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class VoipCall(
    val pkg: String,
    val direction: String,
    val name: String,
    val number: String,
    val video: Boolean,
    val start: Long,
    val duration: Long,
    val phone: Boolean = false,
) {
    val id get() = "$pkg-$start"
}

class VoipTracker(
    private val grace: Long = GRACE_MS,
) {
    private class Live(
        val pkg: String,
        val incoming: Boolean,
        val start: Long,
        var answered: Long?,
        var name: String,
        var number: String,
        var video: Boolean,
        val phone: Boolean,
        val keys: MutableSet<String> = HashSet(),
        val late: MutableSet<String> = HashSet(),
        var gone: Long? = null,
    )

    private val live = HashMap<String, Live>()

    private var inCall = false
    private var audioLeft = 0L

    val busy get() = live.isNotEmpty()

    fun posted(
        pkg: String,
        key: String,
        ringing: Boolean,
        name: String,
        number: String,
        video: Boolean,
        now: Long,
        phone: Boolean = false,
    ) {
        val call =
            live.getOrPut(pkg) {
                Live(pkg, incoming = ringing, start = now, answered = if (ringing) null else now, name = name, number = number, video = video, phone = phone)
            }
        if (call.answered != null && key !in call.keys) call.late += key
        call.gone = null
        call.keys += key
        if (!ringing && call.answered == null) call.answered = now
        if (key in call.late) return
        if (name.isNotBlank()) call.name = name
        if (number.isNotBlank()) call.number = number
        call.video = call.video || video
    }

    fun removed(
        key: String,
        now: Long,
    ) {
        val call = live.values.firstOrNull { key in it.keys } ?: return
        call.keys -= key
        call.late -= key
        if (call.keys.isEmpty()) call.gone = now
    }

    fun audio(
        calling: Boolean,
        now: Long,
    ) {
        if (inCall && !calling) audioLeft = now
        inCall = calling
    }

    fun keys(): Set<String> = live.values.flatMapTo(HashSet()) { it.keys }

    fun due(now: Long): List<VoipCall> {
        if (inCall) return emptyList()
        fun end(c: Live) = maxOf(c.gone!!, audioLeft)
        val ended = live.values.filter { c -> c.gone != null && now - end(c) >= grace }
        for (c in ended) live.remove(c.pkg)
        return ended.map { c ->
            val end = end(c)
            VoipCall(
                pkg = c.pkg,
                direction = if (!c.incoming) "out" else if (c.answered == null) "missed" else "in",
                name = c.name,
                number = c.number,
                video = c.video,
                start = c.start,
                duration = c.answered?.let { ((end - it) / 1000).coerceAtLeast(0) } ?: 0,
                phone = c.phone,
            )
        }
    }

    companion object {
        const val GRACE_MS = 4_000L

        fun numberIn(text: String): String {
            val t = text.filterNot { it in DIRECTION_MARKS }.trim()
            return if (t.count(Char::isDigit) >= 3 && t.all { it.isDigit() || it in NUMBER_MARKS }) t else ""
        }

        private const val DIRECTION_MARKS = "\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"
        private const val NUMBER_MARKS = "+()-./*# \u00A0\u2009\u202F\u2010\u2011\u2012\u2013"
    }
}

object VoipCalls {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1) + CoroutineExceptionHandler { _, e -> Log.w("widgets", "voip calls", e) })

    private val tracker = VoipTracker()

    private var watch: kotlinx.coroutines.Job? = null

    @Volatile
    private var calls: List<VoipCall>? = null

    val changes = MutableStateFlow(0)

    fun all(context: Context): List<VoipCall> = calls ?: synchronized(this) { calls ?: load(context).also { calls = it } }

    fun recording(context: Context) = prefs(context).getBoolean(RECORD, false)

    fun asked(context: Context) = prefs(context).contains(RECORD)

    fun record(context: Context) = prefs(context).edit { putBoolean(RECORD, true) }

    fun posted(
        context: Context,
        sbn: StatusBarNotification,
    ) {
        if (!recording(context)) return
        val now = System.currentTimeMillis()
        val call = callOf(context, sbn) ?: return removed(context, sbn)
        worker.launch {
            tracker.posted(call.pkg, sbn.key, call.ringing, call.name, call.number, call.video, now, call.phone)
            settle(context)
        }
    }

    fun removed(
        context: Context,
        sbn: StatusBarNotification,
    ) {
        val now = System.currentTimeMillis()
        worker.launch {
            if (sbn.key !in tracker.keys()) return@launch
            tracker.removed(sbn.key, now)
            settle(context)
        }
    }

    fun connected(listener: NotificationListenerService) {
        if (!recording(listener)) return
        val active = runCatching { listener.activeNotifications }.getOrNull().orEmpty()
        val now = System.currentTimeMillis()
        worker.launch {
            val showing = active.mapNotNull { sbn -> callOf(listener, sbn)?.let { sbn to it } }
            val keys = showing.mapTo(HashSet()) { it.first.key }
            for (key in tracker.keys() - keys) tracker.removed(key, now)
            for ((sbn, call) in showing) tracker.posted(call.pkg, sbn.key, call.ringing, call.name, call.number, call.video, sbn.postTime.takeIf { it in 1..now } ?: now, call.phone)
            settle(context = listener)
        }
    }

    fun disconnected(context: Context) {
        val now = System.currentTimeMillis()
        worker.launch {
            for (key in tracker.keys()) tracker.removed(key, now)
            settle(context)
        }
    }

    fun stop(context: Context) {
        prefs(context).edit { putBoolean(RECORD, false) }
        worker.launch {
            synchronized(this@VoipCalls) {
                calls = emptyList()
                runCatching { file(context).delete() }
            }
            changes.update { it + 1 }
        }
    }

    private fun settle(context: Context) {
        tracker.audio(calling(context), System.currentTimeMillis())
        keep(context, tracker.due(System.currentTimeMillis()))
        if (!tracker.busy || watch?.isActive == true) return
        watch =
            worker.launch {
                // Android says nothing when an app's call ends with its notification already gone, so the audio mode is polled.
                while (tracker.busy) {
                    delay(POLL_MS)
                    tracker.audio(calling(context), System.currentTimeMillis())
                    keep(context, tracker.due(System.currentTimeMillis()))
                }
            }
    }

    // Android's audio mode is in a call for the phone's own calls and apps' VoIP calls alike, with no permission.
    private fun calling(context: Context): Boolean =
        runCatching { context.getSystemService(AudioManager::class.java)?.mode }.getOrNull() in IN_CALL_MODES

    private fun keep(
        context: Context,
        ended: List<VoipCall>,
    ) {
        if (ended.isEmpty() || !recording(context)) return
        save(context, (ended + all(context)).distinctBy { it.id }.sortedByDescending { it.start }.take(MAX))
    }

    fun forget(
        context: Context,
        id: String,
    ): kotlinx.coroutines.Job =
        worker.launch {
            val all = all(context)
            if (all.none { it.id == id }) return@launch
            save(context, all.filterNot { it.id == id })
        }

    private fun save(
        context: Context,
        next: List<VoipCall>,
    ) {
        calls = next
        val array = JSONArray()
        for (c in next) {
            array.put(
                JSONObject()
                    .put("package", c.pkg)
                    .put("direction", c.direction)
                    .put("name", c.name)
                    .put("number", c.number)
                    .put("video", c.video)
                    .put("start", c.start)
                    .put("duration", c.duration)
                    .put("phone", c.phone),
            )
        }
        runCatching { Versioned.writeFile(file(context), VERSION, JSONObject().put("calls", array)) }.onFailure { Log.w("widgets", "voip calls: ${it.message}") }
        changes.update { it + 1 }
    }

    private fun load(context: Context): List<VoipCall> =
        runCatching { Versioned.readFile(file(context), VERSION) }.getOrNull()?.optJSONArray("calls")?.mapObjects {
            VoipCall(
                pkg = it.getString("package"),
                direction = it.getString("direction").takeIf { d -> d in DIRECTIONS } ?: return@mapObjects null,
                name = it.optString("name"),
                number = it.optString("number"),
                video = it.optBoolean("video"),
                start = it.getLong("start"),
                duration = it.optLong("duration"),
                phone = it.optBoolean("phone"),
            )
        }.orEmpty()

    private class Seen(
        val pkg: String,
        val phone: Boolean,
        val ringing: Boolean,
        val name: String,
        val number: String,
        val video: Boolean,
    )

    private fun callOf(
        context: Context,
        sbn: StatusBarNotification,
    ): Seen? {
        val n = sbn.notification ?: return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        // Android can fail to unparcel another app's extras; such a notification just isn't a call.
        return runCatching {
            val extras = n.extras
            val type = extras.getInt(EXTRA_CALL_TYPE, 0)
            if (type == 0 && n.category != Notification.CATEGORY_CALL) return null
            if (sbn.packageName == context.packageName) return null
            val dialer = defaultDialer(context)
            val phone = sbn.packageName in DIALERS || sbn.packageName == dialer || sbn.packageName == systemDialer(context)
            if (phone && PhoneCalls.callLogReadable(context)) return null
            val ringing = if (type != 0) type == CALL_TYPE_INCOMING || type == CALL_TYPE_SCREENING else n.fullScreenIntent != null
            if (type == 0 && !ringing && n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) == 0) return null
            val person = personOf(extras)
            var name = person?.name?.toString()?.takeIf { it.isNotBlank() } ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            var number = person?.uri?.takeIf { it.startsWith("tel:") }?.removePrefix("tel:")?.let(android.net.Uri::decode).orEmpty()
            val named = VoipTracker.numberIn(name)
            if (phone && named.isNotEmpty()) {
                if (number.isBlank()) number = named
                name = ""
            }
            Seen(if (phone) dialer ?: sbn.packageName else sbn.packageName, phone, ringing, name.trim(), number, extras.getBoolean(EXTRA_CALL_IS_VIDEO, false))
        }.getOrNull()
    }

    private fun personOf(extras: android.os.Bundle): Person? =
        if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(EXTRA_CALL_PERSON, Person::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelable<Person>(EXTRA_CALL_PERSON)
        }

    private fun defaultDialer(context: Context): String? = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()

    private fun systemDialer(context: Context): String? = runCatching { context.getSystemService(TelecomManager::class.java)?.systemDialerPackage }.getOrNull()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun file(context: Context) = File(context.filesDir, "voip-calls.json")

    private const val POLL_MS = 2_000L
    private val IN_CALL_MODES = setOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
    private const val VERSION = 1
    private const val MAX = 1000
    private const val PREFS = "calls"
    private const val RECORD = "record_voip"
    private val DIRECTIONS = setOf("in", "out", "missed")
    private val DIALERS = setOf("com.android.server.telecom", "com.android.phone", "com.android.dialer", "com.android.incallui", "com.google.android.dialer", "com.samsung.android.incallui", "com.samsung.android.dialer")

    // Android 12+ makes Notification.CallStyle's extras public under these names; read by name to work before it.
    private const val EXTRA_CALL_TYPE = "android.callType"
    private const val EXTRA_CALL_PERSON = "android.callPerson"
    private const val EXTRA_CALL_IS_VIDEO = "android.callIsVideo"
    private const val CALL_TYPE_INCOMING = 1
    private const val CALL_TYPE_SCREENING = 3
}
