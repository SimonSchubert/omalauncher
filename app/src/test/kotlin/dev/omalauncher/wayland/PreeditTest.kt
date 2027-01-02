package dev.omalauncher.wayland

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PreeditTest {
    private class FootLikeClient {
        val wire = ArrayDeque<Event>()
        val preedit = Preedit(7) { wire += it }
        var shown: String? = null
        var dones = 0
        private var pending: String? = null
        private var serial = 0

        fun commit() {
            serial++
        }

        fun read() {
            while (true) {
                val event = wire.removeFirstOrNull() ?: return
                val buf = ByteBuffer.wrap(event.bytes).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals(7, buf.getInt(0))
                val header = buf.getInt(4)
                assertEquals(event.size, header ushr 16)
                assertTrue("over libwayland's limit", event.size <= 4096)
                val args = Args(buf, ArrayDeque()).apply { reset(8, event.size) }
                when (header and 0xffff) {
                    2 -> {
                        pending = args.string()
                        assertEquals(-1, args.int())
                        assertEquals(-1, args.int())
                    }
                    5 -> {
                        dones++
                        if (args.uint() == serial) {
                            shown = pending
                            pending = null
                        }
                    }
                    else -> error("unexpected event")
                }
            }
        }

        fun settle() {
            commit()
            preedit.committed(true)
            read()
        }
    }

    private val foot = FootLikeClient().apply { settle() }

    private fun compose(text: String) {
        foot.preedit.show(text)
        foot.read()
    }

    @Test fun showsKanaAsItIsTypedAndClearsIt() {
        for (text in listOf("k", "か", "かn", "かん", "かんじ", "漢字")) {
            compose(text)
            assertEquals(text, foot.shown)
        }
        compose("")
        assertEquals(null, foot.shown)
    }

    @Test fun textStaysWhenTheCursorMoves() {
        compose("かな")
        foot.settle()
        assertEquals("かな", foot.shown)
    }

    @Test fun aCommitCrossingTheTextDoesNotLoseIt() {
        foot.commit()
        compose("かな")
        assertEquals(null, foot.shown)
        foot.preedit.committed(true)
        foot.read()
        assertEquals("かな", foot.shown)
    }

    @Test fun aCommitCrossingTheClearLeavesNothingBehind() {
        foot.commit()
        compose("かな")
        compose("")
        foot.preedit.committed(true)
        foot.read()
        assertEquals(null, foot.shown)
    }

    @Test fun theSameTextIsSentOnce() {
        compose("かな")
        val before = foot.dones
        compose("かな")
        assertEquals(before, foot.dones)
    }

    @Test fun aDisabledInputGetsNoAnswerAndForgetsTheText() {
        compose("かな")
        val before = foot.dones
        foot.commit()
        foot.preedit.committed(false)
        foot.read()
        assertEquals(before, foot.dones)
        foot.settle()
        assertEquals(null, foot.shown)
    }

    @Test fun longTextKeepsItsEndWithoutSplittingACharacter() {
        compose("\uD83D\uDE00".repeat(300) + "終")
        assertEquals("\uD83D\uDE00".repeat(255) + "終", foot.shown)
    }
}
