package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.linux.ShellResult
import dev.omalauncher.pp.widgets.render.EmbeddedBrowser
import dev.omalauncher.pp.widgets.render.EmbeddedTerminal
import dev.omalauncher.pp.widgets.lang.Compiler
import dev.omalauncher.pp.widgets.lang.Program
import dev.omalauncher.pp.widgets.lang.Value
import kotlinx.coroutines.flow.Flow
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WidgetInstanceBrowserTest {
    private class Pages : Services {
        val made = ArrayList<EmbeddedBrowser>()

        override fun browser(
            url: String?,
            js: Boolean,
            zoom: Double,
        ) = EmbeddedBrowser(null, url, js, zoom).also { made += it }

        override suspend fun cmd(
            command: String,
            timeoutSeconds: Int,
        ): ShellResult = error("no shell")

        override suspend fun http(
            url: String,
            headers: Map<String, String>,
            timeoutSeconds: Int,
            body: ByteArray?,
            method: String,
            pin: String?,
        ): ShellResult = error("no http")

        override fun run(
            command: String,
            done: (ShellResult?) -> Unit,
        ) = error("no run")

        override suspend fun stream(
            command: String,
            onLine: suspend (String) -> Unit,
        ) = error("no stream")

        override suspend fun android(name: String): Value = error("no android")

        override fun act(
            name: String,
            args: List<Value>,
            done: () -> Unit,
        ) = error("no act")

        override fun guestFile(path: String): File = error("no guest")

        override fun fileUpdates(path: String): Flow<String> = error("no files")

        override fun terminal(
            command: String?,
            fontSize: Double?,
        ): EmbeddedTerminal = error("no terminal")
    }

    private fun widget(errors: MutableList<String>): WidgetInstance =
        WidgetInstance(
            Program(
                name = "browser-test",
                meta = emptyMap(),
                level = Compiler.LEVEL,
                globals = emptyList(),
                triggers = emptyList(),
                commands = emptyList(),
                requires = emptyMap(),
                needsLinux = false,
                programs = emptySet(),
                animated = false,
                nodeCount = 0,
            ),
            Pages(),
            { errors += it },
        )

    @Test fun aNodeKeepsItsPageWhileItsValuesStayTheSame() {
        val errors = ArrayList<String>()
        val w = widget(errors)
        val a = Any()
        val b = Any()

        val first = w.browser(a, "https://a.example", false, 1.0)
        val second = w.browser(b, "https://b.example", false, 1.0)
        assertSame(first, w.browser(a, "https://a.example", false, 1.0))
        assertSame(second, w.browser(b, "https://b.example", false, 1.0))
        assertTrue(errors.isEmpty())
    }

    @Test fun aChangedUrlEndsTheOldPageWithoutCountingAsANewOne() {
        val errors = ArrayList<String>()
        val w = widget(errors)
        val a = Any()
        val b = Any()

        val first = w.browser(a, "https://a.example", false, 1.0)
        w.browser(b, "https://b.example", false, 1.0)
        assertNotSame(first, w.browser(a, "https://a2.example", false, 1.0))
        assertTrue(errors.isEmpty())
    }

    @Test fun stoppingClosesThemAllSoARerenderBuildsNewOnes() {
        val errors = ArrayList<String>()
        val w = widget(errors)
        val a = Any()

        val page = w.browser(a, "https://a.example", false, 1.0)
        w.stop().invoke()
        assertNotSame(page, w.browser(a, "https://a.example", false, 1.0))
        assertTrue(errors.isEmpty())
    }
}
