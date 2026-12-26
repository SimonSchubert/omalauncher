package dev.omalauncher.pp.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerIconsTest {
    private fun decoded(toml: String) = StyleFile.decode(Toml.parse(toml))

    private fun mono(
        home: Boolean,
        drawer: String,
    ) = monochromeDrawerIcons(Style().with(Style.MONOCHROME_ICONS, home).with(ForkStyle.ICON_DRAWER, drawer))

    @Test fun followsHomeOrItsOwn() {
        for (home in listOf(true, false)) {
            assertEquals(home, mono(home, "home"))
            assertFalse(mono(home, "colored"))
            assertTrue(mono(home, "monochrome"))
        }
    }

    @Test fun installsWithoutTheKeyLookAsBefore() {
        for (home in listOf(true, false)) {
            val style = decoded("version = 1\n[icons]\nmonochrome = $home\n").style
            assertEquals("home", style[ForkStyle.ICON_DRAWER])
            assertEquals(home, monochromeDrawerIcons(style))
        }
    }

    @Test fun refusesAnUnknownValue() {
        val read = decoded("[icons]\nmonochrome = true\ndrawer = \"sepia\"\n")
        assertEquals(1, read.problems.size)
        assertTrue(read.problems.single(), read.problems.single().startsWith("icons.drawer: takes "))
        assertTrue(monochromeDrawerIcons(read.style))
    }

    @Test fun keptWhenTheFileIsWritten() {
        val table = Toml.parse("version = 1\n[icons]\nmonochrome = true\ndrawer = \"colored\"\n")
        val style = StyleFile.decode(table).style
        val written = decoded(Toml.write(StyleFile.encode(table, style)))
        assertEquals(emptyList<String>(), written.problems)
        assertTrue(written.style[Style.MONOCHROME_ICONS])
        assertEquals("colored", written.style[ForkStyle.ICON_DRAWER])
    }

    @Test fun defaultsListItAfterMonochrome() {
        val keys = StyleFile.ALL.map { it.key }
        assertEquals(keys.indexOf("icons.monochrome") + 1, keys.indexOf("icons.drawer"))
    }
}
