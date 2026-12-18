package dev.omalauncher.linux

import dev.omalauncher.linux.PhoneBridge.Answer
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ScreenApp(
    val pkg: String,
    val label: String,
)

data class ScreenNode(
    val role: String,
    val text: String,
    val desc: String,
    val res: String,
    val bounds: List<Int>,
    val click: Boolean = false,
    val edit: Boolean = false,
    val scroll: Boolean = false,
    val checked: Boolean? = null,
    val selected: Boolean = false,
    val focused: Boolean = false,
    val label: String = "",
    val state: String = "",
    val disabled: Boolean = false,
) {
    val said: List<String> get() = listOf(text, desc, label).filter { it.isNotEmpty() }
}

data class ScreenView(
    val app: ScreenApp,
    val width: Int,
    val height: Int,
    val keyboard: Boolean,
    val nodes: List<ScreenNode>,
) {
    fun json(): Value =
        Obj(
            mapOf(
                "app" to Str(app.pkg),
                "label" to Str(app.label),
                "width" to Num(width.toDouble()),
                "height" to Num(height.toDouble()),
                "keyboard" to bool(keyboard),
                "nodes" to Lst(nodes.mapIndexed { i, n -> n.json(i) }),
            ),
        )
}

internal fun ScreenNode.json(id: Int): Value =
    Obj(
        buildMap {
            put("id", Num(id.toDouble()))
            put("role", Str(role))
            if (text.isNotEmpty()) put("text", Str(text))
            if (desc.isNotEmpty() && desc != text) put("desc", Str(desc))
            if (label.isNotEmpty() && label != text && label != desc) put("label", Str(label))
            if (state.isNotEmpty()) put("state", Str(state))
            if (res.isNotEmpty()) put("res", Str(res))
            put("bounds", Lst(bounds.map { Num(it.toDouble()) }))
            if (click) put("click", bool(true))
            if (edit) put("edit", bool(true))
            if (scroll) put("scroll", bool(true))
            checked?.let { put("checked", bool(it)) }
            if (selected) put("selected", bool(true))
            if (focused) put("focused", bool(true))
            if (disabled) put("disabled", bool(true))
        },
    )

enum class ScrollWay { Up, Down, Left, Right }

enum class ScreenKey { Enter, Tab, Backspace, Delete, Escape, Space, Up, Down, Left, Right, Home, End, PageUp, PageDown }

class ScreenShot(
    val png: ByteArray,
    val width: Int,
    val height: Int,
)

interface ScreenControl {
    fun locked(): Boolean

    suspend fun aside()

    suspend fun read(): ScreenView?

    fun hidden(): String?

    suspend fun shot(): ScreenShot?

    fun nodeApp(id: Int): ScreenApp?

    fun appAt(
        x: Int,
        y: Int,
    ): ScreenApp?

    suspend fun inputApp(): ScreenApp?

    suspend fun tap(id: Int): Boolean

    suspend fun tap(
        x: Int,
        y: Int,
    ): Boolean

    suspend fun hold(id: Int): Boolean

    suspend fun hold(
        x: Int,
        y: Int,
    ): Boolean

    suspend fun open(target: String): String?

    fun scrollApp(id: Int?): ScreenApp?

    suspend fun scroll(
        id: Int?,
        way: ScrollWay,
    ): Boolean

    suspend fun swipe(
        from: Pair<Int, Int>,
        to: Pair<Int, Int>,
        ms: Long,
    ): Boolean

    fun type(text: String): Boolean

    fun fill(text: String): Boolean

    fun key(key: ScreenKey): Boolean?

    fun back(): Boolean

    fun home(): Boolean

    suspend fun settle()
}

enum class ScreenAnswer { Yes, No, Unanswered, NotAsked }

fun interface ScreenConsent {
    suspend fun ask(app: ScreenApp): ScreenAnswer
}

class ScreenCommands(
    private val declared: Boolean,
    private val control: () -> ScreenControl?,
    private val consent: ScreenConsent,
    private val save: (path: String, png: ByteArray) -> String?,
    private val now: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val oneAtATime = Mutex()

    internal suspend fun run(args: List<String>): Answer = oneAtATime.withLock { runAlone(args) }

    private suspend fun runAlone(args: List<String>): Answer {
        val word = args.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "dump"
        if (word !in WORDS) return Answer.Usage("screen: one of ${WORDS.joinToString(", ")}")
        if (!declared) return Answer.Error(NOT_HERE)
        val c = control() ?: return Answer.Denied(OFF)
        if (c.locked()) return Answer.Error(LOCKED)
        c.aside()
        val rest = args.drop(1)
        return when (word) {
            "dump" -> if (rest.isNotEmpty()) Answer.Usage("screen dump: no arguments") else c.read()?.let { Answer.Ok(it.json()) } ?: Answer.Error(unread(c))
            "shot" -> shot(c, rest)
            "open" -> open(c, rest)
            "tap" -> press(c, rest, "tap", { c.tap(it) }) { x, y -> c.tap(x, y) }
            "hold" -> press(c, rest, "hold", { c.hold(it) }) { x, y -> c.hold(x, y) }
            "scroll" -> scroll(c, rest)
            "swipe" -> swipe(c, rest)
            "type" -> text(c, rest, "type") { c.type(it) }
            "fill" -> text(c, rest, "fill") { c.fill(it) }
            "key" -> key(c, rest)
            "enter" -> key(c, listOf("enter") + rest)
            "wait" -> wait(c, rest)
            "back" -> global(rest) { c.back() }
            "home" -> global(rest) { c.home() }
            else -> Answer.Usage("screen: $word")
        }.also { if (word in ACTS && it is Answer.Ok) c.settle() }
    }

    private suspend fun shot(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        if (rest.size > 1) return Answer.Usage("screen shot [file]")
        val path = rest.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "/tmp/screen-${now()}.png"
        val picture = c.shot() ?: return Answer.Error("Android gave no screenshot (Android 11 or later takes them)")
        val written = save(path, picture.png) ?: return Answer.Error("screen shot: can't write $path")
        return Answer.Ok(Obj(mapOf("path" to Str(written), "width" to Num(picture.width.toDouble()), "height" to Num(picture.height.toDouble()))))
    }

    private suspend fun open(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val target = rest.singleOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return Answer.Usage(OPEN_USAGE)
        return c.open(target)?.let { Answer.Error(it) } ?: Answer.Ok(null)
    }

    private suspend fun press(
        c: ScreenControl,
        rest: List<String>,
        word: String,
        onNode: suspend (Int) -> Boolean,
        onPoint: suspend (Int, Int) -> Boolean,
    ): Answer {
        val usage = "screen $word <id> | <x> <y> | <text> | text <text>: a node's id from the last dump, a point in pixels, or the text on it (text 7 for a button that says 7: a number alone is an id)"
        val first = rest.firstOrNull() ?: return Answer.Usage(usage)
        val labelled = rest.size == 2 && first == "text"
        if (rest.size == 2 && !labelled) {
            val (x, y) = rest.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return Answer.Usage(usage) }
            return act(c, { c.appAt(x, y) }, c.hidden()?.let(::withheld) ?: "nothing at $x,$y") { onPoint(x, y) }
        }
        val named = rest.last()
        if (rest.size > 2 || named.isBlank()) return Answer.Usage(usage)
        val id =
            named.takeUnless { labelled }?.toIntOrNull()?.let { it.takeIf { n -> n >= 0 } ?: return Answer.Usage(usage) }
                ?: when (val found = find(c.read() ?: return Answer.Error(unread(c)), named, clickable = true)) {
                    is Found.One -> found.id
                    is Found.Many -> return Answer.Error("several nodes say \"$named\": ${found.list}; $word one by its id")
                    Found.None -> return Answer.Error("nothing on the screen says \"$named\"")
                }
        return act(c, { c.nodeApp(id) }, STALE) { onNode(id) }
    }

    private suspend fun wait(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        if (rest.size !in 1..2 || rest[0].isBlank()) return Answer.Usage(WAIT_USAGE)
        val seconds = rest.getOrNull(1)?.let { it.toIntOrNull()?.takeIf { s -> s in 1..WAIT_MAX_S } ?: return Answer.Usage(WAIT_USAGE) } ?: WAIT_S
        val until = now() + seconds * 1000L
        while (true) {
            if (c.locked()) return Answer.Error(LOCKED)
            val view = c.read()
            if (view != null) {
                val found = find(view, rest[0], clickable = false)
                val id = (found as? Found.One)?.id ?: (found as? Found.Many)?.ids?.first()
                if (id != null) return Answer.Ok(view.nodes[id].json(id))
            }
            if (now() >= until) return Answer.Error(c.hidden()?.takeIf { view == null }?.let(::withheld) ?: "nothing said \"${rest[0]}\" within $seconds s")
            sleep(WAIT_STEP_MS)
        }
    }

    private fun unread(c: ScreenControl) = c.hidden()?.let(::withheld) ?: NOTHING

    private fun withheld(title: String) =
        "the window in front${if (title.isEmpty()) "" else " (\"$title\")"} keeps its contents from agents, as Android's permission dialogs do; " +
            "only the user can answer it, so ask them"

    private sealed interface Found {
        data object None : Found

        data class One(
            val id: Int,
        ) : Found

        data class Many(
            val ids: List<Int>,
            val list: String,
        ) : Found
    }

    private fun find(
        view: ScreenView,
        text: String,
        clickable: Boolean,
    ): Found {
        val want = text.trim()
        val nodes = view.nodes.withIndex()
        var hits = nodes.filter { (_, n) -> n.said.any { it.equals(want, true) } }
        if (hits.isEmpty()) {
            hits = nodes.filter { (_, n) -> n.said.any { it.contains(want, true) } }
            hits.filterNot { it.value.scroll }.takeIf { it.isNotEmpty() }?.let { hits = it }
            hits = hits.sortedBy { hit -> hit.value.said.minOf { it.length } }
        }
        if (clickable && hits.size > 1) hits.filter { it.value.click || it.value.edit }.takeIf { it.isNotEmpty() }?.let { hits = it }
        return when (hits.size) {
            0 -> Found.None
            1 -> Found.One(hits[0].index)
            else -> Found.Many(hits.map { it.index }, hits.take(MAX_LISTED).joinToString(", ") { (i, n) -> "$i \"${n.said.first().take(40)}\"" })
        }
    }

    private suspend fun scroll(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val way = ScrollWay.entries.firstOrNull { it.name.lowercase() == rest.firstOrNull() } ?: return Answer.Usage(SCROLL_USAGE)
        if (rest.size > 2) return Answer.Usage(SCROLL_USAGE)
        val id = rest.getOrNull(1)?.let { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return Answer.Usage(SCROLL_USAGE) }
        val missing = if (id == null) "nothing on the screen scrolls" else "node $id doesn't scroll, nor anything around it; ${STALE.substringAfter("; ")}"
        return act(c, { c.scrollApp(id) }, missing, "it doesn't scroll further ${way.name.lowercase()}") { c.scroll(id, way) }
    }

    private suspend fun swipe(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        if (rest.size !in 4..5) return Answer.Usage(SWIPE_USAGE)
        val n = rest.map { it.toIntOrNull()?.takeIf { v -> v >= 0 } ?: return Answer.Usage(SWIPE_USAGE) }
        val ms = n.getOrNull(4)?.toLong() ?: SWIPE_MS
        if (ms !in SWIPE_MIN_MS..SWIPE_MAX_MS) return Answer.Usage("screen swipe: the time is $SWIPE_MIN_MS to $SWIPE_MAX_MS ms")
        return act(c, { c.appAt(n[0], n[1]) }, "nothing at ${n[0]},${n[1]}") { c.swipe(n[0] to n[1], n[2] to n[3], ms) }
    }

    private suspend fun text(
        c: ScreenControl,
        rest: List<String>,
        word: String,
        action: (String) -> Boolean,
    ): Answer {
        val text = rest.singleOrNull() ?: return Answer.Usage("screen $word <text>: one word, quoted when it has spaces")
        return act(c, { c.inputApp() }, NO_FIELD) { action(text) }
    }

    private suspend fun key(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val key = ScreenKey.entries.firstOrNull { it.name.lowercase() == rest.firstOrNull() } ?: return Answer.Usage(KEY_USAGE)
        if (rest.size > 1) return Answer.Usage(KEY_USAGE)
        var unsupported = false
        val answer =
            act(c, { c.inputApp() }, NO_FIELD) {
                val sent = c.key(key)
                unsupported = sent == null
                sent == true
            }
        val needs = if (key == ScreenKey.Enter) 11 else 13
        return if (unsupported) Answer.Error("Android $needs or later sends ${key.name.lowercase()}; this phone is older") else answer
    }

    private suspend fun act(
        c: ScreenControl,
        target: suspend () -> ScreenApp?,
        missing: String,
        refused: String? = null,
        action: suspend () -> Boolean,
    ): Answer {
        val app = target() ?: return Answer.Error(missing)
        when (consent.ask(app)) {
            ScreenAnswer.Yes -> Unit
            ScreenAnswer.No -> return Answer.Denied("the user was asked and said no to you using ${app.label}")
            ScreenAnswer.Unanswered -> return Answer.Denied("the user was asked whether you may use ${app.label} and didn't answer in time; the next try asks again")
            ScreenAnswer.NotAsked -> return Answer.Denied(OFF)
        }
        if (c.locked()) return Answer.Error(LOCKED)
        if (target()?.pkg != app.pkg) return Answer.Error(MOVED)
        return if (action()) Answer.Ok(null) else Answer.Error(refused ?: "${app.label} didn't take it")
    }

    private fun global(
        rest: List<String>,
        action: () -> Boolean,
    ): Answer {
        if (rest.isNotEmpty()) return Answer.Usage("screen: too many arguments")
        return if (action()) Answer.Ok(null) else Answer.Error("Android didn't take it")
    }

    companion object {
        val WORDS = listOf("dump", "shot", "open", "tap", "hold", "scroll", "swipe", "type", "fill", "key", "enter", "wait", "back", "home")
        private val ACTS = setOf("open", "tap", "hold", "scroll", "swipe", "type", "fill", "key", "enter", "back", "home")
        private const val WAIT_S = 10
        private const val WAIT_MAX_S = 120
        private const val OPEN_USAGE = "screen open <app|link>: an Android or Linux app's name, package or id, or a link such as https://…, tel:…, geo:…"
        private const val WAIT_USAGE = "screen wait <text> [seconds]: until a node says it, $WAIT_S s unless given, at most $WAIT_MAX_S"
        private val KEY_USAGE = "screen key <key>: one of ${ScreenKey.entries.joinToString(", ") { it.name.lowercase() }}"
        private const val NOTHING = "nothing on the screen to read; is it on and unlocked?"
        private const val WAIT_STEP_MS = 500L
        private const val MAX_LISTED = 6
        private const val SCROLL_USAGE = "screen scroll up|down|left|right [id]: the list a node of the last dump is in, or the screen's biggest"
        private const val SWIPE_USAGE = "screen swipe <x1> <y1> <x2> <y2> [ms]: a finger from one point to the other, in pixels"
        private const val SWIPE_MS = 300L
        private const val SWIPE_MIN_MS = 50L
        private const val SWIPE_MAX_MS = 5000L
        const val NOT_HERE =
            "this launcher can't see or use the screen: only the one from GitHub or F-Droid can, Google Play doesn't allow it"
        const val OFF =
            "the user hasn't let the launcher use the screen; they turn it on in the launcher's settings (permissions), " +
                "an accessibility service"
        const val LOCKED = "the phone is locked or its screen is off; the screen commands work only while the user has it unlocked"
        private const val STALE = "no such node on the screen any more; run `omalauncher screen` again for fresh ids"
        private const val MOVED = "the screen changed while the user was asked; list it again and retry"
        private const val NO_FIELD = "no text field has the focus; tap one first"
    }
}
