package dev.omalauncher.pp.voice

import androidx.annotation.MainThread
import dev.omalauncher.pp.linux.Proot
import dev.omalauncher.pp.widgets.WidgetEngine
import org.json.JSONObject

sealed interface LinkEvent {
    data class Session(
        val id: String,
    ) : LinkEvent

    data object Ready : LinkEvent

    data object ResumeFailed : LinkEvent

    data class Text(
        val text: String,
    ) : LinkEvent

    data object Thinking : LinkEvent

    data object Working : LinkEvent

    data class Step(
        val act: Act,
        val images: List<String> = emptyList(),
        val sub: Boolean = false,
    ) : LinkEvent

    data class Ask(
        val id: String,
        val act: Act,
        val detail: String,
        val key: String?,
    ) : LinkEvent

    data class Question(
        val id: String,
        val question: String,
        val choices: List<String>,
        val yesNo: Boolean = false,
    ) : LinkEvent

    data class Withdrawn(
        val id: String,
    ) : LinkEvent

    data class Done(
        val error: String? = null,
        val cancelled: Boolean = false,
        val stopped: Boolean = false,
    ) : LinkEvent

    data object Folded : LinkEvent

    data class Retrying(
        val error: String,
    ) : LinkEvent

    data class Failed(
        val message: String,
    ) : LinkEvent
}

internal fun LinkEvent.isProgress() =
    when (this) {
        is LinkEvent.Text, is LinkEvent.Step, is LinkEvent.Retrying, LinkEvent.Thinking, LinkEvent.Working -> true
        else -> false
    }

abstract class AgentLink(
    protected val write: (String) -> Unit,
) {
    abstract fun command(resume: String?): String

    open fun open(resume: String?): List<LinkEvent> = emptyList()

    abstract fun prompt(text: String)

    abstract fun cancel()

    /** True when the agent got [instead] with the refusal, false when it has to be sent as the next prompt. */
    abstract fun answer(
        id: String,
        allow: Boolean,
        always: Boolean,
        instead: String?,
    ): Boolean

    private val forms = HashMap<String, QuestionForm>()

    protected fun ask(
        id: String,
        form: QuestionForm,
    ): List<LinkEvent> {
        forms[id] = form
        return listOf(form.question(id))
    }

    fun answerQuestion(
        id: String,
        answer: String?,
    ): List<LinkEvent>? {
        val form = forms[id] ?: return emptyList()
        val taken = answer != null && form.take(answer)
        if (taken && !form.complete) return listOf(form.question(id))
        forms.remove(id)
        if (taken) form.send() else form.decline()
        return if (taken || answer == null) emptyList() else null
    }

    protected fun withdrawQuestion(id: String): List<LinkEvent> {
        val form = forms.remove(id) ?: return emptyList()
        form.withdraw()
        return listOf(LinkEvent.Withdrawn(id))
    }

    protected fun withdrawQuestions() = forms.keys.toList().flatMap(::withdrawQuestion)

    fun read(line: String): List<LinkEvent> = parse(line)?.let(::read).orEmpty()

    @MainThread
    abstract fun read(ev: JSONObject): List<LinkEvent>

    open val foldsPrompts = false

    open val instructed = false

    companion object {
        fun parse(line: String): JSONObject? = runCatching { JSONObject(line) }.getOrNull()
    }
}

/** OpenCode snapshots its folder with git before every turn, and all of home took minutes before its first word. */
internal const val SMALL_FOLDER = "${Proot.GUEST_HOME}/${WidgetEngine.GUEST_DIR}"

internal const val VOICE_PROMPT =
    "You are talking with the user through a voice interface on their phone: what they say reaches you as " +
        "speech-to-text, which can mishear words, and your replies are read aloud by text-to-speech, so every word " +
        "takes their time. Talk like a person in a conversation: one to three short sentences, longer only when " +
        "asked; they'll ask if they want more. Answer, then stop: no preamble, no repeating their question, no " +
        "offers of further help. Answer in the language the user speaks. Never use markdown, lists, headings, code " +
        "blocks, tables, emoji or URLs; say numbers, paths and symbols the way you'd say them out loud. For a task " +
        "with tools, say once in a few words what you're going to do, then work without talking about each step, " +
        "and at the end say the outcome in a sentence or two, not everything you did. Names are what speech-to-text " +
        "gets wrong most: the launcher you run in, and its command `omalauncher` (`omalauncher --help`), often come " +
        "as \"all my launcher\", \"home alarm show\" or the like. Take what they most likely meant and go ahead; ask " +
        "only when it could be quite different things, rather than searching for words that were misheard. Before " +
        "saying that you can't do something on the phone, check `omalauncher --help`. When " +
        "the user turns down something you asked to do, don't do it another way: say what you'd do instead or ask."

val VOICE_LINKS: Map<String, (write: (String) -> Unit) -> AgentLink> =
    mapOf(
        "claude" to ::ClaudeLink,
        "codex" to { w -> CodexLink(w) },
        "grok" to { w -> AcpLink(w, "grok agent stdio", interjects = true) },
        "opencode" to { w -> AcpLink(w, "opencode acp", SMALL_FOLDER) },
        "copilot" to { w -> AcpLink(w, "copilot --acp") },
        "kimi" to { w -> AcpLink(w, "kimi acp") },
        "cursor-agent" to { w -> AcpLink(w, "cursor-agent acp") },
        "omp" to { w -> AcpLink(w, "omp acp") },
        "qwen" to { w -> AcpLink(w, "qwen --acp") },
        "mcode" to { w -> AcpLink(w, "mcode acp") },
        // Kiro can't load a session, so a conversation picked up later starts a new one.
        "kiro-cli" to { w -> AcpLink(w, "kiro-cli acp") },
        // Kilo is OpenCode underneath, with its snapshots.
        "kilo" to { w -> AcpLink(w, "kilo acp", SMALL_FOLDER) },
        "devin" to { w -> AcpLink(w, "devin acp") },
        "commandcode" to { w -> AcpLink(w, "commandcode acp") },
        "agy" to { w -> AcpLink(w, "agy acp") },
        "hermes" to { w -> AcpLink(w, "hermes-acp") },
        "pi" to ::PiLink,
    )
