package dev.omalauncher.pp.ui.home

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import dev.omalauncher.pp.system.changeObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

internal const val MESH_COLUMNS = 56
internal const val MESH_ROWS = 30
private const val MESH_POINTS = (MESH_COLUMNS + 1) * (MESH_ROWS + 1)
private const val EYE_DISTANCE = 4.5f
private const val EDGE_BLEED = 2f
private const val BEND_START = .1f
private const val BEND_LENGTH = .9f
private const val ARC_FULL_AT = .55f
private const val BEND_TRAVELS_FROM = .3f
private const val MOST_OVERBEND = .3f

private const val TURN_STIFFNESS = 105f
private const val TURN_DAMPING = .95f
private const val TILT_STIFFNESS = 90f
private const val TILT_DAMPING = .5f
private const val FLUTTER_STIFFNESS = 150f
private const val FLUTTER_DAMPING = .45f

private const val TILT_BY_GRAB_ROW = .45f
private const val TILT_BY_DRAG = 1.1f
private const val MOST_TILT = .6f
private const val FLUTTER_BY_SPEED = .34f
private const val MOST_FLUTTER = .75f
private const val ROW_LAG_BY_SPEED = .05f
private const val MOST_ROW_LAG = .14f

private const val ROW_LAG_RATE = 12
private const val SPEED_RATE = 16
private const val PAGER_CATCH_UP_RATE = 24
private const val FINGER_CATCH_UP_RATE = 40

private const val RELEASE_LOOKAHEAD_SECONDS = .16f
private const val SLOWEST_FLING = .25f
private const val SLACK_GONE_AFTER = .5f
private const val LONGEST_SETTLE_SECONDS = 1.4f
private const val SHORTEST_STEP_SECONDS = .001f
private const val LONGEST_STEP_SECONDS = .034f
private const val HELD_STILL_MS = 100
private const val PI_F = PI.toFloat()

private fun clamp01(x: Float) = if (x < 0f) 0f else if (x > 1f) 1f else x

private fun smoothstep(
    from: Float,
    to: Float,
    x: Float,
): Float {
    val t = clamp01((x - from) / (to - from))
    return t * t * (3 - 2 * t)
}

private fun springPull(
    stiffness: Float,
    damping: Float,
    offset: Float,
    speed: Float,
): Float = -stiffness * offset - 2 * sqrt(stiffness) * damping * speed

private fun animationsOff(resolver: ContentResolver): Boolean =
    runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

@Composable
internal fun reducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var off by remember(resolver) { mutableStateOf(animationsOff(resolver)) }
    DisposableEffect(resolver) {
        val observer = changeObserver(Handler(Looper.getMainLooper())) { off = animationsOff(resolver) }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return off
}

internal fun pagesCurl(
    pageTurn: String,
    reduced: Boolean,
): Boolean = pageTurn == "curl" && !reduced

internal fun curlGoesOver(
    progress: Float,
    speed: Float,
): Boolean = progress + RELEASE_LOOKAHEAD_SECONDS * speed > .5f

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
    sheetSpeed: Float,
    flingSpeed: Float?,
    heldStill: Boolean,
): Float {
    if (heldStill) return 0f
    if (flingSpeed == null || abs(flingSpeed) < SLOWEST_FLING) return sheetSpeed
    return if (sheetSpeed * flingSpeed > 0f) {
        if (abs(flingSpeed) > abs(sheetSpeed)) flingSpeed else sheetSpeed
    } else {
        flingSpeed
    }
}

internal class CurlSheet(private val height: Float) {
    var progress = 0f
        private set
    var speed = 0f
        private set
    private var tilt = 0f
    private var tiltSpeed = 0f
    private var flutter = 0f
    private var flutterSpeed = 0f
    private var rowLag = 0f
    private var grabReach = .9f
    private var grabRow = .8f
    private var fingerX = 0f
    private var fingerY = 0f
    private var fingerDownX = 0f
    private var fingerDownY = 0f
    private var grabSlack = 0f
    var held = false
        private set
    private var target = 0f
    private var secondsLoose = 0f

    val points = FloatArray(MESH_POINTS * 3)
    val angles = FloatArray(MESH_POINTS)

    private var bendArc = 0f
    private var bendStart = 0f
    private var bendFlutter = 0f

    private fun shape(
        progress: Float,
        flutter: Float,
    ) {
        bendArc = smoothstep(0f, ARC_FULL_AT, progress) * PI_F
        bendStart = BEND_START - (BEND_START + BEND_LENGTH) * smoothstep(BEND_TRAVELS_FROM, 1f, progress)
        bendFlutter = flutter * sin(PI_F * progress)
    }

    private fun angleAt(along: Float): Float {
        val t = clamp01((along - bendStart) / BEND_LENGTH)
        val a = bendArc * t * t * (3 - 2 * t) - bendFlutter * along * along
        return if (a < -MOST_OVERBEND) -MOST_OVERBEND else if (a > PI_F + MOST_OVERBEND) PI_F + MOST_OVERBEND else a
    }

    fun grabbedX(progress: Float): Float {
        shape(progress, flutter)
        val steps = 40
        val step = grabReach / steps
        var x = 0f
        var a = angleAt(0f)
        for (i in 1..steps) {
            val b = angleAt(i * step)
            x += step * cos((a + b) / 2)
            a = b
        }
        return x
    }

    fun build() {
        var p = 0
        var q = 0
        val step = 1f / MESH_COLUMNS
        for (row in 0..MESH_ROWS) {
            val v = row.toFloat() / MESH_ROWS
            shape(clamp01(progress + tilt * (v - grabRow) - rowLag * abs(v - grabRow)), flutter)
            var x = 0f
            var z = 0f
            var a = angleAt(0f)
            for (column in 0..MESH_COLUMNS) {
                if (column > 0) {
                    val b = angleAt(column * step)
                    val mid = (a + b) / 2
                    x += step * cos(mid)
                    z += step * sin(mid)
                    if (z < 0f) z = 0f
                    a = b
                }
                points[p++] = x
                points[p++] = v * height
                points[p++] = z
                angles[q++] = a
            }
        }
    }

    private fun settle(dt: Float) {
        val envelope = sin(PI_F * clamp01(progress))
        val wantTilt = if (held) (TILT_BY_GRAB_ROW * (2 * grabRow - 1) - TILT_BY_DRAG * (fingerY - fingerDownY) / height).coerceIn(-MOST_TILT, MOST_TILT) * envelope else 0f
        tiltSpeed += springPull(TILT_STIFFNESS, TILT_DAMPING, tilt - wantTilt, tiltSpeed) * dt
        tilt += tiltSpeed * dt
        val trail = (FLUTTER_BY_SPEED * speed).coerceIn(-MOST_FLUTTER, MOST_FLUTTER)
        flutterSpeed += springPull(FLUTTER_STIFFNESS, FLUTTER_DAMPING, flutter - trail, flutterSpeed) * dt
        flutter += flutterSpeed * dt
        rowLag += ((ROW_LAG_BY_SPEED * speed).coerceIn(-MOST_ROW_LAG, MOST_ROW_LAG) - rowLag) * min(1f, dt * ROW_LAG_RATE)
    }

    fun lay(progress: Float) {
        this.progress = clamp01(progress)
        target = this.progress
        held = false
        speed = 0f
        tiltSpeed = 0f
        flutterSpeed = 0f
        tilt = 0f
        flutter = 0f
        rowLag = 0f
    }

    fun follow(
        progress: Float,
        dt: Float,
    ) {
        val next = clamp01(progress)
        if (dt > 0f) speed += ((next - this.progress) / dt - speed) * min(1f, dt * SPEED_RATE)
        this.progress = next
        held = false
        settle(dt.coerceIn(SHORTEST_STEP_SECONDS, LONGEST_STEP_SECONDS))
    }

    fun grab(
        x: Float,
        y: Float,
    ) {
        val lyingRight = progress < .5f
        grabReach = if (lyingRight) x.coerceIn(.35f, .97f) else if (x < 0f) (-x).coerceIn(.35f, .97f) else .9f
        grabRow = (y / height).coerceIn(.05f, .95f)
        fingerX = x
        fingerDownX = x
        fingerY = y
        fingerDownY = y
        grabSlack = x - grabbedX(progress)
        held = true
        secondsLoose = 0f
    }

    fun move(
        x: Float,
        y: Float,
    ) {
        fingerX = x
        fingerY = y
    }

    fun release(
        over: Boolean,
        speed: Float,
    ) {
        held = false
        target = if (over) 1f else 0f
        this.speed = speed
        secondsLoose = 0f
    }

    fun tick(seconds: Float): Boolean {
        val dt = seconds.coerceIn(SHORTEST_STEP_SECONDS, LONGEST_STEP_SECONDS)
        var resting = false
        if (held) {
            val towardSlack = if (grabSlack * (fingerX - fingerDownX) > 0f) abs(fingerX - fingerDownX) else 0f
            val wantX = fingerX - grabSlack * (1 - towardSlack / SLACK_GONE_AFTER).coerceAtLeast(0f)
            var lo = 0f
            var hi = 1f
            repeat(22) {
                val mid = (lo + hi) / 2
                if (grabbedX(mid) > wantX) lo = mid else hi = mid
            }
            val next = progress + ((lo + hi) / 2 - progress) * (1 - exp(-dt * FINGER_CATCH_UP_RATE))
            speed += ((next - progress) / dt - speed) * min(1f, dt * SPEED_RATE)
            progress = next
        } else {
            speed += springPull(TURN_STIFFNESS, TURN_DAMPING, progress - target, speed) * dt
            progress += speed * dt
            if (progress <= 0f) {
                progress = 0f
                if (speed < 0f) speed = 0f
            }
            if (progress >= 1f) {
                progress = 1f
                if (speed > 0f) speed = 0f
            }
            secondsLoose += dt
            resting = (abs(progress - target) < .004f && abs(speed) < .05f && abs(tilt) < .01f && abs(flutter) < .03f) || secondsLoose > LONGEST_SETTLE_SECONDS
        }
        settle(dt)
        return resting
    }
}

internal data class CurlStepOutcome(
    val turning: Boolean,
    val clearSnapshots: Boolean = false,
    val done: Boolean = false,
    val idle: Boolean = false,
    val snapTo: Int? = null,
)

internal data class CurlLetGoOutcome(
    val target: Int?,
    val clearSnapshots: Boolean = false,
    val turning: Boolean = false,
)

internal class CurlTurnMachine {
    var sheet: CurlSheet? = null
        private set
    var leaf = 0
        private set
    private var grabAtFingerDown = false
    private var lyingLeft = false
    private var ledByFinger = false
    private var decided: Int? = null
    private var flingConsumed = false

    fun reset() {
        sheet = null
        grabAtFingerDown = false
        ledByFinger = false
        decided = null
        flingConsumed = false
    }

    private fun beginSheet(
        newLeaf: Int,
        startLeft: Boolean,
        initialProgress: Float,
        fromFingerDown: Boolean,
        aspect: Float,
        keepLed: Boolean,
    ) {
        grabAtFingerDown = fromFingerDown
        leaf = newLeaf
        lyingLeft = startLeft
        sheet = CurlSheet(aspect).also { it.lay(initialProgress) }
        if (!keepLed) ledByFinger = false
        decided = null
        flingConsumed = false
    }

    private fun begin(
        at: Float,
        pageCount: Int,
        settledPage: Int,
        fromFingerDown: Boolean,
        dragDxPx: Float,
        aspect: Float,
    ) {
        val lastLeaf = (pageCount - 2).coerceAtLeast(0)
        val newLeaf = floor(at).toInt().coerceIn(0, lastLeaf)
        val startLeft = curlStartsLeft(at, newLeaf, dragDxPx, settledPage)
        beginSheet(
            newLeaf = newLeaf,
            startLeft = startLeft,
            initialProgress = if (startLeft) 1f else 0f,
            fromFingerDown = fromFingerDown,
            aspect = aspect,
            keepLed = false,
        )
    }

    private fun followLeaf(
        at: Float,
        pageCount: Int,
        aspect: Float,
        keepLed: Boolean,
    ): Boolean {
        val lastLeaf = (pageCount - 2).coerceAtLeast(0)
        val forward = at > leaf + 1.001f && leaf < lastLeaf
        val back = at < leaf - .001f && leaf > 0
        if (!forward && !back) return false
        val nextLeaf = floor(at).toInt().coerceIn(0, lastLeaf)
        beginSheet(
            newLeaf = nextLeaf,
            startLeft = back,
            initialProgress = (at - nextLeaf).coerceIn(0f, 1f),
            fromFingerDown = false,
            aspect = aspect,
            keepLed = keepLed,
        )
        return true
    }

    private fun decide(
        sheet: CurlSheet,
        at: Float,
        pagesPerSide: Int,
        heldStill: Boolean,
        flingSpeed: Float?,
        force: Boolean,
    ) {
        if (!force && decided != null) return
        val speed = curlReleaseVelocity(sheet.speed, flingSpeed, heldStill)
        val pagerProgress = (at - leaf).coerceIn(0f, 1f)
        val reach =
            when {
                pagesPerSide != 1 -> sheet.progress
                lyingLeft -> minOf(sheet.progress, pagerProgress)
                else -> maxOf(sheet.progress, pagerProgress)
            }
        val over = curlGoesOver(reach, speed)
        sheet.release(over, speed)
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
        pagesPerSide: Int,
        dt: Float,
        heldStill: Boolean,
    ): CurlStepOutcome {
        val onAPage = abs(at - Math.round(at)) < .001f
        var clearSnapshots = false
        var sheet = sheet
        if (sheet != null && held && !sheet.held && decided != null && onAPage) {
            reset()
            return CurlStepOutcome(turning = false, clearSnapshots = true, idle = true, done = !moving)
        }
        if (sheet == null) {
            if (onAPage) return CurlStepOutcome(turning = false, idle = true, done = !moving)
            begin(at, pageCount, settledPage, fromFingerDown = held, dragDxPx = if (held) dragDxPx else 0f, aspect = aspect)
            sheet = this.sheet!!
        }
        if (held) {
            if (followLeaf(at, pageCount, aspect, keepLed = true)) {
                sheet = this.sheet!!
                clearSnapshots = true
            }
            if (!sheet.held) {
                val gx = if (grabAtFingerDown) fingerDownX else fingerX
                val gy = if (grabAtFingerDown) fingerDownY else fingerY
                grabAtFingerDown = false
                sheet.grab(gx, gy)
                decided = null
                flingConsumed = false
            }
            sheet.move(fingerX, fingerY)
            ledByFinger = true
            sheet.tick(dt)
        } else if (ledByFinger) {
            decide(sheet, at, pagesPerSide, heldStill, flingSpeed = null, force = false)
            val resting = sheet.tick(dt)
            if (resting && !moving) {
                val snap = decided?.takeIf { abs(at - it) > .01f }
                return CurlStepOutcome(turning = true, clearSnapshots = clearSnapshots, done = true, snapTo = snap)
            }
        } else {
            if (onAPage && !moving) {
                return CurlStepOutcome(turning = true, clearSnapshots = clearSnapshots, done = true)
            }
            if (followLeaf(at, pageCount, aspect, keepLed = false)) {
                sheet = this.sheet!!
                clearSnapshots = true
            }
            sheet.follow(at - leaf, dt)
        }
        return CurlStepOutcome(turning = true, clearSnapshots = clearSnapshots, done = false)
    }

    fun letGo(
        at: Float,
        pageCount: Int,
        pagesPerSide: Int,
        aspect: Float,
        heldStill: Boolean,
        flingSpeed: Float?,
    ): CurlLetGoOutcome {
        if (sheet == null) return CurlLetGoOutcome(target = null, turning = false)
        if (!ledByFinger || flingConsumed) {
            reset()
            return CurlLetGoOutcome(target = null, clearSnapshots = true, turning = false)
        }
        val switched = followLeaf(at, pageCount, aspect, keepLed = true)
        decide(sheet!!, at, pagesPerSide, heldStill, flingSpeed = flingSpeed, force = true)
        flingConsumed = true
        return CurlLetGoOutcome(target = decided, clearSnapshots = switched, turning = true)
    }
}

internal class CurlOutline {
    val onScreen = FloatArray(MESH_POINTS * 2)
    val foldColumn = IntArray(MESH_ROWS + 1)

    fun isFolded(): Boolean = foldColumn.any { it < MESH_COLUMNS }

    fun isFoldedInEveryRow(): Boolean = foldColumn.all { it < MESH_COLUMNS }

    fun foldX(row: Int): Float = x(row, foldColumn[row])

    fun x(
        row: Int,
        column: Int,
    ): Float = onScreen[(row * (MESH_COLUMNS + 1) + column) * 2]

    fun y(
        row: Int,
        column: Int,
    ): Float = onScreen[(row * (MESH_COLUMNS + 1) + column) * 2 + 1]

    fun project(
        sheet: CurlSheet,
        spine: Float,
        wide: Float,
        centerX: Float,
        centerY: Float,
    ) {
        sheet.build()
        val points = sheet.points
        var k = 0
        for (row in 0..MESH_ROWS) {
            var fold = 0
            var furthest = Float.NEGATIVE_INFINITY
            for (column in 0..MESH_COLUMNS) {
                val perspective = 1 - points[k * 3 + 2] / EYE_DISTANCE
                val x = centerX + (spine + points[k * 3] * wide - centerX) / perspective
                onScreen[k * 2] = x
                onScreen[k * 2 + 1] = centerY + (points[k * 3 + 1] * wide - centerY) / perspective
                if (x >= furthest) {
                    furthest = x
                    fold = column
                }
                k++
            }
            foldColumn[row] = fold
        }
    }
}

private class CurlPainter {
    private val outline = CurlOutline()
    private val onPicture = FloatArray(MESH_POINTS * 2)
    private val triangles = ShortArray(MESH_COLUMNS * MESH_ROWS * 6)
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val backPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val uncovered = Path()
    private val folded = Path()
    private val matrix = Matrix()
    private var frontShaderOf: Bitmap? = null
    private var frontShader: BitmapShader? = null
    private var backShaderOf: Bitmap? = null
    private var backShader: BitmapShader? = null

    fun shape(
        sheet: CurlSheet,
        spine: Float,
        wide: Float,
        high: Float,
        centerX: Float,
        centerY: Float,
    ) {
        outline.project(sheet, spine, wide, centerX, centerY)
        var k = 0
        for (row in 0..MESH_ROWS) for (column in 0..MESH_COLUMNS) {
            onPicture[k++] = column.toFloat() / MESH_COLUMNS * wide
            onPicture[k++] = row.toFloat() / MESH_ROWS * high
        }
        val beyond = 2 * (centerX + wide)
        uncovered.rewind()
        uncovered.moveTo(beyond, -high)
        uncovered.lineTo(outline.foldX(0), -high)
        for (row in 0..MESH_ROWS) uncovered.lineTo(outline.foldX(row), outline.y(row, outline.foldColumn[row]))
        uncovered.lineTo(outline.foldX(MESH_ROWS), 2 * high)
        uncovered.lineTo(beyond, 2 * high)
        uncovered.close()
        folded.rewind()
        if (!outline.isFolded()) return
        folded.moveTo(outline.foldX(0), outline.y(0, outline.foldColumn[0]))
        for (row in 1..MESH_ROWS) folded.lineTo(outline.foldX(row), outline.y(row, outline.foldColumn[row]))
        for (column in outline.foldColumn[MESH_ROWS] + 1..MESH_COLUMNS) folded.lineTo(outline.x(MESH_ROWS, column), outline.y(MESH_ROWS, column))
        for (row in MESH_ROWS - 1 downTo 0) folded.lineTo(outline.x(row, MESH_COLUMNS), outline.y(row, MESH_COLUMNS))
        for (column in MESH_COLUMNS - 1 downTo outline.foldColumn[0] + 1) folded.lineTo(outline.x(0, column), outline.y(0, column))
        folded.close()
    }

    inline fun whereUncovered(
        canvas: Canvas,
        draw: () -> Unit,
    ) {
        val saved = canvas.save()
        canvas.clipPath(uncovered)
        draw()
        canvas.restoreToCount(saved)
    }

    inline fun whereNotFoldedOver(
        canvas: Canvas,
        draw: () -> Unit,
    ) {
        val saved = canvas.save()
        canvas.clipOutPath(folded)
        draw()
        canvas.restoreToCount(saved)
    }

    fun front(
        canvas: Canvas,
        picture: Bitmap,
        left: Float,
        backHidesFront: Boolean,
    ) {
        if (frontShaderOf !== picture) {
            frontShader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            frontShaderOf = picture
        }
        matrix.setTranslate(-left, 0f)
        val saved = canvas.save()
        if (!outline.isFoldedInEveryRow()) canvas.clipOutPath(uncovered)
        if (!backHidesFront) canvas.clipOutPath(folded)
        for (row in 0..MESH_ROWS) if (outline.foldColumn[row] == MESH_COLUMNS) outline.onScreen[(row * (MESH_COLUMNS + 1) + MESH_COLUMNS) * 2] += EDGE_BLEED
        mesh(canvas, frontShader!!) { upper, lower -> 0 until maxOf(upper, lower) }
        canvas.restoreToCount(saved)
    }

    fun back(
        canvas: Canvas,
        color: Int,
    ) {
        backPaint.color = color
        canvas.drawPath(folded, backPaint)
    }

    fun back(
        canvas: Canvas,
        picture: Bitmap,
        left: Float,
        wide: Float,
    ) {
        if (backShaderOf !== picture) {
            backShader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            backShaderOf = picture
        }
        matrix.setScale(-1f, 1f)
        matrix.postTranslate(wide + left, 0f)
        val saved = canvas.save()
        canvas.clipPath(folded)
        mesh(canvas, backShader!!) { upper, lower -> maxOf(0, minOf(upper, lower) - 1) until MESH_COLUMNS }
        canvas.restoreToCount(saved)
    }

    private inline fun mesh(
        canvas: Canvas,
        shader: BitmapShader,
        columnsBetween: (Int, Int) -> IntRange,
    ) {
        var count = 0
        for (row in 0 until MESH_ROWS) {
            for (column in columnsBetween(outline.foldColumn[row], outline.foldColumn[row + 1])) {
                val topLeft = row * (MESH_COLUMNS + 1) + column
                val bottomLeft = topLeft + MESH_COLUMNS + 1
                triangles[count++] = topLeft.toShort()
                triangles[count++] = bottomLeft.toShort()
                triangles[count++] = (topLeft + 1).toShort()
                triangles[count++] = (topLeft + 1).toShort()
                triangles[count++] = bottomLeft.toShort()
                triangles[count++] = (bottomLeft + 1).toShort()
            }
        }
        if (count == 0) return
        shader.setLocalMatrix(matrix)
        picturePaint.shader = shader
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, MESH_POINTS * 2, outline.onScreen, 0, onPicture, 0, null, 0, triangles, 0, count, picturePaint)
        picturePaint.shader = null
    }

    fun forget() {
        frontShader = null
        frontShaderOf = null
        backShader = null
        backShaderOf = null
    }
}

internal suspend fun untilInterrupted(scroll: suspend () -> Unit) {
    try {
        scroll()
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
}

internal class PageCurlStage(private val pager: PagerState) {
    var on by mutableStateOf(false)
    var isSpread: (Int) -> Boolean = { false }
    var backColor = Color.Black
    var turning by mutableStateOf(false)
        private set
    private val frame = mutableIntStateOf(0)
    private var snapshotFailed by mutableStateOf(false)

    private val lifted by derivedStateOf { on && !snapshotFailed && (turning || abs(pager.currentPageOffsetFraction) > .001f) }

    private val layers = HashMap<Int, GraphicsLayer>()
    private val snapshots = HashMap<Int, Bitmap>()
    private val pending = HashSet<Int>()
    private val painter = CurlPainter()
    private val machine = CurlTurnMachine()

    private var finger: Offset? = null
    private var fingerId: PointerId? = null
    private var fingerDown = Offset.Zero
    private var movedAt = 0L
    private var dragging = false
    private var width = 1f
    private var height = 1f

    private val position get() = pager.currentPage + pager.currentPageOffsetFraction

    private fun bookAt(leaf: Int): Boolean = isSpread(leaf) && isSpread(leaf + 1)

    private fun pagesPerSide(): Int = if (bookAt(machine.leaf)) 2 else 1

    private fun spine(): Float = if (pagesPerSide() == 2) width / 2f else 0f

    private fun sideWidth(): Float = if (pagesPerSide() == 2) width / 2f else width

    @Composable
    fun slot(index: Int): Modifier {
        if (!on) return Modifier
        val layer = rememberGraphicsLayer()
        DisposableEffect(index, layer) {
            layers[index] = layer
            onDispose { if (layers[index] === layer) layers.remove(index) }
        }
        return Modifier.heldInPlace(index).drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            if (!lifted) drawLayer(layer) else clipRect(0f, 0f, 0f, 0f) { drawLayer(layer) }
        }
    }

    private fun Modifier.heldInPlace(index: Int): Modifier =
        layout { measurable, constraints ->
            val page = measurable.measure(constraints)
            layout(page.width, page.height) {
                val info = pager.layoutInfo
                val moved = if (lifted) info.visiblePagesInfo.firstOrNull { it.index == index }?.offset ?: 0 else 0
                page.place(if (abs(moved) < info.pageSize) -moved else 0, 0)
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
                    if (lifted) turn()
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
        if (layer != null && !layer.isReleased) drawLayer(layer) else snapshots[index]?.let { drawImage(it.asImageBitmap()) }
    }

    private fun DrawScope.turn() {
        frame.intValue
        val sheet = machine.sheet
        if (sheet == null || !turning) {
            flat(pager.settledPage)
            return
        }
        val leaf = machine.leaf
        val book = bookAt(leaf)
        val w = size.width
        val h = size.height
        val spine = if (book) w / 2f else 0f
        val wide = if (book) w / 2f else w
        val front = snapshots[leaf]
        val back = if (book) snapshots[leaf + 1] else null
        if (sheet.progress < .5f && front == null) {
            flat(leaf)
            return
        }
        if (book && sheet.progress >= .5f && back == null) {
            flat(leaf + 1)
            return
        }
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            painter.shape(sheet, spine, wide, h, w / 2f, h / 2f)
            if (book) painter.whereNotFoldedOver(canvas) { clipRect(0f, 0f, w / 2f, h) { flat(leaf) } }
            painter.whereUncovered(canvas) { clipRect(spine, 0f, w, h) { flat(leaf + 1) } }
            if (front != null) painter.front(canvas, front, spine, backHidesFront = back == null)
            if (back != null) painter.back(canvas, back, 0f, wide) else painter.back(canvas, backColor.toArgb())
        }
    }

    private fun snapshot(
        scope: CoroutineScope,
        index: Int,
    ) {
        if (index in snapshots || index in pending) return
        val layer = layers[index] ?: return
        if (layer.isReleased || layer.size.width <= 0 || layer.size.height <= 0) return
        pending += index
        scope.launch {
            try {
                val picture = layer.toImageBitmap().asAndroidBitmap()
                if (turning) snapshots[index] = picture
                frame.intValue++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                snapshotFailed = true
            } finally {
                pending -= index
            }
        }
    }

    fun letGo(initialVelocity: Float = 0f): Int? {
        if (!turning) return null
        val span = (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing).toFloat()
        val flingSpeed = if (span > 0f && initialVelocity != 0f) initialVelocity / span else null
        val out =
            machine.letGo(
                at = position,
                pageCount = pager.pageCount,
                pagesPerSide = pagesPerSide(),
                aspect = height / sideWidth().coerceAtLeast(1f),
                heldStill = SystemClock.uptimeMillis() - movedAt > HELD_STILL_MS,
                flingSpeed = flingSpeed,
            )
        if (out.clearSnapshots) snapshots.clear()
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
                snapshotFlow { on && !snapshotFailed && abs(pager.currentPageOffsetFraction) > .001f }.first { it }
                turnOnce(this)
                if (snapshotFailed) {
                    snapshotFlow { pager.isScrollInProgress || abs(pager.currentPageOffsetFraction) > .001f }.first { !it }
                    snapshotFailed = false
                }
            }
        }

    private suspend fun turnOnce(scope: CoroutineScope) {
        var last = 0L
        var idle = 0
        try {
            while (on && !snapshotFailed) {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1f / 60 else (now - last) / 1e9f
                last = now
                val f = finger
                val spine = spine()
                val wide = sideWidth().coerceAtLeast(1f)
                val step =
                    machine.step(
                        at = position,
                        pageCount = pager.pageCount,
                        settledPage = pager.settledPage,
                        moving = pager.isScrollInProgress,
                        held = dragging && f != null,
                        fingerX = if (f != null) (f.x - spine) / wide else 0f,
                        fingerY = if (f != null) f.y / wide else 0f,
                        fingerDownX = (fingerDown.x - spine) / wide,
                        fingerDownY = fingerDown.y / wide,
                        dragDxPx = if (f != null) f.x - fingerDown.x else 0f,
                        aspect = height / wide,
                        pagesPerSide = pagesPerSide(),
                        dt = dt,
                        heldStill = SystemClock.uptimeMillis() - movedAt > HELD_STILL_MS,
                    )
                if (step.clearSnapshots) snapshots.clear()
                turning = step.turning
                if (step.idle) {
                    if (step.done && ++idle > 2) break
                    continue
                }
                idle = 0
                if (step.turning) {
                    snapshot(scope, machine.leaf)
                    if (bookAt(machine.leaf)) snapshot(scope, machine.leaf + 1)
                }
                if (step.done) {
                    step.snapTo?.let { page -> untilInterrupted { pager.scrollToPage(page) } }
                    break
                }
                frame.intValue++
            }
        } finally {
            turning = false
            machine.reset()
            snapshots.clear()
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
            val dt = if (last == 0L) 1f / 60 else ((now - last) / 1e9f).coerceIn(SHORTEST_STEP_SECONDS, LONGEST_STEP_SECONDS)
            last = now
            val step = if (abs(left) < 2f) left else left * (1 - exp(-dt * PAGER_CATCH_UP_RATE))
            if (scrollBy(step) == 0f) break
        }
        return 0f
    }
}
