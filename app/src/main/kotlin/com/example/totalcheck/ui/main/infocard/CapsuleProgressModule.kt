package com.example.totalcheck.ui.main.infocard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.theme.LocalReducedMotion
import com.example.totalcheck.ui.theme.LocalThemeTransitioning
import com.example.totalcheck.ui.main.ChecklistFilterState
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.smoothstep

/**
 * UI-11 清單資訊卡（組合 InfoCardHoldExpandState、ProgressSummaryContent、
 * MorphingResetCloseButton 與 UI-19 InfoCardSettingsPanelContent）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CapsuleProgressModule(
    checklistId: Long,
    uncheckedCount: Int,
    totalCount: Int,
    progressProvider: () -> Float,
    filterState: ChecklistFilterState,
    globalTagPool: ImmutableList<TagDefinition> = ImmutableList(emptyList()),
    checklistTagPool: ImmutableList<TagDefinition> = ImmutableList(emptyList()),
    onToggleFilter: () -> Unit,
    onLongClickFilter: () -> Unit = {},
    onReset: () -> Unit,
    canDeleteChecklist: Boolean,
    archivedCount: Int = 0,
    archivedItems: ImmutableList<CheckItemEntity> = ImmutableList(emptyList()),
    onUnarchiveItem: (CheckItemEntity) -> Unit = {},
    onDeleteArchivedItemForever: (CheckItemEntity) -> Unit = {},
    onCreateTagInPool: (name: String, iconKey: String, scope: TagScope) -> Unit = { _, _, _ -> },
    onUpdateTagInPool: (originalTag: TagDefinition, newName: String, newIconKey: String) -> Unit = { _, _, _ -> },
    onDeleteTagFromPool: (TagDefinition) -> Unit = {},
    onImportFromClipboard: (onCreatedNewChecklist: () -> Unit) -> Unit = {},
    onExportTextToClipboard: () -> Unit = {},
    onExportJsonToClipboard: () -> Unit = {},
    onExportJsonToFile: () -> Unit = {},
    displayConfig: ChecklistDisplayConfig = ChecklistDisplayConfig(),
    onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit = {},
    onResetDisplayConfig: () -> Unit = {},
    onRenameChecklist: () -> Unit,
    onLongClickRenameChecklist: () -> Unit = {},
    onDeleteChecklist: () -> Unit,
    onSettingsPanelOpenChanged: (Boolean) -> Unit = {},
    onSettingsTextInputFocusChanged: (Boolean) -> Unit = {},
    activeLiveSession: ActiveLiveSessionRecord? = null,
    activeChecklistLiveUpdate: ReminderEntity? = null,
    checklistLiveIconEmoji: String? = null,
    onStartManualLiveSession: (Long) -> Unit = {},
    onStopLiveSession: () -> Unit = {},
    onToggleChecklistAlwaysOnLiveUpdate: (Boolean) -> Unit = {},
    onSelectChecklistLiveIconEmoji: (String?) -> Unit = {},
    onLiveUpdatePermissionDenied: () -> Unit = {},
    activeChecklistReminder: ReminderEntity? = null,
    hasAnyActiveItemReminder: Boolean = false,
    onOpenChecklistReminder: () -> Unit = {},
    onQuickChecklistReminder15m: () -> Unit = {},
    reminderButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    renameButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    deleteButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val freezeColorTransition = LocalThemeTransitioning.current || isReducedMotion
    val colorSpec: AnimationSpec<Color> = if (freezeColorTransition) {
        snap()
    } else {
        spring(dampingRatio = 0.8f, stiffness = 380f)
    }

    // 保留為 State<Color> 不於 Composition 解包，延遲至 BasicText ColorProducer 與 Canvas Draw 階段讀取
    val targetAccentColor = if (uncheckedCount == 0 && totalCount > 0) colorScheme.primary else colorScheme.tertiary
    val animatedAccentColorState = animateColorAsState(
        targetValue = targetAccentColor,
        animationSpec = colorSpec,
        label = "progressAccent"
    )

    val completedCount = (totalCount - uncheckedCount).coerceAtLeast(0)
    var previousCompletedCount by remember { mutableIntStateOf(completedCount) }
    val badgePulse = remember { Animatable(1f) }
    LaunchedEffect(completedCount, totalCount, isReducedMotion) {
        val prev = previousCompletedCount
        previousCompletedCount = completedCount
        if (isReducedMotion || totalCount <= 0) {
            badgePulse.snapTo(1f)
        } else {
            if (completedCount != prev) {
                badgePulse.snapTo(if (completedCount > prev) 1.18f else 0.90f)
            }
            if (badgePulse.value != 1f || badgePulse.targetValue != 1f) {
                badgePulse.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.4f, stiffness = 420f)
                )
            }
        }
    }

    val holdExpandState = rememberInfoCardHoldExpandState(
        isReducedMotion = isReducedMotion,
        onSettingsPanelOpenChanged = onSettingsPanelOpenChanged
    )

    val closeSettingsPanel = remember(holdExpandState, keyboardController, focusManager) {
        {
            holdExpandState.closeSettingsPanel(
                keyboardController = keyboardController,
                focusManager = focusManager
            )
        }
    }

    BackHandler(enabled = holdExpandState.isSettingsInteractionOpen) {
        closeSettingsPanel()
    }

    val openSettingsLongClickLabel = stringResource(R.string.a11y_open_info_card_settings)
    val cardShape = remember { RoundedCornerShape(24.dp) }
    val normalBorderColor = colorScheme.outlineVariant
    val expandedBorderColor = colorScheme.primary.copy(alpha = 0.72f)
    val cardCornerRadiusPx = with(density) { 24.dp.toPx() }
    val minNaturalCardHeightPx = with(density) { 96.dp.roundToPx() }
    val extraExpandedHeightPx = with(density) { 16.dp.roundToPx() }
    val normalExitShiftPx = with(density) { 8.dp.toPx() }

    val badgePulseProvider = remember(badgePulse) { { badgePulse.value } }
    val transitionProgressProvider = remember(holdExpandState) { { holdExpandState.transitionProgressAnim.value } }
    val setChildActionButtonPressed = remember(holdExpandState) {
        { pressed: Boolean -> holdExpandState.isChildActionButtonPressed = pressed }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .graphicsLayer {
                val charge = if (isReducedMotion) 0f else holdExpandState.holdChargeAnim.value.coerceIn(0f, 1f)
                val s = lerp(1f, 0.985f, charge)
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            // ADR-006 零重組外層高度插值：僅於 Layout 階段讀取 transitionProgressAnim，同步 1:1 推動下方項目堆疊列表
            .infoCardExpandHeightLayout(
                state = holdExpandState,
                minNaturalCardHeightPx = minNaturalCardHeightPx,
                extraExpandedHeightPx = extraExpandedHeightPx
            )
            .clip(cardShape)
            .clipToBounds()
            // 零重組外框線漸變：於 Draw 階段讀取蓄力與展開進度，蓄力至開啟無縫銜接藍色邊框
            .drawWithContent {
                drawContent()
                val borderBlue = holdExpandState.computeBorderBlueProgress()
                val strokePx = lerp(1f, 1.6f, borderBlue).dp.toPx()
                val halfStroke = strokePx * 0.5f
                val insetRadius = (cardCornerRadiusPx - halfStroke).coerceAtLeast(0f)
                drawRoundRect(
                    color = lerpColor(normalBorderColor, expandedBorderColor, borderBlue),
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(
                        width = (size.width - strokePx).coerceAtLeast(0f),
                        height = (size.height - strokePx).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius(insetRadius, insetRadius),
                    style = Stroke(width = strokePx)
                )
            }
            .semantics {
                if (!holdExpandState.isSettingsPanelActive) {
                    customActions = listOf(
                        CustomAccessibilityAction(openSettingsLongClickLabel) {
                            holdExpandState.openSettingsPanel(false)
                            true
                        }
                    )
                }
            }
            .infoCardHoldExpandGesture(
                state = holdExpandState,
                isReducedMotion = isReducedMotion,
                viewConfig = viewConfig,
                scope = scope,
                tactileHaptics = tactileHaptics
            )
            .testTag("capsule_progress_module"),
        shape = cardShape,
        color = colorScheme.surfaceContainerHigh,
        border = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clipToBounds()
        ) {
            // 僅於完全展開靜止（OPEN）時卸載原精簡層，展開與收合過程全程交疊溶轉、零空白斷層
            if (holdExpandState.settingsPhase != SettingsPanelPhase.OPEN) {
                ProgressSummaryContent(
                    checklistId = checklistId,
                    uncheckedCount = uncheckedCount,
                    totalCount = totalCount,
                    progressProvider = progressProvider,
                    accentColorState = animatedAccentColorState,
                    targetAccentColor = targetAccentColor,
                    freezeColorTransition = freezeColorTransition,
                    badgePulseProvider = badgePulseProvider,
                    transitionProgressProvider = transitionProgressProvider,
                    normalExitShiftPx = normalExitShiftPx,
                    filterState = filterState,
                    globalTagPool = globalTagPool,
                    checklistTagPool = checklistTagPool,
                    displayConfig = displayConfig,
                    canDeleteChecklist = canDeleteChecklist,
                    activeChecklistReminder = activeChecklistReminder,
                    activeChecklistLiveUpdate = activeChecklistLiveUpdate,
                    hasAnyActiveItemReminder = hasAnyActiveItemReminder,
                    onToggleFilter = onToggleFilter,
                    onLongClickFilter = onLongClickFilter,
                    onOpenChecklistReminder = onOpenChecklistReminder,
                    onQuickChecklistReminder15m = onQuickChecklistReminder15m,
                    onRenameChecklist = onRenameChecklist,
                    onLongClickRenameChecklist = onLongClickRenameChecklist,
                    onDeleteChecklist = onDeleteChecklist,
                    onChildActionButtonPressedChange = setChildActionButtonPressed,
                    reminderButtonFocusRequester = reminderButtonFocusRequester,
                    renameButtonFocusRequester = renameButtonFocusRequester,
                    deleteButtonFocusRequester = deleteButtonFocusRequester,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            if (holdExpandState.isSettingsContentMounted) {
                val isChecklistAlwaysOnEnabled = activeChecklistLiveUpdate != null &&
                    activeChecklistLiveUpdate.isEnabled &&
                    activeChecklistLiveUpdate.itemId == null &&
                    activeChecklistLiveUpdate.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
                val liveSessionActions = remember(
                    isChecklistAlwaysOnEnabled,
                    checklistLiveIconEmoji,
                    onStartManualLiveSession,
                    onStopLiveSession,
                    onToggleChecklistAlwaysOnLiveUpdate,
                    onSelectChecklistLiveIconEmoji,
                    onLiveUpdatePermissionDenied,
                ) {
                    ChecklistLiveSessionActions(
                        isAlwaysOnEnabled = isChecklistAlwaysOnEnabled,
                        liveIconEmoji = checklistLiveIconEmoji,
                        onStartManualLiveSession = onStartManualLiveSession,
                        onStopLiveSession = onStopLiveSession,
                        onToggleAlwaysOn = onToggleChecklistAlwaysOnLiveUpdate,
                        onSelectLiveIconEmoji = onSelectChecklistLiveIconEmoji,
                        onNotificationPermissionDenied = onLiveUpdatePermissionDenied,
                    )
                }
                InfoCardSettingsPanelContent(
                    checklistId = checklistId,
                    initialCardIndex = clampSettingsCardIndex(holdExpandState.lastSettingsCardIndex),
                    onActiveCardIndexChanged = { idx ->
                        holdExpandState.lastSettingsCardIndex = clampSettingsCardIndex(idx)
                    },
                    checklistTagPool = checklistTagPool,
                    onCreateTagInPool = onCreateTagInPool,
                    onUpdateTagInPool = onUpdateTagInPool,
                    onDeleteTagFromPool = onDeleteTagFromPool,
                    totalItemCount = totalCount,
                    archivedCount = archivedCount,
                    archivedItems = archivedItems,
                    onUnarchiveItem = onUnarchiveItem,
                    onDeleteArchivedItemForever = onDeleteArchivedItemForever,
                    onImportFromClipboard = {
                        onImportFromClipboard {
                            closeSettingsPanel()
                        }
                    },
                    onExportTextToClipboard = onExportTextToClipboard,
                    onExportJsonToClipboard = onExportJsonToClipboard,
                    onExportJsonToFile = onExportJsonToFile,
                    displayConfig = displayConfig,
                    onUpdateDisplayConfig = onUpdateDisplayConfig,
                    onResetDisplayConfig = onResetDisplayConfig,
                    onSettingsTextInputFocusChanged = onSettingsTextInputFocusChanged,
                    activeLiveSession = activeLiveSession,
                    liveSessionActions = liveSessionActions,
                    headerRevealProvider = { smoothstep(0.22f, 0.72f, holdExpandState.transitionProgressAnim.value) },
                    activeCardRevealProvider = { smoothstep(0.24f, 0.82f, holdExpandState.transitionProgressAnim.value) },
                    neighborCardsRevealProvider = { smoothstep(0.46f, 1.00f, holdExpandState.transitionProgressAnim.value) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        // ADR-007：鎖定於 2x + 16dp 目標高度，避免展開彈簧或高度變化期間反覆重測內部輪播造成卡頓
                        .layout { measurable, constraints ->
                            val fixedHeight = (
                                holdExpandState.baseCardHeightPxHolder[0].coerceAtLeast(minNaturalCardHeightPx) * 2 +
                                    extraExpandedHeightPx
                                ).coerceAtLeast(1)
                            val placeable = measurable.measure(
                                constraints.copy(minHeight = fixedHeight, maxHeight = fixedHeight)
                            )
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                )
            }

            // UI-14 右上角單一變形膠囊按鈕（88dp×40dp ⇄ 30dp×30dp）
            MorphingResetCloseButton(
                hasCheckedItems = totalCount > uncheckedCount,
                isCloseRole = holdExpandState.isSettingsInteractionOpen,
                transitionProgressProvider = transitionProgressProvider,
                onPressChanged = { pressed ->
                    if (!holdExpandState.isSettingsPanelActive) {
                        holdExpandState.isChildActionButtonPressed = pressed
                    }
                },
                onReset = onReset,
                onClose = closeSettingsPanel,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 18.dp)
            )
        }
    }
}
