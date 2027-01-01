package dev.omalauncher.ui.home

import android.os.SystemClock
import kotlinx.coroutines.flow.Flow

internal data class KeyboardState(
    val shown: Boolean,
    val configurationKeyboard: Int,
)

internal suspend fun Flow<KeyboardState>.collectClosedByUser(
    androidHidesItWithinMs: Long = 1_000,
    now: () -> Long = SystemClock::uptimeMillis,
    closed: () -> Unit,
) {
    var keyboard: Int? = null
    var changed: Long? = null
    collect { (shown, configurationKeyboard) ->
        if (keyboard != null && keyboard != configurationKeyboard) changed = now()
        keyboard = configurationKeyboard
        val byAndroid = changed?.let { now() - it < androidHidesItWithinMs } == true
        if (!shown && !byAndroid) closed()
    }
}
