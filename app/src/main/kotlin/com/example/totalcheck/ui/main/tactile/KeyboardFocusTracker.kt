package com.example.totalcheck.ui.main.tactile

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

@Stable
internal class KeyboardFocusVisibleController {
    var isKeyboardFocusVisible by mutableStateOf(false)
}

internal val LocalKeyboardFocusVisible = compositionLocalOf {
    KeyboardFocusVisibleController()
}

internal fun Modifier.trackKeyboardFocusVisibility(
    controller: KeyboardFocusVisibleController
): Modifier = this
    .pointerInput(controller) {
        awaitEachGesture {
            awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial
            )
            if (controller.isKeyboardFocusVisible) {
                controller.isKeyboardFocusVisible = false
            }
        }
    }
    .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown) {
            when (event.key) {
                Key.Tab,
                Key.DirectionUp,
                Key.DirectionDown,
                Key.DirectionLeft,
                Key.DirectionRight,
                Key.MoveHome,
                Key.MoveEnd,
                Key.PageUp,
                Key.PageDown -> {
                    if (!controller.isKeyboardFocusVisible) {
                        controller.isKeyboardFocusVisible = true
                    }
                }
                else -> {}
            }
        }
        false
    }
