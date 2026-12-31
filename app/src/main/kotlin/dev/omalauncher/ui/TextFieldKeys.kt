package dev.omalauncher.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.remeasureSync
import androidx.compose.ui.unit.Constraints

fun Modifier.laysOutTextBeforeKeys(): Modifier = this then LaysOutTextBeforeKeys

private data object LaysOutTextBeforeKeys : ModifierNodeElement<LayoutBeforeKeysNode>() {
    override fun create() = LayoutBeforeKeysNode()

    override fun update(node: LayoutBeforeKeysNode) = Unit
}

private class LayoutBeforeKeysNode : Modifier.Node(), KeyInputModifierNode, LayoutModifierNode {
    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown) remeasureSync()
        return false
    }

    override fun onKeyEvent(event: KeyEvent) = false

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
