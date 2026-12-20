package dev.omalauncher.pp.widgets.render

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TextLayoutsTest {
    private class Measured(
        val text: CharSequence,
        val style: TextStyle,
    )

    private var measured = 0

    private fun TextLayouts<Measured>.layout(
        text: CharSequence,
        size: Double = 14.0,
        weight: FontWeight? = null,
    ): Measured {
        val style = style(FontFamily.Monospace, size, weight, false, TextUnit.Unspecified)
        return this[text] ?: Measured(text, style).also {
            measured++
            this[text] = it
        }
    }

    @Test fun aFullCacheLetsGoOfTheTextUnusedLongest() {
        val l = TextLayouts<Measured>(3)
        l.layout("12:00")
        l.layout("label")
        l.layout("12:01")
        l.layout("label")
        l.layout("12:02")
        assertEquals(3, l.count)
        assertNull(l["12:00"])
        measured = 0
        l.layout("label")
        assertEquals(0, measured)
    }

    @Test fun theSameTextInTheSameStyleIsMeasuredOnce() {
        val l = TextLayouts<Measured>(8)
        val a = l.layout("ｱ")
        assertSame(a, l.layout("ｱ"))
        assertSame(a, l.layout(StringBuilder("ｱ").toString()))
        assertEquals(1, measured)
    }

    @Test fun anotherTextIsMeasuredAgain() {
        val l = TextLayouts<Measured>(8)
        val a = l.layout("ｱ")
        val b = l.layout("ｲ")
        assertNotSame(a, b)
        assertEquals("ｲ", b.text)
        assertSame(a, l.layout("ｱ"))
        assertEquals(2, measured)
    }

    @Test fun anotherStyleForgetsTheLayoutsOfTheOldOne() {
        val l = TextLayouts<Measured>(8)
        val a = l.layout("12:30")
        l.layout("ｱ")
        val bigger = l.layout("12:30", size = 20.0)
        assertNotSame(a, bigger)
        assertEquals(20.sp, bigger.style.fontSize)
        assertEquals(1, l.count)
        assertNotSame(bigger, l.layout("12:30", size = 20.0, weight = FontWeight.Bold))
        assertEquals(4, measured)
    }

    @Test fun theStyleStaysTheSameObjectWhileItsPartsDo() {
        val l = TextLayouts<Measured>(8)
        val style = l.style(FontFamily.Monospace, 20.0, FontWeight.Bold, true, 1.5.sp)
        assertSame(style, l.style(FontFamily.Monospace, 20.0, FontWeight(700), true, 1.5.sp))
        assertEquals(FontFamily.Monospace, style.fontFamily)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(FontStyle.Italic, style.fontStyle)
        assertEquals(1.5.sp, style.letterSpacing)
        assertNotSame(style, l.style(FontFamily.Monospace, 20.0, FontWeight.Bold, true, 2.sp))
    }

    @Test fun theStyleHasNoColorSoTheColorCanChangeWithoutMeasuringAgain() {
        assertEquals(Color.Unspecified, TextLayouts<Measured>(8).style(FontFamily.Monospace, 14.0, null, false, TextUnit.Unspecified).color)
    }

    @Test fun spansAreTheirOwnText() {
        val l = TextLayouts<Measured>(8)
        fun ok(color: Color) = buildAnnotatedString { withStyle(SpanStyle(color = color)) { append("ok") } }
        val plain = l.layout("ok")
        val red = l.layout(ok(Color.Red))
        assertNotSame(plain, red)
        assertNotSame(red, l.layout(ok(Color.Blue)))
        assertSame(red, l.layout(ok(Color.Red)))
        assertEquals(3, measured)
    }
}
