package com.example.totalcheck.ui.main.input

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.R
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.TotalCheckUiCoordinatorState
import com.example.totalcheck.ui.main.speech.OfflineSpeechAvailability
import com.example.totalcheck.ui.main.speech.OfflineSpeechDiagnosticsController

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
