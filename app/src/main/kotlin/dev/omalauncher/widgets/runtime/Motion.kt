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
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Android's game rotation vector is the gyroscope and accelerometer together, smooth and without the compass. Every
 * phone has it, gravity or the bare accelerometer. SENSOR_DELAY_GAME needs no permission.
 */
@MainThread
class Motion(
    context: Context,
) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val display: Display? = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    private val sensor: Sensor? =
        manager?.let { m ->
            listOf(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER).firstNotNullOfOrNull { m.getDefaultSensor(it) }
        }

    fun updates(): Flow<Value> {
        val manager = manager
        val sensor = sensor
        if (manager == null || sensor == null) return flowOf(value(false, 0.0, 0.0, 0.0, 0.0))
        return callbackFlow {
            val matrix = FloatArray(9)
            val spin = Spin()
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val v = event.values
                        if (!v.startsFinite(if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) 4 else 3)) return
                        val rotation = display?.rotation ?: Surface.ROTATION_0
                        if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
                            // The matrix's last row is "up" in the phone's own axes.
                            SensorManager.getRotationMatrixFromVector(matrix, v)
                            trySend(tilt(matrix[6].toDouble(), matrix[7].toDouble(), matrix[8].toDouble(), rotation, spin.add(event.timestamp, v)))
                        } else {
                            // Gravity and the accelerometer at rest point the other way from gravity: up, as above.
                            trySend(tilt(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), rotation))
                        }
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor,
                        accuracy: Int,
                    ) = Unit
                }
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME, SensorThread.handler)
            awaitClose { manager.unregisterListener(listener) }
        }.conflate().distinctUntilChanged()
    }

    class Spin {
        private var last: DoubleArray? = null
        private var lastNs = 0L
        private var rate = 0.0

        fun add(
            ns: Long,
            v: FloatArray,
        ): Double {
            val x = v[0].toDouble()
            val y = v[1].toDouble()
            val z = v[2].toDouble()
            val w = if (v.size > 3) v[3].toDouble() else sqrt((1 - x * x - y * y - z * z).coerceAtLeast(0.0))
            val q = doubleArrayOf(x, y, z, w)
            val before = last
            val dt = (ns - lastNs) / 1e9
            last = q
            lastNs = ns
            if (before == null || dt <= 0 || dt > MAX_GAP_S) {
                rate = 0.0
                return 0.0
            }
            val dot = abs(q[0] * before[0] + q[1] * before[1] + q[2] * before[2] + q[3] * before[3]).coerceAtMost(1.0)
            val now = Math.toDegrees(2 * acos(dot)) / dt
            rate += (now - rate) * SPIN_SMOOTHING
            return rate
        }
    }

    companion object {
        private const val MAX_GAP_S = 0.5
        private const val SPIN_SMOOTHING = 0.3

        /** Android's sensors give x to the phone's right edge, y to its top, z out of the screen. */
        fun tilt(
            upX: Double,
            upY: Double,
            upZ: Double,
            rotation: Int,
            spin: Double = 0.0,
        ): Value {
            val length = sqrt(upX * upX + upY * upY + upZ * upZ)
            if (length < 1e-6) return value(true, 0.0, 0.0, 0.0, spin)
            val ux = upX / length
            val uy = upY / length
            val (sx, sy) =
                when (rotation) {
                    Surface.ROTATION_90 -> -uy to ux
                    Surface.ROTATION_180 -> -ux to -uy
                    Surface.ROTATION_270 -> uy to -ux
                    else -> ux to uy
                }
            return value(true, -sx, sy, upZ / length, spin)
        }

        private fun value(
            available: Boolean,
            x: Double,
            y: Double,
            z: Double,
            spin: Double,
        ): Value {
            val cx = x.coerceIn(-1.0, 1.0)
            val cy = y.coerceIn(-1.0, 1.0)
            return Obj(
                mapOf(
                    "available" to bool(available),
                    "x" to Num(round(cx, 1000.0)),
                    "y" to Num(round(cy, 1000.0)),
                    "z" to Num(round(z.coerceIn(-1.0, 1.0), 1000.0)),
                    "roll" to Num(round(Math.toDegrees(asin(cx)), 10.0)),
                    "pitch" to Num(round(Math.toDegrees(asin(cy)), 10.0)),
                    "spin" to Num(round(spin, 1.0)),
                ),
            )
        }

        private fun round(
            v: Double,
            steps: Double,
        ) = (v * steps).roundToLong() / steps + 0.0
    }
}
