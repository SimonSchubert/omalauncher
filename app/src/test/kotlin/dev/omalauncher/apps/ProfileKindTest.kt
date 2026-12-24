package dev.omalauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileKindTest {
    @Test fun androidNamesPrivateSpaceApartFromWorkAndClones() {
        assertEquals(ProfileKind.PRIVATE, profileKindOf("android.os.usertype.profile.PRIVATE"))
        assertEquals(ProfileKind.CLONE, profileKindOf("android.os.usertype.profile.CLONE"))
        assertEquals(ProfileKind.WORK, profileKindOf("android.os.usertype.profile.MANAGED"))
        assertEquals(ProfileKind.WORK, profileKindOf(null))
    }

    @Test fun badgesSayWhichProfileAnAppComesFrom() {
        assertEquals("Private Notes", spokenLabel("Notes", 12, privateSpace = true))
        assertEquals("Clone Notes", spokenLabel("Notes", 12, clone = true))
        assertEquals("Work Notes", spokenLabel("Notes", 12))
        assertEquals("Notes", spokenLabel("Notes", null))
    }
}
