package dev.omalauncher.pp.linux

import org.junit.Assert.assertEquals
import org.junit.Test

class MissingAppsTest {
    @Test fun whatNoRepoHasComesFromTheAurAndGoesLast() {
        assertEquals(
            listOf(MissingApp("jq", fromAur = false, imported = false), MissingApp("yazi", fromAur = false, imported = true), MissingApp("cliamp", fromAur = true, imported = true)),
            MissingApps.describe(listOf("cliamp", "yazi", "jq"), imported = listOf("yazi", "cliamp"), inRepos = setOf("jq", "yazi")),
        )
    }

    @Test fun nothingCountsAsAurWhileTheReposAreUnknown() {
        assertEquals(listOf(MissingApp("yazi", fromAur = false, imported = true)), MissingApps.describe(listOf("yazi"), imported = listOf("yazi"), inRepos = null))
    }
}
