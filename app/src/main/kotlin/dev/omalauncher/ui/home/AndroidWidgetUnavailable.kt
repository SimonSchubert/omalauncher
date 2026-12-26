package dev.omalauncher.ui.home

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import dev.omalauncher.R
import dev.omalauncher.theme.Palette

@Composable
internal fun AndroidWidgetUnavailable(modifier: Modifier = Modifier, message: Int = R.string.home_widget_unavailable) {
    Box(modifier.fillMaxSize().background(Palette.background, RoundedCornerShape(12.dp)).padding(12.dp), contentAlignment = Alignment.Center) {
        BasicText(stringResource(message), style = dev.omalauncher.ui.Mono.copy(color = Palette.muted, textAlign = TextAlign.Center))
    }
}

internal fun Modifier.clearFocusOnDetach(view: View): Modifier = then(ClearWidgetFocus(view))

private data class ClearWidgetFocus(val view: View) : ModifierNodeElement<ClearWidgetFocusNode>() {
    override fun create() = ClearWidgetFocusNode(view)
    override fun update(node: ClearWidgetFocusNode) { node.view = view }
}

private class ClearWidgetFocusNode(var view: View) : Modifier.Node() {
    override fun onDetach() {
        view.clearFocus()
    }
}
