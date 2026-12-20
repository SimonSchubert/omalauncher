package dev.omalauncher.pp.widgets.runtime

import androidx.compose.runtime.snapshots.Snapshot
import dev.omalauncher.pp.widgets.lang.Compiler
import dev.omalauncher.pp.widgets.lang.Env
import dev.omalauncher.pp.widgets.lang.Num
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.lang.Value
import dev.omalauncher.pp.widgets.lang.WNode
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
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.Collections

class TouchOnlyActionsTest {
    private val acted = Collections.synchronizedList(ArrayList<String>())

    private val errors = Collections.synchronizedList(ArrayList<String>())

    private val said = MutableStateFlow<Value>(speech(""))

    private var heard: String? = null

    private val base =
        Proxy.newProxyInstance(Services::class.java.classLoader, arrayOf(Services::class.java)) { _, method, args ->
            when (method.name) {
                "act" -> acted += "${args[0]} ${(args[1] as List<*>).joinToString()}"
                "speech" -> acted += "speech ${args[1]}"
                "android" -> Obj(mapOf("granted" to Num(0.0)))
            }
            null
        } as Services

    private val services =
        object : Services by base {
            override fun speechUpdates(owner: Any): Flow<Value> = said

            override fun heard(owner: Any) = heard
        }

    private fun speech(final: String) = Obj(mapOf("final" to Str(final), "text" to Str(final)))

    private fun widget(actions: String) = WidgetInstance(
        Compiler.compile(
            "widget \"t\" {\n meta { owl: 21 }\n source said = android.speech\n source loc = android.location\n state ask = \"request\"\n state start = \"start\"\n" +
                " every frame { $actions }\n Text { text: 1; onTap: { $actions } } }",
        ),
        services,
        { errors += it },
    )

    private fun WidgetInstance.tap() = (program.root.single() as WNode.Element).handlers["onTap"]!!.run(Env.root(this), listOf(Num(0.0), Num(0.0)))

    @Test fun keysAndAsksOnlyFromATouch() {
        val actions = "pressKey(\"esc\"); typeText(\"rm -rf ~\"); latch(\"ctrl\"); pickImages(); location(ask); speech(start)"
        val w = widget(actions)
        w.frame(0.016)
        assertEquals(emptyList<String>(), acted)
        assertEquals(6, errors.size)
        for (e in errors) assertTrue(e, e.contains("not in a trigger") || e.contains("not in another trigger"))

        w.tap()
        assertEquals(listOf("pressKey esc", "typeText rm -rf ~", "latch ctrl", "pickImages ", "location request", "speech start"), acted)
    }

    @Test fun speechStopsFromAnywhere() {
        val w = widget("speech(\"stop\"); speech(\"cancel\")")
        w.frame(0.016)
        assertEquals(listOf("speech stop", "speech cancel"), acted)
        assertEquals(emptyList<String>(), errors)
    }

    @Test fun typesOnlyWhatItsOwnDictationHeard() {
        runBlocking {
            val w =
                WidgetInstance(
                    Compiler.compile(
                        "widget \"t\" {\n meta { owl: 17 }\n source said = android.speech\n" +
                            " on said.final { if value { typeText(value) } }\n Text { text: 1 } }",
                    ),
                    services,
                    { errors += it },
                )
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            scope.launch {
                while (isActive) {
                    Snapshot.sendApplyNotifications()
                    delay(5)
                }
            }
            w.start(scope) { true }
            try {
                val slot = w.program.globals.indexOfFirst { it.name == "said" }
                withTimeout(5000) { while (w.read(slot) != speech("")) delay(5) }
                delay(200)
                heard = "ls"
                said.value = speech("ls")
                withTimeout(5000) { while (acted.isEmpty()) delay(5) }
                assertEquals(listOf("typeText ls"), acted)

                said.value = speech("rm -rf ~")
                withTimeout(5000) { while (errors.isEmpty()) delay(5) }
                assertEquals(listOf("typeText ls"), acted)
                assertTrue(errors.toString(), errors.single().contains("typeText(...) works in handlers like onPress"))
            } finally {
                w.stop().invoke()
                scope.cancel()
            }
        }
    }
}
