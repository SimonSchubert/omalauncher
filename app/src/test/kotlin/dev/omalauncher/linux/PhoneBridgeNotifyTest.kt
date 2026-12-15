package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneBridgeNotifyTest {
    private val apps = setOf("agy-chat.owl")

    @Test fun plainTitleAndOptionalText() {
        assertEquals(NotifyTarget.Ready(null, "Done", null), parseNotify(listOf("Done"), apps::contains))
        assertEquals(NotifyTarget.Ready(null, "Done", "Body"), parseNotify(listOf("Done", "Body"), apps::contains))
        assertEquals(NotifyTarget.Ready(null, "Done", null), parseNotify(listOf("Done", ""), apps::contains))
    }

    @Test fun appOptionNormalizesOwlSuffix() {
        assertEquals(
            NotifyTarget.Ready("agy-chat.owl", "Agy Chat", "Reply ready"),
            parseNotify(listOf("--app", "agy-chat.owl", "Agy Chat", "Reply ready"), apps::contains),
        )
        assertEquals(
            NotifyTarget.Ready("agy-chat.owl", "Agy Chat", null),
            parseNotify(listOf("--app", "agy-chat", "Agy Chat"), apps::contains),
        )
        assertEquals(
            NotifyTarget.Ready("agy-chat.owl", "--app", "Body"),
            parseNotify(listOf("--app", "agy-chat.owl", "--app", "Body"), apps::contains),
        )
    }

    @Test fun doubleDashAllowsFlagLikeTitle() {
        assertEquals(NotifyTarget.Ready(null, "--app", "Body"), parseNotify(listOf("--", "--app", "Body"), apps::contains))
        assertEquals(NotifyTarget.Ready(null, "--", "Body"), parseNotify(listOf("--", "--", "Body"), apps::contains))
    }

    @Test fun missingAppReturnsError() {
        for (raw in listOf("missing.owl", "missing")) {
            val res = parseNotify(listOf("--app", raw, "Title"), apps::contains)
            assertTrue(raw, res is NotifyTarget.Fail && res.answer is PhoneBridge.Answer.Error)
            assertEquals("error: no such owl app: missing.owl", (res as NotifyTarget.Fail).answer.text)
        }
    }

    @Test fun invalidArgumentsReturnUsage() {
        val bad =
            listOf(
                emptyList(),
                listOf(""),
                listOf("   "),
                listOf("a", "b", "c"),
                listOf("--app"),
                listOf("--app", ""),
                listOf("--app", "   ", "Title"),
                listOf("--app", "../evil.owl", "Title"),
                listOf("--app", "dir/app.owl", "Title"),
                listOf("--app", "dir\\app.owl", "Title"),
                listOf("--app", ".hidden.owl", "Title"),
                listOf("--app", ".owl", "Title"),
                listOf("--app", "agy-chat.owl"),
                listOf("--app", "missing.owl"),
                listOf("--app", "agy-chat.owl", "a", "b", "c"),
            )
        for (args in bad) {
            val res = parseNotify(args, apps::contains)
            assertTrue(args.toString(), res is NotifyTarget.Fail && res.answer is PhoneBridge.Answer.Usage)
        }
    }
}
