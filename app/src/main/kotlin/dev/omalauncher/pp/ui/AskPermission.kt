package dev.omalauncher.pp.ui

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.widgets.runtime.WidgetPermissions

/** Made with its activity: Android needs a launcher registered before the activity starts. */
class AskPermission(
    activity: ComponentActivity,
    private val permission: String,
    orSettings: Boolean = false,
) {
    private var then: ((Boolean) -> Unit)? = null
    private val refusals = Refusals(activity, permission) { if (orSettings) appDetails(activity) else null }

    private val launcher =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val then = then
            this.then = null
            then?.invoke(granted)
            refusals.answered(granted)
        }

    fun ask(then: (Boolean) -> Unit) {
        this.then = then
        refusals.asking()
        launcher.launch(permission)
    }
}

class WidgetAsks(
    activity: ComponentActivity,
) {
    private val mic = AskPermission(activity, Manifest.permission.RECORD_AUDIO)

    // permission("location"), location("request") and permission("steps"), see WidgetPermissions, which opens the
    // settings itself once Android won't ask again.
    private val any = MicPermission(activity)
    private val calendar = AskPermission(activity, Manifest.permission.READ_CALENDAR, orSettings = true)
    private val activityRecognition = AskPermission(activity, Manifest.permission.ACTIVITY_RECOGNITION, orSettings = true)

    private val callLog = AskPermission(activity, Manifest.permission.READ_CALL_LOG, orSettings = true)
    private val contacts = AskPermission(activity, Manifest.permission.READ_CONTACTS, orSettings = true)
    private val calling = AskPermission(activity, Manifest.permission.CALL_PHONE)

    private val callLogWrite = AskPermission(activity, Manifest.permission.WRITE_CALL_LOG, orSettings = true)

    private val readSms = AskPermission(activity, Manifest.permission.READ_SMS, orSettings = true)
    private val sendSms = AskPermission(activity, Manifest.permission.SEND_SMS)

    // Asked for only from Android 12 on: before it, an install-time permission covers AirPods, which then never ask.
    @SuppressLint("InlinedApi")
    private val bluetooth = AskPermission(activity, Manifest.permission.BLUETOOTH_CONNECT, orSettings = true)

    fun resumed(runtime: Runtime) {
        runtime.dictation.askMic = mic::ask
        WidgetPermissions.ask = any::ask
        runtime.calendar.ask = calendar::ask
        runtime.calendar.recheck()
        runtime.steps.ask = activityRecognition::ask
        runtime.steps.recheck()
        runtime.widgets.airpods.ask = bluetooth::ask
        runtime.widgets.airpods.recheck()
        runtime.widgets.volume.ask = bluetooth::ask
        runtime.widgets.volume.recheck()
        runtime.widgets.calls.ask = ::askCalls
        runtime.widgets.calls.recheck()
        runtime.widgets.sms.ask = ::askSms
        runtime.widgets.sms.recheck()
    }

    private fun askSms(
        permission: String,
        then: (Boolean) -> Unit,
    ) = when (permission) {
        Manifest.permission.READ_SMS -> readSms.ask(then)
        Manifest.permission.SEND_SMS -> sendSms.ask(then)
        Manifest.permission.READ_CONTACTS -> contacts.ask(then)
        else -> then(false)
    }

    private fun askCalls(
        permission: String,
        then: (Boolean) -> Unit,
    ) = when (permission) {
        Manifest.permission.READ_CALL_LOG -> callLog.ask(then)
        Manifest.permission.READ_CONTACTS -> contacts.ask(then)
        Manifest.permission.CALL_PHONE -> calling.ask(then)
        Manifest.permission.WRITE_CALL_LOG -> callLogWrite.ask(then)
        else -> then(false)
    }

    fun paused(runtime: Runtime) {
        runtime.dictation.askMic = null
        WidgetPermissions.ask = null
        runtime.calendar.ask = null
        runtime.steps.ask = null
        runtime.widgets.airpods.ask = null
        runtime.widgets.volume.ask = null
        runtime.widgets.calls.ask = null
        runtime.widgets.sms.ask = null
    }
}
