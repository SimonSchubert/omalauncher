package dev.omalauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.linux.ScreenControl
import dev.omalauncher.system.EdgeGestures
import dev.omalauncher.system.ScreenAccess
import dev.omalauncher.system.ScreenApps
import dev.omalauncher.system.registerNotExported
import dev.omalauncher.ui.Overlay
import dev.omalauncher.ui.voice.AnswerCard
import dev.omalauncher.ui.voice.ApprovalCard
import dev.omalauncher.ui.voice.FloatingBubble
import dev.omalauncher.ui.voice.ScreenAskCard
import dev.omalauncher.voice.VoiceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScreenAgent : AccessibilityService() {
    private val host get() = (application as? App)?.runtime

    private val bubble by lazy { FloatingBubble(this) { host } }

    private val edgeGestures by lazy { EdgeGestures(this, ::performGlobalAction) }

    private val answer by lazy { Overlay(this, Gravity.BOTTOM, wide = true) }

    private var card: Overlay? = null

    private var cardFor: ScreenApps.Ask? = null

    private val access =
        ScreenAccess(
            this,
            object : ScreenAccess.Ours {
                override suspend fun aside() {
                    val moved = withContext(Dispatchers.Main) { host?.voiceAside() == true }
                    if (moved) delay(ASIDE_MS)
                }

                override fun hide(hidden: Boolean): Boolean {
                    val answered = answer.shown
                    if (answered) answer.visible(!hidden)
                    return answered
                }

                override fun letThrough(area: RectF) = bubble.letThrough(area)

                override fun touchable() = bubble.touchable()

                override fun touched() = bubble.touched

                override fun asking() = card != null || (answer.shown && host?.voice?.approvals?.isNotEmpty() == true)

                override fun linuxApps() = host?.linuxApps?.apps.orEmpty()

                override fun launch(app: LinuxApp) {
                    host?.launch(app)
                }
            },
        )

    private var screenEvents: BroadcastReceiver? = null

    private var overApp by mutableStateOf(false)

    private var awake by mutableStateOf(true)

    private val main = Handler(Looper.getMainLooper())

    private val scope = MainScope()

    private val noApp = Runnable { overApp = access.reader.showsApp() }

    private val lookAgain =
        Runnable {
            awake = !access.locked()
            if (access.reader.showsApp()) {
                main.removeCallbacks(noApp)
                overApp = true
            } else if (overApp) {
                main.postDelayed(noApp, NO_APP_MS)
            }
        }

    @MainThread
    override fun onServiceConnected() {
        connected = this
        lookAgain.run()
        syncEdgeGestures()
        screenEvents =
            registerNotExported(
                IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                },
            ) {
                val off = it.action == Intent.ACTION_SCREEN_OFF
                awake = !off && !access.locked()
                if (off) cardFor?.reply?.complete(ScreenApps.Reply.None)
            }
        val host = host ?: return
        val voice = host.voice
        scope.launch { snapshotFlow { bubbleWanted(host) }.collect { if (it) bubble.show() else bubble.hide() } }
        scope.launch { snapshotFlow { awake && overApp && !host.voiceInFront && (voice.approvals.isNotEmpty() || voice.unseen != null) }.collect { if (it) showAnswer(host) else answer.hide() } }
    }

    private fun showAnswer(host: Runtime) =
        answer.show {
            val waiting = host.voice.approvals.firstOrNull()
            if (waiting != null) {
                ApprovalCard(host.voice, waiting, host.voice.agent?.name.orEmpty())
                return@show
            }
            host.voice.unseen?.let { text ->
                AnswerCard(text, onOpen = {
                    host.voice.seen()
                    host.backToVoice()
                }, onClose = host.voice::seen)
            }
        }

    private fun bubbleWanted(host: Runtime): Boolean =
        awake && overApp && !host.voiceInFront && host.voice.homeBubble && host.voice.phase != VoiceSession.Phase.Off

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        access.changed()
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            main.removeCallbacks(lookAgain)
            main.postDelayed(lookAgain, LOOK_AGAIN_MS)
        }
    }

    override fun onInterrupt() = Unit

    @MainThread
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble.turned()
        edgeGestures.turned()
    }

    @MainThread
    override fun onUnbind(intent: Intent?): Boolean {
        host?.screenApps?.forget()
        gone()
        return super.onUnbind(intent)
    }

    @MainThread
    override fun onDestroy() {
        gone()
        super.onDestroy()
    }

    private fun gone() {
        screenEvents?.let { runCatching { unregisterReceiver(it) } }
        screenEvents = null
        scope.cancel()
        main.removeCallbacks(lookAgain)
        main.removeCallbacks(noApp)
        bubble.destroy()
        edgeGestures.destroy()
        answer.destroy()
        cardFor?.reply?.complete(ScreenApps.Reply.None)
        card?.destroy()
        card = null
        if (connected === this) connected = null
        edgeGesturesOn = false
    }

    @MainThread
    private fun syncEdgeGestures() {
        val wanted = EdgeGestures.enabled(this)
        if (wanted) edgeGestures.show() else edgeGestures.hide()
        edgeGesturesOn = wanted
    }

    @MainThread
    private fun show(ask: ScreenApps.Ask) {
        card?.destroy()
        cardFor = ask
        card = Overlay(this, Gravity.BOTTOM, wide = true, keepsScreenOn = true).also { it.show { ScreenAskCard(ask.app.label) { reply -> ask.reply.complete(reply) } } }
    }

    @MainThread
    private fun close(ask: ScreenApps.Ask) {
        if (cardFor !== ask) return
        cardFor = null
        card?.destroy()
        card = null
    }

    companion object {
        private var connected by mutableStateOf<ScreenAgent?>(null)

        @Volatile private var declaredHere: Boolean? = null

        val on: Boolean get() = connected != null

        var edgeGesturesOn by mutableStateOf(false)
            private set

        val control: ScreenControl? get() = connected?.access

        fun declared(context: Context): Boolean =
            declaredHere ?: runCatching { context.packageManager.getServiceInfo(ComponentName(context, ScreenAgent::class.java), 0) }.isSuccess.also { declaredHere = it }

        fun enabled(context: Context): Boolean =
            Settings.Secure
                .getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty()
                .split(':')
                .any { ComponentName.unflattenFromString(it) == ComponentName(context, ScreenAgent::class.java) }

        @MainThread
        internal fun ask(ask: ScreenApps.Ask): Boolean {
            val agent = connected ?: return false
            agent.show(ask)
            return true
        }

        @MainThread
        internal fun asked(ask: ScreenApps.Ask) {
            connected?.close(ask)
        }

        @MainThread
        fun lock(): Boolean = perform(GLOBAL_ACTION_LOCK_SCREEN)

        @MainThread
        fun splitScreen(onReady: (() -> Unit)? = null): Boolean {
            val agent = connected ?: return false
            if (Build.MANUFACTURER.equals("HONOR", ignoreCase = true)) {
                agent.splitOnHonor(onReady)
                return true
            }
            val ok = agent.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            if (ok && onReady != null) agent.main.postDelayed(onReady, SPLIT_SECOND_MS)
            return ok
        }

        @MainThread
        fun updateEdgeGestures() {
            connected?.syncEdgeGestures()
        }

        @MainThread
        internal fun perform(globalAction: Int): Boolean = connected?.performGlobalAction(globalAction) == true

        fun settings(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        private const val ASIDE_MS = 600L
        private const val LOOK_AGAIN_MS = 150L
        private const val NO_APP_MS = 700L
        private const val HANDLE_DP = 16.5f
        private const val SPLIT_BUTTON_DP = 32f
        private const val SPLIT_MENU_MS = 800L
        private const val SPLIT_SECOND_MS = 900L
    }

    @MainThread
    private fun splitOnHonor(onReady: (() -> Unit)?) {
        val metrics = resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        tapAt(cx, HANDLE_DP * metrics.density)
        main.postDelayed({
            tapAt(cx, SPLIT_BUTTON_DP * metrics.density)
            if (onReady != null) main.postDelayed(onReady, SPLIT_SECOND_MS)
        }, SPLIT_MENU_MS)
    }

    private fun tapAt(
        x: Float,
        y: Float,
    ) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }
}
