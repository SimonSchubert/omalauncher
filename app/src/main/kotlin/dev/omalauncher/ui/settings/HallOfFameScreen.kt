package dev.omalauncher.ui.settings

import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.annotation.MainThread
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.drawPullIndicator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.util.Log
import android.webkit.RenderProcessGoneDetail
import android.widget.FrameLayout
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.ui.settings.HallOfFame.TAG
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import dev.omalauncher.R
import dev.omalauncher.system.assetText
import dev.omalauncher.system.openUrl
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object HallOfFame {
    const val TAG = "HallOfFame"
    const val AUTHOR_HANDLE = "@simonschubert"
    const val AUTHOR_URL = "https://x.com/simonschubert"
    const val LIST_ASSET = "halloffame.txt"
    const val PAGE_ASSET = "halloffame.html"

    const val APP_ASSETS_URL = "https://appassets.androidplatform.net/"

    private val STATUS = Regex("""^https://(?:www\.|mobile\.)?(?:x|twitter)\.com/\w+/status/(\d+)""", RegexOption.IGNORE_CASE)

    fun xLanguage(locale: java.util.Locale): String =
        when (val language = locale.language) {
            "in" -> "id"
            "iw" -> "he"
            "" -> "en"
            else -> language
        }

    fun postIds(list: String): List<String> =
        list
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { STATUS.find(it)?.groupValues?.get(1) }
            .distinct()
            .toList()
}

@Composable
fun HallOfFameScreen(
    posts: HallOfFamePosts,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val empty = stringResource(R.string.hall_of_fame_empty)
    val offline = stringResource(R.string.hall_of_fame_offline)
    val intro = stringResource(R.string.hall_of_fame_intro, HallOfFame.AUTHOR_HANDLE)
    val background = Palette.background
    val config =
        JSONObject()
            .put("theme", if (Palette.isLight) "light" else "dark")
            .put("background", background.hex())
            .put("foreground", Palette.foreground.hex())
            .put("muted", Palette.muted.hex())
            .put("surface", Palette.surface.hex())
            .put("lang", HallOfFame.xLanguage(LocalConfiguration.current.locales[0]))
            .put("empty", empty)
            .put("offline", offline)
            .put("intro", intro)
            .put("handle", HallOfFame.AUTHOR_HANDLE)
            .put("handleUrl", HallOfFame.AUTHOR_URL)
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(posts) { posts.refresh() }
    val pull = rememberPostsPull(posts)
    val ids = remember(posts.ids == null, pull.reloads) { posts.ids }
    val page by produceState<String?>(null, config.toString(), ids, pull.reloads) {
        if (ids == null) return@produceState
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    context.assetText(HallOfFame.PAGE_ASSET).replaceFirst("{}</script>", config.put("ids", JSONArray(ids)).toString() + "</script>")
                }.onFailure { Log.w(TAG, "no hall of fame page", it) }.getOrNull()
            }
        if (value == null) failed = true
    }
    val shown = remember { ShownView() }
    LifecycleResumeEffect(Unit) {
        shown.view?.onResume()
        onPauseOrDispose { shown.view?.onPause() }
    }
    OverlayPanel(stringResource(R.string.settings_hall_of_fame), onDismiss) {
        val html = page
        if (failed) {
            BasicText(offline, Modifier.padding(16.dp), style = Mono.copy(color = Palette.muted))
        } else if (html != null) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        postsViewOrNull(ctx, background, onGone = { failed = true })?.let { web ->
                            shown.view = web
                            PullFrame(ctx, web, pull::drag, pull::release).also { it.show(html, pull.reloads) }
                        } ?: FrameLayout(ctx).also { it.post { failed = true } }
                    },
                    update = { (it as? PullFrame)?.show(html, pull.reloads) },
                    onRelease = {
                        val web = (it as? PullFrame)?.web ?: return@AndroidView
                        if (web === shown.view) shown.view = null
                        web.destroy()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                val painter = rememberVectorPainter(Icons.Refresh)
                Spacer(
                    Modifier.fillMaxSize().drawBehind {
                        drawPullIndicator(painter, pull.distance, pull.threshold, pull.refreshing, pull.spin.value)
                    },
                )
            }
        }
    }
}

private const val PULL_DP = 72f
private const val MIN_SPIN_MS = 600L
private const val MAX_WAIT_MS = 30_000L

@Composable
private fun rememberPostsPull(posts: HallOfFamePosts): PostsPull {
    val scope = rememberCoroutineScope()
    val threshold = PULL_DP * LocalDensity.current.density
    return remember(posts, threshold) { PostsPull(posts, scope, threshold) }
}

private class PostsPull(
    private val posts: HallOfFamePosts,
    private val scope: CoroutineScope,
    val threshold: Float,
) {
    var distance by mutableFloatStateOf(0f)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var reloads by mutableIntStateOf(0)
        private set
    val spin = Animatable(0f)
    private var settling: Job? = null

    @MainThread
    fun drag(pulled: Float) {
        if (refreshing) return
        settling?.cancel()
        distance = pulled.coerceIn(0f, threshold * 1.5f)
    }

    @MainThread
    fun release() {
        if (refreshing) return
        if (distance < threshold) {
            settling = scope.launch { settle(0f) }
            return
        }
        refreshing = true
        scope.launch {
            val started = SystemClock.uptimeMillis()
            val spinning =
                launch {
                    spin.snapTo(0f)
                    spin.animateTo(360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
                }
            try {
                settle(threshold * 0.75f)
                posts.refresh(force = true)
                withTimeoutOrNull(MAX_WAIT_MS) { snapshotFlow { posts.refreshing }.first { !it } }
                delay(MIN_SPIN_MS - (SystemClock.uptimeMillis() - started))
                reloads++
                settle(0f)
            } finally {
                refreshing = false
                spinning.cancel()
            }
        }
    }

    private suspend fun settle(to: Float) = animate(distance, to) { v, _ -> distance = v }
}

private class PullFrame(
    context: Context,
    val web: WebView,
    private val onDrag: (Float) -> Unit,
    private val onRelease: () -> Unit,
) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var pulling = false

    init {
        addView(web, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private var page: Pair<String, Int>? = null

    fun show(
        html: String,
        reload: Int,
    ) {
        if (html to reload == page) return
        page = html to reload
        web.loadDataWithBaseURL(HallOfFame.APP_ASSETS_URL, html, "text/html", "utf-8", null)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                pulling = false
            }
            MotionEvent.ACTION_MOVE ->
                if (!pulling && startsPull(event)) {
                    pulling = true
                    downY = event.y
                    val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
        }
        if (!pulling) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> onDrag((event.y - downY) / 2)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pulling = false
                onRelease()
            }
        }
        return true
    }

    private fun startsPull(event: MotionEvent): Boolean {
        val down = event.y - downY
        return down > slop && down > abs(event.x - downX) && !web.canScrollVertically(-1)
    }
}

private class ShownView {
    var view: WebView? = null
}

private fun Color.hex() = String.format("#%06X", toArgb() and 0xFFFFFF)

@SuppressLint("SetJavaScriptEnabled")
private fun postsViewOrNull(
    context: Context,
    background: Color,
    onGone: () -> Unit,
): WebView? =
    try {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportMultipleWindows(true)
            setBackgroundColor(background.toArgb())
            webViewClient =
                object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        if (!request.isForMainFrame) return false
                        view.context.openUrl(request.url.toString())
                        return true
                    }

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        Log.w(TAG, "WebView renderer gone, crashed: ${detail.didCrash()}")
                        onGone()
                        return true
                    }
                }
            webChromeClient =
                object : WebChromeClient() {
                    override fun onCreateWindow(
                        view: WebView,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message,
                    ): Boolean {
                        if (!isUserGesture) return false
                        val opener = newWindowLinkOpenerOrNull(view.context) ?: return false
                        (resultMsg.obj as WebView.WebViewTransport).webView = opener
                        resultMsg.sendToTarget()
                        return true
                    }
                }
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "no WebView", e)
        null
    }

private fun newWindowLinkOpenerOrNull(context: Context): WebView? =
    try {
        newWindowLinkOpener(context)
    } catch (e: RuntimeException) {
        Log.w(TAG, "no WebView for a link", e)
        null
    }

private fun newWindowLinkOpener(context: Context) =
    WebView(context).apply {
        webViewClient =
            object : WebViewClient() {
                private var opened = false

                private fun open(
                    view: WebView,
                    url: String,
                ) {
                    if (opened) return
                    opened = true
                    view.stopLoading()
                    context.openUrl(url)
                    view.post { view.destroy() }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    open(view, request.url.toString())
                    return true
                }

                override fun onPageStarted(
                    view: WebView,
                    url: String,
                    favicon: Bitmap?,
                ) {
                    open(view, url)
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean {
                    view.destroy()
                    return true
                }
            }
    }

