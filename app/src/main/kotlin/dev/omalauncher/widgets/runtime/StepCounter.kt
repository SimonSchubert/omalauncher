package dev.omalauncher.widgets.runtime

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.edit
import dev.omalauncher.system.hasPermission
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@MainThread
class StepCounter(
    private val context: Context,
) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var ask: ((granted: (Boolean) -> Unit) -> Unit)? = null

    private var granted by mutableStateOf(check())
    private var day by mutableStateOf(StepDay.load(prefs))
    private var listening = false

    private val listener =
        object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val elapsedMs = SystemClock.elapsedRealtime()
                val stepElapsedMs = (event.timestamp / 1_000_000).coerceIn(0, elapsedMs)
                val nowMs = System.currentTimeMillis()
                val next = StepDay.next(day, event.values[0].toLong(), nowMs - (elapsedMs - stepElapsedMs), nowMs, stepElapsedMs, ZoneId.systemDefault())
                day = next
                next.save(prefs)
            }

            override fun onAccuracyChanged(
                sensor: Sensor,
                accuracy: Int,
            ) = Unit
        }

    init {
        listen()
    }

    private fun check() = context.hasPermission(Manifest.permission.ACTIVITY_RECOGNITION)

    fun recheck() {
        granted = check()
        listen()
    }

    fun request() {
        recheck()
        if (granted) return
        ask?.invoke { recheck() }
    }

    private fun listen() {
        val manager = manager ?: return
        val sensor = sensor ?: return
        if (granted && !listening) {
            listening = runCatching { manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, BATCH_US, Handler(Looper.getMainLooper())) }.getOrDefault(false)
        } else if (!granted && listening) {
            manager.unregisterListener(listener)
            listening = false
        }
    }

    fun now(): Value = value(granted, sensor != null, day, System.currentTimeMillis(), ZoneId.systemDefault())

    @OptIn(ExperimentalCoroutinesApi::class)
    fun updates(): Flow<Value> =
        snapshotFlow { granted to day }.flatMapLatest {
            flow {
                while (true) {
                    emit(now())
                    val zone = ZoneId.systemDefault()
                    val midnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    delay((midnight - System.currentTimeMillis()).coerceAtLeast(1000))
                }
            }
        }.distinctUntilChanged()

    companion object {
        private const val PREFS = "steps"
        private const val BATCH_US = 10_000_000

        fun value(
            granted: Boolean,
            available: Boolean,
            day: StepDay?,
            nowMs: Long,
            zone: ZoneId,
        ): Value {
            val counting = granted && available && day != null
            val today = if (counting) day!!.today(nowMs, zone) else 0L
            val since = if (counting) day!!.since(nowMs, zone) else null
            return Obj(
                mapOf(
                    "granted" to bool(granted),
                    "available" to bool(available),
                    "today" to Num(today.toDouble()),
                    "since" to (since?.let { Num(it.toDouble()) } ?: Null),
                ),
            )
        }
    }
}

data class StepDay(
    val day: Long,
    val base: Long,
    val last: Long,
    val from: Long,
    val uptimeMs: Long,
) {
    fun today(
        nowMs: Long,
        zone: ZoneId,
    ): Long = if (epochDay(nowMs, zone) == day) (last - base).coerceAtLeast(0) else 0

    fun since(
        nowMs: Long,
        zone: ZoneId,
    ): Long = if (epochDay(nowMs, zone) == day) from else startOfDay(epochDay(nowMs, zone), zone)

    fun save(prefs: android.content.SharedPreferences) =
        prefs.edit {
            putLong("day", day)
            putLong("base", base)
            putLong("last", last)
            putLong("from", from)
            putLong("uptime", uptimeMs)
        }

    companion object {
        fun load(prefs: android.content.SharedPreferences): StepDay? =
            if (!prefs.contains("day")) {
                null
            } else {
                StepDay(prefs.getLong("day", 0), prefs.getLong("base", 0), prefs.getLong("last", 0), prefs.getLong("from", 0), prefs.getLong("uptime", 0))
            }

        fun next(
            before: StepDay?,
            counter: Long,
            stepMs: Long,
            nowMs: Long,
            uptimeMs: Long,
            zone: ZoneId,
        ): StepDay {
            if (before == null) return StepDay(epochDay(nowMs, zone), counter, counter, nowMs / 1000, uptimeMs)
            val today = maxOf(epochDay(stepMs, zone), before.day)
            val restarted = counter < before.last || uptimeMs < before.uptimeMs
            val last = if (restarted) 0L else before.last
            val base = if (restarted) before.base - before.last else before.base
            return if (before.day == today) {
                StepDay(today, base, counter, before.from, uptimeMs)
            } else {
                StepDay(today, last, counter, startOfDay(today, zone), uptimeMs)
            }
        }

        fun epochDay(
            ms: Long,
            zone: ZoneId,
        ) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()

        fun startOfDay(
            day: Long,
            zone: ZoneId,
        ) = LocalDate.ofEpochDay(day).atStartOfDay(zone).toEpochSecond()
    }
}
