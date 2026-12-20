package dev.omalauncher.pp.linux

import dev.omalauncher.pp.widgets.lang.Json
import dev.omalauncher.pp.widgets.lang.Lst
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.bool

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
