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

/**
 * A client's text input. foot reports the terminal's cursor cell as its cursor rectangle, and takes the phone IME's
 * text as pre-edit and commits: a terminal has no field of its own to draw the word being typed in, so the compositor
 * sends it to the client's cursor instead.
 */
class TextInput(
    client: Client,
    id: Int,
    version: Int,
) : Resource(client, id, version) {
    override val iface = "zwp_text_input_v3"

    private var pendingEnabled: Boolean? = null
    private var pendingCursor: IntArray? = null

    private var enabled = false

    /** The client's commits so far: text-input-v3 numbers `done` with that count. */
    private var commits = 0

    /** The pre-edit the client is drawing, so a key clears it instead of landing under it. */
    private var preedit: String? = null

    var cursor: IntArray? = null
        private set

    /** Whether the client takes the phone IME's text at all: off, it only gets synthesized keys. */
    val active get() = enabled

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
                commits++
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
                // A disabled input shows no pre-edit, and every commit is answered with a done.
                if (!enabled) preedit = null
                sendState()
            }
        }
    }

    /**
     * What the IME is composing but hasn't committed. Without it what is typed stays invisible until the IME commits
     * the word: a terminal has nowhere to show it, and only the IME's own candidate bar does.
     */
    fun preedit(text: String?) {
        val shown = text?.let(::preeditTail)
        if (shown == preedit) return
        preedit = shown
        sendState()
    }

    /** What the IME committed: a client that takes text input gets it whole, whatever the keymap can type. */
    fun commit(text: String) {
        preedit = null
        send(commitMessage(id, text))
        sendState()
    }

    /**
     * A done applies what is pending and then resets it, so the pre-edit still shown is sent again with every one of
     * them. Its serial is the number of commits the client made, as text-input-v3 numbers them.
     */
    private fun sendState() {
        preedit?.let { send(preeditMessage(id, it)) }
        send(event(5).uint(commits))
    }

    fun enter(surface: Surface) = send(event(0).obj(surface.id))

    fun leave(surface: Surface) {
        send(event(1).obj(surface.id))
        cursor = null
        preedit = null
    }
}

/** text-input-v3's preedit_string: the composing text, with the cursor hidden inside it (-1, -1). */
internal fun preeditMessage(
    id: Int,
    text: String?,
) = Event(id, 2).string(text).int(-1).int(-1)

/** text-input-v3's commit_string. */
internal fun commitMessage(
    id: Int,
    text: String,
) = Event(id, 3).string(text)

/** libwayland drops a client whose message is over 4096 bytes, and the cursor sits at the end of what is composing. */
private const val PREEDIT_CODE_POINTS = 256

internal fun preeditTail(
    text: String,
    codePoints: Int = PREEDIT_CODE_POINTS,
): String {
    val count = text.codePointCount(0, text.length)
    return if (count <= codePoints) text else text.substring(text.offsetByCodePoints(0, count - codePoints))
}
