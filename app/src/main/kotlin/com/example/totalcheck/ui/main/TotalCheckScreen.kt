package com.example.totalcheck.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupCodec
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TotalCheckScreen(
    viewModel: MainViewModel,
    onToggleTheme: (originInRoot: Offset) -> Unit,
    onToggleDynamicColor: (originInRoot: Offset) -> Unit,
    onPreCaptureTheme: () -> Unit,
    onCancelPreCaptureTheme: () -> Unit,
    isThemeTransitioning: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()
    val tactileSounds = rememberTactileSounds()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val isReducedMotionGlobal = LocalReducedMotion.current

    val checklists by viewModel.checklists.collectAsStateWithLifecycle()
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val archivedItemsByChecklist by viewModel.archivedItemsByChecklist.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val pendingScrollToChecklistId by viewModel.pendingScrollToChecklistId.collectAsStateWithLifecycle()
    val pendingAutoFocusInput by viewModel.pendingAutoFocusInput.collectAsStateWithLifecycle()
    val themeConfig by viewModel.themeConfig.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val hapticSettings by viewModel.hapticSettings.collectAsStateWithLifecycle()
    val soundSettings by viewModel.soundSettings.collectAsStateWithLifecycle()
    val voiceInputSettings by viewModel.voiceInputSettings.collectAsStateWithLifecycle()
    val isDarkMode = themeConfig?.isDarkMode ?: true
    val useDynamicColor = themeConfig?.useDynamicColor ?: false
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val tagPool by viewModel.tagPool.collectAsStateWithLifecycle()
    val checklistTagPools by viewModel.checklistTagPools.collectAsStateWithLifecycle()
    val checklistDisplayConfigs by viewModel.checklistDisplayConfigs.collectAsStateWithLifecycle()
    val selectedChecklistId by viewModel.selectedChecklistId.collectAsStateWithLifecycle()
    val showUncheckedOnly = filterState.showUncheckedOnly
    val isStartupLoading by viewModel.isStartupLoading.collectAsStateWithLifecycle()

    var isGlobalSettingsOpen by remember { mutableStateOf(false) }
    var isGlobalSettingsMounted by remember { mutableStateOf(false) }
    var globalSettingsAnchorInRoot by remember { mutableStateOf(Offset.Unspecified) }
    val globalSettingsOpenProgress = remember { Animatable(0f) }
    val globalSettingsSnackbarHostState = remember { SnackbarHostState() }
    val snackbarHostState = remember { SnackbarHostState() }
    val feedbackCoordinator = rememberTotalCheckFeedbackCoordinator(
        mainHostState = snackbarHostState,
        globalSettingsHostState = globalSettingsSnackbarHostState,
        scope = scope,
        context = context,
        onUndoHaptic = { tactileHaptics.performUiToggle() }
    )

    val inputTextState = remember { mutableStateOf("") }
    var modalContent by remember { mutableStateOf<ChecklistModalContent?>(null) }
    var isModalOpen by remember { mutableStateOf(false) }
    var modalSessionKey by remember { mutableIntStateOf(0) }
    var returnFocusRequester by remember { mutableStateOf<FocusRequester?>(null) }
    val quickInputFocusRequester = remember { FocusRequester() }
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val addChecklistFocusRequester = remember { FocusRequester() }
    val reminderFocusRequesters = remember { HashMap<Long, FocusRequester>() }
    val renameFocusRequesters = remember { HashMap<Long, FocusRequester>() }
    val deleteFocusRequesters = remember { HashMap<Long, FocusRequester>() }
    var editingItemId by remember { mutableStateOf<Long?>(null) }
    val editingDraftHolder = remember { EditingDraftHolder() }
    var suppressMainImeUntilClosed by remember { mutableStateOf(false) }
    val keyboardFocusController = remember { KeyboardFocusVisibleController() }

    val commitActiveInlineEdit: () -> Unit = {
        val currentEditId = editingItemId
        if (currentEditId != null) {
            val trimmed = editingDraftHolder.text.trim()
            if (trimmed.isNotEmpty()) {
                viewModel.renameItem(currentEditId, trimmed)
            }
            editingItemId = null
            editingDraftHolder.text = ""
            softwareKeyboardController?.hide()
            focusManager.clearFocus()
        }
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
            focusManager.clearFocus()
        }
    }

    var previousEditingItemId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(editingItemId) {
        if (previousEditingItemId != null && editingItemId == null) {
            focusManager.clearFocus()
        } else if (editingItemId != null) {
            suppressMainImeUntilClosed = false
        }
        previousEditingItemId = editingItemId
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
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                        writer.write(payload)
                    } ?: error("Cannot open output stream")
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

    var pendingQuickReminderAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val quickReminderPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val action = pendingQuickReminderAction
        pendingQuickReminderAction = null
        action?.invoke()
    }
    val triggerReminderLongPress: (Long, Long?, Boolean) -> Unit = { checklistId, itemId, hasActiveEnabledReminder ->
        commitActiveInlineEdit()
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
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingQuickReminderAction = executeLongPress
            quickReminderPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            executeLongPress()
        }
    }

    val submitHolder = remember {
        object {
            var onSubmit: (() -> Unit)? = null
        }
    }

    BackHandler(enabled = editingItemId != null) {
        commitActiveInlineEdit()
        softwareKeyboardController?.hide()
        focusManager.clearFocus()
    }

    var isTabInlineRenameActive by remember { mutableStateOf(false) }
    var openSettingsChecklistIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var settingsFocusedInputCount by remember { mutableIntStateOf(0) }
    var isSettingsImeOpen by remember { mutableStateOf(false) }

    val activeChecklistIdForQuickBar = selectedChecklistId ?: checklists.firstOrNull()?.id
    val activeChecklistIndexForQuickBar = remember(checklists, activeChecklistIdForQuickBar) {
        if (activeChecklistIdForQuickBar == null) {
            -1
        } else {
            checklists.indexOfFirst { it.id == activeChecklistIdForQuickBar }
        }
    }
    val isActiveChecklistSettingsOpen = activeChecklistIdForQuickBar != null &&
        activeChecklistIdForQuickBar in openSettingsChecklistIds
    val isSettingsTextInputFocused = settingsFocusedInputCount > 0
    val isSettingsEditingText = isActiveChecklistSettingsOpen && (isSettingsTextInputFocused || isSettingsImeOpen)
    // 嚴守 [INV-01]：頁籤改名或目前作用中清單設定面板展開期間，主資訊卡維持凍結不塌縮
    val isHeaderOrCardInputActive = isTabInlineRenameActive || isActiveChecklistSettingsOpen

    val imeInsets = WindowInsets.ime
    val imeAnimationTargetInsets = WindowInsets.imeAnimationTarget
    val navBarInsets = WindowInsets.navigationBars
    val isImeVisible = WindowInsets.isImeVisible
    val isImeVisibleState = rememberUpdatedState(isImeVisible)
    val isInlineEditingState = rememberUpdatedState(editingItemId != null)
    val isModalPresent = isModalOpen || modalContent != null || isGlobalSettingsOpen || isGlobalSettingsMounted
    val shouldFreezeMainIme = isModalPresent || suppressMainImeUntilClosed || isHeaderOrCardInputActive
    val shouldFreezeMainImeState = rememberUpdatedState(shouldFreezeMainIme)
    val shouldFreezeQuickBarIme = isModalPresent || suppressMainImeUntilClosed || isTabInlineRenameActive || isSettingsEditingText
    val shouldFreezeQuickBarImeState = rememberUpdatedState(shouldFreezeQuickBarIme)
    val isModalPresentState = rememberUpdatedState(isModalPresent)
    val isTabInlineRenameActiveState = rememberUpdatedState(isTabInlineRenameActive)
    val openSettingsChecklistIdsState = rememberUpdatedState(openSettingsChecklistIds)
    val isSettingsTextInputFocusedState = rememberUpdatedState(isSettingsTextInputFocused)
    val isSettingsImeOpenState = rememberUpdatedState(isSettingsImeOpen)

    val onSettingsTextInputFocusChangedStable = remember<(Boolean) -> Unit> {
        { focused ->
            settingsFocusedInputCount = if (focused) {
                settingsFocusedInputCount + 1
            } else {
                (settingsFocusedInputCount - 1).coerceAtLeast(0)
            }
        }
    }

    // 切換作用中清單時主動清除前頁設定面板殘留之文字焦點，確保跨頁絕不互卡
    LaunchedEffect(activeChecklistIdForQuickBar) {
        if (settingsFocusedInputCount > 0) {
            softwareKeyboardController?.hide()
            focusManager.clearFocus()
        }
        isSettingsImeOpen = false
    }

    // 設定面板文字編輯專屬 IME 監聽：軟鍵盤收合歸零時立即清除焦點並恢復底部快速輸入列
    LaunchedEffect(isActiveChecklistSettingsOpen, density) {
        if (!isActiveChecklistSettingsOpen) {
            isSettingsImeOpen = false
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
                isSettingsImeOpen = false
                return@collect
            }
            if (settingsFocused && imeExtra > openThresholdPx && imeVisible) {
                seenImeOpenForSettings = true
                isSettingsImeOpen = true
            } else if (seenImeOpenForSettings && imeExtra <= closeThresholdPx && !imeVisible) {
                seenImeOpenForSettings = false
                isSettingsImeOpen = false
                if (isSettingsTextInputFocusedState.value) {
                    focusManager.clearFocus()
                }
            }
        }
    }

    // 彈窗完全關閉或編輯封存離場後：待軟鍵盤收合完成或最多 320ms 即自動解除主畫面 IME 凍結，確保背景零跳動且永不卡死
    LaunchedEffect(isModalPresent, suppressMainImeUntilClosed) {
        if (!isModalPresent && suppressMainImeUntilClosed) {
            val startMs = android.os.SystemClock.uptimeMillis()
            val closeThresholdPx = with(density) { 4.dp.roundToPx() }
            while (suppressMainImeUntilClosed && android.os.SystemClock.uptimeMillis() - startMs < 320L) {
                val imeExtra = (imeInsets.getBottom(density) - navBarInsets.getBottom(density)).coerceAtLeast(0)
                if (imeExtra <= closeThresholdPx && !isImeVisibleState.value) break
                withFrameNanos { }
            }
            suppressMainImeUntilClosed = false
        }
    }

    // 單項原地重命名專屬 IME 監聽：
    // - 優先以 WindowInsets.imeAnimationTarget 歸零於系統返回收鍵盤第 1 幀即刻完成儲存；
    // - 編輯中途切換鍵盤表情／工具列僅改變高度時（target 仍大於門檻）不誤判退場；
    // - 從底部快速輸入列直接切入項目編輯時給予 180ms 焦點轉移寬限期，防止短暫閃收誤觸提交。
    LaunchedEffect(editingItemId) {
        val currentEditId = editingItemId ?: return@LaunchedEffect
        val openThresholdPx = with(density) { 40.dp.toPx() }
        val closeThresholdPx = with(density) { 8.dp.toPx() }
        val focusTransferGraceMs = 180L
        val enterUptimeMs = android.os.SystemClock.uptimeMillis()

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
                val elapsedMs = android.os.SystemClock.uptimeMillis() - enterUptimeMs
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
                    if (editingItemId == currentEditId) {
                        commitActiveInlineEdit()
                        focusManager.clearFocus()
                    }
                }
            }
        }
    }

    // 底部新增項目導覽列專屬 IME 監聽：退場過程絕不中途打斷輸入會話，確保導覽列 1:1 跟隨鍵盤平滑下移到底部後再清除焦點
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
                editingItemId != null ||
                isTabInlineRenameActiveState.value ||
                isSettingsTextInputFocusedState.value ||
                isSettingsImeOpenState.value
            ) {
                wasQuickInputImeOpen = false
                return@collect
            }
            if (suppressMainImeUntilClosed) {
                if (imeExtra <= 4f && !imeVisible) {
                    suppressMainImeUntilClosed = false
                }
                wasQuickInputImeOpen = false
                return@collect
            }
            if (imeExtra > openThresholdPx && imeVisible) {
                wasQuickInputImeOpen = true
            } else if (wasQuickInputImeOpen && imeExtra <= 4f && !imeVisible) {
                wasQuickInputImeOpen = false
                focusManager.clearFocus()
            }
        }
    }

    // 動態校準實際軟鍵盤高度：優先於 Android 11+ 以 imeAnimationTarget 首幀即鎖定終點高度，確保資訊卡 1:1 收合精準零跳動
    val defaultImeHeightPx = with(density) { 260.dp.toPx() }
    val minImeCalibrateHeightPx = with(density) { 120.dp.toPx() }
    val minImeSpanPx = with(density) { 140.dp.toPx() }.coerceAtLeast(1f)
    val observedImeHeightHolder = remember(density) { FloatValueHolder(defaultImeHeightPx) }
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
                candidateSinceMs = android.os.SystemClock.uptimeMillis()
            } else if (imeVisible && imeExtra > minImeCalibrateHeightPx) {
                if (imeExtra > observedImeHeightHolder.value) {
                    observedImeHeightHolder.value = imeExtra
                    lastStableCandidate = imeExtra
                    candidateSinceMs = android.os.SystemClock.uptimeMillis()
                } else {
                    val now = android.os.SystemClock.uptimeMillis()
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

    // 外接實體鍵盤備援：僅於進入編輯後 220ms 內仍無軟鍵盤彈出時才收合資訊卡，一般軟鍵盤裝置完全交由 IME 幀同步驅動
    val isInlineEditingActive = editingItemId != null
    val hardwareKeyboardFallbackAnim = remember { Animatable(0f) }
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

    // 底部快速輸入列僅於單項行內編輯、頁籤改名，或設定面板文字編輯期間隱藏；鍵盤收合即立即重新彈出
    val shouldHideQuickInput = editingItemId != null || isTabInlineRenameActive || isSettingsEditingText
    val quickInputHideAnim = remember { Animatable(if (shouldHideQuickInput) 1f else 0f) }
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

    val quickBarBodyHeightHolder = remember { FloatValueHolder(with(density) { 76.dp.toPx() }) }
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

    val onStartInlineEditStable = remember<(Long, String) -> Unit> {
        { itemId, label ->
            editingDraftHolder.text = label
            editingItemId = itemId
        }
    }
    val onEditDraftChangedStable = remember<(Long, String) -> Unit> {
        { itemId, draft ->
            if (editingItemId == itemId) {
                editingDraftHolder.text = draft
            }
        }
    }
    val onConfirmInlineEditStable = remember<(Long, String) -> Unit> {
        { itemId, newLabel ->
            val trimmed = newLabel.trim()
            if (trimmed.isNotEmpty()) {
                viewModel.renameItem(itemId, trimmed)
            }
            editingItemId = null
            editingDraftHolder.text = ""
            softwareKeyboardController?.hide()
            focusManager.clearFocus()
            tactileHaptics.performUiToggle()
        }
    }
    val onCommitActiveInlineEditStable = remember<() -> Unit> {
        {
            val currentEditId = editingItemId
            if (currentEditId != null) {
                val trimmed = editingDraftHolder.text.trim()
                if (trimmed.isNotEmpty()) {
                    viewModel.renameItem(currentEditId, trimmed)
                }
                editingItemId = null
                editingDraftHolder.text = ""
                softwareKeyboardController?.hide()
                focusManager.clearFocus()
                tactileHaptics.performUiToggle()
            }
        }
    }
    val onCancelInlineEditStable = remember<() -> Unit> {
        {
            editingItemId = null
            editingDraftHolder.text = ""
            softwareKeyboardController?.hide()
            focusManager.clearFocus()
        }
    }
    val onFinishEditForArchiveStable = remember<() -> Unit> {
        {
            suppressMainImeUntilClosed = true
            editingItemId = null
            editingDraftHolder.text = ""
            softwareKeyboardController?.hide()
            focusManager.clearFocus()
        }
    }
    val onClearEditingIfMatchesStable = remember<(Long) -> Unit> {
        { itemId ->
            if (editingItemId == itemId) {
                editingItemId = null
                editingDraftHolder.text = ""
            }
        }
    }
    val onOpenModalStable = remember<(ChecklistModalContent, FocusRequester?) -> Unit> {
        { content, trigger ->
            openModal(content, trigger)
        }
    }

    val reliabilityStatus = rememberReminderReliabilityStatus()
    val offlineSpeechAvailability = rememberOfflineSpeechAvailability()
    val offlineSpeechDiagnostics = rememberOfflineSpeechDiagnosticsController(offlineSpeechAvailability)

    CompositionLocalProvider(LocalKeyboardFocusVisible provides keyboardFocusController) {
        Box(modifier = modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .trackKeyboardFocusVisibility(keyboardFocusController),
                containerColor = colorScheme.surface,
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                )
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    TopAppHeaderBar(
                        isDarkTheme = isDarkMode,
                        useDynamicColor = useDynamicColor,
                        isThemeTransitioning = isThemeTransitioning,
                        settingsRotationProgressProvider = { globalSettingsOpenProgress.value },
                        onSettingsAnchorPositioned = { center -> globalSettingsAnchorInRoot = center },
                        onOpenGlobalSettings = { origin ->
                            commitActiveInlineEdit()
                            suppressMainImeUntilClosed = true
                            softwareKeyboardController?.hide()
                            focusManager.clearFocus()
                            if (origin.isSpecified) {
                                globalSettingsAnchorInRoot = origin
                            }
                            isGlobalSettingsMounted = true
                            isGlobalSettingsOpen = true
                        },
                        onToggleTheme = onToggleTheme,
                        onToggleDynamicColor = onToggleDynamicColor,
                        onPreCaptureTheme = onPreCaptureTheme,
                        onCancelPreCaptureTheme = onCancelPreCaptureTheme,
                        hasReliabilityWarning = reliabilityStatus.hasAnyIssue
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    ) {
                        val isReadyForInput = !isStartupLoading && checklists.isNotEmpty()
                        val startupRevealAnim = remember { Animatable(if (isReadyForInput) 1f else 0f) }
                        var showSkeletonOverlay by remember { mutableStateOf(!isReadyForInput) }
                        LaunchedEffect(isReadyForInput, isReducedMotionGlobal) {
                            if (isReadyForInput) {
                                if (isReducedMotionGlobal) {
                                    startupRevealAnim.snapTo(1f)
                                } else if (startupRevealAnim.value < 0.999f) {
                                    startupRevealAnim.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = 250,
                                            easing = FastOutSlowInEasing
                                        )
                                    )
                                }
                                showSkeletonOverlay = false
                            } else {
                                showSkeletonOverlay = true
                                startupRevealAnim.snapTo(0f)
                            }
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            if (checklists.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val p = startupRevealAnim.value.coerceIn(0f, 1f)
                                            alpha = p
                                            val revealScale = if (isReducedMotionGlobal) 1f else lerp(0.988f, 1f, p)
                                            scaleX = revealScale
                                            scaleY = revealScale
                                        }
                                ) {
                                    val requestedInitialId = pendingScrollToChecklistId ?: viewModel.selectedChecklistId.value
                                    val initialPageIndex = requestedInitialId
                                        ?.let { id -> checklists.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
                                        ?: 0
                                    val pagerState = rememberPagerState(
                                        initialPage = initialPageIndex,
                                        pageCount = { checklists.size }
                                    )
                                    val isReducedMotion = LocalReducedMotion.current
                                    val distantTabTransitionState = remember { mutableStateOf<DistantTabTransition?>(null) }
                                    val activeTabScrollJobHolder = remember { TabScrollJobHolder() }
                                    val activeChecklistIdState = remember {
                                        mutableStateOf(checklists.getOrNull(initialPageIndex)?.id)
                                    }
                                    val currentChecklistsInPager by rememberUpdatedState(checklists)
                                    val pageViewModelHolder = remember(viewModel) { ChecklistPageViewModelHolder(viewModel) }
                                    val suppressNextPagerSettleHapticHolder = remember(pagerState) {
                                        object {
                                            var value: Boolean = false
                                        }
                                    }

                                    // 使用者手動拖曳 Pager 時立即取消遠距導航接管與編輯鎖定，保持 1:1 跟手控制
                                    LaunchedEffect(pagerState) {
                                        pagerState.interactionSource.interactions.collect { interaction ->
                                            if (interaction is DragInteraction.Start) {
                                                suppressNextPagerSettleHapticHolder.value = false
                                                commitActiveInlineEdit()
                                                activeTabScrollJobHolder.job?.cancel()
                                                activeTabScrollJobHolder.job = null
                                                distantTabTransitionState.value = null
                                            }
                                        }
                                    }

                                    // 水平手勢滑動切換至不同清單並停靠時觸發列表滑頁段落震動（與點頁籤去重）
                                    LaunchedEffect(pagerState) {
                                        var lastSettledPage = pagerState.settledPage
                                        snapshotFlow { pagerState.settledPage }
                                            .collect { settled ->
                                                if (settled != lastSettledPage) {
                                                    lastSettledPage = settled
                                                    if (suppressNextPagerSettleHapticHolder.value) {
                                                        suppressNextPagerSettleHapticHolder.value = false
                                                    } else {
                                                        tactileHaptics.performTabSwitch(fromListSwipe = true)
                                                    }
                                                }
                                            }
                                    }

                                    val navigateToPage: (Int) -> Unit = remember(pagerState, scope, isReducedMotion, viewModel) {
                                        { rawIndex ->
                                            val listNow = currentChecklistsInPager
                                            val targetIndex = rawIndex.coerceIn(0, (listNow.size - 1).coerceAtLeast(0))
                                            val targetId = listNow.getOrNull(targetIndex)?.id
                                            activeChecklistIdState.value = targetId
                                            if (targetId != null) {
                                                viewModel.selectChecklist(targetId)
                                            }
                                            commitActiveInlineEdit()
                                            activeTabScrollJobHolder.job?.cancel()
                                            val job = scope.launch {
                                                try {
                                                    val currentPage = pagerState.currentPage
                                                    if (targetIndex == currentPage && abs(pagerState.currentPageOffsetFraction) < 0.01f) {
                                                        distantTabTransitionState.value = null
                                                        return@launch
                                                    }
                                                    if (targetIndex != pagerState.settledPage) {
                                                        suppressNextPagerSettleHapticHolder.value = true
                                                    }
                                                    if (isReducedMotion) {
                                                        distantTabTransitionState.value = null
                                                        pagerState.scrollToPage(targetIndex)
                                                        return@launch
                                                    }
                                                    val pageDistance = abs(targetIndex - currentPage)
                                                    val spec = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)
                                                    val preloadedRadius = (listNow.size - 1).coerceIn(1, 5)
                                                    if (pageDistance <= 1) {
                                                        distantTabTransitionState.value = null
                                                        pagerState.animateScrollToPage(
                                                            page = targetIndex,
                                                            animationSpec = spec
                                                        )
                                                    } else if (pageDistance <= preloadedRadius) {
                                                        val transition = DistantTabTransition(
                                                            fromPage = currentPage,
                                                            toPage = targetIndex
                                                        )
                                                        distantTabTransitionState.value = transition
                                                        val tabAnimJob = launch {
                                                            transition.progress.animateTo(targetValue = 1f, animationSpec = spec)
                                                        }
                                                        pagerState.animateScrollToPage(
                                                            page = targetIndex,
                                                            animationSpec = spec
                                                        )
                                                        tabAnimJob.join()
                                                    } else {
                                                        // 超出常駐預載池之遠距頁籤：先於跳板頁錯峰預熱 Composition & Layout，避免首幀掉幀
                                                        val stagingPage = if (targetIndex > currentPage) targetIndex - 1 else targetIndex + 1
                                                        val transition = DistantTabTransition(
                                                            fromPage = currentPage,
                                                            toPage = targetIndex,
                                                            isPreparing = mutableStateOf(true)
                                                        )
                                                        distantTabTransitionState.value = transition
                                                        withFrameNanos { }
                                                        pagerState.scrollToPage(stagingPage)
                                                        withFrameNanos { }
                                                        transition.isPreparing.value = false
                                                        val tabAnimJob = launch {
                                                            transition.progress.animateTo(targetValue = 1f, animationSpec = spec)
                                                        }
                                                        pagerState.animateScrollToPage(
                                                            page = targetIndex,
                                                            animationSpec = spec
                                                        )
                                                        tabAnimJob.join()
                                                    }
                                                } finally {
                                                    if (activeTabScrollJobHolder.job == coroutineContext[Job]) {
                                                        distantTabTransitionState.value = null
                                                        activeTabScrollJobHolder.job = null
                                                    }
                                                }
                                            }
                                            activeTabScrollJobHolder.job = job
                                        }
                                    }

                                    LaunchedEffect(pagerState) {
                                        snapshotFlow {
                                            val overrideTarget = distantTabTransitionState.value?.toPage
                                            val target = overrideTarget ?: pagerState.targetPage
                                            Triple(target, pagerState.isScrollInProgress, distantTabTransitionState.value != null)
                                        }
                                            .collect { (targetIndex, inProgress, hasDistant) ->
                                                val listNow = currentChecklistsInPager
                                                val clamped = targetIndex.coerceIn(0, (listNow.size - 1).coerceAtLeast(0))
                                                if (clamped in listNow.indices && (inProgress || hasDistant || activeChecklistIdState.value == null)) {
                                                    val id = listNow[clamped].id
                                                    if (activeChecklistIdState.value != id) {
                                                        activeChecklistIdState.value = id
                                                        viewModel.selectChecklist(id)
                                                    }
                                                }
                                            }
                                    }

                                    val checklistIdsKey = checklists.map { it.id }
                                    LaunchedEffect(checklistIdsKey) {
                                        val validIds = checklistIdsKey.toHashSet()
                                        if (openSettingsChecklistIds.any { it !in validIds }) {
                                            openSettingsChecklistIds = openSettingsChecklistIds
                                                .filterTo(mutableSetOf()) { it in validIds }
                                        }
                                        val currentActiveId = activeChecklistIdState.value
                                        if (currentActiveId == null) {
                                            val firstId = checklistIdsKey.firstOrNull()
                                            activeChecklistIdState.value = firstId
                                            if (firstId != null) {
                                                viewModel.selectChecklist(firstId)
                                            }
                                            return@LaunchedEffect
                                        }
                                        val newIdx = checklistIdsKey.indexOf(currentActiveId)
                                        if (newIdx >= 0) {
                                            if (newIdx != pagerState.currentPage && pendingScrollToChecklistId == null) {
                                                suppressNextPagerSettleHapticHolder.value = true
                                                pagerState.scrollToPage(newIdx)
                                            }
                                        } else {
                                            val fallbackIdx = pagerState.currentPage.coerceIn(0, (checklistIdsKey.size - 1).coerceAtLeast(0))
                                            val fallbackId = checklistIdsKey.getOrNull(fallbackIdx)
                                            activeChecklistIdState.value = fallbackId
                                            if (fallbackId != null) {
                                                viewModel.selectChecklist(fallbackId)
                                            }
                                        }
                                    }

                                    LaunchedEffect(checklists, pendingScrollToChecklistId) {
                                        val targetId = pendingScrollToChecklistId ?: return@LaunchedEffect
                                        val targetIndex = checklists.indexOfFirst { it.id == targetId }
                                        if (targetIndex >= 0) {
                                            viewModel.clearPendingScroll()
                                            navigateToPage(targetIndex)
                                        }
                                    }

                                    LaunchedEffect(
                                        pendingAutoFocusInput,
                                        isReadyForInput,
                                        pendingScrollToChecklistId,
                                        isModalPresent
                                    ) {
                                        if (!pendingAutoFocusInput) return@LaunchedEffect
                                        if (!isReadyForInput || pendingScrollToChecklistId != null || isModalPresent) {
                                            return@LaunchedEffect
                                        }
                                        editingItemId = null
                                        editingDraftHolder.text = ""
                                        suppressMainImeUntilClosed = false
                                        quickInputHideAnim.snapTo(0f)
                                        withFrameNanos { }
                                        quickInputFocusRequester.requestFocus()
                                        softwareKeyboardController?.show()
                                        viewModel.consumeAutoFocusInput()
                                    }

                                    val submitNewItem: () -> Unit = {
                                        val trimmed = inputTextState.value.trim()
                                        if (trimmed.isNotEmpty() && pagerState.currentPage in checklists.indices) {
                                            val currentChecklistId = checklists[pagerState.currentPage].id
                                            viewModel.addItem(currentChecklistId, trimmed)
                                            inputTextState.value = ""
                                            tactileHaptics.performUiToggle(playSound = false)
                                            tactileSounds.playItemAdd()
                                        }
                                    }
                                    submitHolder.onSubmit = submitNewItem

                                    val stableChecklists = remember(checklists) { ImmutableList(checklists) }
                                    val stableItemsByChecklist = remember(itemsByChecklist) { ImmutableMap(itemsByChecklist) }
                                    val stableGlobalTagPool = remember(tagPool) { ImmutableList(tagPool) }
                                    val distantTabTransitionProvider = remember(distantTabTransitionState) {
                                        { distantTabTransitionState.value }
                                    }
                                    val activeChecklistIdProvider = remember(activeChecklistIdState) {
                                        { activeChecklistIdState.value }
                                    }
                                    val onReorderChecklistsStable = remember(viewModel) {
                                        { orderedIds: List<Long> -> viewModel.reorderChecklists(orderedIds) }
                                    }
                                    val onMoveChecklistLeftStable = remember(viewModel) {
                                        { id: Long -> viewModel.moveChecklistByStep(id, -1) }
                                    }
                                    val onMoveChecklistRightStable = remember(viewModel) {
                                        { id: Long -> viewModel.moveChecklistByStep(id, 1) }
                                    }
                                    val onAddChecklistStable = remember(addChecklistFocusRequester) {
                                        {
                                            openModal(
                                                ChecklistModalContent.CreateChecklist,
                                                addChecklistFocusRequester
                                            )
                                        }
                                    }
                                    val onRenameChecklistInlineStable = remember(viewModel) {
                                        { id: Long, newName: String -> viewModel.renameChecklist(id, newName) }
                                    }
                                    val onInlineRenameActiveChangedStable = remember {
                                        { active: Boolean -> isTabInlineRenameActive = active }
                                    }

                                    Column(modifier = Modifier.fillMaxSize()) {
                                        ExpandingChecklistTabBar(
                                            checklists = stableChecklists,
                                            itemsByChecklist = stableItemsByChecklist,
                                            pagerState = pagerState,
                                            distantTabTransitionProvider = distantTabTransitionProvider,
                                            activeChecklistIdProvider = activeChecklistIdProvider,
                                            onSelectPage = navigateToPage,
                                            onReorderChecklists = onReorderChecklistsStable,
                                            onRenameChecklist = onRenameChecklistInlineStable,
                                            onInlineRenameActiveChanged = onInlineRenameActiveChangedStable,
                                            onMoveChecklistLeft = onMoveChecklistLeftStable,
                                            onMoveChecklistRight = onMoveChecklistRightStable,
                                            onAddChecklist = onAddChecklistStable,
                                            addButtonFocusRequester = addChecklistFocusRequester
                                        )

                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .clipToBounds()
                                        ) {
                                            HorizontalPager(
                                                state = pagerState,
                                                key = { page -> checklists.getOrNull(page)?.id ?: page },
                                                userScrollEnabled = editingItemId == null,
                                                beyondViewportPageCount = (checklists.size - 1).coerceIn(1, 5),
                                                modifier = Modifier.fillMaxSize()
                                            ) { pageIndex ->
                                                val checklist = checklists.getOrNull(pageIndex) ?: return@HorizontalPager
                                                val rawItems = itemsByChecklist[checklist.id].orEmpty()
                                                val stableItems = remember(rawItems) { ImmutableList(rawItems) }
                                                val pageEditingItemId = if (editingItemId != null && rawItems.any { it.id == editingItemId }) {
                                                    editingItemId
                                                } else {
                                                    null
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
                                                val reminderBtnFocus = remember(checklist.id) {
                                                    reminderFocusRequesters.getOrPut(checklist.id) { FocusRequester() }
                                                }
                                                val renameBtnFocus = remember(checklist.id) {
                                                    renameFocusRequesters.getOrPut(checklist.id) { FocusRequester() }
                                                }
                                                val deleteBtnFocus = remember(checklist.id) {
                                                    deleteFocusRequesters.getOrPut(checklist.id) { FocusRequester() }
                                                }
                                                val rawArchivedItems = archivedItemsByChecklist[checklist.id].orEmpty()
                                                val stableArchivedItems = remember(rawArchivedItems) {
                                                    ImmutableList(rawArchivedItems)
                                                }
                                                val archivedCount = rawArchivedItems.size
                                                val rawChecklistTagPool = checklistTagPools[checklist.id].orEmpty()
                                                val stableChecklistTagPool = remember(rawChecklistTagPool) {
                                                    ImmutableList(rawChecklistTagPool)
                                                }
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
                                                val onSettingsPanelOpenChangedPage = remember(checklist.id) {
                                                    { open: Boolean ->
                                                        openSettingsChecklistIds = if (open) {
                                                            openSettingsChecklistIds + checklist.id
                                                        } else {
                                                            openSettingsChecklistIds - checklist.id
                                                        }
                                                    }
                                                }
                                                val isPageTopInsetFrozenProvider = remember(checklist.id) {
                                                    {
                                                        isTabInlineRenameActiveState.value ||
                                                            checklist.id in openSettingsChecklistIdsState.value
                                                    }
                                                }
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
                                                    val checklistDisplayConfig = checklistDisplayConfigs[checklist.id]
                                                        ?: ChecklistDisplayConfig()
                                                    ChecklistPageContent(
                                                        checklist = checklist,
                                                        stableItems = stableItems,
                                                        stableArchivedItems = stableArchivedItems,
                                                        archivedItemsCount = archivedCount,
                                                        checklistReminder = activeChecklistReminder,
                                                        hasAnyActiveItemReminder = hasAnyActiveItemReminder,
                                                        stableItemRemindersById = itemRemindersById,
                                                        stableItemAutoRestoresById = itemAutoRestoresById,
                                                        canDeleteChecklist = checklists.size > 1,
                                                        filterState = filterState,
                                                        stableGlobalTagPool = stableGlobalTagPool,
                                                        stableChecklistTagPool = stableChecklistTagPool,
                                                        displayConfig = checklistDisplayConfig,
                                                        editingItemId = pageEditingItemId,
                                                        isActivePageProvider = isActivePageProvider,
                                                        isTopInsetFrozenProvider = isPageTopInsetFrozenProvider,
                                                        isReducedMotion = isReducedMotion,
                                                        viewModelHolder = pageViewModelHolder,
                                                        feedbackCoordinator = feedbackCoordinator,
                                                        progressCollapseFractionProvider = progressCollapseFractionProvider,
                                                        observedImeHeightPxProvider = { observedImeHeightHolder.value },
                                                        bottomOverlayInsetPxProvider = bottomOverlayInsetPxProvider,
                                                        baseBottomOverlayInsetPxProvider = baseBottomOverlayInsetPxProvider,
                                                        reminderButtonFocusRequester = reminderBtnFocus,
                                                        renameButtonFocusRequester = renameBtnFocus,
                                                        deleteButtonFocusRequester = deleteBtnFocus,
                                                        onStartEdit = onStartInlineEditStable,
                                                        onEditDraftChanged = onEditDraftChangedStable,
                                                        onConfirmEdit = onConfirmInlineEditStable,
                                                        onCommitActiveInlineEdit = onCommitActiveInlineEditStable,
                                                        onCancelEdit = onCancelInlineEditStable,
                                                        onFinishEditForArchive = onFinishEditForArchiveStable,
                                                        onClearEditingIfMatches = onClearEditingIfMatchesStable,
                                                        onOpenModal = onOpenModalStable,
                                                        onReminderLongPress = triggerReminderLongPress,
                                                        onSettingsPanelOpenChanged = onSettingsPanelOpenChangedPage,
                                                        onSettingsTextInputFocusChanged = onSettingsTextInputFocusChangedStable,
                                                        onExportChecklistJsonFile = onExportChecklistJsonFileStable
                                                    )
                                                }
                                            }

                                            TotalCheckSnackbarHost(
                                                hostState = snackbarHostState,
                                                bottomOverlayInsetPxProvider = bottomOverlayInsetPxProvider,
                                                modifier = Modifier.align(Alignment.BottomCenter)
                                            )
                                        }
                                    }
                                }
                            }

                            if (showSkeletonOverlay) {
                                val skeletonBottomPadDp = with(density) {
                                    (navBarInsets.getBottom(density).toFloat() + quickBarBodyHeightHolder.value).toDp()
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
                        }

                        val activeQuickInputPlaceholder = activeChecklistIdForQuickBar
                            ?.let { checklistDisplayConfigs[it]?.quickInputPlaceholder }
                            .orEmpty()
                        QuickInputBarHost(
                            activeChecklistId = activeChecklistIdForQuickBar,
                            activeChecklistIndex = activeChecklistIndexForQuickBar,
                            customPlaceholder = activeQuickInputPlaceholder,
                            inputTextState = inputTextState,
                            onValueChange = {
                                if (editingItemId == null) {
                                    suppressMainImeUntilClosed = false
                                    inputTextState.value = it
                                }
                            },
                            canSubmit = isReadyForInput,
                            onSubmit = {
                                if (isReadyForInput && editingItemId == null) {
                                    submitHolder.onSubmit?.invoke()
                                }
                            },
                            onSaveCustomPlaceholder = { newPlaceholder ->
                                val targetId = activeChecklistIdForQuickBar ?: return@QuickInputBarHost
                                viewModel.updateChecklistQuickInputPlaceholder(targetId, newPlaceholder)
                                feedbackCoordinator.showMessage(R.string.snackbar_quick_input_placeholder_saved)
                            },
                            onClipboardEmpty = {
                                feedbackCoordinator.showMessage(R.string.snackbar_quick_input_clipboard_empty)
                            },
                            appLanguage = appLanguage,
                            offlineSpeechAvailability = offlineSpeechAvailability,
                            voiceInputSettings = voiceInputSettings,
                            speechSupportByKey = offlineSpeechDiagnostics.supportByKey,
                            isVoiceInputBlocked = editingItemId != null || isModalOpen || isGlobalSettingsOpen,
                            onVoiceMessage = { resId ->
                                feedbackCoordinator.showMessage(resId)
                            },
                            onSpeechDiagnosticError = { err ->
                                offlineSpeechDiagnostics.recordError(err)
                            },
                            onSpeechDiagnosticSuccess = {
                                offlineSpeechDiagnostics.clearError()
                            },
                            imeInsets = imeInsets,
                            navBarInsets = navBarInsets,
                            shouldFreezeImeProvider = { shouldFreezeQuickBarImeState.value },
                            hideProgressProvider = { quickInputHideAnim.value },
                            onBodyHeightChanged = { quickBarBodyHeightHolder.value = it },
                            onInputFocused = { suppressMainImeUntilClosed = false },
                            inputFocusRequester = quickInputFocusRequester,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(30f)
                        )

                        ScopedModalHost(
                            modalContent = modalContent,
                            isOpen = isModalOpen,
                            sessionKey = modalSessionKey,
                            onRequestClose = { restoreFocus ->
                                closeModal(restoreFocus)
                            },
                            onConfirmCreate = { name ->
                                tactileSounds.playItemAdd()
                                closeModal(restoreFocus = true)
                                viewModel.createChecklist(name)
                            },
                            onConfirmImport = { title, items ->
                                tactileSounds.playItemAdd()
                                closeModal(restoreFocus = false)
                                viewModel.importChecklist(title, items) { createdChecklist, count ->
                                    feedbackCoordinator.showMessage(
                                        R.string.snackbar_imported_checklist,
                                        createdChecklist.name,
                                        count
                                    )
                                }
                            },
                            onConfirmRename = { target, newName ->
                                closeModal(restoreFocus = true)
                                viewModel.renameChecklist(target.id, newName)
                            },
                            onConfirmDelete = { target ->
                                closeModal(restoreFocus = false)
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
                                closeModal(restoreFocus = true)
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
                                closeModal(restoreFocus = false)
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
                            globalTagPool = tagPool,
                            checklistTagPools = checklistTagPools,
                            onSaveItemTags = { checklistId, itemId, previousTags, tags ->
                                closeModal(restoreFocus = true)
                                viewModel.updateItemTags(checklistId, itemId, previousTags, tags)
                            },
                            onSelectFilterTag = { selectedTagToken, checklistId ->
                                closeModal(restoreFocus = true)
                                viewModel.selectFilterTag(selectedTagToken, checklistId)
                            },
                            allChecklists = checklists,
                            itemsByChecklist = itemsByChecklist,
                            onConfirmMigrateItem = { item, targetChecklistId, updatedLabel ->
                                closeModal(restoreFocus = false)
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
                                openModal(ChecklistModalContent.CreateChecklist, addChecklistFocusRequester)
                            },
                            onSaveCustomThemeColors = { primaryArgb, tertiaryArgb ->
                                closeModal(restoreFocus = true)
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
                                if (!isModalOpen) {
                                    modalContent = null
                                    returnFocusRequester = null
                                }
                            }
                        )
                    }
                }
            }

            if (isGlobalSettingsMounted) {
                val totalActiveCount = remember(itemsByChecklist) {
                    itemsByChecklist.values.sumOf { it.size }
                }
                val totalArchivedCount = remember(archivedItemsByChecklist) {
                    archivedItemsByChecklist.values.sumOf { it.size }
                }
                GlobalSettingsModalOverlay(
                    isOpen = isGlobalSettingsOpen,
                    openProgress = globalSettingsOpenProgress,
                    anchorCenterInRoot = globalSettingsAnchorInRoot,
                    onRequestClose = {
                        suppressMainImeUntilClosed = true
                        isGlobalSettingsOpen = false
                    },
                    onExited = {
                        if (!isGlobalSettingsOpen) {
                            isGlobalSettingsMounted = false
                        }
                    },
                    appLanguage = appLanguage,
                    onSelectAppLanguage = { lang ->
                        viewModel.setAppLanguage(lang)
                    },
                    hapticSettings = hapticSettings,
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
                    soundSettings = soundSettings,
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
                    voiceInputSettings = voiceInputSettings,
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
                            settings = voiceInputSettings,
                            requestedTag = langTag
                        )
                    },
                    onClearOfflineSpeechLastError = {
                        offlineSpeechDiagnostics.clearError()
                    },
                    globalTagPool = tagPool,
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
                            when (outcome) {
                                is MainViewModel.UpdateTagOutcome.Updated -> {
                                    feedbackCoordinator.showGlobalMessage(
                                        R.string.snackbar_updated_pool_tag,
                                        outcome.tag.name
                                    )
                                }
                                MainViewModel.UpdateTagOutcome.DuplicateName -> {
                                    feedbackCoordinator.showGlobalMessage(R.string.tag_edit_duplicate_name_error)
                                }
                                MainViewModel.UpdateTagOutcome.NoChange -> Unit
                            }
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
                    totalReminderCount = reminders.size,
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
                    snackbarHostState = globalSettingsSnackbarHostState
                )
            }
        }
    }
}
