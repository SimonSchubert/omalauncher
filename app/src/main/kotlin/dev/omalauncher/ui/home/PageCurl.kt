package dev.omalauncher.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val NX = 56
private const val NY = 30
private const val COUNT = (NX + 1) * (NY + 1)
private const val EYE = 4.5f
private const val SIN = .1f
private const val LL = .9f
private const val PI_F = PI.toFloat()

private fun cl(x: Float) = if (x < 0f) 0f else if (x > 1f) 1f else x

private fun sst(
    a: Float,
    b: Float,
    x: Float,
): Float {
    val t = cl((x - a) / (b - a))
    return t * t * (3 - 2 * t)
}

internal fun reducedMotion(context: Context): Boolean =
    runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

internal fun pagesCurl(
    pageTurn: String,
    reduced: Boolean,
): Boolean = pageTurn == "curl" && !reduced

internal fun curlGoesOver(
    p: Float,
    vel: Float,
): Boolean = p + .16f * vel > .5f

internal fun curlStartsLeft(
    at: Float,
    leaf: Int,
    dragDx: Float,
    settledPage: Int,
): Boolean =
    when {
        dragDx < -1f -> false
        dragDx > 1f -> true
        settledPage <= leaf -> false
        settledPage >= leaf + 1 -> true
        else -> at - leaf >= .5f
    }

internal fun curlReleaseVelocity(
    sheetVel: Float,
    flingVel: Float?,
    heldStill: Boolean,
): Float {
    if (heldStill) return 0f
    if (flingVel == null || abs(flingVel) < .25f) return sheetVel
    return if (sheetVel * flingVel > 0f) {
        if (abs(flingVel) > abs(sheetVel)) flingVel else sheetVel
    } else {
        flingVel
    }
}

internal class CurlSheet(private val tall: Float) {
    var p = 0f
        private set
    var vp = 0f
        private set
    private var tilt = 0f
    private var vt = 0f
    private var flut = 0f
    private var vf2 = 0f
    private var lag = 0f
    private var sg = .9f
    private var vf = .8f
    private var fx = 0f
    private var fy = 0f
    private var fy0 = 0f
    private var x0 = 0f
    private var off = 0f
    var drag = false
        private set
    private var to = 0f
    private var free = 0f

    val at = FloatArray(COUNT * 3)
    val angle = FloatArray(COUNT)

    private var arc = 0f
    private var start = 0f
    private var flutter = 0f

    private fun profile(
        p: Float,
        fl: Float,
    ) {
        arc = sst(0f, .55f, p) * PI_F
        start = SIN - (SIN + LL) * sst(.3f, 1f, p)
        flutter = fl * sin(PI_F * p)
    }

    private fun bend(s: Float): Float {
        val t = cl((s - start) / LL)
        val a = arc * t * t * (3 - 2 * t) - flutter * s * s
        return if (a < -.3f) -.3f else if (a > PI_F + .3f) PI_F + .3f else a
    }

    fun grabX(p: Float): Float {
        profile(p, flut)
        val n = 40
        val ds = sg / n
        var x = 0f
        var a = bend(0f)
        for (i in 1..n) {
            val b = bend(i * ds)
            x += ds * cos((a + b) / 2)
            a = b
        }
        return x
    }

    fun build() {
        var k = 0
        var q = 0
        val ds = 1f / NX
        for (j in 0..NY) {
            val v = j.toFloat() / NY
            profile(cl(p + tilt * (v - vf) - lag * abs(v - vf)), flut)
            var x = 0f
            var z = 0f
            var a = bend(0f)
            for (i in 0..NX) {
                if (i > 0) {
                    val b = bend(i * ds)
                    val m = (a + b) / 2
                    x += ds * cos(m)
                    z += ds * sin(m)
                    if (z < 0f) z = 0f
                    a = b
                }
                at[k++] = x
                at[k++] = v * tall
                at[k++] = z
                angle[q++] = a
            }
        }
    }

    private fun soft(dt: Float) {
        val env = sin(PI_F * cl(p))
        val want = if (drag) (.45f * (2 * vf - 1) - 1.1f * (fy - fy0) / tall).coerceIn(-.6f, .6f) * env else 0f
        var a = -90f * (tilt - want) - 2 * sqrt(90f) * .5f * vt
        vt += a * dt
        tilt += vt * dt
        val trail = (.34f * vp).coerceIn(-.75f, .75f)
        a = -150f * (flut - trail) - 2 * sqrt(150f) * .45f * vf2
        vf2 += a * dt
        flut += vf2 * dt
        lag += ((.05f * vp).coerceIn(-.14f, .14f) - lag) * min(1f, dt * 12)
    }

    fun hold(p: Float) {
        this.p = cl(p)
        to = this.p
        drag = false
        vp = 0f
        vt = 0f
        vf2 = 0f
        tilt = 0f
        flut = 0f
        lag = 0f
    }

    fun drive(
        p: Float,
        dt: Float,
    ) {
        val next = cl(p)
        if (dt > 0f) vp += ((next - this.p) / dt - vp) * min(1f, dt * 16)
        this.p = next
        drag = false
        soft(dt.coerceIn(.001f, .034f))
    }

    fun grab(
        x: Float,
        y: Float,
    ) {
        val right = p < .5f
        sg = if (right) x.coerceIn(.35f, .97f) else if (x < 0f) (-x).coerceIn(.35f, .97f) else .9f
        vf = (y / tall).coerceIn(.05f, .95f)
        fx = x
        x0 = x
        fy = y
        fy0 = y
        off = x - grabX(p)
        drag = true
        free = 0f
    }

    fun move(
        x: Float,
        y: Float,
    ) {
        fx = x
        fy = y
    }

    fun release(
        over: Boolean,
        vel: Float,
    ) {
        drag = false
        to = if (over) 1f else 0f
        vp = vel
        free = 0f
    }

    fun tick(seconds: Float): Boolean {
        val dt = seconds.coerceIn(.001f, .034f)
        var rest = false
        if (drag) {
            val toward = if (off * (fx - x0) > 0f) abs(fx - x0) else 0f
            val want = fx - off * (1 - toward / .5f).coerceAtLeast(0f)
            var lo = 0f
            var hi = 1f
            repeat(22) {
                val m = (lo + hi) / 2
                if (grabX(m) > want) lo = m else hi = m
            }
            val np = p + ((lo + hi) / 2 - p) * (1 - exp(-dt * 40))
            val v = (np - p) / dt
            vp += (v - vp) * min(1f, dt * 16)
            p = np
        } else {
            val k = 105f
            val a = -k * (p - to) - 2 * sqrt(k) * .95f * vp
            vp += a * dt
            p += vp * dt
            if (p <= 0f) {
                p = 0f
                if (vp < 0f) vp = 0f
            }
            if (p >= 1f) {
                p = 1f
                if (vp > 0f) vp = 0f
            }
            free += dt
            rest = (abs(p - to) < .004f && abs(vp) < .05f && abs(tilt) < .01f && abs(flut) < .03f) || free > 1.4f
        }
        soft(dt)
        return rest
    }
}

internal data class CurlStepOutcome(
    val turning: Boolean,
    val clearStills: Boolean = false,
    val beganNew: Boolean = false,
    val done: Boolean = false,
    val idle: Boolean = false,
    val snapTo: Int? = null,
)

internal data class CurlLetGoOutcome(
    val target: Int?,
    val clearStills: Boolean = false,
    val turning: Boolean = false,
)

internal class CurlTurnMachine {
    var sheet: CurlSheet? = null
        private set
    var leaf = 0
        private set
    var fromDown = false
        private set
    var lyingLeft = false
        private set
    var led = false
        private set
    var decided: Int? = null
        private set
    var flingConsumed = false
        private set

    fun reset() {
        sheet = null
        fromDown = false
        led = false
        decided = null
        flingConsumed = false
    }

    private fun beginSheet(
        newLeaf: Int,
        startLeft: Boolean,
        initialP: Float,
        first: Boolean,
        aspect: Float,
        keepLed: Boolean,
    ) {
        fromDown = first
        leaf = newLeaf
        lyingLeft = startLeft
        sheet = CurlSheet(aspect).also { it.hold(initialP) }
        if (!keepLed) led = false
        decided = null
        flingConsumed = false
    }

    private fun begin(
        at: Float,
        pageCount: Int,
        settledPage: Int,
        first: Boolean,
        dragDxPx: Float,
        aspect: Float,
    ) {
        val maxLeaf = (pageCount - 2).coerceAtLeast(0)
        val newLeaf = floor(at).toInt().coerceIn(0, maxLeaf)
        val startLeft = curlStartsLeft(at, newLeaf, dragDxPx, settledPage)
        beginSheet(
            newLeaf = newLeaf,
            startLeft = startLeft,
            initialP = if (startLeft) 1f else 0f,
            first = first,
            aspect = aspect,
            keepLed = false,
        )
    }

    private fun syncLeafForPosition(
        at: Float,
        pageCount: Int,
        aspect: Float,
        keepLed: Boolean,
    ): Boolean {
        val maxLeaf = (pageCount - 2).coerceAtLeast(0)
        if (at > leaf + 1.001f && leaf < maxLeaf) {
            val nextLeaf = floor(at).toInt().coerceIn(0, maxLeaf)
            beginSheet(
                newLeaf = nextLeaf,
                startLeft = false,
                initialP = (at - nextLeaf).coerceIn(0f, 1f),
                first = false,
                aspect = aspect,
                keepLed = keepLed,
            )
            return true
        }
        if (at < leaf - .001f && leaf > 0) {
            val nextLeaf = floor(at).toInt().coerceIn(0, maxLeaf)
            beginSheet(
                newLeaf = nextLeaf,
                startLeft = true,
                initialP = (at - nextLeaf).coerceIn(0f, 1f),
                first = false,
                aspect = aspect,
                keepLed = keepLed,
            )
            return true
        }
        return false
    }

    private fun decide(
        s: CurlSheet,
        at: Float,
        per: Int,
        heldStill: Boolean,
        flingVel: Float?,
        force: Boolean,
    ) {
        if (!force && decided != null) return
        val vel = curlReleaseVelocity(s.vp, flingVel, heldStill)
        val progress = (at - leaf).coerceIn(0f, 1f)
        val far = if (per != 1) s.p else if (lyingLeft) minOf(s.p, progress) else maxOf(s.p, progress)
        val over = curlGoesOver(far, vel)
        s.release(over, vel)
        decided = if (over) leaf + 1 else leaf
    }

    fun step(
        at: Float,
        pageCount: Int,
        settledPage: Int,
        moving: Boolean,
        held: Boolean,
        fingerX: Float,
        fingerY: Float,
        fingerDownX: Float,
        fingerDownY: Float,
        dragDxPx: Float,
        aspect: Float,
        per: Int,
        dt: Float,
        heldStill: Boolean,
    ): CurlStepOutcome {
        val whole = abs(at - Math.round(at)) < .001f
        var clearStills = false
        var beganNew = false
        var s = sheet
        if (s != null && held && !s.drag && decided != null && whole) {
            reset()
            return CurlStepOutcome(turning = false, clearStills = true, idle = true, done = !moving)
        }
        if (s == null) {
            if (whole) return CurlStepOutcome(turning = false, idle = true, done = !moving)
            begin(at, pageCount, settledPage, first = held, dragDxPx = if (held) dragDxPx else 0f, aspect = aspect)
            s = sheet!!
            beganNew = true
        }
        if (held) {
            if (syncLeafForPosition(at, pageCount, aspect, keepLed = true)) {
                s = sheet!!
                clearStills = true
                beganNew = true
            }
            if (!s.drag) {
                val gx = if (fromDown) fingerDownX else fingerX
                val gy = if (fromDown) fingerDownY else fingerY
                fromDown = false
                s.grab(gx, gy)
                decided = null
                flingConsumed = false
            }
            s.move(fingerX, fingerY)
            led = true
            s.tick(dt)
        } else if (led) {
            decide(s, at, per, heldStill, flingVel = null, force = false)
            val rest = s.tick(dt)
            if (rest && !moving) {
                val snap = decided?.takeIf { abs(at - it) > .01f }
                return CurlStepOutcome(turning = true, clearStills = clearStills, beganNew = beganNew, done = true, snapTo = snap)
            }
        } else {
            if (whole && !moving) {
                return CurlStepOutcome(turning = true, clearStills = clearStills, beganNew = beganNew, done = true)
            }
            if (syncLeafForPosition(at, pageCount, aspect, keepLed = false)) {
                s = sheet!!
                clearStills = true
                beganNew = true
            }
            s.drive(at - leaf, dt)
        }
        return CurlStepOutcome(turning = true, clearStills = clearStills, beganNew = beganNew, done = false)
    }

    fun letGo(
        at: Float,
        pageCount: Int,
        per: Int,
        aspect: Float,
        heldStill: Boolean,
        flingVel: Float?,
    ): CurlLetGoOutcome {
        if (sheet == null) return CurlLetGoOutcome(target = null, turning = false)
        if (!led || flingConsumed) {
            reset()
            return CurlLetGoOutcome(target = null, clearStills = true, turning = false)
        }
        val switched = syncLeafForPosition(at, pageCount, aspect, keepLed = true)
        val active = sheet!!
        decide(active, at, per, heldStill, flingVel = flingVel, force = true)
        flingConsumed = true
        return CurlLetGoOutcome(target = decided, clearStills = switched, turning = true)
    }
}

private class CurlPainter {
    private val xy = FloatArray(COUNT * 2)
    private val uv = FloatArray(COUNT * 2)
    private val shade = FloatArray(COUNT * 2)
    private val lit = IntArray(COUNT * 2)
    private val under = IntArray(COUNT * 2)
    private val dark = IntArray(COUNT * 2)
    private val faceUp = ShortArray(NX * NY * 6)
    private val faceDown = ShortArray(NX * NY * 6)
    private val all = ShortArray(NX * NY * 6)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    private var shaderOf: Bitmap? = null
    private var shader: BitmapShader? = null
    private var backShaderOf: Bitmap? = null
    private var backShader: BitmapShader? = null

    init {
        var o = 0
        for (j in 0 until NY) for (i in 0 until NX) {
            val a = j * (NX + 1) + i
            val b = a + 1
            val c = a + NX + 1
            val d = c + 1
            for (x in intArrayOf(a, c, b, b, c, d)) all[o++] = x.toShort()
        }
    }

    private fun tint(
        argb: Int,
        by: Float,
    ): Int {
        val r = ((argb shr 16 and 0xff) * by).toInt()
        val g = ((argb shr 8 and 0xff) * by).toInt()
        val b = ((argb and 0xff) * by).toInt()
        return (0xff shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun draw(
        canvas: Canvas,
        sheet: CurlSheet,
        spine: Float,
        top: Float,
        wide: Float,
        high: Float,
        cx: Float,
        cy: Float,
        front: Bitmap?,
        frontLeft: Float,
        back: Bitmap?,
        backLeft: Float,
        paper: Int,
        shadow: Int,
    ) {
        sheet.build()
        val at = sheet.at
        val gutter = sin(PI_F * cl(sheet.p))
        val ln = sqrt(.32f * .32f + .22f * .22f + .92f * .92f)
        val lx = -.32f / ln
        val lz = .92f / ln
        var k = 0
        for (j in 0..NY) {
            val v = j.toFloat() / NY
            for (i in 0..NX) {
                val s = i.toFloat() / NX
                val x = at[k * 3]
                val y = at[k * 3 + 1]
                val z = at[k * 3 + 2]
                val w = 1 - z / EYE
                xy[k * 2] = cx + (spine + x * wide - cx) / w
                xy[k * 2 + 1] = cy + (top + y * wide - cy) / w
                uv[k * 2] = s * wide
                uv[k * 2 + 1] = v * high
                val a = sheet.angle[k]
                val d = -sin(a) * lx + cos(a) * lz
                val fold = 1 - .24f * gutter * exp(-s / .05f)
                val up = (.5f + .5f * sst(0f, .92f, cl(d))) * fold
                val down = (.5f + .5f * sst(0f, .92f, cl(-d))) * fold
                lit[k] = tint(-1, up)
                under[k] = tint(-1, down)
                shade[k * 2] = spine + (x + z * .32f) * wide
                shade[k * 2 + 1] = top + (y + z * .10f) * wide
                val edge = sst(0f, .08f, 1 - s) * sst(0f, .05f, v) * sst(0f, .05f, 1 - v)
                val alpha = .6f * sst(.004f, .07f, z) / (1 + z * z / .09f) * edge
                dark[k] = ((alpha * 255).toInt() shl 24) or (shadow and 0xffffff)
                k++
            }
        }
        var up = 0
        var down = 0
        for (j in 0 until NY) for (i in 0 until NX) {
            val a = j * (NX + 1) + i
            val o = (j * NX + i) * 6
            if (cos((sheet.angle[a] + sheet.angle[a + 1]) / 2) >= 0f) {
                all.copyInto(faceUp, up, o, o + 6)
                up += 6
            } else {
                all.copyInto(faceDown, down, o, o + 6)
                down += 6
            }
        }
        paint.shader = null
        paint.color = -1
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, COUNT * 2, shade, 0, null, 0, dark, 0, all, 0, all.size, paint)
        face(canvas, faceUp, up, lit, front, frontLeft, wide, false, paper)
        face(canvas, faceDown, down, under, back, backLeft, wide, true, paper)
        paint.shader = null
    }

    private fun face(
        canvas: Canvas,
        indices: ShortArray,
        count: Int,
        light: IntArray,
        picture: Bitmap?,
        left: Float,
        wide: Float,
        mirrored: Boolean,
        paper: Int,
    ) {
        if (count == 0) return
        for (i in 0 until COUNT) dark[i] = tint(paper, (light[i] and 0xff) / 255f)
        paint.shader = null
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, COUNT * 2, xy, 0, null, 0, dark, 0, indices, 0, count, paint)
        if (picture == null || picture.isRecycled) return
        val s =
            if (mirrored) {
                if (backShaderOf !== picture) {
                    backShader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    backShaderOf = picture
                }
                backShader!!
            } else {
                if (shaderOf !== picture) {
                    shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    shaderOf = picture
                }
                shader!!
            }
        if (mirrored) {
            matrix.setScale(-1f, 1f)
            matrix.postTranslate(wide + left, 0f)
        } else {
            matrix.setTranslate(-left, 0f)
        }
        s.setLocalMatrix(matrix)
        paint.shader = s
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, COUNT * 2, xy, 0, uv, 0, light, 0, indices, 0, count, paint)
    }

    fun forget() {
        shader = null
        shaderOf = null
        backShader = null
        backShaderOf = null
    }
}

internal class PageCurlStage(private val pager: PagerState) {
    var on by mutableStateOf(false)
    var isSpread: (Int) -> Boolean = { false }
    var paper = Color.White
    var shadow = Color(0xff3c1e0a)
    var turning by mutableStateOf(false)
        private set
    private var frame by mutableIntStateOf(0)
    private var broken = false

    private val layers = HashMap<Int, GraphicsLayer>()
    private val stills = HashMap<Int, Bitmap>()
    private val asked = HashSet<Int>()
    private val takenAt = HashMap<Int, Long>()
    private var beganAt = 0L
    private var shownAtBegin = 0
    private val painter = CurlPainter()
    private val machine = CurlTurnMachine()

    private var finger: Offset? = null
    private var fingerId: PointerId? = null
    private var fingerDown = Offset.Zero
    private var movedAt = 0L
    private var dragging = false
    private var width = 1f
    private var height = 1f

    private companion object {
        const val LATE_MS = 1200L
        const val AGAIN_MS = 120L
    }

    private val position get() = pager.currentPage + pager.currentPageOffsetFraction

    private fun bookAt(leaf: Int): Boolean = isSpread(leaf) && isSpread(leaf + 1)

    private fun activePer(): Int = if (bookAt(machine.leaf)) 2 else 1

    private fun activeSpine(): Float = if (activePer() == 2) width / 2f else 0f

    private fun activeWide(): Float = if (activePer() == 2) width / 2f else width

    @Composable
    fun slot(index: Int): Modifier {
        if (!on) return Modifier
        val layer = rememberGraphicsLayer()
        DisposableEffect(index, layer) {
            layers[index] = layer
            onDispose { if (layers[index] === layer) layers.remove(index) }
        }
        return Modifier.drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            if (!turning) drawLayer(layer) else clipRect(0f, 0f, 0f, 0f) { drawLayer(layer) }
        }
    }

    fun over(): Modifier =
        if (!on) {
            Modifier
        } else {
            Modifier
                .drawWithContent {
                    drawContent()
                    width = size.width
                    height = size.height
                    if (turning) turn()
                }.pointerInput(this) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val active = event.changes.firstOrNull { it.pressed }
                            val at = active?.position
                            val id = active?.id
                            if (at != null && (finger == null || id != fingerId)) fingerDown = at
                            if (at != null && at != finger) movedAt = SystemClock.uptimeMillis()
                            finger = at
                            fingerId = id
                        }
                    }
                }
        }

    private fun DrawScope.flat(index: Int) {
        val layer = layers[index]
        if (layer != null && !layer.isReleased) drawLayer(layer) else stills[index]?.let { drawImage(it.asImageBitmap()) }
    }

    private fun DrawScope.turn() {
        if (frame < 0) return
        val s = machine.sheet ?: return
        val leaf = machine.leaf
        val book = bookAt(leaf)
        val w = size.width
        val h = size.height
        val spine = if (book) w / 2f else 0f
        val wide = if (book) w / 2f else w
        if (book) {
            clipRect(0f, 0f, w / 2f, h) { flat(leaf) }
            clipRect(w / 2f, 0f, w, h) { flat(leaf + 1) }
        } else {
            flat(leaf + 1)
        }
        val front = stills[leaf]
        val back = if (book) stills[leaf + 1] else null
        if (s.p < .5f && front == null) {
            clipRect(spine, 0f, w, h) { flat(leaf) }
            return
        }
        if (book && s.p >= .5f && back == null) {
            clipRect(0f, 0f, w / 2f, h) { flat(leaf + 1) }
            return
        }
        drawIntoCanvas {
            painter.draw(it.nativeCanvas, s, spine, 0f, wide, h, w / 2f, h / 2f, front, spine, back, 0f, paper.toArgb(), shadow.toArgb())
        }
    }

    private fun late(
        scope: CoroutineScope,
        index: Int,
    ) {
        if (index == shownAtBegin || index !in stills) return
        val now = SystemClock.uptimeMillis()
        if (now - beganAt > LATE_MS || now - (takenAt[index] ?: 0L) < AGAIN_MS) return
        still(scope, index, again = true)
    }

    private fun still(
        scope: CoroutineScope,
        index: Int,
        again: Boolean = false,
    ) {
        if ((!again && index in stills) || index in asked) return
        val layer = layers[index] ?: return
        if (layer.isReleased || layer.size.width <= 0 || layer.size.height <= 0) return
        asked += index
        scope.launch {
            try {
                val picture = layer.toImageBitmap().asAndroidBitmap()
                if (turning) {
                    stills[index] = picture
                    takenAt[index] = SystemClock.uptimeMillis()
                }
                frame++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                broken = true
            } finally {
                asked -= index
            }
        }
    }

    fun letGo(initialVelocity: Float = 0f): Int? {
        if (!turning) return null
        val span = (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing).toFloat()
        val flingVel = if (span > 0f && initialVelocity != 0f) initialVelocity / span else null
        val out =
            machine.letGo(
                at = position,
                pageCount = pager.pageCount,
                per = activePer(),
                aspect = height / activeWide().coerceAtLeast(1f),
                heldStill = SystemClock.uptimeMillis() - movedAt > 100,
                flingVel = flingVel,
            )
        if (out.clearStills) {
            stills.clear()
            if (out.turning) {
                beganAt = SystemClock.uptimeMillis()
                shownAtBegin = pager.settledPage
            }
        }
        turning = out.turning
        return out.target
    }

    fun pixelsTo(target: Int): Float = (target - position) * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing)

    suspend fun run() =
        coroutineScope {
            launch {
                pager.interactionSource.interactions.collect {
                    when (it) {
                        is DragInteraction.Start -> dragging = true
                        is DragInteraction.Stop, is DragInteraction.Cancel -> dragging = false
                    }
                }
            }
            while (true) {
                snapshotFlow { on && !broken && abs(pager.currentPageOffsetFraction) > .001f }.first { it }
                turnOnce(this)
            }
        }

    private suspend fun turnOnce(scope: CoroutineScope) {
        var last = 0L
        var idle = 0
        try {
            while (on && !broken) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1f / 60 else (now - last) / 1e9f
                last = now
                val at = position
                val moving = pager.isScrollInProgress
                val f = finger
                val held = dragging && f != null
                val spine = activeSpine()
                val wide = activeWide().coerceAtLeast(1f)
                val step =
                    machine.step(
                        at = at,
                        pageCount = pager.pageCount,
                        settledPage = pager.settledPage,
                        moving = moving,
                        held = held,
                        fingerX = if (f != null) (f.x - spine) / wide else 0f,
                        fingerY = if (f != null) f.y / wide else 0f,
                        fingerDownX = (fingerDown.x - spine) / wide,
                        fingerDownY = fingerDown.y / wide,
                        dragDxPx = if (f != null) f.x - fingerDown.x else 0f,
                        aspect = height / wide,
                        per = activePer(),
                        dt = dt,
                        heldStill = SystemClock.uptimeMillis() - movedAt > 100,
                    )
                if (step.clearStills) stills.clear()
                if (step.beganNew) {
                    beganAt = SystemClock.uptimeMillis()
                    shownAtBegin = pager.settledPage
                }
                turning = step.turning
                if (step.idle) {
                    if (step.done && ++idle > 2) break
                    continue
                }
                idle = 0
                if (step.turning) {
                    still(scope, machine.leaf)
                    still(scope, machine.leaf + 1)
                    late(scope, machine.leaf)
                    late(scope, machine.leaf + 1)
                }
                if (step.done) {
                    step.snapTo?.let { pager.scrollToPage(it) }
                    break
                }
                frame++
            }
        } finally {
            turning = false
            machine.reset()
            stills.clear()
            painter.forget()
        }
    }
}

internal class CurlFling(
    private val stage: PageCurlStage,
    private val usual: TargetedFlingBehavior,
) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        val target = stage.letGo(initialVelocity) ?: return with(usual) { performFling(initialVelocity, onRemainingDistanceUpdated) }
        var last = 0L
        while (true) {
            val left = stage.pixelsTo(target)
            onRemainingDistanceUpdated(left)
            if (abs(left) < .5f) break
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60 else ((now - last) / 1e9f).coerceIn(.001f, .034f)
            last = now
            val step = if (abs(left) < 2f) left else left * (1 - exp(-dt * 24))
            if (scrollBy(step) == 0f) break
        }
        return 0f
    }
}
