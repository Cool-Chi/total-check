package com.example.totalcheck.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.example.totalcheck.R
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private const val PRIMARY_TAG_ICON_COUNT = 5

/**
 * 共用平滑插值曲線函數（供資訊卡設定面板展開收合與中心聚焦縮放共用）。
 */
internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * 共用標籤池編輯區塊（新增標籤輸入列 + 固定 6 格非滑動液態圖示選擇列 + 標籤晶片池）：
 * - `compact = true`：適用於資訊卡設定面板內固定高度之精簡卡片（晶片池具獨立垂直捲動容器）。
 * - `compact = false`：適用於全域設定面板之標準寬幅卡片。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TagPoolEditorSection(
    scope: TagScope,
    compact: Boolean,
    tags: List<TagDefinition>,
    newTagName: String,
    onNewTagNameChange: (String) -> Unit,
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    onCreateTag: (cleanName: String, iconKey: String) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit,
    editingTag: TagDefinition? = null,
    onSelectTagToEdit: (TagDefinition) -> Unit = {},
    onCancelEditTag: () -> Unit = {},
    onUpdateTag: (originalTag: TagDefinition, cleanName: String, iconKey: String) -> Unit = { _, _, _ -> },
    onTextInputFocusChanged: (Boolean) -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val sanitizedName = TagCatalog.sanitizeTagName(newTagName)
    val isEditing = editingTag != null
    val isDuplicateInEdit = editingTag != null &&
        sanitizedName.isNotEmpty() &&
        sanitizedName != editingTag.name &&
        tags.any { it.name == sanitizedName }
    val canSubmit = sanitizedName.isNotEmpty() && !isDuplicateInEdit
    val scopeKey = scope.name.lowercase()
    var isTagInputFocused by remember { mutableStateOf(false) }
    val currentOnTextInputFocusChanged by rememberUpdatedState(onTextInputFocusChanged)
    DisposableEffect(Unit) {
        onDispose {
            if (isTagInputFocused) {
                isTagInputFocused = false
                currentOnTextInputFocusChanged(false)
            }
        }
    }

    val submit: () -> Unit = {
        if (canSubmit) {
            val activeEdit = editingTag
            if (activeEdit != null) {
                onUpdateTag(activeEdit, sanitizedName, selectedIconKey)
            } else {
                onCreateTag(sanitizedName, selectedIconKey)
            }
        }
    }

    val inputHeight = if (compact) 32.dp else 38.dp
    val inputCorner = if (compact) 12.dp else 14.dp
    val inputHorizontalPad = if (compact) 10.dp else 12.dp
    val rowSpacing = if (compact) 6.dp else 8.dp
    val inputTestTag = if (compact) {
        "settings_new_tag_name_input_$scopeKey"
    } else {
        "global_settings_new_tag_input"
    }
    val submitButtonTestTag = if (compact) {
        if (isEditing) "settings_save_tag_button_$scopeKey" else "settings_create_tag_button_$scopeKey"
    } else {
        if (isEditing) "global_settings_save_tag_button" else "global_settings_create_tag_button"
    }
    val cancelButtonTestTag = if (compact) {
        "settings_cancel_edit_tag_button_$scopeKey"
    } else {
        "global_settings_cancel_edit_tag_button"
    }
    val placeholderRes = if (scope == TagScope.GLOBAL) {
        R.string.item_tags_new_global_placeholder
    } else {
        R.string.item_tags_new_checklist_placeholder
    }
    val emptyHintRes = if (scope == TagScope.GLOBAL) {
        R.string.settings_global_tags_empty_hint
    } else {
        R.string.settings_checklist_tags_empty_hint
    }

    val inputBorderColor = when {
        isDuplicateInEdit -> colorScheme.error
        isEditing -> colorScheme.primary.copy(alpha = 0.78f)
        else -> colorScheme.outlineVariant
    }

    // 標籤輸入列（新增模式：輸入框 + 建立鈕；編輯模式：輸入框 + 儲存鈕 + 取消鈕）
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(rowSpacing)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(inputHeight),
            shape = RoundedCornerShape(inputCorner),
            color = colorScheme.surfaceContainerHighest,
            border = BorderStroke(if (isEditing || isDuplicateInEdit) 1.25.dp else 1.dp, inputBorderColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = inputHorizontalPad),
                contentAlignment = Alignment.CenterStart
            ) {
                if (newTagName.isEmpty()) {
                    Text(
                        text = stringResource(placeholderRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = newTagName,
                    onValueChange = onNewTagNameChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            val nextFocused = focusState.isFocused
                            if (isTagInputFocused != nextFocused) {
                                isTagInputFocused = nextFocused
                                currentOnTextInputFocusChanged(nextFocused)
                            }
                        }
                        .testTag(inputTestTag)
                )
            }
        }

        TactileButton(
            onClick = submit,
            enabled = canSubmit,
            shape = RoundedCornerShape(inputCorner),
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
            contentPadding = PaddingValues(horizontal = if (compact) 8.dp else 11.dp, vertical = 0.dp),
            modifier = Modifier
                .height(inputHeight)
                .testTag(submitButtonTestTag)
        ) {
            Icon(
                imageVector = if (isEditing) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(if (compact) 14.dp else 16.dp)
            )
            Spacer(modifier = Modifier.width(if (compact) 2.dp else 3.dp))
            Text(
                text = stringResource(if (isEditing) R.string.action_save else R.string.action_create),
                style = if (compact) {
                    MaterialTheme.typography.labelSmall
                } else {
                    MaterialTheme.typography.labelMedium
                },
                fontWeight = FontWeight.Bold
            )
        }

        if (isEditing) {
            TactileIconButton(
                onClick = onCancelEditTag,
                shape = RoundedCornerShape(inputCorner),
                containerColor = colorScheme.surfaceContainerHighest,
                contentColor = colorScheme.onSurfaceVariant,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .size(inputHeight)
                    .testTag(cancelButtonTestTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_cancel_edit_tag),
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            }
        }
    }

    if (isDuplicateInEdit) {
        Text(
            text = stringResource(R.string.tag_edit_duplicate_name_error),
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .testTag("tag_edit_duplicate_error_$scopeKey")
        )
    }

    // 固定 6 格非滑動液態圖示選擇列（5 個系統固定常用圖示＋第 6 格「⋯」氣泡浮窗格選取更多圖示）
    LiquidFixedTagIconRow(
        scope = scope,
        selectedKey = selectedIconKey,
        onSelectKey = onSelectIconKey,
        modifier = Modifier.fillMaxWidth()
    )

    // 標籤晶片池
    if (compact) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (tags.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(emptyHintRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    TagPoolChipFlowGrid(
                        tags = tags,
                        compact = true,
                        editingTag = editingTag,
                        onSelectTagToEdit = onSelectTagToEdit,
                        onDeleteTag = onDeleteTag
                    )
                }
            }
        }
    } else {
        if (tags.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(emptyHintRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                )
            }
        } else {
            TagPoolChipFlowGrid(
                tags = tags,
                compact = false,
                editingTag = editingTag,
                onSelectTagToEdit = onSelectTagToEdit,
                onDeleteTag = onDeleteTag
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagPoolChipFlowGrid(
    tags: List<TagDefinition>,
    compact: Boolean,
    editingTag: TagDefinition?,
    onSelectTagToEdit: (TagDefinition) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val spacing = if (compact) 6.dp else 8.dp
    val pillShape = RoundedCornerShape(50)

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        tags.forEach { tagDef ->
            val isSelectedForEdit = editingTag != null &&
                editingTag.scope == tagDef.scope &&
                editingTag.name == tagDef.name
            val chipTestTag = if (compact) {
                "settings_pool_tag_${tagDef.storageToken}"
            } else {
                "global_settings_tag_chip_${tagDef.storageToken}"
            }
            val deleteTestTag = if (compact) {
                "delete_pool_tag_${tagDef.storageToken}"
            } else {
                "global_settings_delete_tag_${tagDef.storageToken}"
            }
            val editChipDesc = stringResource(R.string.cd_edit_tag_in_pool, tagDef.name)

            Surface(
                shape = pillShape,
                color = if (isSelectedForEdit) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHighest
                },
                border = BorderStroke(
                    width = if (isSelectedForEdit) 1.5.dp else 1.dp,
                    color = if (isSelectedForEdit) {
                        colorScheme.primary
                    } else {
                        colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier.testTag(chipTestTag)
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 2.dp,
                        end = if (compact) 4.dp else 5.dp,
                        top = if (compact) 2.dp else 3.dp,
                        bottom = if (compact) 2.dp else 3.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .slideOutCancelClickable(
                                shape = pillShape,
                                role = Role.Button,
                                clickHaptic = TactileClickFeedback.LightClick,
                                onClick = { onSelectTagToEdit(tagDef) }
                            )
                            .clip(pillShape)
                            .semantics {
                                selected = isSelectedForEdit
                                contentDescription = editChipDesc
                            }
                            .padding(
                                start = if (compact) 6.dp else 8.dp,
                                end = if (compact) 4.dp else 6.dp,
                                top = if (compact) 1.dp else 2.dp,
                                bottom = if (compact) 1.dp else 2.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = TagIconCatalog.resolveTagIcon(
                                iconKey = tagDef.iconKey,
                                scope = tagDef.scope
                            ),
                            contentDescription = null,
                            tint = if (isSelectedForEdit) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.primary
                            },
                            modifier = Modifier.size(if (compact) 13.dp else 15.dp)
                        )
                        Spacer(modifier = Modifier.width(if (compact) 4.dp else 5.dp))
                        Text(
                            text = tagDef.name,
                            style = if (compact) {
                                MaterialTheme.typography.labelSmall
                            } else {
                                MaterialTheme.typography.labelMedium
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelectedForEdit) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.onSurface
                            },
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = Modifier.width(if (compact) 2.dp else 3.dp))
                    TactileIconButton(
                        onClick = { onDeleteTag(tagDef) },
                        clickHaptic = TactileClickFeedback.DestructiveConfirm,
                        modifier = Modifier
                            .size(if (compact) 20.dp else 22.dp)
                            .testTag(deleteTestTag),
                        shape = CircleShape,
                        containerColor = colorScheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = colorScheme.onErrorContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                R.string.cd_delete_tag_from_pool,
                                tagDef.name
                            ),
                            modifier = Modifier.size(if (compact) 11.dp else 12.dp)
                        )
                    }
                }
            }
        }
    }
}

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

/**
 * 記錄氣泡浮窗相對於「⋯」按鈕之真實錨點比例與展開方向，
 * 由 PopupPositionProvider 直接寫入、graphicsLayer 零重組讀取。
 */
private class MorePopupAnchorMetrics {
    var pivotX: Float = 0.88f
    var isPlacedAbove: Boolean = true
}

@Composable
private fun MoreTagIconsPopup(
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
                    extraOptions.chunked(4).forEach { rowOptions ->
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
