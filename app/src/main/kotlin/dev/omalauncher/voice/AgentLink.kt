package dev.omalauncher.voice

import androidx.annotation.MainThread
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

class VoiceSetup(
    val prompt: String,
    /** OpenCode snapshots its folder with git before every turn, and all of home took minutes before its first word. */
    val smallFolder: String,
    val allowsAll: Boolean = false,
)

fun voicePrompt(
    itself: String,
    command: String,
    misheard: String,
) =
    "You are talking with the user through a voice interface on their phone: what they say reaches you as " +
        "speech-to-text, which can mishear words, and your replies are read aloud by text-to-speech, so every word " +
        "takes their time. Talk like a person in a conversation: one to three short sentences, longer only when " +
        "asked; they'll ask if they want more. Answer, then stop: no preamble, no repeating their question, no " +
        "offers of further help. Answer in the language the user speaks. Never use markdown, lists, headings, code " +
        "blocks, tables, emoji or URLs; say numbers, paths and symbols the way you'd say them out loud. For a task " +
        "with tools, say once in a few words what you're going to do, then work without talking about each step, " +
        "and at the end say the outcome in a sentence or two, not everything you did. Names are what speech-to-text " +
        "gets wrong most: $itself, and its command `$command` (`$command --help`), often come " +
        "as $misheard or the like. Take what they most likely meant and go ahead; ask " +
        "only when it could be quite different things, rather than searching for words that were misheard. Before " +
        "saying that you can't do something on the phone, check `$command --help`. When " +
        "the user turns down something you asked to do, don't do it another way: say what you'd do instead or ask."

val VOICE_LINKS: Map<String, (write: (String) -> Unit, setup: VoiceSetup) -> AgentLink> =
    mapOf(
        "claude" to ::ClaudeLink,
        "codex" to { w, setup -> CodexLink(w, setup) },
        "grok" to { w, setup -> AcpLink(w, setup, "grok agent stdio", interjects = true) },
        "opencode" to { w, setup -> AcpLink(w, setup, "opencode acp", setup.smallFolder) },
        "copilot" to { w, setup -> AcpLink(w, setup, "copilot --acp") },
        "kimi" to { w, setup -> AcpLink(w, setup, "kimi acp") },
        "cursor-agent" to { w, setup -> AcpLink(w, setup, "cursor-agent acp") },
        "omp" to { w, setup -> AcpLink(w, setup, "omp acp") },
        "qwen" to { w, setup -> AcpLink(w, setup, "qwen --acp") },
        "mcode" to { w, setup -> AcpLink(w, setup, "mcode acp") },
        // Kiro can't load a session, so a conversation picked up later starts a new one.
        "kiro-cli" to { w, setup -> AcpLink(w, setup, "kiro-cli acp") },
        // Kilo is OpenCode underneath, with its snapshots.
        "kilo" to { w, setup -> AcpLink(w, setup, "kilo acp", setup.smallFolder) },
        "devin" to { w, setup -> AcpLink(w, setup, "devin acp") },
        "commandcode" to { w, setup -> AcpLink(w, setup, "commandcode acp") },
        "agy" to { w, setup -> AcpLink(w, setup, "agy acp") },
        "hermes" to { w, setup -> AcpLink(w, setup, "hermes-acp") },
        "pi" to ::PiLink,
    )
