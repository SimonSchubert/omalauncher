package dev.omalauncher.system

import android.content.Context
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object PowerSaver {
    var on by mutableStateOf(false)
        private set

    const val FRAME_RATE = 20.0

    fun start(context: Context) {
        val power = context.getSystemService(PowerManager::class.java) ?: return
        on = power.isPowerSaveMode
        context.registerNotExported(IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)) { on = power.isPowerSaveMode }
    }

    fun frameRate(
        declared: Double,
        saver: Boolean = on,
    ) = if (saver) minOf(declared, FRAME_RATE) else declared

    fun pollMillis(
        kind: String,
        millis: Long,
        saver: Boolean = on,
    ): Long {
        if (!saver) return millis
        val floor =
            when {
                kind == "http" -> 120_000L
                kind == "cmd" -> 15_000L
                kind.startsWith("android.") -> 10_000L
                else -> return millis
            }
        return maxOf(millis, floor)
    }

    fun nextPollMillis(
        kind: String,
        every: Long,
        lastWait: Long,
        saver: Boolean = on,
    ) = if (lastWait < every) lastWait else pollMillis(kind, every, saver)
}
