package dev.omalauncher.widgets.market

import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.WidgetError
import dev.omalauncher.widgets.lang.num

class PreviewData(
    val widthDp: Double,
    val heightDp: Double,
    val recorded: Map<String, Value>,
) {
    companion object {
        const val FILE = "preview.json"

        const val MAX_BYTES = 256 * 1024

        val SIDE_DP = 40.0..1200.0

        fun parse(text: String): PreviewData {
            if (text.toByteArray().size > MAX_BYTES) throw WidgetError("$FILE is over ${MAX_BYTES / 1024} KB")
            val root = runCatching { Json.parse(text) }.getOrNull() as? Obj ?: throw WidgetError("$FILE isn't a JSON object")
            val dp = (root.fields["dp"] as? Lst)?.items?.mapNotNull { it.num() }?.takeIf { it.size == 2 && it.all(SIDE_DP::contains) }
                ?: throw WidgetError("$FILE needs the tile's size, \"dp\": [width, height], each from ${SIDE_DP.start.toInt()} to ${SIDE_DP.endInclusive.toInt()}")
            val values = (root.fields["values"] as? Obj)?.fields ?: throw WidgetError("$FILE needs \"values\": what the sources and states held, by name")
            return PreviewData(dp[0], dp[1], values)
        }

        fun drawable(program: Program) = program.kind == OwlKind.Widget && !program.terminal && !program.browser

        fun problem(
            text: String,
            program: Program,
        ): String? {
            if (!drawable(program)) return "$FILE only works for a widget without a Terminal or Browser: this one keeps its preview.png"
            return try {
                parse(text)
                null
            } catch (e: WidgetError) {
                e.message
            }
        }
    }
}
