package dev.omalauncher.pp.ui

import dev.omalauncher.pp.widgets.render.EmbeddedBrowser.Companion.linkGoes
import dev.omalauncher.pp.widgets.render.EmbeddedBrowser.LinkGoes
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserLinksTest {
    @Test fun pagesLoadOnlyOverHttps() {
        assertEquals(LinkGoes.PAGE, linkGoes("https", tapped = false, mainFrame = false))
        assertEquals(LinkGoes.PAGE, linkGoes("HTTPS", tapped = false, mainFrame = true))
        for (scheme in listOf("http", "file", "content", "javascript", "data", "JavaScript")) {
            assertEquals(scheme, LinkGoes.NOWHERE, linkGoes(scheme, tapped = true, mainFrame = true))
        }
    }

    @Test fun otherAppsOpenOnlyFromATapOnThePage() {
        for (scheme in listOf("mailto", "tel", "market", "intent")) {
            assertEquals(scheme, LinkGoes.OTHER_APP, linkGoes(scheme, tapped = true, mainFrame = true))
            assertEquals(scheme, LinkGoes.NOWHERE, linkGoes(scheme, tapped = false, mainFrame = true))
            assertEquals(scheme, LinkGoes.NOWHERE, linkGoes(scheme, tapped = true, mainFrame = false))
        }
        assertEquals(LinkGoes.NOWHERE, linkGoes(null, tapped = false, mainFrame = true))
    }
}
