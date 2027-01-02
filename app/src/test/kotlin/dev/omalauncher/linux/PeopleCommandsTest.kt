package dev.omalauncher.linux

import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.bool
import dev.omalauncher.widgets.runtime.SmsSent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleCommandsTest {
    private class FakePhone : PhonePeople {
        var lockedNow = false
        var textsHere = true
        var textsGranted = true
        var sending = PhoneGrant.Granted
        var messaging: ScreenApp? = ScreenApp("org.messages", "Messages")
        var sent = SmsSent.Yes
        var callsGranted = true
        var contactsGranted = true
        var calling = true
        val done = ArrayList<String>()

        override fun locked() = lockedNow

        override suspend fun texts(): Value =
            Obj(
                mapOf(
                    "available" to bool(textsHere),
                    "granted" to bool(textsGranted),
                    "threads" to Lst(listOf(Obj(mapOf("id" to Str("7"), "name" to Str("Anna"))))),
                    "messages" to
                        Lst(
                            listOf(
                                Obj(mapOf("id" to Str("1"), "thread" to Str("7"), "text" to Str("hi"))),
                                Obj(mapOf("id" to Str("2"), "thread" to Str("8"), "text" to Str("code 1234"))),
                            ),
                        ),
                ),
            )

        override fun textSending() = sending

        override fun textsApp() = messaging

        override suspend fun sendText(
            to: String,
            text: String,
        ): SmsSent {
            done += "send $to $text"
            return sent
        }

        override fun writeText(
            to: String,
            text: String,
        ): Boolean {
            done += "write $to $text"
            return true
        }

        override suspend fun calls(): Value =
            Obj(
                mapOf(
                    "granted" to bool(callsGranted),
                    "contactsGranted" to bool(contactsGranted),
                    "calls" to Lst(listOf(Obj(mapOf("id" to Str("log:1"), "number" to Str("+491"), "icon" to Str("app:x"))))),
                    "contacts" to
                        Lst(
                            listOf(
                                Obj(mapOf("contact" to Str("3"), "name" to Str("Anna Berg"), "numbers" to Lst(listOf(Str("+491"))))),
                                Obj(mapOf("contact" to Str("4"), "name" to Str("Ben"), "numbers" to Lst(listOf(Str("+492"))))),
                            ),
                        ),
                ),
            )

        override fun mayCall() = calling

        override fun phoneApp() = ScreenApp("org.phone", "Phone")

        override fun call(number: String): Boolean {
            done += "call $number"
            return true
        }

        override fun dial(number: String): Boolean {
            done += "dial $number"
            return true
        }
    }

    private val phone = FakePhone()
    private var answer = ScreenAnswer.Yes
    private val asked = ArrayList<String>()
    private val commands =
        PeopleCommands(phone) { app ->
            asked += app.pkg
            answer
        }

    private fun run(vararg words: String): String = runBlocking { commands.all.getValue(words[0])(words.drop(1)).text }

    @Test fun textsAreListedByThread() {
        assertEquals("ok\n[{\"id\":\"7\",\"name\":\"Anna\"}]", run("sms"))
        assertEquals("ok\n[{\"id\":\"1\",\"text\":\"hi\"}]", run("sms", "thread", "7"))
        assertTrue(run("sms", "thread", "9").startsWith("error: no thread 9"))
    }

    @Test fun textsSayWhyTheyCantBeRead() {
        phone.textsGranted = false
        assertTrue(run("sms").startsWith("denied: "))
        phone.textsHere = false
        assertEquals("error: ${PeopleCommands.NO_TEXTS}", run("sms", "thread", "7"))
    }

    @Test fun aTextGoesOutOnlyAfterTheUsersYes() {
        assertEquals("ok", run("sms", "send", "+49 123", "on my way"))
        assertEquals(listOf("org.messages"), asked)
        for (no in listOf(ScreenAnswer.No, ScreenAnswer.Unanswered, ScreenAnswer.NotAsked)) {
            answer = no
            assertTrue(no.name, run("sms", "send", "+49 123", "again").startsWith("denied: "))
        }
        assertEquals(listOf("send +49 123 on my way"), phone.done)
    }

    @Test fun aTextIsNotSentWhileLockedOrWithoutTheRight() {
        phone.lockedNow = true
        assertEquals("error: ${PeopleCommands.LOCKED}", run("sms", "send", "123", "hi"))
        phone.lockedNow = false
        phone.sending = PhoneGrant.Refused
        assertTrue(run("sms", "send", "123", "hi").startsWith("denied: "))
        phone.sending = PhoneGrant.NotInThisLauncher
        assertTrue(run("sms", "send", "123", "hi").startsWith("error: ${PeopleCommands.NO_SENDING}"))
        phone.sending = PhoneGrant.Granted
        phone.messaging = null
        assertTrue(run("sms", "send", "123", "hi").startsWith("error: Android has no default messaging app"))
        assertEquals(emptyList<String>(), asked)
        assertEquals(emptyList<String>(), phone.done)
    }

    @Test fun aTextThatDidntGoOutIsAnError() {
        phone.sent = SmsSent.No
        assertTrue(run("sms", "send", "123", "hi").startsWith("error: Android didn't send it"))
        phone.sent = SmsSent.NoWordYet
        assertTrue(run("sms", "send", "123", "hi").startsWith("error: Android hasn't said"))
    }

    @Test fun writingATextAsksNobody() {
        assertEquals("ok", run("sms", "write", "123", "hi"))
        assertEquals("ok", run("sms", "write", "123"))
        assertEquals(listOf("write 123 hi", "write 123 "), phone.done)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun wrongWordsAreUsage() {
        for (words in listOf(listOf("sms", "read"), listOf("sms", "thread"), listOf("sms", "send", "123"), listOf("sms", "send", "anna", "hi"), listOf("sms", "send", "123", " "), listOf("sms", "write"), listOf("calls", "call"), listOf("calls", "call", "anna"), listOf("calls", "hang"), listOf("contacts", "a", "b"))) {
            assertTrue(words.toString(), run(*words.toTypedArray()).startsWith("usage: "))
        }
        assertEquals(emptyList<String>(), phone.done)
    }

    @Test fun callsAreListedWithoutWhatOnlyWidgetsUse() {
        assertEquals("ok\n[{\"id\":\"log:1\",\"number\":\"+491\"}]", run("calls"))
        phone.callsGranted = false
        assertTrue(run("calls").startsWith("denied: "))
    }

    @Test fun aCallStartsOnlyAfterTheUsersYes() {
        assertEquals("ok", run("calls", "call", "+491"))
        assertEquals(listOf("org.phone"), asked)
        answer = ScreenAnswer.No
        assertTrue(run("calls", "call", "+491").startsWith("denied: the user was asked and said no"))
        phone.calling = false
        assertTrue(run("calls", "call", "+491").startsWith("denied: the launcher isn't allowed to start calls"))
        assertEquals("ok", run("calls", "dial", "+491"))
        assertEquals(listOf("call +491", "dial +491"), phone.done)
    }

    @Test fun contactsAreFoundByName() {
        assertEquals("ok\n[{\"name\":\"Anna Berg\",\"numbers\":[\"+491\"]}]", run("contacts", "anna"))
        assertTrue(run("contacts"), "Ben" in run("contacts"))
        phone.contactsGranted = false
        assertTrue(run("contacts").startsWith("denied: "))
    }
}
