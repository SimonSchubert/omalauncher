package dev.omalauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DrawnIconsTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val calendar = DrawnIcons.Look(null, today)
    private val mail = DrawnIcons.Look(null, null)
    private val drawn =
        DrawnIcons().apply {
            drew("calendar", calendar)
            drew("mail", mail)
        }

    @Test
    fun `a calendar's icon is drawn once a day`() {
        assertFalse(drawn.outdated("calendar", calendar))
        assertTrue(drawn.outdated("calendar", calendar.copy(day = today.plusDays(1))))
        assertTrue(drawn.outdated("calendar", calendar.copy(day = today.minusDays(1))))
    }

    @Test
    fun `an icon without a date stays drawn`() {
        assertFalse(drawn.outdated("mail", mail))
    }

    @Test
    fun `an icon is drawn again from another icon pack`() {
        assertTrue(drawn.outdated("mail", mail.copy(pack = "arcticons")))
    }

    @Test
    fun `an icon that was never drawn, or whose app went away, is outdated`() {
        assertTrue(drawn.outdated("clock", mail))
        drawn.keepOnly(setOf("mail"))
        assertTrue(drawn.outdated("calendar", calendar))
        assertFalse(drawn.outdated("mail", mail))
    }

    @Test
    fun `each day of the month has its own icon`() {
        assertEquals("com.google.android.calendar.dynamic_icons", launcher3DayIconsKey("com.google.android.calendar"))
        assertEquals(0, dayIconIndex(31, LocalDate.of(2027, 1, 1)))
        assertEquals(30, dayIconIndex(31, LocalDate.of(2027, 1, 31)))
        assertNull(dayIconIndex(28, LocalDate.of(2027, 1, 31)))
    }
}
