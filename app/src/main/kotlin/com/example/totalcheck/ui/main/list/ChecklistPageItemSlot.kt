package com.example.totalcheck.ui.main.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.FloatValueHolder
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.TotalCheckFeedbackCoordinator
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.tactile.TactileHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun ChecklistPageItemSlot(
    item: CheckItemEntity,
    index: Int,
    displayedItemsLastIndex: Int,
    checklistId: Long,
    currentChecklistState: State<ChecklistEntity>,
    currentItemsState: State<List<CheckItemEntity>>,
    currentUncheckedCountState: State<Int>,
    currentItemRemindersByIdState: State<Map<Long, ReminderEntity>>,
    currentItemAutoRestoresByIdState: State<Map<Long, ReminderEntity>>,
    currentItemLiveUpdatesByIdState: State<Map<Long, ReminderEntity>>,
    currentShowUncheckedOnlyState: State<Boolean>,
    isReducedMotionState: State<Boolean>,
    editingItemId: Long?,
    displayConfig: ChecklistDisplayConfig,
    stableMergedAvailableTags: ImmutableList<TagDefinition>,
    slotState: StackedCardSlotState,
    stackedListState: StackedCardListState,
    dragController: ItemDragReorderController,
    resetWave: ResetWaveState,
    viewModel: MainViewModel,
    feedbackCoordinator: TotalCheckFeedbackCoordinator,
    tactileHaptics: TactileHaptics,
    scope: CoroutineScope,
    consecutiveDeleteTracker: ConsecutiveDeleteTracker,
    preEditScrollOffsetHolder: FloatValueHolder,
    holdDeleteFillDurationMsProvider: () -> Int,
    onStageCheckedItem: (Long) -> Unit,
    onClearStagedItem: (Long) -> Unit,
    onStartEdit: (Long, String) -> Unit,
    onEditDraftChanged: (Long, String) -> Unit,
    onConfirmEdit: (Long, String) -> Unit,
    onCancelEdit: () -> Unit,
    onFinishEditForArchive: () -> Unit,
    onClearEditingIfMatches: (Long) -> Unit,
    onOpenModal: (ChecklistModalContent, FocusRequester?) -> Unit,
    onReminderLongPress: (Long, Long?, Boolean) -> Unit,
) {
    val itemId = item.id
    val currentItemState = rememberUpdatedState(item)
    val itemReminder = currentItemRemindersByIdState.value[itemId]
    val itemAutoRestore = currentItemAutoRestoresByIdState.value[itemId]
    val itemLiveUpdate = currentItemLiveUpdatesByIdState.value[itemId]
    val currentOnStartEdit by rememberUpdatedState(onStartEdit)
    val currentOnEditDraftChanged by rememberUpdatedState(onEditDraftChanged)
    val currentOnConfirmEdit by rememberUpdatedState(onConfirmEdit)
    val currentOnFinishEditForArchive by rememberUpdatedState(onFinishEditForArchive)
    val currentOnClearEditingIfMatches by rememberUpdatedState(onClearEditingIfMatches)
    val currentOnOpenModal by rememberUpdatedState(onOpenModal)
    val currentOnReminderLongPress by rememberUpdatedState(onReminderLongPress)
    val currentOnStageCheckedItem by rememberUpdatedState(onStageCheckedItem)
    val currentOnClearStagedItem by rememberUpdatedState(onClearStagedItem)

    // 穩定化單項回呼：透過 itemId + rememberUpdatedState 解耦整份 items 清單捕獲，避免單項異動連帶重建所有卡片 Lambda
    val onToggleItem = remember(itemId, checklistId, stackedListState, viewModel, tactileHaptics) {
        {
            val latestItem = currentItemState.value
            val wasChecked = latestItem.isChecked
            val completesChecklist = !wasChecked &&
                currentItemsState.value.isNotEmpty() &&
                currentUncheckedCountState.value == 1
            if (currentShowUncheckedOnlyState.value && !isReducedMotionState.value) {
                if (!wasChecked) {
                    currentOnStageCheckedItem(itemId)
                } else {
                    currentOnClearStagedItem(itemId)
                }
            }
            viewModel.toggleItemChecked(latestItem)
            if (completesChecklist) {
                tactileHaptics.performAllCompleted()
            } else {
                tactileHaptics.performUiToggle()
            }
            stackedListState.triggerNeighborRipple(
                sourceKey = itemId,
                intensity = 1f,
                isReducedMotion = isReducedMotionState.value
            )
        }
    }
    val editFocusProgressProvider = remember(itemId, stackedListState) {
        {
            if (stackedListState.editFocusKey == itemId) {
                stackedListState.editFocusProgressState.floatValue
            } else {
                0f
            }
        }
    }
    val onOpenItemReminder = remember(itemId, checklistId) {
        {
            currentOnOpenModal(
                ChecklistModalContent.ConfigureReminder(
                    checklist = currentChecklistState.value,
                    item = currentItemState.value,
                    existingReminder = currentItemRemindersByIdState.value[itemId],
                    existingAutoRestore = currentItemAutoRestoresByIdState.value[itemId],
                    existingLiveUpdate = currentItemLiveUpdatesByIdState.value[itemId],
                ),
                null
            )
        }
    }
    val onQuickItemReminder15m = remember(itemId, checklistId) {
        {
            currentOnReminderLongPress(
                checklistId,
                itemId,
                currentItemRemindersByIdState.value[itemId]?.isEnabled == true
            )
        }
    }
    val stackDepthProvider = remember(slotState) { { slotState.depthState.floatValue } }
    val isCompressedProvider = remember(slotState) { { slotState.isCompressed } }
    val onCompressedClick = remember(itemId, stackedListState, scope, tactileHaptics) {
        {
            val resolvedIndex = stackedListState.keyIndexOf(itemId)
            if (resolvedIndex >= 0) {
                tactileHaptics.performUiClick()
                scope.launch {
                    stackedListState.scrollToExpandItem(
                        index = resolvedIndex,
                        animated = !isReducedMotionState.value
                    )
                }
            }
        }
    }
    val onStartEditItem = remember(itemId) {
        { currentOnStartEdit(itemId, currentItemState.value.label) }
    }
    val onEditTagsItem = remember(itemId, checklistId) {
        {
            currentOnOpenModal(
                ChecklistModalContent.ItemTagPicker(
                    item = currentItemState.value,
                    checklistId = checklistId
                ),
                null
            )
        }
    }
    val onLongClickItemTags = remember(itemId, checklistId, viewModel, feedbackCoordinator) {
        {
            viewModel.quickToggleLastAddedTag(
                checklistId = checklistId,
                item = currentItemState.value
            ) { result ->
                feedbackCoordinator.showQuickTagToggleResult(result)
            }
        }
    }
    val onEditDraftChangedItem = remember(itemId) {
        { draft: String -> currentOnEditDraftChanged(itemId, draft) }
    }
    val onConfirmEditItem = remember(itemId) {
        { newLabel: String -> currentOnConfirmEdit(itemId, newLabel) }
    }
    val onArchiveItem = remember(itemId, stackedListState, viewModel, feedbackCoordinator) {
        {
            val latestItem = currentItemState.value
            currentOnClearStagedItem(itemId)
            preEditScrollOffsetHolder.value = -1f
            stackedListState.handoffPinnedAnchorBeforeRemoval(itemId)
            currentOnFinishEditForArchive()
            viewModel.archiveItem(latestItem) { archivedItem ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_archived_item,
                    archivedItem.label
                ) {
                    viewModel.unarchiveItem(archivedItem)
                }
            }
        }
    }
    val onMigrateItem = remember(itemId, checklistId) {
        { draftLabel: String ->
            currentOnClearStagedItem(itemId)
            preEditScrollOffsetHolder.value = -1f
            currentOnFinishEditForArchive()
            currentOnOpenModal(
                ChecklistModalContent.MigrateItem(
                    item = currentItemState.value,
                    pendingLabel = draftLabel,
                    sourceChecklistId = checklistId
                ),
                null
            )
        }
    }
    val onDeleteItem = remember(itemId, viewModel, feedbackCoordinator, consecutiveDeleteTracker) {
        {
            val latestItem = currentItemState.value
            consecutiveDeleteTracker.recordDeleteCompleted()
            currentOnClearStagedItem(itemId)
            currentOnClearEditingIfMatches(itemId)
            viewModel.deleteItem(latestItem) { deletedItem ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_deleted_item,
                    deletedItem.label
                ) {
                    consecutiveDeleteTracker.reset()
                    viewModel.restoreItem(deletedItem)
                }
            }
        }
    }
    val onMoveUpItem = remember(itemId, slotState, checklistId, viewModel, tactileHaptics) {
        {
            if (!slotState.isCompressed) {
                tactileHaptics.performDragReorderSwap()
                viewModel.moveItemByStep(
                    checklistId = checklistId,
                    itemId = itemId,
                    delta = -1,
                    showUncheckedOnly = currentShowUncheckedOnlyState.value
                )
            }
        }
    }
    val onMoveDownItem = remember(itemId, slotState, checklistId, viewModel, tactileHaptics) {
        {
            if (!slotState.isCompressed) {
                tactileHaptics.performDragReorderSwap()
                viewModel.moveItemByStep(
                    checklistId = checklistId,
                    itemId = itemId,
                    delta = 1,
                    showUncheckedOnly = currentShowUncheckedOnlyState.value
                )
            }
        }
    }

    CapsuleCheckItemRow(
        item = item,
        onToggle = onToggleItem,
        isEditing = editingItemId == itemId,
        isDimmedByOtherEdit = editingItemId != null && editingItemId != itemId,
        editFocusProgressProvider = editFocusProgressProvider,
        activeItemAutoRestore = itemAutoRestore,
        displayConfig = displayConfig,
        tagPool = stableMergedAvailableTags,
        activeItemReminder = itemReminder,
        activeItemLiveUpdate = itemLiveUpdate,
        onOpenItemReminder = onOpenItemReminder,
        onQuickItemReminder15m = onQuickItemReminder15m,
        holdDeleteFillDurationMsProvider = holdDeleteFillDurationMsProvider,
        stackDepthProvider = stackDepthProvider,
        isCompressedProvider = isCompressedProvider,
        onCompressedClick = onCompressedClick,
        resetWaveKey = resetWave.waveKey,
        resetDelayMs = resetWave.delaysByItemId[itemId],
        resetTriggeredAtMillis = resetWave.triggeredAtUptimeMs,
        onStartEdit = onStartEditItem,
        onEditTags = onEditTagsItem,
        onLongClickItemTags = onLongClickItemTags,
        onEditDraftChanged = onEditDraftChangedItem,
        onConfirmEdit = onConfirmEditItem,
        onCancelEdit = onCancelEdit,
        onArchive = onArchiveItem,
        onMigrate = onMigrateItem,
        onDelete = onDeleteItem,
        canMoveUp = index > 0 && dragController.draggedItemId == null,
        canMoveDown = index < displayedItemsLastIndex && dragController.draggedItemId == null,
        onMoveUp = onMoveUpItem,
        onMoveDown = onMoveDownItem
    )
}
