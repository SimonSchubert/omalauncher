package dev.omalauncher.pp.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.omalauncher.pp.R
import dev.omalauncher.pp.linux.LauncherFont
import dev.omalauncher.pp.linux.TerminalFont
import dev.omalauncher.pp.linux.TerminalText
import dev.omalauncher.pp.terminal.TerminalLibrary
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.theme.StyleStore
import dev.omalauncher.pp.ui.BelowAnchorStart
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.ChoicePopup
import dev.omalauncher.pp.ui.LeftToRight
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.PanelPadding
import dev.omalauncher.pp.ui.bleed
import dev.omalauncher.pp.ui.frame
import dev.omalauncher.pp.ui.terminal.AsciiArt
import dev.omalauncher.pp.ui.terminal.SplashLoop
import dev.omalauncher.pp.ui.terminal.SplashThumbnail

@Composable
internal fun TerminalSection(
    font: TerminalFont,
    launcherFont: LauncherFont,
    style: StyleStore,
    agent: String?,
) {
    LaunchedEffect(Unit) { font.refreshFamilies() }
    Heading(R.string.style_terminal)
    if (TerminalLibrary.available) {
        val foot = stringResource(R.string.style_terminal_foot)
        val own = stringResource(R.string.style_terminal_omaterminal)
        val selected = if (style.style[Style.TERMINAL_BUILT_IN]) own else foot
        DropdownOption(
            stringResource(R.string.style_terminal_opens_in),
            value = { BasicText(selected, Modifier.weight(1f, fill = false), style = Mono.copy(color = Palette.foreground), maxLines = 1) },
        ) { close ->
            ChoicePopup(listOf(foot, own), selected, BelowAnchorStart, onDismiss = close, onPick = { pick ->
                style.update { it.with(Style.TERMINAL_BUILT_IN, pick == own) }
            }, label = { it })
        }
        OptionHint(stringResource(R.string.style_terminal_built_in_hint), Modifier.padding(bottom = 4.dp))
        if (style.style[Style.TERMINAL_BUILT_IN]) SplashOption(style, agent ?: stringResource(R.string.prompt_agent))
    }
    FontOption(font.families, font.family) { family -> style.update { it.with(Style.TERMINAL_FONT, family) } }
    OptionHint(stringResource(R.string.style_terminal_hint), Modifier.padding(bottom = 4.dp))
    NumberOption(R.string.style_text, TerminalText.entries.map { it.label to it.em.toDouble() }, Style.TERMINAL_TEXT, style, unit = " dp")
    val metrics = LocalResources.current.displayMetrics
    val columns = font.columns(minOf(metrics.widthPixels, metrics.heightPixels))
    OptionHint(pluralStringResource(R.plurals.style_terminal_size, columns, TerminalFont.format(font.size).removeSuffix(".0"), columns), Modifier.padding(top = 2.dp))
    Flag(R.string.style_keyboard_suggestions, R.string.style_on, R.string.style_off, style, Style.TERMINAL_SUGGESTIONS)
    OptionHint(stringResource(R.string.style_keyboard_suggestions_hint), Modifier.padding(bottom = 4.dp))
    Flag(R.string.style_keyboard_button, R.string.style_shown, R.string.style_hidden, style, Style.KEYBOARD_BUTTON)
    OptionHint(stringResource(R.string.style_keyboard_button_hint), Modifier.padding(bottom = 4.dp))
    LeftToRight { TerminalPreview(font, launcherFont) }
}

@Composable
private fun SplashOption(
    style: StyleStore,
    agent: String,
) {
    val picked = style.style[Style.TERMINAL_SPLASH]
    var previewing by remember { mutableStateOf<AsciiArt.Kind?>(null) }
    BasicText(stringResource(R.string.style_terminal_splash), Modifier.padding(top = 8.dp, bottom = 6.dp), style = Mono.copy(color = Palette.muted))
    LazyRow(Modifier.bleed(PanelPadding), contentPadding = PaddingValues(horizontal = PanelPadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AsciiArt.ALL, key = { it.name }) { kind ->
            val on = kind.name in picked
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SplashThumbnail(
                    kind,
                    Modifier
                        .width(120.dp)
                        .aspectRatio(4f / 3f)
                        .graphicsLayer { alpha = if (on) 1f else 0.35f }
                        .frame(2.dp, if (on) Palette.accent else Palette.border, Palette.background, radius = 12.dp)
                        .clickable {
                            style.update { s ->
                                val now = s[Style.TERMINAL_SPLASH]
                                s.with(Style.TERMINAL_SPLASH, Style.TERMINAL_SPLASH.options.filter { (it in now) != (it == kind.name) })
                            }
                        },
                )
                BracketAction(stringResource(R.string.style_preview), Palette.accent) { previewing = kind }
            }
        }
    }
    previewing?.let { SplashFullScreen(it, agent) { previewing = null } }
}

@Composable
private fun SplashFullScreen(
    kind: AsciiArt.Kind,
    agent: String,
    close: () -> Unit,
) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Palette.background)
                .systemBarsPadding()
                .clickable(remember { MutableInteractionSource() }, null, onClick = close),
        ) {
            SplashLoop(agent, kind)
        }
    }
}

/** foot draws at its pixel size and pad, wraps at its columns, and has no ligatures; the built-in terminal has the same cells. */
@Composable
private fun TerminalPreview(
    font: TerminalFont,
    launcherFont: LauncherFont,
) {
    val family by produceState<FontFamily?>(null, font.family) { value = launcherFont.family(font.family) }
    val density = LocalDensity.current
    val style =
        TextStyle(
            fontFamily = family ?: FontFamily.Monospace,
            fontSize = with(density) { font.emPx.toSp() },
            color = Palette.foreground,
            fontFeatureSettings = "liga 0, calt 0",
        )
    val measurer = rememberTextMeasurer()
    PreviewLabel()
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .frame(2.dp, Palette.border, Palette.background, radius = 12.dp)
            .padding(with(density) { font.padPx.toDp() }),
    ) {
        val cell = remember(style) { measurer.measure("0".repeat(100), style).size.width / 100f }
        val columns = (constraints.maxWidth / cell).toInt().coerceAtLeast(1)
        val palette = Palette.current
        BasicText(remember(columns, palette) { previewText(columns) }, style = style, softWrap = false)
    }
}

private class Run(
    val text: String,
    val color: String? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val background: String? = null,
)

private val PROMPT = listOf(Run("~", "green"), Run(" "), Run("❯", "blue"), Run(" "))

private val PREVIEW =
    listOf(
        PROMPT + Run("ls"),
        listOf(Run("Documents", "blue", bold = true), Run("  "), Run("Projects", "blue", bold = true), Run("  notes.md  "), Run("run.sh", "green")),
        PROMPT + Run("cat greet.py"),
        listOf(Run("def", "magenta"), Run(" "), Run("greet", "blue"), Run("(name):  "), Run("# 0O 1lI {} [] <=", "color8")),
        listOf(Run("    "), Run("\"\"\"Say hi, nicely.\"\"\"", "green", italic = true)),
        listOf(Run("    "), Run("return", "magenta"), Run(" "), Run("f\"hi {name}\"", "green")),
        PROMPT + Run("git status -s"),
        listOf(Run(" M", "red"), Run(" "), Run("greet.py", "cyan"), Run("  "), Run("??", "yellow"), Run(" "), Run("todo.txt", "cyan")),
        PROMPT + Run(" ", "background", background = "cursor"),
    )

private fun previewText(columns: Int) =
    buildAnnotatedString {
        PREVIEW.forEachIndexed { i, line ->
            if (i > 0) append('\n')
            var column = 0
            for (run in line) {
                val style =
                    SpanStyle(
                        color = run.color?.let(Palette::named) ?: Color.Unspecified,
                        fontWeight = if (run.bold) FontWeight.Bold else null,
                        fontStyle = if (run.italic) FontStyle.Italic else null,
                        background = run.background?.let(Palette::named) ?: Color.Unspecified,
                    )
                withStyle(style) {
                    for (c in run.text) {
                        if (column == columns) {
                            append('\n')
                            column = 0
                        }
                        append(c)
                        column++
                    }
                }
            }
        }
    }
