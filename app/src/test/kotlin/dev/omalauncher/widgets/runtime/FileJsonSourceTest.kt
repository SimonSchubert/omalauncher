package dev.omalauncher.widgets.runtime

import androidx.compose.runtime.snapshots.Snapshot
import dev.omalauncher.widgets.WidgetChecks
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import java.util.Collections

class FileJsonSourceTest {
    @get:Rule val dir = TemporaryFolder()

    private val program =
        Compiler.compile(
            """
            widget "data" {
              meta { owl: 5 }
              source data = file("~/.cache/data.json") json optional
              Text { text: "x" }
            }
            """.trimIndent(),
        )

    private val base = Proxy.newProxyInstance(Services::class.java.classLoader, arrayOf(Services::class.java)) { _, _, _ -> null } as Services

    private fun run(
        initial: String,
        linux: Boolean = true,
        onError: (String) -> Unit = {},
        onRetract: (String) -> Unit = {},
        body: suspend (WidgetInstance, MutableStateFlow<String>) -> Unit,
    ) = runBlocking {
        val values = MutableStateFlow(initial)
        val services =
            object : Services by base {
                override fun fileUpdates(path: String): Flow<String> = values
            }
        val w = WidgetInstance(program, services, onError, onRetract = onRetract, linux = { linux })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            while (isActive) {
                Snapshot.sendApplyNotifications()
                delay(5)
            }
        }
        w.start(scope) { true }
        try {
            body(w, values)
        } finally {
            w.stop().invoke()
            scope.cancel()
        }
    }

    private suspend fun await(condition: () -> Boolean) {
        withTimeout(5_000) { while (!condition()) delay(10) }
    }

    @Test fun malformedJsonKeepsLastGoodValueAndReportsError() {
        val errors = Collections.synchronizedList(ArrayList<String>())
        val retracted = Collections.synchronizedList(ArrayList<String>())
        val first = Json.parse("""{"field":"first","n":1}""")
        val third = Json.parse("""{"field":"third","n":3}""")
        run("""{"field":"first","n":1}""", onError = { errors += it }, onRetract = { retracted += it }) { w, values ->
            await { w.read(0) == first }
            values.value = "{\n  \"field\":\n}"
            await { errors.isNotEmpty() }
            assertEquals(first, w.read(0))
            assertTrue(w.loaded())
            val message = errors.single()
            assertTrue(message, message.startsWith("data: invalid JSON at line 3:1:"))
            values.value = """{"field":"third","n":3}"""
            await { w.read(0) == third }
            assertEquals(listOf(message), retracted.toList())
            values.value = "{"
            await { errors.any { it != message } }
            val second = errors.last()
            assertTrue(second, second.startsWith("data: invalid JSON at line 1:2:"))
            values.value = ""
            await { w.read(0) == Str("") }
            assertEquals(listOf(message, second), retracted.toList())
        }
    }

    @Test fun coldStartMalformedJsonStaysNullAndLoads() {
        val errors = Collections.synchronizedList(ArrayList<String>())
        run("{bad", onError = { errors += it }) { w, _ ->
            await { errors.isNotEmpty() }
            assertEquals(Null, w.read(0))
            assertTrue(errors.single(), errors.single().startsWith("data: invalid JSON at line 1:2:"))
            assertTrue(w.loaded())
        }
    }

    @Test fun optionalFileDoesNotRunWithoutLinux() {
        val errors = Collections.synchronizedList(ArrayList<String>())
        run("""{"field":"x"}""", linux = false, onError = { errors += it }) { w, values ->
            delay(150)
            values.value = "not json"
            delay(150)
            assertEquals(Null, w.read(0))
            assertTrue(errors.toString(), errors.isEmpty())
        }
    }

    @Test fun malformedJsonIsWrittenToTheErrorFile() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val checks = WidgetChecks(dir.root, scope)
        val widget = File(dir.root, "data.owl")
        val errors = File(dir.root, ".errors/data.owl.txt")
        try {
            run("{bad", onError = { checks.error(widget, it, append = true) }, onRetract = { checks.retract(widget, it) }) { w, values ->
                await { errors.isFile && errors.readText().contains("runtime: data: invalid JSON at line 1:2: expected key") }
                values.value = "{}"
                await { !errors.exists() }
                assertEquals(Json.parse("{}"), w.read(0))
            }
        } finally {
            scope.cancel()
        }
    }
}
