package dev.omalauncher.system

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicInteger

class StartedActivities : Application.ActivityLifecycleCallbacks {
    private val count = AtomicInteger(0)

    val any get() = count.get() > 0

    fun start() {
        count.incrementAndGet()
    }

    fun stop() {
        count.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    override fun onActivityStarted(activity: Activity) = start()

    override fun onActivityStopped(activity: Activity) = stop()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
