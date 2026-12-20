package dev.omalauncher.pp.widgets.render

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ShaderGuardTest {
    @get:Rule val dir = TemporaryFolder()

    private val file by lazy { File(dir.root, "shader-guard.json") }

    private fun start(
        pid: Int,
        system: String = "one",
        crashed: Set<Int> = emptySet(),
    ) = ShaderGuard(file, system, pid) { it in crashed }

    @Test fun `only the shader whose first draw crashed stays off, also after later starts`() {
        start(1).run {
            startDrawing("good")
            drawn("good")
            startDrawing("bad")
        }
        start(2, crashed = setOf(1)).run {
            assertTrue(blocks("bad"))
            assertFalse(blocks("good"))
            startDrawing("good")
            drawn("good")
        }
        assertTrue(start(3).blocks("bad"))
    }

    @Test fun `a launcher that was killed or updated during a first draw blocks nothing`() {
        start(1).startDrawing("slow")
        assertFalse(start(2).blocks("slow"))
        assertFalse(start(3, crashed = setOf(1, 2)).blocks("slow"))
    }

    @Test fun `a crash after the shader was drawn doesn't block it`() {
        start(1).run {
            startDrawing("fine")
            drawn("fine")
        }
        assertFalse(start(2, crashed = setOf(1)).blocks("fine"))
    }

    @Test fun `a system update gives blocked shaders another try`() {
        start(1).startDrawing("bad")
        assertTrue(start(2, crashed = setOf(1)).blocks("bad"))
        assertFalse(start(3, system = "two").blocks("bad"))
    }

    @Test fun `a shader is written down once per process`() {
        val guard = start(1)
        assertTrue(guard.startDrawing("a"))
        assertFalse(guard.startDrawing("a"))
        guard.drawn("a")
        assertFalse(guard.startDrawing("a"))
    }

    @Test fun `an unreadable file is the same as none`() {
        file.writeText("{")
        assertFalse(start(1).blocks("a"))
    }
}
