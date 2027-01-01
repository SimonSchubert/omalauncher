package dev.omalauncher.widgets.market

import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.PhoneAccess
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.WidgetError
import dev.omalauncher.widgets.lang.num
import java.time.LocalDate

/** One widget in the store's index.json, built by the store repo's CI. */
data class CatalogEntry(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val description: String,
    val license: String,
    val path: String,
    val sha256: String,
    val size: Pair<Int, Int>?,
    val requires: Map<String, List<String>>,
    val commands: List<String>,
    val preview: String?,
    val owl: Int = 1,
    val category: String? = null,
    val themePreviews: Map<String, String> = emptyMap(),
    /** The UTC day git says it was added to the store repo, as `YYYY-MM-DD`; null when git couldn't tell. */
    val added: String? = null,
    val new: Boolean = false,
    val icon: String? = null,
    val iconFile: String? = null,
    val screens: Map<String, List<String>> = emptyMap(),
    /** Launchers from before pages install only [path]. */
    val pages: List<FacePage> = emptyList(),
    val elo: Int? = null,
    val stars: Double? = null,
    /** Launchers from before this field show [elo] and [stars], which stay Claude's. */
    val ratings: Map<String, Int> = emptyMap(),
    val goesWith: List<EntryRef> = emptyList(),
    val previewData: PreviewRef? = null,
) {
    val files get() = listOf(FacePage(path, sha256)) + pages

    fun previewFor(theme: String?) = themePreviews[theme] ?: preview

    fun screensFor(theme: String?) = screens[theme] ?: screens[Catalog.DEFAULT_THEME].orEmpty()

    val supported get() = owl <= Compiler.LEVEL

    val needsLinux get() = requires.isNotEmpty() || commands.any { c -> !PhoneAccess.covers(c) && NO_LINUX.none { c.startsWith(it) } }
}

data class EntryRef(
    val kind: OwlKind,
    val id: String,
) {
    val folder get() = "${kind.word}s/$id"

    companion object {
        val KINDS = listOf(OwlKind.Widget, OwlKind.Face, OwlKind.App, OwlKind.Panel, OwlKind.Wallpaper)

        fun of(folder: String): EntryRef? {
            val kind = KINDS.firstOrNull { folder.startsWith("${it.word}s/") } ?: return null
            return folder.substringAfter('/').takeIf { it.matches(Catalog.ID) }?.let { EntryRef(kind, it) }
        }
    }
}

data class FacePage(
    val path: String,
    val sha256: String,
)

data class PreviewRef(
    val path: String,
    val sha256: String,
    val screens: Int = 0,
)

private val NO_LINUX = listOf("http GET ", "http POST ", "browser GET ", "image GET ", "sound GET ", "font GET ", Compiler.IF_LINUX)

object Catalog {
    /**
     * Bumped only for changes older launchers can't read; new optional
     * fields don't need it. Per-widget compatibility is [CatalogEntry.owl].
     */
    const val FORMAT = 1

    /** The Omarchy theme the store draws a widget's preview.png in. */
    const val DEFAULT_THEME = "tokyo-night"

    /** The model whose rank file gives the store's order and elo/stars. In the store repo each model's votes and rank files are under rankings/<id>/ (rank.txt, rank-votes.jsonl). */
    const val DEFAULT_RANKING = "claude-sonnet"

    val RANKING_ID = Regex("""[a-z0-9][a-z0-9.-]{0,40}""")

    val CATEGORIES = listOf("news", "dev", "productivity", "drawer", "time", "world", "sport", "finance", "media", "games", "pets", "fun", "home", "system")

    const val NEW_DAYS = 3L

    fun isNew(
        added: String?,
        today: LocalDate,
    ): Boolean {
        val day = added?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
        return day <= today && day > today.minusDays(NEW_DAYS)
    }

    val AUTHOR = Regex("""[a-z0-9][a-z0-9-]{0,38}""")
    val ID = Regex("""[a-z0-9][a-z0-9-]{0,38}/[a-z0-9][a-z0-9-]{0,38}""")

    fun parse(
        text: String,
        list: String = "widgets",
    ): List<CatalogEntry> {
        val root = Json.parse(text) as? Obj ?: throw WidgetError("the catalog isn't an object")
        val format = root.fields["format"]?.num()?.toInt() ?: throw WidgetError("the catalog has no format")
        if (format > FORMAT) throw WidgetError("the store needs a newer launcher; update it to browse $list again")
        return (root.fields[list] as? Lst)?.items.orEmpty().mapNotNull { (it as? Obj)?.let(::entry) }
    }

    private fun entry(o: Obj): CatalogEntry? {
        val f = o.fields
        fun s(k: String) = (f[k] as? Str)?.v
        val size = (f["size"] as? Lst)?.items?.mapNotNull { it.num()?.toInt() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
        val requires =
            (f["requires"] as? Obj)?.fields.orEmpty().mapValues { (_, v) -> (v as? Lst)?.items.orEmpty().mapNotNull { (it as? Str)?.v } }
                .filterValues { it.isNotEmpty() }
        // Both name the installed file (Market.fileFor), so only what Review lets into the store.
        val id = s("id")?.takeIf { it.matches(ID) } ?: return null
        val author = s("author")?.takeIf { it == id.substringBefore('/') } ?: return null
        val pages =
            (f["pages"] as? Lst)?.items.orEmpty().map { v ->
                val p = (v as? Obj)?.fields ?: return null
                FacePage((p["path"] as? Str)?.v ?: return null, (p["sha256"] as? Str)?.v ?: return null)
            }
        return CatalogEntry(
            id = id,
            name = s("name") ?: return null,
            author = author,
            version = s("version") ?: return null,
            description = s("description").orEmpty(),
            license = s("license").orEmpty(),
            path = s("path") ?: return null,
            sha256 = s("sha256") ?: return null,
            size = size,
            requires = requires,
            commands = (f["commands"] as? Lst)?.items.orEmpty().mapNotNull { (it as? Str)?.v },
            preview = s("preview"),
            owl = f["owl"]?.num()?.toInt() ?: 1,
            category = s("category"),
            themePreviews = (f["themes"] as? Obj)?.fields.orEmpty().mapNotNull { (k, v) -> (v as? Str)?.v?.let { k to it } }.toMap(),
            added = s("added"),
            new = (f["new"] as? Bool)?.v == true,
            icon = s("icon"),
            iconFile = s("iconFile"),
            screens =
                ((f[WIDGET_SCREENS] ?: f["screens"]) as? Obj)?.fields.orEmpty().mapValues { (_, v) -> (v as? Lst)?.items.orEmpty().mapNotNull { (it as? Str)?.v } }
                    .filterValues { it.isNotEmpty() },
            pages = pages,
            elo = f["elo"]?.num()?.toInt(),
            stars = f["stars"]?.num()?.takeIf { it in 0.0..5.0 },
            ratings =
                (f["ratings"] as? Obj)?.fields.orEmpty().mapNotNull { (k, v) ->
                    v.num()?.toInt()?.takeIf { k.matches(RANKING_ID) }?.let { k to it }
                }.toMap(),
            goesWith =
                (f["with"] as? Lst)?.items.orEmpty().mapNotNull { v -> (v as? Str)?.v?.let(EntryRef::of) }
                    .filter { it.id.substringBefore('/') == author },
            previewData =
                (f["previewData"] as? Obj)?.fields?.let { d ->
                    PreviewRef((d["path"] as? Str)?.v ?: return@let null, (d["sha256"] as? Str)?.v ?: return@let null, d["screens"]?.num()?.toInt()?.coerceAtLeast(0) ?: 0)
                },
        )
    }

    fun withProblems(
        folder: String,
        text: String,
        exists: (EntryRef) -> Boolean,
    ): List<String> {
        val self = EntryRef.of(folder)
        return withLines(text).mapNotNull { line ->
            val other = EntryRef.of(line)
            when {
                other == null -> "with.txt names one folder per line, like panels/<author>/<name> (got $line)"
                other == self -> "with.txt names its own folder"
                other.id.substringBefore('/') != self?.id?.substringBefore('/') -> "with.txt can only name entries of the same author (got $line)"
                !exists(other) -> "with.txt names $line, which isn't in the store"
                else -> null
            }
        }
    }

    fun companions(
        withTxt: Map<String, String>,
        exists: (EntryRef) -> Boolean,
    ): Map<EntryRef, List<EntryRef>> {
        val pairs =
            withTxt.flatMap { (folder, text) ->
                val self = EntryRef.of(folder) ?: return@flatMap emptyList()
                withLines(text).filter { withProblems(folder, it, exists).isEmpty() }.mapNotNull(EntryRef::of).flatMap { listOf(self to it, it to self) }
            }
        return pairs.distinct().groupBy({ it.first }, { it.second })
    }

    private fun withLines(text: String) = text.lines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }

    /**
     * The store repo's order.txt: one widget id per line, shown first in that order; the rest follow by name.
     * Ids after a `...` line go last instead, in their order. Blank lines and `#` comments are ignored, and so are unknown ids.
     */
    fun ordered(
        entries: List<CatalogEntry>,
        order: String,
    ): List<CatalogEntry> {
        val lines = order.lines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
        val split = lines.indexOf("...").takeIf { it >= 0 } ?: lines.size
        val first = lines.take(split)
        val last = lines.drop(split + 1)
        val rank = { e: CatalogEntry ->
            when (e.id) {
                in first -> first.indexOf(e.id) - first.size
                in last -> 1 + last.indexOf(e.id)
                else -> 0
            }
        }
        return entries.sortedWith(compareBy(rank, { it.name }))
    }

    /** A rank file (rank.txt, rank-apps.txt) has one id per line, best first, with its Elo as a comment: `author/name  # 2204`. */
    fun elos(rank: String): Map<String, Int> =
        rank.lines().mapNotNull { line ->
            val id = line.substringBefore('#').trim().takeIf { it.isNotEmpty() && '#' in line } ?: return@mapNotNull null
            line.substringAfter('#').trim().toIntOrNull()?.let { id to it }
        }.toMap()

    fun stars(elos: Map<String, Int>): Map<String, Double> {
        val best = elos.entries.sortedByDescending { it.value }
        val last = (best.size - 1).coerceAtLeast(1)
        return best.withIndex().associate { (i, e) -> e.key to Math.round((5.0 - 1.2 * i / last) * 10) / 10.0 }
    }

    fun ratingsFor(
        id: String,
        models: Map<String, Map<String, Int>>,
    ): Map<String, Int> = models.mapNotNull { (model, elos) -> elos[id]?.let { model to it } }.toMap()

    /**
     * A widget's screens, under their own key: launchers up to 1.14.0 read `screens` for widgets too and squeeze
     * each picture into the tile's shape, so they mustn't see them. Apps and faces keep `screens`.
     */
    const val WIDGET_SCREENS = "widgetScreens"

    fun write(
        entries: List<CatalogEntry>,
        generated: String,
        list: String = "widgets",
    ): String {
        val sb = StringBuilder()
        sb.append("{\n  \"format\": $FORMAT,\n  \"generated\": ${q(generated)},\n  ${q(list)}: [")
        entries.forEachIndexed { i, e ->
            if (i > 0) sb.append(",")
            sb.append("\n    {")
            sb.append("\n      \"id\": ${q(e.id)}, \"name\": ${q(e.name)}, \"author\": ${q(e.author)}, \"version\": ${q(e.version)},")
            sb.append("\n      \"description\": ${q(e.description)}, \"license\": ${q(e.license)},")
            sb.append("\n      \"path\": ${q(e.path)}, \"sha256\": ${q(e.sha256)},")
            sb.append("\n      \"size\": ${e.size?.let { "[${it.first}, ${it.second}]" } ?: "null"},")
            sb.append("\n      \"requires\": {${e.requires.entries.joinToString(", ") { (m, p) -> "${q(m)}: [${p.joinToString(", ") { q(it) }}]" }}},")
            sb.append("\n      \"commands\": [${e.commands.joinToString(", ") { q(it) }}],")
            sb.append("\n      \"preview\": ${e.preview?.let(::q) ?: "null"},")
            sb.append("\n      \"owl\": ${e.owl}")
            e.category?.let { sb.append(",\n      \"category\": ${q(it)}") }
            if (e.themePreviews.isNotEmpty()) {
                sb.append(",\n      \"themes\": {")
                sb.append(e.themePreviews.entries.joinToString(",") { (t, p) -> "\n        ${q(t)}: ${q(p)}" })
                sb.append("\n      }")
            }
            e.added?.let { sb.append(",\n      \"added\": ${q(it)}") }
            if (e.new) sb.append(",\n      \"new\": true")
            e.icon?.let { sb.append(",\n      \"icon\": ${q(it)}") }
            e.iconFile?.let { sb.append(",\n      \"iconFile\": ${q(it)}") }
            if (e.screens.isNotEmpty()) {
                sb.append(",\n      ${q(if (list == "widgets") WIDGET_SCREENS else "screens")}: {")
                sb.append(e.screens.entries.joinToString(",") { (t, l) -> "\n        ${q(t)}: [${l.joinToString(", ") { q(it) }}]" })
                sb.append("\n      }")
            }
            e.elo?.let { sb.append(",\n      \"elo\": $it") }
            e.stars?.let { sb.append(",\n      \"stars\": $it") }
            if (e.ratings.isNotEmpty()) {
                val keys = e.ratings.keys.sortedWith(compareBy({ it != DEFAULT_RANKING }, { it }))
                sb.append(",\n      \"ratings\": {${keys.joinToString(", ") { "${q(it)}: ${e.ratings[it]}" }}}")
            }
            if (e.pages.isNotEmpty()) {
                sb.append(",\n      \"pages\": [")
                sb.append(e.pages.joinToString(",") { "\n        {\"path\": ${q(it.path)}, \"sha256\": ${q(it.sha256)}}" })
                sb.append("\n      ]")
            }
            if (e.goesWith.isNotEmpty()) sb.append(",\n      \"with\": [${e.goesWith.joinToString(", ") { q(it.folder) }}]")
            e.previewData?.let { sb.append(",\n      \"previewData\": {\"path\": ${q(it.path)}, \"sha256\": ${q(it.sha256)}${if (it.screens > 0) ", \"screens\": ${it.screens}" else ""}}") }
            sb.append("\n    }")
        }
        sb.append("\n  ]\n}\n")
        return sb.toString()
    }

    fun q(s: String): String = Json.write(Str(s))!!

    fun compareVersions(
        a: String,
        b: String,
    ): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun metaText(v: Value?): String? =
        when (v) {
            is Str -> v.v.trim()
            is Num -> v.toString()
            else -> null
        }
}
