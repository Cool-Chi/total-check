package com.example.totalcheck.ui.main.modal

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.MainLiveUpdateState
import com.example.totalcheck.ui.main.colorpicker.CustomizeThemeColorsModalBody
import com.example.totalcheck.ui.main.reminder.CapsuleDatePickerOverlay
import com.example.totalcheck.ui.main.reminder.ConfigureReminderModalBody
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.rememberTactileSounds

private val MODAL_ENTRANCE_EASING = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private const val MODAL_SCRIM_ENTER_MS = 200
private const val MODAL_PANEL_ENTER_MS = 250
private const val MODAL_EXIT_MS = 150
private const val MODAL_SCRIM_MAX_ALPHA = 0.48f
private val MODAL_TRANSLATE_Y = 20.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScopedModalHost(
    modalContent: ChecklistModalContent?,
    isOpen: Boolean,
    sessionKey: Int,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onConfirmCreate: (String) -> Unit,
    onConfirmImport: (title: String, items: List<ParsedItemDraft>) -> Unit = { _, _ -> },
    onConfirmRename: (ChecklistEntity, String) -> Unit,
    onConfirmDelete: (ChecklistEntity) -> Unit,
    onSaveReminder: (
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String,
        targetDateEpochDay: Long?,
        liveUpdateEnabled: Boolean,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _ -> },
    onDeleteReminder: (reminderId: Long, scheduleKind: String) -> Unit = { _, _ -> },
    onSaveLiveUpdateSchedule: (
        checklistId: Long,
        itemId: Long?,
        isAlwaysOn: Boolean,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long?,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
        legacyReminderToClearLiveFlag: ReminderEntity?,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onDisableLiveUpdateSchedule: (
        checklistId: Long,
        itemId: Long?,
        legacyReminderToClearLiveFlag: ReminderEntity?,
    ) -> Unit = { _, _, _ -> },
    onSaveChecklistLiveEmoji: (checklistId: Long, emoji: String?) -> Unit = { _, _ -> },
    @Suppress("UNUSED_PARAMETER")
    onSendTestReminder: (
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
    ) -> Unit = { _, _, _, _, _, _ -> },
    onNotificationPermissionDenied: () -> Unit = {},
    globalTagPool: ImmutableList<TagDefinition> = ImmutableList(TagCatalog.DEFAULT_SEED_TAGS),
    checklistTagPools: ImmutableMap<Long, List<TagDefinition>> = ImmutableMap(emptyMap()),
    onSaveItemTags: (
        checklistId: Long,
        itemId: Long,
        previousTags: List<String>,
        tags: List<String>,
    ) -> Unit = { _, _, _, _ -> },
    onSelectFilterTag: (tagToken: String?, checklistId: Long) -> Unit = { _, _ -> },
    allChecklists: ImmutableList<ChecklistEntity> = ImmutableList(emptyList()),
    itemsByChecklist: ImmutableMap<Long, List<CheckItemEntity>> = ImmutableMap(emptyMap()),
    onConfirmMigrateItem: (item: CheckItemEntity, targetChecklistId: Long, updatedLabel: String) -> Unit = { _, _, _ -> },
    onSwitchToCreateChecklist: () -> Unit = {},
    onSaveCustomThemeColors: (primaryArgb: Int?, tertiaryArgb: Int?) -> Unit = { _, _ -> },
    liveUpdateState: MainLiveUpdateState = MainLiveUpdateState(),
    onSelectLiveUpdateChannelMode: (LiveUpdateChannelMode) -> Unit = {},
    onExited: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val navBarInsets = WindowInsets.navigationBars
    val isImeVisible = WindowInsets.isImeVisible
    val isImeVisibleState = rememberUpdatedState(isImeVisible)

    // 跨會話記憶裝置軟鍵盤實測高度，使輸入型彈窗開啟第一幀即精準停駐於鍵盤上方最終位置，完全不產生二次上移位移
    val defaultImeExtraPx = with(density) { 300.dp.toPx() }
    var rememberedImeExtraPx by remember { mutableFloatStateOf(defaultImeExtraPx) }
    LaunchedEffect(density) {
        val minKeyboardPx = with(density) { 120.dp.toPx() }
        snapshotFlow {
            (imeInsets.getBottom(density) - navBarInsets.getBottom(density)).toFloat()
        }.collectLatest { imeExtra ->
            if (imeExtra > minKeyboardPx) {
                delay(180L)
                rememberedImeExtraPx = imeExtra
            }
        }
    }

    if (modalContent == null) return

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val translateYPx = with(density) { MODAL_TRANSLATE_Y.toPx() }

    val isTextInputModal = modalContent is ChecklistModalContent.CreateChecklist ||
        modalContent is ChecklistModalContent.RenameChecklist
    val supportsDynamicIme = isTextInputModal ||
        modalContent is ChecklistModalContent.ConfigureReminder ||
        modalContent is ChecklistModalContent.CustomizeThemeColors ||
        modalContent is ChecklistModalContent.SelectChecklistLiveEmoji
    var expectImeForModal by remember(sessionKey) { mutableStateOf(isTextInputModal) }
    var isPrimaryInputFocused by remember(sessionKey) { mutableStateOf(false) }
    var isTitleInputFocused by remember(sessionKey) { mutableStateOf(false) }
    val isAnyInputFocused = isPrimaryInputFocused || isTitleInputFocused
    var lastImeHiddenUptimeMs by remember(sessionKey) { mutableLongStateOf(0L) }
    var activeCancelSignal by remember(sessionKey) { mutableIntStateOf(0) }
    var systemImeHideSignal by remember(sessionKey) { mutableIntStateOf(0) }
    var activeDatePickerRequest by remember(sessionKey) {
        mutableStateOf<Pair<Long?, (Long) -> Unit>?>(null)
    }
    val dismissImeAndFocus: () -> Unit = {
        lastImeHiddenUptimeMs = SystemClock.uptimeMillis()
        expectImeForModal = false
        isPrimaryInputFocused = false
        isTitleInputFocused = false
        activeCancelSignal++
        keyboardController?.hide()
        focusManager.clearFocus()
    }
    val dismissImeOrCloseModal: () -> Unit = {
        val nowMs = SystemClock.uptimeMillis()
        val imeExtraPx = (imeInsets.getBottom(density) - navBarInsets.getBottom(density)).coerceAtLeast(0)
        val recentlyClosedIme = (nowMs - lastImeHiddenUptimeMs) < 280L
        if (
            imeExtraPx > with(density) { 24.dp.roundToPx() } ||
            isImeVisibleState.value ||
            expectImeForModal ||
            isAnyInputFocused ||
            recentlyClosedIme
        ) {
            dismissImeAndFocus()
        } else {
            onRequestClose(true)
        }
    }
    val tactileHaptics = rememberTactileHaptics()
    val tactileSounds = rememberTactileSounds()
    val isAnyInputFocusedState = rememberUpdatedState(isAnyInputFocused)
    val dismissImeAndFocusState = rememberUpdatedState(dismissImeAndFocus)
    val onRequestCloseState = rememberUpdatedState(onRequestClose)
    val currentImeExtraPx = (imeInsets.getBottom(density) - navBarInsets.getBottom(density))
        .coerceAtLeast(0)
        .toFloat()
    val sessionAnchorImePx = remember(sessionKey) {
        if (isTextInputModal) {
            maxOf(rememberedImeExtraPx, currentImeExtraPx)
        } else {
            0f
        }
    }
    val modalImeLiftAnim = remember(sessionKey) { Animatable(sessionAnchorImePx) }

    val scrimProgress = remember { Animatable(0f) }
    val panelProgress = remember { Animatable(0f) }

    val primaryFocus = remember(sessionKey) { FocusRequester() }
    val cancelFocus = remember(sessionKey) { FocusRequester() }
    val confirmFocus = remember(sessionKey) { FocusRequester() }

    LaunchedEffect(isOpen, sessionKey) {
        if (isOpen) {
            tactileSounds.playModalOpen()
        } else {
            tactileSounds.playModalClose()
        }
    }

    LaunchedEffect(isOpen, sessionKey, isReducedMotion) {
        if (isOpen) {
            if (modalContent is ChecklistModalContent.DeleteChecklistConfirm) {
                runCatching { cancelFocus.requestFocus() }
            }
            // 輸入型彈窗於首幀立即同步請求焦點與喚起軟鍵盤，與遮罩及面板入場動效同時展開
            if (isTextInputModal) {
                expectImeForModal = true
                runCatching {
                    primaryFocus.requestFocus()
                    keyboardController?.show()
                }
            }
            if (isReducedMotion) {
                scrimProgress.snapTo(1f)
                panelProgress.snapTo(1f)
            } else {
                coroutineScope {
                    launch {
                        scrimProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = MODAL_SCRIM_ENTER_MS,
                                easing = LinearEasing
                            )
                        )
                    }
                    launch {
                        panelProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = MODAL_PANEL_ENTER_MS,
                                easing = MODAL_ENTRANCE_EASING
                            )
                        )
                    }
                }
            }
        } else {
            keyboardController?.hide()
            if (isReducedMotion) {
                scrimProgress.snapTo(0f)
                panelProgress.snapTo(0f)
            } else {
                coroutineScope {
                    launch {
                        scrimProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(
                                durationMillis = MODAL_EXIT_MS,
                                easing = LinearEasing
                            )
                        )
                    }
                    launch {
                        panelProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(
                                durationMillis = MODAL_EXIT_MS,
                                easing = MODAL_ENTRANCE_EASING
                            )
                        )
                    }
                }
            }
            onExited()
        }
    }

    // 追蹤鍵盤於當前彈窗會話中的實際展開與退場：若使用者以系統操作直接收起鍵盤，即刻解除上方鎖定並平滑歸位
    LaunchedEffect(isOpen, sessionKey, supportsDynamicIme, expectImeForModal) {
        if (!isOpen || !supportsDynamicIme || !expectImeForModal) return@LaunchedEffect
        var hasSeenImeOpen = false
        var peakImeExtraPx = 0f
        val openThresholdPx = with(density) { 40.dp.toPx() }
        val dropTriggerPx = with(density) { 12.dp.toPx() }

        snapshotFlow {
            val imeExtra = (imeInsets.getBottom(density) - navBarInsets.getBottom(density))
                .coerceAtLeast(0)
                .toFloat()
            imeExtra to isImeVisibleState.value
        }.collect { (imeExtra, imeVisible) ->
            if (imeExtra > openThresholdPx && imeVisible) {
                hasSeenImeOpen = true
                if (imeExtra > peakImeExtraPx) {
                    peakImeExtraPx = imeExtra
                }
            } else if (hasSeenImeOpen && (!imeVisible || imeExtra < peakImeExtraPx - dropTriggerPx)) {
                hasSeenImeOpen = false
                peakImeExtraPx = 0f
                lastImeHiddenUptimeMs = SystemClock.uptimeMillis()
                expectImeForModal = false
                isPrimaryInputFocused = false
                isTitleInputFocused = false
                systemImeHideSignal++
                focusManager.clearFocus()
            }
        }
    }

    // 協調輸入型與動態直輸彈窗垂直落點：支援 false <-> true 雙向平滑抬升與精準歸位中央
    LaunchedEffect(isOpen, supportsDynamicIme, expectImeForModal, rememberedImeExtraPx, isReducedMotion, sessionKey) {
        if (!isOpen || !supportsDynamicIme) return@LaunchedEffect
        if (expectImeForModal) {
            val targetLift = maxOf(
                sessionAnchorImePx,
                rememberedImeExtraPx,
                (imeInsets.getBottom(density) - navBarInsets.getBottom(density))
                    .coerceAtLeast(0)
                    .toFloat()
            )
            if (abs(modalImeLiftAnim.value - targetLift) > 1f) {
                if (isReducedMotion) {
                    modalImeLiftAnim.snapTo(targetLift)
                } else {
                    modalImeLiftAnim.animateTo(
                        targetValue = targetLift,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }
        } else {
            if (abs(modalImeLiftAnim.value) > 0.5f) {
                if (isReducedMotion) {
                    modalImeLiftAnim.snapTo(0f)
                } else {
                    modalImeLiftAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    BackHandler(enabled = isOpen) {
        dismissImeOrCloseModal()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(50f)
    ) {
        // 局部遮罩層：200ms 線性淡入 / 150ms 線性淡出，攔截背景觸控與翻頁
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("modal_scrim")
                .graphicsLayer {
                    alpha = scrimProgress.value.coerceIn(0f, 1f)
                }
                .drawBehind {
                    drawRect(color = Color.Black.copy(alpha = MODAL_SCRIM_MAX_ALPHA))
                }
                .pointerInput(isOpen, sessionKey) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val edgeGuardPx = 28.dp.toPx()
                        if (down.position.x < edgeGuardPx || down.position.x > size.width - edgeGuardPx) {
                            return@awaitEachGesture
                        }
                        down.consume()
                        val slop = viewConfiguration.touchSlop
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || change.isConsumed || event.type == PointerEventType.Exit) {
                                cancelled = true
                                break
                            }
                            val dist = hypot(
                                change.position.x - down.position.x,
                                change.position.y - down.position.y
                            )
                            if (dist > slop) {
                                cancelled = true
                            }
                            change.consume()
                            if (!change.pressed) {
                                if (!cancelled && isOpen && dist <= slop) {
                                    tactileHaptics.performUiClick()
                                    val imeExtraPx = (imeInsets.getBottom(density) - navBarInsets.getBottom(density)).coerceAtLeast(0)
                                    if (
                                        imeExtraPx > 24.dp.roundToPx() ||
                                        isImeVisibleState.value ||
                                        isAnyInputFocusedState.value
                                    ) {
                                        dismissImeAndFocusState.value()
                                    } else {
                                        onRequestCloseState.value(true)
                                    }
                                }
                                break
                            }
                        }
                    }
                }
        )

        val isTopAnchoredModal = modalContent is ChecklistModalContent.CreateChecklist
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isTopAnchoredModal) {
                        Modifier
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp)
                    } else {
                        Modifier
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                            .graphicsLayer {
                                translationY = -modalImeLiftAnim.value * 0.5f
                            }
                    }
                ),
            contentAlignment = if (isTopAnchoredModal) Alignment.TopCenter else Alignment.Center
        ) {
            when (modalContent) {
                is ChecklistModalContent.CreateChecklist -> CreateChecklistModalBody(
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    isImeVisibleProvider = { isImeVisibleState.value },
                    onExpectImeChange = { expectImeForModal = it },
                    onPrimaryInputFocusedChange = { isPrimaryInputFocused = it },
                    onTitleInputFocusedChange = { isTitleInputFocused = it },
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onConfirmCreate = onConfirmCreate,
                    onConfirmImport = onConfirmImport,
                )

                is ChecklistModalContent.RenameChecklist -> RenameChecklistModalBody(
                    checklist = modalContent.checklist,
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onExpectImeChange = { expectImeForModal = it },
                    onPrimaryInputFocusedChange = { isPrimaryInputFocused = it },
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onConfirmRename = onConfirmRename,
                )

                is ChecklistModalContent.DeleteChecklistConfirm -> DeleteChecklistConfirmModalBody(
                    checklist = modalContent.checklist,
                    itemCount = modalContent.itemCount,
                    isOpen = isOpen,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onConfirmDelete = onConfirmDelete,
                )

                is ChecklistModalContent.ConfigureReminder -> ConfigureReminderModalBody(
                    modalContent = modalContent,
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    activeCancelSignal = activeCancelSignal,
                    systemImeHideSignal = systemImeHideSignal,
                    onExpectImeChange = { expectImeForModal = it },
                    onPrimaryInputFocusedChange = { isPrimaryInputFocused = it },
                    onLastImeHiddenUptimeChange = { lastImeHiddenUptimeMs = it },
                    onOpenDatePicker = { initialEpochDay, onConfirm ->
                        activeDatePickerRequest = initialEpochDay to onConfirm
                    },
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onSaveReminder = onSaveReminder,
                    onDeleteReminder = onDeleteReminder,
                    onSaveLiveUpdateSchedule = onSaveLiveUpdateSchedule,
                    onDisableLiveUpdateSchedule = onDisableLiveUpdateSchedule,
                    onNotificationPermissionDenied = onNotificationPermissionDenied,
                )

                is ChecklistModalContent.ItemTagPicker -> ItemTagPickerModalBody(
                    modalContent = modalContent,
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    globalTagPool = globalTagPool.items,
                    checklistTagPools = checklistTagPools.map,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onSaveItemTags = onSaveItemTags,
                )

                is ChecklistModalContent.SelectFilterTag -> SelectFilterTagModalBody(
                    modalContent = modalContent,
                    isOpen = isOpen,
                    globalTagPool = globalTagPool.items,
                    checklistTagPools = checklistTagPools.map,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onSelectFilterTag = onSelectFilterTag,
                )

                is ChecklistModalContent.MigrateItem -> MigrateItemModalBody(
                    modalContent = modalContent,
                    isOpen = isOpen,
                    allChecklists = allChecklists.items,
                    itemsByChecklist = itemsByChecklist.map,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onConfirmMigrateItem = onConfirmMigrateItem,
                    onSwitchToCreateChecklist = onSwitchToCreateChecklist,
                )

                is ChecklistModalContent.CustomizeThemeColors -> CustomizeThemeColorsModalBody(
                    modalContent = modalContent,
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onExpectImeChange = { expectImeForModal = it },
                    onPrimaryInputFocusedChange = { isPrimaryInputFocused = it },
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onSaveCustomThemeColors = onSaveCustomThemeColors,
                )

                is ChecklistModalContent.LiveUpdateDiagnostics -> LiveUpdateDiagnosticsModalBody(
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    liveUpdateState = liveUpdateState,
                    allChecklists = allChecklists.items,
                    itemsByChecklist = itemsByChecklist.map,
                    onSelectChannelMode = onSelectLiveUpdateChannelMode,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                )

                is ChecklistModalContent.SelectChecklistLiveEmoji -> ChecklistLiveEmojiPickerModalBody(
                    modalContent = modalContent,
                    sessionKey = sessionKey,
                    isOpen = isOpen,
                    panelProgressProvider = { panelProgress.value },
                    translateYPx = translateYPx,
                    isReducedMotion = isReducedMotion,
                    primaryFocus = primaryFocus,
                    cancelFocus = cancelFocus,
                    confirmFocus = confirmFocus,
                    onExpectImeChange = { expectImeForModal = it },
                    onPrimaryInputFocusedChange = { isPrimaryInputFocused = it },
                    onDismissRequest = dismissImeOrCloseModal,
                    onRequestClose = onRequestClose,
                    onSaveChecklistLiveEmoji = onSaveChecklistLiveEmoji,
                )
            }
        }

        // [HOOK-05] 局部模態膠囊日曆彈窗覆蓋層（置於 ScopedModalHost 最頂層且保留底層提醒彈窗狀態）
        CapsuleDatePickerOverlay(
            visible = isOpen && activeDatePickerRequest != null,
            initialDateEpochDay = activeDatePickerRequest?.first,
            onDismiss = { activeDatePickerRequest = null },
            onConfirmDate = { selectedEpochDay ->
                val callback = activeDatePickerRequest?.second
                activeDatePickerRequest = null
                callback?.invoke(selectedEpochDay)
            },
            modifier = Modifier.zIndex(10f)
        )
    }
}
