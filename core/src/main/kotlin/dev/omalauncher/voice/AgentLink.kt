package dev.omalauncher.voice

import androidx.annotation.MainThread
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.shellQuote
import org.json.JSONArray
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

private fun LinkEvent.isProgress() =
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

/**
 * Claude Code over stream-json both ways: `claude -p --input-format stream-json`, one user message per prompt,
 * its partial messages as the reply streams, and approvals through `--permission-prompt-tool stdio`.
 */
class ClaudeLink(
    write: (String) -> Unit,
    private val setup: VoiceSetup,
) : AgentLink(write) {
    override val foldsPrompts = true
    override val instructed = true

    private var session: String? = null
    private val asked = HashMap<String, JSONObject>()
    private var stopping: String? = null
    private var interrupted = false

    override fun command(resume: String?) =
        "exec claude -p --input-format stream-json --output-format stream-json --verbose --include-partial-messages " +
            "--append-system-prompt ${shellQuote(setup.prompt)} --allowedTools Read,Glob,Grep,WebSearch,WebFetch " +
            "--permission-prompt-tool stdio" + (resume?.let { " --resume ${shellQuote(it)}" } ?: "")

    override fun open(resume: String?): List<LinkEvent> {
        session = resume
        // As the Agent SDK opens a session.
        send(json("type" to "control_request", "request_id" to "init", "request" to json("subtype" to "initialize")))
        // Claude Code says nothing until the first prompt.
        return listOf(LinkEvent.Ready)
    }

    override fun prompt(text: String) = send(json("type" to "user", "message" to json("role" to "user", "content" to text)))

    override fun cancel() {
        val id = "stop${System.nanoTime()}"
        stopping = id
        interrupted = true
        send(json("type" to "control_request", "request_id" to id, "request" to json("subtype" to "interrupt", "cancel_queued" to true)))
    }

    override fun answer(
        id: String,
        allow: Boolean,
        always: Boolean,
        instead: String?,
    ): Boolean {
        val input = asked.remove(id) ?: JSONObject()
        val response =
            if (allow) {
                json("behavior" to "allow", "updatedInput" to input)
            } else {
                json("behavior" to "deny", "message" to (instead?.let { "The user said no, and said: $it" } ?: "The user said no to this."))
            }
        permit(id, response)
        return true
    }

    private fun send(message: JSONObject) = write(message.toString())

    private fun respond(response: JSONObject) = send(json("type" to "control_response", "response" to response))

    private fun permit(
        id: String,
        response: JSONObject,
    ) = respond(json("subtype" to "success", "request_id" to id, "response" to response))

    private fun question(
        id: String,
        input: JSONObject,
    ): List<LinkEvent> {
        val steps =
            input.optJSONArray("questions")?.objects().orEmpty().map { q ->
                val choices = q.optJSONArray("options")?.objects().orEmpty().map { QuestionForm.Choice(it.optString("label"), it.optString("label")) }
                QuestionForm.Step(q.optString("question"), q.optString("question"), choices, many = q.optBoolean("multiSelect"))
            }
        if (steps.isEmpty()) {
            permit(id, json("behavior" to "deny", "message" to "There was no question to ask."))
            return emptyList()
        }
        return ask(
            id,
            QuestionForm(steps) { result ->
                when (result) {
                    is QuestionForm.Result.Answered -> {
                        val answers = JSONObject()
                        for (k in result.content.keys()) {
                            val v = result.content.get(k)
                            answers.put(k, if (v is JSONArray) (0 until v.length()).joinToString(", ") { v.optString(it) } else v)
                        }
                        permit(id, json("behavior" to "allow", "updatedInput" to JSONObject(input.toString()).put("answers", answers)))
                    }
                    QuestionForm.Result.Declined -> permit(id, json("behavior" to "deny", "message" to "The user skipped the question."))
                    QuestionForm.Result.Withdrawn -> Unit
                }
            },
        )
    }

    override fun read(ev: JSONObject): List<LinkEvent> {
        val events = events(ev)
        return if (stopping == null) events else events.filterNot(LinkEvent::isProgress)
    }

    private fun events(ev: JSONObject): List<LinkEvent> {
        val out = ArrayList<LinkEvent>()
        ev.optString("session_id").takeIf { it.isNotEmpty() && it != session }?.let {
            session = it
            out += LinkEvent.Session(it)
        }
        when (ev.optString("type")) {
            "system" ->
                when (ev.optString("subtype")) {
                    "init" -> out += LinkEvent.Ready
                    "api_retry" -> out += LinkEvent.Retrying(ev.optString("error", "network"))
                }
            "stream_event" -> {
                if (!ev.isNull("parent_tool_use_id")) return out
                val e = ev.optJSONObject("event") ?: return out
                when (e.optString("type")) {
                    "content_block_delta" ->
                        when (e.optJSONObject("delta")?.optString("type")) {
                            "text_delta" -> out += LinkEvent.Text(e.getJSONObject("delta").optString("text"))
                            "thinking_delta" -> out += LinkEvent.Thinking
                        }
                    "content_block_start" ->
                        if (e.optJSONObject("content_block")?.optString("type") == "tool_use") out += LinkEvent.Working
                }
            }
            // The whole message, tool inputs included: each tool call is a step.
            "assistant" ->
                ev.optJSONObject("message")?.optJSONArray("content")?.objects()?.filter { it.optString("type") == "tool_use" }?.forEach {
                    val name = it.optString("name")
                    val input = it.optJSONObject("input") ?: JSONObject()
                    val sub = !ev.isNull("parent_tool_use_id")
                    val images = if (name == "Read") listOfNotNull(input.optString("file_path").takeIf(::isImage)) else emptyList()
                    out += LinkEvent.Step(Steps.label(name, input), images, sub)
                }
            "control_response" -> if (ev.optJSONObject("response")?.optString("request_id") == stopping) stopping = null
            "control_cancel_request" -> {
                val id = ev.optString("request_id")
                if (asked.remove(id) != null) out += LinkEvent.Withdrawn(id) else out += withdrawQuestion(id)
            }
            "result" -> {
                val stopped = interrupted
                interrupted = false
                out +=
                    if (ev.optString("terminal_reason").startsWith("aborted")) {
                        LinkEvent.Done(cancelled = true, stopped = stopped)
                    } else if (ev.optBoolean("is_error")) {
                        LinkEvent.Done(error = ev.optString("result").ifEmpty { ev.optString("subtype") })
                    } else {
                        LinkEvent.Done()
                    }
            }
            "control_request" -> {
                val id = ev.optString("request_id")
                val req = ev.optJSONObject("request") ?: JSONObject()
                if (req.optString("subtype") != "can_use_tool") {
                    respond(json("subtype" to "error", "request_id" to id, "error" to "not supported"))
                } else {
                    val name = req.optString("tool_name")
                    val input = req.optJSONObject("input") ?: JSONObject()
                    if (name == "AskUserQuestion") return out + question(id, input)
                    asked[id] = input
                    val detail = input.firstString("command", "file_path", "url", "pattern")
                    out += LinkEvent.Ask(id, Steps.label(name, input), detail, Steps.alwaysKey(name, input.optString("command")))
                }
            }
        }
        return out
    }
}

/** [jsonrpc]: whether messages carry the "jsonrpc" field (Codex leaves it out). */
abstract class RpcLink(
    write: (String) -> Unit,
    private val jsonrpc: Boolean,
) : AgentLink(write) {
    private var nextId = 0
    private val calls = HashMap<Int, (JSONObject?, JSONObject?) -> List<LinkEvent>>()
    private var ready = false
    protected var inFlight = false
        private set
    protected var stopping = false
        private set
    private val queue = ArrayDeque<String>()

    protected abstract fun startTurn(text: String)

    protected open fun interject(text: String): Boolean = false

    protected abstract fun handle(
        method: String,
        id: Any?,
        params: JSONObject,
    ): List<LinkEvent>?

    final override fun prompt(text: String) {
        if (inFlight && !stopping && queue.isEmpty() && interject(text)) return
        enqueue(text)
    }

    protected fun enqueue(text: String) {
        queue.addLast(text)
        next()
    }

    protected fun startedItself() {
        inFlight = true
    }

    protected fun becomeReady(): List<LinkEvent> {
        ready = true
        next()
        return listOf(LinkEvent.Ready)
    }

    protected fun finished(done: LinkEvent.Done): List<LinkEvent> {
        val ended = done.copy(stopped = stopping)
        inFlight = false
        stopping = false
        next()
        return listOf(ended)
    }

    protected fun dropQueued() {
        queue.clear()
        stopping = inFlight
    }

    private fun next() {
        if (!ready || inFlight || queue.isEmpty()) return
        inFlight = true
        startTurn(queue.removeFirst())
    }

    final override fun read(ev: JSONObject): List<LinkEvent> {
        val method = ev.optString("method")
        if (method.isEmpty() && ev.has("id")) {
            val then = calls.remove(ev.optInt("id")) ?: return emptyList()
            return then(ev.optJSONObject("result"), ev.optJSONObject("error"))
        }
        val id = ev.opt("id")
        handle(method, id, ev.optJSONObject("params") ?: JSONObject())?.let { return if (stopping) it.filterNot(LinkEvent::isProgress) else it }
        if (id != null) send(json("id" to id, "error" to json("code" to -32601, "message" to "$method isn't supported")))
        return emptyList()
    }

    protected fun call(
        method: String,
        params: JSONObject,
        then: (JSONObject?, JSONObject?) -> List<LinkEvent>,
    ) {
        val id = ++nextId
        calls[id] = then
        send(json("id" to id, "method" to method, "params" to params))
    }

    protected fun notify(
        method: String,
        params: JSONObject? = null,
    ) = send(json("method" to method, "params" to params))

    protected fun reply(
        id: Any,
        result: JSONObject,
    ) = send(json("id" to id, "result" to result))

    private fun send(message: JSONObject) = write((if (jsonrpc) message.put("jsonrpc", "2.0") else message).toString())
}

/**
 * ACP, the Agent Client Protocol: JSON-RPC on stdio. session/update notifications carry the reply and tool calls,
 * session/request_permission asks before a tool, elicitation/create asks the user a question (Hermes's clarify
 * tool), session/load continues a conversation. ACP has no system prompt.
 */
class AcpLink(
    write: (String) -> Unit,
    private val setup: VoiceSetup,
    private val serve: String,
    private val cwd: String = Proot.GUEST_HOME,
    private val interjects: Boolean = false,
) : RpcLink(write, jsonrpc = true) {
    private var session: String? = null
    private var loading = false
    private var primed = false
    private var interjections = 0
    private val interjecting = HashMap<String, String>()
    private var ownTurn = false
    private val asked = HashMap<String, Pair<Any, JSONArray>>()

    /** ACP lets a permission request leave out what the tool call's updates already said. */
    private val toolCalls = HashMap<String, JSONObject>()

    override fun command(resume: String?) = "exec $serve"

    override fun open(resume: String?): List<LinkEvent> {
        session = resume
        primed = resume != null
        val fs = json("readTextFile" to false, "writeTextFile" to false)
        // Forms, for questions: without them Hermes asks as a permission request, its choices as "allow" options.
        val capabilities = json("fs" to fs, "terminal" to false, "elicitation" to json("form" to JSONObject()))
        call("initialize", json("protocolVersion" to 1, "clientCapabilities" to capabilities)) { _, error ->
            if (error != null) return@call listOf(LinkEvent.Failed(reason(error)))
            val id = session
            if (id != null) {
                loading = true
                call("session/load", json("sessionId" to id, "cwd" to cwd, "mcpServers" to JSONArray())) { _, e -> loaded(e) }
            } else {
                newSession()
            }
            emptyList()
        }
        return emptyList()
    }

    private fun newSession() {
        call("session/new", json("cwd" to cwd, "mcpServers" to JSONArray())) { result, error ->
            val id = result?.optString("sessionId")?.takeIf { it.isNotEmpty() }
            if (id == null) return@call listOf(LinkEvent.Failed(error?.let(::reason).orEmpty()))
            session = id
            listOf(LinkEvent.Session(id)) + becomeReady()
        }
    }

    private fun loaded(error: JSONObject?): List<LinkEvent> {
        loading = false
        if (error == null) return becomeReady()
        session = null
        primed = false
        newSession()
        return listOf(LinkEvent.ResumeFailed)
    }

    override fun startTurn(text: String) {
        val said = if (primed) text else "(${setup.prompt})\n\n$text"
        primed = true
        toolCalls.clear()
        call("session/prompt", json("sessionId" to session, "prompt" to JSONArray().put(json("type" to "text", "text" to said)))) { result, error ->
            withdrawAll() + finished(LinkEvent.Done(error = error?.let(::reason), cancelled = result?.optString("stopReason") == "cancelled"))
        }
    }

    override fun interject(text: String): Boolean {
        if (!interjects) return false
        val id = "i${++interjections}"
        interjecting[id] = text
        call("_x.ai/interject", json("sessionId" to session, "text" to text, "interjectionId" to id)) { _, error ->
            val waiting = interjecting.remove(id)
            when {
                waiting == null -> emptyList()
                error != null -> {
                    enqueue(waiting)
                    emptyList()
                }
                inFlight -> listOf(LinkEvent.Folded)
                else -> {
                    startedItself()
                    ownTurn = true
                    emptyList()
                }
            }
        }
        return true
    }

    private fun grokTurnEnded(u: JSONObject): List<LinkEvent> {
        if (!ownTurn || u.optString("sessionUpdate") != "turn_completed" || !u.optString("prompt_id").startsWith("interject-fallback")) return emptyList()
        ownTurn = false
        return withdrawAll() + finished(LinkEvent.Done(cancelled = u.optString("stop_reason") == "cancelled"))
    }

    override fun cancel() {
        dropQueued()
        interjecting.clear()
        session?.let { notify("session/cancel", json("sessionId" to it)) }
        withdrawAll()
    }

    private fun withdrawAll() = asked.keys.toList().flatMap(::withdraw) + withdrawQuestions()

    private fun withdraw(id: String): List<LinkEvent> {
        val (rpcId, _) = asked.remove(id) ?: return withdrawQuestion(id)
        reply(rpcId, CANCELLED)
        return listOf(LinkEvent.Withdrawn(id))
    }

    override fun answer(
        id: String,
        allow: Boolean,
        always: Boolean,
        instead: String?,
    ): Boolean {
        val (rpcId, options) = asked.remove(id) ?: return false
        val pick = options.objects().ofKind(if (allow) listOf("allow_once", "allow_always") else listOf("reject_once", "reject_always"))
        reply(rpcId, pick?.let { selected(it.optString("optionId")) } ?: CANCELLED)
        return false
    }

    private fun List<JSONObject>.ofKind(kinds: List<String>) = kinds.firstNotNullOfOrNull { k -> firstOrNull { it.optString("kind") == k } }

    private fun selected(optionId: String) = json("outcome" to json("outcome" to "selected", "optionId" to optionId))

    override fun handle(
        method: String,
        id: Any?,
        params: JSONObject,
    ): List<LinkEvent>? =
        when (method) {
            "session/update" -> if (loading) emptyList() else update(params.optJSONObject("update") ?: JSONObject())
            "session/request_permission" -> if (id == null) emptyList() else permission(id, params)
            "elicitation/create" -> if (id == null) emptyList() else question(id, params)
            "\$/cancel_request" -> withdraw("p${params.opt("requestId")}") + withdraw("q${params.opt("requestId")}")
            "_x.ai/session_notification" -> grokTurnEnded(params.optJSONObject("update") ?: JSONObject())
            // fs/… or terminal/…, which we said we don't offer; notifications (_x.ai/…) need nothing.
            else -> null
        }

    private fun update(u: JSONObject): List<LinkEvent> {
        val kind = u.optString("sessionUpdate")
        val id = u.optString("toolCallId")
        if (id.isNotEmpty() && kind in setOf("tool_call", "tool_call_update")) toolCalls[id] = known(u)
        return when (kind) {
            "agent_message_chunk" ->
                u.optJSONObject("content")?.takeIf { it.optString("type") == "text" }?.optString("text")
                    // Copilot's note of the file a change it was allowed touched, sent as reply text: not to be read out.
                    ?.takeUnless { NOTICE.matches(it) }
                    ?.let { listOf(LinkEvent.Text(it)) } ?: emptyList()
            "tool_call" -> listOf(LinkEvent.Working, LinkEvent.Step(Steps.acpLabel(u), Steps.acpPaths(u).filter(::isImage).map { if (it.startsWith('/')) it else "$cwd/$it" }))
            "agent_thought_chunk" -> listOf(LinkEvent.Thinking)
            else -> emptyList()
        }
    }

    private fun known(call: JSONObject): JSONObject {
        val all = JSONObject()
        for (from in listOfNotNull(toolCalls[call.optString("toolCallId")], call)) {
            for (k in from.keys()) if (!from.isNull(k) && from.get(k) != "") all.put(k, from.get(k))
        }
        return all
    }

    private fun permission(
        rpcId: Any,
        params: JSONObject,
    ): List<LinkEvent> {
        val options = params.optJSONArray("options") ?: JSONArray()
        if (stopping) {
            reply(rpcId, CANCELLED)
            return emptyList()
        }
        val call = known(params.optJSONObject("toolCall") ?: JSONObject())
        val id = "p$rpcId"
        if (options.objects().count { it.optString("kind") == "allow_once" } > 1) return choice(id, rpcId, call, options.objects())
        asked[id] = rpcId to options
        return listOf(LinkEvent.Ask(id, Steps.acpLabel(call), Steps.acpDetail(call), Steps.acpAlwaysKey(call)))
    }

    /** Cursor and Command Code ask a question as a permission request whose options are the answers. */
    private fun choice(
        id: String,
        rpcId: Any,
        call: JSONObject,
        options: List<JSONObject>,
    ): List<LinkEvent> {
        val text = QuestionForm.text(call.optString("title"), Steps.acpDetail(call), Steps.acpText(call))
        return ask(
            id,
            QuestionForm(QuestionForm.options(text, options)) { result ->
                val option =
                    when (result) {
                        is QuestionForm.Result.Answered -> result.content.optString("option")
                        QuestionForm.Result.Declined -> options.ofKind(listOf("reject_once", "reject_always"))?.optString("optionId")
                        QuestionForm.Result.Withdrawn -> null
                    }
                reply(rpcId, option?.let(::selected) ?: CANCELLED)
            },
        )
    }

    private fun question(
        rpcId: Any,
        params: JSONObject,
    ): List<LinkEvent> {
        val steps = if (stopping) null else QuestionForm.acpSteps(params)
        if (steps == null) {
            reply(rpcId, json("action" to if (stopping) "cancel" else "decline"))
            return emptyList()
        }
        return ask(
            "q$rpcId",
            QuestionForm(steps) { result ->
                reply(
                    rpcId,
                    when (result) {
                        is QuestionForm.Result.Answered -> json("action" to "accept", "content" to result.content)
                        QuestionForm.Result.Declined -> json("action" to "decline")
                        QuestionForm.Result.Withdrawn -> json("action" to "cancel")
                    },
                )
            },
        )
    }

    companion object {
        private val CANCELLED get() = json("outcome" to json("outcome" to "cancelled"))

        /** A chunk that's a whole "Info: /path" line, Copilot's after an approved file change. */
        private val NOTICE = Regex("Info: /\\S+\\s*")

        /** omp's "Internal error" has the details in its data ("No model selected.\n\nUse /login, …"). */
        fun reason(error: JSONObject) =
            error.optJSONObject("data")?.optString("details")?.trim()?.takeIf { it.isNotEmpty() }?.replace(Regex("\\s*\\n\\s*"), " ")
                ?: error.optString("message")
    }
}

/**
 * Codex's app-server protocol (`codex app-server`, what its editor extensions use): JSON-RPC on stdio, without
 * the "jsonrpc" field. item/agentMessage/delta streams the reply, item/started shows each tool call, and with the
 * "untrusted" approval policy it asks before anything but a command it knows only reads.
 */
class CodexLink(
    write: (String) -> Unit,
    private val setup: VoiceSetup,
    private val cwd: String = Proot.GUEST_HOME,
) : RpcLink(write, jsonrpc = false) {
    override val instructed = true

    private var thread: String? = null
    private var turn: String? = null
    private val asked = HashMap<String, Any>()

    /** Codex's approval of a file change only names the item. */
    private val acts = HashMap<String, Act>()

    private var message: String? = null

    override fun command(resume: String?) = "exec codex app-server"

    override fun open(resume: String?): List<LinkEvent> {
        val info = json("name" to "omalauncher_voice", "title" to "Omalauncher Voice", "version" to "1")
        call("initialize", json("clientInfo" to info)) { _, error ->
            if (error != null) return@call listOf(LinkEvent.Failed(error.optString("message")))
            notify("initialized")
            if (resume != null) {
                call("thread/resume", threadParams().put("threadId", resume)) { result, e ->
                    if (e == null && started(result) != null) return@call becomeReady()
                    listOf(LinkEvent.ResumeFailed).also { startThread() }
                }
            } else {
                startThread()
            }
            emptyList()
        }
        return emptyList()
    }

    private fun threadParams() = json("cwd" to cwd, "approvalPolicy" to "untrusted", "developerInstructions" to setup.prompt)

    private fun startThread() {
        call("thread/start", threadParams()) { result, error ->
            val id = started(result) ?: return@call listOf(LinkEvent.Failed(error?.optString("message").orEmpty()))
            listOf(LinkEvent.Session(id)) + becomeReady()
        }
    }

    private fun started(result: JSONObject?) = result?.optJSONObject("thread")?.optString("id")?.takeIf { it.isNotEmpty() }?.also { thread = it }

    override fun startTurn(text: String) {
        message = null
        turn = null
        acts.clear()
        call("turn/start", json("threadId" to thread, "input" to JSONArray().put(json("type" to "text", "text" to text)))) { result, error ->
            if (error != null) return@call ended(LinkEvent.Done(error = error.optString("message")))
            turn = result?.optJSONObject("turn")?.optString("id")
            if (stopping) interrupt()
            emptyList()
        }
    }

    private fun ended(done: LinkEvent.Done): List<LinkEvent> {
        turn = null
        return finished(done)
    }

    override fun cancel() {
        dropQueued()
        interrupt()
    }

    private fun interrupt() {
        val t = turn ?: return
        call("turn/interrupt", json("threadId" to thread, "turnId" to t)) { _, _ -> emptyList() }
    }

    override fun answer(
        id: String,
        allow: Boolean,
        always: Boolean,
        instead: String?,
    ): Boolean {
        val rpcId = asked.remove(id) ?: return false
        reply(rpcId, json("decision" to if (!allow) "decline" else if (always) "acceptForSession" else "accept"))
        return false
    }

    override fun handle(
        method: String,
        id: Any?,
        params: JSONObject,
    ): List<LinkEvent>? =
        when (method) {
            "item/agentMessage/delta" -> {
                val item = params.optString("itemId")
                val gap = if (message != null && message != item) "\n\n" else ""
                message = item
                listOf(LinkEvent.Text(gap + params.optString("delta")))
            }
            "item/started" -> {
                val item = params.optJSONObject("item")
                val act = item?.let(::act)
                if (item == null || act == null) {
                    emptyList()
                } else {
                    acts[item.optString("id")] = act
                    val images = if (item.optString("type") == "imageView") listOf(item.optString("path")) else emptyList()
                    listOf(LinkEvent.Working, LinkEvent.Step(act, images))
                }
            }
            "turn/completed" -> {
                val t = params.optJSONObject("turn") ?: JSONObject()
                val status = t.optString("status")
                val error = t.optJSONObject("error")?.optString("message")?.ifEmpty { null }
                ended(LinkEvent.Done(error = if (status == "failed") error ?: "" else null, cancelled = status == "interrupted"))
            }
            "error" ->
                if (params.optBoolean("willRetry")) {
                    listOf(LinkEvent.Retrying(params.optJSONObject("error")?.optString("message").orEmpty().ifEmpty { "network" }))
                } else {
                    emptyList()
                }
            "item/commandExecution/requestApproval" ->
                ask("c", id) {
                    val command = unwrap(params.optString("command"))
                    val act = acts[params.optString("itemId")] ?: Act(Act.Verb.Run, command.take(60))
                    LinkEvent.Ask(it, act, command, Steps.commandKey(command))
                }
            "item/fileChange/requestApproval" ->
                ask("f", id) { LinkEvent.Ask(it, acts[params.optString("itemId")] ?: Act(Act.Verb.Edit), params.optString("reason"), "codex:fileChange") }
            "item/tool/requestUserInput" -> if (id == null) null else question(id, params)
            "serverRequest/resolved" -> {
                val key = asked.entries.firstOrNull { it.value == params.opt("requestId") }?.key
                if (key != null) {
                    asked.remove(key)
                    listOf(LinkEvent.Withdrawn(key))
                } else {
                    withdrawQuestion("u${params.opt("requestId")}")
                }
            }
            // Its other questions (MCP forms, more permissions): not something to answer by voice.
            else -> null
        }

    private fun ask(
        prefix: String,
        rpcId: Any?,
        ask: (String) -> LinkEvent.Ask,
    ): List<LinkEvent> {
        if (rpcId == null) return emptyList()
        if (stopping) {
            reply(rpcId, json("decision" to "cancel"))
            return emptyList()
        }
        val id = prefix + rpcId
        asked[id] = rpcId
        return listOf(ask(id))
    }

    private fun question(
        rpcId: Any,
        params: JSONObject,
    ): List<LinkEvent>? {
        val questions = params.optJSONArray("questions")?.objects().orEmpty()
        if (stopping || questions.isEmpty() || questions.any { it.optBoolean("isSecret") }) return null
        val steps =
            questions.map { q ->
                val choices = q.optJSONArray("options")?.objects().orEmpty().map { QuestionForm.Choice(it.optString("label"), it.optString("label")) }
                QuestionForm.Step(q.optString("id"), q.optString("question"), choices)
            }
        return ask(
            "u$rpcId",
            QuestionForm(steps) { result ->
                val answers = JSONObject()
                if (result is QuestionForm.Result.Answered) {
                    for (k in result.content.keys()) answers.put(k, json("answers" to JSONArray().put(result.content.get(k))))
                }
                if (result != QuestionForm.Result.Withdrawn) reply(rpcId, json("answers" to answers))
            },
        )
    }

    private fun act(item: JSONObject): Act? =
        when (item.optString("type")) {
            "commandExecution" -> {
                // What it understood the command to do, when that's one plain read, listing or search.
                val action = item.optJSONArray("commandActions")?.objects()?.singleOrNull()
                when (action?.optString("type")) {
                    "read" -> Act(Act.Verb.Read, action.optString("name").ifEmpty { fileName(action.optString("path")) })
                    "listFiles" -> Act(Act.Verb.Read, fileName(action.optString("path").ifEmpty { "." }))
                    "search" -> Act(Act.Verb.Search, action.optString("query").take(50))
                    else -> Act(Act.Verb.Run, unwrap(item.optString("command")).take(60))
                }
            }
            "fileChange" -> {
                val change = item.optJSONArray("changes")?.objects()?.firstOrNull()
                val verb =
                    when (change?.optJSONObject("kind")?.optString("type")) {
                        "add" -> Act.Verb.Write
                        "delete" -> Act.Verb.Delete
                        else -> Act.Verb.Edit
                    }
                if (change == null) Act(Act.Verb.Edit) else Act(verb, fileName(change.optString("path")))
            }
            "webSearch" -> Act(Act.Verb.SearchWeb, item.optString("query").take(50))
            "imageView" -> Act(Act.Verb.Read, fileName(item.optString("path")))
            "mcpToolCall", "dynamicToolCall" -> Act(Act.Verb.Tool, item.optString("tool").take(60))
            else -> null
        }

    companion object {
        /** The command inside Codex's shell wrapper: `/bin/bash -lc 'ls -la'` is `ls -la`. */
        fun unwrap(command: String): String {
            val m = Regex("^(?:\\S*/)?(?:ba|z)?sh -l?c (.+)$", RegexOption.DOT_MATCHES_ALL).find(command.trim()) ?: return command.trim()
            val inner = m.groupValues[1].trim()
            return if (inner.length >= 2 && inner.first() == inner.last() && inner.first() in "'\"") inner.substring(1, inner.length - 1) else inner
        }
    }
}

/**
 * Pi over its RPC mode (`pi --mode rpc`): one JSON command a line in, the responses (by our id) and its session's
 * events out, with [VoiceSetup.prompt] appended to its system prompt. Pi never asks before a tool, so there's nothing to
 * answer. It refuses a prompt while it's working, so a later one waits for agent_settled, the end of all a prompt
 * set off. Its session is the file it's kept in, which switch_session continues.
 */
class PiLink(
    write: (String) -> Unit,
    private val setup: VoiceSetup,
) : AgentLink(write) {
    override val instructed = true

    private var nextId = 0
    private val calls = HashMap<String, (JSONObject) -> List<LinkEvent>>()
    private var ready = false
    private var inFlight = false
    private var stopping = false
    private val queue = ArrayDeque<String>()
    private var session: String? = null

    private var error: String? = null

    override fun command(resume: String?) = "exec pi --mode rpc --append-system-prompt ${shellQuote(setup.prompt)}"

    override fun open(resume: String?): List<LinkEvent> {
        if (resume == null) return becomeReady()
        session = resume
        call(json("type" to "switch_session", "sessionPath" to resume)) { switched ->
            if (!switched.optBoolean("success")) return@call listOf(LinkEvent.ResumeFailed) + becomeReady()
            // A file that's gone is a new session under the old name: nothing in it to continue.
            call(json("type" to "get_state")) { state ->
                val empty = state.optJSONObject("data")?.optInt("messageCount") == 0
                (if (empty) listOf(LinkEvent.ResumeFailed) else emptyList()) + becomeReady()
            }
            emptyList()
        }
        return emptyList()
    }

    private fun becomeReady(): List<LinkEvent> {
        ready = true
        next()
        return listOf(LinkEvent.Ready)
    }

    override fun prompt(text: String) {
        queue.addLast(text)
        next()
    }

    private fun next() {
        if (!ready || inFlight || queue.isEmpty()) return
        inFlight = true
        error = null
        call(json("type" to "prompt", "message" to queue.removeFirst())) { r ->
            when {
                // "No API key found for the selected model.\n\nUse /login…" and where its docs are: the first part.
                !r.optBoolean("success") -> finished(LinkEvent.Done(error = r.optString("error").substringBefore("\n\n").trim()))
                // A command of an extension's that took it: no run follows.
                r.optJSONObject("data")?.optString("disposition") == "handled" -> finished(LinkEvent.Done())
                else -> emptyList()
            }
        }
    }

    private fun finished(done: LinkEvent.Done): List<LinkEvent> {
        val ended = done.copy(stopped = stopping)
        inFlight = false
        stopping = false
        // Which file it's in, known for certain once something is in it.
        call(json("type" to "get_state")) { state ->
            val file = state.optJSONObject("data")?.optString("sessionFile")?.takeIf { it.isNotEmpty() && it != session }
            if (file == null) return@call emptyList()
            session = file
            listOf(LinkEvent.Session(file))
        }
        next()
        return listOf(ended)
    }

    override fun cancel() {
        queue.clear()
        stopping = inFlight
        if (inFlight) call(json("type" to "abort")) { emptyList() }
    }

    override fun answer(
        id: String,
        allow: Boolean,
        always: Boolean,
        instead: String?,
    ) = false

    private fun call(
        command: JSONObject,
        then: (JSONObject) -> List<LinkEvent>,
    ) {
        val id = "v${++nextId}"
        calls[id] = then
        write(command.put("id", id).toString())
    }

    override fun read(ev: JSONObject): List<LinkEvent> {
        val events = events(ev)
        return if (stopping) events.filterNot(LinkEvent::isProgress) else events
    }

    private fun events(ev: JSONObject): List<LinkEvent> {
        return when (ev.optString("type")) {
            "response" -> calls.remove(ev.optString("id"))?.invoke(ev) ?: emptyList()
            "message_update" -> {
                val e = ev.optJSONObject("assistantMessageEvent")
                if (e?.optString("type") == "text_delta") listOf(LinkEvent.Text(e.optString("delta"))) else emptyList()
            }
            "message_end" -> {
                val m = ev.optJSONObject("message")
                if (m?.optString("role") == "assistant" && m.optString("stopReason") == "error") error = m.optString("errorMessage")
                emptyList()
            }
            "tool_execution_start" -> {
                val args = ev.optJSONObject("args") ?: JSONObject()
                val path = args.optString("path").let { if (it.isEmpty() || it.startsWith('/')) it else "${Proot.GUEST_HOME}/$it" }
                val images = if (ev.optString("toolName") == "read" && isImage(path)) listOf(path) else emptyList()
                listOf(LinkEvent.Working, LinkEvent.Step(act(ev.optString("toolName"), args), images))
            }
            "auto_retry_start" -> listOf(LinkEvent.Retrying(ev.optString("errorMessage").ifEmpty { "network" }))
            "auto_retry_end" -> {
                if (!ev.optBoolean("success")) error = ev.optString("finalError")
                emptyList()
            }
            "agent_settled" ->
                if (!inFlight) {
                    emptyList()
                } else {
                    val aborted = ev.optBoolean("aborted")
                    finished(LinkEvent.Done(error = if (aborted) null else error, cancelled = aborted))
                }
            "extension_ui_request" -> {
                // An extension's dialog: not something to answer by voice, and it waits until it's answered.
                if (ev.optString("method") in setOf("select", "confirm", "input", "editor")) {
                    write(json("type" to "extension_ui_response", "id" to ev.optString("id"), "cancelled" to true).toString())
                }
                emptyList()
            }
            else -> emptyList()
        }
    }

    private fun act(
        tool: String,
        args: JSONObject,
    ): Act =
        when (tool) {
            "bash" -> Act(Act.Verb.Run, args.optString("command").take(60))
            "read" -> Act(Act.Verb.Read, fileName(args.optString("path")))
            "ls" -> Act(Act.Verb.Read, fileName(args.optString("path").ifEmpty { "." }))
            "write" -> Act(Act.Verb.Write, fileName(args.optString("path")))
            "edit" -> Act(Act.Verb.Edit, fileName(args.optString("path")))
            "grep", "find" -> Act(Act.Verb.Search, args.optString("pattern").take(50))
            else -> Act(Act.Verb.Tool, tool.take(60))
        }
}

data class Act(
    val verb: Verb,
    val what: String = "",
) {
    enum class Verb { Run, Read, Write, Edit, Delete, Search, SearchWeb, Subtask, Plan, Tool }
}

object Steps {
    fun label(
        name: String,
        input: JSONObject,
    ): Act =
        when (name) {
            "Bash" -> Act(Act.Verb.Run, input.optString("description").ifEmpty { input.optString("command") }.take(60))
            "Read" -> Act(Act.Verb.Read, fileName(input.optString("file_path")))
            "Write" -> Act(Act.Verb.Write, fileName(input.optString("file_path")))
            "Edit", "NotebookEdit" -> Act(Act.Verb.Edit, fileName(input.optString("file_path")))
            "Glob", "Grep" -> Act(Act.Verb.Search, input.optString("pattern").take(50))
            "WebSearch" -> Act(Act.Verb.SearchWeb, input.optString("query").take(50))
            "WebFetch" -> Act(Act.Verb.Read, input.optString("url").substringAfter("://").substringBefore('/'))
            "Task" -> Act(Act.Verb.Subtask, input.optString("description").take(50))
            "TodoWrite" -> Act(Act.Verb.Plan)
            else -> Act(Act.Verb.Tool, name.lowercase())
        }

    /** Hermes names an edit only in its diffs. */
    fun acpPaths(u: JSONObject): List<String> {
        val raw = u.optJSONObject("rawInput") ?: JSONObject()
        val locations = u.optJSONArray("locations")?.objects()?.mapNotNull { it.optString("path").takeIf(String::isNotEmpty) } ?: emptyList()
        val diffs = u.optJSONArray("content")?.objects()?.filter { it.optString("type") == "diff" }?.mapNotNull { it.optString("path").takeIf(String::isNotEmpty) } ?: emptyList()
        return locations + listOf("path", "file_path", "target_file", "target_directory").mapNotNull { k -> raw.optString(k).takeIf(String::isNotEmpty) } + diffs
    }

    fun acpLabel(u: JSONObject): Act {
        val grok = u.optJSONObject("_meta")?.optJSONObject("x.ai/tool")
        val kind = u.optString("kind").ifEmpty { grok?.optString("kind").orEmpty() }
        val title = u.optString("title").trim()
        val raw = u.optJSONObject("rawInput") ?: JSONObject()
        val path = acpPaths(u).firstOrNull()
        return when {
            grok != null && kind == "execute" -> Act(Act.Verb.Run, raw.firstString("description", "command").ifEmpty { title }.take(60))
            grok != null && kind == "search" && raw.optString("pattern").isNotEmpty() -> Act(Act.Verb.Search, raw.optString("pattern").take(50))
            grok != null && kind == "list" && path != null -> Act(Act.Verb.Read, fileName(path))
            // omp's title is the command as typed: "$ ls".
            kind == "execute" -> Act(Act.Verb.Run, raw.optString("description").ifEmpty { commandTitle(title.removePrefix("$ "), raw.optString("command")) }.take(60))
            kind.isEmpty() && raw.optString("command").isNotEmpty() -> Act(Act.Verb.Run, raw.optString("command").take(60))
            kind in setOf("read", "edit", "delete") && path != null ->
                Act(mapOf("read" to Act.Verb.Read, "edit" to Act.Verb.Edit, "delete" to Act.Verb.Delete).getValue(kind), fileName(path))
            else -> Act(Act.Verb.Tool, title.ifEmpty { kind }.take(60))
        }
    }

    /** Kimi titles a command's permission request with the tool's name. */
    private fun commandTitle(
        title: String,
        command: String,
    ) = if (title.isEmpty() || (command.isNotEmpty() && ' ' !in title && !command.startsWith(title))) command else title

    fun acpText(u: JSONObject): String =
        u
            .optJSONArray("content")
            ?.objects()
            .orEmpty()
            .mapNotNull { it.optJSONObject("content")?.optString("text")?.takeIf(String::isNotBlank) }
            .joinToString("\n")

    fun acpDetail(u: JSONObject): String {
        val raw = u.optJSONObject("rawInput") ?: JSONObject()
        val title = u.optString("title").trim().takeIf { it.length > 60 }.orEmpty()
        return raw
            .firstString("command", "path", "file_path", "url")
            .ifEmpty { acpPaths(u).firstOrNull().orEmpty() }
            .ifEmpty { listOf(title, acpText(u)).filter { it.isNotEmpty() }.joinToString("\n") }
    }

    private val KINDS = setOf("read", "list", "edit", "delete", "move", "search", "fetch")

    fun acpAlwaysKey(u: JSONObject): String? {
        val grok = u.optJSONObject("_meta")?.optJSONObject("x.ai/tool")
        val kind = u.optString("kind").ifEmpty { grok?.optString("kind").orEmpty() }
        val command = u.optJSONObject("rawInput")?.optString("command").orEmpty()
        val tool = u.optJSONObject("_meta")?.optString("toolName").orEmpty()
        return when {
            kind == "execute" || (kind.isEmpty() && command.isNotEmpty()) -> commandKey(command).takeIf { programs(command).isNotEmpty() }
            kind in KINDS -> "acp:$kind"
            tool.isNotEmpty() && command.isEmpty() -> "acp:tool:$tool"
            else -> null
        }
    }

    fun programs(command: String): Set<String> =
        command
            .split(Regex("&&|\\|\\||[;|&\\n]|\\$\\(|`"))
            .mapNotNull { part -> part.trim().split(Regex("\\s+")).firstOrNull { it.isNotEmpty() && !Regex("^\\w+=").containsMatchIn(it) } }
            .map { it.trimStart('(', '{').substringAfterLast('/') }
            .filter { it.isNotEmpty() }
            .toSet()

    fun commandKey(command: String) = "Bash:" + programs(command).sorted().joinToString(" ")

    fun alwaysKey(
        name: String,
        command: String,
    ) = if (name == "Bash") commandKey(command) else name

    fun covered(
        key: String?,
        always: Set<String>,
    ): Boolean {
        if (key == null) return false
        if (!key.startsWith("Bash:")) return key in always
        val allowed = always.filter { it.startsWith("Bash:") }.flatMap { it.removePrefix("Bash:").split(' ') }.toSet()
        val progs = key.removePrefix("Bash:").split(' ').filter { it.isNotEmpty() }.toSet()
        return progs.isNotEmpty() && allowed.containsAll(progs)
    }
}

fun isImage(path: String?) = path != null && Regex("\\.(png|jpe?g|webp|gif)$", RegexOption.IGNORE_CASE).containsMatchIn(path)

internal fun fileName(path: String) = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }

internal fun JSONObject.firstString(vararg keys: String) = keys.firstNotNullOfOrNull { k -> optString(k).takeIf { it.isNotEmpty() } } ?: ""

internal fun json(vararg fields: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in fields) put(k, v) }

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
