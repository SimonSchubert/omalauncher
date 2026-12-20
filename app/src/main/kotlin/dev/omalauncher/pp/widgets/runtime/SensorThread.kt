package dev.omalauncher.pp.widgets.runtime

import android.os.Handler
import android.os.HandlerThread

object SensorThread {
    val handler: Handler by lazy { Handler(HandlerThread("widget-sensors").apply { start() }.looper) }
}
