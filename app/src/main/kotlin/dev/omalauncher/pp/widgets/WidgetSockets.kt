package dev.omalauncher.pp.widgets

import android.content.Context
import dev.omalauncher.pp.net.LocalNetwork
import dev.omalauncher.pp.net.WebSocket
import dev.omalauncher.pp.widgets.lang.Pins
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val MAX_WEBSOCKETS = 8

private const val CLOSED_NORMALLY = 1000
private const val GOING_AWAY = 1001
private const val NO_CODE = 1005

private val ORDINARY_ENDS = setOf(CLOSED_NORMALLY, GOING_AWAY, NO_CODE)

internal class WidgetSockets(
    private val context: Context,
) {
    private val open = AtomicInteger()

    suspend fun run(
        url: String,
        headers: Map<String, String>,
        pin: String?,
        opened: ((String) -> Boolean) -> Unit,
        onText: (String) -> Unit,
        onBinary: () -> Unit,
    ) {
        val pinned = pin?.let { Pins.normalize(it) ?: throw IOException("pin: isn't a SHA-256 (64 hex digits): $it") }
        if (open.incrementAndGet() > MAX_WEBSOCKETS) {
            open.decrementAndGet()
            throw IOException("over $MAX_WEBSOCKETS WebSockets are open at once on the pages around this one")
        }
        try {
            connect(url, headers, pinned, opened, onText, onBinary)
        } catch (e: IOException) {
            throw withContext(Dispatchers.IO) { LocalNetwork.hint(context, url) }?.let { IOException("${e.message}; $it", e) } ?: e
        } finally {
            open.decrementAndGet()
        }
    }

    private suspend fun connect(
        url: String,
        headers: Map<String, String>,
        pinned: String?,
        opened: ((String) -> Boolean) -> Unit,
        onText: (String) -> Unit,
        onBinary: () -> Unit,
    ) {
        val socket = AtomicReference<WebSocket?>()
        val gone = AtomicBoolean()
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                gone.set(true)
                socket.get()?.close(GOING_AWAY)
            }
            thread(name = "owl-ws", isDaemon = true) {
                try {
                    val ws = WebSocket.connect(url, headers, pinned)
                    socket.set(ws)
                    if (gone.get()) return@thread ws.cancel()
                    opened(ws::send)
                    val closed = ws.listen(onText) { onBinary() }
                    if (closed.code !in ORDINARY_ENDS) {
                        throw IOException("the server closed it with ${closed.code}" + closed.reason.ifEmpty { null }?.let { ": $it" }.orEmpty())
                    }
                    cont.resume(Unit)
                } catch (e: Exception) {
                    cont.resumeWithException(e as? IOException ?: IOException(e.message ?: e.toString(), e))
                }
            }
        }
    }
}
