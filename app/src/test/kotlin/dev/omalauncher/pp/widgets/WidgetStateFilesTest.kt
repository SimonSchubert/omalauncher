package dev.omalauncher.pp.widgets

import dev.omalauncher.pp.widgets.lang.Compiler
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Str
import dev.omalauncher.pp.widgets.runtime.Services
import dev.omalauncher.pp.widgets.runtime.WidgetInstance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy

class WidgetStateFilesTest {
    @get:Rule val dir = TemporaryFolder()

    private val program =
        Compiler.compile(
            "widget \"pc\" {\n meta { owl: 12 }\n state token = null secret\n state note = \"\" persist\n" +
                " source s = http(\"https://pc.test/a\", {Authorization: \"Bearer ${'$'}{token}\"})\n Text { text: note } }",
        )

    private val services =
        Proxy.newProxyInstance(Services::class.java.classLoader, arrayOf(Services::class.java)) { _, method, args ->
            when (method.name) {
                "seal", "unseal" -> (args[0] as ByteArray).reversedArray()
                else -> null
            }
        } as Services

    private val name = "pc.owl"

    private val files by lazy { WidgetStateFiles(File(dir.root, "state"), File(dir.root, "picked"), File(dir.root, "aside"), CoroutineScope(SupervisorJob())) }

    private fun reloaded(errors: MutableList<String> = ArrayList()): WidgetInstance {
        val kept =
            runBlocking {
                files.settled()
                files.kept(program, services, name)
            }
        return WidgetInstance(program, services, { errors += it }, files.saved(name), files.sealed(name), pickedDir = files.picked(name), kept = kept, writer = files.writer)
    }

    private fun WidgetInstance.value(state: String) = read(program.globals.indexOfFirst { it.name == state })

    private fun WidgetInstance.type(
        state: String,
        text: String,
    ) = write(program.globals.indexOfFirst { it.name == state }, Str(text))

    @Test fun savedStateSurvivesAReload() {
        val a = reloaded()
        a.type("note", "milk")
        a.type("token", "s3cr3t")
        files.stop(a)
        val b = reloaded()
        assertEquals(Str("milk"), b.value("note"))
        assertEquals(Str("s3cr3t"), b.value("token"))
    }

    @Test fun forgetAfterStopLeavesNoStateBehind() {
        val a = reloaded()
        a.type("note", "milk")
        a.type("token", "s3cr3t")
        files.picked(name).mkdirs()
        files.stop(a)
        files.forget(name)
        runBlocking { files.settled() }
        assertFalse(files.saved(name).exists())
        assertFalse(files.sealed(name).exists())
        assertFalse(files.picked(name).exists())
        assertEquals(Null, reloaded().value("token"))
    }

    @Test fun stateSetAsideComesBackAfterForgetting() {
        val a = reloaded()
        a.type("note", "milk")
        a.type("token", "s3cr3t")
        files.picked(name).apply { mkdirs() }.resolve("photo").writeText("x")
        files.stop(a)
        files.setAside(name)
        files.forget(name)
        runBlocking { files.settled() }
        assertFalse(files.saved(name).exists())
        assertFalse(files.sealed(name).exists())
        files.takeBack(name)
        val b = reloaded()
        assertEquals(Str("milk"), b.value("note"))
        assertEquals(Str("s3cr3t"), b.value("token"))
        assertEquals("x", files.picked(name).resolve("photo").readText())
        assertFalse(File(dir.root, "aside").exists())
    }

    @Test fun droppedStateIsGone() {
        val a = reloaded()
        a.type("token", "s3cr3t")
        files.stop(a)
        files.setAside(name)
        files.dropAside()
        files.takeBack(name)
        assertEquals(Null, reloaded().value("token"))
    }

    @Test fun anUnreadableSecretIsKept() {
        files.sealed(name).apply { parentFile!!.mkdirs() }.writeBytes(byteArrayOf(1, 2, 3))
        val errors = ArrayList<String>()
        files.stop(reloaded(errors))
        runBlocking { files.settled() }
        assertTrue(files.sealed(name).isFile)
        assertTrue(errors.toString(), errors.single().contains("couldn't read the secrets"))
    }
}
