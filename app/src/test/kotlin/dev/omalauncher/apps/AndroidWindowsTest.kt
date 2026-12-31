package dev.omalauncher.apps

import android.content.ComponentName
import android.os.UserHandle
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.lang.OwlKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidWindowsTest {
    private val user =
        UserHandle::class.java.getDeclaredConstructor(android.os.Parcel::class.java).apply { isAccessible = true }.newInstance(null) as UserHandle

    private fun app(
        label: String = "App",
        profile: Long? = null,
    ) = AndroidApp(label, ComponentName("org.app", "org.app.$label"), user, profile)

    private fun specOf() = WidgetSpec(File("/data/widgets/notes.owl"), "notes", 0, 0, null, kind = OwlKind.App)

    private fun handlers(split: MutableList<String>, floated: MutableList<String>) =
        AppHandlers(
            launch = {},
            pin = {},
            info = {},
            split = { split += it.label },
            float = { floated += it.label },
            uninstall = {},
            uninstallLinux = { _, _ -> },
            remove = {},
            shortcuts = { error("no shortcuts") },
            edit = {},
            voice = {},
            share = {},
            removeOwl = {},
        )

    @Test fun aPersonalAndroidAppCanSplitAndFloat() {
        val words = AppHit.Android(app()).actionWords()
        assertTrue("split" in words)
        assertTrue("float" in words)
    }

    @Test fun aWorkAppCannotSplitOrFloat() {
        val words = AppHit.Android(app(profile = 10)).actionWords()
        assertFalse("split" in words)
        assertFalse("float" in words)
    }

    @Test fun otherAppsGainNoWindowWords() {
        assertFalse("split" in AppHit.Owl(specOf()).actionWords())
        assertFalse("float" in AppHit.Owl(specOf()).actionWords())
        assertFalse("split" in AppHit.Store("store").actionWords())
        assertFalse("float" in AppHit.Store("store").actionWords())
    }

    @Test fun splitAndFloatWordsReachTheirHandlers() {
        val split = mutableListOf<String>()
        val floated = mutableListOf<String>()
        val hit = AppHit.Android(app(label = "Maps"))
        hit.act("split", handlers(split, floated))
        hit.act("float", handlers(split, floated))
        assertEquals(listOf("Maps"), split)
        assertEquals(listOf("Maps"), floated)
    }

    @Test fun unknownWindowWordsDoNothing() {
        val split = mutableListOf<String>()
        val floated = mutableListOf<String>()
        AppHit.Owl(specOf()).act("split", handlers(split, floated))
        AppHit.Store("store").act("float", handlers(split, floated))
        assertEquals(emptyList<String>(), split)
        assertEquals(emptyList<String>(), floated)
    }

    @Test fun onlyAvailableWindowWordsAreListed() {
        val hit = AppHit.Android(app())
        assertEquals(listOf("split", "float"), hit.actions(false, WindowActions(split = true, float = true)).filter { it == "split" || it == "float" })
        assertEquals(emptyList<String>(), hit.actions(false, WindowActions(split = false, float = false)).filter { it == "split" || it == "float" })
        assertEquals(listOf("float"), hit.actions(false, WindowActions(split = false, float = true)).filter { it == "split" || it == "float" })
    }

    @Test fun aFloatingWindowIsCentredAndUprightWide() {
        val bounds = AndroidWindows.floatBounds(1080f, 2400f)
        assertEquals(648f, bounds.width, 0.01f)
        assertEquals(960f, bounds.height, 0.01f)
        assertEquals(216f, bounds.left, 0.01f)
        assertEquals(720f, bounds.top, 0.01f)
    }

    @Test fun aLandscapeFloatingWindowIsWideInsteadOfTall() {
        val bounds = AndroidWindows.floatBounds(2400f, 1080f)
        assertEquals(960f, bounds.width, 0.01f)
        assertEquals(648f, bounds.height, 0.01f)
        assertEquals(720f, bounds.left, 0.01f)
        assertEquals(216f, bounds.top, 0.01f)
    }

    @Test fun aSquareScreenFloatsUpright() {
        val bounds = AndroidWindows.floatBounds(2000f, 2000f)
        assertEquals(1200f, bounds.width, 0.01f)
        assertEquals(800f, bounds.height, 0.01f)
    }

    @Test fun theMostRecentOtherPersonalAppIsTheSplitPartner() {
        assertNull(AndroidWindows.partnerOf(listOf(), "a:x"))
        assertNull(AndroidWindows.partnerOf(listOf("a:x", "o:notes.owl"), "a:x"))
        assertEquals("a:y", AndroidWindows.partnerOf(listOf("o:notes.owl", "a:x", "a:y"), "a:x"))
        assertNull(AndroidWindows.partnerOf(listOf("a:x", "a:y@10"), "a:x"))
        assertEquals("a:y", AndroidWindows.partnerOf(listOf("a:x", "a:y@10", "a:y"), "a:x"))
    }

    @Test fun anyPersonalRecentAppMeansASplitPartner() {
        assertTrue(AndroidWindows.partnerOf(listOf("o:notes.owl", "a:maps"), "") != null)
        assertFalse(AndroidWindows.partnerOf(listOf("o:notes.owl", "l:btop"), "") != null)
    }
}
