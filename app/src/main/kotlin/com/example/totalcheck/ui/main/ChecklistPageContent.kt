package com.example.totalcheck.ui.main

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

internal class TabScrollJobHolder(var job: Job? = null)

internal class VisibleListTopTracker(var size: Int, var firstId: Long?)

@Stable
internal class ChecklistPageViewModelHolder(val viewModel: MainViewModel)

internal data class ResetWaveState(
    val waveKey: Int = 0,
    val delaysByItemId: Map<Long, Int> = emptyMap(),
    val triggeredAtUptimeMs: Long = 0L
)

internal class FloatValueHolder(var value: Float)

internal class EditingDraftHolder(var text: String = "")

internal class ConsecutiveDeleteTracker(
    private val baseDurationMs: Int = 800,
    private val stepDecrementMs: Int = 100,
    private val minDurationMs: Int = 450,
    private val chainWindowMs: Long = 4_000L
) {
    private var streakCount = 0
    private var lastDeleteUptimeMs = 0L

    fun currentFillDurationMs(): Int {
        if (streakCount <= 0) return baseDurationMs
        val elapsed = SystemClock.uptimeMillis() - lastDeleteUptimeMs
        if (elapsed > chainWindowMs) {
            streakCount = 0
            return baseDurationMs
        }
        return (baseDurationMs - streakCount * stepDecrementMs).coerceAtLeast(minDurationMs)
    }

    fun recordDeleteCompleted() {
        val now = SystemClock.uptimeMillis()
        streakCount = if (lastDeleteUptimeMs > 0L && (now - lastDeleteUptimeMs) <= chainWindowMs) {
            streakCount + 1
        } else {
            1
        }
        lastDeleteUptimeMs = now
    }

    fun reset() {
        streakCount = 0
        lastDeleteUptimeMs = 0L
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChecklistPageContent(
    checklist: ChecklistEntity,
    stableItems: ImmutableList<CheckItemEntity>,
    stableArchivedItems: ImmutableList<CheckItemEntity>,
    archivedItemsCount: Int,
    checklistReminder: ReminderEntity?,
    hasAnyActiveItemReminder: Boolean,
    stableItemRemindersById: ImmutableMap<Long, ReminderEntity>,
    stableItemAutoRestoresById: ImmutableMap<Long, ReminderEntity>,
    canDeleteChecklist: Boolean,
    filterState: ChecklistFilterState,
    stableGlobalTagPool: ImmutableList<TagDefinition>,
    stableChecklistTagPool: ImmutableList<TagDefinition>,
    displayConfig: ChecklistDisplayConfig,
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
    val viewModel = viewModelHolder.viewModel
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val currentChecklist by rememberUpdatedState(checklist)
    val currentChecklistReminder by rememberUpdatedState(checklistReminder)
    val currentFilterState by rememberUpdatedState(filterState)
    val currentItemsState = rememberUpdatedState(items)
    val currentItemRemindersById by rememberUpdatedState(itemRemindersById)
    val currentItemAutoRestoresById by rememberUpdatedState(itemAutoRestoresById)
    val currentShowUncheckedOnlyState = rememberUpdatedState(showUncheckedOnly)
    val isReducedMotionState = rememberUpdatedState(isReducedMotion)
    val currentEditingItemIdState = rememberUpdatedState(editingItemId)
    val currentIsActivePageProvider by rememberUpdatedState(isActivePageProvider)
    val currentOnCommitActiveInlineEdit by rememberUpdatedState(onCommitActiveInlineEdit)
    val currentOnCancelEdit by rememberUpdatedState(onCancelEdit)
    val currentOnStartEdit by rememberUpdatedState(onStartEdit)
    val currentOnEditDraftChanged by rememberUpdatedState(onEditDraftChanged)
    val currentOnConfirmEdit by rememberUpdatedState(onConfirmEdit)
    val currentOnFinishEditForArchive by rememberUpdatedState(onFinishEditForArchive)
    val currentOnClearEditingIfMatches by rememberUpdatedState(onClearEditingIfMatches)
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
    val currentUncheckedCount by rememberUpdatedState(uncheckedCount)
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

    // 穩定化資訊卡（UI-11）事件回呼：避免單一項目勾選重組 ChecklistPageContent 時重建 Lambda 導致資訊卡整卡重組
    val onUpdateDisplayConfigStable = remember(checklist.id, viewModel) {
        { updated: ChecklistDisplayConfig ->
            viewModel.updateChecklistDisplayConfig(checklist.id, updated)
        }
    }
    val onResetDisplayConfigStable = remember(checklist.id, viewModel) {
        {
            viewModel.resetChecklistDisplayConfig(checklist.id)
        }
    }
    val onToggleFilterStable = remember(viewModel) {
        {
            viewModel.toggleFilterUncheckedOnly()
        }
    }
    val onLongClickFilterStable = remember(checklist.id, tactileHaptics) {
        {
            tactileHaptics.performHoldChargeComplete()
            currentOnOpenModal(
                ChecklistModalContent.SelectFilterTag(
                    activeTagToken = currentFilterState.effectiveSelectedTagsForChecklist(checklist.id).firstOrNull(),
                    checklistId = checklist.id
                ),
                null
            )
        }
    }
    val onResetChecklistStable = remember(checklist.id, viewModel, feedbackCoordinator, stagingJobs) {
        {
            currentOnCancelEdit()
            stagingJobs.values.forEach { it.cancel() }
            stagingJobs.clear()
            stagingCheckedItemIds = emptySet()
            val checkedInOrder = currentItemsState.value.filter { it.isChecked }.map { it.id }
            if (!isReducedMotionState.value && checkedInOrder.isNotEmpty()) {
                val delays = checkedInOrder.mapIndexed { idx, id ->
                    id to (20 + idx * 35).coerceAtMost(560)
                }.toMap()
                resetWave = ResetWaveState(
                    waveKey = resetWave.waveKey + 1,
                    delaysByItemId = delays,
                    triggeredAtUptimeMs = SystemClock.uptimeMillis()
                )
            } else {
                resetWave = ResetWaveState(waveKey = resetWave.waveKey + 1)
            }
            val checklistName = currentChecklist.name
            viewModel.resetChecklist(checklist.id) { checkedSnapshot ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_reset_checklist,
                    checklistName
                ) {
                    viewModel.restoreCheckedStates(checkedSnapshot)
                }
            }
        }
    }
    val onUnarchiveItemStable = remember(viewModel, feedbackCoordinator) {
        { archivedItem: CheckItemEntity ->
            viewModel.unarchiveItem(archivedItem) {
                feedbackCoordinator.showMessage(
                    R.string.snackbar_unarchived_item,
                    archivedItem.label
                )
            }
        }
    }
    val onDeleteArchivedItemForeverStable = remember(viewModel, feedbackCoordinator) {
        { archivedItem: CheckItemEntity ->
            viewModel.deleteItem(archivedItem) {
                feedbackCoordinator.showMessage(
                    R.string.snackbar_deleted_archived_item,
                    archivedItem.label
                )
            }
        }
    }
    val onCreateTagInPoolStable = remember(checklist.id, viewModel, feedbackCoordinator) {
        { name: String, iconKey: String, tagScope: TagScope ->
            viewModel.createTagInPool(
                name = name,
                iconKey = iconKey,
                scope = tagScope,
                checklistId = if (tagScope == TagScope.CHECKLIST) checklist.id else null
            ) { created ->
                feedbackCoordinator.showMessage(
                    R.string.snackbar_created_pool_tag,
                    created.name
                )
            }
        }
    }
    val onUpdateTagInPoolStable = remember(checklist.id, viewModel, feedbackCoordinator) {
        { originalTag: TagDefinition, newName: String, newIconKey: String ->
            viewModel.updateTagInPool(
                originalTag = originalTag,
                newName = newName,
                newIconKey = newIconKey,
                checklistId = if (originalTag.scope == TagScope.CHECKLIST) checklist.id else null
            ) { outcome ->
                feedbackCoordinator.showTagUpdateOutcome(outcome)
            }
        }
    }
    val onDeleteTagFromPoolStable = remember(checklist.id, viewModel, feedbackCoordinator) {
        { tagDef: TagDefinition ->
            viewModel.deleteTagFromPool(
                tag = tagDef,
                checklistId = if (tagDef.scope == TagScope.CHECKLIST) checklist.id else null
            ) { snapshot ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_deleted_pool_tag,
                    snapshot.tag.name
                ) {
                    viewModel.restoreDeletedTag(snapshot)
                }
            }
        }
    }
    val onImportFromClipboardStable = remember(checklist.id, context, viewModel, feedbackCoordinator) {
        { onCreatedNewChecklist: () -> Unit ->
            val rawClipboard = ClipboardHelper.getText(context)
            val fallbackName = context.getString(R.string.transfer_default_imported_list_name)
            viewModel.importFromClipboardText(
                targetChecklistId = checklist.id,
                rawText = rawClipboard,
                fallbackChecklistName = fallbackName
            ) { outcome ->
                feedbackCoordinator.showClipboardImportOutcome(
                    outcome = outcome,
                    onCreatedNewChecklist = onCreatedNewChecklist,
                    onUndoAppended = { insertedIds ->
                        viewModel.undoBulkImportedItems(insertedIds)
                    }
                )
            }
        }
    }
    val onExportTextToClipboardStable = remember(checklist.id, context, viewModel, feedbackCoordinator) {
        {
            val text = viewModel.buildChecklistTextExport(checklist.id)
            if (text != null) {
                ClipboardHelper.setText(context, text)
                feedbackCoordinator.showMessage(R.string.snackbar_transfer_copied_text)
            }
        }
    }
    val onExportJsonToClipboardStable = remember(checklist.id, context, viewModel, feedbackCoordinator) {
        {
            val export = viewModel.buildChecklistFullJsonExport(checklist.id)
            if (export != null) {
                ClipboardHelper.setText(context, export.second)
                feedbackCoordinator.showMessage(R.string.snackbar_transfer_copied_json)
            }
        }
    }
    val onExportJsonToFileStable = remember(checklist.id) {
        {
            currentOnExportChecklistJsonFile(checklist.id)
        }
    }
    val onOpenChecklistReminderStable = remember(checklist.id, reminderButtonFocusRequester) {
        {
            currentOnOpenModal(
                ChecklistModalContent.ConfigureReminder(
                    checklist = currentChecklist,
                    item = null,
                    existingReminder = currentChecklistReminder,
                ),
                reminderButtonFocusRequester
            )
        }
    }
    val onQuickChecklistReminder15mStable = remember(checklist.id) {
        {
            currentOnReminderLongPress(
                checklist.id,
                null,
                currentChecklistReminder?.isEnabled == true
            )
        }
    }
    val onRenameChecklistStable = remember(checklist.id, renameButtonFocusRequester) {
        {
            currentOnOpenModal(
                ChecklistModalContent.RenameChecklist(currentChecklist),
                renameButtonFocusRequester
            )
        }
    }
    val onLongClickRenameChecklistStable = remember(checklist.id, tactileHaptics, viewModel, renameButtonFocusRequester) {
        {
            tactileHaptics.performHoldChargeComplete()
            val currentTheme = viewModel.themeConfig.value
            currentOnOpenModal(
                ChecklistModalContent.CustomizeThemeColors(
                    isDarkMode = currentTheme?.isDarkMode ?: true,
                    useDynamicColor = currentTheme?.useDynamicColor ?: false,
                    initialPrimaryArgb = currentTheme?.customPrimaryArgb,
                    initialTertiaryArgb = currentTheme?.customTertiaryArgb,
                ),
                renameButtonFocusRequester
            )
        }
    }
    val onDeleteChecklistStable = remember(checklist.id, deleteButtonFocusRequester) {
        {
            currentOnOpenModal(
                ChecklistModalContent.DeleteChecklistConfirm(
                    checklist = currentChecklist,
                    itemCount = currentItemsState.value.size
                ),
                deleteButtonFocusRequester
            )
        }
    }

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
                onUpdateDisplayConfig = onUpdateDisplayConfigStable,
                onResetDisplayConfig = onResetDisplayConfigStable,
                onToggleFilter = onToggleFilterStable,
                onLongClickFilter = onLongClickFilterStable,
                onReset = onResetChecklistStable,
                canDeleteChecklist = canDeleteChecklist,
                archivedCount = archivedItemsCount,
                archivedItems = stableArchivedItems,
                onUnarchiveItem = onUnarchiveItemStable,
                onDeleteArchivedItemForever = onDeleteArchivedItemForeverStable,
                onCreateTagInPool = onCreateTagInPoolStable,
                onUpdateTagInPool = onUpdateTagInPoolStable,
                onDeleteTagFromPool = onDeleteTagFromPoolStable,
                onImportFromClipboard = onImportFromClipboardStable,
                onExportTextToClipboard = onExportTextToClipboardStable,
                onExportJsonToClipboard = onExportJsonToClipboardStable,
                onExportJsonToFile = onExportJsonToFileStable,
                activeChecklistReminder = checklistReminder,
                hasAnyActiveItemReminder = hasAnyActiveItemReminder,
                onOpenChecklistReminder = onOpenChecklistReminderStable,
                onQuickChecklistReminder15m = onQuickChecklistReminder15mStable,
                onRenameChecklist = onRenameChecklistStable,
                onLongClickRenameChecklist = onLongClickRenameChecklistStable,
                onDeleteChecklist = onDeleteChecklistStable,
                onSettingsPanelOpenChanged = onSettingsPanelOpenChanged,
                onSettingsTextInputFocusChanged = onSettingsTextInputFocusChanged,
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
                        val itemId = item.id
                        val currentItemState = rememberUpdatedState(item)
                        val itemReminder = itemRemindersById[itemId]
                        val itemAutoRestore = itemAutoRestoresById[itemId]

                        // 穩定化單項回呼：透過 itemId + rememberUpdatedState 解耦整份 items 清單捕獲，避免單項異動連帶重建所有卡片 Lambda
                        val onToggleItem = remember(itemId, checklist.id, stackedListState, viewModel, scope, tactileHaptics) {
                            {
                                val latestItem = currentItemState.value
                                val wasChecked = latestItem.isChecked
                                val completesChecklist = !wasChecked &&
                                    currentItemsState.value.isNotEmpty() &&
                                    currentUncheckedCount == 1
                                if (currentShowUncheckedOnlyState.value && !isReducedMotionState.value) {
                                    if (!wasChecked) {
                                        stagingJobs[itemId]?.cancel()
                                        stagingCheckedItemIds = stagingCheckedItemIds + itemId
                                        stagingJobs[itemId] = scope.launch {
                                            delay(220L)
                                            stagingCheckedItemIds = stagingCheckedItemIds - itemId
                                            stagingJobs.remove(itemId)
                                        }
                                    } else {
                                        stagingJobs.remove(itemId)?.cancel()
                                        stagingCheckedItemIds = stagingCheckedItemIds - itemId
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
                        val onOpenItemReminder = remember(itemId, checklist.id) {
                            {
                                currentOnOpenModal(
                                    ChecklistModalContent.ConfigureReminder(
                                        checklist = currentChecklist,
                                        item = currentItemState.value,
                                        existingReminder = currentItemRemindersById[itemId],
                                        existingAutoRestore = currentItemAutoRestoresById[itemId],
                                    ),
                                    null
                                )
                            }
                        }
                        val onQuickItemReminder15m = remember(itemId, checklist.id) {
                            {
                                currentOnReminderLongPress(
                                    checklist.id,
                                    itemId,
                                    currentItemRemindersById[itemId]?.isEnabled == true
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
                        val onEditTagsItem = remember(itemId, checklist.id) {
                            {
                                currentOnOpenModal(
                                    ChecklistModalContent.ItemTagPicker(
                                        item = currentItemState.value,
                                        checklistId = checklist.id
                                    ),
                                    null
                                )
                            }
                        }
                        val onLongClickItemTags = remember(itemId, checklist.id, viewModel, feedbackCoordinator) {
                            {
                                viewModel.quickToggleLastAddedTag(
                                    checklistId = checklist.id,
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
                                stagingJobs.remove(itemId)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - itemId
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
                        val onMigrateItem = remember(itemId, checklist.id) {
                            { draftLabel: String ->
                                stagingJobs.remove(itemId)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - itemId
                                preEditScrollOffsetHolder.value = -1f
                                currentOnFinishEditForArchive()
                                currentOnOpenModal(
                                    ChecklistModalContent.MigrateItem(
                                        item = currentItemState.value,
                                        pendingLabel = draftLabel,
                                        sourceChecklistId = checklist.id
                                    ),
                                    null
                                )
                            }
                        }
                        val onDeleteItem = remember(itemId, viewModel, feedbackCoordinator, consecutiveDeleteTracker) {
                            {
                                val latestItem = currentItemState.value
                                consecutiveDeleteTracker.recordDeleteCompleted()
                                stagingJobs.remove(itemId)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - itemId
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
                        val onMoveUpItem = remember(itemId, slotState, checklist.id, viewModel, tactileHaptics) {
                            {
                                if (!slotState.isCompressed) {
                                    tactileHaptics.performDragReorderSwap()
                                    viewModel.moveItemByStep(
                                        checklistId = checklist.id,
                                        itemId = itemId,
                                        delta = -1,
                                        showUncheckedOnly = currentShowUncheckedOnlyState.value
                                    )
                                }
                            }
                        }
                        val onMoveDownItem = remember(itemId, slotState, checklist.id, viewModel, tactileHaptics) {
                            {
                                if (!slotState.isCompressed) {
                                    tactileHaptics.performDragReorderSwap()
                                    viewModel.moveItemByStep(
                                        checklistId = checklist.id,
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
                            hasAutoRestore = itemAutoRestore?.isEnabled == true,
                            displayConfig = displayConfig,
                            tagPool = stableMergedAvailableTags,
                            activeItemReminder = itemReminder,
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
                            canMoveDown = index < displayedItems.lastIndex && dragController.draggedItemId == null,
                            onMoveUp = onMoveUpItem,
                            onMoveDown = onMoveDownItem
                        )
                    }
                }

                FloatingDraggedItemOverlay(
                    controller = dragController,
                    itemRemindersById = stableItemRemindersById,
                    itemAutoRestoresById = stableItemAutoRestoresById,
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
