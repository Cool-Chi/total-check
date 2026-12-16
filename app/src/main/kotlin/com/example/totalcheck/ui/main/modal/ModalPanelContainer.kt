package com.example.totalcheck.ui.main.modal

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileTextButton

internal const val MODAL_START_SCALE = 0.92f

@Composable
internal fun ModalPanelContainer(
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    hasTextInput: Boolean,
    confirmEnabled: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    animateSize: Boolean = false,
    headerContent: (@Composable () -> Unit)? = null,
    footerContent: (@Composable (onFocusIndexChanged: (Int) -> Unit) -> Unit)? = null,
    content: @Composable (onFocusIndexChanged: (Int) -> Unit) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var focusedCycleIndex by remember { mutableIntStateOf(0) }

    val focusCycle = remember(hasTextInput, confirmEnabled, primaryFocus, cancelFocus, confirmFocus) {
        buildList {
            if (hasTextInput) add(0 to primaryFocus)
            val cancelIdx = if (hasTextInput) 1 else 0
            add(cancelIdx to cancelFocus)
            if (confirmEnabled) {
                add((cancelIdx + 1) to confirmFocus)
            }
        }
    }

    Surface(
        modifier = Modifier
            .widthIn(min = 280.dp, max = 400.dp)
            .fillMaxWidth()
            .testTag("modal_panel")
            .graphicsLayer {
                val p = panelProgressProvider().coerceIn(0f, 1f)
                alpha = p
                if (!isReducedMotion) {
                    val sc = lerp(MODAL_START_SCALE, 1f, p)
                    scaleX = sc
                    scaleY = sc
                    translationY = lerp(translateYPx, 0f, p)
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
            }
            .pointerInput(Unit) {
                // 避免點擊面板內非互動空白區域穿透至背後遮罩
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                }
            }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismissRequest()
                        true
                    }
                    Key.Tab -> {
                        if (focusCycle.isNotEmpty()) {
                            val currentPos = focusCycle.indexOfFirst { it.first == focusedCycleIndex }
                            val nextPos = if (event.isShiftPressed) {
                                if (currentPos <= 0) focusCycle.lastIndex else currentPos - 1
                            } else {
                                if (currentPos < 0 || currentPos >= focusCycle.lastIndex) 0 else currentPos + 1
                            }
                            runCatching { focusCycle[nextPos].second.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionDown -> {
                        if (hasTextInput && focusedCycleIndex == 0) {
                            runCatching { cancelFocus.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (hasTextInput && focusedCycleIndex > 0) {
                            runCatching { primaryFocus.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionLeft -> {
                        if (hasTextInput && focusedCycleIndex == 0) {
                            false
                        } else {
                            val cancelIdx = if (hasTextInput) 1 else 0
                            if (focusedCycleIndex > cancelIdx) {
                                runCatching { cancelFocus.requestFocus() }
                            }
                            true
                        }
                    }
                    Key.DirectionRight -> {
                        if (hasTextInput && focusedCycleIndex == 0) {
                            false
                        } else {
                            val cancelIdx = if (hasTextInput) 1 else 0
                            if (focusedCycleIndex == cancelIdx && confirmEnabled) {
                                runCatching { confirmFocus.requestFocus() }
                            }
                            true
                        }
                    }
                    else -> false
                }
            }
            .semantics { isTraversalGroup = true },
        shape = RoundedCornerShape(24.dp),
        color = colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (animateSize && !isReducedMotion) {
                        Modifier.animateContentSize(
                            animationSpec = spring(
                                dampingRatio = 0.86f,
                                stiffness = 420f
                            )
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            headerContent?.invoke()
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                content { idx -> focusedCycleIndex = idx }
            }
            footerContent?.invoke { idx -> focusedCycleIndex = idx }
        }
    }
}

@Composable
internal fun ModalActionRow(
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    confirmLabel: String,
    confirmEnabled: Boolean,
    isDestructive: Boolean,
    onFocusIndexChanged: (Int) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TactileTextButton(
            onClick = onCancel,
            modifier = Modifier
                .focusRequester(cancelFocus)
                .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                .testTag("modal_cancel_button")
        ) {
            Text(stringResource(R.string.action_cancel))
        }
        TactileButton(
            onClick = onConfirm,
            enabled = confirmEnabled,
            clickHaptic = if (isDestructive) {
                TactileClickFeedback.DestructiveConfirm
            } else {
                TactileClickFeedback.ToggleConfirm
            },
            shape = RoundedCornerShape(50),
            containerColor = if (isDestructive) colorScheme.error else colorScheme.primary,
            contentColor = if (isDestructive) colorScheme.onError else colorScheme.onPrimary,
            modifier = Modifier
                .focusRequester(confirmFocus)
                .onFocusChanged { if (it.isFocused) onFocusIndexChanged(1) }
                .testTag("modal_confirm_button")
        ) {
            Text(confirmLabel)
        }
    }
}
