package dev.omalauncher.widgets.runtime

import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.WNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.Collections

class FrozenInstanceTest {
    private val called = Collections.synchronizedList(ArrayList<String>())

    private val services =
        Proxy.newProxyInstance(Services::class.java.classLoader, arrayOf(Services::class.java)) { _, method, _ ->
            called += method.name
            null
        } as Services

    private val program =
        Compiler.compile(
            "widget \"t\" {\n meta { owl: 21 }\n source w = http(\"https://example.com/w\") every 1s json\n source now = clock\n" +
                " source up = cmd(\"uptime\") every 1s\n state n = 1\n let warm = w.temp + n\n on w first { n = 50 }\n" +
                " Text { text: warm; onTap: { n = 7; post(\"https://example.com\", \"x\"); run(\"rm x\"); copy(\"x\"); refresh() } }\n}",
        )

    private fun WidgetInstance.shown() = (program.root.single() as WNode.Element).props.getValue("text").invoke(root)

    @Test fun showsWhatWasRecordedAndAsksForNothing() =
        runBlocking {
            val saved = (Json.parse("{\"w\":{\"temp\":20},\"now\":1792231445,\"n\":3,\"warm\":99,\"gone\":1}") as Obj).fields
            val w = WidgetInstance(program, services, { called += it }, recorded = saved)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            w.start(scope) { true }
            delay(300)
            assertEquals("a let is worked out, never read from the file", Num(23.0), w.shown())
            (program.root.single() as WNode.Element).handlers.getValue("onTap").run(w.root, listOf(Num(0.0), Num(0.0)))
            delay(100)
            scope.cancel()
            assertEquals(emptyList<String>(), called)
        }

    @Test fun aLiveOneStillFetches() =
        runBlocking {
            val w = WidgetInstance(program, services, {})
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            w.start(scope) { true }
            delay(300)
            scope.cancel()
            assert("http" in called || "cmd" in called) { called }
        }
}
