package dev.omalauncher.widgets.runtime

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.system.AssistantGrants
import dev.omalauncher.system.changeObserver
import dev.omalauncher.system.declares
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import dev.omalauncher.widgets.lang.textOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

class PhoneSms(
    private val context: Context,
    private val grants: AssistantGrants,
    private val confirm: () -> Unit,
) {
    var ask: ((permission: String, granted: (Boolean) -> Unit) -> Unit)? = null

    private var reading by mutableStateOf(check(Manifest.permission.READ_SMS))
    private var sending by mutableStateOf(check(Manifest.permission.SEND_SMS))
    private var contacts by mutableStateOf(check(Manifest.permission.READ_CONTACTS))

    private val sent = AtomicInteger()

    private fun check(permission: String) = grants.allows(permission)

    fun recheck() {
        reading = check(Manifest.permission.READ_SMS)
        sending = check(Manifest.permission.SEND_SMS)
        contacts = check(Manifest.permission.READ_CONTACTS)
    }

    fun request() {
        recheck()
        if (ASKED.any(grants::unconfirmed)) return confirm()
        val missing = ASKED.filter { context.declares(it) && !check(it) }
        val ask = ask ?: return
        fun next(i: Int) {
            if (i == missing.size) return recheck()
            ask(missing[i]) { granted ->
                if (granted) grants.agree(missing[i])
                recheck()
                next(i + 1)
            }
        }
        next(0)
    }

    @MainThread
    fun send(
        to: Value?,
        text: Value?,
    ) {
        val address = addressOf(to) ?: return
        val body = text.textOrNull().orEmpty()
        recheck()
        if (!sending || body.isBlank() || !sendNow(address, body) { sent -> if (!sent) compose(address, body) }) compose(address, body)
    }

    fun open(to: Value?) {
        compose(addressOf(to) ?: return, "")
    }

    val sendable: Boolean get() = context.declares(Manifest.permission.SEND_SMS)

    fun maySend(): Boolean {
        recheck()
        return sending
    }

    suspend fun sendOnly(
        address: String,
        body: String,
    ): SmsSent =
        withContext(Dispatchers.Main) {
            withTimeoutOrNull(SENT_MS) {
                suspendCancellableCoroutine { waiting ->
                    val answer = { sent: Boolean -> waiting.resume(if (sent) SmsSent.Yes else SmsSent.No) }
                    if (!sendNow(address, body, answer)) answer(false)
                }
            } ?: SmsSent.NoWordYet
        }

    fun compose(
        address: String,
        body: String,
    ): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", address, null))
        if (body.isNotEmpty()) intent.putExtra("sms_body", body)
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    private fun sendNow(
        address: String,
        body: String,
        done: (sent: Boolean) -> Unit,
    ): Boolean {
        val manager =
            if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            } ?: return false
        return runCatching {
            val parts = manager.divideMessage(body)
            val action = "${context.packageName}.SMS_SENT.${sent.incrementAndGet()}"
            val failed = AtomicInteger()
            val waiting = AtomicInteger(parts.size)
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        c: Context,
                        intent: Intent,
                    ) {
                        if (resultCode != Activity.RESULT_OK) failed.incrementAndGet()
                        if (waiting.decrementAndGet() > 0) return
                        runCatching { context.unregisterReceiver(this) }
                        done(failed.get() == 0)
                    }
                }
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, IntentFilter(action))
            }
            val results =
                ArrayList(
                    parts.indices.map { i ->
                        PendingIntent.getBroadcast(context, i, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
                    },
                )
            try {
                manager.sendMultipartTextMessage(address, null, parts, results, null)
            } catch (e: RuntimeException) {
                runCatching { context.unregisterReceiver(receiver) }
                throw e
            }
        }.isSuccess
    }

    private class Grants(
        val reading: Boolean,
        val sending: Boolean,
        val contacts: Boolean,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    fun updates(): Flow<Value> =
        snapshotFlow { Triple(reading, sending, contacts) }.flatMapLatest { (reading, sending, contacts) ->
            val g = Grants(reading, sending, contacts)
            if (!reading) {
                flowOf(value(g, emptyList()))
            } else {
                changes().mapLatest {
                    withContext(Dispatchers.IO) { read(g, contacts) }
                }.filterNotNull().catch { if (it is SecurityException) emit(value(Grants(false, sending, contacts), emptyList())) else throw it }
            }
        }.distinctUntilChanged()

    private fun changes(): Flow<Unit> =
        callbackFlow {
            val resolver = context.contentResolver
            val observer = changeObserver(Handler(Looper.getMainLooper())) { trySend(Unit) }
            try {
                resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
                resolver.registerContentObserver(Telephony.MmsSms.CONTENT_URI, true, observer)
                if (contacts) resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
            } catch (e: SecurityException) {
                resolver.unregisterContentObserver(observer)
                throw e
            }
            trySend(Unit)
            awaitClose { resolver.unregisterContentObserver(observer) }
        }.conflate()

    @WorkerThread
    private fun read(
        g: Grants,
        withNames: Boolean,
    ): Value? =
        try {
            value(g, messages(withNames))
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w("widgets", "sms: ${e.message}")
            null
        }

    private fun value(
        g: Grants,
        messages: List<SmsMessage>,
    ): Value =
        Obj(
            mapOf(
                "available" to bool(context.declares(Manifest.permission.READ_SMS)),
                "granted" to bool(g.reading),
                "canSend" to bool(g.sending),
                "contactsGranted" to bool(g.contacts),
                "threads" to Lst(SmsThreads.of(messages).map { it.value() }),
                "messages" to Lst(messages.map { it.value() }),
            ),
        )

    private fun messages(withNames: Boolean): List<SmsMessage> {
        val out = ArrayList<SmsMessage>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
            "${Telephony.Sms.TYPE} != ${Telephony.Sms.MESSAGE_TYPE_DRAFT}",
            null,
            "${Telephony.Sms.DATE} DESC",
        )?.use { c ->
            while (out.size < MAX_MESSAGES && c.moveToNext()) {
                val type = c.getInt(5)
                out +=
                    SmsMessage(
                        id = c.getLong(0).toString(),
                        thread = c.getLong(1).toString(),
                        address = c.getString(2).orEmpty(),
                        text = c.getString(3).orEmpty(),
                        time = c.getLong(4),
                        outgoing = type != Telephony.Sms.MESSAGE_TYPE_INBOX,
                        failed = type == Telephony.Sms.MESSAGE_TYPE_FAILED,
                        read = c.getInt(6) != 0,
                    )
            }
        }
        if (!withNames) return out
        return SmsNames.named(out, runCatching { namesByNumber() }.getOrDefault(emptyMap()))
    }

    private fun namesByNumber(): Map<String, String> {
        val names = HashMap<String, String>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY),
            null,
            null,
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val key = PhoneCalls.numberKey(c.getString(0).orEmpty())
                val name = c.getString(1).orEmpty()
                if (key.isNotEmpty() && name.isNotBlank()) names.putIfAbsent(key, name)
            }
        }
        return names
    }

    private fun addressOf(target: Value?): String? {
        val entry = target as? Obj
        val address = if (entry == null) target.textOrNull() else entry.fields["address"].textOrNull()
        return address?.trim()?.takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val MAX_MESSAGES = 1000
        const val SENT_MS = 30_000L
        val ASKED = listOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS)
    }
}

enum class SmsSent { Yes, No, NoWordYet }

internal data class SmsMessage(
    val id: String,
    val thread: String,
    val address: String,
    val text: String,
    val time: Long,
    val outgoing: Boolean,
    val failed: Boolean,
    val read: Boolean,
    val name: String = "",
) {
    fun value(): Value =
        Obj(
            mapOf(
                "id" to Str(id),
                "thread" to Str(thread),
                "address" to Str(address),
                "name" to Str(name),
                "text" to Str(text),
                "time" to Num(time / 1000.0),
                "outgoing" to bool(outgoing),
                "failed" to bool(failed),
                "read" to bool(read),
            ),
        )
}

internal data class SmsThread(
    val newest: SmsMessage,
    val unread: Int,
    val count: Int,
) {
    fun value(): Value =
        Obj(
            mapOf(
                "id" to Str(newest.thread),
                "address" to Str(newest.address),
                "name" to Str(newest.name),
                "text" to Str(newest.text),
                "time" to Num(newest.time / 1000.0),
                "outgoing" to bool(newest.outgoing),
                "unread" to Num(unread.toDouble()),
                "count" to Num(count.toDouble()),
            ),
        )
}

internal object SmsNames {
    fun named(
        messages: List<SmsMessage>,
        byNumber: Map<String, String>,
    ): List<SmsMessage> =
        messages.map { m ->
            val key = PhoneCalls.numberKey(m.address)
            if (key.isEmpty()) m else m.copy(name = byNumber[key].orEmpty())
        }
}

internal object SmsThreads {
    const val MAX = 200

    fun of(newestFirst: List<SmsMessage>): List<SmsThread> =
        newestFirst.groupBy { it.thread }.values.map { messages ->
            SmsThread(messages.first(), messages.count { !it.read && !it.outgoing }, messages.size)
        }.take(MAX)
}
