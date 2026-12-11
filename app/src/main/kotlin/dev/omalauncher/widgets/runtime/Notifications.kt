package dev.omalauncher.widgets.runtime

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Build
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.StatusBarNotification
import androidx.core.content.edit
import dev.omalauncher.apps.AppLabels
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import dev.omalauncher.widgets.lang.num
import dev.omalauncher.widgets.lang.textOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object NotificationTriage {
    private val VALID_TIERS = setOf("vip", "inbox", "quiet", "mute")
    private const val HIDDEN_FLAGS = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
    private const val PREFS = "notification_triage"
    private const val KEY = "rules"
    private const val VERSION = 1

    @Volatile private var prefs: SharedPreferences? = null
    private val appRules = ConcurrentHashMap<String, String>()
    private val channelRules = ConcurrentHashMap<String, String>()
    private val channelLabels = ConcurrentHashMap<String, String>()
    private val mutedFiltered = AtomicInteger(0)

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            (Versioned.read(p.getString(KEY, null), VERSION) as? JSONObject)?.let { data ->
                data.optJSONObject("apps")?.let { o ->
                    for (k in o.keys()) o.optString(k).takeIf { it in VALID_TIERS }?.let { appRules[k] = it }
                }
                data.optJSONObject("channels")?.let { o ->
                    for (k in o.keys()) o.optString(k).takeIf { it in VALID_TIERS }?.let { channelRules[k] = it }
                }
                data.optJSONObject("labels")?.let { o ->
                    for (k in o.keys()) o.optString(k).takeIf { it.isNotEmpty() }?.let { channelLabels[k] = it }
                }
            }
            prefs = p
        }
    }

    fun resolve(
        pkg: String,
        channelId: String?,
    ): Pair<String, String> {
        if (!channelId.isNullOrEmpty()) {
            channelRules["$pkg|$channelId"]?.let { return it to "channel" }
        }
        appRules[pkg]?.let { return it to "app" }
        return "inbox" to ""
    }

    fun shouldAutoMute(sbn: StatusBarNotification): Boolean {
        if (!sbn.isClearable) return false
        if (sbn.notification.flags and HIDDEN_FLAGS != 0) return false
        return resolve(sbn.packageName, sbn.notification.channelId).first == "mute"
    }

    fun recordMuted() {
        mutedFiltered.incrementAndGet()
    }

    val mutedCount: Int get() = mutedFiltered.get()

    fun setAppRule(
        pkg: String,
        tier: String,
    ) {
        if (pkg.isBlank()) return
        if (tier in VALID_TIERS) appRules[pkg] = tier else appRules.remove(pkg)
        save()
        MediaListener.changes.update { it + 1 }
    }

    fun setChannelRule(
        pkg: String,
        channelId: String,
        channelName: String,
        tier: String,
    ) {
        if (pkg.isBlank()) return
        if (channelId.isBlank()) {
            setAppRule(pkg, tier)
            return
        }
        val id = "$pkg|$channelId"
        if (tier in VALID_TIERS) {
            channelRules[id] = tier
            if (channelName.isNotBlank()) channelLabels[id] = channelName
        } else {
            channelRules.remove(id)
            channelLabels.remove(id)
        }
        save()
        MediaListener.changes.update { it + 1 }
    }

    fun rulesSnapshot(labelOf: (String) -> String): List<Obj> {
        val out = ArrayList<Obj>()
        for ((id, tier) in channelRules) {
            val sep = id.indexOf('|')
            if (sep <= 0) continue
            val pkg = id.substring(0, sep)
            val ch = id.substring(sep + 1)
            out +=
                Obj(
                    mapOf(
                        "id" to Str(id),
                        "scope" to Str("channel"),
                        "package" to Str(pkg),
                        "app" to Str(labelOf(pkg)),
                        "channel" to Str(ch),
                        "channelName" to Str(channelLabels[id] ?: ch),
                        "tier" to Str(tier),
                    ),
                )
        }
        for ((pkg, tier) in appRules) {
            out +=
                Obj(
                    mapOf(
                        "id" to Str(pkg),
                        "scope" to Str("app"),
                        "package" to Str(pkg),
                        "app" to Str(labelOf(pkg)),
                        "channel" to Str(""),
                        "channelName" to Str(""),
                        "tier" to Str(tier),
                    ),
                )
        }
        out.sortWith(compareBy({ (it.fields["tier"] as? Str)?.v }, { (it.fields["app"] as? Str)?.v?.lowercase() }, { (it.fields["channelName"] as? Str)?.v?.lowercase() }))
        return out
    }

    private fun save() {
        val p = prefs ?: return
        val data =
            JSONObject()
                .put("apps", JSONObject(appRules as Map<*, *>))
                .put("channels", JSONObject(channelRules as Map<*, *>))
                .put("labels", JSONObject(channelLabels as Map<*, *>))
        p.edit { putString(KEY, Versioned.write(VERSION, data)) }
    }
}

class Notifications(
    private val context: Context,
    private val media: Media,
    private val profile: (UserHandle) -> String?,
) {
    init {
        NotificationTriage.init(context)
    }
    private val worker = Dispatchers.Default.limitedParallelism(1)

    private val labels = AppLabels(context)

    private fun shown(): List<StatusBarNotification> {
        val listener = MediaListener.connected ?: return emptyList()
        val all = runCatching { listener.activeNotifications }.getOrNull().orEmpty()
        val hidden = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
        return all.filter { it.notification.flags and hidden == 0 && (title(it) != null || text(it) != null) }.sortedByDescending { it.postTime }
    }

    private fun title(sbn: StatusBarNotification) = extra(sbn, Notification.EXTRA_TITLE)

    private fun text(sbn: StatusBarNotification) = extra(sbn, Notification.EXTRA_TEXT)

    // Another app's extras can fail to unparcel; such a notification has no title or text, so it isn't listed.
    private fun extra(
        sbn: StatusBarNotification,
        name: String,
    ) = runCatching { sbn.notification.extras.getCharSequence(name) }.getOrNull()?.toString()?.takeIf { it.isNotBlank() }

    fun value(): Value {
        val available = media.granted && MediaListener.connected != null
        val shown = if (available) shown() else emptyList()
        val ranking = if (available) runCatching { MediaListener.connected?.currentRanking }.getOrNull() else null
        val rankOut = Ranking()
        val items =
            shown.take(MAX_ITEMS).map { sbn ->
                val kind = profile(sbn.user)
                val channelId = sbn.notification.channelId.orEmpty()
                val channelName =
                    if (ranking != null && ranking.getRanking(sbn.key, rankOut)) {
                        rankOut.channel?.name?.toString().orEmpty()
                    } else {
                        ""
                    }
                val (tier, scope) = NotificationTriage.resolve(sbn.packageName, channelId)
                Obj(
                    mapOf(
                        "key" to Str(sbn.key),
                        "app" to Str(labels[sbn.packageName]),
                        "package" to Str(sbn.packageName),
                        "profile" to (kind?.let(::Str) ?: Null),
                        "icon" to Str("app:" + sbn.packageName + (kind?.let { "@$it" } ?: "")),
                        "title" to Str(title(sbn).orEmpty()),
                        "text" to Str(text(sbn).orEmpty()),
                        "time" to Num(Math.floor(sbn.postTime / 1000.0)),
                        "clearable" to bool(sbn.isClearable),
                        "actions" to Lst(actions(sbn).map(::action)),
                        "channel" to Str(channelId),
                        "channelName" to Str(channelName),
                        "tier" to Str(tier),
                        "ruleScope" to Str(scope),
                    ),
                )
            }
        return Obj(
            mapOf(
                "available" to bool(available),
                "count" to Num(shown.size.toDouble()),
                "items" to Lst(items),
                "rules" to Lst(NotificationTriage.rulesSnapshot(labels::get)),
                "mutedCount" to Num(NotificationTriage.mutedCount.toDouble()),
            ),
        )
    }

    private fun actions(sbn: StatusBarNotification): List<Notification.Action> = sbn.notification.actions.orEmpty().toList()

    private fun replies(a: Notification.Action) = a.remoteInputs.orEmpty().any { it.allowFreeFormInput }

    private fun action(a: Notification.Action) = Obj(mapOf("title" to Str(a.title?.toString().orEmpty()), "reply" to bool(replies(a))))

    fun updates(): Flow<Value> = MediaListener.changes.map { withContext(worker) { value() } }.distinctUntilChanged()

    fun control(
        command: String,
        target: Value?,
        arg: Value?,
    ) {
        val key = target.textOrNull()
        val listener = MediaListener.connected
        if (!media.granted || listener == null) return media.openAccessSettings()
        if (command == "clear") return listener.cancelAllNotifications()
        if (command == "dismissMany") {
            val keys = (target as? Lst)?.items?.mapNotNull { it.textOrNull() } ?: listOfNotNull(key)
            for (k in keys) runCatching { listener.cancelNotification(k) }
            return
        }
        if (command == "snoozeMany") {
            val ms = snoozeMs(arg?.num()) ?: return
            val keys = (target as? Lst)?.items?.mapNotNull { it.textOrNull() } ?: listOfNotNull(key)
            if (keys.isEmpty()) return
            val active = runCatching { listener.getActiveNotifications(keys.toTypedArray()) }.getOrNull().orEmpty()
            for (sbn in active) if (sbn.isClearable) runCatching { listener.snoozeNotification(sbn.key, ms) }
            return
        }
        if (command == "snoozeAll") {
            val ms = snoozeMs(key?.toDoubleOrNull() ?: target?.num()) ?: return
            for (sbn in shown()) if (sbn.isClearable) runCatching { listener.snoozeNotification(sbn.key, ms) }
            return
        }
        // Android has no unsnooze for apps, but snoozing a snoozed one again replaces its time: a moment, and it's back.
        if (command == "unsnooze" || command == "unsnoozeAll") {
            val snoozed = runCatching { listener.snoozedNotifications }.getOrNull().orEmpty()
            for (sbn in snoozed) if (command == "unsnoozeAll" || sbn.key == key) runCatching { listener.snoozeNotification(sbn.key, UNSNOOZE_MS) }
            return
        }
        if (command == "appTier") {
            val pkg = key ?: return
            val tier = arg.textOrNull().orEmpty()
            NotificationTriage.setAppRule(pkg, tier)
            if (tier == "mute") {
                for (sbn in shown()) {
                    if (sbn.packageName == pkg && NotificationTriage.shouldAutoMute(sbn)) {
                        runCatching { listener.cancelNotification(sbn.key) }
                        NotificationTriage.recordMuted()
                    }
                }
            }
            return
        }
        if (command == "tier") {
            val idOrKey = key ?: return
            val tier = arg.textOrNull().orEmpty()
            val sbn = runCatching { listener.getActiveNotifications(arrayOf(idOrKey)) }.getOrNull()?.firstOrNull()
            if (sbn != null) {
                val ch = sbn.notification.channelId.orEmpty()
                val ranking = runCatching { listener.currentRanking }.getOrNull()
                val rankOut = Ranking()
                val chName = if (ranking != null && ranking.getRanking(sbn.key, rankOut)) rankOut.channel?.name?.toString().orEmpty() else ""
                NotificationTriage.setChannelRule(sbn.packageName, ch, chName, tier)
                if (tier == "mute") {
                    for (active in shown()) {
                        if (active.packageName == sbn.packageName && active.notification.channelId.orEmpty() == ch && NotificationTriage.shouldAutoMute(active)) {
                            runCatching { listener.cancelNotification(active.key) }
                            NotificationTriage.recordMuted()
                        }
                    }
                }
            } else if ('|' in idOrKey) {
                val sep = idOrKey.indexOf('|')
                NotificationTriage.setChannelRule(idOrKey.substring(0, sep), idOrKey.substring(sep + 1), "", tier)
            }
            return
        }
        val sbn = key?.let { runCatching { listener.getActiveNotifications(arrayOf(it)) }.getOrNull()?.firstOrNull() } ?: return
        when (command) {
            "open" -> if (send(sbn.notification.contentIntent)) autoCancel(listener, sbn)
            "dismiss" -> listener.cancelNotification(sbn.key)
            "snooze" -> snoozeMs(arg?.num())?.let { if (sbn.isClearable) runCatching { listener.snoozeNotification(sbn.key, it) } }
            "settings" -> openChannelSettings(sbn.packageName, sbn.notification.channelId)
            "action" -> {
                val action = arg?.num()?.toInt()?.let { actions(sbn).getOrNull(it) } ?: return
                // A reply button pressed bare sends the app no text.
                if (!replies(action)) send(action.actionIntent)
            }
            "reply" -> {
                val text = arg.textOrNull()?.takeIf { it.isNotBlank() } ?: return
                val action = actions(sbn).firstOrNull(::replies) ?: return
                val inputs = action.remoteInputs.filter { it.allowFreeFormInput }.toTypedArray()
                val fill = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } })
                // Typed, as from the keyboard: some apps treat a reply picked from suggestions differently.
                RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
                send(action.actionIntent, fill)
            }
        }
    }

    private fun openChannelSettings(
        pkg: String,
        channelId: String?,
    ) {
        val intent =
            if (!channelId.isNullOrEmpty()) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback =
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
    }

    /** Android's shortest snooze that still reliably ends. */
    private val UNSNOOZE_MS = 1000L

    private fun snoozeMs(seconds: Double?) = seconds?.takeIf { it > 0 }?.coerceIn(60.0, 7 * 24 * 3600.0)?.let { (it * 1000).toLong() }

    private fun send(
        intent: PendingIntent?,
        fill: Intent? = null,
    ): Boolean {
        intent ?: return false
        // Since Android 14 the sender has to say that it may start the app.
        val options =
            if (Build.VERSION.SDK_INT >= 34) {
                @Suppress("DEPRECATION")
                ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()
            } else {
                null
            }
        return runCatching { intent.send(context, 0, fill, null, null, null, options) }.isSuccess
    }

    private fun autoCancel(
        listener: MediaListener,
        sbn: StatusBarNotification,
    ) {
        if (sbn.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) listener.cancelNotification(sbn.key)
    }

    companion object {
        private const val MAX_ITEMS = 50
    }
}
