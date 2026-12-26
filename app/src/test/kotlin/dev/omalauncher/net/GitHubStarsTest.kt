package dev.omalauncher.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubStarsTest {
    @Test fun readsTheStarCount() {
        assertEquals(902, GitHubStars.parse("""{"full_name":"SimonSchubert/omalauncher","stargazers_count":902,"forks_count":187}"""))
    }

    @Test fun noCountWhenTheAnswerHasNone() {
        assertNull(GitHubStars.parse("""{"message":"API rate limit exceeded"}"""))
        assertNull(GitHubStars.parse("not json"))
    }

    @Test fun shortensThousands() {
        assertEquals("902", GitHubStars.label(902))
        assertEquals("1k", GitHubStars.label(1000))
        assertEquals("1.2k", GitHubStars.label(1234))
        assertEquals("12.5k", GitHubStars.label(12_480))
    }
}
