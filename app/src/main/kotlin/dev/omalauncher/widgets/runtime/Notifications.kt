package dev.omalauncher.widgets.runtime

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.omalauncher.apps.AppLabels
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withContext

internal fun countsAsOngoing(
    flags: Int,
    category: String?,
    importance: Int,
    hasPlayer: Boolean,
): Boolean {
    if (flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) == 0) return false
    if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
    if (hasPlayer || category == Notification.CATEGORY_TRANSPORT) return false
    return category == Notification.CATEGORY_CALL || importance > NotificationManager.IMPORTANCE_MIN
}

internal fun progressPercent(
    progress: Int,
    max: Int,
    indeterminate: Boolean,
): Int? = if (max <= 0 || indeterminate) null else (progress.coerceIn(0, max) * 100L / max).toInt()

class Notifications(
    private val context: Context,
    private val media: Media,
    private val profile: (UserHandle) -> String?,
) {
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

    @Suppress("DEPRECATION")
    private fun sender(sbn: StatusBarNotification) =
        runCatching { sbn.notification.extras.getParcelable<ApplicationInfo>(EXTRA_APP_INFO) }.getOrNull()

    fun value(): Value {
        val available = media.granted && MediaListener.connected != null
        val shown = if (available) shown() else emptyList()
        val items =
            shown.take(MAX_ITEMS).map { sbn ->
                val kind = profile(sbn.user)
                Obj(
                    mapOf(
                        "key" to Str(sbn.key),
                        "app" to Str(labels.get(sbn.packageName, sender(sbn))),
                        "package" to Str(sbn.packageName),
                        "profile" to (kind?.let(::Str) ?: Null),
                        "icon" to Str("app:" + sbn.packageName + (kind?.let { "@$it" } ?: "")),
                        "title" to Str(title(sbn).orEmpty()),
                        "text" to Str(text(sbn).orEmpty()),
                        "time" to Num(Math.floor(sbn.postTime / 1000.0)),
                        "clearable" to bool(sbn.isClearable),
                        "actions" to Lst(actions(sbn).map(::action)),
                    ),
                )
            }
        return Obj(mapOf("available" to bool(available), "count" to Num(shown.size.toDouble()), "items" to Lst(items)))
    }

    private fun ongoingShown(listener: MediaListener): List<StatusBarNotification> {
        val ranks = runCatching { listener.currentRanking }.getOrNull()
        return runCatching { listener.activeNotifications }
            .getOrNull()
            .orEmpty()
            .filter { sbn ->
                val rank = NotificationListenerService.Ranking()
                val importance = if (ranks?.getRanking(sbn.key, rank) == true) rank.importance else NotificationManager.IMPORTANCE_DEFAULT
                val hasPlayer = runCatching { sbn.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) }.getOrDefault(false)
                sbn.packageName != context.packageName &&
                    countsAsOngoing(sbn.notification.flags, sbn.notification.category, importance, hasPlayer) &&
                    (title(sbn) != null || text(sbn) != null)
            }.sortedWith(compareByDescending<StatusBarNotification> { it.notification.category == Notification.CATEGORY_CALL }.thenByDescending { it.notification.`when` })
    }

    private fun progress(n: Notification) =
        runCatching {
            progressPercent(
                n.extras.getInt(Notification.EXTRA_PROGRESS),
                n.extras.getInt(Notification.EXTRA_PROGRESS_MAX),
                n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE),
            )
        }.getOrNull()

    private fun since(n: Notification) =
        n.`when`.takeIf {
            it > 0 &&
                runCatching {
                    n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && !n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
                }.getOrDefault(false)
        }

    fun ongoing(): Value {
        val listener = MediaListener.connected?.takeIf { media.granted }
        val items =
            listener?.let(::ongoingShown).orEmpty().take(MAX_ONGOING).map { sbn ->
                val n = sbn.notification
                val kind = profile(sbn.user)
                Obj(
                    mapOf(
                        "key" to Str(sbn.key),
                        "app" to Str(labels.get(sbn.packageName, sender(sbn))),
                        "package" to Str(sbn.packageName),
                        "profile" to (kind?.let(::Str) ?: Null),
                        "icon" to Str("app:" + sbn.packageName + (kind?.let { "@$it" } ?: "")),
                        "title" to Str(title(sbn).orEmpty()),
                        "text" to Str(text(sbn).orEmpty()),
                        "category" to (n.category?.let(::Str) ?: Null),
                        "progress" to (progress(n)?.let { Num(it.toDouble()) } ?: Null),
                        "since" to (since(n)?.let { Num(Math.floor(it / 1000.0)) } ?: Null),
                        "actions" to Lst(actions(sbn).map(::action)),
                    ),
                )
            }
        return Obj(mapOf("available" to bool(listener != null), "items" to Lst(items)))
    }

    fun ongoingUpdates(): Flow<Value> =
        MediaListener.changes
            .map { withContext(worker) { ongoing() } }
            .distinctUntilChanged()
            .conflate()
            .transform {
                emit(it)
                delay(ONGOING_EVERY_MS)
            }

    private fun actions(sbn: StatusBarNotification): List<Notification.Action> = sbn.notification.actions.orEmpty().toList()

    private fun replies(a: Notification.Action) = a.remoteInputs.orEmpty().any { it.allowFreeFormInput }

    private fun action(a: Notification.Action) = Obj(mapOf("title" to Str(a.title?.toString().orEmpty()), "reply" to bool(replies(a))))

    fun updates(): Flow<Value> = MediaListener.changes.map { withContext(worker) { value() } }.distinctUntilChanged()

    fun control(
        command: String,
        key: String?,
        arg: Value?,
    ) {
        val listener = MediaListener.connected
        if (!media.granted || listener == null) return media.openAccessSettings()
        if (command == "clear") return listener.cancelAllNotifications()
        if (command == "snoozeAll") {
            val ms = snoozeMs(key?.toDoubleOrNull()) ?: return
            for (sbn in shown()) if (sbn.isClearable) runCatching { listener.snoozeNotification(sbn.key, ms) }
            return
        }
        // Android has no unsnooze for apps, but snoozing a snoozed one again replaces its time: a moment, and it's back.
        if (command == "unsnooze" || command == "unsnoozeAll") {
            val snoozed = runCatching { listener.snoozedNotifications }.getOrNull().orEmpty()
            for (sbn in snoozed) if (command == "unsnoozeAll" || sbn.key == key) runCatching { listener.snoozeNotification(sbn.key, UNSNOOZE_MS) }
            return
        }
        val sbn = key?.let { runCatching { listener.getActiveNotifications(arrayOf(it)) }.getOrNull()?.firstOrNull() } ?: return
        when (command) {
            "open" -> if (send(sbn.notification.contentIntent)) autoCancel(listener, sbn)
            "dismiss" -> listener.cancelNotification(sbn.key)
            "snooze" -> snoozeMs(arg?.num())?.let { if (sbn.isClearable) runCatching { listener.snoozeNotification(sbn.key, it) } }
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
        private const val MAX_ONGOING = 20
        private const val ONGOING_EVERY_MS = 500L
        private const val EXTRA_APP_INFO = "android.appInfo"
    }
}
