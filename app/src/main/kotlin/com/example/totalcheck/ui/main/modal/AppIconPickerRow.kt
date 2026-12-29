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
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.common.AppIconDrawableRegistry
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

internal const val APP_ICON_PICKER_SLOT_COUNT = 6

internal enum class AppIconPickerMode {
    PURE_ICONS,
    WITH_DEFAULT_BELL,
}

internal sealed interface AppIconSlot6Preview {
    data object MoreDots : AppIconSlot6Preview
    data class LibraryIcon(val key: String) : AppIconSlot6Preview
    data class CustomText(val text: String, val isEmojiLike: Boolean) : AppIconSlot6Preview
}

internal data class AppIconPickerSlotState(
    val selectedSlotIndex: Int,
    val slot6Preview: AppIconSlot6Preview,
)

/**
 * 判斷短文字是否包含彩色 Emoji / 象形符號, 供反色層避免對彩色 Emoji 重複疊繪造成邊緣模糊.
 * 純中文, 英數與標點符號回傳 false, 正常隨液態膠囊反色層變色.
 */
internal fun isLikelyEmojiText(text: String): Boolean {
    var index = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        val isEmojiCp = cp >= 0x1F000 ||
            cp in 0x2600..0x27BF ||
            cp in 0x2300..0x23FF ||
            cp == 0xFE0F ||
            cp == 0x200D ||
            cp == 0x20E3
        if (isEmojiCp) return true
        index += Character.charCount(cp)
    }
    return false
}

/**
 * 純 Kotlin 6 格液態圖示軌道狀態解析器:
 * - [AppIconPickerMode.PURE_ICONS]: Slot 0..4 為常用 5 鍵, Slot 5 為更多或非常用圖示預覽.
 * - [AppIconPickerMode.WITH_DEFAULT_BELL]: Slot 0 為預設鈴鐺, Slot 1..4 為常用 4 鍵,
 *   Slot 5 為更多, 非常用圖示或 1..2 字素簇自訂文字/Emoji 預覽.
 */
internal fun resolveAppIconPickerSlotState(
    mode: AppIconPickerMode,
    frequentKeys: List<String>,
    selectedSpec: LiveIconSpec? = null,
    selectedTagIconKey: String? = null,
): AppIconPickerSlotState {
    return when (mode) {
        AppIconPickerMode.PURE_ICONS -> {
            val primaryFive = frequentKeys.take(5)
            val normalizedKey = AppIconCatalog.normalizeKey(selectedTagIconKey)
                ?: AppIconCatalog.DEFAULT_FALLBACK_KEY
            val primaryIndex = primaryFive.indexOf(normalizedKey)
            if (primaryIndex >= 0) {
                AppIconPickerSlotState(
                    selectedSlotIndex = primaryIndex,
                    slot6Preview = AppIconSlot6Preview.MoreDots,
                )
            } else {
                AppIconPickerSlotState(
                    selectedSlotIndex = APP_ICON_PICKER_SLOT_COUNT - 1,
                    slot6Preview = AppIconSlot6Preview.LibraryIcon(normalizedKey),
                )
            }
        }
        AppIconPickerMode.WITH_DEFAULT_BELL -> {
            val primaryFour = frequentKeys.take(4)
            when (selectedSpec) {
                null,
                LiveIconSpec.DefaultBell,
                -> AppIconPickerSlotState(
                    selectedSlotIndex = 0,
                    slot6Preview = AppIconSlot6Preview.MoreDots,
                )
                is LiveIconSpec.LibraryIcon -> {
                    val canonical = AppIconCatalog.normalizeKey(selectedSpec.key)
                    if (canonical == null) {
                        AppIconPickerSlotState(
                            selectedSlotIndex = 0,
                            slot6Preview = AppIconSlot6Preview.MoreDots,
                        )
                    } else {
                        val primaryIndex = primaryFour.indexOf(canonical)
                        if (primaryIndex >= 0) {
                            AppIconPickerSlotState(
                                selectedSlotIndex = primaryIndex + 1,
                                slot6Preview = AppIconSlot6Preview.MoreDots,
                            )
                        } else {
                            AppIconPickerSlotState(
                                selectedSlotIndex = APP_ICON_PICKER_SLOT_COUNT - 1,
                                slot6Preview = AppIconSlot6Preview.LibraryIcon(canonical),
                            )
                        }
                    }
                }
                is LiveIconSpec.CustomText -> {
                    val clean = LiveIconSpec.sanitizeCustomText(selectedSpec.text)
                    if (clean == null) {
                        AppIconPickerSlotState(
                            selectedSlotIndex = 0,
                            slot6Preview = AppIconSlot6Preview.MoreDots,
                        )
                    } else {
                        AppIconPickerSlotState(
                            selectedSlotIndex = APP_ICON_PICKER_SLOT_COUNT - 1,
                            slot6Preview = AppIconSlot6Preview.CustomText(
                                text = clean,
                                isEmojiLike = isLikelyEmojiText(clean),
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 全 App 共用固定 6 格非滑動液態圖示選取軌道:
 * 沿用雙彈簧錯速液態膠囊 (leadingEdge / trailingEdge + primaryContainer + clipPath 反色層),
 * 支援純圖示模式 (標籤用) 與含預設鈴鐺模式 (UI-22d / UI-42 用), 並內建向下展開優先 4x5 分組浮窗.
 */
@Composable
internal fun AppIconPickerRow(
    mode: AppIconPickerMode,
    frequentKeys: List<String>,
    outlined: Boolean,
    selectedSpec: LiveIconSpec? = null,
    selectedTagIconKey: String? = null,
    onSelectDefaultBell: () -> Unit = {},
    onSelectIconKey: (String) -> Unit,
    testTagPrefix: String = "app_icon_picker",
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current

    val primaryKeys = remember(mode, frequentKeys) {
        if (mode == AppIconPickerMode.PURE_ICONS) {
            frequentKeys.take(5)
        } else {
            frequentKeys.take(4)
        }
    }
    val slotState = remember(mode, primaryKeys, selectedSpec, selectedTagIconKey) {
        resolveAppIconPickerSlotState(
            mode = mode,
            frequentKeys = primaryKeys,
            selectedSpec = selectedSpec,
            selectedTagIconKey = selectedTagIconKey,
        )
    }
    val selectedSlotIndex = slotState.selectedSlotIndex
    val selectedLibraryKey = remember(mode, selectedSpec, selectedTagIconKey) {
        when (mode) {
            AppIconPickerMode.PURE_ICONS -> AppIconCatalog.normalizeKey(selectedTagIconKey)
            AppIconPickerMode.WITH_DEFAULT_BELL -> (selectedSpec as? LiveIconSpec.LibraryIcon)?.key
        }
    }

    var isLibraryPopupOpen by remember { mutableStateOf(false) }
    var isLibraryPopupMounted by remember { mutableStateOf(false) }
    LaunchedEffect(isLibraryPopupOpen) {
        if (isLibraryPopupOpen) {
            isLibraryPopupMounted = true
        }
    }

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
            visibilityThreshold = 0.5f,
        )
        val slowSpring = spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 380f,
            visibilityThreshold = 0.5f,
        )

        coroutineScope {
            launch {
                leadingEdge.animateTo(
                    targetValue = targetLeft,
                    animationSpec = if (movingRight) slowSpring else fastSpring,
                )
            }
            launch {
                trailingEdge.animateTo(
                    targetValue = targetRight,
                    animationSpec = if (movingRight) fastSpring else slowSpring,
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
            .padding(2.dp),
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
                        cornerRadius = CornerRadius(radius, radius),
                    )
                },
        ) {
            AppIconTrackLayer(
                mode = mode,
                primaryKeys = primaryKeys,
                outlined = outlined,
                selectedSlotIndex = selectedSlotIndex,
                slot6Preview = slotState.slot6Preview,
                selectedLibraryKey = selectedLibraryKey,
                iconTint = unselectedIconColor,
                interactive = true,
                isInvertedOverlay = false,
                isLibraryPopupOpen = isLibraryPopupOpen,
                isLibraryPopupMounted = isLibraryPopupMounted,
                testTagPrefix = testTagPrefix,
                onSelectDefaultBell = {
                    isLibraryPopupOpen = false
                    onSelectDefaultBell()
                },
                onSelectPrimaryKey = { key ->
                    isLibraryPopupOpen = false
                    onSelectIconKey(key)
                },
                onToggleLibraryPopup = {
                    isLibraryPopupOpen = !isLibraryPopupOpen
                },
                onSelectPopupIconKey = { key ->
                    onSelectIconKey(key)
                    isLibraryPopupOpen = false
                },
                onDismissLibraryPopup = { isLibraryPopupOpen = false },
                onLibraryPopupExitFinished = {
                    if (!isLibraryPopupOpen) {
                        isLibraryPopupMounted = false
                    }
                },
                onBoundsMeasured = { index, left, right ->
                    val next = left to right
                    if (itemBounds[index] != next) {
                        itemBounds[index] = next
                    }
                },
            )

            AppIconTrackLayer(
                mode = mode,
                primaryKeys = primaryKeys,
                outlined = outlined,
                selectedSlotIndex = selectedSlotIndex,
                slot6Preview = slotState.slot6Preview,
                selectedLibraryKey = selectedLibraryKey,
                iconTint = selectedIconColor,
                interactive = false,
                isInvertedOverlay = true,
                isLibraryPopupOpen = false,
                isLibraryPopupMounted = false,
                testTagPrefix = testTagPrefix,
                onSelectDefaultBell = {},
                onSelectPrimaryKey = {},
                onToggleLibraryPopup = {},
                onSelectPopupIconKey = {},
                onDismissLibraryPopup = {},
                onLibraryPopupExitFinished = {},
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
                                cornerRadius = CornerRadius(radius, radius),
                            ),
                        )
                        clipPath(indicatorPath) {
                            this@drawWithContent.drawContent()
                        }
                    },
            )
        }
    }
}

@Composable
private fun AppIconTrackLayer(
    mode: AppIconPickerMode,
    primaryKeys: List<String>,
    outlined: Boolean,
    selectedSlotIndex: Int,
    slot6Preview: AppIconSlot6Preview,
    selectedLibraryKey: String?,
    iconTint: Color,
    interactive: Boolean,
    isInvertedOverlay: Boolean,
    isLibraryPopupOpen: Boolean,
    isLibraryPopupMounted: Boolean,
    testTagPrefix: String,
    onSelectDefaultBell: () -> Unit,
    onSelectPrimaryKey: (String) -> Unit,
    onToggleLibraryPopup: () -> Unit,
    onSelectPopupIconKey: (String) -> Unit,
    onDismissLibraryPopup: () -> Unit,
    onLibraryPopupExitFinished: () -> Unit,
    onBoundsMeasured: (index: Int, left: Float, right: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val defaultBellDesc = stringResource(R.string.cd_reminder_live_icon_default)
    val moreIconsDesc = stringResource(R.string.cd_more_tag_icons)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mode == AppIconPickerMode.WITH_DEFAULT_BELL) {
            val isBellSelected = selectedSlotIndex == 0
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
                                    onBoundsMeasured(0, left, right)
                                }
                                .semantics { selected = isBellSelected }
                                .slideOutCancelClickable(
                                    shape = RoundedCornerShape(50),
                                    role = Role.Tab,
                                    sinkScale = 1f,
                                    sinkTranslationY = 0.dp,
                                    maxDeepenAlpha = 0.08f,
                                    clickHaptic = if (isBellSelected) {
                                        TactileClickFeedback.None
                                    } else {
                                        TactileClickFeedback.LightClick
                                    },
                                    onClick = onSelectDefaultBell,
                                )
                                .testTag("${testTagPrefix}_bell")
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_notification_bell),
                    contentDescription = if (interactive) defaultBellDesc else null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        val keyStartIndex = if (mode == AppIconPickerMode.WITH_DEFAULT_BELL) 1 else 0
        primaryKeys.forEachIndexed { idx, key ->
            val slotIndex = keyStartIndex + idx
            val isSelected = slotIndex == selectedSlotIndex
            val drawableRes = AppIconDrawableRegistry.resolveDrawableResOrDefault(
                key = key,
                outlined = outlined,
            )
            val label = stringResource(TagIconCatalog.resolveIconLabelRes(key))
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
                                    onBoundsMeasured(slotIndex, left, right)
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
                                    onClick = { onSelectPrimaryKey(key) },
                                )
                                .testTag("${testTagPrefix}_icon_$key")
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(drawableRes),
                    contentDescription = if (interactive) label else null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        val trailingIndex = APP_ICON_PICKER_SLOT_COUNT - 1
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
                                onClick = onToggleLibraryPopup,
                            )
                            .testTag("${testTagPrefix}_more_button")
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (slot6Preview) {
                AppIconSlot6Preview.MoreDots -> {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = if (interactive) moreIconsDesc else null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp),
                    )
                }
                is AppIconSlot6Preview.LibraryIcon -> {
                    val drawableRes = AppIconDrawableRegistry.resolveDrawableResOrDefault(
                        key = slot6Preview.key,
                        outlined = outlined,
                    )
                    Icon(
                        painter = painterResource(drawableRes),
                        contentDescription = if (interactive) moreIconsDesc else null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp),
                    )
                }
                is AppIconSlot6Preview.CustomText -> {
                    // 彩色 Emoji 僅於底層單次繪製避免反色層雙層疊字; 純文字隨反色層變色
                    if (!isInvertedOverlay || !slot6Preview.isEmojiLike) {
                        val clusterCount = LiveIconSpec.splitGraphemeClusters(slot6Preview.text).size
                        val fontSize = when {
                            slot6Preview.isEmojiLike && clusterCount >= 2 -> 11.sp
                            slot6Preview.isEmojiLike -> 14.sp
                            clusterCount >= 2 -> 10.sp
                            else -> 13.sp
                        }
                        Text(
                            text = slot6Preview.text,
                            fontSize = fontSize,
                            lineHeight = (fontSize.value + 2f).sp,
                            fontWeight = FontWeight.Bold,
                            color = iconTint,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
            }

            if (interactive && isLibraryPopupMounted) {
                AppIconLibraryPopup(
                    visible = isLibraryPopupOpen,
                    outlined = outlined,
                    selectedKey = selectedLibraryKey,
                    onSelectKey = onSelectPopupIconKey,
                    onDismiss = onDismissLibraryPopup,
                    onExitFinished = onLibraryPopupExitFinished,
                    testTagPrefix = "${testTagPrefix}_library",
                )
            }
        }
    }
}
