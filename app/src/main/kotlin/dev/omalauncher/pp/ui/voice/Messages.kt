package dev.omalauncher.pp.ui.voice

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.graphics.decodeForScreen
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.Icons
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.voice.VoiceSession
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val HEARING = "hearing"

@Composable
private fun Hearing(
    text: String,
    onErase: () -> Unit,
) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
    val shape = LauncherStyle.shape(14.dp)
    val line = Palette.accent.copy(alpha = 0.7f)
    Row(
        Modifier
            .widthIn(max = 300.dp)
            .drawBehind {
                val outline = shape.createOutline(size, layoutDirection, this)
                val dash = 5.dp.toPx()
                drawOutline(outline, line, style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.8f))))
            }.padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text,
            Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
            style = Mono.copy(color = Palette.foreground.copy(alpha = 0.8f)),
        )
        Box(Modifier.size(40.dp).clip(LauncherStyle.shape(20.dp)).clickable(onClick = onErase), contentAlignment = Alignment.Center) {
            Image(Icons.Close, stringResource(R.string.voice_erase), Modifier.size(18.dp), colorFilter = ColorFilter.tint(Palette.muted))
        }
    }
}

@Composable
internal fun Message(
    e: VoiceSession.Entry,
    bitmaps: MutableMap<String, ImageBitmap>,
    onErase: () -> Unit,
    onImage: (String) -> Unit,
) {
    when (e.who) {
        HEARING -> Hearing(e.text, onErase)
        "you" ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                SelectionContainer {
                    BasicText(
                        e.text,
                        Modifier.widthIn(max = 300.dp).clip(LauncherStyle.shape(14.dp)).background(Palette.surface).padding(horizontal = 12.dp, vertical = 8.dp),
                        style = Mono.copy(color = Palette.foreground),
                    )
                }
            }
        "note" -> SelectionContainer { BasicText("· " + e.text, Modifier.fillMaxWidth(), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small)) }
        "you-image" -> {
            val file = e.text.substringBefore('|')
            val bitmap = rememberBitmap(file, 600, bitmaps)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.widthIn(max = 220.dp).heightIn(max = 220.dp).clip(LauncherStyle.shape(14.dp)).background(Palette.surface).clickable { onImage(file) }) {
                    bitmap?.let { Image(it, null, Modifier.heightIn(max = 220.dp), contentScale = ContentScale.Fit) } ?: Spacer(Modifier.size(120.dp))
                }
            }
        }
        "image" -> {
            val file = e.text.substringBefore('|')
            val name = e.text.substringAfterLast('|').substringAfterLast('/')
            val bitmap = rememberBitmap(file, 600, bitmaps)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(LauncherStyle.shape(10.dp)).background(Palette.surface).clickable { onImage(file) }) {
                    bitmap?.let { Image(it, name, Modifier.fillMaxWidth().heightIn(max = 260.dp), contentScale = ContentScale.Fit) }
                        ?: Spacer(Modifier.height(120.dp))
                }
                SelectionContainer { BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small)) }
            }
        }
        else -> SelectionContainer { BasicText(e.text.ifBlank { "…" }, Modifier.fillMaxWidth(), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item)) }
    }
}

@Composable
internal fun Attached(
    a: VoiceSession.Attachment,
    bitmaps: MutableMap<String, ImageBitmap>,
    onOpen: (String) -> Unit,
    onRemove: () -> Unit,
) = Box(Modifier.height(ATTACHED)) {
    val shape = LauncherStyle.shape(10.dp)
    when (a) {
        is VoiceSession.Attachment.Picture -> {
            val bitmap = rememberBitmap(a.file.path, 200, bitmaps)
            Box(Modifier.size(ATTACHED).clip(shape).background(Palette.surface).clickable { onOpen(a.file.path) }) {
                bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
        is VoiceSession.Attachment.Pasted ->
            BasicText(
                a.text,
                Modifier.width(160.dp).fillMaxHeight().clip(shape).background(Palette.surface).padding(start = 8.dp, end = 22.dp, top = 6.dp, bottom = 6.dp),
                style = Mono.copy(color = Palette.foreground.copy(alpha = 0.8f), fontSize = TextSize.Small),
                overflow = TextOverflow.Ellipsis,
            )
    }
    Box(
        Modifier.align(Alignment.TopEnd).size(24.dp).clip(LauncherStyle.shape(12.dp)).clickable(onClick = onRemove).padding(3.dp).clip(LauncherStyle.shape(9.dp)).background(Palette.background.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) { Image(Icons.Close, stringResource(R.string.voice_detach), Modifier.size(14.dp), colorFilter = ColorFilter.tint(Palette.foreground)) }
}

internal val ATTACHED = 56.dp

@Composable
internal fun ImageViewer(
    path: String,
    last: MutableMap<String, ImageBitmap>,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState(last[path], path) {
        if (value != null) return@produceState
        value =
            withContext(Dispatchers.IO) { runCatching { decodeForScreen(File(path), context)?.asImageBitmap() }.getOrNull() }
                ?.also {
                    last.clear()
                    last[path] = it
                }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .pointerInput(Unit) {
                detectTransformGestures { _, move, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    pan = if (scale == 1f) Offset.Zero else pan + move
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(it, null, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }, contentScale = ContentScale.Fit)
        }
        BasicText(stringResource(R.string.voice_tap_close), Modifier.align(Alignment.BottomCenter).padding(16.dp), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    }
}

@Composable
private fun rememberBitmap(
    path: String,
    maxSide: Int,
    cache: MutableMap<String, ImageBitmap>,
): ImageBitmap? {
    val key = "$maxSide:$path"
    cache[key]?.let { return it }
    val decoded by produceState<Pair<String, ImageBitmap?>?>(null, path) {
        value = path to
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
                    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }.getOrNull()
            }.also { if (it != null) cache[key] = it }
    }
    return decoded?.takeIf { it.first == path }?.second
}
