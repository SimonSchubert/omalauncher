package dev.omalauncher.widgets.render

import android.graphics.RuntimeShader
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.core.graphics.createBitmap
import dev.omalauncher.App
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.widgets.lang.Builtins
import dev.omalauncher.widgets.lang.Camera
import dev.omalauncher.widgets.lang.Mesh
import dev.omalauncher.widgets.lang.Meshes
import dev.omalauncher.widgets.lang.Scene3d
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Env
import dev.omalauncher.widgets.lang.Ev
import dev.omalauncher.widgets.lang.Gradient
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.ShaderCost
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.WNode
import dev.omalauncher.widgets.lang.WidgetError
import dev.omalauncher.widgets.lang.num
import dev.omalauncher.widgets.lang.text
import dev.omalauncher.widgets.runtime.WidgetImage
import dev.omalauncher.widgets.runtime.WidgetInstance
import dev.omalauncher.widgets.runtime.drawAnimated
import dev.omalauncher.widgets.runtime.drawPicture
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.omalauncher.graphics.PixelPainter
import dev.omalauncher.graphics.pixelTile
import java.util.IdentityHashMap
import java.util.WeakHashMap

private const val MAX_OPS = 4000

private const val MAX_ARGS = 8

private const val MAX_SOLIDS = 256

private const val MAX_KEPT = 256

private const val MAX_TEXT_LAYOUTS = 64

private class InstanceTexts {
    var density = Float.NaN
    var fontScale = Float.NaN
    var direction: LayoutDirection? = null
    val ops = IdentityHashMap<WNode.Draw, TextLayouts<TextLayoutResult>>()
}

@get:MainThread
private val instanceTexts = WeakHashMap<WidgetInstance, InstanceTexts>()

private class Kept {
    val solids = HashMap<Int, SolidColor>()
    val paths = IdentityHashMap<WNode.Draw, OpPaths<Path>>()
    var pass = 0L
    val palettes = IdentityHashMap<Obj, HashMap<Char, Brush?>>()
    var theme: Any? = null

    val meshPalettes = IdentityHashMap<Mesh, MeshPalette>()

    val modelArgs = IdentityHashMap<WNode.Draw, ModelArgs>()

    val scene by lazy { Scene3d(NativeKernel.create()) }

    val textures = Textures(unit = false)

    var playing = false
    val animated = HashSet<WidgetImage.Animated>()

    /** saveLayer copies its paint. */
    val layerPaint by lazy { Paint() }
    val vertexPaint by lazy { android.graphics.Paint().apply { isFilterBitmap = true } }
}

private val SKEW_PAST_SKIA_MASK_CACHE = Matrix().apply { values[Matrix.SkewX] = 1e-6f }

private class MeshPalette(
    val color: Int,
    val argb: IntArray,
)

private class ModelArgs(
    named: Map<String, Ev>,
) {
    val color = named["color"]
    val image = named["image"]
    val at = named["at"]
    val turn = named["turn"]
    val scale = named["scale"]
    val ambient = named["ambient"]
    val smooth = named["smooth"]
    val twoSided = named["twoSided"]
}

private const val SVG_TEXTURE_SIDE = 256

private val DEFAULT_LIGHT = floatArrayOf(0.4f, 1f, 0.6f)

private const val MOVING_FRAMES = 60L

private const val CHURN_FRAMES = 3

private class Run(
    val layer: GraphicsLayer,
) {
    var end = -1

    var ops = 0

    @Volatile var stale = true

    var recorded = -1L
    var streak = 0

    var used = -1L

    /** A layer can also run its block again by itself, after the system trims memory. */
    var recording = false
}

private class Runs(
    val graphics: GraphicsContext,
) {
    val version = mutableIntStateOf(0)

    val onStale: (Run) -> Unit = { run ->
        run.stale = true
        version.intValue++
    }

    /** SnapshotStateObserver calls this straight away, on whichever thread a change is applied. */
    val observer = SnapshotStateObserver { it() }
    private val runs = IdentityHashMap<List<WNode>, HashMap<Int, Run>>()

    private val moving = IdentityHashMap<WNode, Long>()
    var frame = 0L

    var animating = false
    private var props: Props? = null
    private var size = Size.Zero
    private var density = 0f

    fun begin(
        p: Props,
        size: Size,
        density: Float,
    ) {
        frame++
        if (p !== props || size != this.size || density != this.density) {
            clear()
            props = p
            this.size = size
            this.density = density
        }
    }

    fun end() {
        val lists = runs.values.iterator()
        while (lists.hasNext()) {
            val starts = lists.next()
            val each = starts.values.iterator()
            while (each.hasNext()) {
                val run = each.next()
                if (run.used != frame) {
                    release(run)
                    each.remove()
                }
            }
            if (starts.isEmpty()) lists.remove()
        }
    }

    fun isMoving(n: WNode): Boolean {
        val until = moving[n] ?: return false
        if (until > frame) return true
        moving.remove(n)
        return false
    }

    fun moved(n: WNode) {
        moving[n] = frame + MOVING_FRAMES
    }

    fun run(
        nodes: List<WNode>,
        start: Int,
    ): Run = runs.getOrPut(nodes) { HashMap() }.getOrPut(start) { Run(graphics.createGraphicsLayer()) }.also { it.used = frame }

    private fun release(run: Run) {
        observer.clear(run)
        graphics.releaseGraphicsLayer(run.layer)
    }

    fun clear() {
        for (starts in runs.values) for (run in starts.values) release(run)
        runs.clear()
        moving.clear()
        animating = false
    }
}

@Composable
internal fun CanvasNode(
    p: Props,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer(256)
    val inst = p.inst
    val kept = remember { Kept() }
    val graphics = LocalGraphicsContext.current
    val runs = remember(graphics) { Runs(graphics) }
    DisposableEffect(runs) {
        runs.observer.start()
        onDispose {
            runs.observer.stop()
            runs.clear()
        }
    }
    val seen = rememberSeen()
    val playing = playsWhile(seen.value)
    DisposableEffect(playing) {
        kept.playing = playing
        runs.clear()
        runs.version.intValue++
        onDispose {
            for (image in kept.animated) image.setPlaying(false)
            kept.animated.clear()
            kept.playing = false
        }
    }
    Canvas(modifier.tracksSeen(seen).graphicsLayer()) {
        runs.version.intValue
        val d = density
        val env = p.env.child(Num((size.width / d).toDouble()), Num((size.height / d).toDouble()))
        runs.begin(p, size, d)
        val keeping = runs.animating
        val painter = Painter(inst, measurer, this, d, kept, if (keeping) runs else null, size.width / d, size.height / d)
        val reads = inst.timeReads
        val started = System.nanoTime()
        inst.drawing {
            inst.guarded("Canvas") {
                inst.budget.run {
                    scale(d, d, pivot = Offset.Zero) {
                        with(painter) { if (keeping) paintKept(p.el.children, env) { env } else paint(p.el.children, env) }
                    }
                }
            }
        }
        runs.animating = inst.timeReads != reads
        if (keeping) runs.end() else if (!runs.animating) runs.clear()
        inst.recordDraw(System.nanoTime() - started)
    }
}

private class Painter(
    val inst: WidgetInstance,
    val measurer: TextMeasurer,
    val outer: DrawScope,
    val density: Float,
    val kept: Kept,
    val runs: Runs?,
    val width: Float,
    val height: Float,
) {
    private var scene: Scene3d? = null

    private val pass = ++kept.pass

    private val at = FloatArray(3)
    private val turn = FloatArray(3)
    private val scale3 = FloatArray(3)

    var ops = 0

    private var keptInside: (() -> Env)? = null

    private var alpha = 1f

    private val numbersByDepth = ArrayList<FloatArray>()

    private var depth = 0

    fun eval(
        ev: dev.omalauncher.widgets.lang.Ev,
        env: Env,
    ): Value = inst.budget.eval(ev, env)

    fun DrawScope.paint(
        nodes: List<WNode>,
        env: Env,
    ) {
        for (j in nodes.indices) paintNode(nodes[j], env)
    }

    private fun DrawScope.paintNode(
        n: WNode,
        env: Env,
    ) {
        when (n) {
            is WNode.Draw -> draw(n, env)
            is WNode.If -> paint(if (eval(n.cond, env).truthy) n.then else n.orElse, env)
            is WNode.For -> {
                val list = Builtins.iterable(eval(n.list, env))
                for (i in list.indices) paint(n.body, env.child(list[i], Num(i.toDouble())))
            }
            is WNode.Lets -> paint(n.children, env.lets(n.values))
            else -> {}
        }
    }

    fun DrawScope.paintKept(
        nodes: List<WNode>,
        env: Env,
        fresh: () -> Env,
    ) {
        val runs = runs!!
        var j = 0
        while (j < nodes.size) {
            val n = nodes[j]
            if (runs.isMoving(n)) {
                paintMoving(n, env, fresh)
                j++
                continue
            }
            var end = j + 1
            while (end < nodes.size && !runs.isMoving(nodes[end])) end++
            paintRun(nodes, j, end, env, fresh)
            j = end
        }
    }

    private fun DrawScope.paintMoving(
        n: WNode,
        env: Env,
        fresh: () -> Env,
    ) {
        when (n) {
            is WNode.If -> paintKept(if (eval(n.cond, env).truthy) n.then else n.orElse, env, fresh)
            is WNode.Lets -> {
                val values = n.values
                paintKept(n.children, env.lets(values)) { fresh().lets(values) }
            }
            is WNode.Draw ->
                if (n.children == null) {
                    draw(n, env)
                } else {
                    keptInside = fresh
                    try {
                        draw(n, env)
                    } finally {
                        keptInside = null
                    }
                }
            else -> paintNode(n, env)
        }
    }

    private fun DrawScope.inside(
        children: List<WNode>,
        env: Env,
    ) {
        val fresh = keptInside ?: return paint(children, env)
        keptInside = null
        paintKept(children, env, fresh)
    }

    private fun DrawScope.paintRun(
        nodes: List<WNode>,
        start: Int,
        end: Int,
        env: Env,
        fresh: () -> Env,
    ) {
        val runs = runs!!
        val run = runs.run(nodes, start)
        if (!run.stale && run.end == end) {
            if (ops + run.ops > MAX_OPS) return paintEach(nodes, start, end, env)
            ops += run.ops
            drawLayer(run.layer)
            return
        }
        run.streak = if (run.end == end && run.recorded == runs.frame - 1) run.streak + 1 else 0
        if (run.streak >= CHURN_FRAMES) {
            for (k in start until end) runs.moved(nodes[k])
            return paintEach(nodes, start, end, env)
        }
        run.end = end
        run.stale = false
        run.recorded = runs.frame
        val recordEnv = fresh()
        val before = ops
        var failed: Throwable? = null
        run.recording = true
        try {
            runs.observer.observeReads(run, runs.onStale) {
                run.layer.record(drawContext.density, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                    if (!run.recording) {
                        runs.onStale(run)
                        return@record
                    }
                    for (k in start until end) {
                        val reads = inst.timeReads
                        try {
                            paintNode(nodes[k], recordEnv)
                        } catch (e: Throwable) {
                            failed = e
                            break
                        }
                        if (inst.timeReads != reads) runs.moved(nodes[k])
                    }
                }
            }
        } finally {
            run.recording = false
        }
        run.ops = ops - before
        drawLayer(run.layer)
        if (failed != null || (start until end).any { runs.isMoving(nodes[it]) }) run.stale = true
        failed?.let { throw it }
    }

    private fun DrawScope.paintEach(
        nodes: List<WNode>,
        start: Int,
        end: Int,
        env: Env,
    ) {
        for (k in start until end) paintNode(nodes[k], env)
    }

    private fun f(v: Value) = if (v is Num) v.v.toFloat() else v.num()?.toFloat() ?: 0f

    private fun solid(argb: Int): SolidColor {
        val solids = kept.solids
        solids[argb]?.let { return it }
        if (solids.size >= MAX_SOLIDS) solids.clear()
        return SolidColor(androidx.compose.ui.graphics.Color(argb)).also { solids[argb] = it }
    }

    private fun path(
        n: WNode.Draw,
        points: Value,
        closed: Boolean,
    ): KeptPath<Path>? {
        val paths = kept.paths
        val op =
            paths[n] ?: OpPaths(MAX_KEPT) { Path() }.also {
                if (paths.size >= MAX_KEPT) paths.clear()
                paths[n] = it
            }
        val kp = op.next(pass)
        if (kp.isFor(points, closed)) {
            kp.unchanged()
        } else {
            val size = coords(points)
            if (kp.take(points, closed, scratch, size)) {
                val path = kp.path
                val c = kp.coords
                path.rewind()
                if (size >= 4) {
                    path.moveTo(c[0], c[1])
                    for (k in 2 until size step 2) path.lineTo(c[k], c[k + 1])
                    if (closed) path.close()
                }
            }
        }
        return kp.takeIf { it.size >= 4 }
    }

    private var scratch = FloatArray(32)

    private fun coords(points: Value): Int {
        var size = 0
        for (v in Builtins.iterable(points)) {
            val x: Float
            val y: Float
            when (v) {
                is Lst -> {
                    if (v.items.size < 2) continue
                    x = f(v.items[0])
                    y = f(v.items[1])
                }
                is Obj -> {
                    x = f(v.fields["x"] ?: continue)
                    y = f(v.fields["y"] ?: continue)
                }
                else -> continue
            }
            if (size + 2 > scratch.size) scratch = scratch.copyOf(scratch.size * 2)
            scratch[size++] = x
            scratch[size++] = y
        }
        return size
    }

    private fun textLayouts(n: WNode.Draw): TextLayouts<TextLayoutResult> {
        val texts = instanceTexts.getOrPut(inst) { InstanceTexts() }
        val ops = texts.ops
        if (texts.density != outer.density || texts.fontScale != outer.fontScale || texts.direction != outer.layoutDirection) {
            ops.clear()
            texts.density = outer.density
            texts.fontScale = outer.fontScale
            texts.direction = outer.layoutDirection
        }
        ops[n]?.let { return it }
        if (ops.size >= MAX_KEPT) ops.clear()
        return TextLayouts<TextLayoutResult>(MAX_TEXT_LAYOUTS).also { ops[n] = it }
    }

    private fun palette(palette: Obj): HashMap<Char, Brush?> {
        val palettes = kept.palettes
        followTheme()
        palettes[palette]?.let { return it }
        if (palettes.size >= MAX_KEPT) palettes.clear()
        return HashMap<Char, Brush?>().also { palettes[palette] = it }
    }

    private fun followTheme() {
        val theme = Palette.current
        if (kept.theme !== theme) {
            kept.palettes.clear()
            kept.meshPalettes.clear()
            kept.theme = theme
        }
    }

    private fun WNode.Draw.arg(
        key: String,
        env: Env,
    ): Value? = named[key]?.let { eval(it, env) }

    private val fillOnly = ArrayList<Pair<Brush, DrawStyle>>(2)
    private var stroke: Stroke? = null

    private fun styles(
        fill: Brush?,
        brush: Brush?,
        width: Float,
        cap: StrokeCap,
    ): List<Pair<Brush, DrawStyle>> {
        fillOnly.clear()
        fill?.let { fillOnly += it to Fill }
        if (brush != null) {
            val s = stroke?.takeIf { it.width == width && it.cap == cap } ?: Stroke(width, cap = cap).also { stroke = it }
            fillOnly += brush to s
        }
        return fillOnly
    }

    private fun brush(v: Value?): Brush? =
        when (v) {
            null -> null
            is Gradient -> backgroundBrush(v, Size(1f, 1f), inst)
            else -> Builtins.argb(v, inst)?.let(::solid)
        }

    private fun DrawScope.draw(
        n: WNode.Draw,
        env: Env,
    ) {
        if (++ops > MAX_OPS) throw WidgetError("more than $MAX_OPS drawing calls in one frame")
        if (depth == numbersByDepth.size) numbersByDepth += FloatArray(MAX_ARGS)
        val v = numbersByDepth[depth++]
        try {
            drawOp(n, env, v)
        } finally {
            depth--
        }
    }

    private fun DrawScope.drawOp(
        n: WNode.Draw,
        env: Env,
        v: FloatArray,
    ) {
        val values = if (n.op == "path" || n.op == "text" || n.op == "image" || n.op == "sprite" || n.op == "scene" || n.op == "model") 1 else 0
        val first = if (values > 0) eval(n.args[0], env) else Null
        for (i in values until n.args.size) v[i] = n.args[i].num(env, 0.0).toFloat()
        if (n.op == "model") return model(n, env, first)
        when (n.op) {
            "scene" -> return scene(n, env, first)
            "translate" -> return translate(v[0], v[1]) { inside(n.children!!, env) }
            "rotate" -> return rotate(v[0], Offset(v.opt(n, 1), v.opt(n, 2))) { inside(n.children!!, env) }
            "scale" -> {
                val sx = v[0]
                val sy = if (n.args.size > 1) v[1] else sx
                return scale(sx, sy, Offset(v.opt(n, 2), v.opt(n, 3))) { inside(n.children!!, env) }
            }
            "text" -> {
                val color = Builtins.argb(n.arg("color", env) ?: n.arg("fill", env) ?: Num(0.0), inst)?.let { androidx.compose.ui.graphics.Color(it) } ?: Palette.foreground
                val styled = inst.program.level >= 10
                val layouts = textLayouts(n)
                val style =
                    layouts.style(
                        if (styled) fontFamily(n.arg("font", env), inst) else LauncherStyle.font,
                        n.arg("size", env)?.num() ?: 13.0,
                        (if (styled) weight(n.arg("fontWeight", env)) else null) ?: if (n.arg("bold", env)?.truthy == true) FontWeight.Bold else null,
                        styled && n.arg("italic", env)?.truthy == true,
                        (if (styled) textUnit(n.arg("letterSpacing", env)) else null) ?: TextUnit.Unspecified,
                    )
                val text: CharSequence = if (styled && first is Lst) spans(first, inst) else first.text()
                val layout =
                    layouts[text] ?: measurer
                        .measure(text as? AnnotatedString ?: AnnotatedString(text.toString()), style, layoutDirection = outer.layoutDirection, density = Density(outer.density, outer.fontScale))
                        .also { layouts[text] = it }
                val w = layout.size.width / density
                val h = layout.size.height / density
                val x =
                    when (n.arg("align", env)?.toString()) {
                        "center" -> v[1] - w / 2
                        "end" -> v[1] - w
                        else -> v[1]
                    }
                // Compose measures text in pixels.
                val y = v[2] - h / 2
                scale(1 / density, 1 / density, pivot = Offset.Zero) { drawText(layout, color, topLeft = Offset(x * density, y * density)) }
                return
            }
            "image" -> {
                val color = n.arg("color", env)?.let { Builtins.argb(it, inst) }
                if (first == Null) return
                when (val image = inst.image(first.toString()) ?: return) {
                    is WidgetImage.Raster -> {
                        val bitmap = image.bitmap
                        drawImage(
                            bitmap,
                            dstOffset = IntOffset(v[1].toInt(), v[2].toInt()),
                            dstSize = IntSize(v[3].toInt(), v[4].toInt()),
                            colorFilter =
                                if (bitmap.config == ImageBitmapConfig.Alpha8) {
                                    ColorFilter.tint(androidx.compose.ui.graphics.Color(color ?: Palette.foreground.toArgb()))
                                } else {
                                    null
                                },
                        )
                    }
                    is WidgetImage.Pixels ->
                        translate(v[1], v[2]) {
                            with(PixelPainter(image.art)) {
                                draw(Size(v[3], v[4]), colorFilter = ColorFilter.tint(androidx.compose.ui.graphics.Color(color ?: Palette.foreground.toArgb())))
                            }
                        }
                    is WidgetImage.Vector ->
                        drawIntoCanvas {
                            val tint = color?.let { c -> android.graphics.PorterDuffColorFilter(c, android.graphics.PorterDuff.Mode.SRC_IN) }
                            drawPicture(it.nativeCanvas, image, v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), tint)
                        }
                    is WidgetImage.Animated -> {
                        if (kept.playing && kept.animated.add(image)) image.setPlaying(true)
                        drawIntoCanvas {
                            val tint = color?.let { c -> android.graphics.PorterDuffColorFilter(c, android.graphics.PorterDuff.Mode.SRC_IN) }
                            drawAnimated(it.nativeCanvas, image, v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), tint)
                        }
                    }
                }
                return
            }
            "clip" -> return clipRect(v[0], v[1], v[0] + v[2], v[1] + v[3]) { inside(n.children!!, env) }
            "layer" -> {
                val alpha = v[0].coerceIn(0f, 1f)
                val children = n.children!!
                if (alpha >= 1f) return inside(children, env)
                if (alpha <= 0f) return
                // A layer is an offscreen buffer the size of the canvas.
                val only = children.singleOrNull() as? WNode.Draw
                if (only != null && fadesAlone(only)) {
                    val before = this@Painter.alpha
                    this@Painter.alpha = before * alpha
                    try {
                        return draw(only, env)
                    } finally {
                        this@Painter.alpha = before
                    }
                }
                drawIntoCanvas { c ->
                    c.saveLayer(Rect(Offset.Zero, size), kept.layerPaint.apply { this.alpha = alpha })
                    // Unrestored, the rest of the screen draws into the layer.
                    try {
                        inside(children, env)
                    } finally {
                        c.restore()
                    }
                }
                return
            }
        }
        val width = n.arg("width", env)?.num()?.toFloat() ?: 1f
        val cap =
            when (n.arg("cap", env)?.toString()) {
                "round" -> StrokeCap.Round
                "square" -> StrokeCap.Square
                else -> StrokeCap.Butt
            }
        val stroke = brush(n.arg("stroke", env))
        val fill = brush(n.arg("fill", env)) ?: if (stroke == null) brush(n.arg("color", env)) ?: solid(Palette.foreground.toArgb()) else null
        val styles = styles(fill, stroke, width, cap)

        when (n.op) {
            "rect" -> {
                val r = CornerRadius(n.arg("radius", env)?.num()?.toFloat() ?: 0f)
                for ((b, s) in styles) drawRoundRect(b, Offset(v[0], v[1]), Size(v[2], v[3]), r, alpha = alpha, style = s)
            }
            "circle" -> for ((b, s) in styles) drawCircle(b, v[2], Offset(v[0], v[1]), alpha = alpha, style = s)
            "arc" -> {
                val r = v[2]
                val topLeft = Offset(v[0] - r, v[1] - r)
                for ((b, s) in styles) drawArc(b, v[3] - 90f, v[4], s is Fill, topLeft, Size(2 * r, 2 * r), alpha = alpha, style = s)
            }
            "line" -> drawLine(stroke ?: fill!!, Offset(v[0], v[1]), Offset(v[2], v[3]), width, cap, alpha = alpha)
            "path" -> {
                val kp = path(n, first, n.arg("closed", env)?.truthy == true) ?: return
                if (kp.moved) withTransform({ transform(SKEW_PAST_SKIA_MASK_CACHE) }) { drawPath(n, kp.path, styles) } else drawPath(n, kp.path, styles)
            }
            "sprite" -> {
                val sprite = inst.sprite(first)
                ops += sprite.size - 1
                if (ops > MAX_OPS) throw WidgetError("more than $MAX_OPS drawing calls in one frame (a sprite run counts as one)")
                val x = v[1]
                val y = v[2]
                val px = v[3]
                val paletteObj = n.arg("palette", env) as? Obj
                val palette = paletteObj?.fields
                val brushes = paletteObj?.let(::palette)
                for (i in 0 until sprite.size) {
                    val letter = sprite.letters[i]
                    val b = if (palette == null || brushes == null) fill else brushes.getOrPut(letter) { brush(palette[letter.toString()]) }
                    if (b == null) continue
                    val col = sprite.runs[3 * i]
                    val row = sprite.runs[3 * i + 1]
                    val left = snap(x + col * px)
                    val top = snap(y + row * px)
                    drawRect(b, Offset(left, top), Size(snap(x + (col + sprite.runs[3 * i + 2]) * px) - left, snap(y + (row + 1) * px) - top), alpha = alpha)
                }
            }
        }
    }

    private fun DrawScope.drawPath(
        n: WNode.Draw,
        path: Path,
        styles: List<Pair<Brush, DrawStyle>>,
    ) {
        for ((b, s) in styles) {
            if (s is Fill && "fill" !in n.named) continue
            drawPath(path, b, alpha = alpha, style = s)
        }
    }

    private fun DrawScope.scene(
        n: WNode.Draw,
        env: Env,
        camera: Value,
    ) {
        val s = kept.scene
        val light = n.arg("light", env)?.let { Meshes.vec3(it, 0f, FloatArray(3)) } ?: DEFAULT_LIGHT
        s.begin(Camera.of(camera), width, height, light, n.arg("ambient", env)?.num()?.toFloat() ?: 0.35f, n.arg("fog", env)?.let { Builtins.argb(it, inst) })
        keptInside = null
        scene = s
        try {
            paint(n.children!!, env)
        } finally {
            scene = null
        }
        s.finish()
        if (s.triangles == 0) return
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            val paint = kept.vertexPaint
            paint.alpha = (alpha * 255).toInt()
            for (b in 0 until s.batches) {
                val t = s.batchTexture[b]
                paint.shader = if (t >= 0) s.textures[t] as android.graphics.Shader else null
                val start = s.batchStart[b]
                canvas.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES,
                    s.batchCount[b] * 6,
                    s.verts,
                    start * 6,
                    // Always given, even untextured (no shader, so they're unused): hwui takes the texture pointer as
                    // the array's plus the *vertex* offset, so a null array past the first triangle is a native crash.
                    s.texs,
                    start * 6,
                    s.colors,
                    start * 3,
                    null,
                    0,
                    0,
                    paint,
                )
            }
            paint.shader = null
        }
    }

    private fun model(
        n: WNode.Draw,
        env: Env,
        first: Value,
    ) {
        val s = scene ?: return
        val mesh = first as? Mesh ?: if (first == Null) return else throw WidgetError("model(...) takes a mesh, like cube() or parseObj(text), not ${first.text().take(40)}")
        val args = kept.modelArgs[n] ?: ModelArgs(n.named).also { kept.modelArgs[n] = it }
        val color = args.color?.let { Builtins.argb(eval(it, env), inst) } ?: Palette.foreground.toArgb()
        val palette = if (mesh.palette.isEmpty()) null else meshPalette(mesh, color)
        var shader: android.graphics.Shader? = null
        var tw = 0f
        var th = 0f
        args.image?.let { eval(it, env) }?.takeIf { it != Null }?.let { src ->
            texture(src.toString())?.let { (sh, bitmap) ->
                shader = sh
                tw = bitmap.width.toFloat()
                th = bitmap.height.toFloat()
            }
        }
        s.add(
            mesh,
            vec3(args.at, env, 0f, at),
            vec3(args.turn, env, 0f, turn),
            vec3(args.scale, env, 1f, scale3),
            color,
            palette,
            args.ambient?.let { eval(it, env) }?.num()?.toFloat() ?: Float.NaN,
            args.smooth?.let { eval(it, env) }?.truthy ?: mesh.smooth,
            args.twoSided?.let { eval(it, env) }?.truthy == true,
            shader,
            tw,
            th,
        )
    }

    private fun meshPalette(
        mesh: Mesh,
        color: Int,
    ): IntArray {
        followTheme()
        val palettes = kept.meshPalettes
        palettes[mesh]?.takeIf { it.color == color }?.let { return it.argb }
        if (palettes.size >= MAX_KEPT) palettes.clear()
        val argb = IntArray(mesh.palette.size) { Builtins.argb(mesh.palette[it], inst) ?: color }
        palettes[mesh] = MeshPalette(color, argb)
        return argb
    }

    private fun vec3(
        ev: Ev?,
        env: Env,
        default: Float,
        out: FloatArray,
    ): FloatArray {
        val items = ev?.items
        if (items == null || items.size > 3) return Meshes.vec3(ev?.let { eval(it, env) }, default, out)
        out[0] = default
        out[1] = default
        out[2] = default
        for (i in items.indices) out[i] = items[i].num(env, default.toDouble()).toFloat()
        return out
    }

    private fun texture(src: String): Pair<android.graphics.BitmapShader, android.graphics.Bitmap>? {
        val bitmap = kept.textures.bitmap(inst.image(src) ?: return null) ?: return null
        return kept.textures.shader(bitmap) to bitmap
    }

    private fun fadesAlone(n: WNode.Draw) =
        n.children == null &&
            when (n.op) {
                "sprite", "line" -> true
                "rect", "circle", "arc", "path" -> !("fill" in n.named && "stroke" in n.named)
                else -> false
            }

    private fun FloatArray.opt(
        n: WNode.Draw,
        i: Int,
    ) = if (n.args.size > i) this[i] else 0f

    private fun snap(v: Float) = Math.round(v * density) / density
}

private class Textures(
    private val unit: Boolean,
) {
    private val shaders = IdentityHashMap<android.graphics.Bitmap, android.graphics.BitmapShader>()
    private val svgs = IdentityHashMap<android.graphics.Picture, android.graphics.Bitmap>()
    private val frames = WeakHashMap<WidgetImage.Animated, android.graphics.Bitmap>()

    fun bitmap(image: WidgetImage): android.graphics.Bitmap? =
        when (image) {
            is WidgetImage.Raster -> image.bitmap.asAndroidBitmap()
            is WidgetImage.Pixels -> pixelTile(image.art, SVG_TEXTURE_SIDE, 0, image.art.rows.flatMap { it.toSet() }.associateWith { android.graphics.Color.WHITE })
            is WidgetImage.Vector -> svgBitmap(image)
            is WidgetImage.Animated -> animatedBitmap(image)
        }

    fun shader(bitmap: android.graphics.Bitmap): android.graphics.BitmapShader {
        if (shaders.size >= MAX_KEPT) shaders.clear()
        return shaders.getOrPut(bitmap) {
            android.graphics.BitmapShader(bitmap, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT).apply {
                if (unit) setLocalMatrix(android.graphics.Matrix().apply { setScale(1f / bitmap.width, 1f / bitmap.height) })
            }
        }
    }

    private fun svgBitmap(image: WidgetImage.Vector): android.graphics.Bitmap? {
        val picture = image.picture
        svgs[picture]?.let { return it }
        if (picture.width <= 0 || picture.height <= 0) return null
        val scale = SVG_TEXTURE_SIDE.toFloat() / maxOf(picture.width, picture.height)
        val bitmap = createBitmap(maxOf(1, (picture.width * scale).toInt()), maxOf(1, (picture.height * scale).toInt()))
        drawPicture(android.graphics.Canvas(bitmap), image, 0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        if (svgs.size >= MAX_KEPT) svgs.clear()
        svgs[picture] = bitmap
        return bitmap
    }

    private fun animatedBitmap(image: WidgetImage.Animated): android.graphics.Bitmap? {
        frames[image]?.let { return it }
        if (image.width <= 0 || image.height <= 0) return null
        val bitmap = createBitmap(image.width, image.height)
        drawAnimated(android.graphics.Canvas(bitmap), image, 0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        frames[image] = bitmap
        return bitmap
    }
}

/** Declared for every shader; widget code must not declare them again. */
private const val SHADER_HEADER = "uniform float2 size;\nuniform float time;\n"

private val CLEAR_PIXEL: android.graphics.Bitmap by lazy { createBitmap(1, 1) }

private fun flatFloats(v: Lst): FloatArray {
    var out = FloatArray(16)
    var n = 0
    fun walk(x: Value) {
        if (n >= 4096) return
        if (x is Lst) {
            x.items.forEach(::walk)
        } else {
            if (n == out.size) out = out.copyOf(minOf(2 * n, 4096))
            out[n++] = x.num()?.toFloat() ?: 0f
        }
    }
    walk(v)
    return out.copyOf(n)
}

@RequiresApi(33)
@Composable
internal fun ShaderNode(
    p: Props,
    modifier: Modifier,
) {
    val inst = p.inst
    val code = p.observe("code")?.toString().orEmpty()
    val view = LocalView.current
    val guard = (LocalContext.current.applicationContext as App).runtime.shaderGuard
    val shader =
        remember(code) {
            if (guard.blocks(code)) {
                inst.report("Shader: this phone's graphics driver crashed while drawing it, so it stays off until the phone's next system update")
                return@remember null
            }
            // A shader that would hang the GPU freezes the screen every time the page shows.
            ShaderCost.problem(code)?.let {
                inst.report("Shader: $it")
                return@remember null
            }
            runCatching { RuntimeShader(SHADER_HEADER + code) }.onFailure { inst.report("Shader: ${it.message}") }.getOrNull()
        }
    val fallback = p.color("fallback") { Palette.surface }
    if (shader == null) {
        Spacer(modifier.drawBehind { drawRect(fallback()) })
        return
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    val images = remember(code) { Compiler.shaderImages(code) }
    val textures = remember(shader) { Textures(unit = true) }
    val readsTime = remember(code) { Compiler.shaderReadsTime(code) }
    // Every frame over every pixel costs a lot of GPU (manga on a Galaxy Tab A8: 125 ms a frame).
    Spacer(
        (if (readsTime) modifier.graphicsLayer() else modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }).drawBehind {
            val started = System.nanoTime()
            inst.drawing {
                shader.setFloatUniform("size", size.width, size.height)
                if (readsTime) shader.setFloatUniform("time", inst.time().toFloat())
                val uniforms = (p.now("uniforms") as? Obj)?.fields.orEmpty()
                // Android needs a shader for every image before drawing.
                for (name in images) {
                    val src = uniforms[name]?.takeIf { it != Null }?.toString()
                    val sampler = textures.shader(src?.let(inst::image)?.let(textures::bitmap) ?: CLEAR_PIXEL)
                    // The regex also matches a name in a comment; Android throws for one the code doesn't declare.
                    try {
                        shader.setInputShader(name, sampler)
                    } catch (e: IllegalArgumentException) {
                        inst.report("Shader image '$name': ${e.message}")
                    }
                }
                uniforms.forEach { (name, v) ->
                    if (name in images) return@forEach
                    try {
                        when {
                            v is Lst -> shader.setFloatUniform(name, flatFloats(v))
                            v.num() != null -> shader.setFloatUniform(name, v.num()!!.toFloat())
                            else ->
                                Builtins.argb(v, inst)?.let { c ->
                                    val col = androidx.compose.ui.graphics.Color(c)
                                    shader.setFloatUniform(name, col.red, col.green, col.blue, col.alpha)
                                }
                        }
                    } catch (e: IllegalArgumentException) {
                        inst.report("Shader uniform '$name': ${e.message}")
                    }
                }
            }
            guard.watchFirstDraw(code, view)
            drawRect(brush)
            inst.recordDraw(System.nanoTime() - started)
        },
    )
}
