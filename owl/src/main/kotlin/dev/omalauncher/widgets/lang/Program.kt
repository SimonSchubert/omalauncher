package dev.omalauncher.widgets.lang

/**
 * What a running widget provides to compiled code: its global slots (sources,
 * state, lets), theme colors, the animation clock and actions. Implemented by
 * the runtime; tests use a plain map.
 */
interface Host {
    fun read(slot: Int): Value

    fun write(
        slot: Int,
        value: Value,
    )

    /** ARGB of a theme color, for built-ins that need real colors (mix, alpha). */
    fun theme(name: String): Int?

    /** Seconds since the widget started animating; only drawing code should read this. */
    fun time(): Double

    /**
     * The tile's size: cols and rows in grid cells, tileWidth and tileHeight in dp; null until it's laid out.
     * Also screenWidth and screenHeight (its screen's size), screenInset (how much of its bottom the
     * navigation bar covers, for an app with `edge` and a face, or the keyboard while a face's field has it), screenTop (how
     * much of an app's top a camera cutout covers, with `statusBar: false`), linux: whether Linux is installed and running,
     * corners: the launcher's corner style as a radius scale, 0 (edge), 0.5 (soft) or 1 (round), and gapsIn, gapsOut and
     * borderWidth: its widgets' gaps and border width in dp, in a keybar the extra keys' own gapsOut and borderWidth, and
     * tileOpacity and tileFrost: how much its widgets cover the wallpaper, 0 to 1, and how much they blur it in dp, 0 without frost.
     */
    fun tile(name: String): Value = Null

    fun act(
        name: String,
        args: List<Value>,
    )

    /** `x = run("...")` in a handler: runs [command] and writes its output to [slot] when it finishes. */
    fun runInto(
        command: String,
        slot: Int,
    ) {}

    /** `s = shortcuts(key)` in a handler: the app's shortcuts, as its long-press menu offers them, go into [slot] when they've loaded. */
    fun shortcutsInto(
        key: String,
        slot: Int,
    ) {}

    /** `a = activities(pkg)` in a handler: the package's declared activities go into [slot] when they've loaded (owl 30). */
    fun activitiesInto(
        pkg: String,
        slot: Int,
    ) {}

    /**
     * `post(url, body, headers)` in a handler: an HTTP POST, with a map or list [body] sent as JSON. With a
     * [slot] (`x = post(...)`), the answer goes there as `{code, ok, out}` when it arrives. [method] is
     * POST, or `method:`'s PUT, PATCH or DELETE, and [pin] is `pin:`'s certificate hash.
     */
    fun post(
        url: String,
        body: Value,
        headers: Map<String, String>,
        slot: Int?,
        method: String,
        pin: String?,
    ) {}

    /** `send(source, message)`: [message] on the connection of the ws(...) source in [slot], a map or list as JSON. */
    fun send(
        slot: Int,
        message: Value,
    ) {}

    val budget: Budget

    /** A problem at run time, shown to the widget's author; never thrown. */
    fun report(message: String) {}
}

/** Caps the work of one evaluation, so a widget can't freeze the launcher with nested maps over big lists. */
class Budget(
    private val limit: Int = 200_000,
    /**
     * What match() and matchAll() may wait for in all, in one evaluation. Each gives up after half a second on its
     * own, but a map of matches that each took a little under that held the main thread past Android's five seconds.
     */
    private val regexNanos: Long = 1_000_000_000L,
) {
    private var steps = 0
    private var depth = 0
    private var regexLeft = 0L

    private fun start() {
        if (depth++ == 0) {
            steps = 0
            regexLeft = regexNanos
        }
    }

    fun <T> run(block: () -> T): T {
        start()
        try {
            return block()
        } finally {
            depth--
        }
    }

    /** run { ev(env) } without a closure: it wraps every binding read and Canvas argument, per frame. */
    fun eval(
        ev: Ev,
        env: Env,
    ): Value {
        start()
        try {
            return ev(env)
        } finally {
            depth--
        }
    }

    /** Nanoseconds the regexes of this evaluation may still take; outside one (folding at compile time) there's no limit but each match's own. */
    fun regexLeft(): Long = if (depth == 0) Long.MAX_VALUE else regexLeft

    fun regexSpent(nanos: Long) {
        if (depth > 0) regexLeft -= nanos
    }

    fun tick(n: Int = 1) {
        steps += n
        if (steps > limit) throw WidgetError("too much work in one update (over $limit steps)")
    }
}

/** A frame of local variables; lookups are resolved to (depth, index) at compile time. */
class Env(
    val host: Host,
    val parent: Env?,
    /**
     * Each slot is a [Value]; or a `() -> Value`, called on every read (in
     * composition, where it reads derived states); or an [Ev] evaluated in
     * this frame on first read and kept, like a Canvas's lets once per draw.
     */
    val slots: Array<out Any?>,
) {
    fun local(
        depth: Int,
        index: Int,
    ): Value {
        var e = this
        repeat(depth) { e = e.parent!! }
        return when (val s = e.slots[index]) {
            is Value -> s
            // Only frames from lets() hold an Ev, and their array is an Array<Any?>.
            is Ev -> s(e).also { @Suppress("UNCHECKED_CAST") (e.slots as Array<Any?>)[index] = it }
            else -> @Suppress("UNCHECKED_CAST") (s as () -> Value)()
        }
    }

    fun child(vararg values: Value) = Env(host, this, values)

    fun childLazy(slots: Array<() -> Value>) = Env(host, this, slots)

    /** A frame of [values], each evaluated in it on first read and then kept; see [slots]. */
    fun lets(values: List<Ev>) = Env(host, this, Array<Any?>(values.size) { values[it] })

    companion object {
        private val NONE = emptyArray<Any?>()

        fun root(host: Host) = Env(host, null, NONE)
    }
}

/** A compiled expression. [const] is set when it doesn't depend on anything, so the renderer can skip tracking it. */
class Ev internal constructor(
    val const: Value?,
    private val f: (Env) -> Value,
    /**
     * Arithmetic on plain doubles, without a Num for every step. Gives the
     * number [invoke] would, or NaN: an input wasn't a number (null, text, a
     * list) or the result is NaN, and the caller evaluates the general way
     * instead. NaN rather than an exception, which would cost more than the
     * boxing saved in a Canvas that draws a value still loading every frame.
     */
    internal val fast: Fast?,
    /** What [invoke] falls back to when [fast] gives NaN; [num] goes straight to it rather than through [fast] again. */
    private val slow: Ev? = null,
) {
    constructor(const: Value?, f: (Env) -> Value) : this(const, f, null)

    /**
     * A list literal's items, when it isn't constant: whoever wants them one at a time, like a model's at: [x, y, z]
     * every frame, can read them without building the list.
     */
    var items: List<Ev>? = null
        internal set

    operator fun invoke(env: Env): Value = const ?: f(env)

    /** The value as a number, as [Value.num] gives it, or [default]; arithmetic doesn't box on the way. */
    fun num(
        env: Env,
        default: Double,
    ): Double {
        if (fast != null) {
            val d = fast.of(env)
            if (!d.isNaN()) return d
            if (slow != null) return slow(env).let { if (it is Num) it.v else it.num() ?: default }
        }
        val v = invoke(env)
        return if (v is Num) v.v else v.num() ?: default
    }

    companion object {
        fun of(v: Value) = Ev(v, { v }, (v as? Num)?.let { n -> Fast { n.v } })
    }
}

/**
 * A compiled expression's numeric form; see [Ev.fast]. NaN in gives NaN out,
 * so "not a number" can't turn into one. Not a (Env) -> Double, which would
 * box its result.
 */
internal fun interface Fast {
    fun of(env: Env): Double
}

/** A compiled handler; [params] are the names the event binds (x, y, dx, dy). */
class Action(
    val params: List<String>,
    val run: (Env, List<Value>) -> Unit,
)

/** The widget tree after compilation. */
sealed interface WNode {
    val pos: Int

    class Element(
        val kind: String,
        val props: Map<String, Ev>,
        val handlers: Map<String, Action>,
        val animations: Map<String, Ev>,
        val children: List<WNode>,
        override val pos: Int,
    ) : WNode

    class If(
        val cond: Ev,
        val then: List<WNode>,
        val orElse: List<WNode>,
        override val pos: Int,
    ) : WNode

    /** Each element gets a frame of [item, index]. */
    class For(
        val list: Ev,
        val key: Ev?,
        val body: List<WNode>,
        override val pos: Int,
    ) : WNode

    /** Local `let`s: one frame for [children], each slot evaluated on read. */
    class Lets(
        val values: List<Ev>,
        val children: List<WNode>,
        override val pos: Int,
    ) : WNode

    /** A component instance: a frame of its parameters (evaluated in the caller) around its body. */
    class Use(
        val component: String,
        val args: List<Ev>,
        val wrapper: Map<String, Ev>,
        val body: List<WNode>,
        override val pos: Int,
    ) : WNode

    /** A Canvas drawing call; [children] for transforms like rotate(...) { }. */
    class Draw(
        val op: String,
        val args: List<Ev>,
        val named: Map<String, Ev>,
        val children: List<WNode>?,
        override val pos: Int,
    ) : WNode
}

sealed interface Global {
    val name: String

    class Source(
        override val name: String,
        val kind: String,
        val arg: Ev?,
        val every: Double,
        val json: Boolean,
        val timeout: Int,
        /** cmd(...) status: {out, err, code, ok}, and failures aren't reported. */
        val status: Boolean = false,
        /** http(url, headers): the request headers, a map. */
        val headers: Ev? = null,
        /** cmd, stream or file that runs only while Linux is installed, and stays null until then. */
        val optional: Boolean = false,
        /** http(..., pin: "…") or ws(..., pin: "…"): the SHA-256 of the only certificate the server may show. */
        val pin: Ev? = null,
    ) : Global

    class State(
        override val name: String,
        val init: Ev,
        /** Saved across restarts. */
        val persist: Boolean = false,
        /** `secret`: saved across restarts encrypted, apart from [persist]'s values; it only goes into requests. */
        val secret: Boolean = false,
    ) : Global

    class Let(
        override val name: String,
        val value: Ev,
    ) : Global

    /** history(x, n) / prev(x): sampled each time a source updates. */
    class Sampled(
        override val name: String,
        val of: Ev,
        val keep: Int,
        /** prev(x): the sample before the latest, instead of the list. */
        val prev: Boolean,
        /** history(...) persist: saved across restarts. */
        val persist: Boolean = false,
    ) : Global

    class Asset(
        override val name: String,
        val bytes: ByteArray,
    ) : Global {
        /** What the asset's name reads as: an image, font or sound source the app looks up by name. */
        val value = Str("asset:$name")
    }
}

/**
 * Statements that run without a touch: `every` on an interval while the page
 * is live, `at` when the clock reaches a Unix time, `when` each time a
 * condition turns true, `on` each time a value changes (with `value` and `old`).
 */
/** What a trigger reacts to, by the word that starts it. */
enum class TriggerKind(
    val word: String,
) {
    EVERY("every"),
    AT("at"),
    WHEN("when"),
    ON("on"),

    /** `every frame { }` (owl 21): each frame the widget draws while it shows, with `dt`; run by the frame clock. */
    FRAME("every frame"),
    ;

    companion object {
        fun of(word: String) = entries.first { it.word == word }
    }
}

class Trigger(
    val kind: TriggerKind,
    /** The condition, time or value; for `every`, the interval in seconds. */
    val expr: Ev,
    val action: Action,
    val pos: Int,
    /** `on x first`: also for x's first value, with `old` null. */
    val first: Boolean = false,
    /**
     * `on said.final` for a `source said = android.speech`: runs as a dictation ends, with what was heard, and may
     * type it with typeText and pressKey, which other triggers can't (see WidgetInstance).
     */
    val dictation: Boolean = false,
    /**
     * `on feed each { }`: the slot of the ws(...) source whose every message runs it, in the order they came,
     * repeats too, with `value` the message; it watches nothing else (see WidgetInstance).
     */
    val each: Int? = null,
)

class Program(
    val name: String,
    val meta: Map<String, Value>,
    /** The owl language version it needs; see [Compiler.LEVEL]. */
    val level: Int,
    /**
     * Its nodes run right to left: `start` is the right side, a Row's first child the rightmost. Only a file of owl 27
     * or later whose `strings` has a set for the phone's language, one written right to left; any other stays left to
     * right on every phone, as it was made.
     */
    val rtl: Boolean = false,
    /** The tile's: an app has none of these. */
    val size: Pair<Int, Int>? = null,
    val minSize: Pair<Int, Int> = 1 to 1,
    /** A face's or an app's `statusBar`: while false, the status bar hides as it shows; null keeps it. */
    val statusBar: Ev? = null,
    /** A widget's or a face's `lock`: while it holds and the tile shows, the home screen holds still; null never does. */
    val lock: Ev? = null,
    /** `fps`: how many frames a second its `time` animation gets, from 1 to [MAX_FPS]; null is [MAX_FPS]. */
    val fps: Ev? = null,
    val page: Int = 1,
    val order: Int = 0,
    /** Tile padding in dp, and an optional tile background. */
    val padding: Double = 12.0,
    val background: Ev? = null,
    val globals: List<Global>,
    val root: List<WNode> = emptyList(),
    /** The screen { } block: a full-screen view over the same globals, opened with screen(). */
    val screen: List<WNode>? = null,
    val screenTitle: Ev? = null,
    /** An app's `back`: while true, the frame shows a back chevron and Back runs [onBack] instead of closing it. */
    val back: Ev? = null,
    val onBack: Action? = null,
    /** An app's `edge`: its view runs on under the navigation bar, which `screenInset` measures. A face's: its nodes run on under the status bar and a camera cutout, which `screenTop`, `screenLeft` and `screenRight` measure. */
    val edge: Boolean = false,
    /** A panel's `onSubmit`: Enter in the prompt bar while it's open, with what's typed as `value`. */
    val onSubmit: Action? = null,
    /** A panel's `onKey`: up, down, tab or shift-tab pressed in the prompt bar while it's open, as `value`. */
    val onKey: Action? = null,
    /** A panel's `enter`: what the prompt bar says Enter does while it's open, like "▸ open". */
    val enter: Ev? = null,
    /** A panel's `opacity`: how much the backdrop the launcher draws behind it covers home, 0 to 1; null for the default. */
    val opacity: Ev? = null,
    /** A panel's `keyboard`: whether the keyboard comes up as it opens above the prompt bar; false leaves it down until the bar is tapped. */
    val keyboard: Boolean = true,
    val onTap: Action? = null,
    val triggers: List<Trigger>,
    /** Shell commands this widget can run, known without running it; for reviewing shared widgets. */
    val commands: List<String>,
    /** Each `secret` state's servers, sorted: its sealed value is kept only while these stay the same. */
    val secretHosts: Map<String, List<String>> = emptyMap(),
    /** Declared dependencies: package manager -> package names, e.g. pacman -> [jq, curl]. */
    val requires: Map<String, List<String>>,
    /**
     * Runs commands in the guest or declares packages, so it can't work without Linux.
     * `optional` sources and terminal(...) or app(...) taps don't count: without Linux
     * the sources wait and a tap offers to install it.
     */
    val needsLinux: Boolean,
    /** Programs the widget's fixed commands appear to run (a heuristic), to catch undeclared dependencies. */
    val programs: Set<String>,
    /** Reads `time`, so it needs a frame clock while visible. */
    val animated: Boolean,
    /** Has a Terminal node. */
    val terminal: Boolean = false,
    /** Has a Browser node: a web view in the tile, which keeps running while the widget shows. */
    val browser: Boolean = false,
    /** Each text a Shader's code can be (see Compiler's shaderTexts), null for one worked out while the widget runs: what the store checks the GPU work of. */
    val shaders: List<String?> = emptyList(),
    val nodeCount: Int,
    /** A tile or an app; for an app [screen] is the whole view and [root] is empty. */
    val kind: OwlKind = OwlKind.Widget,
    /** An app's icon for the drawer and home, when `icon:` holds an SVG. */
    val icon: String? = null,
    /** An app's icon, when `icon:` names an `asset` (a PNG or other image) instead. */
    val iconImage: ByteArray? = null,
    /** What compiles but is likely wrong, one line each with its line:col, for owl-check: a URL value not put through enc(). */
    val warnings: List<String> = emptyList(),
) {
    /** [icon] or [iconImage] as a cache key, hashed once: the launcher looks icons up on every recomposition. */
    val iconKey: String? by lazy { icon ?: iconImage?.let { "image:" + it.contentHashCode() } }

    /** A face (`face "…" { }`): it is its home page, the whole screen with no frame, and nothing else goes on it. */
    val isFace get() = kind == OwlKind.Face

    /** The bytes of the `asset` named [name], if there is one. */
    fun asset(name: String): ByteArray? = (globals.firstOrNull { it.name == name } as? Global.Asset)?.bytes
}
