package dev.omalauncher.pp.system

import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.READ_SMS
import android.Manifest.permission.SEND_SMS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantGrantsTest {
    private val held = mutableSetOf<String>()
    private val agreed = mutableSetOf<String>()
    private var assistant = false

    private fun grants() =
        AssistantGrants(
            held::contains,
            { assistant },
            object : AssistantGrants.Agreed {
                override fun contains(permission: String) = permission in agreed

                override fun set(
                    permission: String,
                    agreed: Boolean,
                ) {
                    if (agreed) this@AssistantGrantsTest.agreed += permission else this@AssistantGrantsTest.agreed -= permission
                }
            },
        ).apply { sync() }

    @Test fun whatComesWithTheRoleWaitsForTheUser() {
        assistant = true
        held += listOf(READ_SMS, SEND_SMS)
        val g = grants()
        assertFalse(g.allows(READ_SMS))
        assertTrue(g.unconfirmed(READ_SMS))
        g.agree(READ_SMS)
        assertTrue(g.allows(READ_SMS))
        assertFalse(g.allows(SEND_SMS))
    }

    @Test fun whatTheUserGaveBeforeTheRoleStays() {
        held += READ_SMS
        assertTrue(grants().allows(READ_SMS))
        assistant = true
        assertTrue(grants().allows(READ_SMS))
    }

    @Test fun whatWasTakenBackIsAskedAgain() {
        held += READ_SMS
        grants()
        held -= READ_SMS
        assertFalse(grants().allows(READ_SMS))
        assistant = true
        held += READ_SMS
        assertFalse(grants().allows(READ_SMS))
    }

    @Test fun withoutTheRoleAndroidsAnswerCounts() {
        val g = grants()
        held += READ_SMS
        assertTrue(g.allows(READ_SMS))
        assertFalse(g.withdraw(READ_SMS))
    }

    @Test fun theAssistantCanBeToldNoAgain() {
        assistant = true
        held += READ_SMS
        val g = grants()
        g.agree(READ_SMS)
        assertTrue(g.withdraw(READ_SMS))
        assertFalse(g.allows(READ_SMS))
    }

    @Test fun otherPermissionsAreAndroidsAlone() {
        assistant = true
        held += READ_CONTACTS
        assertTrue(grants().allows(READ_CONTACTS))
    }
}
