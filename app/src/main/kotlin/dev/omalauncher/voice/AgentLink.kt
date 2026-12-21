package dev.omalauncher.voice

import androidx.annotation.MainThread
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.widgets.WidgetEngine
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
        val key: String,
    ) : LinkEvent

    data class Question(
        val id: String,
        val question: String,
        val choices: List<String>,
    ) : LinkEvent

    data class Done(
        val error: String? = null,
        val cancelled: Boolean = false,
    ) : LinkEvent

    data object Folded : LinkEvent

    data class Retrying(
        val error: String,
    ) : LinkEvent

    data class Failed(
        val message: String,
    ) : LinkEvent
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

    open fun answerQuestion(
        id: String,
        answer: String?,
    ) {}

    fun read(line: String): List<LinkEvent> = parse(line)?.let(::read).orEmpty()

    @MainThread
    abstract fun read(ev: JSONObject): List<LinkEvent>

    open val foldsPrompts = false

    open val instructed = false

    companion object {
        fun parse(line: String): JSONObject? = runCatching { JSONObject(line) }.getOrNull()
    }
}

const val VOICE_PROMPT =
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
        // OpenCode snapshots its folder with git before every turn, and all of home took minutes before its first
        // word; the widgets are what voice is mostly for.
        "opencode" to { w -> AcpLink(w, "opencode acp", "${Proot.GUEST_HOME}/${WidgetEngine.GUEST_DIR}") },
        "copilot" to { w -> AcpLink(w, "copilot --acp") },
        "kimi" to { w -> AcpLink(w, "kimi acp") },
        "cursor-agent" to { w -> AcpLink(w, "cursor-agent acp") },
        "omp" to { w -> AcpLink(w, "omp acp") },
        "qwen" to { w -> AcpLink(w, "qwen --acp") },
        "mcode" to { w -> AcpLink(w, "mcode acp") },
        // Kiro can't load a session, so a conversation picked up later starts a new one.
        "kiro-cli" to { w -> AcpLink(w, "kiro-cli acp") },
        // Kilo is OpenCode underneath, with its snapshots: the widgets, as for OpenCode.
        "kilo" to { w -> AcpLink(w, "kilo acp", "${Proot.GUEST_HOME}/${WidgetEngine.GUEST_DIR}") },
        "devin" to { w -> AcpLink(w, "devin acp") },
        "commandcode" to { w -> AcpLink(w, "commandcode acp") },
        "agy" to { w -> AcpLink(w, "agy acp") },
        "hermes" to { w -> AcpLink(w, "hermes-acp") },
        "pi" to ::PiLink,
    )

/**
 * Claude Code over stream-json both ways: `claude -p --input-format stream-json`, one user message per prompt,
 * its partial messages as the reply streams, and approvals through `--permission-prompt-tool stdio`.
 */
class ClaudeLink(
    write: (String) -> Unit,
) : AgentLink(write) {
    override val foldsPrompts = true
    override val instructed = true

    private var session: String? = null
    private val asked = HashMap<String, JSONObject>()

    override fun command(resume: String?) =
        "exec claude -p --input-format stream-json --output-format stream-json --verbose --include-partial-messages " +
            "--append-system-prompt ${shellQuote(VOICE_PROMPT)} --allowedTools Read,Glob,Grep,WebSearch,WebFetch " +
            "--permission-prompt-tool stdio" + (resume?.let { " --resume ${shellQuote(it)}" } ?: "")

    override fun open(resume: String?): List<LinkEvent> {
        session = resume
        // As the Agent SDK opens a session.
        send(json("type" to "control_request", "request_id" to "init", "request" to json("subtype" to "initialize")))
        // Claude Code says nothing until the first prompt.
        return listOf(LinkEvent.Ready)
    }

    override fun prompt(text: String) = send(json("type" to "user", "message" to json("role" to "user", "content" to text)))

    override fun cancel() = send(json("type" to "control_request", "request_id" to "stop${System.nanoTime()}", "request" to json("subtype" to "interrupt")))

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
        respond(json("subtype" to "success", "request_id" to id, "response" to response))
        return true
    }

    private fun send(message: JSONObject) = write(message.toString())

    private fun respond(response: JSONObject) = send(json("type" to "control_response", "response" to response))

    override fun read(ev: JSONObject): List<LinkEvent> {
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
            "result" ->
                out +=
                    if (ev.optBoolean("is_error")) {
                        LinkEvent.Done(error = ev.optString("result").ifEmpty { ev.optString("subtype") })
                    } else {
                        LinkEvent.Done()
                    }
            "control_request" -> {
                val id = ev.optString("request_id")
                val req = ev.optJSONObject("request") ?: JSONObject()
                if (req.optString("subtype") != "can_use_tool") {
                    respond(json("subtype" to "error", "request_id" to id, "error" to "not supported"))
                } else {
                    val name = req.optString("tool_name")
                    val input = req.optJSONObject("input") ?: JSONObject()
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
    private var stopping = false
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
        inFlight = false
        stopping = false
        next()
        return listOf(done)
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
        handle(method, id, ev.optJSONObject("params") ?: JSONObject())?.let { return it }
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

    /** Questions waiting for an answer: the request, the form's one field, and whether it takes a list. */
    private val questions = HashMap<String, Triple<Any, String, Boolean>>()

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
        val said = if (primed) text else "($VOICE_PROMPT)\n\n$text"
        primed = true
        call("session/prompt", json("sessionId" to session, "prompt" to JSONArray().put(json("type" to "text", "text" to said)))) { result, error ->
            finished(LinkEvent.Done(error = error?.let(::reason), cancelled = result?.optString("stopReason") == "cancelled"))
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
        return finished(LinkEvent.Done(cancelled = u.optString("stop_reason") == "cancelled"))
    }

    override fun cancel() {
        dropQueued()
        interjecting.clear()
        session?.let { notify("session/cancel", json("sessionId" to it)) }
    }

    override fun answer(
        id: String,
        allow: Boolean,
        always: Boolean,
        instead: String?,
    ): Boolean {
        val (rpcId, options) = asked.remove(id) ?: return false
        val want = if (allow) (if (always) listOf("allow_always", "allow_once") else listOf("allow_once", "allow_always")) else listOf("reject_once", "reject_always")
        val pick = want.firstNotNullOfOrNull { k -> options.objects().firstOrNull { it.optString("kind") == k } }
        val outcome = if (pick != null) json("outcome" to "selected", "optionId" to pick.optString("optionId")) else json("outcome" to "cancelled")
        reply(rpcId, json("outcome" to outcome))
        return false
    }

    override fun handle(
        method: String,
        id: Any?,
        params: JSONObject,
    ): List<LinkEvent>? =
        when (method) {
            "session/update" -> if (loading) emptyList() else update(params.optJSONObject("update") ?: JSONObject())
            "session/request_permission" -> if (id == null) emptyList() else listOf(permission(id, params))
            "elicitation/create" -> if (id == null) emptyList() else question(id, params)
            "_x.ai/session_notification" -> grokTurnEnded(params.optJSONObject("update") ?: JSONObject())
            // fs/… or terminal/…, which we said we don't offer; notifications (_x.ai/…) need nothing.
            else -> null
        }

    private fun update(u: JSONObject): List<LinkEvent> =
        when (u.optString("sessionUpdate")) {
            "agent_message_chunk" ->
                u.optJSONObject("content")?.takeIf { it.optString("type") == "text" }?.optString("text")
                    // Copilot's note of the file a change it was allowed touched, sent as reply text: not to be read out.
                    ?.takeUnless { NOTICE.matches(it) }
                    ?.let { listOf(LinkEvent.Text(it)) } ?: emptyList()
            "tool_call" -> listOf(LinkEvent.Working, LinkEvent.Step(Steps.acpLabel(u), Steps.acpPaths(u).filter(::isImage).map { if (it.startsWith('/')) it else "$cwd/$it" }))
            "agent_thought_chunk" -> listOf(LinkEvent.Thinking)
            else -> emptyList()
        }

    private fun permission(
        rpcId: Any,
        params: JSONObject,
    ): LinkEvent {
        val call = params.optJSONObject("toolCall") ?: JSONObject()
        val id = "p$rpcId"
        asked[id] = rpcId to (params.optJSONArray("options") ?: JSONArray())
        val raw = call.optJSONObject("rawInput") ?: JSONObject()
        val key = if (call.optString("kind") == "execute" && raw.has("command")) Steps.commandKey(raw.optString("command")) else "acp:" + call.optString("kind")
        return LinkEvent.Ask(id, Steps.acpLabel(call), raw.firstString("command", "path", "file_path", "url").ifEmpty { Steps.acpPaths(call).firstOrNull().orEmpty() }, key)
    }

    /** Hermes asks with a form: `answer`, a string, its choices as an enum, or a list of them for several. */
    private fun question(
        rpcId: Any,
        params: JSONObject,
    ): List<LinkEvent> {
        val fields = params.optJSONObject("requestedSchema")?.optJSONObject("properties")
        val name = fields?.keys()?.asSequence()?.singleOrNull()
        val field = name?.let { fields.optJSONObject(it) }
        val many = field?.optString("type") == "array"
        val value = if (many) field?.optJSONObject("items") else field
        if (params.optString("mode", "form") != "form" || name == null || value?.optString("type") != "string") {
            reply(rpcId, json("action" to "decline"))
            return emptyList()
        }
        val id = "q$rpcId"
        questions[id] = Triple(rpcId, name, many)
        val choices = (0 until (value.optJSONArray("enum")?.length() ?: 0)).map { value.getJSONArray("enum").optString(it) }
        return listOf(LinkEvent.Question(id, params.optString("message"), choices))
    }

    /** Hermes takes any answer, even none of the choices. */
    override fun answerQuestion(
        id: String,
        answer: String?,
    ) {
        val (rpcId, field, many) = questions.remove(id) ?: return
        val result =
            if (answer == null) {
                json("action" to "decline")
            } else {
                json("action" to "accept", "content" to json(field to if (many) JSONArray().put(answer) else answer))
            }
        reply(rpcId, result)
    }

    companion object {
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

    private fun threadParams() = json("cwd" to cwd, "approvalPolicy" to "untrusted", "developerInstructions" to VOICE_PROMPT)

    private fun startThread() {
        call("thread/start", threadParams()) { result, error ->
            val id = started(result) ?: return@call listOf(LinkEvent.Failed(error?.optString("message").orEmpty()))
            listOf(LinkEvent.Session(id)) + becomeReady()
        }
    }

    private fun started(result: JSONObject?) = result?.optJSONObject("thread")?.optString("id")?.takeIf { it.isNotEmpty() }?.also { thread = it }

    override fun startTurn(text: String) {
        message = null
        acts.clear()
        call("turn/start", json("threadId" to thread, "input" to JSONArray().put(json("type" to "text", "text" to text)))) { result, error ->
            if (error != null) return@call ended(LinkEvent.Done(error = error.optString("message")))
            turn = result?.optJSONObject("turn")?.optString("id")
            emptyList()
        }
    }

    private fun ended(done: LinkEvent.Done): List<LinkEvent> {
        turn = null
        return finished(done)
    }

    override fun cancel() {
        dropQueued()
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
            // Its other questions (user input, MCP forms, more permissions): not something to answer by voice.
            else -> null
        }

    private fun ask(
        prefix: String,
        rpcId: Any?,
        ask: (String) -> LinkEvent.Ask,
    ): List<LinkEvent> {
        if (rpcId == null) return emptyList()
        val id = prefix + rpcId
        asked[id] = rpcId
        return listOf(ask(id))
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
 * events out, with [VOICE_PROMPT] appended to its system prompt. Pi never asks before a tool, so there's nothing to
 * answer. It refuses a prompt while it's working, so a later one waits for agent_settled, the end of all a prompt
 * set off. Its session is the file it's kept in, which switch_session continues.
 */
class PiLink(
    write: (String) -> Unit,
) : AgentLink(write) {
    override val instructed = true

    private var nextId = 0
    private val calls = HashMap<String, (JSONObject) -> List<LinkEvent>>()
    private var ready = false
    private var inFlight = false
    private val queue = ArrayDeque<String>()
    private var session: String? = null

    private var error: String? = null

    override fun command(resume: String?) = "exec pi --mode rpc --append-system-prompt ${shellQuote(VOICE_PROMPT)}"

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
        inFlight = false
        // Which file it's in, known for certain once something is in it.
        call(json("type" to "get_state")) { state ->
            val file = state.optJSONObject("data")?.optString("sessionFile")?.takeIf { it.isNotEmpty() && it != session }
            if (file == null) return@call emptyList()
            session = file
            listOf(LinkEvent.Session(file))
        }
        next()
        return listOf(done)
    }

    override fun cancel() {
        queue.clear()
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
            kind == "execute" -> Act(Act.Verb.Run, raw.optString("description").ifEmpty { title.removePrefix("$ ").ifEmpty { raw.optString("command") } }.take(60))
            kind in setOf("read", "edit", "delete") && path != null ->
                Act(mapOf("read" to Act.Verb.Read, "edit" to Act.Verb.Edit, "delete" to Act.Verb.Delete).getValue(kind), fileName(path))
            else -> Act(Act.Verb.Tool, title.ifEmpty { kind }.take(60))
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
        key: String,
        always: Set<String>,
    ): Boolean {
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
