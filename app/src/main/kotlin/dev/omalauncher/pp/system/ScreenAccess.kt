package dev.omalauncher.pp.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import dev.omalauncher.pp.linux.LinuxApp
import dev.omalauncher.pp.linux.OpenableApp
import dev.omalauncher.pp.linux.ScreenApp
import dev.omalauncher.pp.linux.ScreenControl
import dev.omalauncher.pp.linux.ScreenKey
import dev.omalauncher.pp.linux.ScreenPlace
import dev.omalauncher.pp.linux.ScreenReveal
import dev.omalauncher.pp.linux.ScreenShot
import dev.omalauncher.pp.linux.ScreenView
import dev.omalauncher.pp.linux.ScrollWay
import dev.omalauncher.pp.linux.appsCalled
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

internal class ScreenAccess(
    private val service: AccessibilityService,
    private val ours: Ours,
) : ScreenControl {
    interface Ours {
        suspend fun aside()

        @MainThread
        fun hide(hidden: Boolean): Boolean

        @MainThread
        fun letThrough(area: RectF): Boolean

        @MainThread
        fun touchable()

        @MainThread
        fun touched(): Boolean

        @MainThread
        fun asking(): Boolean

        fun linuxApps(): List<LinuxApp>

        @MainThread
        fun launch(app: LinuxApp)
    }

    val reader = ScreenReader(service)

    @Volatile private var changedAt = 0L

    fun changed() {
        changedAt = SystemClock.uptimeMillis()
    }

    override fun locked(): Boolean =
        service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true ||
            service.getSystemService(PowerManager::class.java)?.isInteractive == false

    override suspend fun aside() = ours.aside()

    override suspend fun read(): ScreenView? = reader.read()

    override fun hidden(): String? = reader.hidden()

    override fun nodeApp(id: Int): ScreenApp? = reader.app(reader.node(id))

    override fun appAt(
        x: Int,
        y: Int,
    ): ScreenApp? = reader.appAt(x, y)

    override suspend fun inputApp(): ScreenApp? = reader.inputApp()

    override fun scrollApp(id: Int?): ScreenApp? = reader.app(reader.scrollable(id) ?: if (id == null) reader.appWindow()?.second else reader.node(id))

    override suspend fun tap(id: Int): Boolean {
        val n = reader.node(id) ?: return false
        if (!n.onWebPage() && n.upTo { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        val (x, y) = uncovered(n) ?: return false
        return tap(x, y)
    }

    override suspend fun tap(
        x: Int,
        y: Int,
    ): Boolean = gesture(point(x, y), TAP_MS)

    override suspend fun hold(id: Int): Boolean {
        val n = reader.node(id) ?: return false
        if (n.upTo { it.isLongClickable }?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) == true) return true
        val (x, y) = uncovered(n) ?: return false
        return hold(x, y)
    }

    override suspend fun hold(
        x: Int,
        y: Int,
    ): Boolean = gesture(point(x, y), HOLD_MS)

    override suspend fun swipe(
        from: Pair<Int, Int>,
        to: Pair<Int, Int>,
        ms: Long,
    ): Boolean = gesture(line(from.first.toFloat(), from.second.toFloat(), to.first.toFloat(), to.second.toFloat()), ms)

    override suspend fun scroll(
        id: Int?,
        way: ScrollWay,
    ): Boolean {
        val n = reader.scrollable(id) ?: return swipeAcross((if (id != null) reader.node(id) else reader.appWindow()?.second) ?: return false, way)
        val offered = n.actionList.map { it.id }
        val direct = DIRECT.getValue(way).id
        if (direct in offered) return n.performAction(direct)
        val r = n.bounds()
        val vertical = way == ScrollWay.Up || way == ScrollWay.Down
        if (vertical != r.width() > r.height() * SIDEWAYS) {
            val step = if (way == ScrollWay.Down || way == ScrollWay.Right) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (step in offered) return n.performAction(step)
        }
        return swipeAcross(n, way)
    }

    override suspend fun zoom(
        into: Boolean,
        x: Int,
        y: Int,
    ): Boolean {
        val width = reader.display().x
        val near = service.resources.displayMetrics.density * ZOOM_NEAR_DP
        val room = minOf(x, width - x).toFloat() - 1
        val far = (width * ZOOM_FAR).coerceAtMost(room)
        if (far <= near) return false
        val (from, to) = if (into) near to far else far to near
        return gesture(listOf(-1, 1).map { side -> line(x + side * from, y.toFloat(), x + side * to, y.toFloat()) }, SCROLL_MS)
    }

    override fun set(
        id: Int,
        value: Float,
    ): Boolean {
        val n = reader.node(id) ?: return false
        val args = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) }
        return n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args)
    }

    override fun reveal(text: String): ScreenReveal {
        val n = reader.offScreen(text)
        if (n == null) return if (reader.scrollable(null)?.onWebPage() == true) ScreenReveal.NotOnThePage else ScreenReveal.NotListed
        return if (n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)) ScreenReveal.Shown else ScreenReveal.NotListed
    }

    override fun field(id: Int): Boolean = reader.node(id)?.isEditable == true

    override fun focused(id: Int): Boolean = reader.node(id)?.isFocused == true

    private suspend fun swipeAcross(
        n: AccessibilityNodeInfo,
        way: ScrollWay,
    ): Boolean {
        val r = n.bounds()
        if (r.isEmpty) return false
        val near = 1 - FLICK
        val x = r.exactCenterX()
        val y = r.exactCenterY()
        val path =
            when (way) {
                ScrollWay.Down -> line(x, r.top + r.height() * near, x, r.top + r.height() * FLICK)
                ScrollWay.Up -> line(x, r.top + r.height() * FLICK, x, r.top + r.height() * near)
                ScrollWay.Right -> line(r.left + r.width() * near, y, r.left + r.width() * FLICK, y)
                ScrollWay.Left -> line(r.left + r.width() * FLICK, y, r.left + r.width() * near, y)
            }
        return gesture(path, SCROLL_MS)
    }

    override fun type(text: String): Boolean {
        if (commit(text, overAll = false)) return true
        val n = reader.input() ?: return false
        val before = if (n.isShowingHintText) "" else n.text?.toString().orEmpty()
        if (n.isPassword && before.isNotEmpty()) return false
        val (whole, cursor) = insert(before, n.textSelectionStart, n.textSelectionEnd, text)
        if (!setText(n, whole)) return false
        val at =
            Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
            }
        n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, at)
        return true
    }

    override fun fill(text: String): Boolean {
        val n = reader.input() ?: return false
        return n.onWebPage() && commit(text, overAll = true) || setText(n, text)
    }

    private fun commit(
        text: String,
        overAll: Boolean,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val connection = service.inputMethod?.currentInputConnection ?: return false
        if (overAll) connection.performContextMenuAction(android.R.id.selectAll)
        connection.commitText(text, 1, null)
        return true
    }

    private fun setText(
        n: AccessibilityNodeInfo,
        text: String,
    ): Boolean {
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    override fun key(key: ScreenKey): Boolean? {
        if (key == ScreenKey.Enter) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return reader.input()?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) == true
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val connection = service.inputMethod?.currentInputConnection ?: return false
        EDITS[key]?.let {
            connection.performContextMenuAction(it)
            return true
        }
        val code = KEYS.getValue(key)
        val at = SystemClock.uptimeMillis()
        connection.sendKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, code, 0))
        connection.sendKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_UP, code, 0))
        return true
    }

    override suspend fun open(target: String): String? {
        val intent =
            if (LINK.matches(target)) {
                Intent(Intent.ACTION_VIEW, Uri.parse(target))
            } else {
                val pm = service.packageManager
                val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val android = launchable.associateBy { OpenableApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                val apps = appsCalled(target, android.keys + ours.linuxApps().map { OpenableApp(it.id, it.name, it) })
                if (apps.isEmpty()) return "no app is called $target"
                if (apps.size > 1) return "several apps match $target: ${apps.take(MAX_LISTED).joinToString(", ") { "${it.name} (${it.id})" }}; open one by what's in the brackets"
                val app = apps.first()
                app.linux?.let { linux ->
                    withContext(Dispatchers.Main) { ours.launch(linux) }
                    return null
                }
                val activity = android.getValue(app).activityInfo
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(activity.packageName, activity.name)
            }
        return try {
            val opens = intent.component?.packageName ?: intent.resolveActivity(service.packageManager)?.packageName
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (opens != null && opens != CHOOSER) arrival(opens)
            null
        } catch (_: ActivityNotFoundException) {
            "nothing on the phone opens $target"
        } catch (e: SecurityException) {
            "Android won't open $target: ${e.message}"
        }
    }

    private suspend fun arrival(pkg: String) {
        val start = SystemClock.uptimeMillis()
        var readableAt = start
        while (reader.appWindow()?.second?.packageName?.toString() != pkg) {
            val now = SystemClock.uptimeMillis()
            if (reader.hidden() == null) readableAt = now
            if (now - start > ARRIVE_MAX_MS || now - readableAt > WITHHELD_MS) return
            delay(SETTLE_STEP_MS)
        }
    }

    override fun go(place: ScreenPlace) =
        service.performGlobalAction(
            when (place) {
                ScreenPlace.Back -> AccessibilityService.GLOBAL_ACTION_BACK
                ScreenPlace.Home -> AccessibilityService.GLOBAL_ACTION_HOME
                ScreenPlace.Recents -> AccessibilityService.GLOBAL_ACTION_RECENTS
                ScreenPlace.Notifications -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                ScreenPlace.Quick -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            },
        )

    override suspend fun settle() {
        val start = SystemClock.uptimeMillis()
        delay(SETTLE_FIRST_MS)
        while (SystemClock.uptimeMillis() - changedAt < SETTLE_QUIET_MS && SystemClock.uptimeMillis() - start < SETTLE_MAX_MS) delay(SETTLE_STEP_MS)
        reader.still()
    }

    override suspend fun shot(): ScreenShot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val bitmap = clear { capture() ?: delay(SHOT_AGAIN_MS).let { capture() } } ?: return null
        return withContext(Dispatchers.Default) {
            val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            ScreenShot(png, bitmap.width, bitmap.height).also { bitmap.recycle() }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun capture(): Bitmap? =
        withContext(Dispatchers.Main) {
            answered(within = CALLBACK_MS) { done ->
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    service.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            val buffer = result.hardwareBuffer
                            val wrapped = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            val copy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                            wrapped?.recycle()
                            buffer.close()
                            done.resume(copy)
                        }

                        override fun onFailure(errorCode: Int) = done.resume(null)
                    },
                )
            }
        }

    private suspend fun <T> clear(action: suspend () -> T): T {
        val hid = withContext(Dispatchers.Main) { ours.hide(true) }
        if (hid) delay(PEEK_MS)
        try {
            return action()
        } finally {
            if (hid) withContext(Dispatchers.Main) { ours.hide(false) }
        }
    }

    private suspend fun gesture(
        path: Path,
        ms: Long,
    ): Boolean = gesture(listOf(path), ms)

    private suspend fun untouched(): Boolean =
        withTimeoutOrNull(TOUCHED_MAX_MS) {
            while (withContext(Dispatchers.Main) { ours.touched() }) delay(SETTLE_STEP_MS)
            true
        } == true

    private suspend fun <T> through(
        paths: List<Path>,
        action: suspend () -> T,
    ): T {
        val area = RectF()
        val each = RectF()
        for ((i, path) in paths.withIndex()) {
            path.computeBounds(each, true)
            if (i == 0) {
                area.set(each)
            } else {
                area.set(minOf(area.left, each.left), minOf(area.top, each.top), maxOf(area.right, each.right), maxOf(area.bottom, each.bottom))
            }
        }
        val under = withContext(Dispatchers.Main) { ours.letThrough(area) }
        try {
            if (under) delay(PEEK_MS)
            return action()
        } finally {
            if (under) withContext(NonCancellable + Dispatchers.Main) { ours.touchable() }
        }
    }

    private suspend fun gesture(
        paths: List<Path>,
        ms: Long,
    ): Boolean = untouched() && clear { through(paths) { send(paths, ms) } }

    private suspend fun send(
        paths: List<Path>,
        ms: Long,
    ): Boolean =
        withContext(Dispatchers.Main) {
            if (ours.asking()) return@withContext false
            answered(within = ms + CALLBACK_MS) { done ->
                val sent =
                    service.dispatchGesture(
                        GestureDescription.Builder().apply { for (path in paths) addStroke(GestureDescription.StrokeDescription(path, 0, ms)) }.build(),
                        object : AccessibilityService.GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) = done.resume(true)

                            override fun onCancelled(gestureDescription: GestureDescription?) = done.resume(false)
                        },
                        null,
                    )
                if (!sent) done.resume(false)
            } == true
        }

    private suspend fun <T> answered(
        within: Long,
        ask: (CancellableContinuation<T?>) -> Unit,
    ): T? = withTimeoutOrNull(within) { suspendCancellableCoroutine(ask) }

    private fun uncovered(n: AccessibilityNodeInfo): Pair<Int, Int>? {
        val r = n.bounds()
        val on = reader.appAt(r.centerX(), r.centerY()) ?: return null
        return if (on.pkg == n.packageName?.toString()) r.centerX() to r.centerY() else null
    }

    private fun AccessibilityNodeInfo.onWebPage() = upTo { it.className?.toString() == WEB_VIEW } != null

    private fun point(
        x: Int,
        y: Int,
    ) = Path().apply { moveTo(x.toFloat(), y.toFloat()) }

    private fun line(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ) = Path().apply {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }

    private companion object {
        const val CHOOSER = "android"
        const val ARRIVE_MAX_MS = 6_000L
        const val WITHHELD_MS = 1_000L
        const val WEB_VIEW = "android.webkit.WebView"
        const val TAP_MS = 50L
        const val HOLD_MS = 700L
        const val SCROLL_MS = 400L
        const val FLICK = 0.25f
        const val SIDEWAYS = 2f
        const val ZOOM_NEAR_DP = 30f
        const val ZOOM_FAR = 0.35f
        const val SETTLE_FIRST_MS = 150L
        const val SETTLE_QUIET_MS = 300L
        const val SETTLE_MAX_MS = 2_500L
        const val SETTLE_STEP_MS = 50L
        const val SHOT_AGAIN_MS = 400L
        const val PEEK_MS = 80L
        const val TOUCHED_MAX_MS = 10_000L
        const val CALLBACK_MS = 3_000L
        const val MAX_LISTED = 8
        val LINK = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:\\S+$")
        val DIRECT =
            mapOf(
                ScrollWay.Up to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP,
                ScrollWay.Down to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN,
                ScrollWay.Left to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT,
                ScrollWay.Right to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT,
            )
        val EDITS =
            mapOf(
                ScreenKey.SelectAll to android.R.id.selectAll,
                ScreenKey.Copy to android.R.id.copy,
                ScreenKey.Cut to android.R.id.cut,
                ScreenKey.Paste to android.R.id.paste,
            )
        val KEYS =
            mapOf(
                ScreenKey.Tab to KeyEvent.KEYCODE_TAB,
                ScreenKey.Backspace to KeyEvent.KEYCODE_DEL,
                ScreenKey.Delete to KeyEvent.KEYCODE_FORWARD_DEL,
                ScreenKey.Escape to KeyEvent.KEYCODE_ESCAPE,
                ScreenKey.Space to KeyEvent.KEYCODE_SPACE,
                ScreenKey.Up to KeyEvent.KEYCODE_DPAD_UP,
                ScreenKey.Down to KeyEvent.KEYCODE_DPAD_DOWN,
                ScreenKey.Left to KeyEvent.KEYCODE_DPAD_LEFT,
                ScreenKey.Right to KeyEvent.KEYCODE_DPAD_RIGHT,
                ScreenKey.Home to KeyEvent.KEYCODE_MOVE_HOME,
                ScreenKey.End to KeyEvent.KEYCODE_MOVE_END,
                ScreenKey.PageUp to KeyEvent.KEYCODE_PAGE_UP,
                ScreenKey.PageDown to KeyEvent.KEYCODE_PAGE_DOWN,
            )
    }
}

internal fun insert(
    before: String,
    from: Int,
    to: Int,
    text: String,
): Pair<String, Int> {
    val (start, end) = if (from in 0..before.length && to in 0..before.length) minOf(from, to) to maxOf(from, to) else before.length to before.length
    return before.replaceRange(start, end, text) to start + text.length
}
