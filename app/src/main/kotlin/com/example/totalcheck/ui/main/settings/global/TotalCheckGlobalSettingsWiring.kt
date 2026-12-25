package com.example.totalcheck.ui.main.settings.global

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.R
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupCodec
import com.example.totalcheck.data.reminder.ReminderReliabilityStatus
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.TotalCheckUiCoordinatorState
import com.example.totalcheck.ui.main.input.ClipboardHelper
import com.example.totalcheck.ui.main.showTagUpdateOutcome
import com.example.totalcheck.ui.main.speech.OfflineSpeechAvailability
import com.example.totalcheck.ui.main.speech.OfflineSpeechDiagnosticsController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val feedbackCoordinator = coordinator.feedbackCoordinator

    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val reminderState by viewModel.reminderState.collectAsStateWithLifecycle()
    val liveUpdateState by viewModel.liveUpdateState.collectAsStateWithLifecycle()
    val selectedChecklistId by viewModel.selectedChecklistId.collectAsStateWithLifecycle()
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
        checklists = checklists,
        activeChecklistId = selectedChecklistId,
        quickAddSettings = liveUpdateState.quickAddSettings,
        onUpdateQuickAddNotification = { enabled, checklistId ->
            viewModel.updateQuickAddNotification(
                enabled = enabled,
                checklistId = checklistId,
            ) { outcome ->
                if (outcome?.didAutoDisable == true) {
                    feedbackCoordinator.showGlobalMessage(R.string.snackbar_quick_add_auto_disabled)
                }
            }
        },
        onQuickAddPermissionDenied = {
            feedbackCoordinator.showGlobalMessage(R.string.snackbar_quick_add_permission_denied)
        },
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
            val fallbackName = resources.getString(R.string.transfer_default_imported_list_name)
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
