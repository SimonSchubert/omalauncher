package dev.omalauncher.pp.widgets

import android.content.Context
import dev.omalauncher.pp.linux.ShellResult
import dev.omalauncher.pp.net.LocalNetwork
import dev.omalauncher.pp.net.openHttp
import dev.omalauncher.pp.net.pin
import dev.omalauncher.pp.system.readUpTo
import dev.omalauncher.pp.widgets.lang.Pins
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_HTTP_BYTES = 1 shl 20

internal const val HTTP_TOO_BIG = "the response is over 1 MB, more than a widget reads"

private const val MAX_REDIRECTS = 5

private val REDIRECTS = setOf(301, 302, 303, 307, 308)

internal class WidgetHttp(
    private val context: Context,
) {
    suspend fun request(
        url: String,
        headers: Map<String, String>,
        timeoutSeconds: Int,
        body: ByteArray?,
        method: String,
        pin: String?,
    ): ShellResult =
        withContext(Dispatchers.IO) {
            if (!url.startsWith("https://") && !url.startsWith("http://")) return@withContext ShellResult("", "not an http(s) URL: $url", -1)
            val pinned =
                pin?.let {
                    if (!url.startsWith("https://")) return@withContext ShellResult("", "pin: needs an https:// URL: $url", -1)
                    Pins.normalize(it) ?: return@withContext ShellResult("", "pin: isn't a SHA-256 (64 hex digits): $it", -1)
                }
            try {
                var target = URL(url)
                var sendMethod = if (body != null) method else "GET"
                var sendBody = body
                // Android's HttpURLConnection, following redirects itself, takes the headers (an API key, a secret) along to
                // whatever server a redirect names.
                repeat(MAX_REDIRECTS + 1) {
                    val connection = openHttp(target.toString(), timeoutSeconds * 1000, timeoutSeconds * 1000)
                    try {
                        connection.instanceFollowRedirects = false
                        if (pinned != null) (connection as HttpsURLConnection).pin(pinned)
                        connection.setRequestProperty("User-Agent", "omalauncher-widgets")
                        if (origin(target) == origin(URL(url))) headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                        connection.requestMethod = sendMethod
                        val emptyDelete = sendMethod == "DELETE" && sendBody?.isEmpty() == true
                        if (sendBody != null && !emptyDelete) {
                            connection.doOutput = true
                            connection.setFixedLengthStreamingMode(sendBody.size)
                            connection.outputStream.use { it.write(sendBody) }
                        }
                        val code = connection.responseCode
                        val location = connection.getHeaderField("Location")
                        if (code in REDIRECTS && location != null) {
                            if (pinned != null) return@withContext ShellResult("", "a pinned request was redirected (to $location), not followed", -1)
                            val next = redirect(code, target, URL(target, location), sendMethod, sendBody)
                            target = next.url
                            sendMethod = next.method
                            sendBody = next.body
                            return@repeat
                        }
                        val stream = if (code >= 400) connection.errorStream else connection.inputStream
                        val bytes = stream?.use { it.readUpTo(MAX_HTTP_BYTES + 1) } ?: ByteArray(0)
                        if (bytes.size > MAX_HTTP_BYTES) return@withContext ShellResult("", HTTP_TOO_BIG, -1)
                        val text = String(bytes, Charsets.UTF_8)
                        return@withContext if (code in 200..299) ShellResult(text.trimEnd(), "", code) else ShellResult(text.trimEnd(), connection.responseMessage.orEmpty(), code)
                    } finally {
                        connection.disconnect()
                    }
                }
                ShellResult("", "too many redirects", -1)
            } catch (e: IOException) {
                ShellResult("", listOfNotNull(e.message ?: e.toString(), LocalNetwork.hint(context, url)).joinToString("; "), -1)
            } catch (e: IllegalArgumentException) {
                // Android refuses a header with an empty name, a line break or a control character.
                ShellResult("", "a header can't be sent: ${e.message ?: e}", -1)
            }
        }
}

internal class Redirect(
    val url: URL,
    val method: String,
    val body: ByteArray?,
)

internal fun origin(u: URL) = Triple(u.protocol, u.host.lowercase(), if (u.port == -1) u.defaultPort else u.port)

/** As browsers do: https://fetch.spec.whatwg.org/#http-redirect-fetch */
internal fun redirect(
    code: Int,
    from: URL,
    to: URL,
    method: String,
    body: ByteArray?,
): Redirect {
    if (to.protocol != "https" && to.protocol != "http") throw IOException("redirected to a URL that isn't http(s), not followed")
    if (from.protocol == "https" && to.protocol == "http") throw IOException("redirected from https to http (${to.host}), not followed")
    if (code == 303 || (code == 301 || code == 302) && method == "POST") return Redirect(to, "GET", null)
    if (body != null && body.isNotEmpty() && origin(to) != origin(from)) throw IOException("redirected to another server (${to.host}), which would get the request's body: not followed")
    return Redirect(to, method, body)
}
