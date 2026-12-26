package dev.omalauncher.widgets.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsThreadsTest {
    private fun sms(
        id: Int,
        thread: Int,
        outgoing: Boolean = false,
        read: Boolean = true,
    ) = SmsMessage(id.toString(), thread.toString(), "+1555010$thread", "text $id", 1_000_000L - id, outgoing, false, read)

    @Test fun conversationsAreNewestFirstWithTheirNewestMessage() {
        val threads = SmsThreads.of(listOf(sms(1, 7), sms(2, 3, outgoing = true), sms(3, 7), sms(4, 3)))
        assertEquals(listOf("7", "3"), threads.map { it.newest.thread })
        assertEquals(listOf("1", "2"), threads.map { it.newest.id })
        assertEquals(listOf(2, 2), threads.map { it.count })
    }

    @Test fun onlyIncomingUnreadMessagesCount() {
        val thread = SmsThreads.of(listOf(sms(1, 1, read = false), sms(2, 1, outgoing = true, read = false), sms(3, 1))).single()
        assertEquals(1, thread.unread)
    }

    @Test fun atMostTwoHundredConversations() {
        assertEquals(SmsThreads.MAX, SmsThreads.of((1..500).map { sms(it, it) }).size)
    }

    @Test fun namesComeFromTheContactsByNumberHoweverItIsWritten() {
        val byNumber = mapOf(PhoneCalls.numberKey("+49 151 2345 6789") to "Ada")
        val named = SmsNames.named(listOf(sms(1, 1).copy(address = "015123456789"), sms(2, 2).copy(address = "+1 555 0100"), sms(3, 3).copy(address = "DHL")), byNumber)
        assertEquals(listOf("Ada", "", ""), named.map { it.name })
    }
}
