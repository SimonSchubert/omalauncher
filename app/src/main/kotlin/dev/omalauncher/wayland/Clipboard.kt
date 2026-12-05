package dev.omalauncher.wayland

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.webkit.MimeTypeMap
import dev.omalauncher.system.readUpTo
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

private const val TAG = "wl.clipboard"

private val TEXT_MIMES = listOf("text/plain;charset=utf-8", "UTF8_STRING", "text/plain", "TEXT", "STRING")

/**
 * Android's clipboard limit is a binder transaction (1 MB, shared with the process's other calls); larger copies stay
 * inside Linux. The text travels as UTF-16, two bytes for each byte of ASCII read here, so this is a quarter of it.
 */
private const val MAX_MIRROR_BYTES = 256 * 1024

interface SystemClipboard {
    fun text(): String?

    fun setText(text: String)

    fun stamp(): Long
}

class Selection(
    private val server: WaylandServer,
) {
    var system: SystemClipboard? = null

    private var source: DataSource? = null

    private var once: String? = null

    private var stamp = 0L

    fun set(source: DataSource?) {
        if (source === this.source) return
        once = null
        this.source?.cancel()
        this.source = source
        stamp = system?.stamp() ?: 0L
        if (source != null) mirror(source)
        offerToFocus()
    }

    fun sourceDestroyed(source: DataSource) {
        if (this.source !== source) return
        this.source = null
        offerToFocus()
    }

    fun systemChanged() {
        if (!refresh()) offerToFocus()
    }

    fun focusChanged(client: Client) {
        once = null
        refresh()
        offer(client)
    }

    private fun refresh(): Boolean {
        val src = source ?: return false
        if (system?.stamp() == stamp) return true
        source = null
        src.cancel()
        return false
    }

    fun insert(text: String) {
        once = text
        offerToFocus()
    }

    fun inserted() {
        once = null
        offerToFocus()
    }

    fun offerToFocus() {
        server.input.keyboardFocus?.let { offer(it.client) }
    }

    fun offer(client: Client) {
        val devices = client.all(DataDevice::class.java)
        if (devices.isEmpty()) return
        val once = once
        val src = source.takeIf { once == null }
        // Android hides whether its clipboard has text from a window that's just getting focus.
        val mimes =
            when {
                once != null -> TEXT_MIMES
                src != null -> src.mimes.toList()
                system != null -> TEXT_MIMES
                else -> null
            }
        for (d in devices) {
            if (mimes == null) {
                d.send(d.event(5).obj(0))
                continue
            }
            val offer = client.register(DataOffer(client, client.newServerId(), d.version, src, this, once))
            d.send(d.event(0).int(offer.id))
            for (m in mimes) offer.send(offer.event(0).string(m))
            d.send(d.event(5).obj(offer.id))
        }
    }

    private fun mirror(source: DataSource) {
        val system = system ?: return
        val mime = TEXT_MIMES.firstOrNull { it in source.mimes } ?: return
        val (read, write) = ParcelFileDescriptor.createPipe()
        source.send(source.event(1).string(mime).fd(write.detachFd(), close = true))
        thread(name = "wl-clip-read", isDaemon = true) {
            val bytes =
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(read).use { it.readUpTo(MAX_MIRROR_BYTES + 1) }
                } catch (e: IOException) {
                    Log.w(TAG, "reading the selection failed", e)
                    return@thread
                }
            if (bytes.isEmpty() || bytes.size > MAX_MIRROR_BYTES) return@thread
            synchronized(server) {
                if (this.source !== source) return@thread
                // A transaction too large for a busy binder buffer throws here.
                try {
                    system.setText(String(bytes, Charsets.UTF_8))
                } catch (e: RuntimeException) {
                    Log.w(TAG, "the selection didn't fit Android's clipboard", e)
                    return@thread
                }
                stamp = system.stamp()
            }
        }
    }

    fun paste(
        fd: Int,
        text: String? = null,
    ) {
        val system = system
        thread(name = "wl-clip-write", isDaemon = true) {
            ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.adoptFd(fd)).use { out ->
                val text = text ?: runCatching { system?.text() }.getOrNull() ?: return@thread
                // The client may stop reading early (EPIPE).
                runCatching { out.write(text.toByteArray()) }
            }
        }
    }
}

class DataDeviceManager(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_data_device_manager"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> client.register(DataSource(client, args.newId(), version))
            1 -> {
                client.register(DataDevice(client, args.newId(), version))
                val selection = client.server.selection
                if (client.server.input.keyboardFocus?.client === client) selection.offer(client)
            }
        }
    }
}

class DataSource(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_data_source"

    val mimes = LinkedHashSet<String>()

    var cancelled = false
        private set

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> args.string()?.let { mimes += it }
            1 -> destroy()
        }
    }

    fun cancel() {
        if (cancelled) return
        cancelled = true
        send(event(2))
    }

    override fun onDestroy() {
        cancelled = true
        client.server.selection.sourceDestroyed(this)
    }
}

class DataDevice(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "wl_data_device"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> client.get<DataSource>(args.obj())?.cancel()
            1 -> {
                val source = args.obj().takeIf { it != 0 }?.let { client.get<DataSource>(it) ?: return }
                client.server.selection.set(source)
            }
            2 -> destroy()
        }
    }
}

class DataOffer(
    client: Client,
    id: Int,
    version: Int,
    private val source: DataSource?,
    private val selection: Selection,
    private val text: String? = null,
) : Resource(client, id, version) {
    override val iface = "wl_data_offer"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            1 -> {
                val mime = args.string()
                val fd = args.fd()
                if (fd < 0) return
                when {
                    text != null -> {
                        selection.paste(fd, text)
                        selection.inserted()
                    }
                    source == null -> selection.paste(fd)
                    source.cancelled -> Native.close(fd)
                    else -> source.send(source.event(1).string(mime).fd(fd, close = true))
                }
            }
            2 -> destroy()
        }
    }
}

/** opencode and Claude Code attach a pasted image path as an image. */
class GuestImages(
    private val context: Context,
    val dir: File,
    private val guestPath: (File) -> String?,
    private val prefix: String = "clipboard",
) {
    fun save(
        uri: Uri,
        mime: String? = null,
    ): File? {
        val type = mime ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val ext = type?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType) ?: "img"
        val name = "$prefix-${LocalDateTime.now().format(NAME_TIME)}"
        val file = generateSequence(1) { it + 1 }.map { File(dir, if (it == 1) "$name.$ext" else "$name-$it.$ext") }.first { !it.exists() }
        try {
            dir.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } ?: return null
        } catch (e: Exception) {
            Log.w(TAG, "saving the image failed", e)
            file.delete()
            return null
        }
        return file
    }

    fun guestPath(file: File) = guestPath.invoke(file)

    private companion object {
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}

class AndroidClipboard(
    private val context: Context,
    private val images: GuestImages,
    onChange: () -> Unit,
) : SystemClipboard {
    private val manager = context.getSystemService(ClipboardManager::class.java)

    private var savedStamp = 0L
    private var saved: File? = null

    init {
        manager.addPrimaryClipChangedListener { onChange() }
    }

    override fun text(): String? {
        val item = manager.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
        return imagePath(item) ?: item.coerceToText(context)?.toString()
    }

    @Synchronized
    private fun imagePath(item: ClipData.Item): String? {
        val uri = item.uri ?: return null
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.takeIf { it.startsWith("image/") } ?: return null
        val stamp = stamp()
        val file = saved?.takeIf { stamp == savedStamp && it.exists() } ?: images.save(uri, mime) ?: return null
        savedStamp = stamp
        saved = file
        return images.guestPath(file)
    }

    override fun setText(text: String) = manager.setPrimaryClip(ClipData.newPlainText("Linux", text))

    override fun stamp() = manager.primaryClipDescription?.timestamp ?: 0L
}
