package dev.omalauncher.linux

import dev.omalauncher.linux.PhoneBridge.Answer
import dev.omalauncher.widgets.lang.Json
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
    val range: ScreenRange? = null,
    val parent: Int? = null,
) {
    val said: List<String> get() = listOf(text, desc, label).filter { it.isNotEmpty() }

    val plain: Boolean get() = !click && !edit && !scroll && checked == null && !selected && !focused && !disabled && state.isEmpty() && range == null
}

data class ScreenRange(
    val min: Float,
    val max: Float,
    val now: Float,
)

data class ScreenView(
    val app: ScreenApp,
    val width: Int,
    val height: Int,
    val keyboard: Boolean,
    val nodes: List<ScreenNode>,
    val cut: Boolean = false,
    val ids: List<Int> = nodes.indices.toList(),
) {
    private fun repeatsItsRow(node: ScreenNode): Boolean {
        if (!node.plain) return false
        val rows = generateSequence(node.parent) { nodes[it].parent }.map { nodes[it] }
        return rows.any { row -> row.click && node.said.all { it in row.text || it in row.desc } }
    }

    fun json(): String {
        val lines = nodes.withIndex().filterNot { repeatsItsRow(it.value) }.mapNotNull { (at, _) -> Json.write(line(at)) }
        return Json.write(head()).orEmpty().removeSuffix("}") + ",\"nodes\":[\n" + lines.joinToString(",\n") + "\n]}"
    }

    internal fun line(at: Int): Value = nodes[at].json(ids[at])

    private fun head(): Value =
        Obj(
            mapOf(
                "app" to Str(app.pkg),
                "label" to Str(app.label),
                "width" to Num(width.toDouble()),
                "height" to Num(height.toDouble()),
                "keyboard" to bool(keyboard),
            ) + if (cut) mapOf("cut" to bool(true)) else emptyMap(),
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
            range?.let { r -> put("range", Lst(listOf(r.min, r.max, r.now).map { Num(it.toDouble()) })) }
        },
    )

enum class ScrollWay { Up, Down, Left, Right }

enum class ScreenKey { Enter, Tab, Backspace, Delete, Escape, Space, Up, Down, Left, Right, Home, End, PageUp, PageDown, SelectAll, Copy, Cut, Paste }

enum class ScreenReveal { Shown, NotListed, NotOnThePage }

enum class ScreenPlace { Back, Home, Recents, Notifications, Quick }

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

    fun reveal(text: String): ScreenReveal

    fun field(id: Int): Boolean

    fun focused(id: Int): Boolean

    suspend fun swipe(
        from: Pair<Int, Int>,
        to: Pair<Int, Int>,
        ms: Long,
    ): Boolean

    fun type(text: String): Boolean

    fun fill(text: String): Boolean

    fun key(key: ScreenKey): Boolean?

    suspend fun zoom(
        into: Boolean,
        x: Int,
        y: Int,
    ): Boolean

    fun set(
        id: Int,
        value: Float,
    ): Boolean

    fun go(place: ScreenPlace): Boolean

    suspend fun settle()
}

enum class ScreenAnswer { Yes, No, Unanswered, NotAsked }

fun interface ScreenConsent {
    suspend fun ask(app: ScreenApp): ScreenAnswer

    fun granted(app: ScreenApp): Boolean = false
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

    private var deadline = 0L

    private val late get() = now() > deadline

    internal suspend fun run(args: List<String>): Answer {
        val arrived = now()
        return oneAtATime.withLock {
            deadline = arrived + BUDGET_MS
            if (late) Answer.Error(LATE) else runAlone(args)
        }
    }

    private suspend fun runAlone(args: List<String>): Answer {
        val word = args.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "dump"
        if (word !in WORDS) return Answer.Usage("screen: one of ${WORDS.joinToString(", ")}")
        if (!declared) return Answer.Error(NOT_HERE)
        val c = control() ?: return Answer.Denied(OFF)
        if (c.locked()) return Answer.Error(LOCKED)
        c.aside()
        val rest = args.drop(1)
        return when (word) {
            "dump" -> if (rest.isNotEmpty()) Answer.Usage("screen dump: no arguments") else dump(c)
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
            "zoom" -> zoom(c, rest)
            "set" -> set(c, rest)
            else -> global(rest) { c.go(ScreenPlace.entries.first { it.name.lowercase() == word }) }
        }.also { if (word in ACTS && it is Answer.Ok) c.settle() }
    }

    private suspend fun dump(c: ScreenControl): Answer {
        val view = c.read() ?: return Answer.Error(unread(c))
        return if (view.nodes.isEmpty()) Answer.Error("${view.app.label} $BLANK") else Answer.OkJson(view.json())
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
            return act(c, { c.appAt(x, y) }, c.hidden()?.let(::withheld) ?: "nothing at $x,$y", sameScreen = true) { onPoint(x, y) }
        }
        if (rest.size > 2) return Answer.Usage(usage)
        return onNamed(c, rest.last(), labelled, word, usage, onNode)
    }

    private suspend fun onNamed(
        c: ScreenControl,
        named: String,
        labelled: Boolean,
        word: String,
        usage: String,
        action: suspend (Int) -> Boolean,
        refused: String? = null,
        among: (ScreenNode) -> Boolean = { true },
    ): Answer {
        if (named.isBlank()) return Answer.Usage(usage)
        val id =
            named.takeUnless { labelled }?.toIntOrNull()?.let { it.takeIf { n -> n >= 0 } ?: return Answer.Usage(usage) }
                ?: when (val found = find(c.read() ?: return Answer.Error(unread(c)), named, clickable = true, among)) {
                    is Found.One -> found.id
                    is Found.Many -> return Answer.Error("several nodes say \"$named\": ${found.list}; $word one by its id")
                    Found.None -> return Answer.Error("nothing on the screen says \"$named\"")
                }
        return act(c, { c.nodeApp(id) }, STALE, refused) { action(id) }
    }

    private suspend fun set(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val value = rest.getOrNull(1)?.toFloatOrNull()?.takeIf { it.isFinite() }
        if (rest.size != 2 || value == null) return Answer.Usage(SET_USAGE)
        return onNamed(c, rest[0], labelled = false, "set", SET_USAGE, { c.set(it, value) }, "that's no slider that can be set; a node with a range is", among = { it.range != null })
    }

    private suspend fun zoom(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val into = listOf("out", "in").indexOf(rest.firstOrNull()).takeIf { it >= 0 } ?: return Answer.Usage(ZOOM_USAGE)
        if (rest.size != 1 && rest.size != 3) return Answer.Usage(ZOOM_USAGE)
        val at = rest.drop(1).map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return Answer.Usage(ZOOM_USAGE) }
        val (x, y) = at.ifEmpty { (c.read() ?: return Answer.Error(unread(c))).let { listOf(it.width / 2, it.height / 2) } }
        return act(c, { c.appAt(x, y) }, "nothing at $x,$y", sameScreen = true) { c.zoom(into == 1, x, y) }
    }

    private suspend fun wait(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        if (rest.size !in 1..2 || rest[0].isBlank()) return Answer.Usage(WAIT_USAGE)
        val seconds = rest.getOrNull(1)?.let { it.toIntOrNull()?.takeIf { s -> s in 1..WAIT_MAX_S } ?: return Answer.Usage(WAIT_USAGE) } ?: WAIT_S
        val until = minOf(now() + seconds * 1000L, deadline)
        while (true) {
            if (c.locked()) return Answer.Error(LOCKED)
            val view = c.read()
            if (view != null) {
                val id = find(view, rest[0], clickable = false).at
                if (id != null) return Answer.Ok(view.line(id))
            }
            if (now() >= until) return Answer.Error(c.hidden()?.takeIf { view == null }?.let(::withheld) ?: "nothing said \"${rest[0]}\" within $seconds s")
            sleep(WAIT_STEP_MS)
        }
    }

    private fun unread(c: ScreenControl) = c.hidden()?.let(::withheld) ?: NOTHING

    private fun withheld(title: String) =
        "the window in front${if (title.isEmpty()) "" else " (\"$title\")"} keeps its contents from agents, as Android's permission dialogs do; " +
            "only the user can answer it, so ask them"

    private val Found.at: Int? get() = (this as? Found.One)?.at ?: (this as? Found.Many)?.first

    private sealed interface Found {
        data object None : Found

        data class One(
            val at: Int,
            val id: Int,
        ) : Found

        data class Many(
            val first: Int,
            val list: String,
        ) : Found
    }

    private fun find(
        view: ScreenView,
        text: String,
        clickable: Boolean,
        among: (ScreenNode) -> Boolean = { true },
    ): Found {
        val want = text.trim()
        val nodes = view.nodes.withIndex().filter { among(it.value) }
        var hits = nodes.filter { (_, n) -> n.said.any { it.equals(want, true) } }
        if (hits.isEmpty()) {
            hits = nodes.filter { (_, n) -> n.said.any { it.contains(want, true) } }
            hits.filterNot { it.value.scroll }.takeIf { it.isNotEmpty() }?.let { hits = it }
            hits = hits.sortedBy { hit -> hit.value.said.minOf { it.length } }
        }
        if (clickable && hits.size > 1) hits.filter { it.value.click || it.value.edit }.takeIf { it.isNotEmpty() }?.let { hits = it }
        return when (hits.size) {
            0 -> Found.None
            1 -> Found.One(hits[0].index, view.ids[hits[0].index])
            else -> Found.Many(hits[0].index, hits.take(MAX_LISTED).joinToString(", ") { (at, n) -> "${view.ids[at]} \"${n.said.first().take(40)}\"" })
        }
    }

    private suspend fun scroll(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        if (rest.firstOrNull() == "to") return scrollTo(c, rest.drop(1))
        val way = ScrollWay.entries.firstOrNull { it.name.lowercase() == rest.firstOrNull() } ?: return Answer.Usage(SCROLL_USAGE)
        if (rest.size > 2) return Answer.Usage(SCROLL_USAGE)
        val id = rest.getOrNull(1)?.let { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return Answer.Usage(SCROLL_USAGE) }
        val missing = if (id == null) "nothing on the screen scrolls" else "node $id doesn't scroll, nor anything around it; ${STALE.substringAfter("; ")}"
        return act(c, { c.scrollApp(id) }, missing, "it doesn't scroll further ${way.name.lowercase()}") { c.scroll(id, way) }
    }

    private suspend fun scrollTo(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val text = rest.singleOrNull()?.takeIf { it.isNotBlank() } ?: return Answer.Usage(SCROLL_USAGE)
        fun found(view: ScreenView) = find(view, text, clickable = false).at?.let { Answer.Ok(view.line(it)) }
        found(c.read() ?: return Answer.Error(unread(c)))?.let { return it }
        var reveal = ScreenReveal.NotListed
        val asked =
            act(c, { c.scrollApp(null) }, "nothing on the screen scrolls") {
                reveal = c.reveal(text)
                true
            }
        if (asked !is Answer.Ok) return asked
        if (reveal == ScreenReveal.NotOnThePage) return Answer.Error("nothing on the page says \"$text\"; a section that's folded up may")
        if (reveal == ScreenReveal.Shown) {
            c.settle()
            c.read()?.let(::found)?.let { return it }
        }
        var whole = true
        for (way in listOf(ScrollWay.Down, ScrollWay.Up)) {
            var unchanged = 0
            for (turn in 1..SCROLLS_MAX) {
                if (c.locked()) return Answer.Error(LOCKED)
                val view = c.read() ?: return Answer.Error(unread(c))
                found(view)?.let { return it }
                if (late) return Answer.Error("nothing says \"$text\" so far, and it took too long; run it again to go on from here")
                val moved = scroll(c, listOf(way.name.lowercase()))
                if (moved is Answer.Denied) return moved
                c.settle()
                unchanged = if (c.read()?.nodes == view.nodes) unchanged + 1 else 0
                if (moved !is Answer.Ok || unchanged == UNCHANGED_MAX) break
                if (turn == SCROLLS_MAX) whole = false
            }
        }
        if (c.locked()) return Answer.Error(LOCKED)
        return Answer.Error("nothing says \"$text\"" + if (whole) ", from the list's top to its end" else " within $SCROLLS_MAX scrolls, and the list goes on; its app may have a search")
    }

    private suspend fun swipe(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        if (rest.size !in 4..5) return Answer.Usage(SWIPE_USAGE)
        val n = rest.map { it.toIntOrNull()?.takeIf { v -> v >= 0 } ?: return Answer.Usage(SWIPE_USAGE) }
        val ms = n.getOrNull(4)?.toLong() ?: SWIPE_MS
        if (ms !in SWIPE_MIN_MS..SWIPE_MAX_MS) return Answer.Usage("screen swipe: the time is $SWIPE_MIN_MS to $SWIPE_MAX_MS ms")
        return act(c, { c.appAt(n[0], n[1]) }, "nothing at ${n[0]},${n[1]}", sameScreen = true) { c.swipe(n[0] to n[1], n[2] to n[3], ms) }
    }

    private suspend fun text(
        c: ScreenControl,
        rest: List<String>,
        word: String,
        action: (String) -> Boolean,
    ): Answer {
        val usage = "screen $word [<id|label>] <text>: the text in quotes when it has spaces, into the field with the focus or the one named"
        val text = rest.lastOrNull()?.takeIf { rest.size <= 2 } ?: return Answer.Usage(usage)
        if (rest.size == 2) {
            val id = rest[0].toIntOrNull()
            if (id != null && c.nodeApp(id) != null && !c.field(id)) return Answer.Error("node $id is no text field, so nothing was typed; put a text with spaces in quotes")
            var field = -1
            val tapped =
                onNamed(c, rest[0], labelled = false, word, usage, {
                    field = it
                    c.focused(it) || c.tap(it)
                }, among = { it.edit })
            if (tapped !is Answer.Ok) return tapped
            c.settle()
            var tries = 0
            while (!c.focused(field) && tries++ < FOCUS_TRIES) sleep(FOCUS_STEP_MS)
            if (!c.focused(field)) return Answer.Error("${rest[0]} didn't take the focus, so nothing was typed; is it a text field?")
        }
        return act(c, { c.inputApp() }, NO_FIELD, NOT_TYPED, sameScreen = true) { action(text) }
    }

    private suspend fun key(
        c: ScreenControl,
        rest: List<String>,
    ): Answer {
        val key = ScreenKey.entries.firstOrNull { it.name.lowercase() == rest.firstOrNull() } ?: return Answer.Usage(KEY_USAGE)
        if (rest.size > 1) return Answer.Usage(KEY_USAGE)
        var unsupported = false
        val answer =
            act(c, { c.inputApp() }, NO_FIELD, sameScreen = true) {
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
        sameScreen: Boolean = false,
        action: suspend () -> Boolean,
    ): Answer {
        val app = target() ?: return Answer.Error(missing)
        val compare = sameScreen && !consent.granted(app)
        val before = if (compare) c.read() else null
        when (consent.ask(app)) {
            ScreenAnswer.Yes -> Unit
            ScreenAnswer.No -> return Answer.Denied("the user was asked and said no to you using ${app.label}")
            ScreenAnswer.Unanswered -> return Answer.Denied("the user was asked whether you may use ${app.label} and didn't answer in time; the next try asks again")
            ScreenAnswer.NotAsked -> return Answer.Denied(OFF)
        }
        if (c.locked()) return Answer.Error(LOCKED)
        if (late) return Answer.Error(LATE)
        if (compare && c.read() != before || target()?.pkg != app.pkg) return Answer.Error(MOVED)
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
        private val PLACES = ScreenPlace.entries.map { it.name.lowercase() }
        val WORDS = listOf("dump", "shot", "open", "tap", "hold", "scroll", "swipe", "zoom", "set", "type", "fill", "key", "enter", "wait") + PLACES
        private val ACTS = WORDS - setOf("dump", "shot", "wait")
        private const val WAIT_S = 10
        private const val WAIT_MAX_S = 90
        private const val BUDGET_MS = 100_000L
        private const val OPEN_USAGE = "screen open <app|link>: an Android or Linux app's name, package or id, or a link such as https://…, tel:…, geo:…"
        private const val WAIT_USAGE = "screen wait <text> [seconds]: until a node says it, $WAIT_S s unless given, at most $WAIT_MAX_S"
        private val KEY_USAGE = "screen key <key>: one of ${ScreenKey.entries.joinToString(", ") { it.name.lowercase() }}"
        private const val NOTHING = "nothing on the screen to read; is it on and unlocked?"
        private const val WAIT_STEP_MS = 500L
        private const val MAX_LISTED = 6
        private const val SCROLL_USAGE = "screen scroll up|down|left|right [id] | to <text>: the list a node of the last dump is in, or the screen's biggest; to looks for a text, down to the end and then up"
        private const val SCROLLS_MAX = 25
        private const val UNCHANGED_MAX = 6
        private const val FOCUS_TRIES = 10
        private const val FOCUS_STEP_MS = 150L
        private const val SET_USAGE = "screen set <id|text> <value>: moves a slider, to a value in its range"
        private const val ZOOM_USAGE = "screen zoom in|out [<x> <y>]: two fingers around a point in pixels, or the middle of the screen"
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
        private const val BLANK =
            "lists nothing in the window in front; `omalauncher screen shot` shows it. A game or a drawing takes taps at points; " +
                "a dialog that ignores them is kept from agents by its app, so ask the user to answer it"
        private const val STALE = "no such node on the screen any more, or it shows something else by now; run `omalauncher screen` again for fresh ids, or use the text on it if that keeps changing"
        private const val MOVED = "the screen changed while the user was asked; list it again and retry"
        private const val LATE = "the commands before it, or the user's answer, took too long, so nothing was done; try again"
        private const val NOT_TYPED = "the field didn't take the text; one that holds a password already takes only fill"
        private const val NO_FIELD = "no text field has the focus; tap one first"
    }
}
