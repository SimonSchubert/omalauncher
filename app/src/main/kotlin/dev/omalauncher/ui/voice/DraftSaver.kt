package dev.omalauncher.ui.voice

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.saveable.Saver

private const val MAX_SAVED_DRAFT = 20_000

internal val DraftSaver =
    Saver<TextFieldState, String>(
        save = { draft -> draft.text.takeIf { it.length <= MAX_SAVED_DRAFT }?.toString() },
        restore = { TextFieldState(it) },
    )
