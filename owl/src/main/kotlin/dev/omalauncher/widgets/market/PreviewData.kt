package dev.omalauncher.widgets.market

import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.WidgetError
import dev.omalauncher.widgets.lang.num

class PreviewData(
    val tile: Shot,
    val screens: List<Shot>,
) {
    class Shot(
        val widthDp: Double,
        val heightDp: Double,
        val wholeScreen: Boolean,
        val recorded: Map<String, Value>,
    )

    fun shot(n: Int): Shot? = if (n == 0) tile else screens.getOrNull(n - 1)

    companion object {
        const val FILE = "preview.json"

        const val MAX_BYTES = 512 * 1024

        val SIDE_DP = 40.0..1200.0

        fun parse(text: String): PreviewData {
            if (text.toByteArray().size > MAX_BYTES) throw WidgetError("$FILE is over ${MAX_BYTES / 1024} KB")
            val root = runCatching { Json.parse(text) }.getOrNull() as? Obj ?: throw WidgetError("$FILE isn't a JSON object")
            val tile = shot(root, emptyMap(), "$FILE")
            val screens =
                (root.fields["screens"] as? Lst)?.items.orEmpty().mapIndexed { i, s ->
                    shot(s as? Obj ?: throw WidgetError("$FILE: screen ${i + 2} isn't an object"), tile.recorded, "$FILE: screen ${i + 2}")
                }
            return PreviewData(tile, screens)
        }

        private fun shot(
            o: Obj,
            base: Map<String, Value>,
            where: String,
        ): Shot {
            val dp = (o.fields["dp"] as? Lst)?.items?.mapNotNull { it.num() }?.takeIf { it.size == 2 && it.all(SIDE_DP::contains) }
                ?: throw WidgetError("$where needs its size, \"dp\": [width, height], each from ${SIDE_DP.start.toInt()} to ${SIDE_DP.endInclusive.toInt()}")
            val values = (o.fields["values"] as? Obj)?.fields ?: throw WidgetError("$where needs \"values\": what the sources and states held, by name")
            return Shot(dp[0], dp[1], (o.fields["screen"] as? Bool)?.v == true, base + values)
        }

        fun write(
            tile: Shot,
            screens: List<Shot>,
        ): String? {
            fun body(
                s: Shot,
                values: Map<String, Value>,
            ) = Json.write(Obj(values))?.let { "\"dp\":[${s.widthDp},${s.heightDp}],${if (s.wholeScreen) "\"screen\":true," else ""}\"values\":$it" }
            val first = body(tile, tile.recorded) ?: return null
            val rest = screens.map { s -> body(s, s.recorded.filter { (k, v) -> tile.recorded[k] != v }) ?: return null }
            return "{$first${if (rest.isEmpty()) "" else ",\"screens\":[${rest.joinToString(",") { "{$it}" }}]"}}\n"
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
