package dev.omalauncher.pp.ui

import dev.omalauncher.pp.graphics.PixelIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PixelIconsTest {
    private val icons = PixelIcons.parse(File("src/main/assets/pixel-icons.txt").readText())

    @Test fun everyIconIsSquare() {
        for ((name, art) in icons) assertTrue(name, art.cells in setOf(20, 40) && art.rows.all { it.length == art.cells })
    }

    @Test fun everyIconTheAppNamesExists() {
        val sources = File("src/main/kotlin").walk().filter { it.extension == "kt" }.map { it.readText() }
        val named = Regex("""rememberPixelPainter\("([a-z-]+)"\)|Mark\("[^"]*", "([a-z-]+)"|SmoothIcons\.\w+, "([a-z-]+)"""")
        val used = sources.flatMap { named.findAll(it) }.map { m -> m.groupValues.drop(1).first { it.isNotEmpty() } }.toSet() + Glyph.PIXEL.values
        assertTrue(used.size > 20)
        assertEquals(emptySet<String>(), used - icons.keys)
    }

    @Test fun everyIconAStockWidgetNamesExists() {
        val named = Regex(""""pixel:([a-z-]+)"""")
        val used = File("src/main/assets/widgets").walk().filter { it.extension == "owl" }.flatMap { named.findAll(it.readText()) }.map { it.groupValues[1] }.toSet()
        assertTrue(used.size > 10)
        assertEquals(emptySet<String>(), used - icons.keys)
    }

    @Test fun cellsAreAllTheSameSizeNearTheAskedSize() {
        val edges = icons.getValue("gear").edges(58f)
        assertEquals(setOf(3), edges.toList().zipWithNext { a, b -> b - a }.toSet())
        assertEquals(60, edges.last() - edges.first())
    }

    @Test fun cellsFillTheSizeWhenWholeOnesWouldBeFarOff() {
        val edges = icons.getValue("github").edges(58f)
        assertEquals(0, edges.first())
        assertEquals(58, edges.last())
    }
}
