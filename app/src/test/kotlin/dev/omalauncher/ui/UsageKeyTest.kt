package dev.omalauncher.ui

import android.content.ComponentName
import dev.omalauncher.apps.AppHit
import dev.omalauncher.apps.ShortcutRef
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.widgets.Shortcut
import dev.omalauncher.widgets.lang.STORE_APP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageKeyTest {
    @Test
    fun `a Linux app on home counts as the drawer's`() {
        val app = LinuxApp(name = "Vitals", exec = "vitals", terminal = false, id = "vitals", wmClass = null, icon = null)
        assertEquals(AppHit.Linux(app).key, usageKey(Shortcut("linux:vitals", 1, "Vitals", linux = app), null))
    }

    @Test
    fun `an Android app and a pinned shortcut keep their kinds apart`() {
        assertEquals("a:org.app/.Main@10", usageKey(Shortcut("app:org.app/.Main@10", 1, "App", component = ComponentName("org.app", "org.app.Main"), profile = 10), "org.app/.Main@10"))
        assertEquals("s:org.app/#10#chat", usageKey(Shortcut("k", 1, "Chat", profile = 10, androidShortcut = ShortcutRef("org.app", "chat")), "org.app/#10#chat"))
    }

    @Test
    fun `an owl app counts by its file and the store not at all`() {
        assertEquals("o:notes.owl", usageKey(Shortcut("owl:notes.owl", 1, "Notes", owl = "notes.owl"), null))
        assertNull(usageKey(Shortcut(STORE_APP, 1, "Store"), null))
    }
}
