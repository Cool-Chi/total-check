package com.example.totalcheck.ui.main.infocard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

@Immutable
private data class LiquidIndicatorBounds(
    val left: Float,
    val right: Float
)

private class LiquidDragStretchHolder {
    var stretchPx: Float = 0f
}

/**
 * 依據 `docs/skills/liquid-tab-indicator/SKILL.md` 建構之設定面板頂部標題列（UI-20）液態指示條：
 * - 底層：5 個極簡純線條圖示（標籤 / 封存 / 匯入匯出 / 顯示文字 / 即時通知），各自獨立可點擊切換。
 * - 前景單次繪製層：於同一 `drawWithContent` 回合內單點計算並寫入 `dragStretchHolder.stretchPx`，
 *   先繪製不透明 `primary` 液態膠囊遮蔽底層圖示，再以 `clipPath` 像素級裁切揭示 `onPrimary` 極簡圓點。
 */
@Composable
internal fun LiquidSettingsPageIndicator(
    selectedIndex: Int,
    currentVirtualPageProvider: () -> Int,
    settledVirtualPageProvider: () -> Int,
    dragOffsetFractionProvider: () -> Float,
    isDraggingProvider: () -> Boolean,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val icons = remember {
        listOf(
            Icons.Outlined.LocalOffer,
            Icons.Outlined.Archive,
            Icons.Rounded.SwapVert,
            Icons.Rounded.TextFields,
            Icons.Rounded.NotificationsActive
        )
    }

    val safeIndex = selectedIndex.coerceIn(0, icons.lastIndex)
    val segmentBounds = remember { mutableStateMapOf<Int, LiquidIndicatorBounds>() }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val leadingEdge = remember { Animatable(0f) }
    val trailingEdge = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var lastSelectedIndex by remember { mutableIntStateOf(safeIndex) }
    val dragStretchHolder = remember { LiquidDragStretchHolder() }

    val targetBounds = segmentBounds[safeIndex]

    LaunchedEffect(safeIndex, targetBounds, isReducedMotion) {
        val bounds = targetBounds ?: return@LaunchedEffect
        if (!hasInitialized || isReducedMotion) {
            dragStretchHolder.stretchPx = 0f
            leadingEdge.snapTo(bounds.left)
            trailingEdge.snapTo(bounds.right)
            hasInitialized = true
            lastSelectedIndex = safeIndex
            return@LaunchedEffect
        }

        if (safeIndex == lastSelectedIndex) {
            dragStretchHolder.stretchPx = 0f
            leadingEdge.snapTo(bounds.left)
            trailingEdge.snapTo(bounds.right)
            return@LaunchedEffect
        }

        // 若滑動換頁前處於跟手預拉伸狀態，將已繪製的偏移無縫吸收回對應邊緣，消除換頁瞬間 1 幀跳動
        val maxW = if (trackWidthPx > 0) trackWidthPx.toFloat() else Float.MAX_VALUE
        val absorbedStretch = dragStretchHolder.stretchPx
        dragStretchHolder.stretchPx = 0f
        if (absorbedStretch > 0.5f) {
            trailingEdge.snapTo((trailingEdge.value + absorbedStretch).coerceIn(0f, maxW))
        } else if (absorbedStretch < -0.5f) {
            leadingEdge.snapTo((leadingEdge.value + absorbedStretch).coerceIn(0f, maxW))
        }

        val currentCenter = (leadingEdge.value + trailingEdge.value) * 0.5f
        val targetCenter = (bounds.left + bounds.right) * 0.5f
        val movingRight = targetCenter >= currentCenter
        lastSelectedIndex = safeIndex

        val fastSpring = spring<Float>(
            dampingRatio = 0.82f,
            stiffness = 550f,
            visibilityThreshold = 0.5f
        )
        val slowSpring = spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 380f,
            visibilityThreshold = 0.5f
        )

        coroutineScope {
            launch {
                leadingEdge.animateTo(
                    targetValue = bounds.left,
                    animationSpec = if (movingRight) slowSpring else fastSpring
                )
            }
            launch {
                trailingEdge.animateTo(
                    targetValue = bounds.right,
                    animationSpec = if (movingRight) fastSpring else slowSpring
                )
            }
        }
    }

    val indicatorPath = remember { Path() }

    fun computeLiquidRange(trackW: Float): Pair<Float, Float> {
        var rawLeft = min(leadingEdge.value, trailingEdge.value)
        var rawRight = max(leadingEdge.value, trailingEdge.value)
        val isDragging = isDraggingProvider()
        if (!isReducedMotion && isDragging && trackW > 0f) {
            val currentPage = currentVirtualPageProvider()
            val settledPage = settledVirtualPageProvider()
            val stretchPx = if (currentPage == settledPage) {
                val segW = trackW / SETTINGS_CARD_COUNT.toFloat()
                val frac = dragOffsetFractionProvider().coerceIn(-0.5f, 0.5f)
                (frac * segW * 0.44f).also { dragStretchHolder.stretchPx = it }
            } else {
                // 跨頁切換剎那維持既有預拉伸量，直到 LaunchedEffect 吸收接續
                dragStretchHolder.stretchPx
            }
            if (stretchPx > 0f) {
                rawRight += stretchPx
            } else if (stretchPx < 0f) {
                rawLeft += stretchPx
            }
        } else if (!isDragging) {
            dragStretchHolder.stretchPx = 0f
        }
        val left = rawLeft.coerceIn(0f, trackW)
        val right = rawRight.coerceIn(left, trackW)
        return left to right
    }

    Box(
        modifier = modifier
            .width(188.dp)
            .height(22.dp)
            .selectableGroup()
            .clip(RoundedCornerShape(50))
            .background(colorScheme.surfaceContainerHighest.copy(alpha = 0.82f))
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(50))
                .clipToBounds()
                .onSizeChanged { trackWidthPx = it.width }
        ) {
            // Layer 1（底層可互動）：5 格極簡小圖示
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                icons.forEachIndexed { index, icon ->
                    val isSelected = index == safeIndex
                    val desc = stringResource(
                        R.string.info_settings_card_page_indicator_cd,
                        index + 1,
                        SETTINGS_CARD_COUNT
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                val left = coords.positionInParent().x
                                val right = left + coords.size.width.toFloat()
                                val next = LiquidIndicatorBounds(left, right)
                                if (segmentBounds[index] != next) {
                                    segmentBounds[index] = next
                                }
                            }
                            .semantics {
                                selected = isSelected
                                contentDescription = desc
                            }
                            .slideOutCancelClickable(
                                shape = RoundedCornerShape(50),
                                role = Role.Tab,
                                sinkScale = 1f,
                                sinkTranslationY = 0.dp,
                                maxDeepenAlpha = 0.08f,
                                clickHaptic = if (isSelected) {
                                    TactileClickFeedback.None
                                } else {
                                    TactileClickFeedback.TabSwitch
                                },
                                onClick = { onSelectIndex(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // Layer 2+3（合併單次繪製回合）：單次計算液態膠囊範圍與 stretchPx，先繪製實心 primary 膠囊再裁切揭示 onPrimary 圓點
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics { }
                    .drawWithContent {
                        if (!hasInitialized || size.width <= 0f || size.height <= 0f) return@drawWithContent
                        val (left, right) = computeLiquidRange(size.width)
                        val width = right - left
                        if (width <= 0.5f) return@drawWithContent
                        val radius = size.height * 0.5f
                        drawRoundRect(
                            color = colorScheme.primary,
                            topLeft = Offset(left, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                        indicatorPath.reset()
                        indicatorPath.addRoundRect(
                            RoundRect(
                                left = left,
                                top = 0f,
                                right = right,
                                bottom = size.height,
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        )
                        clipPath(indicatorPath) {
                            this@drawWithContent.drawContent()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(SETTINGS_CARD_COUNT) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colorScheme.onPrimary)
                        )
                    }
                }
            }
        }
    }
}
