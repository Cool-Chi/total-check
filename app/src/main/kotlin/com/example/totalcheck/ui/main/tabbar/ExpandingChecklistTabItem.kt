package com.example.totalcheck.ui.main.tabbar

import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.ui.main.tactile.LocalKeyboardFocusVisible
import com.example.totalcheck.ui.main.tactile.PRESS_SINK_SCALE
import com.example.totalcheck.ui.main.tactile.PRESS_SINK_TRANSLATION_Y
import com.example.totalcheck.ui.main.tactile.TactileHaptics
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlin.math.roundToInt

@Composable
internal fun ExpandingChecklistTag(
    checklist: ChecklistEntity,
    totalCount: Int,
    uncheckedCount: Int,
    metricsHolder: ExpandingTagMetricsHolder,
    pressState: TabPressState,
    isSelectedProvider: () -> Boolean,
    canReorder: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    selectionFractionProvider: () -> Float,
    focusRequester: FocusRequester,
    onSelect: () -> Unit,
    onStartInlineRename: () -> Unit,
    onMoveLeftAction: (() -> Unit)?,
    onMoveRightAction: (() -> Unit)?,
    onMoveFocusLeft: () -> Unit,
    onMoveFocusRight: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isReducedMotion = LocalReducedMotion.current
    val keyboardFocusController = LocalKeyboardFocusVisible.current
    val hoverInteractionSource = remember(checklist.id) { MutableInteractionSource() }
    val isHovered by hoverInteractionSource.collectIsHoveredAsState()
    var isFocused by remember(checklist.id) { mutableStateOf(false) }

    val unselectedContainerColor = colorScheme.surfaceContainerHigh
    val hoveredContainerColor = colorScheme.surfaceContainerHighest
    val selectedContainerColor = colorScheme.primaryContainer
    val unselectedBorderColor = colorScheme.outlineVariant
    val selectedBorderColor = colorScheme.primary
    val unselectedLabelColor = colorScheme.onSurfaceVariant
    val selectedLabelColor = colorScheme.onPrimaryContainer
    val focusRingColor = colorScheme.primary
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val maxDeepenAlpha = if (isDarkSurface) 0.24f else 0.14f

    val titleStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    val countStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum"
    )
    val countText = if (totalCount == 0) "(0)" else "($uncheckedCount/$totalCount)"
    val referenceCountText = buildStableCountTemplate(totalCount)
    val countBucketDigits = if (totalCount <= 0) 0 else totalCount.toString().length
    val stableCountWidthHolder = remember(checklist.id) { StableCountWidthHolder() }

    val tabSelectionState = remember(checklist.id, selectionFractionProvider) {
        derivedStateOf { selectionFractionProvider().coerceIn(0f, 1f) }
    }
    val fastSelectionProvider: () -> Float = remember(tabSelectionState) {
        { tabSelectionState.value }
    }

    val a11yDescription = if (totalCount == 0) {
        stringResource(R.string.a11y_tab_empty, checklist.name)
    } else {
        stringResource(R.string.a11y_tab_counts, checklist.name, uncheckedCount, totalCount)
    }
    val moveLeftLabel = stringResource(R.string.a11y_move_left)
    val moveRightLabel = stringResource(R.string.a11y_move_right)
    val inlineRenameLabel = stringResource(R.string.a11y_double_tap_rename_checklist)

    val basePadHPx = with(density) { 14.dp.toPx() }
    val expandedPadHPx = with(density) { 18.dp.toPx() }
    val padVPx = with(density) { 9.dp.toPx() }
    val minPillHeightPx = with(density) { 40.dp.roundToPx() }
    val countGapFullPx = with(density) { 6.dp.toPx() }
    val maxTitleWidthPx = with(density) { 168.dp.roundToPx() }
    val sinkTranslationPx = with(density) { PRESS_SINK_TRANSLATION_Y.toPx() }
    val titleConstraints = remember(maxTitleWidthPx) { Constraints(maxWidth = maxTitleWidthPx) }
    val countConstraints = remember { Constraints() }
    val unboundedConstraints = remember { Constraints() }

    Layout(
        modifier = Modifier
            .testTag("checklist_tab_${checklist.id}")
            .graphicsLayer {
                val p = pressState.pressAnim.value.coerceIn(0f, 1f)
                if (!isReducedMotion && p > 0.001f) {
                    val t = fastSelectionProvider()
                    val currentPillW = lerp(metricsHolder.baseWidthPx, metricsHolder.expandedWidthPx, t)
                    val w = size.width.coerceAtLeast(1f)
                    val sc = lerp(1f, PRESS_SINK_SCALE, p)
                    scaleX = sc
                    scaleY = sc
                    translationY = lerp(0f, sinkTranslationPx, p)
                    transformOrigin = TransformOrigin(((currentPillW * 0.5f) / w).coerceIn(0f, 1f), 0.5f)
                }
            }
            .hoverable(interactionSource = hoverInteractionSource)
            .drawBehind {
                val t = fastSelectionProvider()
                val p = pressState.pressFractionState.floatValue.coerceIn(0f, 1f)
                val currentPillW = lerp(metricsHolder.baseWidthPx, metricsHolder.expandedWidthPx, t)
                    .coerceIn(1f, size.width.coerceAtLeast(1f))
                val pillSize = Size(currentPillW, size.height)
                val radius = size.height / 2f
                val corner = CornerRadius(radius, radius)
                val baseBg = if (isHovered) hoveredContainerColor else unselectedContainerColor
                drawRoundRect(
                    color = lerpColor(baseBg, selectedContainerColor, t),
                    size = pillSize,
                    cornerRadius = corner
                )
                if (p > 0.001f) {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = maxDeepenAlpha * p),
                        size = pillSize,
                        cornerRadius = corner
                    )
                }
                val borderStrokePx = lerp(1.dp.toPx(), 1.5.dp.toPx(), t)
                drawRoundRect(
                    color = lerpColor(unselectedBorderColor, selectedBorderColor, t),
                    size = pillSize,
                    cornerRadius = corner,
                    style = Stroke(width = borderStrokePx)
                )
                if (isFocused && keyboardFocusController.isKeyboardFocusVisible) {
                    val focusInset = 2.dp.toPx()
                    drawRoundRect(
                        color = focusRingColor.copy(alpha = 0.85f),
                        topLeft = Offset(focusInset, focusInset),
                        size = Size(
                            width = (currentPillW - focusInset * 2f).coerceAtLeast(1f),
                            height = (size.height - focusInset * 2f).coerceAtLeast(1f)
                        ),
                        cornerRadius = CornerRadius(
                            (radius - focusInset).coerceAtLeast(0f),
                            (radius - focusInset).coerceAtLeast(0f)
                        ),
                        style = Stroke(width = 1.75.dp.toPx())
                    )
                }
            }
            .focusRequester(focusRequester)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onMoveFocusLeft()
                            true
                        }
                        Key.DirectionRight -> {
                            onMoveFocusRight()
                            true
                        }
                        Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                onSelect()
                                true
                            } else false
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .semantics {
                val isSelectedNow = isSelectedProvider()
                role = Role.Tab
                selected = isSelectedNow
                contentDescription = a11yDescription
                onClick {
                    onSelect()
                    true
                }
                val actions = buildList {
                    if (isSelectedNow) {
                        add(CustomAccessibilityAction(inlineRenameLabel) { onStartInlineRename(); true })
                    }
                    if (canReorder) {
                        if (canMoveLeft && onMoveLeftAction != null) {
                            add(CustomAccessibilityAction(moveLeftLabel) { onMoveLeftAction(); true })
                        }
                        if (canMoveRight && onMoveRightAction != null) {
                            add(CustomAccessibilityAction(moveRightLabel) { onMoveRightAction(); true })
                        }
                    }
                }
                if (actions.isNotEmpty()) {
                    customActions = actions
                }
            },
        content = {
            StaticExpandingTagTexts(
                title = checklist.name,
                countText = countText,
                referenceCountText = referenceCountText,
                titleStyle = titleStyle,
                countStyle = countStyle,
                unselectedLabelColor = unselectedLabelColor,
                selectedLabelColor = selectedLabelColor,
                selectionFractionProvider = fastSelectionProvider,
                stableCountWidthHolder = stableCountWidthHolder,
                countBucketDigits = countBucketDigits,
                basePadHPx = basePadHPx,
                expandedPadHPx = expandedPadHPx,
                padVPx = padVPx,
                minPillHeightPx = minPillHeightPx,
                countGapFullPx = countGapFullPx,
                titleConstraints = titleConstraints,
                countConstraints = countConstraints,
                metricsHolder = metricsHolder
            )
        }
    ) { measurables, _ ->
        val contentPlaceable = measurables[0].measure(unboundedConstraints)
        val pillWidth = metricsHolder.expandedWidthPx
            .roundToInt()
            .coerceAtLeast(0)
        val pillHeight = metricsHolder.pillHeightPx.coerceAtLeast(contentPlaceable.height)

        layout(pillWidth, pillHeight) {
            contentPlaceable.placeRelative(0, 0)
        }
    }
}

@Composable
internal fun ExpandingChecklistTabSlot(
    index: Int,
    totalTabsCount: Int,
    checklist: ChecklistEntity,
    items: List<CheckItemEntity>,
    dragController: TabBarDragController,
    editingChecklistId: Long?,
    editingTextFieldValue: TextFieldValue,
    onInlineEditValueChange: (TextFieldValue) -> Unit,
    commitTabInlineRename: () -> Unit,
    startTabInlineRename: (Long) -> Unit,
    focusRequesters: HashMap<Long, FocusRequester>,
    metricsHoldersById: HashMap<Long, ExpandingTagMetricsHolder>,
    tabPressStates: HashMap<Long, TabPressState>,
    selectionFractionFor: (Int, Long) -> Float,
    resolvedActiveChecklistIdProvider: () -> Long?,
    currentChecklistsState: State<List<ChecklistEntity>>,
    currentDisplayedChecklistsState: State<List<ChecklistEntity>>,
    currentOnSelectPageState: State<(Int) -> Unit>,
    hasMoveLeft: Boolean,
    hasMoveRight: Boolean,
    currentOnMoveChecklistLeftState: State<((Long) -> Unit)?>,
    currentOnMoveChecklistRightState: State<((Long) -> Unit)?>,
    tactileHaptics: TactileHaptics,
    isReducedMotion: Boolean
) {
    val density = LocalDensity.current
    val totalCount = items.size
    val uncheckedCount = remember(items) { items.count { !it.isChecked } }
    val isDragged = dragController.draggedChecklistId == checklist.id

    if (isDragged) {
        val slotWidthDp = with(density) { dragController.draggedVisualWidthPx.toDp() }
            .coerceAtLeast(48.dp)
        val slotHeightDp = with(density) { dragController.draggedUnscaledHeightPx.toDp() }
            .coerceAtLeast(40.dp)
        val slotScaleY = if (
            checklist.id == resolvedActiveChecklistIdProvider() &&
            !isReducedMotion
        ) {
            ACTIVE_TAG_SCALE
        } else {
            1f
        }
        DashedTabEmptySlot(
            widthDp = slotWidthDp,
            heightDp = slotHeightDp,
            visualScaleY = slotScaleY
        )
    } else {
        val requester = remember(checklist.id) {
            focusRequesters.getOrPut(checklist.id) { FocusRequester() }
        }
        val tagMetricsHolder = remember(checklist.id) {
            metricsHoldersById.getOrPut(checklist.id) { ExpandingTagMetricsHolder() }
        }
        if (editingChecklistId == checklist.id) {
            InlineEditingChecklistTag(
                checklist = checklist,
                value = editingTextFieldValue,
                onValueChange = onInlineEditValueChange,
                metricsHolder = tagMetricsHolder,
                onConfirm = commitTabInlineRename
            )
        } else {
            val tagPressState = remember(checklist.id) {
                tabPressStates.getOrPut(checklist.id) { TabPressState() }
            }
            val currentIndexState = rememberUpdatedState(index)
            val totalListSizeState = rememberUpdatedState(totalTabsCount)
            val canReorder = totalTabsCount > 1
            val tabSelectionFractionProvider = remember(checklist.id, selectionFractionFor) {
                { selectionFractionFor(currentIndexState.value, checklist.id) }
            }
            val tabIsSelectedProvider = remember(checklist.id, resolvedActiveChecklistIdProvider) {
                { checklist.id == resolvedActiveChecklistIdProvider() }
            }
            val onSelectTab = remember(checklist.id) {
                {
                    val realIdx = currentChecklistsState.value.indexOfFirst {
                        it.id == checklist.id
                    }
                    if (realIdx >= 0) {
                        if (checklist.id == resolvedActiveChecklistIdProvider()) {
                            tactileHaptics.performUiClick()
                        } else {
                            tactileHaptics.performTabSwitch()
                        }
                        currentOnSelectPageState.value(realIdx)
                    }
                }
            }
            val onStartInlineRenameTab = remember(checklist.id, startTabInlineRename) {
                { startTabInlineRename(checklist.id) }
            }
            val onMoveLeftTab = remember(checklist.id, hasMoveLeft) {
                if (hasMoveLeft) {
                    {
                        tactileHaptics.performDragReorderSwap()
                        currentOnMoveChecklistLeftState.value?.invoke(checklist.id)
                        Unit
                    }
                } else {
                    null
                }
            }
            val onMoveRightTab = remember(checklist.id, hasMoveRight) {
                if (hasMoveRight) {
                    {
                        tactileHaptics.performDragReorderSwap()
                        currentOnMoveChecklistRightState.value?.invoke(checklist.id)
                        Unit
                    }
                } else {
                    null
                }
            }
            val onMoveFocusLeftTab = remember(checklist.id) {
                {
                    val prevIdx = currentIndexState.value - 1
                    if (prevIdx >= 0) {
                        tactileHaptics.performTabSwitch()
                        currentOnSelectPageState.value(prevIdx)
                        currentDisplayedChecklistsState.value.getOrNull(prevIdx)?.let { prevList ->
                            focusRequesters[prevList.id]?.requestFocus()
                        }
                    }
                }
            }
            val onMoveFocusRightTab = remember(checklist.id) {
                {
                    val nextIdx = currentIndexState.value + 1
                    if (nextIdx < totalListSizeState.value) {
                        tactileHaptics.performTabSwitch()
                        currentOnSelectPageState.value(nextIdx)
                        currentDisplayedChecklistsState.value.getOrNull(nextIdx)?.let { nextList ->
                            focusRequesters[nextList.id]?.requestFocus()
                        }
                    }
                }
            }

            ExpandingChecklistTag(
                checklist = checklist,
                totalCount = totalCount,
                uncheckedCount = uncheckedCount,
                metricsHolder = tagMetricsHolder,
                pressState = tagPressState,
                isSelectedProvider = tabIsSelectedProvider,
                canReorder = canReorder,
                canMoveLeft = index > 0,
                canMoveRight = index < totalTabsCount - 1,
                selectionFractionProvider = tabSelectionFractionProvider,
                focusRequester = requester,
                onSelect = onSelectTab,
                onStartInlineRename = onStartInlineRenameTab,
                onMoveLeftAction = onMoveLeftTab,
                onMoveRightAction = onMoveRightTab,
                onMoveFocusLeft = onMoveFocusLeftTab,
                onMoveFocusRight = onMoveFocusRightTab
            )
        }
    }
}
