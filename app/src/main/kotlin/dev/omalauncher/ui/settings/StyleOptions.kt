package dev.omalauncher.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.apps.IconPack
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Setting
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.StyleStore
import dev.omalauncher.theme.Toml
import dev.omalauncher.ui.ActionsRow
import dev.omalauncher.ui.BelowAnchorStart
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ChoicePopup
import dev.omalauncher.ui.Glyph
import dev.omalauncher.ui.LeftToRight
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Symbol
import dev.omalauncher.ui.TextAlignEnd
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.keyStepped
import dev.omalauncher.ui.passesKeys
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun Heading(
    @StringRes text: Int,
    actions: @Composable RowScope.() -> Unit = {},
) {
    ActionsRow(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), actions) {
        BasicText(stringResource(text), style = Mono.copy(color = Palette.accent), softWrap = false)
    }
}

@Composable
internal fun IconPackOption(style: StyleStore) {
    val context = LocalContext.current
    val packs by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { IconPack.installed(context) } }
    val selected = style.style[Style.ICON_PACK]
    val none = stringResource(R.string.style_icon_pack_none)
    val names = packs.toMap()
    val options = listOf<String?>(null) + packs.map { it.first } + listOfNotNull(selected?.takeIf { it !in names })
    val label = { pkg: String? -> if (pkg == null) none else names[pkg] ?: pkg }
    DropdownOption(
        stringResource(R.string.style_icon_pack),
        value = { BasicText(label(selected), Modifier.weight(1f, fill = false), style = Mono.copy(color = Palette.foreground), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) { close ->
        ChoicePopup(options, selected, BelowAnchorStart, onDismiss = close, onPick = { pkg -> style.update { it.with(Style.ICON_PACK, pkg) } }, label = label)
    }
}

@Composable
internal fun FontOption(
    families: List<String>,
    selected: String,
    label: (String) -> String = { it },
    onSelect: (String) -> Unit,
) {
    DropdownOption(
        stringResource(R.string.style_font),
        value = { BasicText(label(selected), Modifier.weight(1f, fill = false), style = Mono.copy(color = Palette.foreground), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    ) { close ->
        ChoicePopup(families, selected, BelowAnchorStart, onDismiss = close, onPick = onSelect, label = label)
    }
}

@Composable
internal fun DropdownOption(
    label: String,
    value: @Composable RowScope.() -> Unit,
    enabled: Boolean = true,
    popup: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OptionLabel(label)
        Box(Modifier.weight(1f, fill = false)) {
            Row(
                Modifier
                    .frame(1.dp, Palette.border, radius = 12.dp)
                    .clickable(enabled = enabled) { open = !open }
                    .padding(start = 14.dp, end = if (enabled) 10.dp else 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                value()
                if (enabled) Symbol(if (open) Glyph.ChevronUp else Glyph.ChevronDown, Palette.muted, Modifier.padding(start = 6.dp))
            }
            if (open && enabled) popup { open = false }
        }
    }
}

private val LabelWidth: Dp
    @Composable get() = 104.dp * (with(LocalDensity.current) { TextSize.Body.toDp() } / TextSize.Body.value.dp).coerceAtLeast(1f)

@Composable
internal fun OptionLabel(
    text: String,
    modifier: Modifier = Modifier,
) = BasicText(text, modifier.width(LabelWidth).padding(end = 8.dp), style = Mono.copy(color = Palette.muted))

@Composable
internal fun OptionHint(
    text: String,
    modifier: Modifier = Modifier,
) = BasicText(text, modifier.padding(start = LabelWidth), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))

@Composable
internal fun Stepper(
    @StringRes label: Int,
    style: StyleStore,
    vararg settings: Setting.Number,
) {
    val all = settings.toList()
    val setting = all.first()
    val value = style.style[setting]
    fun set(v: Double) = style.update { it.with(all) { s -> v.coerceIn(s.range) } }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OptionLabel(stringResource(label))
        val minus = remember { FocusRequester() }
        val plus = remember { FocusRequester() }
        LeftToRight {
            Row(Modifier.frame(1.dp, Palette.border, radius = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val down = value > setting.range.start
                val up = value < setting.range.endInclusive
                BasicText(
                    "−",
                    Modifier
                        .focusRequester(minus)
                        .passesKeys(plus)
                        .clickable(enabled = down) { set(ceil(value - 1)) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    style = Mono.copy(color = if (down) Palette.foreground else Palette.muted),
                )
                BasicText(Toml.format(value) + " dp", Modifier.widthIn(min = 64.dp), style = Mono.copy(textAlign = TextAlign.Center), softWrap = false)
                BasicText(
                    "+",
                    Modifier
                        .focusRequester(plus)
                        .passesKeys(minus)
                        .clickable(enabled = up) { set(floor(value + 1)) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    style = Mono.copy(color = if (up) Palette.foreground else Palette.muted),
                )
            }
        }
        if (all.any { style.style[it] != it.default }) {
            BracketAction(stringResource(R.string.style_reset), Palette.muted, Modifier.passesKeys(minus, plus)) { style.update { it.with(all) { s -> s.default } } }
        }
    }
    if (style.style.common(all) == null) OptionHint(stringResource(R.string.style_differ_step), Modifier.padding(bottom = 4.dp))
}

@Composable
internal fun NumberSlider(
    @StringRes label: Int,
    style: StyleStore,
    setting: Setting.Number,
    dragged: MutableState<Double?>,
) {
    val value = dragged.value ?: style.style[setting]
    val range = setting.range
    fun at(
        x: Float,
        width: Int,
    ): Double {
        val f = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
        return Math.round((range.start + f * (range.endInclusive - range.start)) * 100) / 100.0
    }

    fun drop() {
        dragged.value?.let { v -> style.update { it.with(setting, v) } }
        dragged.value = null
    }
    val accent = Palette.accent
    val track = Palette.surface
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OptionLabel(stringResource(label))
        Spacer(
            Modifier
                .weight(1f)
                .height(40.dp)
                .keyStepped(vertical = false) { by, fine ->
                    val span = range.endInclusive - range.start
                    val v = Math.round((value + by * span / (if (fine) 100 else 20)).coerceIn(range.start, range.endInclusive) * 100) / 100.0
                    if (v == value) return@keyStepped false
                    style.update { it.with(setting, v) }
                    true
                }.pointerInput(setting) {
                    detectTapGestures { tap ->
                        val v = at(tap.x, size.width)
                        style.update { it.with(setting, v) }
                    }
                }
                .pointerInput(setting) {
                    detectHorizontalDragGestures(onDragEnd = ::drop, onDragCancel = ::drop) { change, _ ->
                        change.consume()
                        dragged.value = at(change.position.x, size.width)
                    }
                }.drawBehind {
                    val f = ((value - range.start) / (range.endInclusive - range.start)).toFloat().coerceIn(0f, 1f)
                    val line = 4.dp.toPx()
                    val thumbW = 10.dp.toPx()
                    val thumbH = 20.dp.toPx()
                    val cy = size.height / 2
                    drawRect(track, Offset(0f, cy - line / 2), Size(size.width, line))
                    drawRect(accent, Offset(0f, cy - line / 2), Size(size.width * f, line))
                    drawRoundRect(accent, Offset((size.width - thumbW) * f, cy - thumbH / 2), Size(thumbW, thumbH), CornerRadius(3.dp.toPx() * LauncherStyle.cornerScale))
                },
        )
        BasicText(Toml.format(value), Modifier.widthIn(min = 56.dp).padding(start = 12.dp), style = Mono.copy(textAlign = TextAlignEnd), softWrap = false)
        BracketAction(stringResource(R.string.style_reset), Palette.muted) { style.update { it.with(setting, setting.default) } }
    }
}

@Composable
internal fun Flag(
    @StringRes label: Int,
    @StringRes on: Int,
    @StringRes off: Int,
    style: StyleStore,
    vararg settings: Setting.Flag,
) {
    val all = settings.toList()
    val selected =
        when (style.style.common(all)) {
            true -> 0
            false -> 1
            null -> -1
        }
    StyleOption(label, listOf(stringResource(on), stringResource(off)), selected, stringResource(R.string.style_differ)) { i -> style.update { it.with(all) { i == 0 } } }
}

@Composable
internal fun ChoiceOption(
    @StringRes label: Int,
    presets: List<Pair<Int, String>>,
    setting: Setting.Choice,
    style: StyleStore,
) {
    val value = style.style[setting]
    StyleOption(label, presets.map { stringResource(it.first) }, presets.indexOfFirst { it.second == value }, value) { i ->
        style.update { it.with(setting, presets[i].second) }
    }
}

@Composable
internal fun NumberOption(
    @StringRes label: Int,
    presets: List<Pair<Int, Double>>,
    setting: Setting.Number,
    style: StyleStore,
    unit: String = "",
) {
    val value = style.style[setting]
    StyleOption(label, presets.map { stringResource(it.first) }, presets.indexOfFirst { it.second == value }, Toml.format(value) + unit) { i ->
        style.update { it.with(setting, presets[i].second) }
    }
}

@Composable
internal fun CountOption(
    @StringRes label: Int,
    setting: Setting.Count,
    style: StyleStore,
) {
    val counts = setting.range.toList()
    StyleOption(label, counts.map(Int::toString), counts.indexOf(style.style[setting])) { i -> style.update { it.with(setting, counts[i]) } }
}

@Composable
private fun StyleOption(
    @StringRes label: Int,
    options: List<String>,
    selected: Int,
    custom: String? = null,
    onSelect: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OptionLabel(stringResource(label))
        Segments(options, selected, onSelect)
    }
    if (selected < 0 && custom != null) OptionHint(stringResource(R.string.style_custom, custom), Modifier.padding(bottom = 4.dp))
}

@Composable
internal fun Segments(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        Row(Modifier.frame(1.dp, Palette.border, radius = 12.dp)) {
            options.forEachIndexed { i, option ->
                val active = i == selected
                BasicText(
                    option,
                    Modifier
                        .background(if (active) Palette.accent else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    style = Mono.copy(color = if (active) Palette.background else Palette.foreground),
                    softWrap = false,
                )
            }
        }
    }
}
