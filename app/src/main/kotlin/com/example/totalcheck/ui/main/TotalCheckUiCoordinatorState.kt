package com.example.totalcheck.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.platform.SoftwareKeyboardController
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.tactile.KeyboardFocusVisibleController
import com.example.totalcheck.ui.main.tactile.TactileHaptics

internal class QuickInputSubmitHolder(
    var onSubmit: (() -> Unit)? = null
)

@Stable
internal class TotalCheckUiCoordinatorState(
    val snackbarHostState: SnackbarHostState,
    val globalSettingsSnackbarHostState: SnackbarHostState,
    val feedbackCoordinator: TotalCheckFeedbackCoordinator,
    val keyboardFocusController: KeyboardFocusVisibleController,
    val quickInputFocusRequester: FocusRequester,
    val addChecklistFocusRequester: FocusRequester,
    val reminderFocusRequesters: HashMap<Long, FocusRequester>,
    val renameFocusRequesters: HashMap<Long, FocusRequester>,
    val deleteFocusRequesters: HashMap<Long, FocusRequester>,
    val editingDraftHolder: EditingDraftHolder,
    val submitHolder: QuickInputSubmitHolder,
    val quickBarBodyHeightHolder: FloatValueHolder,
    val observedImeHeightHolder: FloatValueHolder,
    val inputTextState: MutableState<String>,
    val globalSettingsOpenProgress: Animatable<Float, AnimationVector1D>,
    val hardwareKeyboardFallbackAnim: Animatable<Float, AnimationVector1D>,
    val quickInputHideAnim: Animatable<Float, AnimationVector1D>,
    private val viewModel: MainViewModel,
    private val tactileHaptics: TactileHaptics,
    private val currentFocusManagerState: State<FocusManager>,
    private val currentKeyboardControllerState: State<SoftwareKeyboardController?>
) {
    var overlayState by mutableStateOf(UiOverlayState())
        private set

    var globalSettingsAnchorInRoot by mutableStateOf(Offset.Unspecified)
    var modalContent by mutableStateOf<ChecklistModalContent?>(null)
    var returnFocusRequester by mutableStateOf<FocusRequester?>(null)

    val isGlobalSettingsOpen: Boolean
        get() = overlayState.isGlobalSettingsOpen

    val isGlobalSettingsMounted: Boolean
        get() = overlayState.isGlobalSettingsMounted

    val isModalOpen: Boolean
        get() = overlayState.isModalOpen

    val modalSessionKey: Int
        get() = overlayState.modalSessionKey

    val editingItemId: Long?
        get() = overlayState.editingItemId

    var suppressMainImeUntilClosed: Boolean
        get() = overlayState.suppressMainImeUntilClosed
        set(value) {
            overlayState = UiOverlayStateMachine.setSuppressMainImeUntilClosed(overlayState, value)
        }

    val isTabInlineRenameActive: Boolean
        get() = overlayState.isTabInlineRenameActive

    val openSettingsChecklistIds: Set<Long>
        get() = overlayState.openSettingsChecklistIds

    val settingsFocusedInputCount: Int
        get() = overlayState.settingsFocusedInputCount

    var isSettingsImeOpen: Boolean
        get() = overlayState.isSettingsImeOpen
        set(value) {
            overlayState = UiOverlayStateMachine.setSettingsImeOpen(overlayState, value)
        }

    val isModalPresent: Boolean
        get() = overlayState.isModalPresent || modalContent != null

    val isSettingsTextInputFocused: Boolean
        get() = overlayState.isSettingsTextInputFocused

    // 由 rememberTotalCheckUiCoordinatorState 注入零重組 provider 與穩定 callback
    lateinit var progressCollapseFractionProvider: () -> Float
    lateinit var observedImeHeightPxProvider: () -> Float
    lateinit var bottomOverlayInsetPxProvider: () -> Float
    lateinit var baseBottomOverlayInsetPxProvider: () -> Float
    lateinit var shouldFreezeQuickBarImeProvider: () -> Boolean
    lateinit var quickInputHideProgressProvider: () -> Float
    lateinit var settingsRotationProgressProvider: () -> Float
    lateinit var isTabInlineRenameActiveState: State<Boolean>
    lateinit var openSettingsChecklistIdsState: State<Set<Long>>
    lateinit var onExportChecklistJsonFileStable: (Long) -> Unit
    lateinit var triggerReminderLongPress: (Long, Long?, Boolean) -> Unit

    val commitActiveInlineEdit: () -> Unit = {
        val result = UiOverlayStateMachine.commitActiveInlineEdit(overlayState)
        if (result.hadActiveEdit) {
            result.renameTarget?.let { (id, trimmed) ->
                viewModel.renameItem(id, trimmed)
            }
            overlayState = result.nextState
            editingDraftHolder.text = ""
            currentKeyboardControllerState.value?.hide()
            currentFocusManagerState.value.clearFocus()
        }
    }

    val onStartInlineEditStable: (Long, String) -> Unit = { itemId, label ->
        editingDraftHolder.text = label
        overlayState = UiOverlayStateMachine.startInlineEdit(overlayState, itemId, label)
    }

    val onEditDraftChangedStable: (Long, String) -> Unit = { itemId, draft ->
        if (overlayState.editingItemId == itemId) {
            editingDraftHolder.text = draft
            overlayState = UiOverlayStateMachine.updateEditDraft(overlayState, itemId, draft)
        }
    }

    val onConfirmInlineEditStable: (Long, String) -> Unit = { itemId, newLabel ->
        val result = UiOverlayStateMachine.confirmInlineEdit(overlayState, itemId, newLabel)
        result.renameTarget?.let { (id, trimmed) ->
            viewModel.renameItem(id, trimmed)
        }
        overlayState = result.nextState
        editingDraftHolder.text = ""
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
        tactileHaptics.performUiToggle()
    }

    val onCommitActiveInlineEditStable: () -> Unit = {
        val result = UiOverlayStateMachine.commitActiveInlineEdit(overlayState)
        if (result.hadActiveEdit) {
            result.renameTarget?.let { (id, trimmed) ->
                viewModel.renameItem(id, trimmed)
            }
            overlayState = result.nextState
            editingDraftHolder.text = ""
            currentKeyboardControllerState.value?.hide()
            currentFocusManagerState.value.clearFocus()
            tactileHaptics.performUiToggle()
        }
    }

    val onCancelInlineEditStable: () -> Unit = {
        overlayState = UiOverlayStateMachine.cancelInlineEdit(overlayState)
        editingDraftHolder.text = ""
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
    }

    val onFinishEditForArchiveStable: () -> Unit = {
        overlayState = UiOverlayStateMachine.finishEditForArchive(overlayState)
        editingDraftHolder.text = ""
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
    }

    val onClearEditingIfMatchesStable: (Long) -> Unit = { itemId ->
        val next = UiOverlayStateMachine.clearEditingIfMatches(overlayState, itemId)
        if (next !== overlayState) {
            overlayState = next
            editingDraftHolder.text = ""
        }
    }

    val onOpenModalStable: (ChecklistModalContent, FocusRequester?) -> Unit = { content, trigger ->
        openModal(content, trigger)
    }

    val onSettingsTextInputFocusChangedStable: (Boolean) -> Unit = { focused ->
        overlayState = UiOverlayStateMachine.onSettingsTextInputFocusChanged(overlayState, focused)
    }

    val onInlineRenameActiveChangedStable: (Boolean) -> Unit = { active ->
        overlayState = UiOverlayStateMachine.onTabInlineRenameActiveChanged(overlayState, active)
    }

    val onOpenGlobalSettingsStable: (Offset) -> Unit = { origin ->
        val result = UiOverlayStateMachine.openGlobalSettings(overlayState)
        if (result.hadActiveEdit) {
            result.renameTarget?.let { (id, trimmed) ->
                viewModel.renameItem(id, trimmed)
            }
            editingDraftHolder.text = ""
        }
        overlayState = result.nextState
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
        if (origin.isSpecified) {
            globalSettingsAnchorInRoot = origin
        }
    }

    val onOpenLiveUpdateDiagnosticsStable: () -> Unit = {
        openModal(ChecklistModalContent.LiveUpdateDiagnostics, null)
    }

    fun openModal(content: ChecklistModalContent, triggerFocus: FocusRequester?) {
        val result = UiOverlayStateMachine.openModal(overlayState)
        if (result.hadActiveEdit) {
            result.renameTarget?.let { (id, trimmed) ->
                viewModel.renameItem(id, trimmed)
            }
            editingDraftHolder.text = ""
            currentKeyboardControllerState.value?.hide()
            currentFocusManagerState.value.clearFocus()
        }
        overlayState = result.nextState
        modalContent = content
        returnFocusRequester = triggerFocus
    }

    fun closeModal(restoreFocus: Boolean) {
        overlayState = UiOverlayStateMachine.closeModal(overlayState)
        if (restoreFocus && keyboardFocusController.isKeyboardFocusVisible) {
            runCatching { returnFocusRequester?.requestFocus() }
        } else {
            currentFocusManagerState.value.clearFocus()
        }
    }

    fun onModalExited() {
        val next = UiOverlayStateMachine.onModalExited(overlayState)
        overlayState = next
        if (!next.isModalOpen) {
            modalContent = null
            returnFocusRequester = null
        }
    }

    fun requestCloseGlobalSettings() {
        overlayState = UiOverlayStateMachine.requestCloseGlobalSettings(overlayState)
    }

    fun onGlobalSettingsExited() {
        overlayState = UiOverlayStateMachine.onGlobalSettingsExited(overlayState)
    }

    fun onChecklistSettingsPanelOpenChanged(checklistId: Long, open: Boolean) {
        overlayState = UiOverlayStateMachine.onChecklistSettingsPanelOpenChanged(
            state = overlayState,
            checklistId = checklistId,
            open = open,
        )
    }

    fun pruneRemovedChecklistSettings(validIds: Set<Long>) {
        overlayState = UiOverlayStateMachine.pruneRemovedChecklistSettings(overlayState, validIds)
    }

    suspend fun focusQuickInputForAutoAdd() {
        overlayState = UiOverlayStateMachine.prepareFocusQuickInputForAutoAdd(overlayState)
        editingDraftHolder.text = ""
        quickInputHideAnim.snapTo(0f)
        withFrameNanos { }
        quickInputFocusRequester.requestFocus()
        currentKeyboardControllerState.value?.show()
    }
}
