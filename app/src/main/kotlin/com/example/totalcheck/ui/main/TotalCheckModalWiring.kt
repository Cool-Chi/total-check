package com.example.totalcheck.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupCodec
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderReliabilityStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 底部快速輸入列（UI-35）獨立訂閱宿主：
 * 僅訂閱 appLanguage、voiceInputSettings 與 checklistDisplayConfigs，避免與主畫面根容器或分頁互相觸發重組。
 */
@Composable
internal fun TotalCheckQuickInputWiring(
    viewModel: MainViewModel,
    coordinator: TotalCheckUiCoordinatorState,
    activeChecklistId: Long?,
    activeChecklistIndex: Int,
    isReadyForInput: Boolean,
    offlineSpeechAvailability: OfflineSpeechAvailability,
    offlineSpeechDiagnostics: OfflineSpeechDiagnosticsController,
    modifier: Modifier = Modifier
) {
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val voiceInputSettings by viewModel.voiceInputSettings.collectAsStateWithLifecycle()
    val checklistDisplayConfigs by viewModel.checklistDisplayConfigs.collectAsStateWithLifecycle()

    val imeInsets = WindowInsets.ime
    val navBarInsets = WindowInsets.navigationBars
    val activeQuickInputPlaceholder = activeChecklistId
        ?.let { checklistDisplayConfigs[it]?.quickInputPlaceholder }
        .orEmpty()

    val stableSpeechSupportByKey = remember(offlineSpeechDiagnostics.supportByKey) {
        ImmutableMap(offlineSpeechDiagnostics.supportByKey)
    }

    QuickInputBarHost(
        activeChecklistId = activeChecklistId,
        activeChecklistIndex = activeChecklistIndex,
        customPlaceholder = activeQuickInputPlaceholder,
        inputTextState = coordinator.inputTextState,
        onValueChange = {
            if (coordinator.editingItemId == null) {
                coordinator.suppressMainImeUntilClosed = false
                coordinator.inputTextState.value = it
            }
        },
        canSubmit = isReadyForInput,
        onSubmit = {
            if (isReadyForInput && coordinator.editingItemId == null) {
                coordinator.submitHolder.onSubmit?.invoke()
            }
        },
        onSaveCustomPlaceholder = { newPlaceholder ->
            val targetId = activeChecklistId ?: return@QuickInputBarHost
            viewModel.updateChecklistQuickInputPlaceholder(targetId, newPlaceholder)
            coordinator.feedbackCoordinator.showMessage(R.string.snackbar_quick_input_placeholder_saved)
        },
        onClipboardEmpty = {
            coordinator.feedbackCoordinator.showMessage(R.string.snackbar_quick_input_clipboard_empty)
        },
        appLanguage = appLanguage,
        offlineSpeechAvailability = offlineSpeechAvailability,
        voiceInputSettings = voiceInputSettings,
        speechSupportByKey = stableSpeechSupportByKey,
        isVoiceInputBlocked = coordinator.editingItemId != null ||
            coordinator.isModalOpen ||
            coordinator.isGlobalSettingsOpen,
        onVoiceMessage = { resId ->
            coordinator.feedbackCoordinator.showMessage(resId)
        },
        onSpeechDiagnosticError = { err ->
            offlineSpeechDiagnostics.recordError(err)
        },
        onSpeechDiagnosticSuccess = {
            offlineSpeechDiagnostics.clearError()
        },
        imeInsets = imeInsets,
        navBarInsets = navBarInsets,
        shouldFreezeImeProvider = coordinator.shouldFreezeQuickBarImeProvider,
        hideProgressProvider = coordinator.quickInputHideProgressProvider,
        onBodyHeightChanged = { coordinator.quickBarBodyHeightHolder.value = it },
        onInputFocused = { coordinator.suppressMainImeUntilClosed = false },
        inputFocusRequester = coordinator.quickInputFocusRequester,
        modifier = modifier
    )
}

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
        onSaveReminder = { checklistId, itemId, hour, minute, repeatDaysBitmask, onlyIfUnchecked, scheduleKind, targetDateEpochDay ->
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
        onExited = {
            coordinator.onModalExited()
        }
    )
}

/**
 * 全域設定面板（UI-47c）獨立訂閱宿主：
 * 僅於開啟掛載時訂閱 settingsState、reminderState 與備份統計資料，設定異動絕不觸發主畫面根容器或分頁重組。
 */
@Composable
internal fun TotalCheckGlobalSettingsWiring(
    viewModel: MainViewModel,
    coordinator: TotalCheckUiCoordinatorState,
    reliabilityStatus: ReminderReliabilityStatus,
    offlineSpeechAvailability: OfflineSpeechAvailability,
    offlineSpeechDiagnostics: OfflineSpeechDiagnosticsController
) {
    if (!coordinator.isGlobalSettingsMounted) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feedbackCoordinator = coordinator.feedbackCoordinator

    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val reminderState by viewModel.reminderState.collectAsStateWithLifecycle()
    val checklists by viewModel.checklists.collectAsStateWithLifecycle()
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val archivedItemsByChecklist by viewModel.archivedItemsByChecklist.collectAsStateWithLifecycle()

    var pendingAppBackupJsonPayload by remember { mutableStateOf<String?>(null) }
    val exportAppBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingAppBackupJsonPayload
        pendingAppBackupJsonPayload = null
        if (uri == null || payload == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                        writer.write(payload)
                    } ?: error("Cannot open output stream")
                }.isSuccess
            }
            feedbackCoordinator.showGlobalMessage(
                if (saved) {
                    R.string.snackbar_app_backup_saved_file
                } else {
                    R.string.snackbar_app_backup_save_failed
                }
            )
        }
    }

    val totalActiveCount = remember(itemsByChecklist) {
        itemsByChecklist.values.sumOf { it.size }
    }
    val totalArchivedCount = remember(archivedItemsByChecklist) {
        archivedItemsByChecklist.values.sumOf { it.size }
    }

    GlobalSettingsModalOverlay(
        isOpen = coordinator.isGlobalSettingsOpen,
        openProgress = coordinator.globalSettingsOpenProgress,
        anchorCenterInRoot = coordinator.globalSettingsAnchorInRoot,
        onRequestClose = {
            coordinator.requestCloseGlobalSettings()
        },
        onExited = {
            coordinator.onGlobalSettingsExited()
        },
        appLanguage = settingsState.appLanguage,
        onSelectAppLanguage = { lang ->
            viewModel.setAppLanguage(lang)
        },
        hapticSettings = settingsState.hapticSettings,
        onSetHapticsMasterEnabled = { enabled ->
            viewModel.setHapticsMasterEnabled(enabled)
        },
        onSetHapticsUiClicksEnabled = { enabled ->
            viewModel.setHapticsUiClicksEnabled(enabled)
        },
        onSetHapticsListAndDragEnabled = { enabled ->
            viewModel.setHapticsListAndDragEnabled(enabled)
        },
        onSetHapticsHoldAndWheelEnabled = { enabled ->
            viewModel.setHapticsHoldAndWheelEnabled(enabled)
        },
        soundSettings = settingsState.soundSettings,
        onSetSoundsMasterEnabled = { enabled ->
            viewModel.setSoundsMasterEnabled(enabled)
        },
        onSetSoundsUiClicksEnabled = { enabled ->
            viewModel.setSoundsUiClicksEnabled(enabled)
        },
        onSetSoundsListAndDragEnabled = { enabled ->
            viewModel.setSoundsListAndDragEnabled(enabled)
        },
        onSetSoundsHoldAndWheelEnabled = { enabled ->
            viewModel.setSoundsHoldAndWheelEnabled(enabled)
        },
        reliabilityStatus = reliabilityStatus,
        offlineSpeechAvailability = offlineSpeechAvailability,
        offlineSpeechDiagnostics = offlineSpeechDiagnostics,
        voiceInputSettings = settingsState.voiceInputSettings,
        onSelectVoiceInputMode = { mode ->
            viewModel.setVoiceInputMode(mode)
        },
        onSelectVoicePreferredService = { componentFlattened ->
            viewModel.setVoicePreferredService(componentFlattened)
        },
        onReprobeOfflineSpeech = {
            offlineSpeechDiagnostics.probeAll(offlineSpeechAvailability)
        },
        onTriggerOfflineSpeechModelDownload = { langTag ->
            offlineSpeechDiagnostics.triggerModelDownload(
                availability = offlineSpeechAvailability,
                settings = settingsState.voiceInputSettings,
                requestedTag = langTag
            )
        },
        onClearOfflineSpeechLastError = {
            offlineSpeechDiagnostics.clearError()
        },
        globalTagPool = settingsState.tagPool,
        onCreateGlobalTag = { name, iconKey ->
            viewModel.createTagInPool(
                name = name,
                iconKey = iconKey,
                scope = TagScope.GLOBAL
            ) { created ->
                feedbackCoordinator.showGlobalMessage(
                    R.string.snackbar_created_pool_tag,
                    created.name
                )
            }
        },
        onUpdateGlobalTag = { originalTag, newName, newIconKey ->
            viewModel.updateTagInPool(
                originalTag = originalTag,
                newName = newName,
                newIconKey = newIconKey
            ) { outcome ->
                feedbackCoordinator.showTagUpdateOutcome(outcome, inGlobalOverlay = true)
            }
        },
        onDeleteGlobalTag = { tagDef ->
            viewModel.deleteTagFromPool(tagDef) { snapshot ->
                feedbackCoordinator.showGlobalUndoable(
                    R.string.snackbar_deleted_pool_tag,
                    snapshot.tag.name
                ) {
                    viewModel.restoreDeletedTag(snapshot)
                }
            }
        },
        totalChecklistCount = checklists.size,
        totalActiveItemCount = totalActiveCount,
        totalArchivedItemCount = totalArchivedCount,
        totalReminderCount = reminderState.reminders.size,
        onExportBackupToFile = {
            viewModel.buildFullAppBackupExport { fileName, json ->
                pendingAppBackupJsonPayload = json
                exportAppBackupFileLauncher.launch(fileName)
            }
        },
        onCopyBackupJsonToClipboard = {
            viewModel.buildFullAppBackupExport { _, json ->
                ClipboardHelper.setText(context, json)
                feedbackCoordinator.showGlobalMessage(R.string.snackbar_app_backup_copied_json)
            }
        },
        onReadClipboardText = {
            ClipboardHelper.getText(context)
        },
        onParseBackupJson = { raw ->
            AppBackupCodec.parseAppBackupJson(raw)
        },
        onApplyAppBackup = { payload, overwriteExisting, applyPrefs, onCompleted ->
            val fallbackName = context.getString(R.string.transfer_default_imported_list_name)
            viewModel.applyAppBackup(
                payload = payload,
                overwriteExisting = overwriteExisting,
                applyPreferences = applyPrefs,
                fallbackChecklistName = fallbackName
            ) { result ->
                onCompleted(result)
                result.onSuccess { outcome ->
                    feedbackCoordinator.showAppBackupRestored(
                        isOverwrite = outcome.isOverwrite,
                        checklistCount = outcome.checklistCount,
                        totalItemCount = outcome.activeItemCount + outcome.archivedItemCount
                    )
                }.onFailure {
                    feedbackCoordinator.showGlobalMessage(
                        R.string.global_settings_backup_error_invalid
                    )
                }
            }
        },
        snackbarHostState = coordinator.globalSettingsSnackbarHostState
    )
}

@Composable
internal fun ExpandingTabBarHost(
    viewModel: MainViewModel,
    stableChecklists: ImmutableList<ChecklistEntity>,
    pagerState: PagerState,
    distantTabTransitionProvider: () -> DistantTabTransition?,
    activeChecklistIdProvider: () -> Long?,
    onSelectPage: (Int) -> Unit,
    onReorderChecklists: (List<Long>) -> Unit,
    onRenameChecklist: (Long, String) -> Unit,
    onInlineRenameActiveChanged: (Boolean) -> Unit,
    onMoveChecklistLeft: (Long) -> Unit,
    onMoveChecklistRight: (Long) -> Unit,
    onAddChecklist: () -> Unit,
    addButtonFocusRequester: FocusRequester
) {
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val stableItemsByChecklist = remember(itemsByChecklist) { ImmutableMap(itemsByChecklist) }

    ExpandingChecklistTabBar(
        checklists = stableChecklists,
        itemsByChecklist = stableItemsByChecklist,
        pagerState = pagerState,
        distantTabTransitionProvider = distantTabTransitionProvider,
        activeChecklistIdProvider = activeChecklistIdProvider,
        onSelectPage = onSelectPage,
        onReorderChecklists = onReorderChecklists,
        onRenameChecklist = onRenameChecklist,
        onInlineRenameActiveChanged = onInlineRenameActiveChanged,
        onMoveChecklistLeft = onMoveChecklistLeft,
        onMoveChecklistRight = onMoveChecklistRight,
        onAddChecklist = onAddChecklist,
        addButtonFocusRequester = addButtonFocusRequester
    )
}

/**
 * 單一清單分頁獨立訂閱宿主：
 * 僅收集該分頁實際需要之切片，並以 derivedStateOf 隔離 editingItemId，
 * 避免某頁進入行內編輯時連帶重組 HorizontalPager 其他預載頁。
 */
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
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val tagPool by viewModel.tagPool.collectAsStateWithLifecycle()
    val checklistTagPools by viewModel.checklistTagPools.collectAsStateWithLifecycle()
    val checklistDisplayConfigs by viewModel.checklistDisplayConfigs.collectAsStateWithLifecycle()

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
        checklistReminders.firstOrNull {
            it.itemId == null && it.scheduleKind == ReminderEntity.KIND_REMINDER
        }
    }
    val activeItemIdSet = remember(rawItems) {
        rawItems.asSequence().map { it.id }.toHashSet()
    }
    val hasAnyActiveItemReminder = remember(checklistReminders, activeItemIdSet) {
        checklistReminders.any { r ->
            r.itemId != null &&
                r.isEnabled &&
                r.scheduleKind == ReminderEntity.KIND_REMINDER &&
                r.itemId in activeItemIdSet
        }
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
            hasAnyActiveItemReminder = hasAnyActiveItemReminder,
            stableItemRemindersById = itemRemindersById,
            stableItemAutoRestoresById = itemAutoRestoresById,
            canDeleteChecklist = canDeleteChecklist,
            filterState = filterState,
            stableGlobalTagPool = stableGlobalTagPool,
            stableChecklistTagPool = stableChecklistTagPool,
            displayConfig = checklistDisplayConfig,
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

@Composable
internal fun TotalCheckSkeletonHost(
    viewModel: MainViewModel,
    coordinator: TotalCheckUiCoordinatorState,
    checklists: List<ChecklistEntity>,
    isDarkMode: Boolean,
    pendingScrollToChecklistId: Long?,
    isReadyForInput: Boolean,
    startupRevealAnim: Animatable<Float, AnimationVector1D>,
    isReducedMotionGlobal: Boolean
) {
    val density = LocalDensity.current
    val navBarInsets = WindowInsets.navigationBars
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val showUncheckedOnly by viewModel.showUncheckedOnly.collectAsStateWithLifecycle()

    val skeletonBottomPadDp = with(density) {
        (navBarInsets.getBottom(density).toFloat() + coordinator.quickBarBodyHeightHolder.value).toDp()
    }
    TotalCheckSkeletonShimmer(
        isDarkTheme = isDarkMode,
        checklists = checklists,
        itemsByChecklist = itemsByChecklist,
        showUncheckedOnly = showUncheckedOnly,
        activeChecklistId = pendingScrollToChecklistId ?: viewModel.selectedChecklistId.value,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .graphicsLayer {
                val p = startupRevealAnim.value.coerceIn(0f, 1f)
                alpha = 1f - p
                val exitScale = if (isReducedMotionGlobal) 1f else lerp(1f, 1.012f, p)
                scaleX = exitScale
                scaleY = exitScale
            }
            .then(
                if (!isReadyForInput) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            .padding(bottom = skeletonBottomPadDp)
    )
}
