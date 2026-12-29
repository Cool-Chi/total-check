package com.example.totalcheck.ui.main.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.totalcheck.R
import com.example.totalcheck.data.common.AppIconDrawableRegistry
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.AppIconGroup
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion

private const val ICON_GRID_COLUMNS = 5

/**
 * 記錄氣泡浮窗相對於觸發鈕之真實錨點比例與展開方向,
 * 由 PopupPositionProvider 直接寫入, graphicsLayer 零重組讀取.
 */
private class AppIconPopupAnchorMetrics {
    var pivotX: Float = 0.5f
    var isPlacedAbove: Boolean = false
}

/**
 * 全 App 共用圖示庫浮窗 (方案 B: 向下展開優先 + 垂直捲動上限 240.dp + 4x5 語意分組網格):
 * 固定呈現 4 大語意分組 (標記 / 隨身 / 生活 / 事務) x 每組 5 欄共 20 格零空位,
 * 展開採彈簧動畫, 收合採線性動畫, 並遵守 LocalReducedMotion.
 */
@Composable
internal fun AppIconLibraryPopup(
    visible: Boolean,
    outlined: Boolean,
    selectedKey: String?,
    onSelectKey: (String) -> Unit,
    onDismiss: () -> Unit,
    onExitFinished: () -> Unit,
    testTagPrefix: String = "app_icon_library",
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isReducedMotion = LocalReducedMotion.current
    val currentOnExitFinished by rememberUpdatedState(onExitFinished)
    val normalizedSelectedKey = remember(selectedKey) {
        AppIconCatalog.normalizeKey(selectedKey)
    }

    val gapPx = with(density) { 6.dp.roundToPx() }
    val edgeMarginPx = with(density) { 12.dp.roundToPx() }
    val overflowPadDp = 12.dp
    val overflowPadPx = with(density) { overflowPadDp.roundToPx() }

    val openProgress = remember { Animatable(0f) }
    val anchorMetrics = remember { AppIconPopupAnchorMetrics() }

    LaunchedEffect(visible, isReducedMotion) {
        if (visible) {
            if (isReducedMotion) {
                openProgress.snapTo(1f)
            } else {
                openProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.74f,
                        stiffness = 540f,
                        visibilityThreshold = 0.002f,
                    ),
                )
            }
        } else {
            if (isReducedMotion) {
                openProgress.snapTo(0f)
            } else {
                openProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 140,
                        easing = LinearEasing,
                    ),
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
                popupContentSize: IntSize,
            ): IntOffset {
                val surfaceW = (popupContentSize.width - overflowPadPx * 2).coerceAtLeast(1)
                val surfaceH = (popupContentSize.height - overflowPadPx * 2).coerceAtLeast(1)
                val maxSurfaceX = (windowSize.width - surfaceW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val surfaceX = (anchorBounds.right - surfaceW).coerceIn(edgeMarginPx, maxSurfaceX)

                val belowSurfaceY = anchorBounds.bottom + gapPx
                val aboveSurfaceY = anchorBounds.top - gapPx - surfaceH
                val maxSurfaceY = (windowSize.height - surfaceH - edgeMarginPx).coerceAtLeast(edgeMarginPx)

                // 預設向下展開; 僅於視口底部剩餘空間確實不足時才做防裁切安全位移或改向上展開
                val fitsBelow = belowSurfaceY + surfaceH + edgeMarginPx <= windowSize.height
                val placedAbove = !fitsBelow && aboveSurfaceY >= edgeMarginPx
                val surfaceY = when {
                    fitsBelow -> belowSurfaceY
                    placedAbove -> aboveSurfaceY
                    else -> belowSurfaceY.coerceIn(edgeMarginPx, maxSurfaceY)
                }

                val anchorCenterX = (anchorBounds.left + anchorBounds.right) * 0.5f
                anchorMetrics.pivotX = ((anchorCenterX - surfaceX.toFloat()) / surfaceW.toFloat())
                    .coerceIn(0.12f, 0.88f)
                anchorMetrics.isPlacedAbove = placedAbove

                return IntOffset(
                    x = surfaceX - overflowPadPx,
                    y = surfaceY - overflowPadPx,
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
        properties = PopupProperties(focusable = true),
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
                            val scale = (0.18f + (1f - 0.18f) * p).coerceAtLeast(0.05f)
                            scaleX = scale
                            scaleY = scale
                            val travelPx = gapPx.toFloat() * (1f - clampedP)
                            translationY = if (anchorMetrics.isPlacedAbove) travelPx else -travelPx
                            alpha = (clampedP * 1.65f).coerceIn(0f, 1f)
                        }
                    }
                    .testTag("${testTagPrefix}_popup"),
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppIconGroup.entries.forEach { group ->
                        val groupEntries = AppIconCatalog.entriesInGroup(group)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(resolveGroupTitleRes(group)),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                ),
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                            groupEntries.chunked(ICON_GRID_COLUMNS).forEach { rowEntries ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    rowEntries.forEach { entry ->
                                        val isSelected = entry.key == normalizedSelectedKey
                                        val drawableRes = AppIconDrawableRegistry.resolveDrawableResOrDefault(
                                            key = entry.key,
                                            outlined = outlined,
                                        )
                                        val label = stringResource(TagIconCatalog.resolveIconLabelRes(entry.key))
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
                                                    onClick = { onSelectKey(entry.key) },
                                                )
                                                .testTag("${testTagPrefix}_icon_${entry.key}"),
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
                                                },
                                            ),
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    painter = painterResource(drawableRes),
                                                    contentDescription = label,
                                                    tint = if (isSelected) {
                                                        colorScheme.onPrimaryContainer
                                                    } else {
                                                        colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(18.dp),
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
    }
}

private fun resolveGroupTitleRes(group: AppIconGroup): Int = when (group) {
    AppIconGroup.MARK -> R.string.icon_category_mark
    AppIconGroup.CARRY -> R.string.icon_category_carry
    AppIconGroup.LIFE -> R.string.icon_category_life
    AppIconGroup.WORK -> R.string.icon_category_work
}
