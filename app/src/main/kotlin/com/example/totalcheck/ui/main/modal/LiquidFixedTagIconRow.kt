package com.example.totalcheck.ui.main.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private const val PRIMARY_TAG_ICON_COUNT = 5

/**
 * 固定 6 格非滑動液態圖示選擇列（共用於資訊卡清單標籤與全域設定面板全域標籤）：
 * - 前 5 格為系統固定常用圖示；第 6 格為三圓點「⋯」更多圖示按鈕。
 * - 點擊「⋯」後於鄰近上方展開氣泡浮窗格，選用非預設圖示時，第 6 格直接顯示該圖示並套用液態高亮膠囊，再點可重新展開切換。
 */
@Composable
internal fun LiquidFixedTagIconRow(
    scope: TagScope,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current

    val primaryOptions = remember { TagIconCatalog.PRESET_ICONS.take(PRIMARY_TAG_ICON_COUNT) }
    val extraOptions = remember { TagIconCatalog.PRESET_ICONS.drop(PRIMARY_TAG_ICON_COUNT) }

    val primaryIndex = primaryOptions.indexOfFirst { it.key == selectedKey }
    val isExtraSelected = primaryIndex < 0
    val selectedSlotIndex = if (isExtraSelected) PRIMARY_TAG_ICON_COUNT else primaryIndex
    val trailingIcon = remember(selectedKey, isExtraSelected, scope) {
        if (isExtraSelected) {
            TagIconCatalog.resolveTagIcon(selectedKey, scope)
        } else {
            Icons.Rounded.MoreHoriz
        }
    }

    var isMorePopupOpen by remember { mutableStateOf(false) }
    var isMorePopupMounted by remember { mutableStateOf(false) }
    LaunchedEffect(isMorePopupOpen) {
        if (isMorePopupOpen) {
            isMorePopupMounted = true
        }
    }

    val slotCount = PRIMARY_TAG_ICON_COUNT + 1
    val itemBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val leadingEdge = remember { Animatable(0f) }
    val trailingEdge = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var lastSelectedSlot by remember { mutableIntStateOf(selectedSlotIndex) }

    val targetBounds = itemBounds[selectedSlotIndex]

    LaunchedEffect(selectedSlotIndex, targetBounds, isReducedMotion) {
        val (targetLeft, targetRight) = targetBounds ?: return@LaunchedEffect

        if (!hasInitialized || isReducedMotion || selectedSlotIndex == lastSelectedSlot) {
            leadingEdge.snapTo(targetLeft)
            trailingEdge.snapTo(targetRight)
            hasInitialized = true
            lastSelectedSlot = selectedSlotIndex
            return@LaunchedEffect
        }

        val currentCenter = (leadingEdge.value + trailingEdge.value) * 0.5f
        val targetCenter = (targetLeft + targetRight) * 0.5f
        val movingRight = targetCenter >= currentCenter
        lastSelectedSlot = selectedSlotIndex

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
                    targetValue = targetLeft,
                    animationSpec = if (movingRight) slowSpring else fastSpring
                )
            }
            launch {
                trailingEdge.animateTo(
                    targetValue = targetRight,
                    animationSpec = if (movingRight) fastSpring else slowSpring
                )
            }
        }
    }

    val trackColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.36f)
    val indicatorColor = colorScheme.primaryContainer
    val selectedIconColor = colorScheme.onPrimaryContainer
    val unselectedIconColor = colorScheme.onSurfaceVariant
    val indicatorPath = remember { Path() }

    Box(
        modifier = modifier
            .selectableGroup()
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { trackWidthPx = it.width }
                .drawBehind {
                    if (!hasInitialized || size.width <= 0f || size.height <= 0f) {
                        return@drawBehind
                    }
                    val maxW = if (trackWidthPx > 0) trackWidthPx.toFloat() else size.width
                    val left = min(leadingEdge.value, trailingEdge.value).coerceIn(0f, maxW)
                    val right = max(leadingEdge.value, trailingEdge.value).coerceIn(left, maxW)
                    val width = right - left
                    if (width <= 0.5f) return@drawBehind
                    val radius = size.height * 0.5f
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                }
        ) {
            LiquidFixedIconTrackRow(
                scope = scope,
                primaryOptions = primaryOptions,
                slotCount = slotCount,
                trailingIcon = trailingIcon,
                selectedSlotIndex = selectedSlotIndex,
                iconTint = unselectedIconColor,
                interactive = true,
                isMorePopupOpen = isMorePopupOpen,
                isMorePopupMounted = isMorePopupMounted,
                extraOptions = extraOptions,
                selectedKey = selectedKey,
                onSelectPrimary = { key ->
                    isMorePopupOpen = false
                    onSelectKey(key)
                },
                onToggleMorePopup = {
                    isMorePopupOpen = !isMorePopupOpen
                },
                onSelectMoreIcon = { key ->
                    onSelectKey(key)
                    isMorePopupOpen = false
                },
                onDismissMorePopup = { isMorePopupOpen = false },
                onMorePopupExitFinished = {
                    if (!isMorePopupOpen) {
                        isMorePopupMounted = false
                    }
                },
                onBoundsMeasured = { index, left, right ->
                    val next = left to right
                    if (itemBounds[index] != next) {
                        itemBounds[index] = next
                    }
                }
            )

            LiquidFixedIconTrackRow(
                scope = scope,
                primaryOptions = primaryOptions,
                slotCount = slotCount,
                trailingIcon = trailingIcon,
                selectedSlotIndex = selectedSlotIndex,
                iconTint = selectedIconColor,
                interactive = false,
                isMorePopupOpen = false,
                isMorePopupMounted = false,
                extraOptions = emptyList(),
                selectedKey = selectedKey,
                onSelectPrimary = {},
                onToggleMorePopup = {},
                onSelectMoreIcon = {},
                onDismissMorePopup = {},
                onMorePopupExitFinished = {},
                onBoundsMeasured = { _, _, _ -> },
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .drawWithContent {
                        if (!hasInitialized || size.width <= 0f || size.height <= 0f) {
                            return@drawWithContent
                        }
                        val maxW = if (trackWidthPx > 0) trackWidthPx.toFloat() else size.width
                        val left = min(leadingEdge.value, trailingEdge.value).coerceIn(0f, maxW)
                        val right = max(leadingEdge.value, trailingEdge.value).coerceIn(left, maxW)
                        if (right - left <= 0.5f) return@drawWithContent
                        val radius = size.height * 0.5f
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
                    }
            )
        }
    }
}

@Composable
private fun LiquidFixedIconTrackRow(
    scope: TagScope,
    primaryOptions: List<TagIconOption>,
    slotCount: Int,
    trailingIcon: ImageVector,
    selectedSlotIndex: Int,
    iconTint: Color,
    interactive: Boolean,
    isMorePopupOpen: Boolean,
    isMorePopupMounted: Boolean,
    extraOptions: List<TagIconOption>,
    selectedKey: String,
    onSelectPrimary: (String) -> Unit,
    onToggleMorePopup: () -> Unit,
    onSelectMoreIcon: (String) -> Unit,
    onDismissMorePopup: () -> Unit,
    onMorePopupExitFinished: () -> Unit,
    onBoundsMeasured: (index: Int, left: Float, right: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val moreIconsDesc = stringResource(R.string.cd_more_tag_icons)
    val scopeKey = scope.name.lowercase()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        primaryOptions.forEachIndexed { index, option ->
            val isSelected = index == selectedSlotIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .then(
                        if (interactive) {
                            Modifier
                                .onGloballyPositioned { coords ->
                                    val left = coords.positionInParent().x
                                    val right = left + coords.size.width.toFloat()
                                    onBoundsMeasured(index, left, right)
                                }
                                .semantics { selected = isSelected }
                                .slideOutCancelClickable(
                                    shape = RoundedCornerShape(50),
                                    role = Role.Tab,
                                    sinkScale = 1f,
                                    sinkTranslationY = 0.dp,
                                    maxDeepenAlpha = 0.08f,
                                    clickHaptic = if (isSelected) {
                                        TactileClickFeedback.None
                                    } else {
                                        TactileClickFeedback.LightClick
                                    },
                                    onClick = { onSelectPrimary(option.key) }
                                )
                                .testTag("settings_tag_icon_${scopeKey}_${option.key}")
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = option.iconFor(scope),
                    contentDescription = if (interactive) option.key else null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val trailingIndex = slotCount - 1
        val isTrailingSelected = selectedSlotIndex == trailingIndex
        Box(
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .then(
                    if (interactive) {
                        Modifier
                            .onGloballyPositioned { coords ->
                                val left = coords.positionInParent().x
                                val right = left + coords.size.width.toFloat()
                                onBoundsMeasured(trailingIndex, left, right)
                            }
                            .semantics { selected = isTrailingSelected }
                            .slideOutCancelClickable(
                                shape = RoundedCornerShape(50),
                                role = Role.Button,
                                sinkScale = 1f,
                                sinkTranslationY = 0.dp,
                                maxDeepenAlpha = 0.08f,
                                onClick = onToggleMorePopup
                            )
                            .testTag("settings_tag_more_icons_button_$scopeKey")
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = if (interactive) moreIconsDesc else null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )

            if (interactive && isMorePopupMounted && extraOptions.isNotEmpty()) {
                MoreTagIconsPopup(
                    visible = isMorePopupOpen,
                    scope = scope,
                    extraOptions = extraOptions,
                    selectedKey = selectedKey,
                    onSelectKey = onSelectMoreIcon,
                    onDismiss = onDismissMorePopup,
                    onExitFinished = onMorePopupExitFinished
                )
            }
        }
    }
}
