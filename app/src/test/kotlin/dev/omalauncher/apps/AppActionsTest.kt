package dev.omalauncher.apps

import android.content.ComponentName
import android.os.UserHandle
import dev.omalauncher.linux.AppRemoval
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.editByVoicePrompt
import dev.omalauncher.widgets.lang.OwlKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppActionsTest {
    private val spec = WidgetSpec(File("/data/widgets/notes.owl"), "notes", 0, 0, null, kind = OwlKind.App)
    private val hit = AppHit.Owl(spec)

    private fun handlers(
        edited: MutableList<String>,
        voiced: MutableList<String>,
        pinned: MutableList<String> = mutableListOf(),
        uninstalled: MutableList<String> = mutableListOf(),
    ) = AppHandlers(
        launch = {},
        pin = { pinned += it.key },
        info = {},
        uninstall = {},
        uninstallLinux = { app, _ -> uninstalled += app.id },
        remove = {},
        shortcuts = { error("no shortcuts") },
        edit = { edited += it.name },
        voice = { voiced += it.name },
        share = {},
        removeOwl = {},
    )

    @Test fun voiceBesideEditOnlyWhenVoiceCanTalk() {
        assertEquals(listOf("pin", "edit", "voice", "share", "remove"), hit.actionWords(voice = true))
        assertEquals(listOf("pin", "edit", "share", "remove"), hit.actionWords(voice = false))
    }

    @Test fun voiceOpensVoiceOnTheFile() {
        val edited = mutableListOf<String>()
        val voiced = mutableListOf<String>()
        hit.act("voice", handlers(edited, voiced))
        hit.act("edit", handlers(edited, voiced))
        assertEquals(listOf("notes"), voiced)
        assertEquals(listOf("notes"), edited)
    }

    @Test fun theAppStoreIsOnlyPinned() {
        val store = AppHit.Store("app store")
        val pinned = mutableListOf<String>()
        assertEquals(listOf("pin"), store.actionWords())
        for (word in listOf("pin", "remove", "edit")) store.act(word, handlers(mutableListOf(), mutableListOf(), pinned))
        assertEquals(listOf("launcher:store"), pinned)
    }

    @Test fun aLinuxAppIsUninstalledOnlyWhenSomethingCanBeRemoved() {
        val app = LinuxApp("btop", "btop", true, "btop", null)
        val uninstalled = mutableListOf<String>()
        val handlers = handlers(mutableListOf(), mutableListOf(), uninstalled = uninstalled)
        assertEquals(listOf("pin"), AppHit.Linux(app).actionWords())
        AppHit.Linux(app).act("uninstall", handlers)
        assertEquals(emptyList<String>(), uninstalled)
        val packaged = AppHit.Linux(app, AppRemoval.Package("btop"))
        assertEquals(listOf("pin", "uninstall"), packaged.actionWords())
        packaged.act("uninstall", handlers)
        val entry = AppHit.Linux(app, AppRemoval.Entry(File("btop.desktop")))
        assertEquals(listOf("pin", "remove"), entry.actionWords())
        entry.act("remove", handlers)
        assertEquals(listOf("btop", "btop"), uninstalled)
    }

    @Test fun aPrivateAppIsNeverPinned() {
        val pinned = mutableListOf<String>()
        val handlers = handlers(mutableListOf(), mutableListOf(), pinned)
        val app = AndroidApp("Diary", ComponentName("org.diary", "Main"), UserHandle(null), profile = 11, privateSpace = true)
        val shortcut = AndroidShortcut("New entry", ShortcutRef("org.diary", "new"), UserHandle(null), profile = 11, privateSpace = true)
        assertEquals(listOf("info", "uninstall"), AppHit.Android(app).actionWords())
        assertEquals(listOf("remove"), AppHit.Shortcut(shortcut).actionWords())
        for (hit in listOf(AppHit.Android(app), AppHit.Shortcut(shortcut))) hit.act("pin", handlers)
        assertEquals(emptyList<String>(), pinned)
        assertEquals(listOf("pin", "info", "uninstall"), AppHit.Android(app.copy(privateSpace = false)).actionWords())
    }

    @Test fun anAppIsFoundByItsProfile() {
        val app = AndroidApp("Mail", ComponentName("org.mail", "Main"), UserHandle(null))
        val copies = listOf(app, app.copy(profile = 10), app.copy(profile = 11, clone = true), app.copy(profile = 12, privateSpace = true))
        assertEquals(listOf(null, "Mail work", "Mail clone", "Mail private"), copies.map { AppHit.Android(it).alias })
        assertEquals(listOf("Mail", "Work Mail", "Clone Mail", "Private Mail"), copies.map { it.spoken })
        assertEquals(listOf(false, true, false, false), copies.map { it.work })
    }

    @Test fun voicePromptNamesTheWholePath() {
        val prompt = editByVoicePrompt(spec)
        assertTrue(prompt, prompt.contains("app \"notes\" in /root/.config/omalauncher/widgets/notes.owl"))
        assertTrue(prompt, prompt.contains("owl-check /root/.config/omalauncher/widgets/notes.owl"))
        assertTrue(prompt, prompt.endsWith("What I want changed:"))
    }
}
