package com.example.totalcheck.ui.main.list

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.ChecklistFilterState
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.TotalCheckFeedbackCoordinator
import com.example.totalcheck.ui.main.input.ClipboardHelper
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.tactile.TactileHaptics
import kotlinx.coroutines.Job
import com.example.totalcheck.ui.main.showTagUpdateOutcome

internal class TabScrollJobHolder(var job: Job? = null)

internal class VisibleListTopTracker(var size: Int, var firstId: Long?)

@Stable
internal class ChecklistPageViewModelHolder(val viewModel: MainViewModel)

internal data class ResetWaveState(
    val waveKey: Int = 0,
    val delaysByItemId: Map<Long, Int> = emptyMap(),
    val triggeredAtUptimeMs: Long = 0L
)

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

@Stable
internal class ChecklistPageInfoCardCallbacks(
    val onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit,
    val onResetDisplayConfig: () -> Unit,
    val onToggleFilter: () -> Unit,
    val onLongClickFilter: () -> Unit,
    val onResetChecklist: () -> Unit,
    val onUnarchiveItem: (CheckItemEntity) -> Unit,
    val onDeleteArchivedItemForever: (CheckItemEntity) -> Unit,
    val onCreateTagInPool: (String, String, TagScope) -> Unit,
    val onUpdateTagInPool: (TagDefinition, String, String) -> Unit,
    val onDeleteTagFromPool: (TagDefinition) -> Unit,
    val onImportFromClipboard: (() -> Unit) -> Unit,
    val onExportTextToClipboard: () -> Unit,
    val onExportJsonToClipboard: () -> Unit,
    val onExportJsonToFile: () -> Unit,
    val onOpenChecklistReminder: () -> Unit,
    val onQuickChecklistReminder15m: () -> Unit,
    val onRenameChecklist: () -> Unit,
    val onLongClickRenameChecklist: () -> Unit,
    val onDeleteChecklist: () -> Unit,
    val onStartManualLiveSession: () -> Unit,
    val onStopLiveSession: () -> Unit,
    val onToggleChecklistAlwaysOnLiveUpdate: (Boolean) -> Unit,
    val onOpenChecklistLiveEmojiPicker: () -> Unit,
    val onLiveUpdatePermissionDenied: () -> Unit,
)

/**
 * 穩定化資訊卡（UI-11）事件回呼：避免單一項目勾選重組 ChecklistPageContent 時重建 Lambda 導致資訊卡整卡重組。
 */
@Composable
internal fun rememberChecklistPageInfoCardCallbacks(
    checklistId: Long,
    viewModel: MainViewModel,
    feedbackCoordinator: TotalCheckFeedbackCoordinator,
    tactileHaptics: TactileHaptics,
    stagingJobs: HashMap<Long, Job>,
    currentChecklistState: State<ChecklistEntity>,
    currentChecklistReminderState: State<ReminderEntity?>,
    currentChecklistLiveIconEmojiState: State<String?>,
    currentFilterState: State<ChecklistFilterState>,
    currentItemsState: State<List<CheckItemEntity>>,
    isReducedMotionState: State<Boolean>,
    reminderButtonFocusRequester: FocusRequester,
    renameButtonFocusRequester: FocusRequester,
    deleteButtonFocusRequester: FocusRequester,
    onCancelEditProvider: () -> Unit,
    onClearStagingCheckedIds: () -> Unit,
    onTriggerResetWave: (Map<Long, Int>, Long) -> Unit,
    onOpenModalProvider: (ChecklistModalContent, FocusRequester?) -> Unit,
    onReminderLongPressProvider: (Long, Long?, Boolean) -> Unit,
    onExportChecklistJsonFileProvider: (Long) -> Unit,
): ChecklistPageInfoCardCallbacks {
    val context = LocalContext.current
    val resources = LocalResources.current

    val onUpdateDisplayConfig = remember(checklistId, viewModel) {
        { updated: ChecklistDisplayConfig ->
            viewModel.updateChecklistDisplayConfig(checklistId, updated)
        }
    }
    val onResetDisplayConfig = remember(checklistId, viewModel) {
        {
            viewModel.resetChecklistDisplayConfig(checklistId)
        }
    }
    val onToggleFilter = remember(checklistId, viewModel) {
        {
            viewModel.toggleFilterUncheckedOnly(checklistId)
        }
    }
    val onLongClickFilter = remember(checklistId, tactileHaptics) {
        {
            tactileHaptics.performHoldChargeComplete()
            onOpenModalProvider(
                ChecklistModalContent.SelectFilterTag(
                    activeTagToken = currentFilterState.value.effectiveSelectedTagsForChecklist(checklistId).firstOrNull(),
                    checklistId = checklistId
                ),
                null
            )
        }
    }
    val onResetChecklist = remember(checklistId, viewModel, feedbackCoordinator, stagingJobs) {
        {
            onCancelEditProvider()
            stagingJobs.values.forEach { it.cancel() }
            stagingJobs.clear()
            onClearStagingCheckedIds()
            val checkedInOrder = currentItemsState.value.filter { it.isChecked }.map { it.id }
            if (!isReducedMotionState.value && checkedInOrder.isNotEmpty()) {
                val delays = checkedInOrder.mapIndexed { idx, id ->
                    id to (20 + idx * 35).coerceAtMost(560)
                }.toMap()
                onTriggerResetWave(delays, SystemClock.uptimeMillis())
            } else {
                onTriggerResetWave(emptyMap(), 0L)
            }
            val checklistName = currentChecklistState.value.name
            viewModel.resetChecklist(checklistId) { checkedSnapshot ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_reset_checklist,
                    checklistName
                ) {
                    viewModel.restoreCheckedStates(checkedSnapshot)
                }
            }
        }
    }
    val onUnarchiveItem = remember(viewModel, feedbackCoordinator) {
        { archivedItem: CheckItemEntity ->
            viewModel.unarchiveItem(archivedItem) {
                feedbackCoordinator.showMessage(
                    R.string.snackbar_unarchived_item,
                    archivedItem.label
                )
            }
        }
    }
    val onDeleteArchivedItemForever = remember(viewModel, feedbackCoordinator) {
        { archivedItem: CheckItemEntity ->
            viewModel.deleteItem(archivedItem) {
                feedbackCoordinator.showMessage(
                    R.string.snackbar_deleted_archived_item,
                    archivedItem.label
                )
            }
        }
    }
    val onCreateTagInPool = remember(checklistId, viewModel, feedbackCoordinator) {
        { name: String, iconKey: String, tagScope: TagScope ->
            viewModel.createTagInPool(
                name = name,
                iconKey = iconKey,
                scope = tagScope,
                checklistId = if (tagScope == TagScope.CHECKLIST) checklistId else null
            ) { created ->
                feedbackCoordinator.showMessage(
                    R.string.snackbar_created_pool_tag,
                    created.name
                )
            }
        }
    }
    val onUpdateTagInPool = remember(checklistId, viewModel, feedbackCoordinator) {
        { originalTag: TagDefinition, newName: String, newIconKey: String ->
            viewModel.updateTagInPool(
                originalTag = originalTag,
                newName = newName,
                newIconKey = newIconKey,
                checklistId = if (originalTag.scope == TagScope.CHECKLIST) checklistId else null
            ) { outcome ->
                feedbackCoordinator.showTagUpdateOutcome(outcome)
            }
        }
    }
    val onDeleteTagFromPool = remember(checklistId, viewModel, feedbackCoordinator) {
        { tagDef: TagDefinition ->
            viewModel.deleteTagFromPool(
                tag = tagDef,
                checklistId = if (tagDef.scope == TagScope.CHECKLIST) checklistId else null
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
    val onImportFromClipboard = remember(checklistId, context, resources, viewModel, feedbackCoordinator) {
        { onCreatedNewChecklist: () -> Unit ->
            val rawClipboard = ClipboardHelper.getText(context)
            val fallbackName = resources.getString(R.string.transfer_default_imported_list_name)
            viewModel.importFromClipboardText(
                targetChecklistId = checklistId,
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
    val onExportTextToClipboard = remember(checklistId, context, viewModel, feedbackCoordinator) {
        {
            val text = viewModel.buildChecklistTextExport(checklistId)
            if (text != null) {
                ClipboardHelper.setText(context, text)
                feedbackCoordinator.showMessage(R.string.snackbar_transfer_copied_text)
            }
        }
    }
    val onExportJsonToClipboard = remember(checklistId, context, viewModel, feedbackCoordinator) {
        {
            val export = viewModel.buildChecklistFullJsonExport(checklistId)
            if (export != null) {
                ClipboardHelper.setText(context, export.second)
                feedbackCoordinator.showMessage(R.string.snackbar_transfer_copied_json)
            }
        }
    }
    val onExportJsonToFile = remember(checklistId) {
        {
            onExportChecklistJsonFileProvider(checklistId)
        }
    }
    val onOpenChecklistReminder = remember(checklistId, reminderButtonFocusRequester) {
        {
            onOpenModalProvider(
                ChecklistModalContent.ConfigureReminder(
                    checklist = currentChecklistState.value,
                    item = null,
                    existingReminder = currentChecklistReminderState.value,
                ),
                reminderButtonFocusRequester
            )
        }
    }
    val onQuickChecklistReminder15m = remember(checklistId) {
        {
            onReminderLongPressProvider(
                checklistId,
                null,
                currentChecklistReminderState.value?.isEnabled == true
            )
        }
    }
    val onRenameChecklist = remember(checklistId, renameButtonFocusRequester) {
        {
            onOpenModalProvider(
                ChecklistModalContent.RenameChecklist(currentChecklistState.value),
                renameButtonFocusRequester
            )
        }
    }
    val onLongClickRenameChecklist = remember(checklistId, tactileHaptics, viewModel, renameButtonFocusRequester) {
        {
            tactileHaptics.performHoldChargeComplete()
            val currentTheme = viewModel.themeConfig.value
            onOpenModalProvider(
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
    val onDeleteChecklist = remember(checklistId, deleteButtonFocusRequester) {
        {
            onOpenModalProvider(
                ChecklistModalContent.DeleteChecklistConfirm(
                    checklist = currentChecklistState.value,
                    itemCount = currentItemsState.value.size
                ),
                deleteButtonFocusRequester
            )
        }
    }
    val onStartManualLiveSession = remember(checklistId, viewModel, feedbackCoordinator) {
        {
            viewModel.startManualLiveSession(checklistId) { outcome ->
                feedbackCoordinator.showManualLiveSessionOutcome(outcome)
            }
        }
    }
    val onStopLiveSession = remember(checklistId, viewModel, feedbackCoordinator) {
        {
            viewModel.stopLiveSession(checklistId) { stopped ->
                if (stopped) {
                    feedbackCoordinator.showMessage(R.string.snackbar_live_session_stopped)
                }
            }
        }
    }
    val onToggleChecklistAlwaysOnLiveUpdate = remember(checklistId, viewModel, feedbackCoordinator) {
        { enabled: Boolean ->
            viewModel.toggleChecklistAlwaysOnLiveUpdate(checklistId, enabled) { isNowEnabled ->
                feedbackCoordinator.showMessage(
                    if (isNowEnabled) {
                        R.string.snackbar_live_always_on_enabled
                    } else {
                        R.string.snackbar_live_always_on_disabled
                    }
                )
            }
        }
    }
    val onOpenChecklistLiveEmojiPicker = remember(checklistId) {
        {
            onOpenModalProvider(
                ChecklistModalContent.SelectChecklistLiveEmoji(
                    checklistId = checklistId,
                    checklistName = currentChecklistState.value.name,
                    currentEmoji = currentChecklistLiveIconEmojiState.value,
                ),
                null
            )
        }
    }
    val onLiveUpdatePermissionDenied = remember(feedbackCoordinator) {
        {
            feedbackCoordinator.showMessage(R.string.snackbar_notif_permission_denied)
        }
    }

    return remember(
        onUpdateDisplayConfig,
        onResetDisplayConfig,
        onToggleFilter,
        onLongClickFilter,
        onResetChecklist,
        onUnarchiveItem,
        onDeleteArchivedItemForever,
        onCreateTagInPool,
        onUpdateTagInPool,
        onDeleteTagFromPool,
        onImportFromClipboard,
        onExportTextToClipboard,
        onExportJsonToClipboard,
        onExportJsonToFile,
        onOpenChecklistReminder,
        onQuickChecklistReminder15m,
        onRenameChecklist,
        onLongClickRenameChecklist,
        onDeleteChecklist,
        onStartManualLiveSession,
        onStopLiveSession,
        onToggleChecklistAlwaysOnLiveUpdate,
        onOpenChecklistLiveEmojiPicker,
        onLiveUpdatePermissionDenied,
    ) {
        ChecklistPageInfoCardCallbacks(
            onUpdateDisplayConfig = onUpdateDisplayConfig,
            onResetDisplayConfig = onResetDisplayConfig,
            onToggleFilter = onToggleFilter,
            onLongClickFilter = onLongClickFilter,
            onResetChecklist = onResetChecklist,
            onUnarchiveItem = onUnarchiveItem,
            onDeleteArchivedItemForever = onDeleteArchivedItemForever,
            onCreateTagInPool = onCreateTagInPool,
            onUpdateTagInPool = onUpdateTagInPool,
            onDeleteTagFromPool = onDeleteTagFromPool,
            onImportFromClipboard = onImportFromClipboard,
            onExportTextToClipboard = onExportTextToClipboard,
            onExportJsonToClipboard = onExportJsonToClipboard,
            onExportJsonToFile = onExportJsonToFile,
            onOpenChecklistReminder = onOpenChecklistReminder,
            onQuickChecklistReminder15m = onQuickChecklistReminder15m,
            onRenameChecklist = onRenameChecklist,
            onLongClickRenameChecklist = onLongClickRenameChecklist,
            onDeleteChecklist = onDeleteChecklist,
            onStartManualLiveSession = onStartManualLiveSession,
            onStopLiveSession = onStopLiveSession,
            onToggleChecklistAlwaysOnLiveUpdate = onToggleChecklistAlwaysOnLiveUpdate,
            onOpenChecklistLiveEmojiPicker = onOpenChecklistLiveEmojiPicker,
            onLiveUpdatePermissionDenied = onLiveUpdatePermissionDenied,
        )
    }
}
