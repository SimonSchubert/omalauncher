package dev.omalauncher.system

import android.content.ComponentName
import java.lang.reflect.Method

/**
 * Asks Samsung One UI to pass Meta (Super) key combinations to our focused windows instead of swallowing them in
 * `system_server`. One UI drops every Meta+<key> combination (even ones with no system shortcut, like Super+T) unless
 * the focused window's component is registered via `SemWindowManager.requestMetaKeyEvent`. No-op on other devices.
 */
object MetaKeys {
    private val samsung: Pair<Any, Method>? by lazy {
        runCatching {
            val cls = Class.forName("com.samsung.android.view.SemWindowManager")
            val manager = cls.getMethod("getInstance").invoke(null) ?: return@runCatching null
            val request =
                cls.getMethod(
                    "requestMetaKeyEvent",
                    ComponentName::class.java,
                    Boolean::class.javaPrimitiveType,
                )
            manager to request
        }.getOrNull()
    }

    private val tracker =
        MetaKeyTracker<ComponentName> { component, enabled ->
            val (manager, request) = samsung ?: return@MetaKeyTracker
            runCatching { request.invoke(manager, component, enabled) }
        }

    /** Enables Meta key pass-through while at least one window for [component] is started. */
    fun acquire(component: ComponentName) = tracker.acquire(component)

    /** Releases one started window for [component], disabling pass-through once the last one stops. */
    fun release(component: ComponentName) = tracker.release(component)
}

/**
 * Ref-counts active windows per component so closing one of several tasks sharing an activity alias
 * (such as two `.TerminalWindow` instances) doesn't disable Meta pass-through for the ones still open.
 */
internal class MetaKeyTracker<T>(
    private val setEnabled: (T, Boolean) -> Unit,
) {
    private val counts = HashMap<T, Int>()

    @Synchronized
    fun acquire(component: T) {
        val next = (counts[component] ?: 0) + 1
        counts[component] = next
        if (next == 1) setEnabled(component, true)
    }

    @Synchronized
    fun release(component: T) {
        val current = counts[component] ?: return
        if (current <= 1) {
            counts.remove(component)
            setEnabled(component, false)
        } else {
            counts[component] = current - 1
        }
    }
}
