package dev.omalauncher.ui.settings

import android.annotation.SuppressLint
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
import dev.omalauncher.ui.Palette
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
    val ids = remember(posts.ids == null) { posts.ids }
    val page by produceState<String?>(null, config.toString(), ids) {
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
            AndroidView(
                factory = { ctx ->
                    postsViewOrNull(ctx, background, onGone = { failed = true })?.also {
                        shown.view = it
                        it.loadDataWithBaseURL(HallOfFame.APP_ASSETS_URL, html, "text/html", "utf-8", null)
                    } ?: FrameLayout(ctx).also { it.post { failed = true } }
                },
                onRelease = {
                    if (it === shown.view) shown.view = null
                    (it as? WebView)?.destroy()
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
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

