package dev.omalauncher.widgets.runtime

import dev.omalauncher.system.registerNotExported
import android.app.AlarmManager
import android.content.Context
import android.content.IntentFilter
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Android needs no permission for the next alarm. */
class Alarm(
    private val context: Context,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun value(): Value {
        val next = alarms.nextAlarmClock
        return Obj(
            mapOf(
                "set" to bool(next != null),
                "time" to (next?.let { Num(Math.floor(it.triggerTime / 1000.0)) } ?: Null),
                "app" to (next?.showIntent?.creatorPackage?.let(::Str) ?: Null),
            ),
        )
    }

    fun updates(): Flow<Value> =
        callbackFlow {
            val filter = IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
            val receiver = context.registerNotExported(filter) { trySend(Unit) }
            trySend(Unit)
            awaitClose { context.unregisterReceiver(receiver) }
        }.conflate().map { value() }.distinctUntilChanged()
}
