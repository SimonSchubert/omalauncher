package dev.omalauncher.pp.voice

import org.json.JSONObject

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
