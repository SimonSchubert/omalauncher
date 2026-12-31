package dev.omalauncher.ui.store

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import dev.omalauncher.ui.LocalPanelScrollEnd
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.Paste
import dev.omalauncher.widgets.market.Share
import dev.omalauncher.widgets.market.ShareError
import dev.omalauncher.widgets.market.Shared
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.CodeBlock
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.Mark
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize

private class Received(
    val shared: Shared,
) {
    val kind = OwlKind.of(shared.text)
    val risks = shared.risks
}

/** Nobody reviewed a shared widget: only "add to page" (for an app, "add to app drawer") installs it. */
@Composable
fun SharedWidgetScreen(
    engine: WidgetEngine,
    link: String,
    page: Int,
    onReview: (path: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val result by produceState<Result<Received>?>(null, link) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { Received(Shared(Share.pasteId(link)?.let { Share.received(Paste.download(it, userAgent())) } ?: Share.decode(link))) }
            }
    }
    var showSource by remember(link) { mutableStateOf(false) }
    val kind = result?.getOrNull()?.kind ?: OwlKind.Widget
    val app = kind == OwlKind.App
    OverlayPanel(stringResource(R.string.store_shared_title, stringResource(kindName(kind))), onDismiss, contentWidth = ReadingWidth, scrollsUnderBars = true) {
        val result = result
        if (result == null) {
            if (Share.pasteId(link) != null) BasicText(stringResource(R.string.store_shared_fetching, Paste.HOST), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Body))
            return@OverlayPanel
        }
        val received = result.getOrNull()
        if (received == null) {
            val why = (result.exceptionOrNull() as? ShareError)?.text(LocalResources.current) ?: stringResource(R.string.store_shared_unreadable)
            BasicText(stringResource(R.string.store_shared_not_widget, why), style = Mono.copy(color = Palette.red, fontSize = TextSize.Body))
            return@OverlayPanel
        }
        val shared = received.shared
        val p = shared.program
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalPanelScrollEnd.current), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(shared.name.ifEmpty { stringResource(if (app) R.string.store_shared_unnamed_app else R.string.store_shared_unnamed_widget) }, style = Mono.copy(fontSize = TextSize.Title))
            if (p != null) {
                val size = p.size?.let { " · ${it.first}x${it.second}" } ?: ""
                val version = shared.version.takeIf { it.isNotEmpty() }?.let { " · v$it" } ?: ""
                BasicText(stringResource(R.string.store_shared_info, version + size, shared.text.toByteArray(Charsets.UTF_8).size / 1024.0), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                if (shared.description.isNotEmpty()) BasicText(shared.description, style = Mono.copy(fontSize = TextSize.Body))
            }
            Spacer(Modifier.height(4.dp))
            BasicText(
                stringResource(R.string.store_shared_warning),
                Modifier.fillMaxWidth().background(Palette.red.copy(alpha = 0.12f)).padding(8.dp),
                style = Mono.copy(color = Palette.red, fontSize = TextSize.Small),
            )

            when {
                shared.error != null -> BasicText(shared.error.orEmpty(), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
                p != null && p.level > Compiler.LEVEL ->
                    BasicText(stringResource(R.string.store_shared_needs_newer, p.level), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
                else -> {
                    val same = engine.sharedWidgetIsSame(shared)
                    when (same) {
                        true -> AddedMark(kind)
                        false ->
                            BracketAction(stringResource(R.string.store_shared_replace, shared.name), Palette.accent) {
                                scope.launch {
                                    context.orToast { engine.addSharedWidget(shared, page) } ?: return@launch
                                    onDismiss()
                                }
                            }
                        null ->
                            BracketAction(
                                when (kind) {
                                    OwlKind.App -> stringResource(R.string.store_add_to_drawer)
                                    OwlKind.Face -> stringResource(R.string.store_add_as_face)
                                    OwlKind.Widget -> stringResource(R.string.store_add_to_page, page)
                                    OwlKind.Panel -> stringResource(R.string.store_add_to_panels)
                                    OwlKind.Keybar, OwlKind.Strip, OwlKind.Wallpaper -> stringResource(R.string.store_add_to_widgets_folder)
                                },
                                Palette.accent,
                            ) {
                                scope.launch {
                                    context.orToast { engine.addSharedWidget(shared, page) } ?: return@launch
                                    onDismiss()
                                }
                            }
                    }
                    if (!engine.linux && p?.needsLinux == true) NeedsLinuxNote(app)
                }
            }

            if (p != null) {
                Spacer(Modifier.height(4.dp))
                for (risk in received.risks) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Mark("⚠", "warning", Palette.red, fontSize = TextSize.Small)
                        BasicText(risk, style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
                    }
                }
                InstallDisclosure(shared.requires, shared.commands)
            }

            Spacer(Modifier.height(4.dp))
            BasicText(
                stringResource(if (showSource) R.string.store_hide_file else R.string.store_show_file),
                Modifier.clickable { showSource = !showSource }.padding(vertical = 6.dp),
                style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small),
            )
            if (showSource) {
                CodeBlock(shared.text)
            }
            BasicText(
                stringResource(R.string.store_review_with_agent),
                Modifier.clickable { scope.launch { context.orToast { engine.saveForReview(shared) }?.let(onReview) } }.padding(vertical = 6.dp),
                style = Mono.copy(color = Palette.accent, fontSize = TextSize.Small),
            )
        }
    }
}
