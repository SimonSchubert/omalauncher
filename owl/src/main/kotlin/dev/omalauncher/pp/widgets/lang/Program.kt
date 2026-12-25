package dev.omalauncher.pp.widgets.lang

interface Host {
    fun read(slot: Int): Value

    fun write(
        slot: Int,
        value: Value,
    )

    fun theme(name: String): Int?

    /** Seconds since the widget started animating; only drawing code should read this. */
    fun time(): Double

    fun handle(statements: () -> Unit) = statements()

    fun tile(name: String): Value = Null

    fun act(
        name: String,
        args: List<Value>,
    )

    fun runInto(
        command: String,
        slot: Int,
    ) {}

    fun shortcutsInto(
        key: String,
        slot: Int,
    ) {}

    fun pasteInto(slot: Int) {}

    fun pickImagesInto(
        slot: Int,
        many: Boolean,
    ) {}

    fun post(
        url: String,
        body: Value,
        headers: Map<String, String>,
        slot: Int?,
        method: String,
        pin: String?,
    ) {}

    fun send(
        slot: Int,
        message: Value,
    ) {}

    /** `intent(...)` or `broadcast(...)`: starts another app's activity or sends a broadcast, as [spec] says. */
    fun intent(spec: IntentSpec) {}

    val budget: Budget

    fun report(message: String) {}
}

interface TurnLimit {
    fun enter()

    fun leave()
}

class Budget(
    private val limit: Int = 200_000,
    /** Each match gives up after half a second, but a map of them held the main thread past Android's five-second ANR. */
    private val regexNanos: Long = 1_000_000_000L,
    private val turn: TurnLimit? = null,
) {
    private var steps = 0
    private val depthOnThread = ThreadLocal.withInitial { IntArray(1) }
    private var regexLeft = 0L

    private fun start(): IntArray {
        val depth = depthOnThread.get()
        if (depth[0] == 0) turn?.enter()
        if (depth[0]++ == 0) {
            steps = 0
            regexLeft = regexNanos
        }
        return depth
    }

    private fun end(depth: IntArray) {
        if (--depth[0] == 0) turn?.leave()
    }

    fun <T> run(block: () -> T): T {
        val depth = start()
        try {
            return block()
        } finally {
            end(depth)
        }
    }

    fun eval(
        ev: Ev,
        env: Env,
    ): Value {
        val depth = start()
        try {
            return ev(env)
        } finally {
            end(depth)
        }
    }

    fun regexLeft(): Long = if (depthOnThread.get()[0] == 0) Long.MAX_VALUE else regexLeft

    fun regexSpent(nanos: Long) {
        if (depthOnThread.get()[0] > 0) regexLeft -= nanos
    }

    fun tick(n: Int = 1) {
        steps += n
        if (steps > limit) throw WidgetError("too much work in one update (over $limit steps)")
    }
}

class Env(
    val host: Host,
    val parent: Env?,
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
            is Ev -> s(e).also { @Suppress("UNCHECKED_CAST") (e.slots as Array<Any?>)[index] = it }
            else -> @Suppress("UNCHECKED_CAST") (s as () -> Value)()
        }
    }

    fun child(vararg values: Value) = Env(host, this, values)

    fun childLazy(slots: Array<() -> Value>) = Env(host, this, slots)

    fun lets(values: List<Ev>) = Env(host, this, Array<Any?>(values.size) { values[it] })

    companion object {
        private val NONE = emptyArray<Any?>()

        fun root(host: Host) = Env(host, null, NONE)
    }
}

class Ev internal constructor(
    val const: Value?,
    private val f: (Env) -> Value,
    internal val fast: Fast?,
    private val slow: Ev? = null,
) {
    constructor(const: Value?, f: (Env) -> Value) : this(const, f, null)

    var items: List<Ev>? = null
        internal set

    operator fun invoke(env: Env): Value = const ?: f(env)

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

internal fun interface Fast {
    fun of(env: Env): Double
}

class Action(
    val params: List<String>,
    val run: (Env, List<Value>) -> Unit,
)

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

    class For(
        val list: Ev,
        val key: Ev?,
        val body: List<WNode>,
        override val pos: Int,
    ) : WNode

    class Lets(
        val values: List<Ev>,
        val children: List<WNode>,
        override val pos: Int,
    ) : WNode

    class Use(
        val component: String,
        val args: List<Ev>,
        val wrapper: Map<String, Ev>,
        val body: List<WNode>,
        override val pos: Int,
    ) : WNode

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
        val status: Boolean = false,
        val headers: Ev? = null,
        val optional: Boolean = false,
        val pin: Ev? = null,
    ) : Global

    class State(
        override val name: String,
        val init: Ev,
        val persist: Boolean = false,
        /** `secret`: saved across restarts encrypted, apart from [persist]'s values; it only goes into requests. */
        val secret: Boolean = false,
    ) : Global

    class Let(
        override val name: String,
        val value: Ev,
    ) : Global

    class Sampled(
        override val name: String,
        val of: Ev,
        val keep: Int,
        val prev: Boolean,
        val persist: Boolean = false,
    ) : Global

    class Asset(
        override val name: String,
        val bytes: ByteArray,
    ) : Global {
        val value = Str("asset:$name")
    }
}

enum class TriggerKind(
    val word: String,
) {
    EVERY("every"),
    AT("at"),
    WHEN("when"),
    ON("on"),

    FRAME("every frame"),
    ;

    companion object {
        fun of(word: String) = entries.first { it.word == word }
    }
}

class Trigger(
    val kind: TriggerKind,
    val expr: Ev,
    val action: Action,
    val pos: Int,
    val first: Boolean = false,
    /**
     * `on said.final` for a `source said = android.speech`: runs as a dictation ends, with what was heard, and may
     * type it with typeText and pressKey, which other triggers can't (see WidgetInstance).
     */
    val dictation: Boolean = false,
    /**
     * `on feed each { }`: the slot of the ws(...) source whose every message runs it, in the order they came,
     * repeats too, with `value` the message; it watches nothing else (see WidgetInstance). For a broadcast(...)
     * source, every broadcast it hears.
     */
    val each: Int? = null,
)

class Program(
    val name: String,
    val meta: Map<String, Value>,
    val level: Int,
    /** Only owl 27 or later: an older file stays left to right on every phone, as it was made. */
    val rtl: Boolean = false,
    val size: Pair<Int, Int>? = null,
    val minSize: Pair<Int, Int> = 1 to 1,
    val statusBar: Ev? = null,
    val lock: Ev? = null,
    val fps: Ev? = null,
    val page: Int = 1,
    val order: Int = 0,
    val padding: Double = 12.0,
    val background: Ev? = null,
    val globals: List<Global>,
    val root: List<WNode> = emptyList(),
    val screen: List<WNode>? = null,
    val screenTitle: Ev? = null,
    val back: Ev? = null,
    val onBack: Action? = null,
    val edge: Boolean = false,
    val onSubmit: Action? = null,
    val onKey: Action? = null,
    val enter: Ev? = null,
    val opacity: Ev? = null,
    val keyboard: Boolean = true,
    val bar: Ev? = null,
    val onTap: Action? = null,
    val triggers: List<Trigger>,
    val commands: List<String>,
    /** Each `secret` state's servers, sorted: its sealed value is kept only while these stay the same. */
    val secretHosts: Map<String, List<String>> = emptyMap(),
    val requires: Map<String, List<String>>,
    val needsLinux: Boolean,
    val programs: Set<String>,
    val animated: Boolean,
    val terminal: Boolean = false,
    val browser: Boolean = false,
    val shaders: List<String?> = emptyList(),
    val nodeCount: Int,
    val kind: OwlKind = OwlKind.Widget,
    val icon: String? = null,
    val iconImage: ByteArray? = null,
    val warnings: List<String> = emptyList(),
) {
    val iconKey: String? by lazy { icon ?: iconImage?.let { "image:" + it.contentHashCode() } }

    val isFace get() = kind == OwlKind.Face

    fun asset(name: String): ByteArray? = (globals.firstOrNull { it.name == name } as? Global.Asset)?.bytes
}
