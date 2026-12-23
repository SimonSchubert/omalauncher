package dev.omalauncher.pp.widgets

import dev.omalauncher.pp.system.clipboardText
import dev.omalauncher.pp.system.copyText
import dev.omalauncher.pp.system.registerNotExported
import dev.omalauncher.pp.system.shareText
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.app.ActivityManager
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.Display
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.WorkerThread
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import dev.omalauncher.pp.AppTweakStore
import dev.omalauncher.pp.BuildConfig
import android.os.Process
import android.net.TrafficStats
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.widget.Toast
import dev.omalauncher.pp.MainActivity
import dev.omalauncher.pp.R
import dev.omalauncher.pp.system.postNotification
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.linux.Agent
import dev.omalauncher.pp.linux.LinuxState
import dev.omalauncher.pp.linux.agentInvocation
import dev.omalauncher.pp.linux.GuestShell
import dev.omalauncher.pp.linux.Proot
import dev.omalauncher.pp.linux.ShellPool
import dev.omalauncher.pp.linux.ShellResult
import dev.omalauncher.pp.widgets.runtime.SecretBox
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.resume
import kotlin.concurrent.thread
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.suspendCancellableCoroutine
import dev.omalauncher.pp.net.WebSocket
import dev.omalauncher.pp.net.LocalNetwork
import dev.omalauncher.pp.net.openHttp
import dev.omalauncher.pp.net.pin
import dev.omalauncher.pp.system.openUrl
import dev.omalauncher.pp.system.readUpTo
import dev.omalauncher.pp.widgets.lang.STORE_APP
import dev.omalauncher.pp.widgets.lang.sha256Hex
import dev.omalauncher.pp.upgrade.writeAtomically
import dev.omalauncher.pp.widgets.lang.Builtins
import dev.omalauncher.pp.widgets.lang.KeyNames
import dev.omalauncher.pp.widgets.lang.MAX_TEXT
import dev.omalauncher.pp.widgets.lang.Lst
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Pins
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.IntentSpec
import dev.omalauncher.pp.widgets.lang.WidgetError
import dev.omalauncher.pp.widgets.lang.bool
import dev.omalauncher.pp.apps.androidAppKey
import dev.omalauncher.pp.apps.launchFlags
import dev.omalauncher.pp.apps.OfferedShortcut
import dev.omalauncher.pp.apps.toneOfIconAt32px
import dev.omalauncher.pp.apps.AppHandlers
import dev.omalauncher.pp.apps.ShortcutMenu
import dev.omalauncher.pp.apps.initials
import dev.omalauncher.pp.apps.AppHit
import dev.omalauncher.pp.widgets.render.EmbeddedBrowser
import dev.omalauncher.pp.apps.act
import dev.omalauncher.pp.apps.actionWords
import dev.omalauncher.pp.apps.linuxHits
import dev.omalauncher.pp.apps.kind
import dev.omalauncher.pp.apps.profileKind
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.SettingsPage
import dev.omalauncher.pp.apps.allApps
import dev.omalauncher.pp.apps.appIconOf
import dev.omalauncher.pp.apps.open
import dev.omalauncher.pp.apps.recentApps
import dev.omalauncher.pp.widgets.runtime.battery
import dev.omalauncher.pp.widgets.runtime.AirPods
import dev.omalauncher.pp.apps.profileWord
import dev.omalauncher.pp.theme.drawerLabels
import dev.omalauncher.pp.theme.iconScale
import dev.omalauncher.pp.focus.act
import dev.omalauncher.pp.focus.focusValue
import dev.omalauncher.pp.focus.usageUpdates
import dev.omalauncher.pp.focus.usageValue
import dev.omalauncher.pp.widgets.runtime.Acceleration
import dev.omalauncher.pp.widgets.runtime.Alarm
import dev.omalauncher.pp.widgets.runtime.AppIntents
import dev.omalauncher.pp.widgets.runtime.Location
import dev.omalauncher.pp.widgets.runtime.Compass
import dev.omalauncher.pp.widgets.runtime.Media
import dev.omalauncher.pp.widgets.runtime.Modes
import dev.omalauncher.pp.widgets.runtime.Notifications
import dev.omalauncher.pp.widgets.runtime.PhoneCalls
import dev.omalauncher.pp.widgets.runtime.PhoneSms
import dev.omalauncher.pp.widgets.runtime.PickedImages
import dev.omalauncher.pp.widgets.runtime.import
import dev.omalauncher.pp.PickActivity
import dev.omalauncher.pp.graphics.PixelIcons
import dev.omalauncher.pp.widgets.runtime.Services
import dev.omalauncher.pp.widgets.runtime.Sim
import dev.omalauncher.pp.widgets.runtime.SshSource
import dev.omalauncher.pp.widgets.runtime.Steps
import dev.omalauncher.pp.widgets.runtime.Streams
import dev.omalauncher.pp.widgets.runtime.Surroundings
import dev.omalauncher.pp.widgets.runtime.SystemPanels
import dev.omalauncher.pp.widgets.runtime.Volume
import dev.omalauncher.pp.widgets.runtime.WidgetPermissions
import dev.omalauncher.pp.widgets.runtime.watchFile
import dev.omalauncher.pp.widgets.runtime.Motion
import dev.omalauncher.pp.widgets.lang.Col
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs
import kotlin.math.roundToInt
import dev.omalauncher.pp.widgets.lang.textOrNull

private const val MAX_HTTP_BYTES = 1 shl 20

private const val MAX_WEBSOCKETS = 8

internal const val HTTP_TOO_BIG = "the response is over 1 MB, more than a widget reads"

private const val MAX_REDIRECTS = 5

private val REDIRECTS = setOf(301, 302, 303, 307, 308)

private const val DRAWER_EVERY_MS = 200L

private const val STRIP_APPS = 20

private const val MAX_OFFERED = 64

private const val MAX_FILE_BYTES = 8 shl 20
private const val FILE_FRESH_MS = 24 * 3600_000L
private const val FILE_RETRY_MS = 60_000L
private const val FILE_CACHE_BYTES = 64L shl 20
private const val NOTIFY_CHANNEL = "widgets"

class WidgetServices(
    private val context: Context,
    private val proot: Proot,
    private val runtime: Runtime,
    private val scope: CoroutineScope,
) : Services {
    val shells = ShellPool(proot, 3)

    private val actionShell = GuestShell(proot)
    private val streams = Streams(proot, scope)

    val media = Media(context)
    private val notifications = Notifications(context, media, ::profileKind)
    val volume = Volume(context)
    private val alarm = Alarm(context)
    private val modes = Modes(context)
    private val sim = Sim(context)
    private val motion = Motion(context)
    private val acceleration = Acceleration(context)
    val surroundings = Surroundings(context)
    private val compass = Compass(context)
    val airpods = AirPods(context, scope)
    val calls = PhoneCalls(context, media)
    val sms = PhoneSms(context)
    private val panels = SystemPanels(context)
    private val location = Location(context)
    private val steps = Steps(context)
    /** Lazy: the runtime makes its widget engine before its SSH server, so runtime.ssh is still null while this is built. */
    private val sshSource by lazy { SshSource(context, runtime.ssh) }

    var launcherAction: ((String) -> Unit)? = null

    internal var appHandlers: AppHandlers? = null

    /** View haptics follow the user's touch feedback setting and need no permission. */
    var view: View? = null

    private val recent = HashMap<String, Pair<Long, Deferred<ShellResult>>>()

    override suspend fun cmd(
        command: String,
        timeoutSeconds: Int,
    ): ShellResult {
        val now = SystemClock.elapsedRealtime()
        val job =
            synchronized(recent) {
                if (recent.size > 64) recent.entries.removeAll { now - it.value.first > 1000 }
                recent[command]?.takeIf { now - it.first < 1000 }?.second
                    ?: scope.async(Dispatchers.IO) { shells.run(command, timeoutSeconds) }.also { recent[command] = now to it }
            }
        return job.await()
    }

    override suspend fun stream(
        command: String,
        onLine: suspend (String) -> Unit,
    ) = streams.collect(command, onLine)

    override suspend fun android(name: String): Value =
        when (name) {
            "battery" -> withContext(Dispatchers.IO) { battery(context) }
            "power" -> withContext(Dispatchers.IO) { power() }
            "device" -> device()
            "system" -> system()
            "network" -> withContext(Dispatchers.IO) { network() }
            "media" -> media.value()
            "notifications" -> notifications.value()
            "volume" -> volume.value()
            "alarm" -> alarm.value()
            "modes" -> modes.value()
            "sim" -> sim.value()
            "airpods" -> airpods.value()
            "apps" -> apps()
            "agents" -> agents()
            "recent" -> recent()
            "drawer" -> drawer()
            "strip" -> strip()
            "modifiers" -> modifiers()
            "location" -> location.value()
            "steps" -> steps.value()
            "usage" -> runtime.focus.usageValue()
            "focus" -> runtime.focus.focusValue()
            "ssh" -> sshSource.value()
            else -> throw WidgetError("unknown android source $name")
        }

    private val shared = HashMap<String, Flow<Value>?>()

    override fun androidUpdates(name: String): Flow<Value>? =
        shared.getOrPut(name) { updatesOf(name)?.shareIn(scope, SharingStarted.WhileSubscribed(0, 0), replay = 1) }

    private fun updatesOf(name: String): Flow<Value>? =
        when (name) {
            "media" -> media.updates()
            "notifications" -> notifications.updates()
            "volume" -> volume.updates()
            "alarm" -> alarm.updates()
            "modes" -> modes.updates()
            "sim" -> sim.updates()
            "motion" -> motion.updates()
            "location" -> location.updates()
            "steps" -> steps.updates()
            "acceleration" -> acceleration.updates()
            "environment" -> surroundings.updates()
            "compass" -> compass.updates()
            "calendar" -> runtime.calendar.updates()
            "calls" -> calls.updates()
            "sms" -> sms.updates()
            "airpods" -> airpods.updates()
            "apps" -> snapshotFlow { apps() }.flowOn(Dispatchers.Default)
            "agents" -> snapshotFlow { agents() }
            "recent" -> snapshotFlow { recent() }
            "strip" -> snapshotFlow { strip() }.flowOn(Dispatchers.Default)
            "modifiers" -> snapshotFlow { modifiers() }
            "usage" -> runtime.focus.usageUpdates()
            "focus" -> snapshotFlow { runtime.focus.focusValue() }
            "ssh" -> sshSource.updates()
            "drawer" -> runtime.bootstrap.state.map(::linuxWord).distinctUntilChanged().flatMapLatest { snapshotFlow { drawer() } }
                .conflate()
                .transform {
                    emit(it)
                    delay(DRAWER_EVERY_MS)
                }
                .flowOn(Dispatchers.Default)
                // What the bar finds besides apps, ranked against them as the bar's text changes.
                .let { apps -> combine(apps, runtime.search.found(), runtime.search::into) }
            "battery" ->
                callbackFlow {
                    // The broadcast is sticky: registering delivers the current state at once.
                    val receiver = context.registerNotExported(IntentFilter(Intent.ACTION_BATTERY_CHANGED)) { trySend(battery(it)) }
                    awaitClose { context.unregisterReceiver(receiver) }
                }.distinctUntilChanged()
            else -> null
        }

    override fun androidImage(src: String) = media.art(src)

    private val intents = AppIntents(context)

    override fun intent(
        spec: IntentSpec,
        failed: (String) -> Unit,
    ) {
        intents.send(spec)?.let(failed)
    }

    /** One receiver per set of actions, however many widgets hear it. */
    private val heard = HashMap<List<String>, Flow<Value>>()

    override fun broadcasts(actions: List<String>): Flow<Value> = heard.getOrPut(actions) { intents.broadcasts(actions).shareIn(scope, SharingStarted.WhileSubscribed(0, 0)) }

    override fun speechUpdates(owner: Any) = runtime.dictation.updates(owner)

    override fun speech(
        owner: Any,
        word: String,
    ) = runtime.dictation.act(owner, word)

    override fun heard(owner: Any) = runtime.dictation.heard(owner)

    private fun profileKind(user: UserHandle): String? =
        if (user == Process.myUserHandle()) null else profileKind(context.getSystemService(UserManager::class.java).getSerialNumberForUser(user))

    private fun profileKind(profile: Long?): String? {
        val apps = runtime.androidApps
        return profile?.let { profileWord(it, apps.cloned(it), apps.isPrivate(it)) }
    }

    private val appsByPackage by derivedStateOf { runtime.androidApps.apps.groupBy { it.component.packageName } }

    override fun appIcon(pkg: String): ImageBitmap? {
        val apps = runtime.androidApps
        val copies = appsByPackage[pkg.substringBefore('@')] ?: return null
        val app =
            when (pkg.substringAfter('@', "")) {
                "work" -> copies.firstOrNull { it.work }
                "clone" -> copies.firstOrNull { it.clone }
                "private" -> copies.firstOrNull { it.privateSpace }
                "" -> copies.firstOrNull { it.profile == null } ?: copies.firstOrNull { !it.privateSpace }
                else -> null
            } ?: return null
        val key = androidAppKey(app.component, app.profile)
        return if (LauncherStyle.monochromeIcons) apps.masks[key] else apps.icons[key]
    }

    override fun launcherIcon(key: String) =
        offered[key]?.let { (_, s) -> if (LauncherStyle.monochromeIcons) s.mask else s.icon } ?: appIconOf(runtime, key, LauncherStyle.monochromeIcons)

    override fun pixelIcon(name: String) = PixelIcons.named(context, name)

    override fun launcherMask(key: String) = offered[key]?.let { (_, s) -> s.mask } ?: appIconOf(runtime, key, mono = true)

    private val offered = ConcurrentHashMap<String, Pair<ShortcutMenu, OfferedShortcut>>()
    private var offeredCount = 0

    override fun shortcuts(
        key: String,
        done: (Value) -> Unit,
    ) {
        val app = (hitOf(key) as? AppHit.Android)?.app
        val menu = app?.let { appHandlers?.shortcuts?.invoke(it) } ?: return done(Lst(emptyList()))
        scope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { menu.load() }.getOrDefault(emptyList()) }
            if (offered.size > MAX_OFFERED) offered.clear()
            done(
                Lst(
                    list.map { s ->
                        val k = "x:" + offeredCount++
                        offered[k] = menu to s
                        Obj(mapOf("key" to Str(k), "name" to Str(s.label), "icon" to Str("icon:$k")))
                    },
                ),
            )
        }
    }

    override fun terminal(
        command: String?,
        fontSize: Double?,
    ) = runtime.terminals.create(command, fontSize)

    override fun browser(
        url: String?,
        js: Boolean,
        zoom: Double,
    ) = EmbeddedBrowser(runtime.terminals, url, js, zoom)

    // Resolved again for every read, so a folder swapped for a link out of Linux isn't followed.
    override fun fileUpdates(path: String) = watchFile { guestFile(path) }

    override fun guestFile(path: String): File? {
        val p = if (path.startsWith("~/")) Proot.GUEST_HOME + "/" + path.removePrefix("~/") else path
        return proot.guestFile(p)
    }

    /** The guest can't identify the phone: it has no DMI tables, and /system isn't mounted. */
    private fun device(): Value =
        Obj(
            mapOf(
                "model" to Str(Build.MODEL),
                "maker" to Str(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }),
                "android" to Str(Build.VERSION.RELEASE),
                "sdk" to Num(Build.VERSION.SDK_INT.toDouble()),
                "soc" to Str(if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.takeUnless { it == Build.UNKNOWN }.orEmpty() else ""),
            ),
        )

    /** Some phones don't let apps read the cores' max clock. */
    private val maxFreq by lazy {
        (0 until java.lang.Runtime.getRuntime().availableProcessors()).mapNotNull { i ->
            runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        }.maxOrNull()
    }

    /** Android counts the bytes for every app, with no permission needed; a phone that doesn't keep a counter answers -1. */
    @WorkerThread
    private fun network(): Value {
        fun bytes(v: Long) = if (v == TrafficStats.UNSUPPORTED.toLong()) Null else Num(v.toDouble())
        return Obj(
            mapOf(
                "rx" to bytes(TrafficStats.getTotalRxBytes()),
                "tx" to bytes(TrafficStats.getTotalTxBytes()),
                "mobileRx" to bytes(TrafficStats.getMobileRxBytes()),
                "mobileTx" to bytes(TrafficStats.getMobileTxBytes()),
                "uptime" to Num(SystemClock.elapsedRealtime() / 1000.0),
            ),
        )
    }

    private suspend fun system(): Value {
        val hardware = withContext(Dispatchers.IO) { hardware() }
        return Obj(
            hardware +
                mapOf(
                    "theme" to (runtime.themes.current?.title?.let(::Str) ?: Null),
                    "apps" to Num(runtime.androidApps.apps.count { !it.privateSpace }.toDouble()),
                ),
        )
    }

    @WorkerThread
    private fun hardware(): Map<String, Value> {
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val data = StatFs(Environment.getDataDirectory().path)
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val mode = display?.mode
        fun num(v: Long) = Num(v.toDouble())
        return mapOf(
            "kernel" to Str(System.getProperty("os.version").orEmpty()),
            "uptime" to num(SystemClock.elapsedRealtime() / 1000),
            "memory" to Obj(mapOf("total" to num(memory.totalMem), "used" to num(memory.totalMem - memory.availMem), "available" to num(memory.availMem))),
            "storage" to Obj(mapOf("total" to num(data.totalBytes), "used" to num(data.totalBytes - data.availableBytes), "free" to num(data.availableBytes))),
            "cpu" to
                Obj(
                    mapOf(
                        "soc" to Str(if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.takeUnless { it == Build.UNKNOWN }.orEmpty() else ""),
                        "maker" to Str(if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER.takeUnless { it == Build.UNKNOWN }.orEmpty() else ""),
                        "hardware" to Str(Build.HARDWARE),
                        "cores" to num(java.lang.Runtime.getRuntime().availableProcessors().toLong()),
                        "abi" to Str(Build.SUPPORTED_ABIS.firstOrNull().orEmpty()),
                        "maxMhz" to (maxFreq?.let { num(it / 1000) } ?: Null),
                    ),
                ),
            "display" to
                Obj(
                    mapOf(
                        "width" to (mode?.let { num(it.physicalWidth.toLong()) } ?: Null),
                        "height" to (mode?.let { num(it.physicalHeight.toLong()) } ?: Null),
                        "hz" to (mode?.let { Num(Math.round(it.refreshRate).toDouble()) } ?: Null),
                        "dpi" to num(context.resources.displayMetrics.densityDpi.toLong()),
                    ),
                ),
            "build" to Str(Build.DISPLAY),
            "codename" to Str(Build.DEVICE),
            "patch" to Str(Build.VERSION.SECURITY_PATCH),
            "locale" to Str(java.util.Locale.getDefault().toLanguageTag()),
            "timezone" to Str(java.util.TimeZone.getDefault().id),
            "launcher" to Str(BuildConfig.VERSION_NAME),
        )
    }

    private fun apps(): Value =
        Lst(
            runtime.androidApps.apps.asSequence().filter { !it.privateSpace }.map { AppHit.Android(it) }.filterNot { it.hidden }.take(Builtins.MAX_LIST).map { hit ->
                val app = hit.app
                val kind = profileKind(app.profile)
                val usage = hit.key
                Obj(
                    mapOf(
                        "key" to Str(app.key),
                        "name" to Str(hit.label),
                        "package" to Str(app.component.packageName),
                        "component" to Str(app.component.flattenToShortString()),
                        "profile" to (kind?.let(::Str) ?: Null),
                        "system" to bool(app.system),
                        "icon" to Str("app:${app.component.packageName}${kind?.let { "@$it" } ?: ""}"),
                        "score" to Num(Math.round(runtime.usage.score(usage) * 10.0) / 10.0),
                        "last" to (runtime.usage.last(usage)?.let { Num((it / 1000).toDouble()) } ?: Null),
                    ),
                )
            }.toList(),
        )

    private fun agents(): Value {
        fun agent(a: Agent): Value {
            // The drawer entry AgentStore.managed() writes for it.
            val key = "l:agent-${a.bin}"
            return Obj(
                mapOf(
                    "bin" to Str(a.bin),
                    "name" to Str(a.name),
                    "description" to Str(context.getString(a.description)),
                    "command" to Str(a.command),
                    "key" to Str(key),
                    "icon" to Str("icon:$key"),
                ),
            )
        }
        val store = runtime.agents
        return Obj(
            mapOf(
                "default" to (store.default?.let(::agent) ?: Null),
                "installed" to Lst(store.installed.map(::agent)),
                // Their sessions in terminals, as their hooks report them (AgentStatus).
                "sessions" to runtime.agentStatus.value(),
            ),
        )
    }

    private fun recent(): Value =
        Lst(
            recentApps(runtime, Builtins.MAX_LIST).map { hit ->
                Obj(
                    mapOf(
                        "key" to Str(hit.key),
                        "kind" to Str(hit.kind),
                        "name" to Str(hit.label),
                        "icon" to Str("icon:" + hit.key),
                        "score" to Num(Math.round(runtime.usage.score(hit.key) * 10.0) / 10.0),
                        "last" to (runtime.usage.last(hit.key)?.let { Num((it / 1000).toDouble()) } ?: Null),
                    ),
                )
            },
        )

    /** The package manager took long enough per app for [voice] to freeze home: it's asked once for the whole list. */
    private fun appValue(
        hit: AppHit,
        voice: Boolean,
    ): Value {
        val dot = hit.hasDot
        val tone = appIconOf(runtime, hit.key, false)?.let(::toneOfIconAt32px)
        return Obj(
            mapOf(
                "key" to Str(hit.key),
                "kind" to Str(hit.kind),
                "name" to Str(hit.label),
                "own" to Str(hit.own),
                "label" to Str(if (dot) context.getString(R.string.home_app_has_notifications, hit.spoken) else hit.spoken),
                "dot" to bool(dot),
                "icon" to Str("icon:" + hit.key),
                "mask" to Str("mask:" + hit.key),
                "profile" to (hit.profileKind?.let(::Str) ?: Null),
                "alias" to (hit.alias?.let(::Str) ?: Null),
                "paused" to bool(hit.paused(runtime)),
                "hasIcon" to bool(appIconOf(runtime, hit.key, LauncherStyle.monochromeIcons) != null),
                "initials" to Str(initials(hit.label)),
                "actions" to Lst(hit.actionWords(voice = voice).map(::Str)),
                "score" to Num(Math.round(runtime.usage.score(hit.key) * 10.0) / 10.0),
                "last" to (runtime.usage.last(hit.key)?.let { Num((it / 1000).toDouble()) } ?: Null),
                "color" to (tone?.let { Col(null, it.argb) } ?: Null),
                "hue" to (tone?.hue?.let(::Num) ?: Null),
                "light" to (tone?.let { Num(Math.round(it.light * 100) / 100.0) } ?: Null),
            ),
        )
    }

    private fun strip(): Value {
        val apps = if (runtime.appsListed) recentApps(runtime, STRIP_APPS) else emptyList()
        val voice = runtime.voice.canTalk
        return Obj(
            mapOf(
                "apps" to Lst(apps.map { appValue(it, voice) }),
                "vertical" to bool(runtime.widgets.stripVertical),
                "monochrome" to bool(LauncherStyle.monochromeIcons),
                "bare" to bool(LauncherStyle.bareAppIcons),
                "border" to Col(null, LauncherStyle.tileBorder.toArgb()),
            ),
        )
    }

    private fun drawer(): Value {
        val apps = runtime.androidApps
        val personal = { p: Long? -> p == null || apps.cloned(p) }
        val hits =
            runtime.widgets.apps().sortedBy { it.name.lowercase() }.map { AppHit.Owl(it) } + linuxHits(runtime) +
                apps.shortcuts.filter { personal(it.profile) }.map { AppHit.Shortcut(it) } + apps.apps.filter { personal(it.profile) }.map { AppHit.Android(it, runtime.appWidgets.offers(it)) } +
                apps.shortcuts.filter { it.work }.map { AppHit.Shortcut(it) } + apps.apps.filter { it.work }.map { AppHit.Android(it, runtime.appWidgets.offers(it)) } +
                apps.shortcuts.filter { it.privateSpace }.map { AppHit.Shortcut(it) } + apps.apps.filter { it.privateSpace }.map { AppHit.Android(it, runtime.appWidgets.offers(it)) }
        // Focus mode hides the apps the profile on leaves out, from the drawer and its search alike, hidden ones too.
        val focus = runtime.focus.active?.profile
        val (hidden, shown) = hits.filter { runtime.focus.allows(it, focus) }.partition { it.hidden }
        val voice = runtime.voice.canTalk
        val work = if (apps.workProfiles.isEmpty()) Null else Obj(mapOf("paused" to bool(apps.workProfiles.any { apps.paused(it) })))
        val space = apps.privateSpace?.let { Obj(mapOf("locked" to bool(it.locked), "hidden" to bool(it.hidden), "settings" to bool(apps.privateSettings))) } ?: Null
        return Obj(
            mapOf(
                "apps" to Lst(shown.take(Builtins.MAX_LIST).map { appValue(it, voice) }),
                "hidden" to Lst(hidden.take(Builtins.MAX_LIST).map { appValue(it, voice) }),
                "findHidden" to bool(AppTweakStore.current.findHidden),
                "linux" to Str(linuxWord(runtime.bootstrap.state.value)),
                "monochrome" to bool(LauncherStyle.monochromeIcons),
                "work" to work,
                "private" to space,
                "updates" to Num((runtime.updates.pending?.count ?: 0).toDouble()),
                "labels" to bool(LauncherStyle.drawerLabels),
                "iconSize" to Num(LauncherStyle.iconScale.toDouble()),
            ),
        )
    }

    /** Android sends no broadcast when the battery's current changes, and phones disagree on its units and sign. */
    @WorkerThread
    private fun power(): Value {
        val manager = context.getSystemService(BatteryManager::class.java)
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val onBattery = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) == 0
        // Integer.MIN_VALUE where the phone doesn't say.
        fun property(id: Int) = manager?.getIntProperty(id)?.takeIf { it != Int.MIN_VALUE }
        // Most phones report µA and µAh, some (OnePlus) mA and mAh: with the screen on a phone draws over 20 mA, and a
        // battery holds more than 20 mAh until it's all but empty, so a smaller number is already in milli.
        fun milli(v: Int) = if (abs(v) < 20_000) v.toDouble() else v / 1000.0
        // Into the battery is positive. Some phones say it the other way round, which the direction it must flow shows.
        fun current(id: Int) =
            property(id)?.let(::milli)?.let { if ((charging && it < 0) || (onBattery && it > 0)) -it else it }?.roundToInt()
        val now = current(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }?.let { it / 1000.0 }
        // Hidden extras most phones fill in while plugged in, in µA and µV, and 0 otherwise.
        fun charger(name: String) = intent?.getIntExtra(name, 0)?.takeIf { it > 0 && !onBattery }
        val chargeTime = manager?.computeChargeTimeRemaining()?.takeIf { it >= 0 }
        fun num(v: Number?) = v?.let { Num(it.toDouble()) } ?: Null
        return Obj(
            mapOf(
                "current" to num(now),
                "currentAvg" to num(current(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)),
                "watts" to num(if (now != null && voltage != null) Math.round(now * voltage / 10.0) / 100.0 else null),
                "charge" to num(property(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it > 0 }?.let(::milli)?.roundToInt()),
                "chargeTime" to num(chargeTime?.let { it / 1000 }),
                "maxCurrent" to num(charger("max_charging_current")?.let { (it / 1000.0).roundToInt() }),
                "maxVoltage" to num(charger("max_charging_voltage")?.let { Math.round(it / 100_000.0) / 10.0 }),
            ),
        )
    }

    private fun modifiers(): Value = Obj(runtime.keyboard.latches.mapValues { (_, m) -> Str(m.latch.name.lowercase()) })

    override fun act(
        name: String,
        args: List<Value>,
        done: () -> Unit,
    ) {
        if (args.firstOrNull() == Null) return
        val arg = args.firstOrNull()?.toString().orEmpty()
        if (name == "run") return run(arg) { done() }
        when (name) {
            "pressKey" -> return KeyNames.combo(arg)?.let { runtime.keyboard.flush(); runtime.keyboard.press(it) } ?: Unit
            "typeText" -> return runtime.keyboard.run { flush(); type(arg) }
            "latch" -> return runtime.keyboard.latch(arg, args.getOrNull(1).textOrNull())
            "pickImages" -> return runtime.keyboard.pickImages()
            "location" -> return WidgetPermissions.request(context, "location")
            "steps" -> return WidgetPermissions.request(context, "steps")
            "calendar" ->
                return when {
                    arg == "request" -> runtime.calendar.request()
                    args.getOrNull(1) == Null -> Unit
                    else -> runtime.calendar.open(args.getOrNull(1))
                }
            "calls" -> {
                if (args.getOrNull(1) == Null) return
                return when (arg) {
                    "request" -> calls.request()
                    "call" -> calls.call(args.getOrNull(1))
                    "open" -> calls.open(args.getOrNull(1))
                    "contact" -> calls.contact(args.getOrNull(1))
                    "delete" -> calls.delete(args.getOrNull(1))
                    "undo" -> calls.undo()
                    else -> Unit
                }
            }
            "sms" -> {
                if (args.getOrNull(1) == Null) return
                return when (arg) {
                    "request" -> sms.request()
                    "send" -> sms.send(args.getOrNull(1), args.getOrNull(2))
                    "open" -> sms.open(args.getOrNull(1))
                    else -> Unit
                }
            }
        }
        when (name) {
            "terminal" -> runtime.terminal("$arg; exec bash", args.getOrNull(1)?.toString() ?: arg.substringBefore(' '))
            "app" -> runtime.launchApp(arg)
            "url" -> if (!context.openUrl(arg)) Toast.makeText(context, context.getString(R.string.widgets_no_app_opens, arg), Toast.LENGTH_SHORT).show()
            "launcher" -> launcherAction?.invoke(arg)
            "media" -> media.control(arg, args.getOrNull(1))
            "volume" -> volume.control(args[0], args.getOrNull(1).textOrNull())
            "notification" -> notifications.control(arg, args.getOrNull(1).textOrNull(), args.getOrNull(2))
            "settings" -> panels.open(arg, media.playingPackage())
            "androidApp" -> openAndroidApp(arg)
            "copy" -> copy(arg)
            "notify" -> notify(arg, args.getOrNull(1).textOrNull())
            "torch" -> modes.torch(args[0])
            "airpods" -> airpods.control(arg, args.getOrNull(1))
            // Notification access lets the launcher switch it; without it, the setting that grants it. Granted but not
            // bound yet: Android's own DND setting this time, while the listener binds again for the next tap.
            "dnd" ->
                when {
                    !media.granted -> media.openAccessSettings()
                    !modes.dnd(args[0]) { panels.open("dnd") } -> {
                        media.reconnect()
                        panels.open("dnd")
                    }
                }
            "share" -> share(arg)
            // Android's own touch feedback effects, so the user's setting still decides.
            "haptic" ->
                view?.performHapticFeedback(
                    when (args.firstOrNull().textOrNull()) {
                        "light" -> HapticFeedbackConstants.CLOCK_TICK
                        "strong" -> HapticFeedbackConstants.LONG_PRESS
                        else -> HapticFeedbackConstants.VIRTUAL_KEY
                    },
                )
            "open" -> openApp(arg)
            "ask" -> ask(arg, args.getOrNull(1).textOrNull())
            "appAction" -> args.getOrNull(1).textOrNull()?.let { appAction(arg, it) }
            "workApps" -> workApps(arg)
            "privateSpace" -> privateSpace(arg)
            "permission" -> WidgetPermissions.request(context, arg)
            "focus" -> runtime.focus.act(arg, args.getOrNull(1))
            // The server settings › linux › ssh switches; turning it on without Linux up opens settings › linux.
            "ssh" -> sshSource.act(arg) { launcherAction?.invoke("linux") ?: runtime.openSettings(SettingsPage.Linux) }
        }
        scope.launch {
            delay(500)
            done()
        }
    }

    override fun run(
        command: String,
        done: (ShellResult?) -> Unit,
    ) {
        // Never retried: a shell dying mid-command must not run a side effect twice.
        scope.launch { done(runCatching { actionShell.run(command, 30, retry = false) }.getOrNull()) }
    }

    override suspend fun http(
        url: String,
        headers: Map<String, String>,
        timeoutSeconds: Int,
        body: ByteArray?,
        method: String,
        pin: String?,
    ): ShellResult =
        withContext(Dispatchers.IO) {
            if (!url.startsWith("https://") && !url.startsWith("http://")) return@withContext ShellResult("", "not an http(s) URL: $url", -1)
            val pinned =
                pin?.let {
                    if (!url.startsWith("https://")) return@withContext ShellResult("", "pin: needs an https:// URL: $url", -1)
                    Pins.normalize(it) ?: return@withContext ShellResult("", "pin: isn't a SHA-256 (64 hex digits): $it", -1)
                }
            try {
                var target = URL(url)
                var sendMethod = if (body != null) method else "GET"
                var sendBody = body
                // Followed here rather than by HttpURLConnection, which would take the widget's headers (an API key, a
                // secret) along to whatever server a redirect names: they go only to the server the widget wrote out.
                repeat(MAX_REDIRECTS + 1) {
                    val connection = openHttp(target.toString(), timeoutSeconds * 1000, timeoutSeconds * 1000)
                    try {
                        connection.instanceFollowRedirects = false
                        if (pinned != null) (connection as HttpsURLConnection).pin(pinned)
                        connection.setRequestProperty("User-Agent", "omalauncher-widgets")
                        if (origin(target) == origin(URL(url))) headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                        connection.requestMethod = sendMethod
                        // A DELETE usually has no body, and some servers refuse one.
                        if (sendBody != null && (sendMethod != "DELETE" || sendBody.isNotEmpty())) {
                            connection.doOutput = true
                            connection.setFixedLengthStreamingMode(sendBody.size)
                            connection.outputStream.use { it.write(sendBody) }
                        }
                        val code = connection.responseCode
                        val location = connection.getHeaderField("Location")
                        if (code in REDIRECTS && location != null) {
                            // The pin is for this one server; wherever else it points isn't known to be it.
                            if (pinned != null) return@withContext ShellResult("", "a pinned request was redirected (to $location), not followed", -1)
                            val next = redirect(code, target, URL(target, location), sendMethod, sendBody)
                            target = next.url
                            sendMethod = next.method
                            sendBody = next.body
                            return@repeat
                        }
                        val stream = if (code >= 400) connection.errorStream else connection.inputStream
                        val bytes = stream?.use { it.readUpTo(MAX_HTTP_BYTES + 1) } ?: ByteArray(0)
                        if (bytes.size > MAX_HTTP_BYTES) return@withContext ShellResult("", HTTP_TOO_BIG, -1)
                        val text = String(bytes, Charsets.UTF_8)
                        return@withContext if (code in 200..299) ShellResult(text.trimEnd(), "", code) else ShellResult(text.trimEnd(), connection.responseMessage.orEmpty(), code)
                    } finally {
                        connection.disconnect()
                    }
                }
                ShellResult("", "too many redirects", -1)
            } catch (e: IOException) {
                ShellResult("", listOfNotNull(e.message ?: e.toString(), LocalNetwork.hint(context, url)).joinToString("; "), -1)
            } catch (e: IllegalArgumentException) {
                // A header Android won't send: an empty name, a line break or a control character in one.
                ShellResult("", "a header can't be sent: ${e.message ?: e}", -1)
            }
        }


    override suspend fun webSocket(
        url: String,
        headers: Map<String, String>,
        pin: String?,
        opened: ((String) -> Boolean) -> Unit,
        onText: (String) -> Unit,
        onBinary: () -> Unit,
    ) {
        val pinned = pin?.let { Pins.normalize(it) ?: throw IOException("pin: isn't a SHA-256 (64 hex digits): $it") }
        if (webSockets.incrementAndGet() > MAX_WEBSOCKETS) {
            webSockets.decrementAndGet()
            throw IOException("over $MAX_WEBSOCKETS WebSockets are open at once on the pages around this one")
        }
        try {
            connectWebSocket(url, headers, pinned, opened, onText, onBinary)
        } catch (e: IOException) {
            throw withContext(Dispatchers.IO) { LocalNetwork.hint(context, url) }?.let { IOException("${e.message}; $it", e) } ?: e
        } finally {
            webSockets.decrementAndGet()
        }
    }

    private val webSockets = AtomicInteger()

    private suspend fun connectWebSocket(
        url: String,
        headers: Map<String, String>,
        pinned: String?,
        opened: ((String) -> Boolean) -> Unit,
        onText: (String) -> Unit,
        onBinary: () -> Unit,
    ) {
        val socket = AtomicReference<WebSocket?>()
        val gone = AtomicBoolean()
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                gone.set(true)
                socket.get()?.close(1001)
            }
            thread(name = "owl-ws", isDaemon = true) {
                try {
                    val ws = WebSocket.connect(url, headers, pinned)
                    socket.set(ws)
                    if (gone.get()) return@thread ws.cancel()
                    // Handlers send on the main thread; WebSocket writes on a thread of its own.
                    opened(ws::send)
                    val closed = ws.listen(onText) { onBinary() }
                    // Going away (a server restarting) or no code is how a connection ends; anything else says why.
                    if (closed.code !in setOf(1000, 1001, 1005)) {
                        throw IOException("the server closed it with ${closed.code}" + closed.reason.ifEmpty { null }?.let { ": $it" }.orEmpty())
                    }
                    cont.resume(Unit)
                } catch (e: Exception) {
                    cont.resumeWithException(e as? IOException ?: IOException(e.message ?: e.toString(), e))
                }
            }
        }
    }

    override fun seal(plain: ByteArray) = SecretBox.seal(plain)

    override fun unseal(sealed: ByteArray) = SecretBox.unseal(sealed)

    private val fileCache by lazy { File(context.cacheDir, "owl-files") }

    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    private val fileFailed = ConcurrentHashMap<String, Long>()

    override suspend fun remoteFile(url: String): File? {
        if (!url.startsWith("https://")) return null
        return fileLocks.getOrPut(url) { Mutex() }.withLock {
            withContext(Dispatchers.IO) {
                val file = File(fileCache, sha256Hex(url.toByteArray()))
                val kept = file.takeIf { it.isFile }
                if (kept != null && System.currentTimeMillis() - kept.lastModified() < FILE_FRESH_MS) return@withContext kept
                val failed = fileFailed[url]
                if (failed != null && SystemClock.elapsedRealtime() - failed < FILE_RETRY_MS) return@withContext kept
                val bytes = runCatching { download(url) }.getOrNull()
                if (bytes == null) {
                    fileFailed[url] = SystemClock.elapsedRealtime()
                    return@withContext kept
                }
                fileFailed.remove(url)
                runCatching {
                    writeAtomically(file, bytes)
                    pruneFiles()
                    file
                }.getOrNull()
            }
        }
    }

    private fun download(url: String): ByteArray? {
        val connection = openHttp(url, readTimeout = 20_000)
        try {
            connection.setRequestProperty("User-Agent", "omalauncher-widgets")
            if (connection.responseCode !in 200..299) return null
            return connection.inputStream.use { it.readUpTo(MAX_FILE_BYTES + 1) }.takeIf { it.size <= MAX_FILE_BYTES }
        } finally {
            connection.disconnect()
        }
    }

    private fun pruneFiles() {
        val files = fileCache.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= FILE_CACHE_BYTES) break
            total -= f.length()
            f.delete()
        }
    }

    private val players = HashMap<Any, MediaPlayer>()

    /** Spoken or played like media: it follows the media volume, and other audio ducks under it. */
    private val soundAttributes by lazy {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    }
    private val soundFocus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(soundAttributes).build()
    }

    override fun sound(
        owner: Any,
        file: File?,
        bytes: ByteArray?,
        failed: (String) -> Unit,
    ) {
        scope.launch(Dispatchers.Main) {
            val audio = context.getSystemService(AudioManager::class.java)
            fun release(p: MediaPlayer) {
                if (players[owner] === p) players.remove(owner)
                p.release()
                if (players.isEmpty()) audio.abandonAudioFocusRequest(soundFocus)
            }
            players[owner]?.let(::release)
            if (file == null && bytes == null) return@launch
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(soundAttributes)
                if (file != null) p.setDataSource(file.path) else p.setDataSource(BytesSource(bytes!!))
                p.setOnPreparedListener {
                    if (players[owner] !== it) return@setOnPreparedListener
                    audio.requestAudioFocus(soundFocus)
                    it.start()
                }
                p.setOnCompletionListener(::release)
                p.setOnErrorListener { mp, what, _ ->
                    failed("not a sound Android can play (error $what)")
                    release(mp)
                    true
                }
                players[owner] = p
                p.prepareAsync()
            } catch (e: Exception) {
                failed(e.message ?: e.toString())
                release(p)
            }
        }
    }

    private fun openAndroidApp(arg: String) {
        val apps = runtime.androidApps
        val app = apps.apps.firstOrNull { it.key == arg } ?: apps.apps.firstOrNull { it.component.packageName == arg && it.profile == null }
        if (app != null) {
            if (!app.privateSpace) runtime.usage.record("a:" + app.key)
            apps.open(app)
            return
        }
        context.packageManager.getLaunchIntentForPackage(arg)?.let { context.startActivity(it.addFlags(launchFlags(LauncherStyle.appAnimation)), apps.openAnimation.options(LauncherStyle.appAnimation)) }
    }

    private fun openApp(key: String) {
        if (runtime.search.open(key)) return
        offered[key]?.let { (menu, s) -> return menu.open(s) }
        if (runtime.agentStatus.open(key)) return
        val hit = hitOf(key) ?: return
        appHandlers?.launch?.invoke(hit) ?: hit.open(runtime)
    }

    private fun appAction(
        word: String,
        key: String,
    ) {
        val handlers = appHandlers ?: return
        offered[key]?.let { (menu, s) ->
            if (word == "pin") menu.pin(s)
            return
        }
        hitOf(key)?.act(word, handlers)
    }

    private fun linuxWord(state: LinuxState) =
        when (state) {
            LinuxState.Installed -> "installed"
            is LinuxState.Installing -> "installing"
            LinuxState.Off -> "off"
            else -> "missing"
        }

    private fun hitOf(key: String): AppHit? {
        if (key == STORE_APP) return AppHit.Store(runtime.storeLabel)
        val apps = allApps(runtime)
        return apps.firstOrNull { it.key == key } ?: apps.firstOrNull { it.key == "a:$key" }
    }

    private fun workApps(word: String) {
        val apps = runtime.androidApps
        if (apps.workProfiles.isEmpty()) return
        apps.pauseWork(
            when (word) {
                "pause" -> true
                "resume" -> false
                else -> apps.workProfiles.none { apps.paused(it) }
            },
        )
    }

    /**
     * privateSpace("lock"), "unlock" or "toggle": the drawer's lock for the private space (unlocking asks for its PIN);
     * "settings" Android's private space settings (16 on), "install" the app store installing into it while it's
     * unlocked, "hide" and "show" whether the drawer hides it while it's locked (before 16).
     */
    private fun privateSpace(word: String) {
        val apps = runtime.androidApps
        val space = apps.privateSpace ?: return
        when (word) {
            "lock" -> apps.lockPrivate(true)
            "unlock" -> apps.lockPrivate(false)
            "toggle" -> apps.lockPrivate(!space.locked)
            "settings" -> apps.openPrivateSettings()
            "install" -> apps.installPrivate()
            "hide" -> apps.hidePrivate(true)
            "show" -> apps.hidePrivate(false)
        }
    }
    private fun ask(
        prompt: String,
        bin: String?,
    ) {
        val p = prompt.trim()
        if (p.isEmpty()) return
        val agents = runtime.agents
        val agent = bin?.let { b -> agents.installed.firstOrNull { it.bin == b } } ?: agents.default
        if (agent == null) return launcherAction?.invoke("agents") ?: runtime.openSettings(SettingsPage.Agents)
        runtime.terminal("${agentInvocation(agent.bin, p)}; exec bash", agent.name, agent)
    }

    override fun clipboardText(): String = context.clipboardText(MAX_TEXT)

    override fun pickImages(
        many: Boolean,
        into: PickedImages,
        done: (List<String>) -> Unit,
    ) {
        val picked = PickActivity.picked()
        val intent =
            Intent(context, PickActivity::class.java)
                .putExtra(PickActivity.EXTRA_PHOTOS, if (many) PickActivity.PHOTOS else PickActivity.PHOTO)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) return done(emptyList())
        scope.launch {
            val uris = picked.await()
            done(withContext(Dispatchers.IO) { uris.mapNotNull { into.import(context.contentResolver, it) } })
        }
    }

    private fun copy(text: String) {
        context.copyText("widget", text)
        // Android 13+ confirms copies itself.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.widgets_copied, Toast.LENGTH_SHORT).show()
    }

    private fun share(text: String) {
        context.shareText(text)
    }

    private fun notify(
        title: String,
        text: String?,
    ) {
        if (!context.postNotification(NOTIFY_CHANNEL, context.getString(R.string.widgets_notify_channel), title, text)) {
            Log.w("widgets", "notify: notifications are off for the launcher")
        }
    }
}

internal class Redirect(
    val url: URL,
    val method: String,
    val body: ByteArray?,
)

/** A redirect that keeps these keeps the widget's headers. */
internal fun origin(u: URL) = Triple(u.protocol, u.host.lowercase(), if (u.port == -1) u.defaultPort else u.port)

/** As browsers do: 303 asks for a GET, as 301 and 302 do for a POST; the others send the same again. */
internal fun redirect(
    code: Int,
    from: URL,
    to: URL,
    method: String,
    body: ByteArray?,
): Redirect {
    if (to.protocol != "https" && to.protocol != "http") throw IOException("redirected to a URL that isn't http(s), not followed")
    if (from.protocol == "https" && to.protocol == "http") throw IOException("redirected from https to http (${to.host}), not followed")
    if (code == 303 || (code == 301 || code == 302) && method == "POST") return Redirect(to, "GET", null)
    if (body != null && body.isNotEmpty() && origin(to) != origin(from)) throw IOException("redirected to another server (${to.host}), which would get the request's body: not followed")
    return Redirect(to, method, body)
}

private class BytesSource(
    private val bytes: ByteArray,
) : MediaDataSource() {
    override fun getSize() = bytes.size.toLong()

    override fun readAt(
        position: Long,
        buffer: ByteArray,
        offset: Int,
        size: Int,
    ): Int {
        if (position >= bytes.size) return -1
        val n = minOf(size, bytes.size - position.toInt())
        System.arraycopy(bytes, position.toInt(), buffer, offset, n)
        return n
    }

    override fun close() {}
}
