package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.Budget
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Env
import dev.omalauncher.widgets.lang.Global
import dev.omalauncher.widgets.lang.Host
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DrawerWebSearchTest {
    private val drawer = Compiler.compile(File("src/main/assets/widgets/drawer.owl").readText(), "en")

    private inner class Drawer(
        private val typed: String,
        private val linux: Boolean = true,
        vararg states: Pair<String, Value>,
    ) : Host {
        val acted = ArrayList<String>()
        private val slots = Array<Value>(drawer.globals.size) { Null }
        override val budget = Budget()

        init {
            drawer.globals.forEachIndexed { i, g -> if (g is Global.State) slots[i] = g.init(Env.root(this)) }
            set("d", Obj(mapOf("apps" to Lst(emptyList()), "work" to Null)))
            set("ag", Obj(mapOf("default" to Null)))
            states.forEach { (name, value) -> set(name, value) }
        }

        private fun set(
            name: String,
            value: Value,
        ) {
            slots[drawer.globals.indexOfFirst { it.name == name }.also { check(it >= 0) { "drawer.owl has no $name" } }] = value
        }

        override fun read(slot: Int) = (drawer.globals[slot] as? Global.Let)?.value?.invoke(Env.root(this)) ?: slots[slot]

        override fun write(
            slot: Int,
            value: Value,
        ) {
            slots[slot] = value
        }

        override fun tile(name: String): Value = when (name) {
            "query" -> Str(typed)
            "linux" -> Num(if (linux) 1.0 else 0.0)
            else -> Null
        }

        override fun theme(name: String): Int? = null

        override fun time() = 0.0

        override fun act(
            name: String,
            args: List<Value>,
        ) {
            acted += "$name ${args.joinToString()}"
        }

        fun hint() = drawer.enter!!(Env.root(this)).toString()

        fun enter(): List<String> {
            drawer.onSubmit!!.run(Env.root(this), listOf(Str(typed)))
            return acted
        }
    }

    private val web = "web" to Num(1.0)
    private val direct = "direct" to Num(1.0)

    @Test fun enterAsksTheAgentUntilTheWebIsPicked() {
        assertEquals("⏎ ask", Drawer("owls").hint())
        assertEquals(listOf("ask owls"), Drawer("owls").enter())
        assertEquals("⏎ web", Drawer("owls", states = arrayOf(web)).hint())
    }

    @Test fun webSearchEncodesWhatIsTyped() {
        val url = "https://duckduckgo.com/?q=a%26b%20%C3%B1"
        assertEquals(listOf("share $url"), Drawer(" a&b ñ ", states = arrayOf(web)).enter())
        assertEquals(listOf("url $url"), Drawer(" a&b ñ ", states = arrayOf(web, direct)).enter())
    }

    @Test fun webSearchNeedsNoLinux() {
        assertEquals(listOf("launcher linux"), Drawer("owls", linux = false).enter())
        assertEquals(listOf("url https://www.bing.com/search?q=owls"), Drawer("owls", linux = false, web, direct, "engine" to Str("bing")).enter())
    }

    @Test fun anEngineThatIsGoneFallsBackToTheFirst() {
        assertEquals(listOf("url https://duckduckgo.com/?q=owls"), Drawer("owls", states = arrayOf(web, direct, "engine" to Str("gone"))).enter())
    }

    @Test fun anEmptyBarSearchesNothing() {
        assertEquals("", Drawer(" ", states = arrayOf(web)).hint())
        assertEquals(emptyList<String>(), Drawer(" ", states = arrayOf(web)).enter())
    }
}
