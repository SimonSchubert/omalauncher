package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.OwlKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinnedAppTest {
    private fun spec(file: String, kind: OwlKind) = WidgetSpec(File(file), file.removeSuffix(".owl"), 1, 0, null, kind = kind)

    @Test fun aPinnedOwlAppFindsItsFile() {
        val app = spec("hacker-news.owl", OwlKind.App)
        assertEquals(app, listOf(spec("clock.owl", OwlKind.Widget), app).app("hacker-news.owl"))
    }

    @Test fun aPinnedOwlAppThatIsGoneFindsNothing() {
        assertNull(listOf(spec("other.owl", OwlKind.App)).app("gone.owl"))
    }

    @Test fun aFileThatIsNoLongerAnAppFindsNothing() {
        assertNull(listOf(spec("hacker-news.owl", OwlKind.Widget)).app("hacker-news.owl"))
    }
}
