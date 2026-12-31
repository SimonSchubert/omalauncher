package dev.omalauncher.widgets.market

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreLinkTest {
    private val page = "https://simonschubert.github.io/omarchy-widgets/s/"

    @Test fun everyKindOfEntrySurvivesTheRoundTrip() {
        for (kind in EntryRef.KINDS) {
            val link = StoreLink.Entry(EntryRef(kind, "ann/clock-2"))
            assertEquals(link, StoreLink.of(link.url))
        }
        assertEquals("$page?entry=wallpapers/ann/sea", StoreLink.Entry(EntryRef.of("wallpapers/ann/sea")!!).url)
    }

    @Test fun anAuthorSurvivesTheRoundTrip() {
        val link = StoreLink.Author("ann-b")
        assertEquals("$page?author=ann-b", link.url)
        assertEquals(link, StoreLink.of(link.url))
    }

    @Test fun whatAppsAddToALinkOrEscapeInItDoesNotMatter() {
        assertEquals(StoreLink.of("$page?entry=apps/ann/radio"), StoreLink.of("$page?utm_source=x&entry=apps%2Fann%2Fradio&fbclid=1#top"))
        assertEquals(StoreLink.Author("ann"), StoreLink.of("https://simonschubert.github.io/omarchy-widgets/s?author=ann"))
    }

    @Test fun anythingElseIsNoStoreLink() {
        for (url in listOf(
            page,
            "$page?entry=widgets/ann",
            "$page?entry=widgets/../../x",
            "$page?entry=strips/ann/clock",
            "$page?entry=%zz",
            "$page?author=Ann%20B",
            "$page?author=",
            "https://example.com/omarchy-widgets/s/?author=ann",
            "https://simonschubert.github.io/omarchy-widgets/w?author=ann",
            Share.link("widget \"x\" { }"),
            "not a link",
        )) {
            assertNull(url, StoreLink.of(url))
        }
    }
}
