package dev.omalauncher.pp.ui.terminal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.theme.Palette
import kotlinx.coroutines.delay

class SplashPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val only = intent.getStringExtra("art")
        val hold = intent.getFloatExtra("hold", 4f)
        setContent { Preview(only, hold) }
    }
}

private val names = AsciiArt.ALL.map { it.name }

@Composable
private fun Preview(
    only: String?,
    holdS: Float,
) {
    val arts = AsciiArt.ALL.indices.filter { only == null || names[it] == only.lowercase() }.ifEmpty { AsciiArt.ALL.indices.toList() }
    var round by remember { mutableIntStateOf(0) }
    val index = arts[round % arts.size]
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.background)
            .systemBarsPadding()
            .clickable(remember { MutableInteractionSource() }, null) { round++ },
    ) {
        key(round) { Round(index, holdS) { round++ } }
        BasicText(
            "${index + 1}/${AsciiArt.ALL.size}  ${names[index]}",
            Modifier.align(Alignment.BottomCenter).padding(24.dp),
            style = Mono.copy(color = Palette.muted),
        )
    }
}

@Composable
private fun Round(
    index: Int,
    holdS: Float,
    next: () -> Unit,
) {
    LaunchedEffect(Unit) {
        delay((holdS * 1000).toLong())
        next()
    }
    SplashLoop("claude", AsciiArt.ALL[index], Modifier.background(Palette.background))
}
