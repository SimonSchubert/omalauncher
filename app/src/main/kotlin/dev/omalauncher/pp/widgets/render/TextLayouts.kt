package dev.omalauncher.pp.widgets.render

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

internal class TextLayouts<L : Any>(
    private val max: Int,
) {
    private var family: FontFamily? = null
    private var size = Double.NaN
    private var weight: FontWeight? = null
    private var italic = false
    private var spacing = TextUnit.Unspecified
    private var style: TextStyle? = null
    private val layouts =
        object : LinkedHashMap<CharSequence, L>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CharSequence, L>) = size > max
        }

    val count get() = layouts.size

    fun style(
        family: FontFamily,
        size: Double,
        weight: FontWeight?,
        italic: Boolean,
        spacing: TextUnit,
    ): TextStyle {
        val kept = style
        if (kept != null && family == this.family && size == this.size && weight == this.weight && italic == this.italic && spacing == this.spacing) return kept
        layouts.clear()
        this.family = family
        this.size = size
        this.weight = weight
        this.italic = italic
        this.spacing = spacing
        return TextStyle(
            fontFamily = family,
            fontSize = size.sp,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else null,
            letterSpacing = spacing,
        ).also { style = it }
    }

    operator fun get(text: CharSequence): L? = layouts[text]

    operator fun set(
        text: CharSequence,
        layout: L,
    ) {
        layouts[text] = layout
    }
}
