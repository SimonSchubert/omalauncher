package dev.omalauncher.ui.store

import dev.omalauncher.widgets.market.Catalog
import dev.omalauncher.widgets.market.CatalogEntry

/**
 * The store's stars from each model's ranking, and their average, which is what the store shows. Each model has its
 * own votes and rank file; [CatalogEntry.elo] and [CatalogEntry.stars] are [Catalog.DEFAULT_RANKING]'s.
 */
internal object StoreRating {
    const val DEFAULT = Catalog.DEFAULT_RANKING
    const val CLAUDE = "claude"
    const val GROK = "grok"

    /** The model family a ranking id belongs to, the part before its first dash: claude-sonnet is claude, grok-4.7 grok. */
    fun family(id: String): String = id.substringBefore('-')

    /** Models that scored something in [entries], Claude first, then the others by id. */
    fun models(entries: List<CatalogEntry>): List<String> {
        val ids = entries.flatMap { it.ratings.keys }.toMutableSet()
        if (entries.any { it.elo != null || DEFAULT in it.ratings }) ids += DEFAULT
        return listOf(DEFAULT).filter { it in ids } + (ids - DEFAULT).sorted()
    }

    /** [e]'s Elo from [model]. A catalog from before per-model ratings keeps Claude's in [CatalogEntry.elo]. */
    fun elo(
        e: CatalogEntry,
        model: String,
    ): Int? = when {
        model in e.ratings -> e.ratings[model]
        model == DEFAULT -> e.elo
        else -> null
    }

    /**
     * Stars for [model] across [entries], which are one catalog. Claude's are the ones CI baked, so pins in
     * the published order don't move them. Another model's go by its own places.
     */
    fun starsFor(
        entries: List<CatalogEntry>,
        model: String,
    ): Map<String, Double> {
        if (model == DEFAULT) return entries.mapNotNull { e -> e.stars?.let { e.id to it } }.toMap()
        return Catalog.stars(entries.mapNotNull { e -> elo(e, model)?.let { e.id to it } }.toMap())
    }

    /** Each entry's stars from each model that rated it, in [models]' order: id to model to stars. */
    fun byEntry(entries: List<CatalogEntry>): Map<String, Map<String, Double>> {
        val perModel = models(entries).associateWith { starsFor(entries, it) }
        return entries.associate { e -> e.id to perModel.mapNotNull { (m, s) -> s[e.id]?.let { m to it } }.toMap() }
    }

    /** The mean of [stars] to tenths, as the store shows it: Claude's 5.0 and Grok's 4.0 make 4.5. Null when none rated it. */
    fun average(stars: Collection<Double>): Double? = if (stars.isEmpty()) null else Math.round(stars.average() * 10) / 10.0
}
