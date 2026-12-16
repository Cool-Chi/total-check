package com.example.totalcheck.ui.main.list

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.totalcheck.ui.main.tactile.LocalKeyboardFocusVisible
import kotlinx.coroutines.delay
import kotlin.math.abs

private class CheckedStateTracker(var value: Boolean)

internal class CapsuleWaveCheckedState(
    val visualCheckedState: MutableState<Boolean>,
    val isWaveWaitingOrAnimatingState: MutableState<Boolean>,
    val wavePulseScale: Animatable<Float, AnimationVector1D>,
    val checkedProgress: Animatable<Float, AnimationVector1D>
)

@Composable
internal fun rememberCapsuleWaveCheckedState(
    itemId: Long,
    itemIsChecked: Boolean,
    isEditing: Boolean,
    isReducedMotion: Boolean,
    resetWaveKey: Int,
    resetDelayMs: Int?,
    resetTriggeredAtMillis: Long
): CapsuleWaveCheckedState {
    // Staggered Bulk Selection (一鍵重置錯峰波浪)
    val isInActiveWave = !isReducedMotion &&
        resetWaveKey > 0 &&
        resetDelayMs != null &&
        resetTriggeredAtMillis > 0L &&
        (SystemClock.uptimeMillis() - resetTriggeredAtMillis) < (resetDelayMs + 450L)

    val visualCheckedState = remember(itemId) {
        mutableStateOf(if (isInActiveWave) true else itemIsChecked)
    }
    var lastConsumedWaveKey by remember(itemId) { mutableIntStateOf(0) }
    val isWaveWaitingOrAnimatingState = remember(itemId) { mutableStateOf(false) }
    val previousCheckedTracker = remember(itemId) { CheckedStateTracker(itemIsChecked) }
    val wavePulseScale = remember(itemId) { Animatable(1f) }
    val checkedProgress = remember(itemId) {
        Animatable(if (visualCheckedState.value && !isEditing) 1f else 0f)
    }

    if (resetWaveKey > 0) {
        LaunchedEffect(resetWaveKey) {
            val delayMs = resetDelayMs
            if (resetWaveKey != lastConsumedWaveKey) {
                if (delayMs != null && !isReducedMotion) {
                    val elapsed = (SystemClock.uptimeMillis() - resetTriggeredAtMillis).coerceAtLeast(0L)
                    if (elapsed < delayMs + 450L) {
                        lastConsumedWaveKey = resetWaveKey
                        isWaveWaitingOrAnimatingState.value = true
                        visualCheckedState.value = true
                        wavePulseScale.snapTo(1f)
                        val remainingDelay = (delayMs.toLong() - elapsed).coerceAtLeast(0L)
                        if (remainingDelay > 0L) {
                            delay(remainingDelay)
                        }
                        if (!isWaveWaitingOrAnimatingState.value) return@LaunchedEffect
                        visualCheckedState.value = false
                        isWaveWaitingOrAnimatingState.value = false
                        wavePulseScale.animateTo(
                            targetValue = 1.045f,
                            animationSpec = spring(dampingRatio = 0.7f, stiffness = 900f)
                        )
                        wavePulseScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f)
                        )
                    } else {
                        lastConsumedWaveKey = resetWaveKey
                    }
                } else {
                    lastConsumedWaveKey = resetWaveKey
                }
            }
        }
    }

    if (itemIsChecked != previousCheckedTracker.value || isWaveWaitingOrAnimatingState.value || isInActiveWave) {
        LaunchedEffect(itemIsChecked) {
            val wasChecked = previousCheckedTracker.value
            previousCheckedTracker.value = itemIsChecked
            if (itemIsChecked) {
                if (!wasChecked || !isWaveWaitingOrAnimatingState.value) {
                    isWaveWaitingOrAnimatingState.value = false
                    visualCheckedState.value = true
                    wavePulseScale.snapTo(1f)
                }
            } else {
                val elapsedSinceReset = if (resetTriggeredAtMillis > 0L) {
                    (SystemClock.uptimeMillis() - resetTriggeredAtMillis).coerceAtLeast(0L)
                } else {
                    Long.MAX_VALUE
                }
                val expectingWave = !isReducedMotion &&
                    resetWaveKey > 0 &&
                    resetDelayMs != null &&
                    elapsedSinceReset < (resetDelayMs + 450L) &&
                    (resetWaveKey != lastConsumedWaveKey || isWaveWaitingOrAnimatingState.value)
                if (!expectingWave) {
                    isWaveWaitingOrAnimatingState.value = false
                    visualCheckedState.value = false
                }
            }
        }
    }

    // 嚴禁於 Composition 階段讀取 checkedProgress.value，於 LaunchedEffect 內部判斷差值避免勾選動畫逐幀重組
    val targetCheckedProgress = if (visualCheckedState.value && !isEditing) 1f else 0f
    LaunchedEffect(targetCheckedProgress, isReducedMotion) {
        val needsSync = abs(checkedProgress.targetValue - targetCheckedProgress) > 0.0001f ||
            abs(checkedProgress.value - targetCheckedProgress) > 0.0005f
        if (!needsSync) return@LaunchedEffect
        if (isReducedMotion) {
            checkedProgress.snapTo(targetCheckedProgress)
        } else if (targetCheckedProgress > checkedProgress.value) {
            checkedProgress.animateTo(
                targetValue = targetCheckedProgress,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 460f,
                    visibilityThreshold = 0.001f
                )
            )
        } else {
            checkedProgress.animateTo(
                targetValue = targetCheckedProgress,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 480f,
                    visibilityThreshold = 0.001f
                )
            )
        }
    }

    return remember(itemId, visualCheckedState, isWaveWaitingOrAnimatingState, wavePulseScale, checkedProgress) {
        CapsuleWaveCheckedState(
            visualCheckedState = visualCheckedState,
            isWaveWaitingOrAnimatingState = isWaveWaitingOrAnimatingState,
            wavePulseScale = wavePulseScale,
            checkedProgress = checkedProgress
        )
    }
}

@Composable
internal fun CapsuleItemStatusIndicatorBar(
    uncheckedIndicatorColor: Color,
    checkedIndicatorColor: Color,
    checkedProgressProvider: () -> Float,
    wavePulseScaleProvider: () -> Float
) {
    Box(
        modifier = Modifier
            .width(6.dp)
            .height(24.dp)
            .graphicsLayer {
                val extra = (wavePulseScaleProvider() - 1f) * 2.2f
                scaleX = 1f + extra * 0.5f
                scaleY = 1f + extra
            }
            .drawBehind {
                val r = size.width / 2f
                drawRoundRect(
                    color = lerpColor(
                        uncheckedIndicatorColor,
                        checkedIndicatorColor,
                        checkedProgressProvider().coerceIn(0f, 1f)
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
            }
    )
}

@Composable
internal fun CapsuleItemDragHandle(
    itemId: Long,
    isFloatingDragged: Boolean,
    isDimmedByOtherEdit: Boolean,
    isCompressedProvider: () -> Boolean,
    dragReorderDescription: String,
    moveUpActionLabel: String,
    moveDownActionLabel: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val keyboardFocusController = LocalKeyboardFocusVisible.current
    var isHandleFocused by remember(itemId) { mutableStateOf(false) }
    val focusRingColor = colorScheme.primary

    Box(
        modifier = Modifier
            .size(34.dp)
            .testTag("drag_handle_$itemId")
            .drawBehind {
                if (isHandleFocused && keyboardFocusController.isKeyboardFocusVisible) {
                    val r = 10.dp.toPx()
                    drawRoundRect(
                        color = focusRingColor,
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            .onFocusChanged { isHandleFocused = it.isFocused }
            .focusable(enabled = !isDimmedByOtherEdit)
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && !isDimmedByOtherEdit && !isCompressedProvider()) {
                    when (event.key) {
                        Key.DirectionUp -> {
                            if (canMoveUp && onMoveUp != null) {
                                onMoveUp()
                                true
                            } else {
                                false
                            }
                        }
                        Key.DirectionDown -> {
                            if (canMoveDown && onMoveDown != null) {
                                onMoveDown()
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .semantics {
                contentDescription = dragReorderDescription
                val actions = buildList {
                    if (canMoveUp && onMoveUp != null) {
                        add(CustomAccessibilityAction(moveUpActionLabel) { onMoveUp(); true })
                    }
                    if (canMoveDown && onMoveDown != null) {
                        add(CustomAccessibilityAction(moveDownActionLabel) { onMoveDown(); true })
                    }
                }
                if (actions.isNotEmpty()) {
                    customActions = actions
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = if (isFloatingDragged) colorScheme.primary else colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun CapsuleItemStackDimOverlay(
    isDarkSurface: Boolean,
    cornerRadiusPx: Float,
    stackDepthProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier
            .graphicsLayer {
                val depth = stackDepthProvider().coerceIn(0f, 4f)
                val maxDim = if (isDarkSurface) 0.42f else 0.22f
                val stepDim = if (isDarkSurface) 0.11f else 0.055f
                alpha = if (depth > 0.005f) (depth * stepDim).coerceIn(0f, maxDim) else 0f
            }
            .drawBehind {
                val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                drawRoundRect(
                    color = Color.Black,
                    cornerRadius = corner
                )
            }
    )
}
