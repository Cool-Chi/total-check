package com.example.totalcheck.ui.main.list

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.ChecklistFilterState
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.TotalCheckUiCoordinatorState
import com.example.totalcheck.ui.main.tabbar.DistantTabTransition
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 單一清單分頁獨立訂閱宿主：
 * 僅收集該分頁實際需要之切片，並以 derivedStateOf 隔離 editingItemId，
 * 避免某頁進入行內編輯時連帶重組 HorizontalPager 其他預載頁。
 */
internal fun selectChecklistLevelReminder(
    checklistReminders: List<ReminderEntity>,
): ReminderEntity? {
    val checklistLevelReminders = checklistReminders.filter {
        it.itemId == null && it.scheduleKind == ReminderEntity.KIND_REMINDER
    }
    return checklistLevelReminders.firstOrNull { it.isEnabled }
        ?: checklistLevelReminders.firstOrNull()
}

internal fun selectChecklistLevelLiveUpdate(
    checklistReminders: List<ReminderEntity>,
): ReminderEntity? {
    return checklistReminders.firstOrNull {
        it.itemId == null &&
            it.isEnabled &&
            it.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
    }
}

internal fun hasAnyActiveItemReminderForChecklist(
    checklistReminders: List<ReminderEntity>,
    activeItemIdSet: Set<Long>,
): Boolean = checklistReminders.any { r ->
    r.itemId != null &&
        r.isEnabled &&
        r.scheduleKind == ReminderEntity.KIND_REMINDER &&
        r.itemId in activeItemIdSet
}
@Composable
internal fun ChecklistPageSlotHost(
    checklist: ChecklistEntity,
    pageIndex: Int,
    canDeleteChecklist: Boolean,
    pagerState: PagerState,
    distantTabTransitionState: MutableState<DistantTabTransition?>,
    viewModel: MainViewModel,
    pageViewModelHolder: ChecklistPageViewModelHolder,
    coordinator: TotalCheckUiCoordinatorState,
    isReducedMotion: Boolean
) {
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val archivedItemsByChecklist by viewModel.archivedItemsByChecklist.collectAsStateWithLifecycle()
    val reminderState by viewModel.reminderState.collectAsStateWithLifecycle()
    val filterStateFlow = remember(viewModel, checklist.id) {
        viewModel.filterStatesByChecklist
            .map { states -> states[checklist.id] ?: ChecklistFilterState() }
            .distinctUntilChanged()
    }
    @SuppressLint("StateFlowValueCalledInComposition")
    val initialFilterState = remember(viewModel, checklist.id) {
        viewModel.filterStatesByChecklist.value[checklist.id] ?: ChecklistFilterState()
    }
    val filterState by filterStateFlow.collectAsStateWithLifecycle(
        initialValue = initialFilterState
    )
    val tagPool by viewModel.tagPool.collectAsStateWithLifecycle()
    val checklistTagPools by viewModel.checklistTagPools.collectAsStateWithLifecycle()
    val checklistDisplayConfigs by viewModel.checklistDisplayConfigs.collectAsStateWithLifecycle()
    val activeLiveSessionFlow = remember(viewModel, checklist.id) {
        viewModel.liveUpdateState
            .map { state -> state.activeSessionsByChecklistId[checklist.id] }
            .distinctUntilChanged()
    }
    // One-shot initial seed for per-page distinctUntilChanged() flow so updates to other pages never recompose this slot.
    @SuppressLint("StateFlowValueCalledInComposition")
    val initialActiveLiveSession = remember(viewModel, checklist.id) {
        viewModel.liveUpdateState.value.activeSessionsByChecklistId[checklist.id]
    }
    val activeLiveSession by activeLiveSessionFlow.collectAsStateWithLifecycle(
        initialValue = initialActiveLiveSession
    )
    val checklistLiveIconEmojiFlow = remember(viewModel, checklist.id) {
        viewModel.liveUpdateState
            .map { state -> state.checklistLiveIconEmojis[checklist.id] }
            .distinctUntilChanged()
    }
    @SuppressLint("StateFlowValueCalledInComposition")
    val initialChecklistLiveIconEmoji = remember(viewModel, checklist.id) {
        viewModel.liveUpdateState.value.checklistLiveIconEmojis[checklist.id]
    }
    val savedChecklistLiveIconEmoji by checklistLiveIconEmojiFlow.collectAsStateWithLifecycle(
        initialValue = initialChecklistLiveIconEmoji
    )

    val rawItems = itemsByChecklist[checklist.id].orEmpty()
    val currentRawItemsState = rememberUpdatedState(rawItems)
    val stableItems = remember(rawItems) { ImmutableList(rawItems) }

    // 僅當目前編輯項屬於本頁時才變更 pageEditingItemId，其餘預載頁維持 null 不觸發重組
    val pageEditingItemId by remember(checklist.id, coordinator) {
        derivedStateOf {
            val activeEditId = coordinator.editingItemId
            if (activeEditId != null && currentRawItemsState.value.any { it.id == activeEditId }) {
                activeEditId
            } else {
                null
            }
        }
    }

    val isActivePageProvider = remember(pageIndex, pagerState, distantTabTransitionState) {
        {
            val distant = distantTabTransitionState.value
            if (distant != null) {
                pageIndex == distant.fromPage || pageIndex == distant.toPage
            } else {
                pageIndex == pagerState.currentPage || pageIndex == pagerState.targetPage
            }
        }
    }
    val reminderBtnFocus = remember(checklist.id, coordinator) {
        coordinator.reminderFocusRequesters.getOrPut(checklist.id) { FocusRequester() }
    }
    val renameBtnFocus = remember(checklist.id, coordinator) {
        coordinator.renameFocusRequesters.getOrPut(checklist.id) { FocusRequester() }
    }
    val deleteBtnFocus = remember(checklist.id, coordinator) {
        coordinator.deleteFocusRequesters.getOrPut(checklist.id) { FocusRequester() }
    }
    val rawArchivedItems = archivedItemsByChecklist[checklist.id].orEmpty()
    val stableArchivedItems = remember(rawArchivedItems) { ImmutableList(rawArchivedItems) }
    val stableGlobalTagPool = remember(tagPool) { ImmutableList(tagPool) }
    val rawChecklistTagPool = checklistTagPools[checklist.id].orEmpty()
    val stableChecklistTagPool = remember(rawChecklistTagPool) { ImmutableList(rawChecklistTagPool) }
    val reminders = reminderState.reminders
    val checklistReminders = remember(reminders, checklist.id) {
        reminders.filter { it.checklistId == checklist.id }
    }
    val activeChecklistReminder = remember(checklistReminders) {
        selectChecklistLevelReminder(checklistReminders)
    }
    val activeChecklistLiveUpdate = remember(checklistReminders) {
        selectChecklistLevelLiveUpdate(checklistReminders)
    }
    val resolvedChecklistLiveIconEmoji = savedChecklistLiveIconEmoji
        ?: activeChecklistLiveUpdate?.liveIconEmoji
    val activeItemIdSet = remember(rawItems) {
        rawItems.asSequence().map { it.id }.toHashSet()
    }
    val hasAnyActiveItemReminder = remember(checklistReminders, activeItemIdSet) {
        hasAnyActiveItemReminderForChecklist(checklistReminders, activeItemIdSet)
    }
    val itemRemindersById = remember(checklistReminders) {
        ImmutableMap(
            checklistReminders.mapNotNull { r ->
                if (r.scheduleKind == ReminderEntity.KIND_REMINDER) {
                    r.itemId?.let { id -> id to r }
                } else {
                    null
                }
            }.toMap()
        )
    }
    val itemAutoRestoresById = remember(checklistReminders) {
        ImmutableMap(
            checklistReminders.mapNotNull { r ->
                if (r.scheduleKind == ReminderEntity.KIND_AUTO_RESTORE) {
                    r.itemId?.let { id -> id to r }
                } else {
                    null
                }
            }.toMap()
        )
    }
    val itemLiveUpdatesById = remember(checklistReminders) {
        ImmutableMap(
            checklistReminders.mapNotNull { r ->
                if (r.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE) {
                    r.itemId?.let { id -> id to r }
                } else {
                    null
                }
            }.toMap()
        )
    }
    val onSettingsPanelOpenChangedPage = remember(checklist.id, coordinator) {
        { open: Boolean ->
            coordinator.onChecklistSettingsPanelOpenChanged(checklist.id, open)
        }
    }
    val isPageTopInsetFrozenProvider = remember(checklist.id, coordinator) {
        {
            coordinator.isTabInlineRenameActiveState.value ||
                checklist.id in coordinator.openSettingsChecklistIdsState.value
        }
    }
    val checklistDisplayConfig = checklistDisplayConfigs[checklist.id] ?: ChecklistDisplayConfig()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val distant = distantTabTransitionState.value
                if (distant != null && distant.isPreparing.value) {
                    alpha = 0f
                }
            }
    ) {
        ChecklistPageContent(
            checklist = checklist,
            stableItems = stableItems,
            stableArchivedItems = stableArchivedItems,
            archivedItemsCount = rawArchivedItems.size,
            checklistReminder = activeChecklistReminder,
            checklistLiveUpdate = activeChecklistLiveUpdate,
            checklistLiveIconEmoji = resolvedChecklistLiveIconEmoji,
            hasAnyActiveItemReminder = hasAnyActiveItemReminder,
            stableItemRemindersById = itemRemindersById,
            stableItemAutoRestoresById = itemAutoRestoresById,
            stableItemLiveUpdatesById = itemLiveUpdatesById,
            canDeleteChecklist = canDeleteChecklist,
            filterState = filterState,
            stableGlobalTagPool = stableGlobalTagPool,
            stableChecklistTagPool = stableChecklistTagPool,
            displayConfig = checklistDisplayConfig,
            activeLiveSession = activeLiveSession,
            editingItemId = pageEditingItemId,
            isActivePageProvider = isActivePageProvider,
            isTopInsetFrozenProvider = isPageTopInsetFrozenProvider,
            isReducedMotion = isReducedMotion,
            viewModelHolder = pageViewModelHolder,
            feedbackCoordinator = coordinator.feedbackCoordinator,
            progressCollapseFractionProvider = coordinator.progressCollapseFractionProvider,
            observedImeHeightPxProvider = coordinator.observedImeHeightPxProvider,
            bottomOverlayInsetPxProvider = coordinator.bottomOverlayInsetPxProvider,
            baseBottomOverlayInsetPxProvider = coordinator.baseBottomOverlayInsetPxProvider,
            reminderButtonFocusRequester = reminderBtnFocus,
            renameButtonFocusRequester = renameBtnFocus,
            deleteButtonFocusRequester = deleteBtnFocus,
            onStartEdit = coordinator.onStartInlineEditStable,
            onEditDraftChanged = coordinator.onEditDraftChangedStable,
            onConfirmEdit = coordinator.onConfirmInlineEditStable,
            onCommitActiveInlineEdit = coordinator.onCommitActiveInlineEditStable,
            onCancelEdit = coordinator.onCancelInlineEditStable,
            onFinishEditForArchive = coordinator.onFinishEditForArchiveStable,
            onClearEditingIfMatches = coordinator.onClearEditingIfMatchesStable,
            onOpenModal = coordinator.onOpenModalStable,
            onReminderLongPress = coordinator.triggerReminderLongPress,
            onSettingsPanelOpenChanged = onSettingsPanelOpenChangedPage,
            onSettingsTextInputFocusChanged = coordinator.onSettingsTextInputFocusChangedStable,
            onExportChecklistJsonFile = coordinator.onExportChecklistJsonFileStable
        )
    }
}
