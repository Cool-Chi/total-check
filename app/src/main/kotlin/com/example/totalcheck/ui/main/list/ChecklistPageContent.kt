package com.example.totalcheck.ui.main.list

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.ChecklistFilterState
import com.example.totalcheck.ui.main.FloatValueHolder
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.TotalCheckFeedbackCoordinator
import com.example.totalcheck.ui.main.infocard.CapsuleProgressModule
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChecklistPageContent(
    checklist: ChecklistEntity,
    stableItems: ImmutableList<CheckItemEntity>,
    stableArchivedItems: ImmutableList<CheckItemEntity>,
    archivedItemsCount: Int,
    checklistReminder: ReminderEntity?,
    checklistLiveUpdate: ReminderEntity? = null,
    checklistLiveIconEmoji: String? = null,
    hasAnyActiveItemReminder: Boolean,
    stableItemRemindersById: ImmutableMap<Long, ReminderEntity>,
    stableItemAutoRestoresById: ImmutableMap<Long, ReminderEntity>,
    stableItemLiveUpdatesById: ImmutableMap<Long, ReminderEntity> = ImmutableMap(emptyMap()),
    canDeleteChecklist: Boolean,
    filterState: ChecklistFilterState,
    stableGlobalTagPool: ImmutableList<TagDefinition>,
    stableChecklistTagPool: ImmutableList<TagDefinition>,
    displayConfig: ChecklistDisplayConfig,
    activeLiveSession: ActiveLiveSessionRecord? = null,
    editingItemId: Long?,
    isActivePageProvider: () -> Boolean,
    isTopInsetFrozenProvider: () -> Boolean,
    isReducedMotion: Boolean,
    viewModelHolder: ChecklistPageViewModelHolder,
    feedbackCoordinator: TotalCheckFeedbackCoordinator,
    progressCollapseFractionProvider: () -> Float,
    observedImeHeightPxProvider: () -> Float,
    bottomOverlayInsetPxProvider: () -> Float,
    baseBottomOverlayInsetPxProvider: () -> Float,
    reminderButtonFocusRequester: FocusRequester,
    renameButtonFocusRequester: FocusRequester,
    deleteButtonFocusRequester: FocusRequester,
    onStartEdit: (Long, String) -> Unit,
    onEditDraftChanged: (Long, String) -> Unit,
    onConfirmEdit: (Long, String) -> Unit,
    onCommitActiveInlineEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onFinishEditForArchive: () -> Unit,
    onClearEditingIfMatches: (Long) -> Unit,
    onOpenModal: (ChecklistModalContent, FocusRequester?) -> Unit,
    onReminderLongPress: (Long, Long?, Boolean) -> Unit,
    onSettingsPanelOpenChanged: (Boolean) -> Unit,
    onSettingsTextInputFocusChanged: (Boolean) -> Unit,
    onExportChecklistJsonFile: (Long) -> Unit
) {
    val items = stableItems.items
    val stableMergedAvailableTags = remember(stableGlobalTagPool, stableChecklistTagPool) {
        ImmutableList(stableGlobalTagPool.items + stableChecklistTagPool.items)
    }
    val showUncheckedOnly = filterState.showUncheckedOnly
    val itemRemindersById = stableItemRemindersById.map
    val itemAutoRestoresById = stableItemAutoRestoresById.map
    val itemLiveUpdatesById = stableItemLiveUpdatesById.map
    val viewModel = viewModelHolder.viewModel
    val tactileHaptics = rememberTactileHaptics()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val currentChecklistState = rememberUpdatedState(checklist)
    val currentChecklistReminderState = rememberUpdatedState(checklistReminder)
    val currentChecklistLiveIconEmojiState = rememberUpdatedState(checklistLiveIconEmoji)
    val currentFilterState = rememberUpdatedState(filterState)
    val currentItemsState = rememberUpdatedState(items)
    val currentItemRemindersByIdState = rememberUpdatedState(itemRemindersById)
    val currentItemAutoRestoresByIdState = rememberUpdatedState(itemAutoRestoresById)
    val currentItemLiveUpdatesByIdState = rememberUpdatedState(itemLiveUpdatesById)
    val currentShowUncheckedOnlyState = rememberUpdatedState(showUncheckedOnly)
    val isReducedMotionState = rememberUpdatedState(isReducedMotion)
    val currentEditingItemIdState = rememberUpdatedState(editingItemId)
    val currentIsActivePageProvider by rememberUpdatedState(isActivePageProvider)
    val currentOnCommitActiveInlineEdit by rememberUpdatedState(onCommitActiveInlineEdit)
    val currentOnCancelEdit by rememberUpdatedState(onCancelEdit)
    val currentOnOpenModal by rememberUpdatedState(onOpenModal)
    val currentOnReminderLongPress by rememberUpdatedState(onReminderLongPress)
    val currentOnExportChecklistJsonFile by rememberUpdatedState(onExportChecklistJsonFile)

    val pageCollapseProvider: () -> Float = remember(
        checklist.id,
        progressCollapseFractionProvider
    ) {
        {
            if (currentIsActivePageProvider()) progressCollapseFractionProvider() else 0f
        }
    }
    val pageBottomOverlayInsetPxProvider: () -> Float = remember(
        checklist.id,
        bottomOverlayInsetPxProvider,
        baseBottomOverlayInsetPxProvider
    ) {
        {
            if (currentIsActivePageProvider()) {
                bottomOverlayInsetPxProvider()
            } else {
                baseBottomOverlayInsetPxProvider()
            }
        }
    }

    val stackedListState = remember(checklist.id) { StackedCardListState() }
    val totalCount = items.size
    val uncheckedCount by remember(checklist.id) {
        derivedStateOf { currentItemsState.value.count { !it.isChecked } }
    }
    val currentUncheckedCountState = rememberUpdatedState(uncheckedCount)
    val targetProgress = if (totalCount == 0) 0f else (totalCount - uncheckedCount).toFloat() / totalCount
    val progressAnimatable = remember(checklist.id) { Animatable(targetProgress) }
    val progressProvider = remember(progressAnimatable) { { progressAnimatable.value } }
    var resetWave by remember(checklist.id) { mutableStateOf(ResetWaveState()) }

    // 嚴禁於 Composition 階段讀取 progressAnimatable.value，避免進度條回彈期間觸發整頁逐幀重組
    LaunchedEffect(checklist.id, targetProgress, isReducedMotion) {
        val needsProgressAnim = abs(progressAnimatable.targetValue - targetProgress) > 0.0001f ||
            abs(progressAnimatable.value - targetProgress) > 0.0005f
        if (!needsProgressAnim) return@LaunchedEffect
        if (isReducedMotion) {
            progressAnimatable.snapTo(targetProgress)
        } else if (targetProgress > progressAnimatable.value) {
            progressAnimatable.animateTo(
                targetValue = targetProgress,
                initialVelocity = 1.6f,
                animationSpec = spring(
                    dampingRatio = 0.38f,
                    stiffness = 240f,
                    visibilityThreshold = 0.0005f
                )
            )
        } else {
            progressAnimatable.animateTo(
                targetValue = targetProgress,
                animationSpec = spring(
                    dampingRatio = 0.45f,
                    stiffness = 260f,
                    visibilityThreshold = 0.0005f
                )
            )
        }
    }

    var stagingCheckedItemIds by remember(checklist.id) { mutableStateOf<Set<Long>>(emptySet()) }
    val stagingJobs = remember(checklist.id) { HashMap<Long, Job>() }
    DisposableEffect(checklist.id) {
        onDispose {
            stagingJobs.values.forEach { it.cancel() }
            stagingJobs.clear()
        }
    }
    if ((!showUncheckedOnly || isReducedMotion) && (stagingCheckedItemIds.isNotEmpty() || stagingJobs.isNotEmpty())) {
        LaunchedEffect(showUncheckedOnly, isReducedMotion) {
            stagingJobs.values.forEach { it.cancel() }
            stagingJobs.clear()
            stagingCheckedItemIds = emptySet()
        }
    }

    val visibleItems = remember(items, filterState, checklist.id, stagingCheckedItemIds) {
        if (!filterState.isActiveForChecklist(checklist.id)) {
            items
        } else {
            items.filter { filterState.matches(it, stagingCheckedItemIds) }
        }
    }
    val currentVisibleItemsState = rememberUpdatedState(visibleItems)

    val currentFirstItemId = visibleItems.firstOrNull()?.id
    val visibleTopTracker = remember(checklist.id) {
        VisibleListTopTracker(size = visibleItems.size, firstId = currentFirstItemId)
    }
    if (visibleItems.size != visibleTopTracker.size || currentFirstItemId != visibleTopTracker.firstId) {
        LaunchedEffect(visibleItems.size, currentFirstItemId) {
            if (visibleItems.size > visibleTopTracker.size && currentFirstItemId != visibleTopTracker.firstId) {
                stackedListState.scrollToTop(animated = !isReducedMotion)
            }
            visibleTopTracker.size = visibleItems.size
            visibleTopTracker.firstId = currentFirstItemId
        }
    }

    val progressCardHeightState = remember(checklist.id) {
        mutableFloatStateOf(with(density) { 142.dp.toPx() })
    }
    val topOverlayInsetPxProvider: () -> Float = remember(
        checklist.id,
        progressCardHeightState,
        pageCollapseProvider
    ) {
        {
            progressCardHeightState.floatValue * (1f - pageCollapseProvider())
        }
    }
    val preEditScrollOffsetHolder = remember(checklist.id) { FloatValueHolder(-1f) }
    val consecutiveDeleteTracker = remember(checklist.id) { ConsecutiveDeleteTracker() }
    val holdDeleteFillDurationMsProvider = remember(consecutiveDeleteTracker) {
        { consecutiveDeleteTracker.currentFillDurationMs() }
    }

    InlineEditCenteringEffect(
        checklistId = checklist.id,
        editingItemId = editingItemId,
        isReducedMotion = isReducedMotion,
        visibleItems = visibleItems,
        stackedListState = stackedListState,
        progressCardHeightState = progressCardHeightState,
        preEditScrollOffsetHolder = preEditScrollOffsetHolder,
        isTopInsetFrozenProvider = isTopInsetFrozenProvider,
        observedImeHeightPxProvider = observedImeHeightPxProvider,
        topOverlayInsetPxProvider = topOverlayInsetPxProvider,
        baseBottomOverlayInsetPxProvider = baseBottomOverlayInsetPxProvider
    )

    val dragController = rememberItemDragReorderController(
        checklistId = checklist.id,
        visibleItems = visibleItems,
        stackedListState = stackedListState,
        topOverlayInsetPxProvider = topOverlayInsetPxProvider,
        bottomOverlayInsetPxProvider = pageBottomOverlayInsetPxProvider,
        isReducedMotionState = isReducedMotionState,
        tactileHaptics = tactileHaptics
    )

    val displayedItems = remember(
        visibleItems,
        dragController.draggedItemId,
        dragController.workingItems,
        dragController.committedOrderIds
    ) {
        dragController.resolveDisplayedItems(visibleItems)
    }

    val pinnedExpandedKeyProvider = remember(currentEditingItemIdState) {
        { currentEditingItemIdState.value }
    }
    val attractionWeightProvider = remember(dragController) {
        { dragController.magneticAttractor.weightState.floatValue }
    }

    val infoCardCallbacks = rememberChecklistPageInfoCardCallbacks(
        checklistId = checklist.id,
        viewModel = viewModel,
        feedbackCoordinator = feedbackCoordinator,
        tactileHaptics = tactileHaptics,
        stagingJobs = stagingJobs,
        currentChecklistState = currentChecklistState,
        currentChecklistReminderState = currentChecklistReminderState,
        currentChecklistLiveIconEmojiState = currentChecklistLiveIconEmojiState,
        currentFilterState = currentFilterState,
        currentItemsState = currentItemsState,
        isReducedMotionState = isReducedMotionState,
        reminderButtonFocusRequester = reminderButtonFocusRequester,
        renameButtonFocusRequester = renameButtonFocusRequester,
        deleteButtonFocusRequester = deleteButtonFocusRequester,
        onCancelEditProvider = { currentOnCancelEdit() },
        onClearStagingCheckedIds = { stagingCheckedItemIds = emptySet() },
        onTriggerResetWave = { delays, triggeredAt ->
            resetWave = ResetWaveState(
                waveKey = resetWave.waveKey + 1,
                delaysByItemId = delays,
                triggeredAtUptimeMs = triggeredAt
            )
        },
        onOpenModalProvider = { modal, focus -> currentOnOpenModal(modal, focus) },
        onReminderLongPressProvider = { cid, iid, hasActive ->
            currentOnReminderLongPress(cid, iid, hasActive)
        },
        onExportChecklistJsonFileProvider = { cid -> currentOnExportChecklistJsonFile(cid) }
    )

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        content = {
            CapsuleProgressModule(
                checklistId = checklist.id,
                uncheckedCount = uncheckedCount,
                totalCount = totalCount,
                progressProvider = progressProvider,
                filterState = filterState,
                globalTagPool = stableGlobalTagPool,
                checklistTagPool = stableChecklistTagPool,
                displayConfig = displayConfig,
                onUpdateDisplayConfig = infoCardCallbacks.onUpdateDisplayConfig,
                onResetDisplayConfig = infoCardCallbacks.onResetDisplayConfig,
                onToggleFilter = infoCardCallbacks.onToggleFilter,
                onLongClickFilter = infoCardCallbacks.onLongClickFilter,
                onReset = infoCardCallbacks.onResetChecklist,
                canDeleteChecklist = canDeleteChecklist,
                archivedCount = archivedItemsCount,
                archivedItems = stableArchivedItems,
                onUnarchiveItem = infoCardCallbacks.onUnarchiveItem,
                onDeleteArchivedItemForever = infoCardCallbacks.onDeleteArchivedItemForever,
                onCreateTagInPool = infoCardCallbacks.onCreateTagInPool,
                onUpdateTagInPool = infoCardCallbacks.onUpdateTagInPool,
                onDeleteTagFromPool = infoCardCallbacks.onDeleteTagFromPool,
                onImportFromClipboard = infoCardCallbacks.onImportFromClipboard,
                onExportTextToClipboard = infoCardCallbacks.onExportTextToClipboard,
                onExportJsonToClipboard = infoCardCallbacks.onExportJsonToClipboard,
                onExportJsonToFile = infoCardCallbacks.onExportJsonToFile,
                activeChecklistReminder = checklistReminder,
                activeChecklistLiveUpdate = checklistLiveUpdate,
                checklistLiveIconEmoji = checklistLiveIconEmoji,
                hasAnyActiveItemReminder = hasAnyActiveItemReminder,
                onOpenChecklistReminder = infoCardCallbacks.onOpenChecklistReminder,
                onQuickChecklistReminder15m = infoCardCallbacks.onQuickChecklistReminder15m,
                onRenameChecklist = infoCardCallbacks.onRenameChecklist,
                onLongClickRenameChecklist = infoCardCallbacks.onLongClickRenameChecklist,
                onDeleteChecklist = infoCardCallbacks.onDeleteChecklist,
                onSettingsPanelOpenChanged = onSettingsPanelOpenChanged,
                onSettingsTextInputFocusChanged = onSettingsTextInputFocusChanged,
                activeLiveSession = activeLiveSession,
                onStartManualLiveSession = infoCardCallbacks.onStartManualLiveSession,
                onStopLiveSession = infoCardCallbacks.onStopLiveSession,
                onToggleChecklistAlwaysOnLiveUpdate = infoCardCallbacks.onToggleChecklistAlwaysOnLiveUpdate,
                onOpenChecklistLiveEmojiPicker = infoCardCallbacks.onOpenChecklistLiveEmojiPicker,
                onLiveUpdatePermissionDenied = infoCardCallbacks.onLiveUpdatePermissionDenied,
                reminderButtonFocusRequester = reminderButtonFocusRequester,
                renameButtonFocusRequester = renameButtonFocusRequester,
                deleteButtonFocusRequester = deleteButtonFocusRequester,
                modifier = Modifier
                    .zIndex(20f)
                    .graphicsLayer {
                        val collapse = pageCollapseProvider()
                        val h = size.height
                        translationY = if (collapse >= 0.99f) {
                            -h - 200f
                        } else {
                            -h * collapse
                        }
                        alpha = (1f - collapse * 1.4f).coerceIn(0f, 1f)
                    }
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        dragController.containerWidthPx = size.width.toFloat()
                        dragController.containerHeightPx = size.height.toFloat()
                    }
                    .inlineEditOutsideTapCommit(
                        checklistId = checklist.id,
                        density = density,
                        stackedListState = stackedListState,
                        containerWidthPxProvider = { dragController.containerWidthPx },
                        editingItemIdState = currentEditingItemIdState,
                        onCommitActiveInlineEditProvider = { currentOnCommitActiveInlineEdit() }
                    )
                    .itemDragReorderGesture(
                        checklistId = checklist.id,
                        density = density,
                        scope = scope,
                        controller = dragController,
                        stackedListState = stackedListState,
                        tactileHaptics = tactileHaptics,
                        visibleItemsState = currentVisibleItemsState,
                        showUncheckedOnlyState = currentShowUncheckedOnlyState,
                        isReducedMotionState = isReducedMotionState,
                        editingItemIdState = currentEditingItemIdState,
                        topOverlayInsetPxProvider = topOverlayInsetPxProvider,
                        bottomOverlayInsetPxProvider = pageBottomOverlayInsetPxProvider,
                        onCancelEdit = onCancelEdit,
                        onCommitReorder = { finalOrderIds, uncheckedOnly ->
                            viewModel.reorderChecklistItems(
                                checklistId = checklist.id,
                                reorderedVisibleIds = finalOrderIds,
                                showUncheckedOnly = uncheckedOnly
                            )
                        },
                        onCommitMoveToBottom = { activeId, uncheckedOnly ->
                            viewModel.moveItemToBottom(
                                checklistId = checklist.id,
                                itemId = activeId,
                                showUncheckedOnly = uncheckedOnly
                            )
                        }
                    )
            ) {
                BidirectionalStackedCardList(
                    items = displayedItems,
                    key = { it.id },
                    state = stackedListState,
                    topInsetPxProvider = topOverlayInsetPxProvider,
                    bottomInsetPxProvider = pageBottomOverlayInsetPxProvider,
                    pinnedExpandedKeyProvider = pinnedExpandedKeyProvider,
                    scrollEnabled = editingItemId == null,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalSpacing = 10.dp,
                    peekStep = 8.dp,
                    modifier = Modifier.fillMaxSize()
                ) { index, item, slotState ->
                    if (dragController.draggedItemId == item.id) {
                        val slotHeightDp = with(density) { dragController.draggedItemHeightPx.toDp() }
                            .coerceAtLeast(52.dp)
                        DashedCapsuleEmptySlot(
                            heightDp = slotHeightDp,
                            attractionWeightProvider = attractionWeightProvider
                        )
                    } else {
                        ChecklistPageItemSlot(
                            item = item,
                            index = index,
                            displayedItemsLastIndex = displayedItems.lastIndex,
                            checklistId = checklist.id,
                            currentChecklistState = currentChecklistState,
                            currentItemsState = currentItemsState,
                            currentUncheckedCountState = currentUncheckedCountState,
                            currentItemRemindersByIdState = currentItemRemindersByIdState,
                            currentItemAutoRestoresByIdState = currentItemAutoRestoresByIdState,
                            currentItemLiveUpdatesByIdState = currentItemLiveUpdatesByIdState,
                            currentShowUncheckedOnlyState = currentShowUncheckedOnlyState,
                            isReducedMotionState = isReducedMotionState,
                            editingItemId = editingItemId,
                            displayConfig = displayConfig,
                            stableMergedAvailableTags = stableMergedAvailableTags,
                            slotState = slotState,
                            stackedListState = stackedListState,
                            dragController = dragController,
                            resetWave = resetWave,
                            viewModel = viewModel,
                            feedbackCoordinator = feedbackCoordinator,
                            tactileHaptics = tactileHaptics,
                            scope = scope,
                            consecutiveDeleteTracker = consecutiveDeleteTracker,
                            preEditScrollOffsetHolder = preEditScrollOffsetHolder,
                            holdDeleteFillDurationMsProvider = holdDeleteFillDurationMsProvider,
                            onStageCheckedItem = { id ->
                                stagingJobs[id]?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds + id
                                stagingJobs[id] = scope.launch {
                                    delay(220L)
                                    stagingCheckedItemIds = stagingCheckedItemIds - id
                                    stagingJobs.remove(id)
                                }
                            },
                            onClearStagedItem = { id ->
                                stagingJobs.remove(id)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - id
                            },
                            onStartEdit = onStartEdit,
                            onEditDraftChanged = onEditDraftChanged,
                            onConfirmEdit = onConfirmEdit,
                            onCancelEdit = onCancelEdit,
                            onFinishEditForArchive = onFinishEditForArchive,
                            onClearEditingIfMatches = onClearEditingIfMatches,
                            onOpenModal = onOpenModal,
                            onReminderLongPress = onReminderLongPress,
                        )
                    }
                }

                FloatingDraggedItemOverlay(
                    controller = dragController,
                    itemRemindersById = stableItemRemindersById,
                    itemAutoRestoresById = stableItemAutoRestoresById,
                    itemLiveUpdatesById = stableItemLiveUpdatesById,
                    displayConfig = displayConfig,
                    mergedAvailableTags = stableMergedAvailableTags
                )
            }
        }
    ) { pageMeasurables, pageConstraints ->
        val progressPlaceable = pageMeasurables[0].measure(
            pageConstraints.copy(minHeight = 0)
        )
        val measuredProgressHeight = progressPlaceable.height.toFloat()
        if (abs(progressCardHeightState.floatValue - measuredProgressHeight) > 0.25f) {
            progressCardHeightState.floatValue = measuredProgressHeight
        }
        val listBoxPlaceable = pageMeasurables[1].measure(pageConstraints)

        layout(pageConstraints.maxWidth, pageConstraints.maxHeight) {
            listBoxPlaceable.placeRelative(0, 0)
            progressPlaceable.placeRelative(0, 0)
        }
    }
}
