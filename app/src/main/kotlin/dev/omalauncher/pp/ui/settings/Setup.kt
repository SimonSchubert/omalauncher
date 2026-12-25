package dev.omalauncher.pp.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.pp.R
import dev.omalauncher.pp.linux.AGENTS
import androidx.compose.runtime.rememberCoroutineScope
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.theme.BundledTheme
import dev.omalauncher.pp.theme.ThemeStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.bleed
import dev.omalauncher.pp.ui.focusFromKey
import dev.omalauncher.pp.ui.frame
import dev.omalauncher.pp.theme.hexColor
import dev.omalauncher.pp.ui.holdsKeys
import dev.omalauncher.pp.ui.passesKeys
import dev.omalauncher.pp.ui.takesPassedKeys

@Composable
internal fun SetupScreen(runtime: Runtime) {
    val themes = runtime.themes
    var linux by rememberSaveable { mutableStateOf(false) }
    // Claude Code first, like Omarchy's default agent.
    var picked by rememberSaveable { mutableStateOf(listOf(AGENTS.first().bin)) }
    var started by remember { mutableStateOf(false) }
    val install = rememberLinuxInstall(runtime)
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun fetchTheme() {
        error = null
        scope.launch {
            error = themes.fetchPicked()
            if (error == null) runtime.finishWelcome()
        }
    }
    val pickedFocus = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().holdsKeys(start = pickedFocus), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = Gutter, vertical = 32.dp),
            ) {
                Wordmark()
                if (started) {
                    ThemeDownloadProgress(themes.choices.firstOrNull { it.name == themes.picked }?.title?.lowercase() ?: themes.picked, error, onRetry = ::fetchTheme, onSkip = runtime::finishWelcome)
                } else {
                    Welcome(themes, pickedFocus, linux, { linux = !linux }, picked) { bin -> picked = if (bin in picked) picked - bin else picked + bin }
                }
            }
        }
        if (!started) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = Gutter, end = Gutter, top = 12.dp, bottom = 16.dp)) {
                Appear(3) {
                    StartButton(linux) {
                        started = true
                        if (linux) install(picked)
                        fetchTheme()
                    }
                }
            }
        }
    }
}

@Composable
private fun Wordmark() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (name in listOf("red", "yellow", "green", "cyan", "blue", "magenta")) {
            Box(Modifier.size(width = 22.dp, height = 8.dp).background(Palette.named(name) ?: Palette.accent))
        }
    }
    Spacer(Modifier.height(20.dp))
    BasicText("◆ omalauncher++", style = Mono.copy(color = Palette.accent, fontSize = 28.sp, fontWeight = FontWeight.Bold))
}

@Composable
private fun Welcome(
    themes: ThemeStore,
    pickedFocus: FocusRequester,
    linux: Boolean,
    onToggleLinux: () -> Unit,
    picked: List<String>,
    onToggle: (String) -> Unit,
) {
    Appear(0) {
        Column {
            Spacer(Modifier.height(10.dp))
            BasicText(stringResource(R.string.linux_welcome_title), style = Mono.copy(fontSize = TextSize.Large))
            Spacer(Modifier.height(10.dp))
            BasicText(
                stringResource(R.string.linux_welcome_body),
                style = Mono.copy(color = Subtle, lineHeight = 20.sp),
            )
        }
    }
    Spacer(Modifier.height(32.dp))
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(themes.picked) {
        if (!first) delay(PrefetchSettle)
        first = false
        themes.prefetch(themes.picked)
    }
    Appear(1) {
        ThemeStrip(themes, pickOnFocus = true, pickedFocus = pickedFocus)
    }
    Spacer(Modifier.height(32.dp))
    Appear(2) {
        Column {
            Label(stringResource(R.string.linux_welcome_linux))
            Spacer(Modifier.height(12.dp))
            Choice(stringResource(R.string.linux_welcome_choice), stringResource(R.string.linux_welcome_choice_detail), linux, onToggleLinux)
            if (linux) {
                Spacer(Modifier.height(24.dp))
                AgentPicker(picked, onToggle)
            }
        }
    }
}

@Composable
private fun StartButton(
    linux: Boolean,
    onStart: () -> Unit,
) {
    Column {
        PrimaryButton(stringResource(if (linux) R.string.linux_welcome_start_linux else R.string.linux_welcome_start), Modifier.passesKeys(), onStart)
        BasicText(
            stringResource(if (linux) R.string.linux_welcome_start_linux_hint else R.string.linux_welcome_start_hint),
            Modifier.padding(top = 10.dp).fillMaxWidth(),
            style = Mono.copy(color = Subtle, fontSize = TextSize.Small, lineHeight = 16.sp),
        )
    }
}

@Composable
private fun ThemeDownloadProgress(
    theme: String,
    error: String?,
    onRetry: () -> Unit,
    onSkip: () -> Unit,
) {
    Spacer(Modifier.height(10.dp))
    BasicText(
        if (error != null) stringResource(R.string.linux_welcome_theme_failed) else stringResource(R.string.linux_welcome_getting, theme),
        style = Mono.copy(fontSize = TextSize.Large, color = if (error != null) Palette.red else Palette.foreground),
    )
    Spacer(Modifier.height(28.dp))
    StageRow(
        label = stringResource(R.string.linux_welcome_wallpaper),
        status = if (error != null) StageStatus.Failed else StageStatus.Running,
        detail = error,
        progress = null,
    )
    if (error != null) {
        Spacer(Modifier.height(28.dp))
        PrimaryButton(stringResource(R.string.linux_try_again), Modifier.takesPassedKeys().passesKeys(), onRetry)
        BasicText(
            stringResource(R.string.linux_welcome_skip),
            Modifier.padding(top = 16.dp).clickable(onClick = onSkip),
            style = Mono.copy(color = Palette.accent, fontSize = TextSize.Body),
        )
        BasicText(
            stringResource(R.string.linux_welcome_skip_hint),
            Modifier.padding(top = 6.dp),
            style = Mono.copy(color = Subtle, fontSize = TextSize.Small, lineHeight = 16.sp),
        )
    }
}

@Composable
internal fun ThemeStrip(
    themes: ThemeStore,
    gutter: Dp = Gutter,
    onPick: (BundledTheme) -> Unit = themes::pick,
    onBrowse: (() -> Unit)? = null,
    pickOnFocus: Boolean = false,
    pickedFocus: FocusRequester? = null,
    listState: LazyListState? = null,
) {
    RescanThemes(themes)
    val list = themes.choices
    if (list.isEmpty()) return
    Column {
        Row {
            Label(stringResource(R.string.linux_theme_label))
            Spacer(Modifier.weight(1f))
            BasicText(
                list.firstOrNull { it.name == themes.picked }?.title?.lowercase().orEmpty(),
                style = Mono.copy(color = Subtle, fontSize = TextSize.Small),
            )
        }
        Spacer(Modifier.height(12.dp))
        val start = list.indexOfFirst { it.name == themes.picked }.coerceAtLeast(0)
        LazyRow(
            Modifier.bleed(gutter),
            state = listState ?: rememberLazyListState(initialFirstVisibleItemIndex = start),
            contentPadding = PaddingValues(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(list, key = { it.name }) { theme ->
                val selected = theme.name == themes.picked
                ThemeSwatch(theme, selected, pickOnFocus, pickedFocus) { onPick(theme) }
            }
            if (onBrowse != null) item(key = "browse") { BrowseSwatch(onBrowse) }
        }
    }
}

@Composable
private fun ThemeSwatch(
    theme: BundledTheme,
    selected: Boolean,
    pickOnFocus: Boolean,
    picked: FocusRequester?,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    fun color(key: String) = hexColor(theme.colors[key]) ?: Color.Gray
    val border by animateColorAsState(if (selected) Palette.accent else Palette.border, label = "swatch")
    Column(
        Modifier
            .width(112.dp)
            .frame(if (selected) 2.dp else 1.dp, border, color("background"), radius = 12.dp)
            .then(if (selected && picked != null) Modifier.focusRequester(picked) else Modifier)
            .onFocusChanged {
                if (!pickOnFocus || !it.isFocused || selected) return@onFocusChanged
                // As setup first shows, Android gives the strip's first swatch focus by itself.
                if (focusFromKey()) onClick() else view.post { picked?.requestFocus() }
            }
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        BasicText(theme.title.lowercase(), style = Mono.copy(color = color("foreground"), fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (key in listOf("accent", "red", "yellow", "green", "magenta")) {
                Box(Modifier.size(width = 14.dp, height = 6.dp).background(color(key)))
            }
        }
    }
}

@Composable
private fun BrowseSwatch(onClick: () -> Unit) {
    Column(
        Modifier
            .width(112.dp)
            .frame(1.dp, Palette.border, Palette.surface, radius = 12.dp)
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        BasicText(stringResource(R.string.linux_more_themes), style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(5) { Box(Modifier.size(width = 14.dp, height = 6.dp).background(Palette.border)) }
        }
    }
}

/** Some Omarchy themes' dim colors match their surfaces: white's dark_foreground is its lighter_background. */

private val Gutter = 24.dp

private const val PrefetchSettle = 700L
