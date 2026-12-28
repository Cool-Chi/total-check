package com.example.totalcheck.ui.main.modal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.MainLiveUpdateState
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.TotalCheckUiCoordinatorState
import com.example.totalcheck.ui.main.tactile.TactileSounds

/**
 * 彈窗遮罩宿主（UI-37）獨立串接層：
 * 維持常駐以保留 ScopedModalHost 跨會話實測鍵盤高度記憶，但僅於彈窗開啟期間才訂閱標籤池與全量項目切片。
 */
@Composable
internal fun TotalCheckScopedModalWiring(
    viewModel: MainViewModel,
    coordinator: TotalCheckUiCoordinatorState,
    tactileSounds: TactileSounds
) {
    val isModalActive = coordinator.isModalOpen || coordinator.modalContent != null
    val tagPool = if (isModalActive) {
        viewModel.tagPool.collectAsStateWithLifecycle().value
    } else {
        TagCatalog.DEFAULT_SEED_TAGS
    }
    val checklistTagPools = if (isModalActive) {
        viewModel.checklistTagPools.collectAsStateWithLifecycle().value
    } else {
        emptyMap()
    }
    val allChecklists = if (isModalActive) {
        viewModel.checklists.collectAsStateWithLifecycle().value
    } else {
        emptyList()
    }
    val itemsByChecklist = if (isModalActive) {
        viewModel.itemsByChecklist.collectAsStateWithLifecycle().value
    } else {
        emptyMap()
    }
    val liveUpdateState = if (coordinator.modalContent is ChecklistModalContent.LiveUpdateDiagnostics) {
        viewModel.liveUpdateState.collectAsStateWithLifecycle().value
    } else {
        MainLiveUpdateState()
    }

    val stableTagPool = remember(tagPool) { ImmutableList(tagPool) }
    val stableChecklistTagPools = remember(checklistTagPools) { ImmutableMap(checklistTagPools) }
    val stableAllChecklists = remember(allChecklists) { ImmutableList(allChecklists) }
    val stableItemsByChecklist = remember(itemsByChecklist) { ImmutableMap(itemsByChecklist) }

    val feedbackCoordinator = coordinator.feedbackCoordinator
    ScopedModalHost(
        modalContent = coordinator.modalContent,
        isOpen = coordinator.isModalOpen,
        sessionKey = coordinator.modalSessionKey,
        onRequestClose = { restoreFocus ->
            coordinator.closeModal(restoreFocus)
        },
        onConfirmCreate = { name ->
            tactileSounds.playItemAdd()
            coordinator.closeModal(restoreFocus = true)
            viewModel.createChecklist(name)
        },
        onConfirmImport = { title, items ->
            tactileSounds.playItemAdd()
            coordinator.closeModal(restoreFocus = false)
            viewModel.importChecklist(title, items) { createdChecklist, count ->
                feedbackCoordinator.showMessage(
                    R.string.snackbar_imported_checklist,
                    createdChecklist.name,
                    count
                )
            }
        },
        onConfirmRename = { target, newName ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.renameChecklist(target.id, newName)
        },
        onConfirmDelete = { target ->
            coordinator.closeModal(restoreFocus = false)
            viewModel.deleteChecklist(target) { undoSnapshot ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_deleted_checklist,
                    undoSnapshot.dbSnapshot.checklist.name,
                    onDismissed = {
                        viewModel.discardDeletedChecklistSnapshot(undoSnapshot)
                    }
                ) {
                    viewModel.restoreChecklist(undoSnapshot)
                }
            }
        },
        onSaveReminder = { checklistId, itemId, hour, minute, repeatDaysBitmask, onlyIfUnchecked, scheduleKind, targetDateEpochDay, liveUpdateEnabled, windowEndMinuteOfDay, liveIconEmoji ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.saveReminder(
                checklistId = checklistId,
                itemId = itemId,
                hour = hour,
                minute = minute,
                repeatDaysBitmask = repeatDaysBitmask,
                onlyIfUnchecked = onlyIfUnchecked,
                scheduleKind = scheduleKind,
                targetDateEpochDay = targetDateEpochDay,
                liveUpdateEnabled = liveUpdateEnabled,
                windowEndMinuteOfDay = windowEndMinuteOfDay,
                liveIconEmoji = liveIconEmoji,
            ) { saved, wasRolledOverToTomorrow ->
                feedbackCoordinator.showReminderSaved(
                    saved = saved,
                    wasRolledOverToTomorrow = wasRolledOverToTomorrow
                )
            }
        },
        onDeleteReminder = { reminderId, scheduleKind ->
            coordinator.closeModal(restoreFocus = false)
            viewModel.deleteReminder(reminderId) {
                feedbackCoordinator.showReminderDeleted(scheduleKind)
            }
        },
        onSaveLiveUpdateSchedule = { checklistId, itemId, isAlwaysOn, hour, minute, repeatDaysBitmask, targetDateEpochDay, windowEndMinuteOfDay, liveIconEmoji, legacyReminderToClearLiveFlag ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.saveLiveUpdateSchedule(
                checklistId = checklistId,
                itemId = itemId,
                isAlwaysOn = isAlwaysOn,
                hour = hour,
                minute = minute,
                repeatDaysBitmask = repeatDaysBitmask,
                targetDateEpochDay = targetDateEpochDay,
                windowEndMinuteOfDay = windowEndMinuteOfDay,
                liveIconEmoji = liveIconEmoji,
                legacyReminderToClearLiveFlag = legacyReminderToClearLiveFlag,
            ) { saved, wasRolledOverToTomorrow ->
                feedbackCoordinator.showReminderSaved(
                    saved = saved,
                    wasRolledOverToTomorrow = wasRolledOverToTomorrow,
                )
            }
        },
        onDisableLiveUpdateSchedule = { checklistId, itemId, legacyReminderToClearLiveFlag ->
            coordinator.closeModal(restoreFocus = false)
            viewModel.disableLiveUpdateSchedule(
                checklistId = checklistId,
                itemId = itemId,
                legacyReminderToClearLiveFlag = legacyReminderToClearLiveFlag,
            ) {
                feedbackCoordinator.showReminderDeleted(ReminderEntity.KIND_LIVE_UPDATE)
            }
        },
        onSaveChecklistLiveEmoji = { checklistId, emoji ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.setChecklistLiveIconEmoji(checklistId, emoji)
        },
        onSendTestReminder = { checklistId, itemId, hour, minute, repeatDaysBitmask, onlyIfUnchecked ->
            viewModel.sendTestReminderNotification(
                checklistId = checklistId,
                itemId = itemId,
                hour = hour,
                minute = minute,
                repeatDaysBitmask = repeatDaysBitmask,
                onlyIfUnchecked = onlyIfUnchecked
            ) { posted ->
                feedbackCoordinator.showMessage(
                    if (posted) {
                        R.string.snackbar_test_notification_sent
                    } else {
                        R.string.snackbar_notif_permission_denied
                    }
                )
            }
        },
        onNotificationPermissionDenied = {
            feedbackCoordinator.showMessage(R.string.snackbar_notif_permission_denied)
        },
        globalTagPool = stableTagPool,
        checklistTagPools = stableChecklistTagPools,
        onSaveItemTags = { checklistId, itemId, previousTags, tags ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.updateItemTags(checklistId, itemId, previousTags, tags)
        },
        onSelectFilterTag = { selectedTagToken, checklistId ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.selectFilterTag(selectedTagToken, checklistId)
        },
        allChecklists = stableAllChecklists,
        itemsByChecklist = stableItemsByChecklist,
        onConfirmMigrateItem = { item, targetChecklistId, updatedLabel ->
            coordinator.closeModal(restoreFocus = false)
            viewModel.migrateItem(
                item = item,
                targetChecklistId = targetChecklistId,
                updatedLabel = updatedLabel
            ) { snapshot ->
                feedbackCoordinator.showUndoable(
                    R.string.snackbar_migrated_item,
                    snapshot.updatedLabel,
                    snapshot.targetChecklistName
                ) {
                    viewModel.undoMigrateItem(snapshot)
                }
            }
        },
        onSwitchToCreateChecklist = {
            coordinator.openModal(
                ChecklistModalContent.CreateChecklist,
                coordinator.addChecklistFocusRequester
            )
        },
        onSaveCustomThemeColors = { primaryArgb, tertiaryArgb ->
            coordinator.closeModal(restoreFocus = true)
            viewModel.updateCustomThemeColors(
                customPrimaryArgb = primaryArgb,
                customTertiaryArgb = tertiaryArgb,
            )
            feedbackCoordinator.showMessage(
                if (primaryArgb == null && tertiaryArgb == null) {
                    R.string.snackbar_custom_colors_reset
                } else {
                    R.string.snackbar_custom_colors_applied
                }
            )
        },
        liveUpdateState = liveUpdateState,
        onSelectLiveUpdateChannelMode = { mode ->
            viewModel.setLiveUpdateChannelMode(mode)
        },
        onExited = {
            coordinator.onModalExited()
        }
    )
}
