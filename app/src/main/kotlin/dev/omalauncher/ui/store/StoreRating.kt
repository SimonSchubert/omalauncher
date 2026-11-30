package dev.omalauncher.ui.store

import dev.omalauncher.widgets.market.Catalog
import dev.omalauncher.widgets.market.CatalogEntry

/** [CatalogEntry.elo] and [CatalogEntry.stars] are [Catalog.DEFAULT_RANKING]'s. */
internal object StoreRating {
    const val DEFAULT = Catalog.DEFAULT_RANKING
    const val CLAUDE = "claude"
    const val GROK = "grok"

    fun family(id: String): String = id.substringBefore('-')

    fun models(entries: List<CatalogEntry>): List<String> {
        val ids = entries.flatMap { it.ratings.keys }.toMutableSet()
        if (entries.any { it.elo != null || DEFAULT in it.ratings }) ids += DEFAULT
        return listOf(DEFAULT).filter { it in ids } + (ids - DEFAULT).sorted()
    }

    /** A catalog from before per-model ratings keeps Claude's in [CatalogEntry.elo]. */
    fun elo(
        e: CatalogEntry,
        model: String,
    ): Int? = when {
        model in e.ratings -> e.ratings[model]
        model == DEFAULT -> e.elo
        else -> null
    }

    /** Claude's stars are the ones CI baked, so pins in the published order don't move them. */
    fun starsFor(
        entries: List<CatalogEntry>,
        model: String,
    ): Map<String, Double> {
        if (model == DEFAULT) return entries.mapNotNull { e -> e.stars?.let { e.id to it } }.toMap()
        return Catalog.stars(entries.mapNotNull { e -> elo(e, model)?.let { e.id to it } }.toMap())
    }

    fun byEntry(entries: List<CatalogEntry>): Map<String, Map<String, Double>> {
        val perModel = models(entries).associateWith { starsFor(entries, it) }
        return entries.associate { e -> e.id to perModel.mapNotNull { (m, s) -> s[e.id]?.let { m to it } }.toMap() }
    }

    fun average(stars: Collection<Double>): Double? = if (stars.isEmpty()) null else Math.round(stars.average() * 10) / 10.0
}
