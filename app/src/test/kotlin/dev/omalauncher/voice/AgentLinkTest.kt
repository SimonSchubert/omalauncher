package dev.omalauncher.voice

import dev.omalauncher.LAUNCHER_VOICE
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLinkTest {
    private val written = ArrayList<JSONObject>()
    private val write: (String) -> Unit = { written += JSONObject(it) }

    @Test fun claudeStreamsATurn() {
        val link = ClaudeLink(write, LAUNCHER_VOICE)
        link.open(null)
        assertEquals("initialize", written.single().getJSONObject("request").getString("subtype"))
        link.prompt("hi")
        assertEquals("hi", written.last().getJSONObject("message").getString("content"))
        val events =
            listOf(
                """{"type":"system","subtype":"init","session_id":"s1"}""",
                """{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Two plus"}},"session_id":"s1","parent_tool_use_id":null}""",
                """{"type":"stream_event","event":{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","name":"Read"}},"session_id":"s1","parent_tool_use_id":null}""",
                """{"type":"assistant","message":{"content":[{"type":"tool_use","name":"Read","input":{"file_path":"/root/.config/omalauncher/widgets/.preview/a.owl.png"}}]},"session_id":"s1","parent_tool_use_id":null}""",
                """{"type":"stream_event","event":{"type":"content_block_delta","delta":{"type":"text_delta","text":"nope"}},"session_id":"s1","parent_tool_use_id":"t9"}""",
                """{"type":"result","subtype":"success","is_error":false,"session_id":"s1"}""",
            ).flatMap(link::read)
        assertEquals(
            listOf(
                LinkEvent.Session("s1"),
                LinkEvent.Ready,
                LinkEvent.Text("Two plus"),
                LinkEvent.Working,
                LinkEvent.Step(Act(Act.Verb.Read, "a.owl.png"), listOf("/root/.config/omalauncher/widgets/.preview/a.owl.png")),
                LinkEvent.Done(),
            ),
            events,
        )
        assertTrue(link.command("s1").endsWith("--resume 's1'"))
    }

    @Test fun claudeAsksAndIsAnswered() {
        val link = ClaudeLink(write, LAUNCHER_VOICE)
        val ask =
            link.read(
                """{"type":"control_request","request_id":"r1","request":{"subtype":"can_use_tool","tool_name":"Bash","input":{"command":"cd w && rm -rf build","description":"Clean"}}}""",
            ).single() as LinkEvent.Ask
        assertEquals(LinkEvent.Ask("r1", Act(Act.Verb.Run, "Clean"), "cd w && rm -rf build", "Bash:cd rm"), ask)
        assertTrue(link.answer("r1", false, false, "keep it"))
        val resp = written.last().getJSONObject("response")
        assertEquals("r1", resp.getString("request_id"))
        assertEquals("deny", resp.getJSONObject("response").getString("behavior"))
        assertTrue(resp.getJSONObject("response").getString("message").endsWith("keep it"))
        link.read("""{"type":"control_request","request_id":"r2","request":{"subtype":"can_use_tool","tool_name":"Read","input":{"file_path":"/a"}}}""")
        link.answer("r2", true, false, null)
        val allow = written.last().getJSONObject("response").getJSONObject("response")
        assertEquals("/a", allow.getJSONObject("updatedInput").getString("file_path"))
    }

    @Test fun claudeFailedTurn() {
        val link = ClaudeLink(write, LAUNCHER_VOICE)
        assertEquals(
            listOf(LinkEvent.Done(error = "Not logged in · Please run /login")),
            link.read("""{"type":"result","subtype":"success","is_error":true,"result":"Not logged in · Please run /login"}"""),
        )
    }

    @Test fun acpOpensPromptsAndAsks() {
        val link = AcpLink(write, LAUNCHER_VOICE, "grok agent stdio")
        link.open(null)
        assertEquals("initialize", written.last().getString("method"))
        link.prompt("build it")
        assertEquals(1, written.size)
        assertTrue(link.read("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":1}}""").isEmpty())
        assertEquals("session/new", written.last().getString("method"))
        assertEquals(listOf(LinkEvent.Session("g1"), LinkEvent.Ready), link.read("""{"jsonrpc":"2.0","id":2,"result":{"sessionId":"g1"}}"""))
        val prompt = written.last()
        assertEquals("session/prompt", prompt.getString("method"))
        val text = prompt.getJSONObject("params").getJSONArray("prompt").getJSONObject(0).getString("text")
        assertTrue("the first prompt says how to talk", text.startsWith("(You are talking") && text.endsWith("build it"))
        link.prompt("and again")
        assertEquals(prompt.toString(), written.last().toString())

        assertEquals(
            listOf(LinkEvent.Text("On it.")),
            link.read("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"g1","update":{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"On it."}}}}"""),
        )
        assertEquals(
            listOf(LinkEvent.Working, LinkEvent.Step(Act(Act.Verb.Read, "p.png"), listOf("/root/p.png"))),
            link.read("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"g1","update":{"sessionUpdate":"tool_call","toolCallId":"t1","title":"Read p.png","kind":"read","locations":[{"path":"/root/p.png"}]}}}"""),
        )
        val ask =
            link.read(
                """{"jsonrpc":"2.0","id":7,"method":"session/request_permission","params":{"sessionId":"g1","toolCall":{"title":"rm","kind":"execute","rawInput":{"command":"rm -rf b"}},"options":[{"optionId":"a1","kind":"allow_once"},{"optionId":"a2","kind":"allow_always"},{"optionId":"r1","kind":"reject_once"}]}}""",
            ).single() as LinkEvent.Ask
        assertEquals(LinkEvent.Ask("p7", Act(Act.Verb.Run, "rm"), "rm -rf b", "Bash:rm"), ask)
        assertFalse("ACP can't take words with a refusal", link.answer("p7", true, true, null))
        assertEquals(7, written.last().getInt("id"))
        assertEquals("the app keeps the always itself", "a1", written.last().getJSONObject("result").getJSONObject("outcome").getString("optionId"))

        link.read("""{"jsonrpc":"2.0","id":8,"method":"fs/read_text_file","params":{}}""")
        assertEquals(-32601, written.last().getJSONObject("error").getInt("code"))

        assertEquals(listOf(LinkEvent.Done()), link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"end_turn"}}"""))
        assertEquals("and again", written.last().getJSONObject("params").getJSONArray("prompt").getJSONObject(0).getString("text"))
    }

    private fun grokAtWork(): AcpLink {
        val link = VOICE_LINKS.getValue("grok")(write, LAUNCHER_VOICE) as AcpLink
        link.open(null)
        link.read("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":1}}""")
        link.read("""{"jsonrpc":"2.0","id":2,"result":{"sessionId":"g1"}}""")
        link.prompt("play it")
        link.prompt("what's going on?")
        assertEquals("_x.ai/interject", written.last().getString("method"))
        assertEquals("what's going on?", written.last().getJSONObject("params").getString("text"))
        return link
    }

    private fun lastPrompt() = written.last { it.optString("method") == "session/prompt" }.getJSONObject("params").getJSONArray("prompt").getJSONObject(0).getString("text")

    @Test fun grokTakesAMessageIntoTheRunningTask() {
        val link = grokAtWork()
        assertEquals(listOf(LinkEvent.Folded), link.read("""{"jsonrpc":"2.0","id":4,"result":{"result":{"status":"queued"}}}"""))
        assertEquals(listOf(LinkEvent.Done()), link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"end_turn"}}"""))
        link.prompt("next")
        assertEquals("next", lastPrompt())
    }

    @Test fun grokWithoutInterjectGetsTheMessageAfterTheTask() {
        val link = grokAtWork()
        assertTrue(link.read("""{"jsonrpc":"2.0","id":4,"error":{"code":-32601,"message":"Method not found"}}""").isEmpty())
        assertTrue(lastPrompt().endsWith("play it"))
        link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"end_turn"}}""")
        assertEquals("what's going on?", lastPrompt())
    }

    @Test fun grokAnswersAMessageThatCameAsTheTaskEnded() {
        val link = grokAtWork()
        assertEquals(listOf(LinkEvent.Done()), link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"end_turn"}}"""))
        assertTrue(link.read("""{"jsonrpc":"2.0","id":4,"result":{"result":{"status":"queued"}}}""").isEmpty())
        fun ended(prompt: String) = link.read("""{"jsonrpc":"2.0","method":"_x.ai/session_notification","params":{"sessionId":"g1","update":{"sessionUpdate":"turn_completed","prompt_id":"$prompt","stop_reason":"end_turn"}}}""")
        assertTrue(ended("6033476a").isEmpty())
        assertEquals(listOf(LinkEvent.Done()), ended("interject-fallback-01a2"))
        assertTrue(ended("interject-fallback-01a2").isEmpty())
    }

    @Test fun grokStoppedTakesTheNextMessageAsANewPrompt() {
        val link = grokAtWork()
        link.cancel()
        assertTrue("a stopped message isn't sent again", link.read("""{"jsonrpc":"2.0","id":4,"error":{"code":-32601,"message":"Method not found"}}""").isEmpty())
        link.prompt("something else")
        assertEquals("Grok drops what's put into a stopped turn", "session/cancel", written.last().getString("method"))
        assertEquals(listOf(LinkEvent.Done(cancelled = true, stopped = true)), link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"cancelled"}}"""))
        assertEquals("something else", lastPrompt())
    }

    @Test fun grokStepsSayWhatTheyDo() {
        fun step(
            name: String,
            kind: String,
            input: String,
        ) = AcpLink(write, LAUNCHER_VOICE, "grok agent stdio")
            .read("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"g1","update":{"sessionUpdate":"tool_call","toolCallId":"c1","title":"$name","rawInput":$input,"_meta":{"x.ai/tool":{"version":1,"name":"$name","kind":"$kind"}}}}}""")
            .last()
        assertEquals(LinkEvent.Step(Act(Act.Verb.Run, "List widgets")), step("run_terminal_command", "execute", """{"command":"ls w","description":"List widgets"}"""))
        assertEquals(LinkEvent.Step(Act(Act.Verb.Run, "ls w")), step("run_terminal_command", "execute", """{"command":"ls w"}"""))
        assertEquals(LinkEvent.Step(Act(Act.Verb.Read, "a.owl")), step("read_file", "read", """{"target_file":"/root/w/a.owl"}"""))
        assertEquals(LinkEvent.Step(Act(Act.Verb.Read, "p.png"), listOf("/root/w/p.png")), step("read_file", "read", """{"target_file":"w/p.png"}"""))
        assertEquals(LinkEvent.Step(Act(Act.Verb.Read, "w")), step("list_dir", "list", """{"target_directory":"/root/w"}"""))
        assertEquals(LinkEvent.Step(Act(Act.Verb.Search, "tower")), step("grep", "search", """{"pattern":"tower"}"""))
        assertEquals(LinkEvent.Step(Act(Act.Verb.Tool, "todo_write")), step("todo_write", "other", "{}"))
    }

    @Test fun thinkingIsWork() {
        assertEquals(
            listOf(LinkEvent.Thinking),
            AcpLink(write, LAUNCHER_VOICE, "grok agent stdio").read(
                """{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"g1","update":{"sessionUpdate":"agent_thought_chunk","content":{"type":"text","text":"Hmm"}}}}""",
            ),
        )
        assertEquals(
            listOf(LinkEvent.Thinking),
            ClaudeLink(write, LAUNCHER_VOICE).read(
                """{"type":"stream_event","event":{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Hmm"}},"parent_tool_use_id":null}""",
            ),
        )
    }

    @Test fun acpAsksAboutAnEditNamedInItsDiff() {
        val link = AcpLink(write, LAUNCHER_VOICE, "hermes-acp")
        // Hermes 0.23.1: no locations, the path in rawInput.arguments and in the diff, and a title of its own.
        val ask =
            link.read(
                """{"jsonrpc":"2.0","id":0,"method":"session/request_permission","params":{"options":[{"kind":"allow_once","name":"Allow once","optionId":"allow_once"},{"kind":"reject_once","name":"Deny","optionId":"deny"}],"sessionId":"h1","toolCall":{"content":[{"newText":"hello\n","path":"/tmp/eval/AGENTS.md","type":"diff"}],"kind":"edit","rawInput":{"tool":"write_file","arguments":{"path":"/tmp/eval/AGENTS.md","content":"hello\n"}},"status":"pending","title":"Approve edit: /tmp/eval/AGENTS.md","toolCallId":"edit-approval-1"}}}""",
            ).single() as LinkEvent.Ask
        assertEquals(LinkEvent.Ask("p0", Act(Act.Verb.Edit, "AGENTS.md"), "/tmp/eval/AGENTS.md", "acp:edit"), ask)
    }

    @Test fun acpAsksTheUserAQuestion() {
        val link = AcpLink(write, LAUNCHER_VOICE, "hermes-acp")
        link.open(null)
        // Forms are offered: without them Hermes asks as a permission request with its choices as "allow" options.
        assertTrue(written.last().getJSONObject("params").getJSONObject("clientCapabilities").getJSONObject("elicitation").has("form"))
        // Hermes's clarify tool (acp_adapter/elicitation.py build_clarify_elicitation).
        val question =
            link.read(
                """{"jsonrpc":"2.0","id":4,"method":"elicitation/create","params":{"sessionId":"h1","mode":"form","message":"Which theme?","requestedSchema":{"type":"object","properties":{"answer":{"type":"string","enum":["Nord (Recommended)","Gruvbox"]}},"required":["answer"]}}}""",
            )
        assertEquals(listOf(LinkEvent.Question("q4", "Which theme?", listOf("Nord (Recommended)", "Gruvbox"))), question)
        link.answerQuestion("q4", "the dark one")
        assertEquals(4, written.last().getInt("id"))
        val result = written.last().getJSONObject("result")
        assertEquals("accept", result.getString("action"))
        assertEquals("the dark one", result.getJSONObject("content").getString("answer"))

        link.read(
            """{"jsonrpc":"2.0","id":5,"method":"elicitation/create","params":{"sessionId":"h1","mode":"form","message":"Which?","requestedSchema":{"type":"object","properties":{"answer":{"type":"array","items":{"type":"string","enum":["a","b"]}}}}}}""",
        )
        link.answerQuestion("q5", "a")
        assertEquals("a", written.last().getJSONObject("result").getJSONObject("content").getJSONArray("answer").getString(0))
        assertEquals(listOf(LinkEvent.Question("q6", "Name?", emptyList())), link.read("""{"jsonrpc":"2.0","id":6,"method":"elicitation/create","params":{"message":"Name?","requestedSchema":{"properties":{"name":{"type":"string"}}}}}"""))
        link.answerQuestion("q6", null)
        assertEquals("decline", written.last().getJSONObject("result").getString("action"))

        assertTrue(
            link.read("""{"jsonrpc":"2.0","id":7,"method":"elicitation/create","params":{"message":"Sign up","requestedSchema":{"properties":{"a":{"type":"string"},"b":{"type":"string"}}}}}""").isEmpty(),
        )
        assertEquals(7, written.last().getInt("id"))
        assertEquals("decline", written.last().getJSONObject("result").getString("action"))
    }

    @Test fun acpDropsCopilotsFileNotice() {
        val link = AcpLink(write, LAUNCHER_VOICE, "copilot --acp")
        fun chunk(text: String) = link.read(JSONObject().put("jsonrpc", "2.0").put("method", "session/update").put("params", JSONObject().put("update", JSONObject().put("sessionUpdate", "agent_message_chunk").put("content", JSONObject().put("type", "text").put("text", text)))).toString())
        assertTrue(chunk("Info: /root/work/voicetest.txt").isEmpty())
        assertEquals(listOf(LinkEvent.Text("Info: the file is ready.")), chunk("Info: the file is ready."))
        assertEquals(listOf(LinkEvent.Text("I created it.")), chunk("I created it."))
    }

    @Test fun acpResumesOrStartsOver() {
        val link = AcpLink(write, LAUNCHER_VOICE, "grok agent stdio")
        link.open("old")
        link.read("""{"jsonrpc":"2.0","id":1,"result":{}}""")
        assertEquals("session/load", written.last().getString("method"))
        assertTrue(
            link.read("""{"jsonrpc":"2.0","method":"session/update","params":{"update":{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"old"}}}}""").isEmpty(),
        )
        assertEquals(listOf(LinkEvent.ResumeFailed), link.read("""{"jsonrpc":"2.0","id":2,"error":{"code":-32002,"message":"not found"}}"""))
        assertEquals("session/new", written.last().getString("method"))
    }

    @Test fun codexStreamsATurnAndAsks() {
        val link = CodexLink(write, LAUNCHER_VOICE)
        link.open(null)
        assertEquals("initialize", written.last().getString("method"))
        assertFalse(written.last().has("jsonrpc"))
        link.read("""{"id":1,"result":{"userAgent":"codex"}}""")
        assertEquals("initialized", written[written.size - 2].getString("method"))
        val start = written.last()
        assertEquals("thread/start", start.getString("method"))
        assertEquals("untrusted", start.getJSONObject("params").getString("approvalPolicy"))
        assertEquals(LAUNCHER_VOICE.prompt, start.getJSONObject("params").getString("developerInstructions"))
        link.prompt("hi")
        assertEquals("thread/start", written.last().getString("method"))
        assertEquals(listOf(LinkEvent.Session("t1"), LinkEvent.Ready), link.read("""{"id":2,"result":{"thread":{"id":"t1"}}}"""))
        val turn = written.last()
        assertEquals("turn/start", turn.getString("method"))
        assertEquals("hi", turn.getJSONObject("params").getJSONArray("input").getJSONObject(0).getString("text"))
        link.read("""{"id":3,"result":{"turn":{"id":"u1","status":"inProgress"}}}""")

        val events =
            listOf(
                """{"method":"item/agentMessage/delta","params":{"threadId":"t1","turnId":"u1","itemId":"m1","delta":"Looking."}}""",
                """{"method":"item/started","params":{"threadId":"t1","turnId":"u1","item":{"type":"commandExecution","id":"c1","command":"/bin/bash -lc 'cat notes.md'","commandActions":[{"type":"read","command":"cat notes.md","name":"notes.md","path":"/root/notes.md"}]}}}""",
                """{"method":"item/started","params":{"threadId":"t1","turnId":"u1","item":{"type":"reasoning","id":"r1"}}}""",
                """{"method":"item/started","params":{"threadId":"t1","turnId":"u1","item":{"type":"commandExecution","id":"c2","command":"/bin/bash -lc 'rm -rf build && make'","commandActions":[{"type":"unknown","command":"rm -rf build && make"}]}}}""",
                """{"id":0,"method":"item/commandExecution/requestApproval","params":{"threadId":"t1","turnId":"u1","itemId":"c2","command":"/bin/bash -lc 'rm -rf build && make'"}}""",
                """{"method":"item/agentMessage/delta","params":{"threadId":"t1","turnId":"u1","itemId":"m2","delta":"Done."}}""",
            ).flatMap(link::read)
        assertEquals(
            listOf(
                LinkEvent.Text("Looking."),
                LinkEvent.Working,
                LinkEvent.Step(Act(Act.Verb.Read, "notes.md")),
                LinkEvent.Working,
                LinkEvent.Step(Act(Act.Verb.Run, "rm -rf build && make")),
                LinkEvent.Ask("c0", Act(Act.Verb.Run, "rm -rf build && make"), "rm -rf build && make", Steps.commandKey("rm -rf build && make")),
                LinkEvent.Text("\n\nDone."),
            ),
            events,
        )
        assertFalse(link.answer("c0", allow = true, always = true, instead = null))
        assertEquals(0, written.last().getInt("id"))
        assertEquals("acceptForSession", written.last().getJSONObject("result").getString("decision"))
        link.read("""{"id":1,"method":"item/tool/requestUserInput","params":{}}""")
        assertEquals(-32601, written.last().getJSONObject("error").getInt("code"))

        link.prompt("again")
        assertEquals("item/tool/requestUserInput isn't supported", written.last().getJSONObject("error").getString("message"))
        link.cancel()
        assertEquals("turn/interrupt", written.last().getString("method"))
        assertEquals("u1", written.last().getJSONObject("params").getString("turnId"))
        assertEquals(
            listOf(LinkEvent.Done(cancelled = true, stopped = true)),
            link.read("""{"method":"turn/completed","params":{"threadId":"t1","turn":{"id":"u1","status":"interrupted","error":null}}}"""),
        )
        assertEquals("turn/interrupt", written.last().getString("method"))
    }

    @Test fun codexFailsResumesAndRetries() {
        val link = CodexLink(write, LAUNCHER_VOICE)
        link.open("old")
        link.read("""{"id":1,"result":{}}""")
        assertEquals("thread/resume", written.last().getString("method"))
        assertEquals("old", written.last().getJSONObject("params").getString("threadId"))
        assertEquals(listOf(LinkEvent.ResumeFailed), link.read("""{"id":2,"error":{"code":-32600,"message":"no rollout found"}}"""))
        assertEquals("thread/start", written.last().getString("method"))
        link.read("""{"id":3,"result":{"thread":{"id":"t2"}}}""")
        link.prompt("hi")
        link.read("""{"id":4,"result":{"turn":{"id":"u1"}}}""")
        assertEquals(
            listOf(LinkEvent.Retrying("stream disconnected")),
            link.read("""{"method":"error","params":{"error":{"message":"stream disconnected"},"willRetry":true,"threadId":"t2","turnId":"u1"}}"""),
        )
        assertTrue(link.read("""{"method":"error","params":{"error":{"message":"401"},"willRetry":false,"threadId":"t2","turnId":"u1"}}""").isEmpty())
        assertEquals(
            listOf(LinkEvent.Done(error = "Not logged in")),
            link.read("""{"method":"turn/completed","params":{"threadId":"t2","turn":{"id":"u1","status":"failed","error":{"message":"Not logged in"}}}}"""),
        )
        assertEquals("ls -la", CodexLink.unwrap("/bin/bash -lc 'ls -la'"))
        assertEquals("echo \"a b\"", CodexLink.unwrap("bash -c 'echo \"a b\"'"))
        assertEquals("git status", CodexLink.unwrap("git status"))
    }

    @Test fun ompsErrorDetailsAndCommandTitle() {
        val link = AcpLink(write, LAUNCHER_VOICE, "omp acp")
        link.open(null)
        link.read("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":1}}""")
        link.read("""{"jsonrpc":"2.0","id":2,"result":{"sessionId":"s1"}}""")
        link.prompt("hi")
        val call = """{"kind":"execute","title":"${'$'} ls -la","rawInput":{"command":"ls -la","cwd":"/root"}}"""
        assertEquals(
            listOf(LinkEvent.Working, LinkEvent.Step(Act(Act.Verb.Run, "ls -la"))),
            link.read("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"s1","update":{"sessionUpdate":"tool_call",${call.drop(1)}}}"""),
        )
        assertEquals(
            listOf(LinkEvent.Done(error = "No model selected. Use /login, set an API key environment variable.")),
            link.read(
                """{"jsonrpc":"2.0","id":3,"error":{"code":-32603,"message":"Internal error","data":{"details":"No model selected.\n\nUse /login, set an API key environment variable."}}}""",
            ),
        )
    }

    @Test fun piStreamsATurnOneAtATime() {
        val link = PiLink(write, LAUNCHER_VOICE)
        assertEquals(listOf(LinkEvent.Ready), link.open(null))
        link.prompt("list files")
        link.prompt("and then?")
        // The second waits: Pi refuses a prompt while it works.
        assertEquals(listOf("prompt"), written.map { it.getString("type") })
        assertEquals("list files", written.last().getString("message"))
        val events =
            listOf(
                """{"id":"v1","type":"response","command":"prompt","success":true,"data":{"disposition":"started"}}""",
                """{"type":"message_update","assistantMessageEvent":{"type":"thinking_delta","contentIndex":0,"delta":"hmm"}}""",
                """{"type":"tool_execution_start","toolCallId":"c1","toolName":"bash","args":{"command":"ls"}}""",
                """{"type":"tool_execution_start","toolCallId":"c2","toolName":"read","args":{"path":"w/a.png"}}""",
                """{"type":"message_update","assistantMessageEvent":{"type":"text_delta","contentIndex":1,"delta":"One file."}}""",
                """{"type":"message_end","message":{"role":"assistant","content":[],"stopReason":"stop"}}""",
                """{"type":"agent_settled","aborted":false}""",
            ).flatMap(link::read)
        assertEquals(
            listOf(
                LinkEvent.Working,
                LinkEvent.Step(Act(Act.Verb.Run, "ls")),
                LinkEvent.Working,
                LinkEvent.Step(Act(Act.Verb.Read, "a.png"), listOf("/root/w/a.png")),
                LinkEvent.Text("One file."),
                LinkEvent.Done(),
            ),
            events,
        )
        assertEquals(listOf("get_state", "prompt"), written.drop(1).map { it.getString("type") })
        assertEquals("and then?", written.last().getString("message"))
        assertEquals(
            listOf(LinkEvent.Session("/root/.pi/agent/sessions/x/s.jsonl")),
            link.read("""{"id":"v2","type":"response","command":"get_state","success":true,"data":{"sessionFile":"/root/.pi/agent/sessions/x/s.jsonl","messageCount":4}}"""),
        )
        link.cancel()
        assertEquals("abort", written.last().getString("type"))
        assertEquals(listOf(LinkEvent.Done(cancelled = true, stopped = true)), link.read("""{"type":"agent_settled","aborted":true}"""))
        link.read("""{"type":"extension_ui_request","id":"u1","method":"confirm","title":"Sure?"}""")
        assertTrue(written.last().getBoolean("cancelled"))
        assertFalse(link.answer("x", true, false, null))
    }

    @Test fun piFailsAndResumes() {
        val link = PiLink(write, LAUNCHER_VOICE)
        link.open(null)
        link.prompt("hi")
        assertEquals(
            listOf(LinkEvent.Done(error = "No API key found for the selected model.")),
            link.read("""{"id":"v1","type":"response","command":"prompt","success":false,"error":"No API key found for the selected model.\n\nUse /login to log into a provider."}"""),
        )
        link.prompt("again")
        link.read("""{"id":"v3","type":"response","command":"prompt","success":true,"data":{"disposition":"started"}}""")
        link.read("""{"type":"message_end","message":{"role":"assistant","content":[],"stopReason":"error","errorMessage":"404: model not found"}}""")
        assertEquals(listOf(LinkEvent.Retrying("529 overloaded")), link.read("""{"type":"auto_retry_start","attempt":1,"errorMessage":"529 overloaded"}"""))
        assertEquals(listOf(LinkEvent.Done(error = "404: model not found")), link.read("""{"type":"agent_settled","aborted":false}"""))

        written.clear()
        val resumed = PiLink(write, LAUNCHER_VOICE)
        assertTrue(resumed.open("/s/old.jsonl").isEmpty())
        assertEquals("/s/old.jsonl", written.single().getString("sessionPath"))
        assertTrue(resumed.read("""{"id":"v1","type":"response","command":"switch_session","success":true,"data":{"cancelled":false}}""").isEmpty())
        assertEquals(
            listOf(LinkEvent.ResumeFailed, LinkEvent.Ready),
            resumed.read("""{"id":"v2","type":"response","command":"get_state","success":true,"data":{"messageCount":0}}"""),
        )
        val failed = PiLink(write, LAUNCHER_VOICE)
        failed.open("/nope/x.jsonl")
        assertEquals(
            listOf(LinkEvent.ResumeFailed, LinkEvent.Ready),
            failed.read("""{"id":"v1","type":"response","command":"switch_session","success":false,"error":"ENOENT"}"""),
        )
    }

    @Test fun alwaysCoversEachProgram() {
        val always = setOf(Steps.alwaysKey("Bash", "cd ~/w && curl -s x | head -c 3; echo"))
        assertEquals(setOf("cd", "curl", "head", "echo"), Steps.programs("cd ~/w && curl -s x | head -c 3; echo"))
        assertTrue(Steps.covered(Steps.alwaysKey("Bash", "curl y | head"), always))
        assertFalse(Steps.covered(Steps.alwaysKey("Bash", "cd w && rm -rf build"), always))
        assertFalse(Steps.covered(Steps.alwaysKey("Bash", "FOO=1 cd x; echo $(whoami)"), always))
    }

    @Test fun aLineThatIsntJsonIsDroppedBeforeTheLinkSeesIt() {
        assertEquals(null, AgentLink.parse("Loading model..."))
        assertTrue(ClaudeLink(write, LAUNCHER_VOICE).read("Loading model...").isEmpty())
    }
}
