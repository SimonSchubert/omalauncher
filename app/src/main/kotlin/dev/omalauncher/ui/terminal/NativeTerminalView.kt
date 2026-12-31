package dev.omalauncher.ui.terminal

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderNode
import android.os.SystemClock
import android.util.Log
import android.view.ActionMode
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.OverScroller
import androidx.annotation.MainThread
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import androidx.core.net.toUri
import dev.omalauncher.LogText
import dev.omalauncher.system.copyText
import dev.omalauncher.system.postLinuxNotification
import dev.omalauncher.terminal.Cells
import dev.omalauncher.terminal.TerminalKeyboard
import dev.omalauncher.terminal.TerminalSession
import dev.omalauncher.terminal.Vt
import dev.omalauncher.terminal.VtEvent
import dev.omalauncher.terminal.VtKey
import dev.omalauncher.ui.KeyTarget
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Text is sized as foot sizes it (TerminalFont), so a terminal gets as many columns as foot would. */
@MainThread
class NativeTerminalView(
    context: Context,
) : View(context),
    KeyTarget {
    var session: TerminalSession? = null
        set(value) {
            if (value === field) return
            field?.let {
                it.onOutput = {}
                it.onEvent = {}
            }
            field = value
            keys.reset()
            if (value != null) {
                value.vt.colors(colors.foreground, colors.background, colors.cursor, colors.palette)
                value.onOutput = ::requestFrame
                value.onEvent = { e -> post { event(e) } }
                lastGrid = null
                fitGrid()
            }
            invalidateRows()
        }

    var faces: TerminalFaces = TerminalFaces.Fallback
        set(value) {
            if (value === field) return
            field = value
            measureCells()
        }

    var emPx = 24f
        set(value) {
            if (value == field) return
            field = value
            measureCells()
        }

    /** As foot.ini's pad. */
    var padPx = 16
        set(value) {
            if (value == field) return
            field = value
            fitGrid()
            invalidateRows()
        }

    var colors: TerminalColors = TerminalColors.from(emptyMap())
        set(value) {
            if (value == field) return
            field = value
            session?.vt?.colors(value.foreground, value.background, value.cursor, value.palette)
            invalidateRows()
        }

    var keyboardFocus = false
        set(value) {
            if (value == field) return
            field = value
            if (!value) {
                keys.reset()
                composingText = ""
            }
            session?.focus(value)
            invalidate()
        }

    var onGrid: (cols: Int, rows: Int, cellWidth: Int, cellHeight: Int) -> Unit = { _, _, _, _ -> }

    var onTap: () -> Unit = {}

    internal var onFirstContent: () -> Unit = {}

    internal var onInput: () -> Unit = {}

    private var hadContent = false

    var cellWidth = 1
        private set
    var cellHeight = 1
        private set
    private var baseline = 0f

    private var zoom = 1f

    private val keys = TerminalKeyboard()

    private val cells = Cells()

    private var rowNodes = arrayOfNulls<RenderNode>(0)
    private var allDirty = true
    private var lastGrid: IntArray? = null

    val columns get() = lastGrid?.get(0) ?: 0
    val rows get() = lastGrid?.get(1) ?: 0

    private val framePending = AtomicBoolean(false)

    private var heldSince = 0L

    private var composingText = ""

    private val paints = Array(4) { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG) }
    private val fill = Paint()
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun measureCells() {
        val size = (emPx * zoom).coerceIn(MIN_EM_PX, MAX_EM_PX)
        for ((i, p) in paints.withIndex()) {
            p.typeface = faces.of(bold = i and 1 != 0, italic = i and 2 != 0)
            p.textSize = size
            p.textScaleX = 1f
        }
        val p = paints[0]
        val advance = p.measureText("M").coerceAtLeast(1f)
        cellWidth = advance.roundToInt().coerceAtLeast(1)
        val fm = p.fontMetrics
        cellHeight = ceil(fm.descent - fm.ascent).toInt().coerceAtLeast(1)
        baseline = (-fm.ascent).roundToInt().toFloat()
        val scaleX = cellWidth / advance
        for (q in paints) q.textScaleX = scaleX
        for ((i, q) in whites.withIndex()) {
            q.typeface = paints[i].typeface
            q.textSize = size
            q.textScaleX = scaleX
        }
        textPx = size
        joinAtlas()
        fitGrid()
        invalidateRows()
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        fitGrid()
        invalidateRows()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) invalidateRows()
    }

    private fun fitGrid() {
        if (width == 0 || height == 0) return
        val cols = ((width - 2 * padPx) / cellWidth).coerceAtLeast(1)
        val rows = ((height - 2 * padPx) / cellHeight).coerceAtLeast(1)
        val grid = intArrayOf(cols, rows, cellWidth, cellHeight)
        if (grid.contentEquals(lastGrid)) return
        lastGrid = grid
        session?.resize(cols, rows, cellWidth, cellHeight)
        onGrid(cols, rows, cellWidth, cellHeight)
    }

    private fun requestFrame() {
        if (framePending.compareAndSet(false, true)) postInvalidateOnAnimation()
    }

    private fun invalidateRows() {
        allDirty = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        framePending.set(false)
        val atlas = atlas ?: return
        val read = session?.vt?.let(::read) == true
        val bg = if (cells.cols > 0) cells.defaultBg else colors.background
        canvas.drawColor(bg)
        if (cells.cols == 0) return
        if (read && !cells.blank) firstContent()
        if (read && selection != null) followOutput()
        val hardware = canvas.isHardwareAccelerated
        if (rowNodes.size != cells.rows) newGrid()
        if (read && hardware && cells.scrolled != 0) scrollNodes(cells.scrolled)
        if (atlas.generation != atlasGeneration) allDirty = true
        val generation = atlas.generation
        val rowWidth = cells.cols * cellWidth
        for (row in 0 until cells.rows) {
            val top = padPx + row * cellHeight
            if (!hardware) {
                canvas.withTranslation(padPx.toFloat(), top.toFloat()) { drawRow(this, row, atlas) }
                continue
            }
            var node = rowNodes[row]
            if (node == null || !node.hasDisplayList() || allDirty || read && cells.changed(row)) {
                if (node == null) node = RenderNode("terminal-row").also { rowNodes[row] = it }
                node.setPosition(padPx, top, padPx + rowWidth, top + cellHeight)
                val c = node.beginRecording(rowWidth, cellHeight)
                try {
                    drawRow(c, row, atlas)
                } finally {
                    node.endRecording()
                }
            }
            canvas.drawRenderNode(node)
        }
        // Drawn without nodes, a later frame with them starts from nothing.
        allDirty = !hardware
        atlasGeneration = generation
        drawCursor(canvas)
        drawComposing(canvas)
        drawSelectionHandles(canvas)
        drawScrollbar(canvas)
    }

    private fun newGrid() {
        rowNodes.forEach { it?.discardDisplayList() }
        rowNodes = arrayOfNulls(cells.rows)
        allDirty = true
    }

    private fun scrollNodes(by: Int) {
        val rows = rowNodes.size
        val moved = arrayOfNulls<RenderNode>(rows)
        val rowWidth = cells.cols * cellWidth
        for (row in 0 until rows) {
            val node = rowNodes[Math.floorMod(row + by, rows)] ?: continue
            val top = padPx + row * cellHeight
            node.setPosition(padPx, top, padPx + rowWidth, top + cellHeight)
            moved[row] = node
        }
        rowNodes = moved
    }

    /** While the program holds its screen (synchronized output), the last frame stays for a second at most, as Ghostty waits. */
    private fun read(vt: Vt): Boolean {
        val now = SystemClock.uptimeMillis()
        val waited = heldSince != 0L && now - heldSince >= HOLD_MAX_MS
        val whileHeld = waited || cells.cols == 0
        if (!vt.cells(cells, whileHeld)) return false
        if (cells.state and Vt.HELD == 0) {
            heldSince = 0L
        } else if (heldSince == 0L) {
            heldSince = now
            postInvalidateDelayed(HOLD_MAX_MS)
        }
        return whileHeld || cells.state and Vt.HELD == 0
    }

    private fun Int.has(flag: Int) = this and flag != 0

    private fun backgroundOf(i: Int): Int {
        val f = cells.flags[i]
        return when {
            f.has(Cells.SELECTED) -> colors.selectionBackground
            f.has(Cells.INVERSE) -> cells.fg[i]
            else -> cells.bg[i]
        }
    }

    private fun foregroundOf(i: Int): Int {
        val f = cells.flags[i]
        val c =
            when {
                f.has(Cells.SELECTED) -> colors.selectionForeground
                f.has(Cells.INVERSE) -> cells.bg[i]
                else -> cells.fg[i]
            }
        return if (f.has(Cells.FAINT)) (c and 0x00ffffff) or 0x80000000.toInt() else c
    }

    private var atlas: GlyphAtlas? = null
    private var atlasGeneration = -1
    private var textPx = 0f
    private val atlasMoved: () -> Unit = { postInvalidateOnAnimation() }

    private fun joinAtlas() {
        leaveAtlas()
        if (isAttachedToWindow) atlas = GlyphAtlas.join(faces to textPx, cellWidth, cellHeight, atlasMoved)
    }

    private fun leaveAtlas() {
        atlas?.leave(atlasMoved)
        atlas = null
        atlasGeneration = -1
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        joinAtlas()
        invalidateRows()
    }

    private val whites = Array(4) { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { color = Color.WHITE } }

    private var verts = FloatArray(0)
    private var texs = FloatArray(0)
    private var vertColors = IntArray(0)
    private var quads = 0

    private fun quad(
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        tl: Float,
        tt: Float,
        tr: Float,
        tb: Float,
        color: Int,
    ) {
        val v = quads * 12
        val k = quads * 6
        verts[v] = l; verts[v + 1] = t; verts[v + 2] = r; verts[v + 3] = t; verts[v + 4] = l; verts[v + 5] = b
        verts[v + 6] = r; verts[v + 7] = t; verts[v + 8] = r; verts[v + 9] = b; verts[v + 10] = l; verts[v + 11] = b
        texs[v] = tl; texs[v + 1] = tt; texs[v + 2] = tr; texs[v + 3] = tt; texs[v + 4] = tl; texs[v + 5] = tb
        texs[v + 6] = tr; texs[v + 7] = tt; texs[v + 8] = tr; texs[v + 9] = tb; texs[v + 10] = tl; texs[v + 11] = tb
        for (j in k until k + 6) vertColors[j] = color
        quads++
    }

    private fun rect(
        l: Float,
        t: Float,
        r: Float,
        b: Float,
        color: Int,
    ) {
        val w = GlyphAtlas.WHITE_TEX
        quad(l, t, r, b, w, w, w, w, color)
    }

    private fun newGlyph(
        atlas: GlyphAtlas,
        cp: Int,
        text: String?,
        face: Int,
        span: Int,
    ): Int =
        atlas.add(cp, text, face, span) { c, left, top, w ->
            c.translate(left, top)
            val paint = whites[face]
            if (text == null && BoxDrawing.handles(cp)) {
                BoxDrawing.draw(c, cp, 0f, 0f, w, cellHeight.toFloat(), paint)
            } else {
                drawGlyph(c, text ?: String(Character.toChars(cp)), 0f, w, paint)
            }
        }

    private fun drawRow(
        c: Canvas,
        row: Int,
        atlas: GlyphAtlas,
    ) {
        val cols = cells.cols
        val from = row * cols
        val cw = cellWidth.toFloat()
        val ch = cellHeight.toFloat()
        val most = cols * 4
        if (vertColors.size < most * 6) {
            verts = FloatArray(most * 12)
            texs = FloatArray(most * 12)
            vertColors = IntArray(most * 6)
        }
        quads = 0
        var x = 0
        while (x < cols) {
            val color = backgroundOf(from + x)
            var end = x + 1
            while (end < cols && backgroundOf(from + end) == color) end++
            if (color != cells.defaultBg) rect(x * cw, 0f, end * cw, ch, color)
            x = end
        }
        val line = max(1f, ch / 16f)
        x = 0
        while (x < cols) {
            val i = from + x
            val f = cells.flags[i]
            val span = if (f.has(Cells.WIDE)) 2 else 1
            val cp = cells.codepoints[i]
            if (f.has(Cells.SPACER)) {
                x++
                continue
            }
            val fg = foregroundOf(i)
            if (cp != 0 && cp != ' '.code && !f.has(Cells.INVISIBLE)) {
                val face = (if (f.has(Cells.BOLD)) 1 else 0) or (if (f.has(Cells.ITALIC)) 2 else 0)
                val text = if (f.has(Cells.CLUSTER)) cells.text(i) else null
                var slot = atlas.find(cp, text, face, span)
                if (slot == -1) slot = newGlyph(atlas, cp, text, face, span)
                if (slot != -1) {
                    val sx = GlyphAtlas.slotX(slot).toFloat()
                    val sy = GlyphAtlas.slotY(slot).toFloat()
                    val tint = if (slot and GlyphAtlas.COLORED != 0) fg or 0x00ffffff else fg
                    quad(x * cw, 0f, (x + span) * cw, ch, sx, sy, sx + span * cw, sy + ch, tint)
                }
            }
            if (f.has(Cells.UNDERLINE) || f.has(Cells.LINK)) rect(x * cw, baseline + line, (x + span) * cw, baseline + 2 * line, fg)
            if (f.has(Cells.STRIKETHROUGH)) rect(x * cw, ch / 2 - line / 2, (x + span) * cw, ch / 2 + line / 2, fg)
            x += span
        }
        if (quads == 0) return
        c.drawVertices(Canvas.VertexMode.TRIANGLES, quads * 12, verts, 0, texs, 0, vertColors, 0, null, 0, 0, atlas.paint)
    }

    private fun drawGlyph(
        c: Canvas,
        text: String,
        left: Float,
        span: Float,
        paint: Paint,
    ) {
        val w = paint.measureText(text)
        if (w <= span * 1.05f) {
            // Narrower: centred, as foot centres a wide character.
            c.drawText(text, left + (span - w).coerceAtLeast(0f) / 2, baseline, paint)
            return
        }
        c.withScale(span / w, 1f, left, baseline) { drawText(text, left, baseline, paint) }
    }

    private fun firstContent() {
        if (hadContent) return
        hadContent = true
        onFirstContent()
    }

    private fun cellLeft(col: Int) = padPx + col * cellWidth.toFloat()

    private fun cellTop(row: Int) = padPx + row * cellHeight.toFloat()

    private fun drawCursor(canvas: Canvas) {
        val x = cells.cursorX
        val y = cells.cursorY
        if (session?.hasOutput != true) return
        if (!cells.cursorVisible || x < 0 || y < 0 || x >= cells.cols || y >= cells.rows || composingText.isNotEmpty()) return
        val col = if (cells.cursorWideTail && x > 0) x - 1 else x
        val i = cells.index(col, y)
        val span = if (cells.flags[i].has(Cells.WIDE)) 2 else 1
        val l = cellLeft(col)
        val t = cellTop(y)
        val r = l + span * cellWidth
        val b = t + cellHeight
        fill.color = if (cells.cursorColor != 0) cells.cursorColor else colors.cursor
        val thin = max(2f, cellWidth / 6f)
        if (!keyboardFocus || cells.cursorStyle == Vt.CURSOR_HOLLOW) {
            fill.style = Paint.Style.STROKE
            fill.strokeWidth = thin / 1.5f
            canvas.drawRect(l + thin / 3, t + thin / 3, r - thin / 3, b - thin / 3, fill)
            fill.style = Paint.Style.FILL
            return
        }
        when (cells.cursorStyle) {
            Vt.CURSOR_BAR -> canvas.drawRect(l, t, l + thin, b, fill)
            Vt.CURSOR_UNDERLINE -> canvas.drawRect(l, b - thin, r, b, fill)
            else -> {
                canvas.drawRect(l, t, r, b, fill)
                drawCursorGlyph(canvas, i, span, l, t)
            }
        }
    }

    private fun drawCursorGlyph(
        canvas: Canvas,
        i: Int,
        span: Int,
        l: Float,
        t: Float,
    ) {
        val atlas = atlas ?: return
        val cp = cells.codepoints[i]
        val f = cells.flags[i]
        val text = if (f.has(Cells.CLUSTER)) cells.text(i) else null
        if (text == null && (cp == 0 || cp == ' '.code)) return
        if (text != null && (text.isEmpty() || text == " ")) return
        val face = (if (f.has(Cells.BOLD)) 1 else 0) or (if (f.has(Cells.ITALIC)) 2 else 0)
        var slot = atlas.find(cp, text, face, span)
        if (slot == -1) slot = newGlyph(atlas, cp, text, face, span)
        if (slot == -1) return
        if (vertColors.size < 6) {
            verts = FloatArray(12)
            texs = FloatArray(12)
            vertColors = IntArray(6)
        }
        val cw = cellWidth.toFloat()
        val ch = cellHeight.toFloat()
        val sx = GlyphAtlas.slotX(slot).toFloat()
        val sy = GlyphAtlas.slotY(slot).toFloat()
        val tint = if (slot and GlyphAtlas.COLORED != 0) colors.cursorText or 0x00ffffff else colors.cursorText
        quads = 0
        quad(l, t, l + span * cw, t + ch, sx, sy, sx + span * cw, sy + ch, tint)
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, 12, verts, 0, texs, 0, vertColors, 0, null, 0, 0, atlas.paint)
    }

    private fun drawComposing(canvas: Canvas) {
        if (composingText.isEmpty() || cells.cursorX < 0 || cells.cursorY < 0) return
        val paint = paints[0]
        paint.color = colors.foreground
        val l = cellLeft(cells.cursorX)
        val t = cellTop(cells.cursorY)
        val w = paint.measureText(composingText)
        fill.color = colors.background
        canvas.drawRect(l, t, l + w, t + cellHeight, fill)
        canvas.drawText(composingText, l, t + baseline, paint)
        fill.color = colors.selectionBackground
        canvas.drawRect(l, t + cellHeight - max(2f, cellHeight / 12f), l + w, t + cellHeight, fill)
    }

    private fun drawScrollbar(canvas: Canvas) {
        if (cells.state.has(Vt.AT_BOTTOM)) return
        val (total, offset, len) = session?.vt?.scrollbar() ?: return
        if (total <= len) return
        val h = height.toFloat()
        val top = h * offset / total
        val bottom = h * (offset + len) / total
        fill.color = (colors.selectionBackground and 0x00ffffff) or 0xb0000000.toInt()
        val w = max(3f, resources.displayMetrics.density * 3)
        canvas.drawRect(width - w, top, width.toFloat(), max(bottom, top + w * 4), fill)
    }

    private var selection: IntArray? = null
    private var actionMode: ActionMode? = null

    private val handleRadius get() = resources.displayMetrics.density * 11

    private fun handlePoints(): FloatArray? {
        val s = selection ?: return null
        return floatArrayOf(
            cellLeft(s[0]),
            cellTop(s[1]) + cellHeight + handleRadius,
            cellLeft(s[2] + 1),
            cellTop(s[3]) + cellHeight + handleRadius,
        )
    }

    private fun drawSelectionHandles(canvas: Canvas) {
        val s = selection ?: return
        val p = handlePoints() ?: return
        handlePaint.color = colors.selectionBackground
        val r = handleRadius
        if (s[1] >= 0) {
            canvas.drawCircle(p[0] - r, p[1], r, handlePaint)
            canvas.drawRect(p[0] - r, p[1] - r, p[0], p[1], handlePaint)
        }
        if (s[3] >= 0) {
            canvas.drawCircle(p[2] + r, p[3], r, handlePaint)
            canvas.drawRect(p[2], p[3] - r, p[2] + r, p[3], handlePaint)
        }
    }

    private fun refreshSelection() {
        selection = session?.vt?.selection()
        if (selection == null) {
            actionMode?.finish()
        } else if (actionMode == null) {
            actionMode = startActionMode(selectionActions, ActionMode.TYPE_FLOATING)
        } else {
            actionMode?.invalidateContentRect()
        }
        invalidate()
    }

    private fun followOutput() {
        anchor?.let { anchor = intArrayOf(it[0], it[1] - cells.scrolled, it[2], it[3] - cells.scrolled) }
        val now = session?.vt?.selection()
        if (now.contentEquals(selection)) return
        selection = now
        post { if (selection == null) actionMode?.finish() else actionMode?.invalidateContentRect() }
    }

    private fun clearSelection() {
        session?.vt?.clearSelection()
        selection = null
        actionMode?.finish()
        invalidate()
    }

    private val selectionActions =
        object : ActionMode.Callback2() {
            override fun onCreateActionMode(
                mode: ActionMode,
                menu: Menu,
            ): Boolean {
                menu.add(Menu.NONE, android.R.id.copy, 0, android.R.string.copy)
                menu.add(Menu.NONE, android.R.id.paste, 1, android.R.string.paste)
                menu.add(Menu.NONE, android.R.id.selectAll, 2, android.R.string.selectAll)
                return true
            }

            override fun onPrepareActionMode(
                mode: ActionMode,
                menu: Menu,
            ) = false

            override fun onActionItemClicked(
                mode: ActionMode,
                item: MenuItem,
            ): Boolean {
                when (item.itemId) {
                    android.R.id.copy -> {
                        copySelection()
                        clearSelection()
                    }
                    android.R.id.paste -> {
                        clearSelection()
                        pasteClipboard()
                    }
                    android.R.id.selectAll -> {
                        val vt = session?.vt ?: return true
                        vt.select(0, 0, cells.cols - 1, cells.rows - 1)
                        refreshSelection()
                    }
                    else -> return false
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                if (actionMode === mode) actionMode = null
            }

            override fun onGetContentRect(
                mode: ActionMode,
                view: View,
                outRect: Rect,
            ) {
                val s = selection
                if (s == null) {
                    outRect.set(0, 0, width, height)
                    return
                }
                val top = if (s[1] >= 0) cellTop(s[1]) else 0f
                val bottom = if (s[3] >= 0) cellTop(s[3]) + cellHeight else height.toFloat()
                val oneRow = s[1] == s[3] && s[1] >= 0
                val left = if (oneRow) cellLeft(s[0]) else 0f
                val right = if (oneRow) cellLeft(s[2] + 1) else width.toFloat()
                outRect.set(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
            }
        }

    private fun clipboard() = context.getSystemService(ClipboardManager::class.java)

    private fun copySelection() {
        val text = session?.vt?.selectedText()?.takeIf { it.isNotEmpty() } ?: return
        context.copyText("terminal", text)
    }

    private fun pasteClipboard() {
        val clip = clipboard()?.primaryClip ?: return
        val text = (0 until clip.itemCount).joinToString("") { clip.getItemAt(it).coerceToText(context) }
        if (text.isNotEmpty()) paste(text)
    }

    override fun key(
        code: Int,
        pressed: Boolean,
    ) {
        val s = session ?: return
        when (val a = keys.key(s.vt, code, pressed)) {
            is TerminalKeyboard.Action.Send -> {
                if (selection != null) clearSelection()
                onInput()
                s.send(a.bytes)
                toBottom()
            }
            TerminalKeyboard.Action.Copy -> copySelection()
            TerminalKeyboard.Action.Paste -> pasteClipboard()
            null -> Unit
        }
    }

    override fun capsLock(on: Boolean) {
        keys.capsLock = on
    }

    override fun typeCodePoint(cp: Int) {
        val s = session ?: return
        onInput()
        s.type(String(Character.toChars(cp)))
        toBottom()
    }

    override fun paste(text: String) {
        val s = session ?: return
        onInput()
        s.paste(text)
        toBottom()
    }

    override fun composing(text: CharSequence) {
        val t = text.toString()
        if (t == composingText) return
        composingText = t
        invalidate()
    }

    private fun toBottom() {
        val vt = session?.vt ?: return
        if (!vt.state.has(Vt.AT_BOTTOM)) {
            vt.scrollToBottom()
            invalidate()
        }
    }

    private fun event(e: VtEvent) {
        when (e) {
            VtEvent.Bell -> performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            is VtEvent.Copy -> context.copyText("terminal", e.text)
            // Claude Code's "needs your attention": a notification only when this terminal isn't in front.
            is VtEvent.Notify -> if (!hasWindowFocus() && e.title.isNotBlank()) context.postLinuxNotification(e.title, e.body.takeIf { it.isNotBlank() })
        }
    }

    private fun colAt(x: Float) = ((x - padPx) / cellWidth).toInt().coerceIn(0, (cells.cols - 1).coerceAtLeast(0))

    private fun rowAt(y: Float) = ((y - padPx) / cellHeight).toInt().coerceIn(0, (cells.rows - 1).coerceAtLeast(0))

    private val mouseReports get() = session?.vt?.state?.has(Vt.MOUSE) == true

    private fun mouse(
        action: Int,
        button: Int,
        x: Float,
        y: Float,
    ) {
        val s = session ?: return
        s.vt
            .mouse(action, button, keys.mods, x, y, width, height, cellWidth, cellHeight, padPx, padPx, false)
            ?.let(s::send)
    }

    private var scrollRest = 0f
    private val scroller = OverScroller(context)
    private var flingY = 0

    private var dragging = 0
    private var movesStart = false
    private var anchor: IntArray? = null
    private var scaling = false

    private val gestures =
        GestureDetector(
            context,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean {
                    scroller.forceFinished(true)
                    scrollRest = 0f
                    return true
                }

                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (selection != null) {
                        clearSelection()
                        return true
                    }
                    val col = colAt(e.x)
                    val row = rowAt(e.y)
                    if (mouseReports) {
                        mouse(Vt.PRESS, Vt.LEFT, e.x, e.y)
                        mouse(Vt.RELEASE, Vt.LEFT, e.x, e.y)
                        // Claude Code's prompt takes the mouse too; a tap on a foot window's prompt also brings up the keyboard.
                        if (row == cells.cursorY) performClick()
                        return true
                    }
                    val link = session?.vt?.link(col, row) ?: urlAt(col, row)
                    if (link != null) {
                        open(link)
                        return true
                    }
                    performClick()
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (scaling) return
                    val vt = session?.vt ?: return
                    val col = colAt(e.x)
                    val row = rowAt(e.y)
                    if (!vt.selectWord(col, row)) vt.select(col, row, col, row)
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    anchor = vt.selection()
                    dragging = 3
                    refreshSelection()
                }

                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float,
                ): Boolean {
                    if (scaling || dragging != 0) return true
                    scrollBy(distanceY, e2.x, e2.y)
                    return true
                }

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    if (scaling || dragging != 0 || session?.vt?.state?.has(Vt.ALTERNATE or Vt.MOUSE) != false) return false
                    flingY = 0
                    scroller.fling(0, 0, 0, -velocityY.toInt(), 0, 0, Int.MIN_VALUE / 2, Int.MAX_VALUE / 2)
                    postInvalidateOnAnimation()
                    return true
                }
            },
        )

    private val scale =
        ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    scaling = true
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val z = (zoom * detector.scaleFactor).coerceIn(MIN_EM_PX / emPx, MAX_EM_PX / emPx)
                    if (((emPx * z).roundToInt()) == (emPx * zoom).roundToInt()) return false
                    zoom = (emPx * z).roundToInt() / emPx
                    measureCells()
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) = Unit
            },
        )

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        val y = scroller.currY
        scrollBy((y - flingY).toFloat(), width / 2f, height / 2f)
        flingY = y
        postInvalidateOnAnimation()
    }

    /** A program on the alternate screen (less, man) gets arrow keys, as Termux does. */
    private fun scrollBy(
        dy: Float,
        x: Float,
        y: Float,
    ) {
        val s = session ?: return
        scrollRest += dy / cellHeight
        val rows = scrollRest.toInt()
        if (rows == 0) return
        scrollRest -= rows
        val state = s.vt.state
        when {
            state.has(Vt.MOUSE) -> repeat(abs(rows)) { mouse(Vt.PRESS, if (rows > 0) Vt.WHEEL_DOWN else Vt.WHEEL_UP, x, y) }
            state.has(Vt.ALTERNATE) -> repeat(abs(rows)) { s.press(if (rows > 0) VtKey.ARROW_DOWN else VtKey.ARROW_UP) }
            else -> {
                s.vt.scroll(rows)
                if (selection != null) selection = s.vt.selection()
                invalidate()
            }
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = EditText::class.java.name
        info.isEditable = true
        info.text = cells.text()
    }

    override fun performClick(): Boolean {
        super.performClick()
        onTap()
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            scaling = false
            dragging = handleAt(event.x, event.y)
            movesStart = dragging == 1
        }
        scale.onTouchEvent(event)
        val ends = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
        if (dragging != 0) {
            if (action == MotionEvent.ACTION_MOVE && !scaling) dragSelection(event.x, event.y)
            if (dragging == 3) gestures.onTouchEvent(event)
            if (ends) {
                dragging = 0
                anchor = null
                actionMode?.invalidateContentRect()
            }
            return true
        }
        gestures.onTouchEvent(event)
        return true
    }

    private fun handleAt(
        x: Float,
        y: Float,
    ): Int {
        val s = selection ?: return 0
        val p = handlePoints() ?: return 0
        val reach = handleRadius * 2.2f
        val start = if (s[1] >= 0) hypot(x - (p[0] - handleRadius), y - p[1]) else Float.MAX_VALUE
        val end = if (s[3] >= 0) hypot(x - (p[2] + handleRadius), y - p[3]) else Float.MAX_VALUE
        return when {
            start <= reach && start <= end -> 1
            end <= reach -> 2
            else -> 0
        }
    }

    private fun dragSelection(
        x: Float,
        y: Float,
    ) {
        val vt = session?.vt ?: return
        val row = rowAt(if (dragging == 3) y else y - handleRadius - cellHeight / 2f)
        when (dragging) {
            1, 2 -> {
                val col = colAt(if (dragging == 1) x + handleRadius else x - handleRadius)
                val s = vt.selection() ?: return
                vt.moveSelection(start = movesStart, col = col, row = row)
                if (crossesOtherEnd(s, movesStart, col, row)) movesStart = !movesStart
            }
            3 -> {
                val a = anchor ?: return
                val s = wordDragged(a, colAt(x), row)
                if (s[1] >= 0) {
                    vt.select(s[0], s[1], s[2], s[3])
                } else {
                    vt.moveSelection(start = false, col = s[2], row = s[3])
                }
            }
        }
        refreshSelection()
    }

    private fun urlAt(
        col: Int,
        row: Int,
    ): String? {
        if (row >= cells.rows) return null
        val text = StringBuilder()
        val colOf = ArrayList<Int>()
        for (x in 0 until cells.cols) {
            val i = cells.index(x, row)
            if (cells.flags[i].has(Cells.SPACER)) continue
            val t = cells.text(i).ifEmpty { " " }
            for (ch in t) {
                text.append(ch)
                colOf += x
            }
        }
        for (m in URL.findAll(text)) {
            val url = m.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'', '"')
            val first = colOf[m.range.first]
            val last = colOf[m.range.first + url.length - 1]
            if (col in first..last) return url
        }
        return null
    }

    private fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w(TAG, "can't open ${LogText.url(url)}", it) }
    }

    // Last, once every field above has its value: measuring fills the paints glyphs are drawn with.
    init {
        isFocusable = false
        isClickable = true
        measureCells()
    }

    override fun onDetachedFromWindow() {
        actionMode?.finish()
        for (n in rowNodes) n?.discardDisplayList()
        rowNodes = arrayOfNulls(0)
        leaveAtlas()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val TAG = "terminal"
        const val HOLD_MAX_MS = 1000L
        const val MIN_EM_PX = 6f
        const val MAX_EM_PX = 200f

        val URL = Regex("""(?:https?|file)://[^\s<>"'`]+""")
    }
}

internal fun crossesOtherEnd(
    selection: IntArray,
    start: Boolean,
    col: Int,
    row: Int,
): Boolean =
    if (start) {
        selection[3] >= 0 && (row > selection[3] || row == selection[3] && col > selection[2])
    } else {
        selection[1] >= 0 && (row < selection[1] || row == selection[1] && col < selection[0])
    }

internal fun wordDragged(
    word: IntArray,
    col: Int,
    row: Int,
): IntArray {
    val before = row < word[1] || row == word[1] && col < word[0]
    val after = row > word[3] || row == word[3] && col > word[2]
    return when {
        before -> intArrayOf(word[2], word[3], col, row)
        after -> intArrayOf(word[0], word[1], col, row)
        else -> word
    }
}
