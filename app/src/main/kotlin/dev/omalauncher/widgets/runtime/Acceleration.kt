package dev.omalauncher.widgets.runtime

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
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
import kotlin.math.roundToLong
import kotlin.math.sqrt

@MainThread
class Acceleration(
    context: Context,
) {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val display: Display? = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    private val sensor: Sensor? =
        manager?.let { m -> listOf(Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_ACCELEROMETER).firstNotNullOfOrNull { m.getDefaultSensor(it) } }

    private val shakes = Shakes()

    fun updates(): Flow<Value> {
        val manager = manager
        val sensor = sensor
        if (manager == null || sensor == null) return flowOf(value(false, 0.0, 0.0, 0.0, 0))
        return callbackFlow {
            val gravity = if (sensor.type == Sensor.TYPE_ACCELEROMETER) Gravity() else null
            shakes.restart()
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val v = event.values
                        var x = v[0].toDouble()
                        var y = v[1].toDouble()
                        var z = v[2].toDouble()
                        if (gravity != null) {
                            val g = gravity.add(x, y, z)
                            x -= g[0]
                            y -= g[1]
                            z -= g[2]
                        }
                        val count = shakes.add(event.timestamp / 1_000_000, sqrt(x * x + y * y + z * z))
                        val (sx, sy) = onScreen(x, y, display?.rotation ?: Surface.ROTATION_0)
                        trySend(value(true, sx, sy, z, count))
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor,
                        accuracy: Int,
                    ) = Unit
                }
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME, Handler(Looper.getMainLooper()))
            awaitClose { manager.unregisterListener(listener) }
        }.conflate().distinctUntilChanged()
    }

    class Gravity {
        private var g: DoubleArray? = null

        fun add(
            x: Double,
            y: Double,
            z: Double,
        ): DoubleArray {
            val g = g ?: doubleArrayOf(x, y, z).also { g = it }
            g[0] = SMOOTHING * g[0] + (1 - SMOOTHING) * x
            g[1] = SMOOTHING * g[1] + (1 - SMOOTHING) * y
            g[2] = SMOOTHING * g[2] + (1 - SMOOTHING) * z
            return g
        }
    }

    class Shakes {
        var count = 0
            private set
        private val jolts = ArrayDeque<Long>()
        private var above = false
        private var quietUntil = 0L

        fun restart() {
            jolts.clear()
            above = false
            quietUntil = 0L
        }

        fun add(
            ms: Long,
            force: Double,
        ): Int {
            val jolt = force > SHAKE_FORCE && !above
            above = force > SHAKE_FORCE
            if (!jolt || ms < quietUntil) return count
            jolts.addLast(ms)
            while (jolts.first() < ms - SHAKE_WINDOW_MS) jolts.removeFirst()
            if (jolts.size >= SHAKE_JOLTS) {
                count++
                jolts.clear()
                quietUntil = ms + SHAKE_QUIET_MS
            }
            return count
        }
    }

    companion object {
        const val SHAKE_FORCE = 12.0
        const val SHAKE_JOLTS = 3
        const val SHAKE_WINDOW_MS = 1000L
        const val SHAKE_QUIET_MS = 1000L
        private const val SMOOTHING = 0.9

        fun onScreen(
            x: Double,
            y: Double,
            rotation: Int,
        ): Pair<Double, Double> =
            when (rotation) {
                Surface.ROTATION_90 -> -y to -x
                Surface.ROTATION_180 -> -x to y
                Surface.ROTATION_270 -> y to x
                else -> x to -y
            }

        fun value(
            available: Boolean,
            x: Double,
            y: Double,
            z: Double,
            shakes: Int,
        ): Value =
            Obj(
                mapOf(
                    "available" to bool(available),
                    "x" to Num(round(x)),
                    "y" to Num(round(y)),
                    "z" to Num(round(z)),
                    "force" to Num(round(sqrt(x * x + y * y + z * z))),
                    "shakes" to Num(shakes.toDouble()),
                ),
            )

        private fun round(v: Double) = (v * 100).roundToLong() / 100.0 + 0.0
    }
}
