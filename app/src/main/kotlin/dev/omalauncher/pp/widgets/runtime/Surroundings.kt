package dev.omalauncher.pp.widgets.runtime

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Value
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToLong

@MainThread
class Surroundings(
    context: Context,
) {
    private val manager = context.getSystemService(SensorManager::class.java)

    private val sensors: Map<String, Sensor> =
        manager?.let { m -> TYPES.mapNotNull { (field, type) -> m.getDefaultSensor(type)?.let { field to it } }.toMap() }.orEmpty()

    fun updates(): Flow<Value> {
        val manager = manager
        if (manager == null || sensors.isEmpty()) return flowOf(value(emptyMap()))
        return callbackFlow {
            val read = HashMap<String, Double>()
            val handler = Handler(Looper.getMainLooper())
            var started = false
            val start = Runnable {
                started = true
                trySend(value(read))
            }
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val field = sensors.entries.firstOrNull { it.value == event.sensor }?.key ?: return
                        read[field] = event.values[0].toDouble()
                        if (!started && read.keys.containsAll(sensors.keys)) {
                            handler.removeCallbacks(start)
                            start.run()
                        } else if (started) {
                            trySend(value(read))
                        }
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor,
                        accuracy: Int,
                    ) = Unit
                }
            for (sensor in sensors.values) manager.registerListener(listener, sensor, PERIOD_US, handler)
            handler.postDelayed(start, FIRST_READ_MS)
            awaitClose {
                handler.removeCallbacks(start)
                manager.unregisterListener(listener)
            }
        }.conflate().distinctUntilChanged()
    }

    companion object {
        private const val FIRST_READ_MS = 1000L
        private const val PERIOD_US = 1_000_000

        private val TYPES =
            listOf(
                "pressure" to Sensor.TYPE_PRESSURE,
                "light" to Sensor.TYPE_LIGHT,
                "temp" to Sensor.TYPE_AMBIENT_TEMPERATURE,
                "humidity" to Sensor.TYPE_RELATIVE_HUMIDITY,
            )

        fun altitude(hPa: Double) = 44330.0 * (1.0 - Math.pow(hPa / 1013.25, 1.0 / 5.255))

        fun value(read: Map<String, Double>): Value {
            val pressure = read["pressure"]
            return Obj(
                mapOf(
                    "pressure" to num(pressure, 10.0),
                    "altitude" to num(pressure?.let(::altitude), 1.0),
                    "light" to num(read["light"], 1.0),
                    "temp" to num(read["temp"], 10.0),
                    "humidity" to num(read["humidity"], 1.0),
                ),
            )
        }

        private fun num(
            v: Double?,
            steps: Double,
        ): Value = if (v == null || v.isNaN()) Null else Num((v * steps).roundToLong() / steps + 0.0)
    }
}
