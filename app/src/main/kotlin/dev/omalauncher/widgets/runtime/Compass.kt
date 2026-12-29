package dev.omalauncher.widgets.runtime

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.annotation.MainThread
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
import kotlinx.coroutines.flow.flowOf
import kotlin.math.atan2
import kotlin.math.roundToLong
import kotlin.math.sqrt

@MainThread
class Compass(
    context: Context,
) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val display: Display? = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    private val rotation: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val magnet: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    fun updates(): Flow<Value> {
        val manager = manager
        val rotation = rotation
        if (manager == null || rotation == null || magnet == null) return flowOf(value(null, 0, null))
        return callbackFlow {
            val matrix = FloatArray(9)
            var heading: Double? = null
            var accuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
            var field: Double? = null
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val v = event.values
                        if (!v.startsFinite(if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) 3 else 4)) return
                        if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
                            field = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
                            accuracy = event.accuracy
                        } else {
                            SensorManager.getRotationMatrixFromVector(matrix, v)
                            heading = heading(DoubleArray(9) { matrix[it].toDouble() }, display?.rotation ?: Surface.ROTATION_0) ?: heading
                        }
                        if (heading != null && field != null) trySend(value(heading, accuracy, field))
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor,
                        accuracy: Int,
                    ) = Unit
                }
            manager.registerListener(listener, rotation, SensorManager.SENSOR_DELAY_UI, SensorThread.handler)
            manager.registerListener(listener, magnet, SensorManager.SENSOR_DELAY_UI, SensorThread.handler)
            awaitClose { manager.unregisterListener(listener) }
        }.conflate().distinctUntilChanged()
    }

    companion object {
        fun heading(
            r: DoubleArray,
            rotation: Int,
        ): Double? {
            val (tx, ty) =
                when (rotation) {
                    Surface.ROTATION_90 -> 1.0 to 0.0
                    Surface.ROTATION_180 -> 0.0 to -1.0
                    Surface.ROTATION_270 -> -1.0 to 0.0
                    else -> 0.0 to 1.0
                }
            val east = r[0] * tx + r[1] * ty - r[2]
            val north = r[3] * tx + r[4] * ty - r[5]
            if (east * east + north * north < 1e-6) return null
            return (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0
        }

        fun value(
            heading: Double?,
            accuracy: Int,
            field: Double?,
        ): Value =
            Obj(
                mapOf(
                    "available" to bool(heading != null),
                    "heading" to (heading?.let { Num(round(it, 10.0) % 360.0) } ?: Null),
                    "accuracy" to Str(ACCURACY[accuracy] ?: "unreliable"),
                    "field" to (field?.let { Num(round(it, 10.0)) } ?: Null),
                ),
            )

        private val ACCURACY =
            mapOf(
                SensorManager.SENSOR_STATUS_ACCURACY_HIGH to "high",
                SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM to "medium",
                SensorManager.SENSOR_STATUS_ACCURACY_LOW to "low",
            )

        private fun round(
            v: Double,
            steps: Double,
        ) = (v * steps).roundToLong() / steps + 0.0
    }
}
