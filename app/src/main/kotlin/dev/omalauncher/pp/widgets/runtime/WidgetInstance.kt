package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.widgets.lang.WidgetStopped
import android.os.Looper
import android.os.Handler
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.CheckResult
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import dev.omalauncher.pp.upgrade.writeAtomically
import dev.omalauncher.pp.widgets.lang.MAX_FPS
import dev.omalauncher.pp.widgets.lang.PersistedValues
import dev.omalauncher.pp.widgets.lang.TriggerKind
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.graphics.toArgb
import dev.omalauncher.pp.graphics.PixelArt
import dev.omalauncher.pp.linux.ShellResult
import dev.omalauncher.pp.theme.Setting
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.widgets.render.EmbeddedTerminal
import dev.omalauncher.pp.widgets.render.EmbeddedBrowser
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.widgets.HTTP_TOO_BIG
import dev.omalauncher.pp.widgets.lang.Budget
import dev.omalauncher.pp.widgets.lang.Env
import dev.omalauncher.pp.widgets.lang.Ev
import dev.omalauncher.pp.widgets.lang.Global
import dev.omalauncher.pp.widgets.lang.IntentSpec
import dev.omalauncher.pp.widgets.lang.Host
import dev.omalauncher.pp.widgets.lang.KeyNames
import dev.omalauncher.pp.widgets.lang.Json
import dev.omalauncher.pp.widgets.lang.Lst
import dev.omalauncher.pp.widgets.lang.MAX_TEXT
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.OwlKind
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.TRUE
import dev.omalauncher.pp.widgets.lang.FALSE
import dev.omalauncher.pp.widgets.lang.Program
import dev.omalauncher.pp.widgets.lang.SPEECH_ANYWHERE
import dev.omalauncher.pp.widgets.lang.SSH_OPENS
import dev.omalauncher.pp.widgets.lang.Sprite
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.text
import dev.omalauncher.pp.widgets.lang.urlEncode
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.Trigger
import dev.omalauncher.pp.widgets.lang.WidgetError
import dev.omalauncher.pp.widgets.lang.bool
import dev.omalauncher.pp.widgets.lang.num
import dev.omalauncher.pp.widgets.lang.ASKS
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.io.File
import dev.omalauncher.pp.widgets.lang.textOrNull
import dev.omalauncher.pp.widgets.lang.textFields

interface Services {
    suspend fun cmd(
        command: String,
        timeoutSeconds: Int,
    ): ShellResult

    /** [ShellResult.code] is the HTTP status, or -1 if the request failed. */
    suspend fun http(
        url: String,
        headers: Map<String, String>,
        timeoutSeconds: Int,
        body: ByteArray? = null,
        method: String = "POST",
        pin: String? = null,
    ): ShellResult

    /**
     * [onText] and [onBinary] run on the connection's own thread. Returns when the connection ends, throws an
     * IOException when it breaks.
     */
    suspend fun webSocket(
        url: String,
        headers: Map<String, String>,
        pin: String?,
        opened: ((String) -> Boolean) -> Unit,
        onText: (String) -> Unit,
        onBinary: () -> Unit,
    ): Unit = throw java.io.IOException("WebSockets aren't available here")

    suspend fun remoteFile(url: String): File? = null

    fun seal(plain: ByteArray): ByteArray? = null

    fun unseal(sealed: ByteArray): ByteArray? = null

    fun sound(
        owner: Any,
        file: File?,
        bytes: ByteArray?,
        failed: (String) -> Unit = {},
    ) {}

    fun run(
        command: String,
        done: (ShellResult?) -> Unit,
    )

    suspend fun stream(
        command: String,
        onLine: suspend (String) -> Unit,
    )

    suspend fun android(name: String): Value

    fun androidUpdates(name: String): Flow<Value>? = null

    fun speechUpdates(owner: Any): Flow<Value>? = null

    fun speech(
        owner: Any,
        word: String,
    ) {}

    fun heard(owner: Any): String? = null

    fun androidImage(src: String): Bitmap? = null

    fun appIcon(pkg: String): ImageBitmap? = null

    fun launcherIcon(key: String): ImageBitmap? = null

    fun launcherMask(key: String): ImageBitmap? = null

    fun pixelIcon(name: String): PixelArt? = null

    fun shortcuts(
        key: String,
        done: (Value) -> Unit,
    ) = done(Lst(emptyList()))

    fun clipboardText(): String = ""

    fun pickImages(
        many: Boolean,
        into: PickedImages,
        done: (List<String>) -> Unit,
    ) = done(emptyList())

    fun act(
        name: String,
        args: List<Value>,
        done: () -> Unit,
    )

    fun guestFile(path: String): java.io.File?

    /** intent(...) or broadcast(...): starts another app's activity or sends a broadcast; [failed] hears why it couldn't. */
    fun intent(
        spec: IntentSpec,
        failed: (String) -> Unit,
    ) = failed("other apps can't be reached from here")

    /** What a broadcast(...) source hears: every broadcast any app sends with one of [actions], as `{action, data, extras}`. */
    fun broadcasts(actions: List<String>): Flow<Value> = emptyFlow()
    fun fileUpdates(path: String): Flow<String>

    fun terminal(
        command: String?,
        fontSize: Double?,
    ): EmbeddedTerminal

    fun browser(
        url: String?,
        js: Boolean,
        zoom: Double,
    ): EmbeddedBrowser
}

class WidgetInstance(
    val program: Program,
    private val services: Services,
    private val onError: (String) -> Unit,
    private val savedFile: File? = null,
    private val secretFile: File? = null,
    private val onScreen: (Boolean) -> Unit = {},
    /** Snapshot state. */
    private val linux: () -> Boolean = { true },
    /** Snapshot state. */
    private val foreground: () -> Boolean = { false },
    /** What other apps set for this file, for a `source x = external`; see ExternalValues. */
    private val external: Flow<Value> = emptyFlow(),
    private val onRetract: (String) -> Unit = {},
    pickedDir: File? = null,
    kept: Kept? = null,
    private val writer: CoroutineDispatcher = Dispatchers.IO,
) : Host {
    private val stoppedNow = mutableStateOf(false)

    val stopped: Boolean get() = stoppedNow.value

    private val turnLimit = MainTurnLimit.of(onStop = ::stopForNow, onRefused = { stoppedNow.value })

    override val budget = Budget(turn = turnLimit)
    val root = Env.root(this)
    private val frameTime = mutableDoubleStateOf(0.0)
    @Volatile var timeRead = true
    private val timeWake = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var clockStart = NOT_STARTED
    @Volatile private var parked = false
    @Volatile private var lentTime = 0.0
    private var handling = 0
    private var inFrame = false
    private val cells = arrayOfNulls<State<Value>>(program.globals.size)
    private val picked = pickedDir?.let(::PickedImages)
    private val images = WidgetImages(program, services, ::report, ::retract) { src -> picked?.file(src) }
    private val fonts = WidgetFonts(program, services, ::report)

    private var scope: CoroutineScope? = null

    private val sprites = java.util.IdentityHashMap<Value, Sprite>()

    @MainThread
    fun sprite(rows: Value): Sprite {
        sprites[rows]?.let { return it }
        if (sprites.size >= MAX_SPRITES) sprites.clear()
        return Sprite.parse(rows).also { sprites[rows] = it }
    }

    val updates = mutableIntStateOf(0)
    private val jobs = ArrayList<Job>()
    private val reported = HashSet<String>()

    private val tileSize = mutableStateOf(listOf<Double?>(null, null, null, null), structuralEqualityPolicy())

    private val persisted = PersistedValues.slots(program)

    private var lastSaved: List<Value>? = null

    private val secrets = secretSlots(program)

    private var lastSealed: List<Value>? = null

    init {
        program.globals.forEachIndexed { i, g ->
            cells[i] =
                when (g) {
                    is Global.Let -> derivedStateOf(structuralEqualityPolicy()) { eval(g.value, root, g.name) }
                    is Global.Sampled -> mutableStateOf(if (g.prev) Null else Lst(emptyList()), structuralEqualityPolicy())
                    is Global.Asset -> mutableStateOf(g.value)
                    else -> mutableStateOf(Null, structuralEqualityPolicy())
                }
        }
        program.globals.forEachIndexed { i, g -> if (g is Global.State) write(i, eval(g.init, root, g.name)) }
        restore(kept?.saved ?: readSaved(program, savedFile))
        unseal(kept?.sealed ?: readSealed(program, services, secretFile))
    }

    private fun unseal(sealed: KeptFile) {
        when (sealed) {
            KeptFile.Missing -> {}
            KeptFile.Unreadable -> {
                // As if just written: one that can't be read (another install's key, or a keystore not ready yet) stays for the
                // next start, rather than being deleted as all unset, until a secret is set again.
                lastSealed = secrets.map { read(it) }
                report("couldn't read the secrets it kept, so it asks for them again")
            }
            is KeptFile.Read -> {
                for ((i, v) in sealed.values) write(i, v)
                lastSealed = secrets.map { read(it) }
            }
        }
    }

    @Synchronized
    private fun seal(values: List<Value>) {
        val file = secretFile ?: return
        if (values == lastSealed) return
        runCatching {
            if (values.all { it == Null || it == Str("") }) {
                file.delete()
            } else {
                val json =
                    Json.write(
                        Obj(
                            secrets.indices.associate {
                                val name = program.globals[secrets[it]].name
                                name to Obj(mapOf("value" to values[it], "hosts" to hosts(program, name)))
                            },
                        ),
                    ) ?: return
                writeAtomically(file, services.seal(json.toByteArray()) ?: error("no key to encrypt them with"))
            }
            lastSealed = values
        }.onFailure { report("couldn't keep the secrets: ${it.message}") }
    }

    @MainThread
    fun reloadPersisted() = restore(readSaved(program, savedFile))

    private fun restore(saved: KeptFile) {
        when (saved) {
            // Nothing saved yet: the starting values aren't written until one changes. Written at once, with the time,
            // they'd be the newest save of a widget a linked computer had just sent with its values, and win over them.
            KeptFile.Missing -> if (persisted.isNotEmpty()) lastSaved = persisted.map { read(it) }
            KeptFile.Unreadable -> {}
            is KeptFile.Read -> {
                for ((i, v) in saved.values) write(i, v)
                lastSaved = persisted.map { read(it) }
            }
        }
    }

    @Synchronized
    private fun save(values: List<Value>) {
        val file = savedFile ?: return
        // A list of lists thousands deep overflows the stack when compared or written as JSON.
        runCatching {
            if (values == lastSaved) return
            val text = PersistedValues.encode(program, values, System.currentTimeMillis() / 1000)
            writeAtomically(file, text.toByteArray())
            lastSaved = values
        }.onFailure { report("couldn't save persisted values: ${it.message}") }
    }

    override fun read(slot: Int): Value = cells[slot]!!.value

    fun androidValue(name: String): Value? = program.globals.indexOfFirst { it is Global.Source && it.kind == "android.$name" }.takeIf { it >= 0 }?.let(::read)

    override fun write(
        slot: Int,
        value: Value,
    ) {
        @Suppress("UNCHECKED_CAST")
        (cells[slot] as MutableState<Value>).value = value
    }

    override fun theme(name: String): Int? =
        when (name) {
            "accent" -> Palette.themeAccent
            "foreground" -> Palette.foreground
            "background" -> Palette.background
            "muted" -> Palette.themeMuted
            "surface" -> Palette.surface
            "border" -> Palette.border
            "white" -> androidx.compose.ui.graphics.Color.White
            "black" -> androidx.compose.ui.graphics.Color.Black
            else -> Palette.named(name)
        }?.toArgb()

    var timeReads = 0L
        private set

    override fun time(): Double {
        timeReads++
        if (!timeRead) {
            timeRead = true
            timeWake.trySend(Unit)
        }
        val t = frameTime.doubleValue
        val start = clockStart
        if (start == NOT_STARTED || !(parked || (handling > 0 && !inFrame))) return t
        lentTime = maxOf(lentTime, (System.nanoTime() - start) / 1e9)
        return maxOf(t, lentTime)
    }

    override fun handle(statements: () -> Unit) {
        handling++
        try {
            statements()
        } finally {
            handling--
        }
    }

    fun startClock(systemNanos: Long) {
        clockStart = systemNanos
        lentTime = 0.0
    }

    fun holdClock() {
        clockStart = NOT_STARTED
    }

    suspend fun awaitTimeRead() {
        while (timeWake.tryReceive().isSuccess) Unit
        if (timeRead) return
        parked = true
        try {
            timeWake.receive()
        } catch (e: kotlinx.coroutines.CancellationException) {
            parked = false
            throw e
        }
    }

    fun setTile(
        cols: Int?,
        rows: Int?,
        widthDp: Double?,
        heightDp: Double?,
    ) {
        val old = tileSize.value
        tileSize.value = listOf(cols?.toDouble() ?: old[0], rows?.toDouble() ?: old[1], widthDp ?: old[2], heightDp ?: old[3])
    }

    private val screenSize = mutableStateOf(listOf<Double?>(null, null), structuralEqualityPolicy())

    fun setScreen(
        widthDp: Double,
        heightDp: Double,
    ) {
        screenSize.value = listOf(widthDp, heightDp)
    }

    private val screenInset = mutableDoubleStateOf(0.0)

    fun setScreenInset(dp: Double) {
        screenInset.doubleValue = dp
    }

    private val screenTop = mutableDoubleStateOf(0.0)

    fun setScreenTop(dp: Double) {
        screenTop.doubleValue = dp
    }

    private val screenLeft = mutableDoubleStateOf(0.0)
    private val screenRight = mutableDoubleStateOf(0.0)

    fun setScreenSides(
        left: Double,
        right: Double,
    ) {
        screenLeft.doubleValue = left
        screenRight.doubleValue = right
    }

    private val screenRadius = mutableDoubleStateOf(0.0)

    val screenRadiusDp: Double get() = screenRadius.doubleValue

    fun setScreenRadius(dp: Double) {
        screenRadius.doubleValue = dp
    }

    var query by mutableStateOf<() -> String>({ "" })

    override fun tile(name: String): Value {
        if (name == "query") return Str(query())
        val v =
            when (name) {
                "linux" -> return bool(linux())
                "corners" -> return Num(LauncherStyle.cornerScale.toDouble())
                "gapsIn", "gapsOut", "borderWidth" -> return Num(LauncherStyle.style[frameSetting(name)])
                "pixelIcons" -> return bool(LauncherStyle.pixelIcons)
                "tileOpacity" -> return Num(LauncherStyle.style[Style.TILE_OPACITY])
                "tileFrost" -> return Num(if (LauncherStyle.style[Style.TILE_FROST]) Style.TILE_FROST_DP else 0.0)
                "screenWidth" -> screenSize.value[0]
                "screenHeight" -> screenSize.value[1]
                "screenInset" -> screenInset.doubleValue
                "screenTop" -> screenTop.doubleValue
                "screenLeft" -> screenLeft.doubleValue
                "screenRight" -> screenRight.doubleValue
                "screenRadius" -> screenRadius.doubleValue
                "cols" -> tileSize.value[0]
                "rows" -> tileSize.value[1]
                "tileWidth" -> tileSize.value[2]
                "tileHeight" -> tileSize.value[3]
                else -> null
            }
        return v?.let { Num(Math.round(it).toDouble()) } ?: Null
    }

    private fun frameSetting(name: String): Setting.Number {
        val keybar = program.kind == OwlKind.Keybar
        return when (name) {
            "gapsIn" -> Style.GAPS_IN
            "gapsOut" -> if (keybar) Style.KEYBAR_GAPS_OUT else Style.GAPS_OUT
            else -> if (keybar) Style.KEYBAR_BORDER_WIDTH else Style.TILE_BORDER_WIDTH
        }
    }

    var time: Double
        get() = frameTime.doubleValue
        set(v) {
            frameTime.doubleValue = maxOf(v, lentTime)
            parked = false
            ticked = true
            tickNanos = 0
        }

    override fun runInto(
        command: String,
        slot: Int,
    ) {
        services.run(command) { r ->
            if (r == null) return@run report("run: the command couldn't start")
            if (r.code != 0 && r.err.isNotBlank()) report("run: ${commandFailure(r)}")
            write(slot, Str(r.out))
            refresh()
        }
    }

    override fun shortcutsInto(
        key: String,
        slot: Int,
    ) = services.shortcuts(key) { list -> write(slot, list) }

    override fun pasteInto(slot: Int) {
        if (inTrigger) return report("paste() works in a handler of a touch like onTap, not in a trigger")
        write(slot, Str(services.clipboardText()))
    }

    override fun pickImagesInto(
        slot: Int,
        many: Boolean,
    ) {
        if (inTrigger) return report("pickImage() works in onTap, not in a trigger")
        val into = picked ?: return
        services.pickImages(many, into) { srcs ->
            if (srcs.isEmpty()) return@pickImages
            write(slot, if (many) Lst(srcs.map(::Str)) else Str(srcs.first()))
        }
    }

    private val posts = java.util.concurrent.ConcurrentHashMap<Int, Int>()

    override fun post(
        url: String,
        body: Value,
        headers: Map<String, String>,
        slot: Int?,
        method: String,
        pin: String?,
    ) {
        val json = if (body is Obj || body is Lst) Json.write(body, MAX_TEXT) else null
        val bytes = (json ?: if (body == Null) "" else body.toString()).toByteArray()
        val sent = if (json != null && headers.keys.none { it.equals("Content-Type", true) }) headers + ("Content-Type" to "application/json") else headers
        val scope = scope ?: return
        val n = slot?.let { posts.merge(it, 1, Int::plus) }
        scope.launch {
            val r = services.http(url, sent, POST_TIMEOUT_S, bytes, method, pin)
            val ok = r.code in 200..299
            if (!ok && slot == null) report("post: ${httpFailure(r)}")
            val out = if (slot == null || r.out.isEmpty()) Null else withContext(Dispatchers.Default) { Json.parseOrText(r.out) }
            if (slot != null && posts[slot] == n) {
                write(slot, Obj(mapOf("code" to Num(r.code.toDouble()), "ok" to if (ok) TRUE else FALSE, "out" to out, "err" to Str(r.err))))
            }
            if (ok) refresh()
        }
    }

    override fun act(
        name: String,
        args: List<Value>,
    ) {
        if (name == "refresh") {
            refresh()
            return
        }
        if (name == "screen" || name == "close") {
            onScreen(name == "screen")
            return
        }
        if (name == "sound") {
            args.firstOrNull().textOrNull()?.let { sound(it) }
            return
        }
        if (name == "web") {
            if (browsers.isEmpty()) return report("web(...) needs a Browser tile in this widget")
            when (args.firstOrNull()?.toString()) {
                "back" -> browsers.values.forEach { it.back() }
                "forward" -> browsers.values.forEach { it.forward() }
                "reload" -> browsers.values.forEach { it.reload() }
                "stop" -> browsers.values.forEach { it.stop() }
            }
            return
        }
        // An agent or an app opening on its own, from a timer or a fetched value, over whatever the user is doing: like
        // sound(...), a trigger does it only while the app or screen is open.
        val key = args.firstOrNull().textOrNull()
        if ((name == "ask" || name == "open" || (name == "calendar" && key == "open") || (name == "calls" && (key == "open" || key == "contact")) || (name == "sms" && key == "open")) && inTrigger && !foreground()) return report("$name(...) in a trigger works only while the app or screen is open")
        if (name == "sms" && key == "send" && inTrigger) return report("sms(\"send\", …) works in onTap, not in a trigger")
        if (name == "calls" && key == "call" && inTrigger) return report("calls(\"call\", …) works in onTap, not in a trigger")
        if (name == "calls" && (key == "delete" || key == "undo") && inTrigger) return report("calls(\"$key\"${if (key == "delete") ", …" else ""}) works in a handler of a touch, not in a trigger")
        if ((name == "pressKey" || name == "typeText" || name == "latch") && inTrigger && !byDictation) {
            return report("$name(...) works in handlers like onPress, or in on said.final for what android.speech heard, not in another trigger")
        }
        if (name == "pickImages" && inTrigger) return report("pickImages() works in onTap, not in a trigger")
        // Android's dialog only for a touch, never on a timer or a fetched value.
        if (name == "permission" && inTrigger) return report("permission(...) works in onTap, not in a trigger")
        // The SSH server opens only for a touch, never on a timer or a fetched value; it closes from anywhere.
        if (name == "ssh" && inTrigger && key in SSH_OPENS) return report("ssh(\"$key\") works in onTap, not in a trigger")
        if (name in ASKS && key == "request" && inTrigger) return report("$name(\"request\") works in onTap, not in a trigger")
        if (name == "speech" && inTrigger && key !in SPEECH_ANYWHERE) return report("speech(\"$key\") works in onTap, not in a trigger")
        if (name == "speech") return key?.let { services.speech(this, it) } ?: Unit
        if (name == "pressKey" && key != null && KeyNames.combo(key) == null) return report("pressKey(\"$key\") names no key; ${KeyNames.help}")
        if (name == "latch" && key != null && key !in KeyNames.latches) return report("latch(\"$key\"): latch takes ${KeyNames.latches.joinToString()}")
        val how = args.getOrNull(1).textOrNull()
        if (name == "latch" && how != null && how !in KeyNames.hows) return report("latch's second value is ${KeyNames.hows.joinToString()}, not \"$how\"")
        services.act(name, args) { refresh() }
    }

    private var drawAverage = 0.0

    /** ART hasn't compiled the drawing code yet for the first draws. */
    private var draws = 0

    var slow = false
        private set

    private var reportedSlow = false

    /**
     * Lets and conditions reading `time` can cost a frame as much as drawing: the koi pond's bodies took as long again
     * as its Canvas on a Galaxy Tab A8.
     */
    private var tickNanos = 0L
    private var ticked = false
    private var timedEvals = 0

    @PublishedApi
    internal var inDraw = false

    inline fun <T> drawing(f: () -> T): T {
        inDraw = true
        try {
            return f()
        } finally {
            inDraw = false
        }
    }

    fun recordDraw(nanos: Long) {
        val frame = nanos + tickNanos
        tickNanos = 0
        ticked = false
        if (draws < WARMUP_DRAWS) {
            draws++
            return
        }
        drawAverage = drawAverage * 0.9 + frame * 0.1
        if (!slow && drawAverage > SLOW_DRAW_NANOS && !keepsFullRate()) {
            slow = true
            if (!reportedSlow) report("drawing takes %.1f ms per frame; animating at half rate".format(drawAverage / 1e6))
            reportedSlow = true
        } else if (slow && (drawAverage < SLOW_DRAW_NANOS / 2 || keepsFullRate())) {
            slow = false
        }
    }

    private fun keepsFullRate() = program.kind == OwlKind.App && program.fps != null && frameRate() >= MAX_FPS

    fun eval(
        ev: Ev,
        env: Env,
        where: String,
    ): Value {
        ev.const?.let { return it }
        if (!ticked || inDraw || timedEvals > 0) return guarded(where) { budget.eval(ev, env) } ?: Null
        val started = System.nanoTime()
        timedEvals++
        try {
            return guarded(where) { budget.eval(ev, env) } ?: Null
        } finally {
            timedEvals--
            tickNanos += System.nanoTime() - started
        }
    }

    inline fun <T> guarded(
        where: String,
        f: () -> T,
    ): T? =
        try {
            f()
        } catch (e: WidgetStopped) {
            null
        } catch (e: WidgetError) {
            report("$where: ${e.message}")
            null
        } catch (e: RuntimeException) {
            report("$where: $e")
            null
        } catch (e: StackOverflowError) {
            report("$where: too deeply nested")
            null
        } catch (e: OutOfMemoryError) {
            report("$where: out of memory")
            null
        }

    private fun stopForNow() {
        report(MainTurnLimit.MESSAGE)
        Handler(Looper.getMainLooper()).post { stoppedNow.value = turnLimit?.stopped == true }
    }

    @MainThread
    fun resume() {
        turnLimit?.resume()
        retract(MainTurnLimit.MESSAGE)
        stoppedNow.value = false
    }

    override fun report(message: String) {
        val message = withoutSecrets(message)
        if (reported.add(message) && reported.size < 50) {
            Log.w("widgets", "${program.name}: $message")
            onError(message)
        }
    }

    private fun withoutSecrets(message: String) =
        secrets.fold(message) { m, i ->
            val v = read(i).textOrNull().orEmpty()
            if (v.isEmpty()) m else m.replace(v, "•••").replace(urlEncode(v), "•••")
        }

    private fun retract(message: String) {
        val message = withoutSecrets(message)
        if (reported.remove(message)) onRetract(message)
    }

    fun image(src: String): WidgetImage? = images.image(src)

    fun imageShown(
        src: String,
        on: Boolean,
    ) = if (on) images.show(src) else images.hide(src)

    fun font(src: String): androidx.compose.ui.text.font.FontFamily? = fonts.font(src)

    fun adopt(old: WidgetInstance) {
        program.globals.forEachIndexed { i, g ->
            if (g is Global.Source || g is Global.State || g is Global.Sampled) {
                val j = old.program.globals.indexOfFirst { it.name == g.name && it::class == g::class }
                val wasSecret = (old.program.globals.getOrNull(j) as? Global.State)?.secret == true
                val isSecret = (g as? Global.State)?.secret == true
                if ((wasSecret || isSecret) && (wasSecret != isSecret || old.program.secretHosts[g.name] != program.secretHosts[g.name])) return@forEachIndexed
                if (j < 0) return@forEachIndexed
                val v = old.read(j)
                val closed = (g as? Global.Source)?.takeIf { it.kind == "ws" && it.status }?.let { (v as? Obj)?.let { o -> Obj(o.fields + ("open" to FALSE)) } }
                write(i, closed ?: v)
            }
        }
        program.triggers.forEachIndexed { i, t ->
            val o = old.program.triggers.getOrNull(i)
            if (o?.kind == t.kind) seen[i] = old.seen[i]
        }
    }

    fun loaded() = program.globals.indices.all { program.globals[it] !is Global.Source || read(it) != Null || paused[it] == true }

    private val paused = mutableStateMapOf<Int, Boolean>()

    private val refreshes = MutableStateFlow(0)

    private fun refresh() = refreshes.update { it + 1 }

    private var fetches by mutableIntStateOf(0)

    fun fetching() = fetches > 0

    fun start(
        scope: CoroutineScope,
        active: () -> Boolean,
    ) {
        this.scope = scope
        images.scope = scope
        fonts.scope = scope
        picked?.let { store ->
            val kept = PickedImages.mentioned(persisted.map { read(it) })
            jobs += scope.launch(Dispatchers.IO) { store.sweep(kept) }
        }
        jobs +=
            scope.launch {
                var shown = foreground()
                snapshotFlow { foreground() }.collect { now ->
                    if (shown && !now) services.sound(this@WidgetInstance, null, null)
                    shown = now
                }
            }
        if (secrets.isNotEmpty() && secretFile != null) {
            jobs +=
                scope.launch {
                    snapshotFlow { secrets.map { read(it) } }.collect { values -> withContext(writer) { seal(values) } }
                }
        }
        if (persisted.isNotEmpty() && savedFile != null) {
            jobs +=
                scope.launch {
                    snapshotFlow { persisted.map { read(it) } }.conflate().collect { values ->
                        withContext(writer) { save(values) }
                        delay(5000)
                    }
                }
        }
        startTriggers(scope, active)
        program.globals.forEachIndexed { slot, g ->
            if (g !is Global.Source) return@forEachIndexed
            if (g.kind == "broadcast" || g.kind == "external") {
                jobs += scope.launch { hear(slot, g) }
                return@forEachIndexed
            }
            jobs +=
                scope.launch {
                    var last: Value? = null
                    var lastAsked: List<Value>? = null
                    var lastAt = 0L
                    var lastWait = 0L
                    var due = true
                    while (isActive) {
                        awaitTrue(active)
                        if (g.optional && !linux()) {
                            write(slot, Null)
                            awaitTrue(linux)
                            continue
                        }
                        val pushed =
                            when {
                                g.kind == "android.speech" -> services.speechUpdates(this@WidgetInstance)
                                g.kind == "android.motion" && program.kind == OwlKind.Wallpaper -> services.androidUpdates("motion")?.let(::unlessStill)
                                g.kind == "android.media" && program.kind == OwlKind.Wallpaper -> services.androidUpdates("media")?.map(::onlyWhetherPlaying)?.distinctUntilChanged()
                                g.kind.startsWith("android.") -> services.androidUpdates(g.kind.removePrefix("android."))?.map { forLevel(g.kind, it) }
                                else -> null
                            }
                        if (pushed != null) {
                            untilPaused(active, g) {
                                pushed.collect { v ->
                                    write(slot, v)
                                    sample(g)
                                }
                            }
                            continue
                        }
                        when (g.kind) {
                            "stream" -> {
                                val command = eval(g.arg!!, root, g.name)
                                if (command == Null) {
                                    untilPaused(active, g) { snapshotFlow { eval(g.arg!!, root, g.name) }.first { it != Null } }
                                    continue
                                }
                                val current = if (g.arg!!.const == null) ({ active() && eval(g.arg!!, root, g.name) == command }) else active
                                val ended =
                                    untilPaused(current, g) {
                                        flow { services.stream(command.toString()) { line -> emit(line) } }
                                            .map { line -> valueOf(g, line) }
                                            .flowOn(Dispatchers.Default)
                                            .collect { set(slot, g, it) }
                                    }
                                if (ended) delay(5000)
                            }
                            "ws" -> untilPaused(active, g) { listen(slot, g) }
                            "file" ->
                                untilPaused(active, g) {
                                    snapshotFlow { eval(g.arg!!, root, g.name) }.collectLatest { path ->
                                        if (path != Null) {
                                            services.fileUpdates(path.toString())
                                                .map { text -> valueOf(g, text) }
                                                .flowOn(Dispatchers.Default)
                                                .collect { set(slot, g, it) }
                                        }
                                    }
                                }
                            else -> {
                                if (g.arg?.const == Null) {
                                    paused[slot] = true
                                    awaitCancellation()
                                }
                                val seen = refreshes.value
                                val built = g.arg?.takeIf { it.const == null }
                                val arg = built?.let { eval(it, root, g.name) }
                                if (arg == Null) {
                                    paused[slot] = true
                                    untilPaused(active, g) { snapshotFlow { eval(built, root, g.name) }.first { it != Null } }
                                    paused.remove(slot)
                                    due = false
                                    continue
                                }
                                val extras = asks(g)
                                val asked = extras?.invoke()
                                val wait = (g.every * 1000).toLong().coerceAtLeast(100)
                                if (due || arg != last || asked != lastAsked || System.currentTimeMillis() >= lastAt + lastWait) {
                                    last = arg
                                    lastAsked = asked
                                    lastAt = System.currentTimeMillis()
                                    fetches++
                                    val fetched =
                                        try {
                                            update(slot, g)
                                        } finally {
                                            fetches--
                                        }
                                    lastWait = if (fetched) wait else minOf(wait, RETRY_MS)
                                }
                                val target = if (g.kind == "clock") wait - System.currentTimeMillis() % wait else (lastAt + lastWait - System.currentTimeMillis()).coerceAtLeast(0)
                                val changed = built?.let { snapshotFlow { eval(it, root, g.name) }.filter { v -> v != arg }.map { false } } ?: emptyFlow()
                                val changedAsks = extras?.let { snapshotFlow { it() }.filter { v -> v != asked }.map { false } } ?: emptyFlow()
                                due = withTimeoutOrNull(target) { merge(refreshes.filter { it != seen }.map { true }, changed, changedAsks).first() } ?: true
                                if ((built != null || extras != null) && !due) delay((lastAt + MIN_RERUN_MS - System.currentTimeMillis()).coerceAtLeast(0))
                            }
                        }
                    }
                }
        }
    }

    private suspend fun awaitTrue(condition: () -> Boolean) {
        if (!condition()) snapshotFlow(condition).first { it }
    }

    private suspend fun untilPaused(
        active: () -> Boolean,
        g: Global.Source,
        block: suspend () -> Unit,
    ): Boolean {
        var ended = false
        coroutineScope {
            val reader =
                launch {
                    try {
                        block()
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        report("${g.name}: ${e.message ?: e}")
                    }
                    ended = true
                }
            val pause = launch { snapshotFlow { active() }.first { !it } }
            select {
                reader.onJoin {}
                pause.onJoin {}
            }
            reader.cancel()
            pause.cancel()
        }
        return ended
    }

    private val seen = arrayOfNulls<Value>(program.triggers.size)

    private val triggerRuns = RunLimit(program.triggers.size, MAX_TRIGGER_RUNS)

    private val eachRuns = RunLimit(program.triggers.size, MAX_EACH_RUNS)

    private val senders = java.util.concurrent.ConcurrentHashMap<Int, (String) -> Boolean>()

    private suspend fun listen(
        slot: Int,
        g: Global.Source,
    ) {
        var out: Value = (read(slot) as? Obj)?.fields?.get("out") ?: Null
        fun status(
            open: Boolean,
            err: String,
        ) {
            if (g.status) write(slot, Obj(mapOf("out" to out, "open" to bool(open), "err" to Str(err))))
        }
        val each = program.triggers.withIndex().filter { it.value.each == slot }
        snapshotFlow {
            val url = eval(g.arg!!, root, g.name)
            Triple(url, g.headers?.let { eval(it, root, g.name) }.textFields(), g.pin?.let { eval(it, root, g.name) }.textOrNull())
        }.collectLatest { (url, headers, pin) ->
            if (url == Null) return@collectLatest status(false, "")
            val job = currentCoroutineContext()[Job]
            var wait = WS_RETRY_MS
            while (true) {
                val began = System.currentTimeMillis()
                // A server ending it with 1000 isn't an error, though it may end each one at once.
                var err = ""
                val messages = WsInbox<Value?>(MAX_WS_QUEUE, MAX_WS_QUEUE_TEXT)
                val binary = java.util.concurrent.atomic.AtomicBoolean()
                try {
                    coroutineScope {
                        launch {
                            var binaryTold = false
                            messages.take({ report("${g.name}: messages came faster than the widget took them; the oldest were skipped") }) { m ->
                                if (!binaryTold && binary.get()) {
                                    binaryTold = true
                                    report("${g.name}: the server sends binary messages, which ws(...) skips; only text ones become its value")
                                }
                                if (m == null) return@take status(true, "")
                                if (g.status) {
                                    out = m
                                    status(true, "")
                                } else {
                                    write(slot, m)
                                }
                                sample(g)
                                for ((i, t) in each) fire(i, t, listOf(m, Null))
                            }
                        }
                        try {
                            services.webSocket(
                                url.toString(),
                                headers,
                                pin,
                                opened = { send ->
                                    if (job?.isActive != false) {
                                        senders[slot] = send
                                        messages.put(null, 0)
                                    }
                                },
                                onText = { text -> messages.put(if (g.json) Json.parseOrText(text) else Str(text), text.length) },
                                onBinary = { if (binary.compareAndSet(false, true)) messages.put(null, 0) },
                            )
                        } finally {
                            messages.close()
                        }
                    }
                } catch (e: java.io.IOException) {
                    err = e.message ?: e.toString()
                    if (!g.status) report("${g.name}: $err")
                } finally {
                    senders.remove(slot)
                    status(false, err)
                }
                if (System.currentTimeMillis() - began > WS_STEADY_MS) wait = WS_RETRY_MS
                delay(wait)
                wait = (wait * 2).coerceAtMost(WS_MAX_RETRY_MS)
            }
        }
    }

    /**
     * A broadcast(...) source hears its broadcasts, and an `external` one takes what other apps set, for as long as the
     * widget runs, its page on screen or not: a broadcast missed while the page was away wouldn't come again. Each
     * broadcast runs the source's `on … each` triggers, in the order they came.
     */
    private suspend fun hear(
        slot: Int,
        g: Global.Source,
    ) {
        if (g.kind == "external") {
            return external.collect { v ->
                write(slot, v)
                sample(g)
            }
        }
        // Nothing heard yet is a value of its own, not one still loading: a preview doesn't wait for it.
        if (read(slot) == Null) paused[slot] = true
        val each = program.triggers.withIndex().filter { it.value.each == slot }
        val actions = (g.arg!!.const as Lst).items.map { it.toString() }
        services.broadcasts(actions).collect { v ->
            paused.remove(slot)
            write(slot, v)
            sample(g)
            for ((i, t) in each) fire(i, t, listOf(v, Null))
        }
    }

    override fun intent(spec: IntentSpec) {
        val name = if (spec.broadcast) "broadcast" else "intent"
        // An app opening on its own, from a timer or a fetched value, over whatever the user is doing: like open(...), a
        // trigger starts one only while the app or screen is open. A broadcast goes out from anywhere.
        if (!spec.broadcast && inTrigger && !foreground()) return report("intent(...) in a trigger works only while the app or screen is open")
        services.intent(spec) { report("$name: $it") }
        // As after any action: what the other app changed shows. Not after each broadcast from a trigger, which may run often.
        if (!inTrigger) {
            scope?.launch {
                delay(500)
                refresh()
            }
        }
    }

    override fun send(
        slot: Int,
        message: Value,
    ) {
        val text = if (message is Obj || message is Lst) Json.write(message, MAX_TEXT) ?: return report("send: a message with colors or functions in it isn't JSON") else message.toString()
        val send = senders[slot] ?: return report("send: ${program.globals[slot].name} isn't connected")
        if (!send(text)) report("send: ${program.globals[slot].name}'s connection is closing")
    }

    private fun startTriggers(
        scope: CoroutineScope,
        active: () -> Boolean,
    ) {
        program.triggers.forEachIndexed { i, t ->
            if (t.each != null) return@forEachIndexed
            if (t.kind == TriggerKind.FRAME) return@forEachIndexed
            jobs +=
                scope.launch {
                    when (t.kind) {
                        TriggerKind.EVERY -> {
                            val ms = (t.expr.const!!.num()!! * 1000).toLong().coerceAtLeast(1000)
                            while (isActive) {
                                awaitTrue(active)
                                delay(ms)
                                if (active()) fire(i, t)
                            }
                        }
                        TriggerKind.AT ->
                            snapshotFlow { eval(t.expr, root, "at") }.collectLatest { v ->
                                val at = v.num()?.takeIf { it > 0 } ?: return@collectLatest
                                if (seen[i] == Num(at)) return@collectLatest
                                // In steps: the clock behind delay stops while the phone sleeps, so one long wait would end late.
                                while (true) {
                                    val left = (at * 1000).toLong() - System.currentTimeMillis()
                                    if (left <= 0) break
                                    delay(left.coerceAtMost(30_000))
                                }
                                seen[i] = Num(at)
                                fire(i, t)
                            }
                        TriggerKind.WHEN ->
                            snapshotFlow { eval(t.expr, root, "when").truthy }.collect { now ->
                                val was = seen[i]?.truthy ?: false
                                seen[i] = bool(now)
                                if (now && !was) fire(i, t)
                            }
                        TriggerKind.FRAME -> Unit
                        TriggerKind.ON ->
                            snapshotFlow { eval(t.expr, root, "on") }.collect { v ->
                                if (v == Null) return@collect
                                val old = seen[i]
                                seen[i] = v
                                if (old != null && old != v) {
                                    fire(i, t, listOf(v, old))
                                } else if (old == null && t.first) {
                                    fire(i, t, listOf(v, Null))
                                }
                            }
                    }
                }
        }
    }

    private fun fire(
        i: Int,
        t: Trigger,
        values: List<Value> = emptyList(),
    ) {
        val each = t.each != null
        when ((if (each) eachRuns else triggerRuns).check(i, System.nanoTime() / 1_000_000)) {
            RunLimit.Verdict.RUN -> {}
            RunLimit.Verdict.JUST_HELD ->
                return report(
                    if (each) {
                        "on … each ran over $MAX_EACH_RUNS times in a second; the messages past that were skipped"
                    } else {
                        "${t.kind.word} ran over $MAX_TRIGGER_RUNS times in a second; does it change what it watches?"
                    },
                )
            RunLimit.Verdict.HELD -> return
        }
        inTrigger = true
        byDictation = t.dictation && (values.firstOrNull() as? Str)?.v?.let { it == services.heard(this) } == true
        try {
            t.action.run(root, values)
        } finally {
            inTrigger = false
            byDictation = false
        }
    }

    val runsEachFrame = program.triggers.any { it.kind == TriggerKind.FRAME }

    fun frame(dt: Double) {
        if (!runsEachFrame) return
        val values = listOf(Num(dt.coerceIn(0.0, MAX_FRAME_DT)))
        inTrigger = true
        inFrame = true
        try {
            for (t in program.triggers) if (t.kind == TriggerKind.FRAME) t.action.run(root, values)
        } finally {
            inTrigger = false
            inFrame = false
        }
    }

    private var inTrigger = false

    private var byDictation = false

    private var sounds = 0

    /**
     * A trigger plays only while the app or the widget's screen is showing, so nothing on the home screen makes a sound
     * on its own.
     */
    private fun sound(src: String) {
        val n = ++sounds
        if (src == "stop") return services.sound(this, null, null)
        if (inTrigger && !foreground()) return report("sound(...) in a trigger plays only while the app or screen is open")
        val scope = scope ?: return
        scope.launch {
            val (file, bytes) =
                withContext(Dispatchers.IO) {
                    when {
                        src.startsWith("https://") -> services.remoteFile(src) to null
                        src.startsWith("asset:") -> null to program.asset(src.removePrefix("asset:"))
                        else -> services.guestFile(src)?.takeIf { it.isFile } to null
                    }
                }
            if (n != sounds) return@launch
            if (file == null && bytes == null) return@launch report("sound '$src' couldn't be ${if (src.startsWith("https://")) "downloaded" else "found"}")
            services.sound(this@WidgetInstance, file, bytes) { report("sound '$src' couldn't play: $it") }
        }
    }

    fun setState(
        name: String,
        value: Value,
    ): String? {
        val i = program.globals.indexOfFirst { it.name == name }
        if (i < 0 || program.globals[i] !is Global.State) {
            val states = program.globals.filterIsInstance<Global.State>().joinToString { it.name }
            return if (i < 0) "no state '$name' (states: ${states.ifEmpty { "none" }})" else "'$name' isn't a state, so it can't be set (states: ${states.ifEmpty { "none" }})"
        }
        if ((program.globals[i] as Global.State).secret) return "'$name' is a secret, so it can't be set from outside"
        write(i, value)
        refresh()
        return null
    }

    fun showsStatusBar() = program.statusBar?.let { eval(it, root, "statusBar").truthy } ?: true

    fun frameRate(): Double {
        val ev = program.fps ?: return MAX_FPS.toDouble()
        val read = timeRead
        val n = (eval(ev, root, "fps") as? Num)?.v
        timeRead = read
        val fewest = if (program.kind == OwlKind.Wallpaper && n != null && n <= 0) 0.0 else 1.0
        return if (n == null || n.isNaN()) MAX_FPS.toDouble() else n.coerceIn(fewest, MAX_FPS.toDouble())
    }

    val standsStill get() = frameRate() == 0.0

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun unlessStill(updates: Flow<Value>): Flow<Value> = snapshotFlow { standsStill }.flatMapLatest { if (it) emptyFlow() else updates }

    fun holdsHome() = program.lock?.let { eval(it, root, "lock").truthy } == true

    fun canGoUp() = program.back?.let { eval(it, root, "back").truthy } == true

    fun goUp(): Boolean {
        if (!canGoUp()) return false
        program.onBack?.run(root, emptyList())
        return true
    }

    fun enterHint(): String? = program.enter?.let { eval(it, root, "enter").text() }

    fun barLook(): Obj? = program.bar?.let { eval(it, root, "bar") as? Obj }

    fun panelOpacity(): Float = program.opacity?.let { eval(it, root, "opacity").num()?.toFloat()?.coerceIn(0f, 1f) } ?: 0.97f

    fun submit(text: String): Boolean {
        val action = program.onSubmit ?: return false
        action.run(root, listOf(Str(text)))
        return true
    }

    fun key(key: String): Boolean {
        val action = program.onKey ?: return false
        action.run(root, listOf(Str(key)))
        return true
    }

    fun refreshNow() = refresh()

    private val terminals = HashMap<Any, EmbeddedTerminal>()

    /** The compiler allows two Browsers in a file, never in a `for` or a component, so each node has one page. */
    private val browsers = HashMap<Any, EmbeddedBrowser>()

    fun terminal(
        node: Any,
        command: String?,
        fontSize: Double?,
    ): EmbeddedTerminal {
        terminals[node]?.let { if (it.command == command && it.fontSize == fontSize) return it else it.close() }
        return services.terminal(command, fontSize).also { terminals[node] = it }
    }

    fun browser(
        node: Any,
        url: String?,
        js: Boolean,
        zoom: Double,
    ): EmbeddedBrowser {
        browsers[node]?.let {
            if (it.url == url && it.js == js && it.zoom == zoom) return it
            it.close()
        }
        return services.browser(url, js, zoom).also { browsers[node] = it }
    }

    fun owns(term: EmbeddedTerminal?) = term != null && term in terminals.values

    fun owns(b: EmbeddedBrowser?) = b != null && b in browsers.values

    @MainThread
    @CheckResult
    fun stop(): () -> Unit {
        services.sound(this, null, null)
        jobs.forEach { it.cancel() }
        jobs.clear()
        terminals.values.forEach { it.close() }
        terminals.clear()
        browsers.values.forEach { it.close() }
        browsers.clear()
        val saved = persisted.takeIf { it.isNotEmpty() }?.map { read(it) }
        val sealed = secrets.takeIf { it.isNotEmpty() }?.map { read(it) }
        return {
            saved?.let(::save)
            sealed?.let(::seal)
        }
    }

    private fun asks(g: Global.Source): (() -> List<Value>)? {
        if (g.kind != "http" || listOfNotNull(g.headers, g.pin).all { it.const != null }) return null
        return { listOf(g.headers?.let { eval(it, root, g.name) } ?: Null, g.pin?.let { eval(it, root, g.name) } ?: Null) }
    }

    private suspend fun update(
        slot: Int,
        g: Global.Source,
    ): Boolean {
        var fetched = true
        val value: Value =
            when (g.kind) {
                "clock" -> Num(Math.floor(System.currentTimeMillis() / 1000.0))
                "cmd", "http" -> {
                    val target = eval(g.arg!!, root, g.name).toString()
                    val sent = asks(g)?.invoke()
                    try {
                        val r =
                            if (g.kind == "http") {
                                val headers = g.headers?.let { eval(it, root, g.name) }.textFields()
                                val pin = g.pin?.let { eval(it, root, g.name) }.textOrNull()
                                services.http(target, headers, g.timeout, pin = pin)
                            } else {
                                services.cmd(target, g.timeout)
                            }
                        if (eval(g.arg!!, root, g.name).toString() != target || asks(g)?.invoke() != sent) return true
                        val out = if (g.json) withContext(Dispatchers.Default) { Json.parseOrText(r.out) } else Str(r.out)
                        fetched = g.kind != "http" || ok(g, r) || r.err == HTTP_TOO_BIG
                        if (g.status) {
                            Obj(mapOf("out" to out, "err" to Str(r.err), "code" to Num(r.code.toDouble()), "ok" to bool(ok(g, r))))
                        } else {
                            reportFailure(g, r)
                            out
                        }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        report("${g.name}: ${e.message}")
                        return g.kind != "http"
                    }
                }
                else ->
                    try {
                        forLevel(g.kind, services.android(g.kind.removePrefix("android.")))
                    } catch (e: RuntimeException) {
                        report("${g.name}: ${e.message ?: e}")
                        return true
                    }
            }
        write(slot, value)
        sample(g)
        return fetched
    }

    private fun ok(
        g: Global.Source,
        r: ShellResult,
    ) = if (g.kind == "http") r.code in 200..299 else r.code == 0

    private fun reportFailure(
        g: Global.Source,
        r: ShellResult,
    ) {
        when {
            g.kind == "http" -> if (!ok(g, r)) report("${g.name}: ${httpFailure(r)}")
            r.timedOut -> report("${g.name}: timed out after ${g.timeout}s; add `timeout 30s` to the source if it needs longer")
            // grep finding nothing and pacman -Qu with no updates exit non-zero without printing to stderr.
            r.code != 0 && r.err.isNotBlank() -> report("${g.name}: ${commandFailure(r)}")
        }
    }

    private fun valueOf(
        g: Global.Source,
        text: String,
    ) = if (g.json) Json.parseOrText(text) else Str(text)

    private fun set(
        slot: Int,
        g: Global.Source,
        value: Value,
    ) {
        write(slot, value)
        sample(g)
    }

    private fun sample(g: Global.Source) {
        updates.intValue++
        images.recheck(g.kind)
        program.globals.forEachIndexed { i, g ->
            if (g !is Global.Sampled) return@forEachIndexed
            val v = eval(g.of, root, g.name)
            if (v == Null) return@forEachIndexed
            if (g.prev) {
                val last = lastSample[i]
                if (last != v) {
                    write(i, last ?: Null)
                    lastSample[i] = v
                }
            } else {
                val list = (read(i) as? Lst)?.items.orEmpty()
                write(i, Lst((list + v).takeLast(g.keep)))
            }
        }
    }

    private val lastSample = HashMap<Int, Value>()

    /**
     * [v] from the source [kind] as this program may see it: a drawer written before owl 13 knows nothing of the private
     * space, and would list its apps among the personal ones, so `android.drawer` leaves them out for it.
     */
    private fun forLevel(
        kind: String,
        v: Value,
    ): Value {
        if (kind == "android.steps" && v is Obj) return stepsForLevel(v)
        if (kind != "android.drawer" || program.level >= PRIVATE_SPACE_LEVEL || v !is Obj) return v
        val apps = v.fields["apps"] as? Lst ?: return v
        return Obj(v.fields + ("apps" to Lst(apps.items.filter { (it as? Obj)?.fields?.get("profile") != Str("private") })) + ("private" to Null))
    }

    private fun stepsForLevel(v: Obj): Value {
        if (program.level < OMALAUNCHER_STEPS_LEVEL) return v
        val today = v.fields["today"]?.takeUnless { it == Null } ?: Num(0.0)
        return Obj(v.fields + ("available" to (v.fields["sensor"] ?: bool(false))) + ("today" to today))
    }

    class Kept(
        val saved: KeptFile,
        val sealed: KeptFile,
    )

    sealed interface KeptFile {
        data object Missing : KeptFile

        data object Unreadable : KeptFile

        class Read(
            val values: Map<Int, Value>,
        ) : KeptFile
    }

    companion object {
        /** The owl version that brought the private space to `android.drawer`, with privateSpace(...). */
        private const val PRIVATE_SPACE_LEVEL = 13

        private const val OMALAUNCHER_STEPS_LEVEL = 33

        @WorkerThread
        fun kept(
            program: Program,
            services: Services,
            savedFile: File?,
            secretFile: File?,
        ) = Kept(readSaved(program, savedFile), readSealed(program, services, secretFile))

        private fun readSaved(
            program: Program,
            file: File?,
        ): KeptFile {
            val found = file?.takeIf { PersistedValues.slots(program).isNotEmpty() && it.exists() } ?: return KeptFile.Missing
            val text = runCatching { found.readText() }.getOrNull() ?: return KeptFile.Unreadable
            return KeptFile.Read(PersistedValues.decode(program, text, System.currentTimeMillis() / 1000.0))
        }

        private fun readSealed(
            program: Program,
            services: Services,
            file: File?,
        ): KeptFile {
            val secrets = secretSlots(program)
            val found = file?.takeIf { secrets.isNotEmpty() && it.exists() } ?: return KeptFile.Missing
            val text = runCatching { found.readBytes() }.getOrNull()?.let(services::unseal)?.toString(Charsets.UTF_8) ?: return KeptFile.Unreadable
            val saved = (runCatching { Json.parse(text) }.getOrNull() as? Obj)?.fields ?: return KeptFile.Unreadable
            val values = HashMap<Int, Value>()
            for (i in secrets) {
                val name = program.globals[i].name
                // Sealed for other servers: the file was changed to send it elsewhere, so it's asked for again.
                if ((saved[name] as? Obj)?.fields?.get("hosts") == hosts(program, name)) (saved[name] as Obj).fields["value"]?.let { values[i] = it }
            }
            return KeptFile.Read(values)
        }

        private fun secretSlots(program: Program) = program.globals.indices.filter { (program.globals[it] as? Global.State)?.secret == true }

        private fun hosts(
            program: Program,
            name: String,
        ): Value = Lst(program.secretHosts[name].orEmpty().map { Str(it) })

        private const val SLOW_DRAW_NANOS = 4_000_000.0

        private const val NOT_STARTED = Long.MIN_VALUE

        private const val WARMUP_DRAWS = 120

        private const val MIN_RERUN_MS = 1_000L

        private const val MAX_FRAME_DT = 0.1

        private const val MAX_TRIGGER_RUNS = 10

        private const val MAX_EACH_RUNS = 100

        private const val MAX_WS_QUEUE = 256

        private const val MAX_WS_QUEUE_TEXT = 2L shl 20

        private const val WS_RETRY_MS = 1_000L
        private const val WS_MAX_RETRY_MS = 60_000L

        private const val WS_STEADY_MS = 30_000L

        private const val MAX_SPRITES = 64

        private const val RETRY_MS = 30_000L

        private const val POST_TIMEOUT_S = 30
    }
}

private fun httpFailure(r: ShellResult) = "${if (r.code > 0) "HTTP ${r.code}" else "request failed"}: ${r.err}"

private fun commandFailure(r: ShellResult) = "exit ${r.code}: ${r.err.lines().take(3).joinToString(" / ")}"

internal fun onlyWhetherPlaying(media: Value): Value = Obj((media as? Obj)?.fields.orEmpty().filterKeys { it == "available" || it == "playing" })
