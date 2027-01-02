package dev.omalauncher.wayland

class TextInputManager(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "zwp_text_input_manager_v3"

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> destroy()
            1 -> client.server.input.addTextInput(client.register(TextInput(client, args.newId(), version)))
        }
    }
}

/** foot reports the terminal's cursor cell as its text input's cursor rectangle. */
class TextInput(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "zwp_text_input_v3"

    private var pendingEnabled: Boolean? = null
    private var pendingCursor: IntArray? = null

    private var enabled = false

    var cursor: IntArray? = null
        private set

    private val preedit = Preedit(id, ::send)

    override fun request(
        opcode: Int,
        args: Args,
    ) {
        when (opcode) {
            0 -> destroy()
            1 -> {
                pendingEnabled = true
                pendingCursor = null
            }
            2 -> pendingEnabled = false
            6 -> pendingCursor = intArrayOf(args.int(), args.int(), args.int(), args.int())
            7 -> {
                pendingEnabled?.let { enabled = it }
                // text-input-v3: enabling resets the state, the cursor rectangle with it.
                cursor =
                    when {
                        !enabled -> null
                        pendingEnabled == true -> pendingCursor
                        else -> pendingCursor ?: cursor
                    }
                pendingEnabled = null
                pendingCursor = null
                preedit.committed(enabled)
            }
        }
    }

    val takesText get() = enabled

    fun compose(text: String) = preedit.show(text)

    fun enter(surface: Surface) = send(event(0).obj(surface.id))

    fun leave(surface: Surface) {
        send(event(1).obj(surface.id))
        cursor = null
        preedit.forget()
    }
}

/**
 * Wayland terminal foot ignores a text-input-v3 `done` whose serial isn't its commit count, and keeps what was pending.
 * It commits whenever its cursor moves, so each commit is answered with the whole state, an empty text included.
 */
internal class Preedit(
    private val id: Int,
    private val send: (Event) -> Unit,
) {
    private var text = ""
    private var commits = 0

    fun show(composing: String) {
        val shown = composing.lastCodePoints(MAX_CODE_POINTS)
        if (shown == text) return
        text = shown
        sendState()
    }

    fun committed(enabled: Boolean) {
        commits++
        if (enabled) sendState() else text = ""
    }

    fun forget() {
        text = ""
    }

    private fun sendState() {
        send(Event(id, 2).string(text.ifEmpty { null }).int(-1).int(-1))
        send(Event(id, 5).uint(commits))
    }

    companion object {
        /** Wayland's C library disconnects a client sent a message over 4096 bytes. */
        const val MAX_CODE_POINTS = 256
    }
}

private fun String.lastCodePoints(max: Int): String {
    val extra = codePointCount(0, length) - max
    return if (extra <= 0) this else substring(offsetByCodePoints(0, extra))
}
