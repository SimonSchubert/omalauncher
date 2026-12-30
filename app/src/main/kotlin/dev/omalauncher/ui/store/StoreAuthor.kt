package dev.omalauncher.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.LocalPanelScrollEnd
import dev.omalauncher.ui.Mono
import dev.omalauncher.widgets.Market
import dev.omalauncher.widgets.lang.OwlKind

internal fun entriesBy(
    author: String,
    markets: List<Market>,
): List<Listed> = markets.flatMap { m -> m.entries.filter { it.author == author }.map { Listed(m, it) } }

@Composable
internal fun AuthorEntries(
    markets: List<Market>,
    entries: List<Listed>,
    grid: LazyGridState,
    theme: String?,
    linux: Boolean,
    ratingsOf: (Listed) -> Map<String, Double>,
    selected: String?,
    modifier: Modifier,
    onOpen: (Listed) -> Unit,
    onOpenApp: (String) -> Unit,
) {
    LaunchedEffect(entries.size) {
        val scrolled = grid.lastScrolledForward || grid.lastScrolledBackward
        if (!scrolled) grid.requestScrollToItem(0)
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = modifier.fillMaxSize(),
        state = grid,
        contentPadding = LocalPanelScrollEnd.current,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((market, listed) in entries.groupBy { it.market }) {
            val kind = market.kind
            item(key = "kind:$kind", span = { GridItemSpan(maxLineSpan) }) {
                Caption(stringResource(R.string.store_tab, stringResource(kindPlural(kind)), listed.size))
            }
            items(listed, key = { it.key }, span = { GridItemSpan(if (kind == OwlKind.App) maxLineSpan else 1) }) { l ->
                val stars = StoreRating.average(ratingsOf(l).values)
                when (kind) {
                    OwlKind.App -> AppRow(market, l.e, linux, stars, selected = l.key == selected, onOpen = { onOpen(l) }, onOpenApp = onOpenApp)
                    OwlKind.Widget -> Card(market, l.e, theme, linux, stars, selected = l.key == selected) { onOpen(l) }
                    else -> FullScreenCard(market, l.e, theme, linux, stars, selected = l.key == selected) { onOpen(l) }
                }
            }
        }
        if (markets.any { it.loading }) {
            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { Caption(stringResource(R.string.store_loading)) }
        }
        markets.firstNotNullOfOrNull { it.error }?.let { error ->
            item(key = "error", span = { GridItemSpan(maxLineSpan) }) { BasicText(error.resolve(), style = Mono.copy(color = Palette.red)) }
        }
    }
}
