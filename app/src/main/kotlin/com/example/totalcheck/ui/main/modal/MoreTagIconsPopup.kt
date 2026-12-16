package com.example.totalcheck.ui.main.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion

/**
 * 記錄氣泡浮窗相對於「⋯」按鈕之真實錨點比例與展開方向，
 * 由 PopupPositionProvider 直接寫入、graphicsLayer 零重組讀取。
 */
private class MorePopupAnchorMetrics {
    var pivotX: Float = 0.88f
    var isPlacedAbove: Boolean = true
}

@Composable
internal fun MoreTagIconsPopup(
    visible: Boolean,
    scope: TagScope,
    extraOptions: List<TagIconOption>,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    onDismiss: () -> Unit,
    onExitFinished: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isReducedMotion = LocalReducedMotion.current
    val currentOnExitFinished by rememberUpdatedState(onExitFinished)
    val optionRows = remember(extraOptions) { extraOptions.chunked(4) }

    val gapPx = with(density) { 8.dp.roundToPx() }
    val edgeMarginPx = with(density) { 12.dp.roundToPx() }
    // 四周透明安全緩衝寬度對齊 edgeMarginPx：確保微彈簧過衝、10.dp 陰影與朝按鈕微位移全程 0 裁切，且不觸發原生視窗夾擠偏移
    val overflowPadDp = 12.dp
    val overflowPadPx = with(density) { overflowPadDp.roundToPx() }
    val scopeKey = scope.name.lowercase()

    val openProgress = remember { Animatable(0f) }
    val anchorMetrics = remember { MorePopupAnchorMetrics() }

    LaunchedEffect(visible, isReducedMotion) {
        if (visible) {
            if (isReducedMotion) {
                openProgress.snapTo(1f)
            } else {
                openProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 560f,
                        visibilityThreshold = 0.002f
                    )
                )
            }
        } else {
            if (isReducedMotion) {
                openProgress.snapTo(0f)
            } else {
                openProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 155,
                        easing = FastOutLinearInEasing
                    )
                )
            }
            currentOnExitFinished()
        }
    }

    val positionProvider = remember(gapPx, edgeMarginPx, overflowPadPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val surfaceW = (popupContentSize.width - overflowPadPx * 2).coerceAtLeast(1)
                val surfaceH = (popupContentSize.height - overflowPadPx * 2).coerceAtLeast(1)
                val maxSurfaceX = (windowSize.width - surfaceW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val surfaceX = (anchorBounds.right - surfaceW).coerceIn(edgeMarginPx, maxSurfaceX)
                val aboveSurfaceY = anchorBounds.top - gapPx - surfaceH
                val belowSurfaceY = anchorBounds.bottom + gapPx
                val maxSurfaceY = (windowSize.height - surfaceH - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val placedAbove = aboveSurfaceY >= edgeMarginPx
                val surfaceY = if (placedAbove) {
                    aboveSurfaceY
                } else {
                    belowSurfaceY.coerceIn(edgeMarginPx, maxSurfaceY)
                }

                // 依據「⋯」按鈕真實水平中心相對於氣泡 Surface 計算精準錨點
                val anchorCenterX = (anchorBounds.left + anchorBounds.right) * 0.5f
                anchorMetrics.pivotX = ((anchorCenterX - surfaceX.toFloat()) / surfaceW.toFloat())
                    .coerceIn(0.08f, 0.92f)
                anchorMetrics.isPlacedAbove = placedAbove

                return IntOffset(
                    x = surfaceX - overflowPadPx,
                    y = surfaceY - overflowPadPx
                )
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = {
            if (visible) {
                onDismiss()
            }
        },
        properties = PopupProperties(focusable = true)
    ) {
        Box(modifier = Modifier.padding(overflowPadDp)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainerHigh,
                shadowElevation = 10.dp,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .graphicsLayer {
                        val p = openProgress.value
                        val clampedP = p.coerceIn(0f, 1f)
                        val pivotY = if (anchorMetrics.isPlacedAbove) 1f else 0f
                        transformOrigin = TransformOrigin(anchorMetrics.pivotX, pivotY)
                        if (isReducedMotion) {
                            scaleX = 1f
                            scaleY = 1f
                            translationY = 0f
                            alpha = clampedP
                        } else {
                            // 保留微彈簧自然過衝（p > 1f），並於收合時順著展開方向位移貼近「⋯」按鈕原點
                            val scale = (0.18f + (1f - 0.18f) * p).coerceAtLeast(0.05f)
                            scaleX = scale
                            scaleY = scale
                            val travelPx = gapPx.toFloat() * (1f - clampedP)
                            translationY = if (anchorMetrics.isPlacedAbove) travelPx else -travelPx
                            alpha = (clampedP * 1.65f).coerceIn(0f, 1f)
                        }
                    }
                    .testTag("settings_tag_more_icons_popup_$scopeKey")
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    optionRows.forEach { rowOptions ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowOptions.forEach { option ->
                                val isSelected = option.key == selectedKey
                                Surface(
                                    modifier = Modifier
                                        .size(width = 38.dp, height = 34.dp)
                                        .semantics { selected = isSelected }
                                        .slideOutCancelClickable(
                                            enabled = visible,
                                            shape = RoundedCornerShape(10.dp),
                                            role = Role.RadioButton,
                                            clickHaptic = if (isSelected) {
                                                TactileClickFeedback.None
                                            } else {
                                                TactileClickFeedback.LightClick
                                            },
                                            onClick = { onSelectKey(option.key) }
                                        )
                                        .testTag("settings_tag_more_icon_${scopeKey}_${option.key}"),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        colorScheme.primaryContainer
                                    } else {
                                        colorScheme.surfaceContainer
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isSelected) {
                                            colorScheme.primary.copy(alpha = 0.72f)
                                        } else {
                                            colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        }
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = option.iconFor(scope),
                                            contentDescription = option.key,
                                            tint = if (isSelected) {
                                                colorScheme.onPrimaryContainer
                                            } else {
                                                colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
