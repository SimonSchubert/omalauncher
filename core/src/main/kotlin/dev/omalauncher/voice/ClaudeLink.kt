package dev.omalauncher.voice

import dev.omalauncher.linux.shellQuote
import org.json.JSONArray
import org.json.JSONObject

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
