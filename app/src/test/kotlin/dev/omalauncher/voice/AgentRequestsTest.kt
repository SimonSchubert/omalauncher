package dev.omalauncher.voice

import dev.omalauncher.LAUNCHER_VOICE
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRequestsTest {
    private val written = ArrayList<JSONObject>()
    private val write: (String) -> Unit = { written += JSONObject(it) }

    private fun acp(): AcpLink {
        val link = AcpLink(write, LAUNCHER_VOICE, "agent acp")
        link.open(null)
        link.read("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":1}}""")
        link.read("""{"jsonrpc":"2.0","id":2,"result":{"sessionId":"s1"}}""")
        return link
    }

    private fun AcpLink.update(update: String) = read("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"s1","update":$update}}""")

    private val approval = """[{"optionId":"once","kind":"allow_once"},{"optionId":"always","kind":"allow_always"},{"optionId":"no","kind":"reject_once"}]"""

    private fun AcpLink.permission(
        id: Int,
        call: String,
        options: String = approval,
    ) = read("""{"jsonrpc":"2.0","id":$id,"method":"session/request_permission","params":{"sessionId":"s1","toolCall":$call,"options":$options}}""")

    private fun AcpLink.form(
        properties: String,
        message: String = "Which theme?",
    ) = read("""{"jsonrpc":"2.0","id":5,"method":"elicitation/create","params":{"sessionId":"s1","mode":"form","message":"$message","requestedSchema":{"type":"object","properties":$properties}}}""")

    private fun result() = written.last().getJSONObject("result")

    private fun outcome() = result().getJSONObject("outcome")

    private fun allowed(
        first: LinkEvent.Ask,
        then: LinkEvent.Ask,
    ) = Steps.covered(then.key, setOfNotNull(first.key))

    @Test fun kimisRequestIsReadTogetherWithItsToolCall() {
        val link = acp()
        link.update("""{"sessionUpdate":"tool_call","toolCallId":"t1","title":"Read","kind":"read","rawInput":{"path":"/root/a.txt"}}""")
        link.update("""{"sessionUpdate":"tool_call","toolCallId":"t2","title":"Bash","kind":"other"}""")
        link.update("""{"sessionUpdate":"tool_call_update","toolCallId":"t2","title":null,"kind":"execute","rawInput":{"command":"rm -rf b"}}""")
        val read = link.permission(7, """{"toolCallId":"t1","title":"Read"}""").single() as LinkEvent.Ask
        val run = link.permission(8, """{"toolCallId":"t2","title":"Bash"}""").single() as LinkEvent.Ask
        assertEquals(LinkEvent.Ask("p7", Act(Act.Verb.Read, "a.txt"), "/root/a.txt", "acp:read"), read)
        assertEquals(LinkEvent.Ask("p8", Act(Act.Verb.Run, "rm -rf b"), "rm -rf b", "Bash:rm"), run)
        assertFalse(allowed(read, run))
    }

    @Test fun alwaysNeedsToKnowWhatItAllows() {
        val link = acp()
        val bare = link.permission(7, """{"toolCallId":"x","title":"Bash","content":[{"type":"content","content":{"type":"text","text":"rm -rf b"}}]}""").single() as LinkEvent.Ask
        assertNull(bare.key)
        assertEquals("rm -rf b", bare.detail)
        assertFalse(allowed(bare, bare))
        val long = "`" + "x".repeat(70) + "`"
        val cursor = link.permission(8, """{"toolCallId":"y","title":"$long","kind":"execute"}""").single() as LinkEvent.Ask
        assertNull(cursor.key)
        assertEquals("the whole command is shown", long, cursor.detail)
        assertNull((link.permission(9, """{"toolCallId":"z","title":"server: tool","kind":"other","rawInput":{"a":1}}""").single() as LinkEvent.Ask).key)
        val omp = link.permission(10, """{"toolCallId":"o","rawInput":{"command":"ls"}}""").single() as LinkEvent.Ask
        assertEquals(LinkEvent.Ask("p10", Act(Act.Verb.Run, "ls"), "ls", "Bash:ls"), omp)
        assertEquals("acp:tool:mcp__a__b", (link.permission(11, """{"toolCallId":"q","title":"b","kind":"other","_meta":{"toolName":"mcp__a__b"}}""").single() as LinkEvent.Ask).key)
    }

    @Test fun aStoppedTurnsEndIsntTheNextOnes() {
        val link = acp()
        link.prompt("first")
        link.permission(7, """{"toolCallId":"a","kind":"edit"}""")
        link.cancel()
        assertEquals("session/cancel", written[written.size - 2].getString("method"))
        assertEquals("cancelled", outcome().getString("outcome"))
        link.prompt("second")
        assertTrue(link.update("""{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"late"}}""").isEmpty())
        assertTrue(link.permission(8, """{"toolCallId":"b","kind":"edit"}""").isEmpty())
        assertEquals("cancelled", outcome().getString("outcome"))
        assertEquals(listOf(LinkEvent.Done(cancelled = true, stopped = true)), link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"cancelled"}}"""))
        assertEquals("session/prompt", written.last().getString("method"))
        assertEquals(listOf(LinkEvent.Text("new")), link.update("""{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"new"}}"""))
        assertEquals(listOf(LinkEvent.Done()), link.read("""{"jsonrpc":"2.0","id":4,"result":{"stopReason":"end_turn"}}"""))
    }

    @Test fun claudesInterruptedTurnIsStoppedNotFailed() {
        val link = ClaudeLink(write, LAUNCHER_VOICE)
        link.prompt("first")
        link.cancel()
        val stop = written.last()
        assertTrue(stop.getJSONObject("request").getBoolean("cancel_queued"))
        link.prompt("second")
        fun text(t: String) = link.read("""{"type":"stream_event","event":{"type":"content_block_delta","delta":{"type":"text_delta","text":"$t"}},"parent_tool_use_id":null}""")
        assertTrue(text("late").isEmpty())
        link.read("""{"type":"control_response","response":{"subtype":"success","request_id":"${stop.getString("request_id")}","response":{"still_queued":[]}}}""")
        assertEquals(
            listOf(LinkEvent.Done(cancelled = true, stopped = true)),
            link.read("""{"type":"result","subtype":"error_during_execution","is_error":true,"terminal_reason":"aborted_streaming"}"""),
        )
        assertEquals(listOf(LinkEvent.Text("new")), text("new"))
        assertEquals(listOf(LinkEvent.Done()), link.read("""{"type":"result","subtype":"success","is_error":false,"terminal_reason":"completed"}"""))
        assertEquals(
            "one nobody stopped still ends its own turn",
            listOf(LinkEvent.Done(cancelled = true)),
            link.read("""{"type":"result","subtype":"error_during_execution","is_error":true,"terminal_reason":"aborted_tools"}"""),
        )
    }

    @Test fun codexStoppedBeforeItsTurnHasAnId() {
        val link = CodexLink(write, LAUNCHER_VOICE)
        link.open(null)
        link.read("""{"id":1,"result":{}}""")
        link.read("""{"id":2,"result":{"thread":{"id":"t1"}}}""")
        link.prompt("go")
        link.cancel()
        assertEquals("turn/start", written.last().getString("method"))
        link.read("""{"id":3,"result":{"turn":{"id":"u1"}}}""")
        assertEquals("turn/interrupt", written.last().getString("method"))
        assertEquals("u1", written.last().getJSONObject("params").getString("turnId"))
        assertTrue(link.read("""{"id":0,"method":"item/commandExecution/requestApproval","params":{"itemId":"c","command":"rm x"}}""").isEmpty())
        assertEquals("cancel", result().getString("decision"))
    }

    @Test fun piStoppedTurn() {
        val link = PiLink(write, LAUNCHER_VOICE)
        link.open(null)
        link.prompt("first")
        link.cancel()
        link.prompt("second")
        assertTrue(link.read("""{"type":"message_update","assistantMessageEvent":{"type":"text_delta","delta":"late"}}""").isEmpty())
        assertEquals(listOf(LinkEvent.Done(cancelled = true, stopped = true)), link.read("""{"type":"agent_settled","aborted":true}"""))
        assertEquals("second", written.last().getString("message"))
        assertEquals(listOf(LinkEvent.Done()), link.read("""{"type":"agent_settled","aborted":false}"""))
    }

    private val themes = """[{"const":"nord","title":"Nord (Recommended)"},{"const":"gruv","title":"Gruvbox"}]"""

    @Test fun aChoiceWithRoomForAnotherAnswer() {
        for (other in listOf("q0_custom", "q0__other")) {
            val link = acp()
            val form = """{"q0":{"type":"string","title":"Which theme?","oneOf":$themes},"$other":{"type":"string","title":"Other"}}"""
            assertEquals(listOf(LinkEvent.Question("q5", "Which theme?", listOf("Nord (Recommended)", "Gruvbox"))), link.form(form))
            assertEquals(emptyList<LinkEvent>(), link.answerQuestion("q5", "nord"))
            assertEquals("""{"q0":"nord"}""", result().getJSONObject("content").toString())
            link.form(form)
            assertEquals(emptyList<LinkEvent>(), link.answerQuestion("q5", "the dark one"))
            assertEquals("""{"$other":"the dark one"}""", result().getJSONObject("content").toString())
        }
        val link = acp()
        link.form("""{"a":{"type":"string","title":"Which theme?","oneOf":$themes},"b":{"type":"string","title":"Which theme? — Other"}}""")
        link.answerQuestion("q5", "purple")
        assertEquals("""{"b":"purple"}""", result().getJSONObject("content").toString())
    }

    @Test fun qwensStrictFormLeavesOtherWordsForTheNextPrompt() {
        val link = acp()
        val question = link.form("""{"q0":{"type":"string","title":"Theme","description":"Which theme?\nGruvbox: warm","oneOf":$themes}}""", "Please answer:").single() as LinkEvent.Question
        assertEquals("Please answer:\nWhich theme?", question.question)
        assertNull(link.answerQuestion("q5", "not nord"))
        assertEquals("decline", result().getString("action"))
    }

    @Test fun severalChoicesQuestionsAndYesOrNo() {
        val link = acp()
        val many = """{"type":"array","title":"Which?","items":{"anyOf":$themes}}"""
        link.form("""{"q0":$many}""")
        link.answerQuestion("q5", "Gruvbox, nord")
        assertEquals("""["gruv","nord"]""", result().getJSONObject("content").getJSONArray("q0").toString())

        assertEquals("One?", (link.form("""{"q1":{"type":"string","title":"A","oneOf":$themes},"q2":$many}""", "One?\\nTwo?").single() as LinkEvent.Question).question.lines().first())
        val before = written.size
        val second = link.answerQuestion("q5", "Gruvbox")!!.single() as LinkEvent.Question
        assertTrue(second.question.startsWith("Two?"))
        assertEquals("nothing is sent before the last answer", before, written.size)
        assertEquals(emptyList<LinkEvent>(), link.answerQuestion("q5", "nord"))
        assertEquals("gruv", result().getJSONObject("content").getString("q1"))

        val sure = link.form("""{"value":{"type":"boolean"}}""", "Sure?")
        assertEquals(listOf(LinkEvent.Question("q5", "Sure?", emptyList(), yesNo = true)), sure)
        link.answerQuestion("q5", "no")
        assertFalse(result().getJSONObject("content").getBoolean("value"))
    }

    @Test fun cursorAndCommandCodeAskQuestionsAsPermissions() {
        val link = acp()
        val options = """[{"optionId":"o0","name":"All of them","kind":"allow_once"},{"optionId":"o1","name":"Only logs","kind":"allow_once"},{"optionId":"skip","name":"Skip","kind":"reject_once"}]"""
        val call = """{"toolCallId":"q","title":"Clean up","kind":"other","content":[{"type":"content","content":{"type":"text","text":"Which files should I delete?"}}]}"""
        assertEquals(listOf(LinkEvent.Question("p7", "Clean up\nWhich files should I delete?", listOf("All of them", "Only logs", "Skip"))), link.permission(7, call, options))
        assertNull(link.answerQuestion("p7", "yes"))
        assertEquals("skip", outcome().getString("optionId"))
        link.permission(8, call, options)
        link.answerQuestion("p8", "only logs")
        assertEquals("o1", outcome().getString("optionId"))
    }

    @Test fun claudeAsksAQuestion() {
        val link = ClaudeLink(write, LAUNCHER_VOICE)
        val ask = """{"type":"control_request","request_id":"r1","request":{"subtype":"can_use_tool","tool_name":"AskUserQuestion","input":{"questions":[{"question":"Which theme?","header":"Theme","options":[{"label":"Nord"},{"label":"Gruvbox"}],"multiSelect":false}]}}}"""
        assertEquals(listOf(LinkEvent.Question("r1", "Which theme?", listOf("Nord", "Gruvbox"))), link.read(ask))
        link.answerQuestion("r1", "the dark one")
        val response = written.last().getJSONObject("response").getJSONObject("response")
        assertEquals("allow", response.getString("behavior"))
        assertEquals("the dark one", response.getJSONObject("updatedInput").getJSONObject("answers").getString("Which theme?"))
        assertTrue(response.getJSONObject("updatedInput").has("questions"))
        link.read(ask)
        link.answerQuestion("r1", null)
        assertEquals("deny", written.last().getJSONObject("response").getJSONObject("response").getString("behavior"))
    }

    @Test fun codexAsksAQuestion() {
        val link = CodexLink(write, LAUNCHER_VOICE)
        fun ask(more: String = "") = link.read("""{"id":4,"method":"item/tool/requestUserInput","params":{"questions":[{"id":"theme","header":"Theme","question":"Which theme?","options":[{"label":"Nord","description":""}]$more}]}}""")
        assertEquals(listOf(LinkEvent.Question("u4", "Which theme?", listOf("Nord"))), ask())
        link.answerQuestion("u4", "nord")
        assertEquals("""["Nord"]""", result().getJSONObject("answers").getJSONObject("theme").getJSONArray("answers").toString())
        assertTrue("a secret isn't said aloud", ask(""","isSecret":true""").isEmpty())
        assertEquals(-32601, written.last().getJSONObject("error").getInt("code"))
    }

    @Test fun aRequestTheAgentTakesBackIsWithdrawn() {
        val link = acp()
        link.prompt("go")
        link.permission(7, """{"toolCallId":"a","kind":"edit"}""")
        fun cancel(id: Int) = link.read("""{"jsonrpc":"2.0","method":"${'$'}/cancel_request","params":{"requestId":$id}}""")
        assertEquals(listOf(LinkEvent.Withdrawn("p7")), cancel(7))
        assertEquals("cancelled", outcome().getString("outcome"))
        val answered = written.size
        assertTrue(cancel(7).isEmpty())
        assertEquals("only one answer", answered, written.size)
        link.form("""{"a":{"type":"string"}}""")
        assertEquals(listOf(LinkEvent.Withdrawn("q5")), cancel(5))
        assertEquals("cancel", result().getString("action"))
        link.permission(9, """{"toolCallId":"c","kind":"edit"}""")
        assertEquals(listOf(LinkEvent.Withdrawn("p9"), LinkEvent.Done()), link.read("""{"jsonrpc":"2.0","id":3,"result":{"stopReason":"end_turn"}}"""))

        val claude = ClaudeLink(write, LAUNCHER_VOICE)
        claude.read("""{"type":"control_request","request_id":"r1","request":{"subtype":"can_use_tool","tool_name":"Bash","input":{"command":"ls"}}}""")
        assertEquals(listOf(LinkEvent.Withdrawn("r1")), claude.read("""{"type":"control_cancel_request","request_id":"r1"}"""))
        assertTrue(claude.read("""{"type":"control_cancel_request","request_id":"r1"}""").isEmpty())

        val codex = CodexLink(write, LAUNCHER_VOICE)
        codex.read("""{"id":0,"method":"item/commandExecution/requestApproval","params":{"itemId":"c","command":"rm x"}}""")
        assertEquals(listOf(LinkEvent.Withdrawn("c0")), codex.read("""{"method":"serverRequest/resolved","params":{"threadId":"t","requestId":0}}"""))
    }
}
