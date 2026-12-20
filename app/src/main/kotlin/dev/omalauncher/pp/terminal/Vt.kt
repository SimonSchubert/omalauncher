package dev.omalauncher.pp.terminal

import java.util.concurrent.locks.ReentrantReadWriteLock

class Vt(
    cols: Int,
    rows: Int,
    cellWidth: Int = 0,
    cellHeight: Int = 0,
) : AutoCloseable {
    private var handle = VtNative.create(cols, rows, cellWidth, cellHeight).also { check(it != 0L) { "no terminal of $cols x $rows" } }

    /** vt.c has a lock of its own for the terminal, which cells() holds only while it takes what changed. */
    private val closing = ReentrantReadWriteLock()

    private inline fun <T> live(block: (Long) -> T): T? {
        val running = closing.readLock()
        running.lock()
        try {
            return if (handle == 0L) null else block(handle)
        } finally {
            running.unlock()
        }
    }

    fun write(
        bytes: ByteArray,
        len: Int = bytes.size,
    ): Int = live { VtNative.write(it, bytes, len) } ?: 0

    fun replies(): ByteArray? = live { VtNative.replies(it) }

    val held get() = state and HELD != 0

    fun resize(
        cols: Int,
        rows: Int,
        cellWidth: Int = 0,
        cellHeight: Int = 0,
    ) {
        live { VtNative.resize(it, cols, rows, cellWidth, cellHeight) }
    }

    fun scroll(rows: Int) {
        live { VtNative.scroll(it, rows) }
    }

    /** The kitty protocol sends a key as its text when [consumed] mods went into it (Shift for "A" or ":"). */
    fun key(
        key: VtKey,
        mods: Int = 0,
        text: String? = null,
        unshifted: Int = 0,
        consumed: Int = 0,
    ): ByteArray? = live { VtNative.key(it, key.code, mods, consumed, text, unshifted) }

    /** The default colours, as foot.ini's. */
    fun colors(
        fg: Int,
        bg: Int,
        cursor: Int,
        palette: IntArray,
    ) {
        live { VtNative.colors(it, fg, bg, cursor, palette) }
    }

    val state get() = live { VtNative.state(it) } ?: 0

    /** {total rows, the view's first row, rows in view}, scrollback included. */
    fun scrollbar(): LongArray? = live { VtNative.scrollbar(it) }

    fun scrollToBottom() {
        live { VtNative.scrollToBottom(it) }
    }

    fun mouse(
        action: Int,
        button: Int,
        mods: Int,
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        cellWidth: Int,
        cellHeight: Int,
        padLeft: Int,
        padTop: Int,
        pressed: Boolean,
    ): ByteArray? = live { VtNative.mouse(it, action, button, mods, x, y, width, height, cellWidth, cellHeight, padLeft, padTop, pressed) }

    fun focus(gained: Boolean): ByteArray? = live { VtNative.focus(it, gained) }

    fun paste(text: String): ByteArray? = live { VtNative.paste(it, text.encodeToByteArray()) }

    fun link(
        col: Int,
        row: Int,
    ): String? = live { VtNative.link(it, col, row)?.decodeToString() }

    fun select(
        col1: Int,
        row1: Int,
        col2: Int,
        row2: Int,
    ) = live { VtNative.select(it, col1, row1, col2, row2, 0) } ?: false

    fun selectWord(
        col: Int,
        row: Int,
    ) = live { VtNative.select(it, col, row, 0, 0, 1) } ?: false

    fun moveSelection(
        start: Boolean,
        col: Int,
        row: Int,
    ) = live { VtNative.select(it, col, row, 0, 0, if (start) 2 else 3) } ?: false

    fun clearSelection() {
        live { VtNative.clearSelection(it) }
    }

    /** The selection's ends in order, as cells of the view {col1, row1, col2, row2}, -1 for one off it; null for none. */
    fun selection(): IntArray? = live { VtNative.selection(it) }

    fun selectedText(): String? = live { VtNative.selectedText(it)?.decodeToString() }

    fun events(): List<VtEvent> {
        val raw = live { VtNative.events(it) } ?: return emptyList()
        return raw.toList().chunked(2).mapNotNull { (tag, value) ->
            when (tag) {
                "bell" -> VtEvent.Bell
                "clipboard" -> VtEvent.Copy(value)
                "notify" -> VtEvent.Notify(value.substringBefore('\n'), value.substringAfter('\n'))
                else -> null
            }
        }
    }

    fun text(): String = live { VtNative.text(it)?.decodeToString() }.orEmpty()

    private var read: Cells? = null
    private val info = IntArray(INFO_COUNT)

    fun cells(
        into: Cells,
        whileHeld: Boolean = true,
    ): Boolean {
        var all = read !== into || into.from !== this
        read = null
        repeat(3) {
            val ok = live { VtNative.cells(it, into.codepoints, into.fg, into.bg, into.flags, into.more, into.changes, info, all, whileHeld) }
            if (ok != true) return false
            when (info[INFO_RESULT]) {
                RESULT_HELD -> {
                    into.state = info[INFO_STATE]
                    into.scrolled = 0
                    if (!all) read = into
                    return true
                }
                RESULT_READ -> {
                    into.take(info)
                    into.from = this
                    read = into
                    return true
                }
                RESULT_SMALL -> into.ensure(info[INFO_COLS], info[INFO_ROWS])
                else -> into.ensure(info[INFO_COLS], info[INFO_ROWS], more = info[INFO_MORE])
            }
            all = true
        }
        return false
    }

    override fun close() {
        val alone = closing.writeLock()
        alone.lock()
        try {
            if (handle != 0L) VtNative.free(handle)
            handle = 0L
        } finally {
            alone.unlock()
        }
    }

    companion object {
        const val SHIFT = 1
        const val CTRL = 2
        const val ALT = 4
        const val SUPER = 8

        const val MOUSE = 1
        const val ALTERNATE = 2
        const val CURSOR_KEYS = 8
        const val AT_BOTTOM = 16
        const val BRACKETED_PASTE = 32
        const val HELD = 128

        const val REPLIES = 1
        const val EVENTS = 2

        internal const val INFO_RESULT = 0
        internal const val INFO_COLS = 1
        internal const val INFO_ROWS = 2
        internal const val INFO_CURSOR_X = 3
        internal const val INFO_CURSOR_Y = 4
        internal const val INFO_CURSOR_VISIBLE = 5
        internal const val INFO_CURSOR_STYLE = 6
        internal const val INFO_CURSOR_COLOR = 7
        internal const val INFO_CURSOR_WIDE_TAIL = 8
        internal const val INFO_FG = 9
        internal const val INFO_BG = 10
        internal const val INFO_MORE = 11
        internal const val INFO_STATE = 12
        internal const val INFO_ALL = 13
        internal const val INFO_SCROLLED = 14
        internal const val INFO_COUNT = 15
        private const val RESULT_HELD = 0
        private const val RESULT_READ = 1
        private const val RESULT_SMALL = 2

        /** [mouse]'s actions and buttons, as libghostty-vt numbers them. */
        const val PRESS = 0
        const val RELEASE = 1
        const val MOTION = 2
        const val LEFT = 1
        const val RIGHT = 2
        const val MIDDLE = 3
        const val WHEEL_UP = 4
        const val WHEEL_DOWN = 5

        const val CURSOR_BAR = 0
        const val CURSOR_BLOCK = 1
        const val CURSOR_UNDERLINE = 2
        const val CURSOR_HOLLOW = 3
    }
}

sealed interface VtEvent {
    data object Bell : VtEvent

    /** OSC 52. */
    data class Copy(
        val text: String,
    ) : VtEvent

    /** OSC 9 or 777. */
    data class Notify(
        val title: String,
        val body: String,
    ) : VtEvent
}

class Cells {
    var cols = 0
        private set
    var rows = 0
        private set

    var cursorX = -1
        private set
    var cursorY = -1
        private set
    var cursorVisible = false
        private set

    var cursorStyle = Vt.CURSOR_BLOCK
        private set

    var cursorWideTail = false
        private set

    var defaultFg = 0
        private set
    var defaultBg = 0
        private set
    var cursorColor = 0
        private set

    var state = 0
        internal set

    var scrolled = 0
        internal set

    var codepoints = IntArray(0)
        private set

    var fg = IntArray(0)
        private set
    var bg = IntArray(0)
        private set

    var flags = IntArray(0)
        private set

    internal var changes = BooleanArray(0)
        private set

    /** The last read's cells of more than one code point, as {cell index, count, code points...}. */
    internal var more = IntArray(256)
        private set

    private val clusters = HashMap<Int, String>()

    internal var from: Vt? = null

    internal fun ensure(
        cols: Int,
        rows: Int,
        more: Int = 0,
    ) {
        if (more > this.more.size) this.more = IntArray(more * 2)
        if (changes.size < rows) changes = BooleanArray(rows)
        val size = cols * rows
        if (codepoints.size >= size) return
        codepoints = IntArray(size)
        fg = IntArray(size)
        bg = IntArray(size)
        flags = IntArray(size)
    }

    internal fun take(info: IntArray) {
        cols = info[Vt.INFO_COLS]
        rows = info[Vt.INFO_ROWS]
        cursorX = info[Vt.INFO_CURSOR_X]
        cursorY = info[Vt.INFO_CURSOR_Y]
        cursorVisible = info[Vt.INFO_CURSOR_VISIBLE] != 0
        cursorStyle = info[Vt.INFO_CURSOR_STYLE]
        cursorColor = info[Vt.INFO_CURSOR_COLOR]
        cursorWideTail = info[Vt.INFO_CURSOR_WIDE_TAIL] != 0
        defaultFg = info[Vt.INFO_FG]
        defaultBg = info[Vt.INFO_BG]
        state = info[Vt.INFO_STATE]
        scrolled = info[Vt.INFO_SCROLLED]
        if (info[Vt.INFO_ALL] != 0) clusters.clear()
        if (scrolled != 0 && clusters.isNotEmpty()) {
            val moved = clusters.entries.map { it.key - scrolled * cols to it.value }
            clusters.clear()
            for ((cell, text) in moved) if (cell >= 0 && cell < cols * rows) clusters[cell] = text
        }
        var i = 0
        val used = info[Vt.INFO_MORE]
        while (i + 1 < used) {
            val cell = more[i]
            val text = String(more, i + 2, more[i + 1])
            if (clusters.put(cell, text) != text) changes[cell / cols] = true
            i += 2 + more[i + 1]
        }
        if (clusters.isNotEmpty()) clusters.keys.removeIf { flags[it] and CLUSTER == 0 }
    }

    fun changed(row: Int) = changes[row]

    val blank: Boolean
        get() {
            for (i in 0 until cols * rows) {
                val c = codepoints[i]
                if (c != 0 && c != ' '.code || flags[i] and (HAS_BG or INVERSE) != 0) return false
            }
            return true
        }

    fun isCluster(index: Int) = flags[index] and CLUSTER != 0

    fun text(index: Int): String {
        if (isCluster(index)) clusters[index]?.let { return it }
        val c = codepoints[index]
        return if (c == 0) "" else String(Character.toChars(c))
    }

    fun index(
        col: Int,
        row: Int,
    ) = row * cols + col

    fun row(row: Int): String =
        buildString {
            for (x in 0 until cols) {
                val i = index(x, row)
                if (flags[i] and SPACER != 0) continue
                append(text(i).ifEmpty { " " })
            }
        }.trimEnd()

    fun text(): String = (0 until rows).joinToString("\n", transform = ::row).trimEnd()

    companion object {
        const val BOLD = 1 shl 0
        const val ITALIC = 1 shl 1
        const val UNDERLINE = 1 shl 2
        const val INVERSE = 1 shl 3

        const val WIDE = 1 shl 4

        const val SPACER = 1 shl 5
        const val FAINT = 1 shl 6

        const val HAS_BG = 1 shl 7
        const val STRIKETHROUGH = 1 shl 8
        const val SELECTED = 1 shl 9

        const val LINK = 1 shl 10
        const val INVISIBLE = 1 shl 11

        const val CLUSTER = 1 shl 12
    }
}

/** The keys the terminal sends, as libghostty-vt numbers them (GhosttyKey, include/ghostty/vt/key/event.h). */
enum class VtKey(
    val code: Int,
) {
    BACKQUOTE(1),
    BACKSLASH(2),
    BRACKET_LEFT(3),
    BRACKET_RIGHT(4),
    COMMA(5),
    DIGIT_0(6),
    DIGIT_1(7),
    DIGIT_2(8),
    DIGIT_3(9),
    DIGIT_4(10),
    DIGIT_5(11),
    DIGIT_6(12),
    DIGIT_7(13),
    DIGIT_8(14),
    DIGIT_9(15),
    EQUAL(16),
    A(20),
    B(21),
    C(22),
    D(23),
    E(24),
    F(25),
    G(26),
    H(27),
    I(28),
    J(29),
    K(30),
    L(31),
    M(32),
    N(33),
    O(34),
    P(35),
    Q(36),
    R(37),
    S(38),
    T(39),
    U(40),
    V(41),
    W(42),
    X(43),
    Y(44),
    Z(45),
    MINUS(46),
    PERIOD(47),
    QUOTE(48),
    SEMICOLON(49),
    SLASH(50),
    BACKSPACE(53),
    ENTER(58),
    SPACE(63),
    TAB(64),
    DELETE(68),
    END(69),
    HOME(71),
    INSERT(72),
    PAGE_DOWN(73),
    PAGE_UP(74),
    ARROW_DOWN(75),
    ARROW_LEFT(76),
    ARROW_RIGHT(77),
    ARROW_UP(78),
    ESCAPE(120),
    F1(121),
    F2(122),
    F3(123),
    F4(124),
    F5(125),
    F6(126),
    F7(127),
    F8(128),
    F9(129),
    F10(130),
    F11(131),
    F12(132),
}
