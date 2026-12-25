package dev.omalauncher.voice

import dev.omalauncher.linux.Proot
import org.json.JSONArray
import org.json.JSONObject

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
