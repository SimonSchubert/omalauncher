package dev.omalauncher.ui.store

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.widgets.Market
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.CatalogEntry
import java.util.Locale

private val CardIconSize = 32.dp

@Composable
internal fun Modifier.runningLine(
    color: Color,
    radius: Dp,
): Modifier {
    val at = rememberInfiniteTransition(label = "running line").animateFloat(0f, 1f, infiniteRepeatable(tween(RUNNING_LINE_MS, easing = LinearEasing)), label = "running line")
    return drawWithCache {
        val w = 1.5.dp.toPx()
        val inner = Size(size.width - w, size.height - w)
        val frame = Path().apply { addOutline(LauncherStyle.shape(radius).createOutline(inner, layoutDirection, this@drawWithCache)) }
        frame.translate(Offset(w / 2, w / 2))
        val measure = PathMeasure().apply { setPath(frame, false) }
        val length = measure.length
        val stroke = Stroke(w)
        val line = Path()
        onDrawWithContent {
            drawContent()
            val start = at.value * length
            val end = start + length / 4
            line.reset()
            measure.getSegment(start, minOf(end, length), line, true)
            if (end > length) measure.getSegment(0f, end - length, line, true)
            drawPath(line, color, style = stroke)
        }
    }
}

private const val RUNNING_LINE_MS = 2400

@Composable
internal fun rememberPreview(
    market: Market,
    e: CatalogEntry,
    theme: String?,
): ImageBitmap? {
    val look = market.drawnLook(e, tileLook())
    val preview by produceState<ImageBitmap?>(null, e.previewFor(theme), look) { value = market.preview(e, theme, look) }
    return preview
}

@Composable
internal fun tileLook(): String {
    val style = LauncherStyle.style
    val settings = listOf(Style.FONT, Style.TILE_OPACITY, Style.TILE_FROST, Style.TILE_BORDER_WIDTH, Style.TILE_BORDER, Style.CORNER_SCALE).map { style[it] }
    return (listOf(Palette.current.named.hashCode(), Palette.isLight, LocalDensity.current.density, LocalLayoutDirection.current) + settings).joinToString("-")
}

@Composable
private fun rememberIcon(
    market: Market,
    e: CatalogEntry,
    size: Dp,
): ImageBitmap? {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val accent = Palette.accent.toArgb()
    val icon by produceState<ImageBitmap?>(null, e.icon, e.iconFile, px, accent) { value = market.icon(e, px, accent) }
    return icon
}

@Composable
private fun rememberCardPreview(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    portrait: Float? = null,
    width: Dp = CardPreviewWidth,
): ImageBitmap? {
    val density = LocalDensity.current
    val w = with(density) { width.roundToPx() }
    val (h, top) =
        when {
            portrait != null -> (w * portrait).toInt() to portrait
            else -> with(density) { CardPreviewHeight.roundToPx() } to (if (market.kind == OwlKind.Widget) null else CardPreviewHeight / CardPreviewMinWidth)
        }
    val look = market.drawnLook(e, tileLook())
    val preview by produceState<ImageBitmap?>(null, e.previewFor(theme), w, h, look) { value = market.thumbnail(e, theme, w, h, top, look) }
    return preview
}

private val CardPreviewHeight = 104.dp

private val CardPreviewMinWidth = 150.dp - 16.dp

private val CardPreviewWidth = 150.dp * 2 + 8.dp - 16.dp

@Composable
internal fun EntryCard(
    l: Listed,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    fullScreen: Boolean,
    onOpen: () -> Unit,
    onOpenApp: (String) -> Unit,
) = when {
    l.market.kind == OwlKind.App -> AppRow(l.market, l.e, linux, stars, selected, onOpen, onOpenApp)
    fullScreen -> FullScreenCard(l.market, l.e, theme, linux, stars, selected, onOpen)
    else -> Card(l.market, l.e, theme, linux, stars, selected, onOpen)
}

@Composable
private fun Card(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val preview = rememberCardPreview(market, e, theme)
    CardFrame(selected, onOpen) {
        Box(Modifier.fillMaxWidth().height(CardPreviewHeight), contentAlignment = Alignment.Center) {
            if (preview != null && market.kind != OwlKind.Widget) {
                Image(preview, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth)
            } else if (preview != null) {
                Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                Box(Modifier.fillMaxSize().background(Palette.surface), contentAlignment = Alignment.Center) {
                    BasicText(e.name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryIcon(market, e, CardIconSize)
            CardLabel(market, e, linux, stars, Modifier.weight(1f))
        }
    }
}

private fun Modifier.card(
    selected: Boolean,
    onOpen: () -> Unit,
) = frame(1.dp, if (selected) Palette.accent else Palette.border, radius = 12.dp).clickable(onClick = onOpen)

@Composable
private fun CardFrame(
    selected: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    padding: Dp = 8.dp,
    gap: Dp = 4.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.card(selected, onOpen).padding(padding), verticalArrangement = Arrangement.spacedBy(gap), content = content)

@Composable
internal fun EntryIcon(
    market: Market,
    e: CatalogEntry,
    size: Dp,
) {
    if (e.icon == null && e.iconFile == null) return
    val icon = rememberIcon(market, e, size)
    Box(Modifier.size(size)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
private fun ScreenTop(
    preview: ImageBitmap?,
    name: String,
    top: Float,
) = Box(Modifier.fillMaxWidth().aspectRatio(1 / top).clip(RoundedCornerShape(8.dp)).background(Palette.surface), contentAlignment = Alignment.Center) {
    preview?.let { Image(it, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth) }
        ?: BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
}

@Composable
private fun CardLabel(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    stars: Double?,
    modifier: Modifier = Modifier,
    shape: Boolean = true,
    description: String? = null,
) {
    val (status, color) = cardStatus(market, e, linux, shape)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(if (market.kind == OwlKind.Wallpaper) "▶ ${e.name}" else e.name, Modifier.weight(1f, fill = false), style = Mono.copy(fontSize = TextSize.Body), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (e.new) NewBadge()
        }
        description?.let { BasicText(it, style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Small), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(status, Modifier.weight(1f), style = Mono.copy(color = color, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
            stars?.let { stars ->
                val label = stringResource(R.string.store_ai_stars, starsText(stars))
                BasicText(
                    "${starsText(stars)} ★",
                    Modifier.clearAndSetSemantics { contentDescription = label },
                    style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                    maxLines = 1,
                )
            }
        }
    }
}

internal fun starsText(stars: Double) = String.format(Locale.getDefault(), "%.1f", stars)

@Composable
private fun cardStatus(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    shape: Boolean = true,
): Pair<String, Color> {
    val busy = market.busy[e.id]
    return when {
        busy != null -> stringResource(busy) to Palette.accent
        market.hasUpdate(e) -> stringResource(R.string.store_update_available) to Palette.accent
        market.installedVersion(e) != null -> stringResource(R.string.store_installed) to Palette.green
        !e.supported -> stringResource(R.string.store_needs_newer) to Palette.red
        !linux && e.needsLinux -> stringResource(R.string.store_needs_linux) to Palette.muted
        else -> "${category(e)}${if (shape) shapeText(market, e) else pagesText(e)}" to Palette.muted
    }
}

@Composable
private fun FullScreenCard(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val preview = rememberCardPreview(market, e, theme, portrait = FullScreenPreviewTop)
    CardFrame(selected, onOpen) {
        ScreenTop(preview, e.name, FullScreenPreviewTop)
        CardLabel(market, e, linux, stars, shape = false)
    }
}

private const val FullScreenPreviewTop = 2f

private val FeaturedWidth = 168.dp

private const val FeaturedTop = 1.7f

internal val AppRowMinWidth = 320.dp

private val AppRowIconSize = 56.dp

@Composable
internal fun FeaturedCard(
    market: Market,
    e: CatalogEntry,
    theme: String?,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val preview = rememberCardPreview(market, e, theme, portrait = FeaturedTop, width = FeaturedWidth)
    CardFrame(selected, onOpen, Modifier.width(FeaturedWidth), padding = 6.dp, gap = 6.dp) {
        ScreenTop(preview, e.name, FeaturedTop)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryIcon(market, e, CardIconSize)
            CardLabel(market, e, linux, stars, Modifier.weight(1f), shape = false)
        }
    }
}

@Composable
private fun AppRow(
    market: Market,
    e: CatalogEntry,
    linux: Boolean,
    stars: Double?,
    selected: Boolean,
    onOpen: () -> Unit,
    onOpenApp: (String) -> Unit,
) = Row(
    Modifier.fillMaxWidth().card(selected, onOpen).padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    EntryIcon(market, e, AppRowIconSize)
    CardLabel(market, e, linux, stars, Modifier.weight(1f), shape = false, description = e.description)
    val installed = market.installedVersion(e)
    if (installed != null && market.busy[e.id] == null && !market.hasUpdate(e) && (linux || !e.needsLinux)) {
        BracketAction(stringResource(R.string.store_open), Palette.accent) { onOpenApp(installed.file) }
    }
}

@Composable
internal fun NewBadge() =
    BasicText(
        stringResource(R.string.store_badge_new),
        Modifier.frame(1.dp, Palette.accent, Palette.accent.copy(alpha = 0.15f), radius = 6.dp).padding(horizontal = 5.dp, vertical = 1.dp),
        style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small),
    )
