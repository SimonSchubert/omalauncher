package dev.omalauncher.voice

import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.shellQuote
import org.json.JSONObject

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
