package dev.omalauncher.linux

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.provider.Telephony
import android.telecom.TelecomManager
import dev.omalauncher.apps.AppLabels
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.Value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class WidgetSwitches(
    private val widgets: WidgetEngine,
) : PhoneSwitches {
    override val notificationAccess get() = widgets.media.granted

    override suspend fun modes() = widgets.modes.now()

    override suspend fun hasTorch() = withContext(Dispatchers.IO) { widgets.modes.hasTorch() }

    override suspend fun torch(arg: Value) = widgets.modes.torch(arg)

    override suspend fun dnd(arg: Value): Boolean =
        withContext(Dispatchers.Main) {
            widgets.modes.dnd(arg) {}.also { connected -> if (!connected) widgets.media.reconnect() }
        }

    override suspend fun volume() = withContext(Dispatchers.IO) { widgets.volume.value() }

    override suspend fun setVolume(
        arg: Value,
        stream: String,
    ) = withContext(Dispatchers.IO) { widgets.volume.control(arg, stream) }

    override suspend fun media() = widgets.media.now()

    override suspend fun mediaControl(
        word: String,
        value: Value?,
    ) = withContext(Dispatchers.Main) { widgets.media.control(word, value) }

    override suspend fun alarm() = withContext(Dispatchers.IO) { widgets.alarm.value() }
}

class WidgetPeople(
    private val context: Context,
    private val widgets: WidgetEngine,
) : PhonePeople {
    private val labels = AppLabels(context)

    override fun locked(): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true ||
            context.getSystemService(PowerManager::class.java)?.isInteractive == false

    override suspend fun texts(): Value? {
        widgets.sms.recheck()
        return withTimeoutOrNull(READ_MS) { widgets.sms.updates().first() }
    }

    override fun textSending() =
        when {
            !widgets.sms.sendable -> PhoneGrant.NotInThisLauncher
            widgets.sms.maySend() -> PhoneGrant.Granted
            else -> PhoneGrant.Refused
        }

    override fun textsApp() = app(Telephony.Sms.getDefaultSmsPackage(context))

    override suspend fun sendText(
        to: String,
        text: String,
    ) = widgets.sms.sendOnly(to, text)

    override fun writeText(
        to: String,
        text: String,
    ) = widgets.sms.compose(to, text)

    override suspend fun calls(): Value? = withTimeoutOrNull(READ_MS) { widgets.calls.updates().first() }

    override fun mayCall() = widgets.calls.mayCall()

    override fun phoneApp() = app(context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage)

    override fun call(number: String) = widgets.calls.place(number)

    override fun dial(number: String) = widgets.calls.dial(number)

    private fun app(pkg: String?) = pkg?.let { ScreenApp(it, labels[it]) }

    private companion object {
        const val READ_MS = 15_000L
    }
}
