package com.example.totalcheck.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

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
    var isGlobalSettingsOpen by mutableStateOf(false)
    var isGlobalSettingsMounted by mutableStateOf(false)
    var globalSettingsAnchorInRoot by mutableStateOf(Offset.Unspecified)

    var modalContent by mutableStateOf<ChecklistModalContent?>(null)
    var isModalOpen by mutableStateOf(false)
    var modalSessionKey by mutableIntStateOf(0)
    var returnFocusRequester by mutableStateOf<FocusRequester?>(null)

    var editingItemId by mutableStateOf<Long?>(null)
    var suppressMainImeUntilClosed by mutableStateOf(false)

    var isTabInlineRenameActive by mutableStateOf(false)
    var openSettingsChecklistIds by mutableStateOf<Set<Long>>(emptySet())
    var settingsFocusedInputCount by mutableIntStateOf(0)
    var isSettingsImeOpen by mutableStateOf(false)

    val isModalPresent: Boolean
        get() = isModalOpen || modalContent != null || isGlobalSettingsOpen || isGlobalSettingsMounted

    val isSettingsTextInputFocused: Boolean
        get() = settingsFocusedInputCount > 0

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
        val currentEditId = editingItemId
        if (currentEditId != null) {
            val trimmed = editingDraftHolder.text.trim()
            if (trimmed.isNotEmpty()) {
                viewModel.renameItem(currentEditId, trimmed)
            }
            editingItemId = null
            editingDraftHolder.text = ""
            currentKeyboardControllerState.value?.hide()
            currentFocusManagerState.value.clearFocus()
        }
    }

    val onStartInlineEditStable: (Long, String) -> Unit = { itemId, label ->
        editingDraftHolder.text = label
        editingItemId = itemId
    }

    val onEditDraftChangedStable: (Long, String) -> Unit = { itemId, draft ->
        if (editingItemId == itemId) {
            editingDraftHolder.text = draft
        }
    }

    val onConfirmInlineEditStable: (Long, String) -> Unit = { itemId, newLabel ->
        val trimmed = newLabel.trim()
        if (trimmed.isNotEmpty()) {
            viewModel.renameItem(itemId, trimmed)
        }
        editingItemId = null
        editingDraftHolder.text = ""
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
        tactileHaptics.performUiToggle()
    }

    val onCommitActiveInlineEditStable: () -> Unit = {
        val currentEditId = editingItemId
        if (currentEditId != null) {
            val trimmed = editingDraftHolder.text.trim()
            if (trimmed.isNotEmpty()) {
                viewModel.renameItem(currentEditId, trimmed)
            }
            editingItemId = null
            editingDraftHolder.text = ""
            currentKeyboardControllerState.value?.hide()
            currentFocusManagerState.value.clearFocus()
            tactileHaptics.performUiToggle()
        }
    }

    val onCancelInlineEditStable: () -> Unit = {
        editingItemId = null
        editingDraftHolder.text = ""
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
    }

    val onFinishEditForArchiveStable: () -> Unit = {
        suppressMainImeUntilClosed = true
        editingItemId = null
        editingDraftHolder.text = ""
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
    }

    val onClearEditingIfMatchesStable: (Long) -> Unit = { itemId ->
        if (editingItemId == itemId) {
            editingItemId = null
            editingDraftHolder.text = ""
        }
    }

    val onOpenModalStable: (ChecklistModalContent, FocusRequester?) -> Unit = { content, trigger ->
        openModal(content, trigger)
    }

    val onSettingsTextInputFocusChangedStable: (Boolean) -> Unit = { focused ->
        settingsFocusedInputCount = if (focused) {
            settingsFocusedInputCount + 1
        } else {
            (settingsFocusedInputCount - 1).coerceAtLeast(0)
        }
    }

    val onInlineRenameActiveChangedStable: (Boolean) -> Unit = { active ->
        isTabInlineRenameActive = active
    }

    val onOpenGlobalSettingsStable: (Offset) -> Unit = { origin ->
        commitActiveInlineEdit()
        suppressMainImeUntilClosed = true
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
        if (origin.isSpecified) {
            globalSettingsAnchorInRoot = origin
        }
        isGlobalSettingsMounted = true
        isGlobalSettingsOpen = true
    }

    fun openModal(content: ChecklistModalContent, triggerFocus: FocusRequester?) {
        commitActiveInlineEdit()
        suppressMainImeUntilClosed = true
        modalSessionKey += 1
        modalContent = content
        returnFocusRequester = triggerFocus
        isModalOpen = true
    }

    fun closeModal(restoreFocus: Boolean) {
        suppressMainImeUntilClosed = true
        isModalOpen = false
        if (restoreFocus && keyboardFocusController.isKeyboardFocusVisible) {
            runCatching { returnFocusRequester?.requestFocus() }
        } else {
            currentFocusManagerState.value.clearFocus()
        }
    }

    fun onModalExited() {
        if (!isModalOpen) {
            modalContent = null
            returnFocusRequester = null
        }
    }

    fun requestCloseGlobalSettings() {
        suppressMainImeUntilClosed = true
        isGlobalSettingsOpen = false
    }

    fun onGlobalSettingsExited() {
        if (!isGlobalSettingsOpen) {
            isGlobalSettingsMounted = false
        }
    }

    fun onChecklistSettingsPanelOpenChanged(checklistId: Long, open: Boolean) {
        openSettingsChecklistIds = if (open) {
            openSettingsChecklistIds + checklistId
        } else {
            openSettingsChecklistIds - checklistId
        }
    }

    fun pruneRemovedChecklistSettings(validIds: Set<Long>) {
        if (openSettingsChecklistIds.any { it !in validIds }) {
            openSettingsChecklistIds = openSettingsChecklistIds
                .filterTo(mutableSetOf()) { it in validIds }
        }
    }

    suspend fun focusQuickInputForAutoAdd() {
        editingItemId = null
        editingDraftHolder.text = ""
        suppressMainImeUntilClosed = false
        quickInputHideAnim.snapTo(0f)
        withFrameNanos { }
        quickInputFocusRequester.requestFocus()
        currentKeyboardControllerState.value?.show()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberTotalCheckUiCoordinatorState(
    viewModel: MainViewModel,
    activeChecklistId: Long?,
    tactileHaptics: TactileHaptics
): TotalCheckUiCoordinatorState {
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val isReducedMotionGlobal = LocalReducedMotion.current

    val currentFocusManagerState = rememberUpdatedState(focusManager)
    val currentKeyboardControllerState = rememberUpdatedState(softwareKeyboardController)
    val currentContextState = rememberUpdatedState(context)

    val globalSettingsSnackbarHostState = remember { SnackbarHostState() }
    val snackbarHostState = remember { SnackbarHostState() }
    val feedbackCoordinator = rememberTotalCheckFeedbackCoordinator(
        mainHostState = snackbarHostState,
        globalSettingsHostState = globalSettingsSnackbarHostState,
        scope = scope,
        context = context,
        onUndoHaptic = { tactileHaptics.performUiToggle() }
    )

    val defaultImeHeightPx = with(density) { 260.dp.toPx() }
    val minImeCalibrateHeightPx = with(density) { 120.dp.toPx() }
    val minImeSpanPx = with(density) { 140.dp.toPx() }.coerceAtLeast(1f)
    val defaultQuickBarHeightPx = with(density) { 76.dp.toPx() }

    val globalSettingsOpenProgress = remember { Animatable(0f) }
    val hardwareKeyboardFallbackAnim = remember { Animatable(0f) }
    val quickInputHideAnim = remember { Animatable(0f) }
    val observedImeHeightHolder = remember(density) { FloatValueHolder(defaultImeHeightPx) }
    val quickBarBodyHeightHolder = remember { FloatValueHolder(defaultQuickBarHeightPx) }

    val coordinator = remember(
        viewModel,
        tactileHaptics,
        feedbackCoordinator,
        observedImeHeightHolder
    ) {
        TotalCheckUiCoordinatorState(
            snackbarHostState = snackbarHostState,
            globalSettingsSnackbarHostState = globalSettingsSnackbarHostState,
            feedbackCoordinator = feedbackCoordinator,
            keyboardFocusController = KeyboardFocusVisibleController(),
            quickInputFocusRequester = FocusRequester(),
            addChecklistFocusRequester = FocusRequester(),
            reminderFocusRequesters = HashMap(),
            renameFocusRequesters = HashMap(),
            deleteFocusRequesters = HashMap(),
            editingDraftHolder = EditingDraftHolder(),
            submitHolder = QuickInputSubmitHolder(),
            quickBarBodyHeightHolder = quickBarBodyHeightHolder,
            observedImeHeightHolder = observedImeHeightHolder,
            inputTextState = mutableStateOf(""),
            globalSettingsOpenProgress = globalSettingsOpenProgress,
            hardwareKeyboardFallbackAnim = hardwareKeyboardFallbackAnim,
            quickInputHideAnim = quickInputHideAnim,
            viewModel = viewModel,
            tactileHaptics = tactileHaptics,
            currentFocusManagerState = currentFocusManagerState,
            currentKeyboardControllerState = currentKeyboardControllerState
        )
    }

    var previousEditingItemId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(coordinator.editingItemId) {
        if (previousEditingItemId != null && coordinator.editingItemId == null) {
            currentFocusManagerState.value.clearFocus()
        } else if (coordinator.editingItemId != null) {
            coordinator.suppressMainImeUntilClosed = false
        }
        previousEditingItemId = coordinator.editingItemId
    }

    var pendingExportJsonPayload by remember { mutableStateOf<String?>(null) }
    val exportJsonFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = pendingExportJsonPayload
        pendingExportJsonPayload = null
        if (uri == null || payload == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    currentContextState.value.contentResolver.openOutputStream(uri)
                        ?.bufferedWriter(Charsets.UTF_8)
                        ?.use { writer -> writer.write(payload) }
                        ?: error("Cannot open output stream")
                }.isSuccess
            }
            feedbackCoordinator.showMessage(
                if (saved) {
                    R.string.snackbar_transfer_saved_json_file
                } else {
                    R.string.snackbar_transfer_save_json_failed
                }
            )
        }
    }
    val onExportChecklistJsonFileStable: (Long) -> Unit = remember(viewModel, exportJsonFileLauncher) {
        { checklistId ->
            val export = viewModel.buildChecklistFullJsonExport(checklistId)
            if (export != null) {
                pendingExportJsonPayload = export.second
                exportJsonFileLauncher.launch(export.first)
            }
        }
    }

    var pendingQuickReminderAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val quickReminderPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val action = pendingQuickReminderAction
        pendingQuickReminderAction = null
        action?.invoke()
    }
    val triggerReminderLongPressStable: (Long, Long?, Boolean) -> Unit = remember(
        viewModel,
        coordinator,
        tactileHaptics,
        feedbackCoordinator,
        quickReminderPermissionLauncher
    ) {
        { checklistId, itemId, hasActiveEnabledReminder ->
            coordinator.commitActiveInlineEdit()
            tactileHaptics.performHoldChargeComplete()
            val executeLongPress: () -> Unit = {
                viewModel.handleReminderLongPress(
                    checklistId = checklistId,
                    itemId = itemId
                ) { result ->
                    feedbackCoordinator.showReminderLongPressResult(
                        outcome = result.outcome,
                        reminder = result.reminder,
                        onUndo = { viewModel.undoReminderLongPress(result) }
                    )
                }
            }
            if (
                !hasActiveEnabledReminder &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    currentContextState.value,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingQuickReminderAction = executeLongPress
                quickReminderPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                executeLongPress()
            }
        }
    }

    BackHandler(enabled = coordinator.editingItemId != null) {
        coordinator.commitActiveInlineEdit()
        currentKeyboardControllerState.value?.hide()
        currentFocusManagerState.value.clearFocus()
    }

    val isActiveChecklistSettingsOpen = activeChecklistId != null &&
        activeChecklistId in coordinator.openSettingsChecklistIds
    val isSettingsTextInputFocused = coordinator.isSettingsTextInputFocused
    val isSettingsEditingText = isActiveChecklistSettingsOpen &&
        (isSettingsTextInputFocused || coordinator.isSettingsImeOpen)
    // 嚴守 ADR-05：頁籤改名或目前作用中清單設定面板展開期間，主資訊卡維持凍結不塌縮
    val isHeaderOrCardInputActive = coordinator.isTabInlineRenameActive || isActiveChecklistSettingsOpen

    val imeInsets = WindowInsets.ime
    val imeAnimationTargetInsets = WindowInsets.imeAnimationTarget
    val navBarInsets = WindowInsets.navigationBars
    val isImeVisible = WindowInsets.isImeVisible
    val isImeVisibleState = rememberUpdatedState(isImeVisible)
    val isInlineEditingState = rememberUpdatedState(coordinator.editingItemId != null)
    val isModalPresent = coordinator.isModalPresent
    val shouldFreezeMainIme = isModalPresent || coordinator.suppressMainImeUntilClosed || isHeaderOrCardInputActive
    val shouldFreezeMainImeState = rememberUpdatedState(shouldFreezeMainIme)
    val shouldFreezeQuickBarIme = isModalPresent ||
        coordinator.suppressMainImeUntilClosed ||
        coordinator.isTabInlineRenameActive ||
        isSettingsEditingText
    val shouldFreezeQuickBarImeState = rememberUpdatedState(shouldFreezeQuickBarIme)
    val isModalPresentState = rememberUpdatedState(isModalPresent)
    val isTabInlineRenameActiveState = rememberUpdatedState(coordinator.isTabInlineRenameActive)
    val openSettingsChecklistIdsState = rememberUpdatedState(coordinator.openSettingsChecklistIds)
    val isSettingsTextInputFocusedState = rememberUpdatedState(isSettingsTextInputFocused)
    val isSettingsImeOpenState = rememberUpdatedState(coordinator.isSettingsImeOpen)

    // 切換作用中清單時主動清除前頁設定面板殘留之文字焦點，確保跨頁絕不互卡
    LaunchedEffect(activeChecklistId) {
        if (coordinator.settingsFocusedInputCount > 0) {
            currentKeyboardControllerState.value?.hide()
            currentFocusManagerState.value.clearFocus()
        }
        coordinator.isSettingsImeOpen = false
    }

    // 狀態機 1：設定面板文字編輯專屬 IME 監聽（軟鍵盤收合歸零時立即清除焦點並恢復底部快速輸入列）
    LaunchedEffect(isActiveChecklistSettingsOpen, density) {
        if (!isActiveChecklistSettingsOpen) {
            coordinator.isSettingsImeOpen = false
            return@LaunchedEffect
        }
        var seenImeOpenForSettings = false
        val openThresholdPx = with(density) { 40.dp.toPx() }
        val closeThresholdPx = with(density) { 4.dp.toPx() }
        snapshotFlow {
            val imeBottom = imeInsets.getBottom(density).toFloat()
            val navBottom = navBarInsets.getBottom(density).toFloat()
            val imeExtra = (imeBottom - navBottom).coerceAtLeast(0f)
            Triple(imeExtra, isImeVisibleState.value, isSettingsTextInputFocusedState.value)
        }.collect { (imeExtra, imeVisible, settingsFocused) ->
            if (isModalPresentState.value) {
                seenImeOpenForSettings = false
                coordinator.isSettingsImeOpen = false
                return@collect
            }
            if (settingsFocused && imeExtra > openThresholdPx && imeVisible) {
                seenImeOpenForSettings = true
                coordinator.isSettingsImeOpen = true
            } else if (seenImeOpenForSettings && imeExtra <= closeThresholdPx && !imeVisible) {
                seenImeOpenForSettings = false
                coordinator.isSettingsImeOpen = false
                if (isSettingsTextInputFocusedState.value) {
                    currentFocusManagerState.value.clearFocus()
                }
            }
        }
    }

    // 狀態機 2：彈窗關閉或編輯封存離場後自動解除主畫面 IME 凍結（最多 320ms）
    LaunchedEffect(isModalPresent, coordinator.suppressMainImeUntilClosed) {
        if (!isModalPresent && coordinator.suppressMainImeUntilClosed) {
            val startMs = SystemClock.uptimeMillis()
            val closeThresholdPx = with(density) { 4.dp.roundToPx() }
            while (coordinator.suppressMainImeUntilClosed && SystemClock.uptimeMillis() - startMs < 320L) {
                val imeExtra = (imeInsets.getBottom(density) - navBarInsets.getBottom(density)).coerceAtLeast(0)
                if (imeExtra <= closeThresholdPx && !isImeVisibleState.value) break
                withFrameNanos { }
            }
            coordinator.suppressMainImeUntilClosed = false
        }
    }

    // 狀態機 3：單項原地重命名專屬 IME 監聽（優先 imeAnimationTarget 歸零第 1 幀即儲存，含 180ms 焦點轉移寬限）
    LaunchedEffect(coordinator.editingItemId) {
        val currentEditId = coordinator.editingItemId ?: return@LaunchedEffect
        val openThresholdPx = with(density) { 40.dp.toPx() }
        val closeThresholdPx = with(density) { 8.dp.toPx() }
        val focusTransferGraceMs = 180L
        val enterUptimeMs = SystemClock.uptimeMillis()

        val initialNavBottom = navBarInsets.getBottom(density).toFloat()
        val initialImeExtra = (imeInsets.getBottom(density).toFloat() - initialNavBottom).coerceAtLeast(0f)
        val initialTargetExtra = (imeAnimationTargetInsets.getBottom(density).toFloat() - initialNavBottom)
            .coerceAtLeast(0f)
        val imeWasOpenOnEnter = isImeVisibleState.value ||
            initialImeExtra > openThresholdPx ||
            initialTargetExtra > openThresholdPx

        var hasSeenImeOpen = imeWasOpenOnEnter
        var sawNonZeroTarget = initialTargetExtra > openThresholdPx

        snapshotFlow {
            val navBottom = navBarInsets.getBottom(density).toFloat()
            val imeExtra = (imeInsets.getBottom(density).toFloat() - navBottom).coerceAtLeast(0f)
            val targetExtra = (imeAnimationTargetInsets.getBottom(density).toFloat() - navBottom)
                .coerceAtLeast(0f)
            Triple(imeExtra, targetExtra, isImeVisibleState.value)
        }.collect { (imeExtra, targetExtra, imeVisible) ->
            if (isModalPresentState.value) return@collect
            if (targetExtra > openThresholdPx) {
                sawNonZeroTarget = true
            }
            val isOpeningOrOpen = (imeVisible && imeExtra > openThresholdPx) || targetExtra > openThresholdPx
            if (isOpeningOrOpen) {
                hasSeenImeOpen = true
            } else if (hasSeenImeOpen) {
                val elapsedMs = SystemClock.uptimeMillis() - enterUptimeMs
                if (imeWasOpenOnEnter && elapsedMs < focusTransferGraceMs) {
                    return@collect
                }
                val isGenuineDismiss = if (sawNonZeroTarget) {
                    targetExtra <= closeThresholdPx || (!imeVisible && imeExtra <= closeThresholdPx)
                } else {
                    !imeVisible
                }
                if (isGenuineDismiss) {
                    hasSeenImeOpen = false
                    if (coordinator.editingItemId == currentEditId) {
                        coordinator.commitActiveInlineEdit()
                        currentFocusManagerState.value.clearFocus()
                    }
                }
            }
        }
    }

    // 狀態機 4：底部新增項目導覽列專屬 IME 監聽（平滑收合到底部後才清除焦點）
    LaunchedEffect(density) {
        var wasQuickInputImeOpen = false
        val openThresholdPx = with(density) { 40.dp.toPx() }
        snapshotFlow {
            val imeBottom = imeInsets.getBottom(density).toFloat()
            val navBottom = navBarInsets.getBottom(density).toFloat()
            val imeExtra = (imeBottom - navBottom).coerceAtLeast(0f)
            imeExtra to isImeVisibleState.value
        }.collect { (imeExtra, imeVisible) ->
            if (
                isModalPresentState.value ||
                coordinator.editingItemId != null ||
                isTabInlineRenameActiveState.value ||
                isSettingsTextInputFocusedState.value ||
                isSettingsImeOpenState.value
            ) {
                wasQuickInputImeOpen = false
                return@collect
            }
            if (coordinator.suppressMainImeUntilClosed) {
                if (imeExtra <= 4f && !imeVisible) {
                    coordinator.suppressMainImeUntilClosed = false
                }
                wasQuickInputImeOpen = false
                return@collect
            }
            if (imeExtra > openThresholdPx && imeVisible) {
                wasQuickInputImeOpen = true
            } else if (wasQuickInputImeOpen && imeExtra <= 4f && !imeVisible) {
                wasQuickInputImeOpen = false
                currentFocusManagerState.value.clearFocus()
            }
        }
    }

    // 狀態機 5：動態校準實際軟鍵盤高度（Android 11+ 以 imeAnimationTarget 首幀鎖定終點）
    LaunchedEffect(density) {
        var lastStableCandidate = 0f
        var candidateSinceMs = 0L
        snapshotFlow {
            val navBottom = navBarInsets.getBottom(density).toFloat()
            val imeExtra = (imeInsets.getBottom(density).toFloat() - navBottom).coerceAtLeast(0f)
            val targetExtra = (imeAnimationTargetInsets.getBottom(density).toFloat() - navBottom)
                .coerceAtLeast(0f)
            Triple(imeExtra, targetExtra, isImeVisibleState.value)
        }.collect { (imeExtra, targetExtra, imeVisible) ->
            if (targetExtra > minImeCalibrateHeightPx) {
                if (abs(observedImeHeightHolder.value - targetExtra) > 2f) {
                    observedImeHeightHolder.value = targetExtra
                }
                lastStableCandidate = targetExtra
                candidateSinceMs = SystemClock.uptimeMillis()
            } else if (imeVisible && imeExtra > minImeCalibrateHeightPx) {
                if (imeExtra > observedImeHeightHolder.value) {
                    observedImeHeightHolder.value = imeExtra
                    lastStableCandidate = imeExtra
                    candidateSinceMs = SystemClock.uptimeMillis()
                } else {
                    val now = SystemClock.uptimeMillis()
                    if (abs(imeExtra - lastStableCandidate) > 2f) {
                        lastStableCandidate = imeExtra
                        candidateSinceMs = now
                    } else if (now - candidateSinceMs >= 120L && imeExtra < observedImeHeightHolder.value - 8f) {
                        observedImeHeightHolder.value = imeExtra
                    }
                }
            }
        }
    }

    // 外接實體鍵盤備援：220ms 內無軟鍵盤彈出時才收合資訊卡
    val isInlineEditingActive = coordinator.editingItemId != null
    LaunchedEffect(isInlineEditingActive, isReducedMotionGlobal) {
        if (!isInlineEditingActive) {
            if (hardwareKeyboardFallbackAnim.value > 0.001f) {
                if (isReducedMotionGlobal) {
                    hardwareKeyboardFallbackAnim.snapTo(0f)
                } else {
                    hardwareKeyboardFallbackAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }
            return@LaunchedEffect
        }
        val softImeActiveThresholdPx = with(density) { 24.dp.toPx() }
        delay(220L)
        val liveImeExtra = (imeInsets.getBottom(density) - navBarInsets.getBottom(density))
            .coerceAtLeast(0).toFloat()
        if (liveImeExtra < softImeActiveThresholdPx && !isImeVisibleState.value) {
            if (isReducedMotionGlobal) {
                hardwareKeyboardFallbackAnim.snapTo(1f)
            } else {
                hardwareKeyboardFallbackAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    // 底部快速輸入列隱藏／重現彈簧
    val shouldHideQuickInput = coordinator.editingItemId != null ||
        coordinator.isTabInlineRenameActive ||
        isSettingsEditingText
    LaunchedEffect(shouldHideQuickInput, isReducedMotionGlobal) {
        val target = if (shouldHideQuickInput) 1f else 0f
        if (isReducedMotionGlobal) {
            quickInputHideAnim.snapTo(target)
        } else {
            quickInputHideAnim.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f, visibilityThreshold = 0.002f)
            )
        }
    }

    val progressCollapseFractionProvider: () -> Float = remember(
        imeInsets,
        navBarInsets,
        density,
        minImeSpanPx,
        observedImeHeightHolder,
        hardwareKeyboardFallbackAnim,
        shouldFreezeMainImeState
    ) {
        {
            val imeFraction = if (shouldFreezeMainImeState.value) {
                0f
            } else {
                val imePx = imeInsets.getBottom(density).toFloat()
                val navPx = navBarInsets.getBottom(density).toFloat()
                val imeExtra = (imePx - navPx).coerceAtLeast(0f)
                val spanPx = observedImeHeightHolder.value.coerceAtLeast(minImeSpanPx)
                (imeExtra / spanPx).coerceIn(0f, 1f)
            }
            val fallback = if (imeFraction > 0.05f) 0f else hardwareKeyboardFallbackAnim.value.coerceIn(0f, 1f)
            maxOf(fallback, imeFraction)
        }
    }

    val observedImeHeightPxProvider: () -> Float = remember(observedImeHeightHolder) {
        { observedImeHeightHolder.value }
    }

    val bottomOverlayInsetPxProvider: () -> Float = remember(
        imeInsets,
        navBarInsets,
        density,
        quickBarBodyHeightHolder,
        quickInputHideAnim,
        shouldFreezeQuickBarImeState,
        isInlineEditingState
    ) {
        {
            val navPx = navBarInsets.getBottom(density).toFloat()
            val imePx = if (shouldFreezeQuickBarImeState.value) {
                0f
            } else {
                imeInsets.getBottom(density).toFloat()
            }
            if (isInlineEditingState.value) {
                // 進入單項行內編輯時底部留白絕不先掉回 navPx 再被鍵盤頂起，維持單調不墜落
                maxOf(imePx, navPx + quickBarBodyHeightHolder.value)
            } else {
                val visibleQuickBarPx = quickBarBodyHeightHolder.value * (1f - quickInputHideAnim.value.coerceIn(0f, 1f))
                maxOf(imePx, navPx) + visibleQuickBarPx
            }
        }
    }

    val baseBottomOverlayInsetPxProvider: () -> Float = remember(
        navBarInsets,
        density,
        quickBarBodyHeightHolder
    ) {
        {
            navBarInsets.getBottom(density).toFloat() + quickBarBodyHeightHolder.value
        }
    }

    val shouldFreezeQuickBarImeProvider: () -> Boolean = remember(shouldFreezeQuickBarImeState) {
        { shouldFreezeQuickBarImeState.value }
    }

    val quickInputHideProgressProvider: () -> Float = remember(quickInputHideAnim) {
        { quickInputHideAnim.value }
    }

    val settingsRotationProgressProvider: () -> Float = remember(globalSettingsOpenProgress) {
        { globalSettingsOpenProgress.value }
    }

    coordinator.progressCollapseFractionProvider = progressCollapseFractionProvider
    coordinator.observedImeHeightPxProvider = observedImeHeightPxProvider
    coordinator.bottomOverlayInsetPxProvider = bottomOverlayInsetPxProvider
    coordinator.baseBottomOverlayInsetPxProvider = baseBottomOverlayInsetPxProvider
    coordinator.shouldFreezeQuickBarImeProvider = shouldFreezeQuickBarImeProvider
    coordinator.quickInputHideProgressProvider = quickInputHideProgressProvider
    coordinator.settingsRotationProgressProvider = settingsRotationProgressProvider
    coordinator.isTabInlineRenameActiveState = isTabInlineRenameActiveState
    coordinator.openSettingsChecklistIdsState = openSettingsChecklistIdsState
    coordinator.onExportChecklistJsonFileStable = onExportChecklistJsonFileStable
    coordinator.triggerReminderLongPress = triggerReminderLongPressStable

    return coordinator
}
