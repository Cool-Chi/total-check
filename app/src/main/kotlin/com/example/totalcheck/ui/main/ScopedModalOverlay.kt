package com.example.totalcheck.ui.main

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.parser.ChecklistTextParser
import com.example.totalcheck.data.parser.ImportFormatMode
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.theme.LocalReducedMotion
import java.time.LocalTime
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private val MODAL_ENTRANCE_EASING = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private const val MODAL_SCRIM_ENTER_MS = 200
private const val MODAL_PANEL_ENTER_MS = 250
private const val MODAL_EXIT_MS = 150
private const val MODAL_START_SCALE = 0.92f
private const val MODAL_SCRIM_MAX_ALPHA = 0.48f
private val MODAL_TRANSLATE_Y = 20.dp

@Immutable
internal sealed interface ChecklistModalContent {
    data object CreateChecklist : ChecklistModalContent
    data class RenameChecklist(val checklist: ChecklistEntity) : ChecklistModalContent
    data class DeleteChecklistConfirm(
        val checklist: ChecklistEntity,
        val itemCount: Int
    ) : ChecklistModalContent
    data class ConfigureReminder(
        val checklist: ChecklistEntity,
        val item: CheckItemEntity? = null,
        val existingReminder: ReminderEntity? = null,
        val existingAutoRestore: ReminderEntity? = null,
        val initialScheduleKind: String = ReminderEntity.KIND_REMINDER,
    ) : ChecklistModalContent
    data class ArchivedItems(
        val checklist: ChecklistEntity,
    ) : ChecklistModalContent
    data class ItemTagPicker(
        val item: CheckItemEntity,
        val checklistId: Long,
    ) : ChecklistModalContent
    data class SelectFilterTag(
        val activeTagToken: String?,
        val checklistId: Long,
    ) : ChecklistModalContent
    data class MigrateItem(
        val item: CheckItemEntity,
        val pendingLabel: String,
        val sourceChecklistId: Long,
    ) : ChecklistModalContent
}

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
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onDeleteReminder: (reminderId: Long, scheduleKind: String) -> Unit = { _, _ -> },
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
    archivedItemsByChecklist: Map<Long, List<CheckItemEntity>> = emptyMap(),
    onUnarchiveItem: (CheckItemEntity) -> Unit = {},
    onDeleteArchivedItemForever: (CheckItemEntity) -> Unit = {},
    globalTagPool: List<TagDefinition> = TagCatalog.DEFAULT_SEED_TAGS,
    checklistTagPools: Map<Long, List<TagDefinition>> = emptyMap(),
    onSaveItemTags: (
        checklistId: Long,
        itemId: Long,
        previousTags: List<String>,
        tags: List<String>,
    ) -> Unit = { _, _, _, _ -> },
    onSelectFilterTag: (tagToken: String?, checklistId: Long) -> Unit = { _, _ -> },
    allChecklists: List<ChecklistEntity> = emptyList(),
    itemsByChecklist: Map<Long, List<CheckItemEntity>> = emptyMap(),
    onConfirmMigrateItem: (item: CheckItemEntity, targetChecklistId: Long, updatedLabel: String) -> Unit = { _, _, _ -> },
    onSwitchToCreateChecklist: () -> Unit = {},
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

    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val translateYPx = with(density) { MODAL_TRANSLATE_Y.toPx() }

    val isTextInputModal = modalContent is ChecklistModalContent.CreateChecklist ||
        modalContent is ChecklistModalContent.RenameChecklist
    val supportsDynamicIme = isTextInputModal ||
        modalContent is ChecklistModalContent.ConfigureReminder
    var expectImeForModal by remember(sessionKey) { mutableStateOf(isTextInputModal) }
    var isPrimaryInputFocused by remember(sessionKey) { mutableStateOf(false) }
    var isTitleInputFocused by remember(sessionKey) { mutableStateOf(false) }
    val isAnyInputFocused = isPrimaryInputFocused || isTitleInputFocused
    var lastImeHiddenUptimeMs by remember(sessionKey) { mutableLongStateOf(0L) }
    var activeCancelSignal by remember(sessionKey) { mutableIntStateOf(0) }
    var systemImeHideSignal by remember(sessionKey) { mutableIntStateOf(0) }
    val dismissImeAndFocus: () -> Unit = {
        lastImeHiddenUptimeMs = android.os.SystemClock.uptimeMillis()
        expectImeForModal = false
        isPrimaryInputFocused = false
        isTitleInputFocused = false
        activeCancelSignal++
        keyboardController?.hide()
        focusManager.clearFocus()
    }
    val dismissImeOrCloseModal: () -> Unit = {
        val nowMs = android.os.SystemClock.uptimeMillis()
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
                lastImeHiddenUptimeMs = android.os.SystemClock.uptimeMillis()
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
                is ChecklistModalContent.CreateChecklist -> {
                    val defaultImportTitle = stringResource(R.string.import_default_checklist_title)
                    var isQuickImportMode by remember(sessionKey) { mutableStateOf(false) }
                    var name by remember(sessionKey) { mutableStateOf("") }
                    var rawImportText by remember(sessionKey) { mutableStateOf("") }
                    var fileFallbackTitle by remember(sessionKey) { mutableStateOf<String?>(null) }
                    var previewTitle by remember(sessionKey) { mutableStateOf("") }
                    var hasEditedTitleManually by remember(sessionKey) { mutableStateOf(false) }
                    var previewItems by remember(sessionKey) { mutableStateOf<List<ParsedItemDraft>>(emptyList()) }

                    val parsedDraft = remember(rawImportText) {
                        ChecklistTextParser.parse(rawImportText)
                    }

                    val applyImportSource: (newText: String, fallbackDocTitle: String?) -> Unit = { newText, fallbackDocTitle ->
                        rawImportText = newText
                        fileFallbackTitle = fallbackDocTitle
                        val parsed = ChecklistTextParser.parse(newText)
                        previewItems = parsed.items
                        if (!hasEditedTitleManually || previewTitle.isBlank()) {
                            previewTitle = parsed.title.ifBlank {
                                fallbackDocTitle?.takeIf { it.isNotBlank() } ?: defaultImportTitle
                            }
                        }
                    }

                    LaunchedEffect(rawImportText.isBlank()) {
                        if (rawImportText.isBlank()) {
                            isTitleInputFocused = false
                        }
                    }

                    val documentLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument()
                    ) { uri: Uri? ->
                        if (uri != null) {
                            val loaded = readImportDocumentFromUri(context, uri)
                            if (loaded != null) {
                                isQuickImportMode = true
                                expectImeForModal = false
                                isPrimaryInputFocused = false
                                isTitleInputFocused = false
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                hasEditedTitleManually = false
                                applyImportSource(loaded.content, loaded.titleFallback)
                            }
                        }
                    }

                    val switchToQuickImportWithClipboard: (hideImeWhenClipboardHasText: Boolean) -> Unit = { hideOnHit ->
                        isQuickImportMode = true
                        val clipText = clipboardManager.getText()?.text.orEmpty()
                        if (clipText.isNotBlank()) {
                            hasEditedTitleManually = false
                            applyImportSource(clipText, fileFallbackTitle)
                            if (hideOnHit) {
                                expectImeForModal = false
                                isPrimaryInputFocused = false
                                isTitleInputFocused = false
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                        } else {
                            expectImeForModal = false
                            isPrimaryInputFocused = false
                            isTitleInputFocused = false
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }
                    }

                    val confirmEnabled = if (isQuickImportMode) {
                        previewItems.isNotEmpty() && previewTitle.isNotBlank()
                    } else {
                        name.isNotBlank()
                    }

                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = true,
                        confirmEnabled = confirmEnabled,
                        animateSize = true,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal,
                        headerContent = {
                            Text(
                                text = stringResource(R.string.dialog_create_checklist_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            // Liquid Tab Indicator: 空白清單 vs 快速匯入
                            LiquidTabBar(
                                labels = listOf(
                                    stringResource(R.string.modal_tab_blank_list),
                                    stringResource(R.string.modal_tab_quick_import)
                                ),
                                selectedIndex = if (isQuickImportMode) 1 else 0,
                                onSelect = { index ->
                                    if (index == 0) {
                                        isQuickImportMode = false
                                        isPrimaryInputFocused = false
                                        isTitleInputFocused = false
                                        expectImeForModal = isImeVisibleState.value
                                    } else {
                                        isQuickImportMode = true
                                        expectImeForModal = false
                                        isPrimaryInputFocused = false
                                        isTitleInputFocused = false
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        },
                        footerContent = { onFocusIndexChanged ->
                            // 共用固定底部操作列（兩頁位置與間距完全統一，且永遠停駐於鍵盤正上方不被遮擋）
                            Spacer(modifier = Modifier.height(14.dp))
                            ModalActionRow(
                                cancelFocus = cancelFocus,
                                confirmFocus = confirmFocus,
                                confirmLabel = if (isQuickImportMode) {
                                    stringResource(R.string.action_import_create_count, previewItems.size)
                                } else {
                                    stringResource(R.string.action_create)
                                },
                                confirmEnabled = confirmEnabled,
                                isDestructive = false,
                                onFocusIndexChanged = { btnIdx -> onFocusIndexChanged(1 + btnIdx) },
                                onCancel = { if (isOpen) onRequestClose(true) },
                                onConfirm = {
                                    if (isQuickImportMode) {
                                        if (isOpen && previewItems.isNotEmpty() && previewTitle.isNotBlank()) {
                                            onConfirmImport(previewTitle.trim(), previewItems)
                                        }
                                    } else {
                                        if (isOpen) onConfirmCreate(name)
                                    }
                                }
                            )
                        }
                    ) { onFocusIndexChanged ->
                        val auxButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)

                        if (!isQuickImportMode) {
                            // 第一層：主輸入框優先
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(primaryFocus)
                                    .onFocusChanged {
                                        val focused = it.hasFocus || it.isFocused
                                        isPrimaryInputFocused = focused
                                        if (focused) {
                                            onFocusIndexChanged(0)
                                            expectImeForModal = true
                                        }
                                    },
                                placeholder = {
                                    Text(stringResource(R.string.dialog_create_checklist_placeholder))
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (isOpen && name.isNotBlank()) onConfirmCreate(name)
                                    }
                                )
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            // 第二層：統一膠囊輔助按鈕列
                            TactileButton(
                                onClick = { switchToQuickImportWithClipboard(true) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(50),
                                containerColor = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer,
                                contentPadding = auxButtonPadding
                            ) {
                                Text(
                                    text = stringResource(R.string.action_import_from_clipboard_shortcut),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            // 第一層：主輸入框優先（單行起始高度與空白清單一致，可自動延展至 4 行）
                            OutlinedTextField(
                                value = rawImportText,
                                onValueChange = { newText ->
                                    applyImportSource(newText, fileFallbackTitle)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(primaryFocus)
                                    .onFocusChanged {
                                        val focused = it.hasFocus || it.isFocused
                                        isPrimaryInputFocused = focused
                                        if (focused) {
                                            onFocusIndexChanged(0)
                                            expectImeForModal = true
                                        }
                                    },
                                placeholder = {
                                    Text(text = stringResource(R.string.import_raw_text_placeholder))
                                },
                                minLines = 1,
                                maxLines = 4,
                                shape = RoundedCornerShape(16.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            // 第二層：統一膠囊輔助按鈕列（貼上剪貼簿 + 選擇文檔）
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TactileButton(
                                    onClick = { switchToQuickImportWithClipboard(true) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(50),
                                    containerColor = colorScheme.secondaryContainer,
                                    contentColor = colorScheme.onSecondaryContainer,
                                    contentPadding = auxButtonPadding
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_paste_clipboard),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TactileButton(
                                    onClick = {
                                        documentLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(50),
                                    containerColor = colorScheme.tertiaryContainer,
                                    contentColor = colorScheme.onTertiaryContainer,
                                    contentPadding = auxButtonPadding
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_select_document),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (rawImportText.isBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                val aiPromptText = stringResource(R.string.import_ai_prompt_text)
                                var promptCopied by remember(sessionKey) { mutableStateOf(false) }
                                LaunchedEffect(promptCopied) {
                                    if (promptCopied) {
                                        delay(1500L)
                                        promptCopied = false
                                    }
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.import_ai_prompt_title),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = aiPromptText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        TactileIconButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(aiPromptText))
                                                promptCopied = true
                                            },
                                            modifier = Modifier.size(34.dp),
                                            shape = CircleShape,
                                            containerColor = if (promptCopied) {
                                                colorScheme.primaryContainer
                                            } else {
                                                colorScheme.surfaceContainerHighest
                                            },
                                            contentColor = if (promptCopied) {
                                                colorScheme.onPrimaryContainer
                                            } else {
                                                colorScheme.onSurfaceVariant
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (promptCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                contentDescription = stringResource(
                                                    if (promptCopied) R.string.import_ai_prompt_copied else R.string.cd_copy_ai_prompt
                                                ),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (rawImportText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedTextField(
                                    value = previewTitle,
                                    onValueChange = { updatedTitle ->
                                        hasEditedTitleManually = true
                                        previewTitle = updatedTitle
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged {
                                            val focused = it.hasFocus || it.isFocused
                                            isTitleInputFocused = focused
                                            if (focused) {
                                                expectImeForModal = true
                                            }
                                        },
                                    label = { Text(stringResource(R.string.dialog_checklist_name_label)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            expectImeForModal = false
                                            isPrimaryInputFocused = false
                                            isTitleInputFocused = false
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                        }
                                    )
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                val statsText = when {
                                    previewItems.isEmpty() || parsedDraft.detectedMode == ImportFormatMode.EMPTY ->
                                        stringResource(R.string.import_preview_empty_hint)
                                    parsedDraft.detectedMode == ImportFormatMode.SINGLE_LINE ->
                                        stringResource(R.string.import_preview_stats_single_line, previewItems.size)
                                    else ->
                                        stringResource(R.string.import_preview_stats_multiline, previewItems.size)
                                }
                                val statsContainer = if (previewItems.isNotEmpty()) {
                                    colorScheme.primaryContainer.copy(alpha = 0.65f)
                                } else {
                                    colorScheme.errorContainer.copy(alpha = 0.65f)
                                }
                                val statsColor = if (previewItems.isNotEmpty()) {
                                    colorScheme.onPrimaryContainer
                                } else {
                                    colorScheme.onErrorContainer
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = statsContainer
                                ) {
                                    Text(
                                        text = statsText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = statsColor,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }

                                if (previewItems.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 188.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        previewItems.forEachIndexed { idx, draft ->
                                            PreviewDraftCapsuleRow(
                                                draft = draft,
                                                onToggleChecked = {
                                                    previewItems = previewItems.toMutableList().also { list ->
                                                        list[idx] = list[idx].copy(isChecked = !list[idx].isChecked)
                                                    }
                                                },
                                                onRemove = {
                                                    previewItems = previewItems.toMutableList().also { list ->
                                                        list.removeAt(idx)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is ChecklistModalContent.RenameChecklist -> {
                    var nameInput by remember(sessionKey) {
                        mutableStateOf(
                            TextFieldValue(
                                text = modalContent.checklist.name,
                                selection = TextRange(modalContent.checklist.name.length)
                            )
                        )
                    }
                    val confirmEnabled = nameInput.text.isNotBlank()
                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = true,
                        confirmEnabled = confirmEnabled,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal
                    ) { onFocusIndexChanged ->
                        Text(
                            text = stringResource(R.string.dialog_rename_checklist_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(primaryFocus)
                                .onFocusChanged {
                                    val focused = it.hasFocus || it.isFocused
                                    isPrimaryInputFocused = focused
                                    if (focused) {
                                        onFocusIndexChanged(0)
                                        expectImeForModal = true
                                    }
                                },
                            label = { Text(stringResource(R.string.dialog_checklist_name_label)) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (isOpen && nameInput.text.isNotBlank()) {
                                        onConfirmRename(modalContent.checklist, nameInput.text)
                                    }
                                }
                            )
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        ModalActionRow(
                            cancelFocus = cancelFocus,
                            confirmFocus = confirmFocus,
                            confirmLabel = stringResource(R.string.action_save),
                            confirmEnabled = confirmEnabled,
                            isDestructive = false,
                            onFocusIndexChanged = { btnIdx -> onFocusIndexChanged(1 + btnIdx) },
                            onCancel = { if (isOpen) onRequestClose(true) },
                            onConfirm = { if (isOpen) onConfirmRename(modalContent.checklist, nameInput.text) }
                        )
                    }
                }

                is ChecklistModalContent.DeleteChecklistConfirm -> {
                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = false,
                        confirmEnabled = true,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal
                    ) { onFocusIndexChanged ->
                        Text(
                            text = stringResource(R.string.dialog_delete_checklist_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (modalContent.itemCount > 0) {
                                stringResource(
                                    R.string.dialog_delete_checklist_message,
                                    modalContent.checklist.name,
                                    modalContent.itemCount
                                )
                            } else {
                                stringResource(
                                    R.string.dialog_delete_checklist_empty_message,
                                    modalContent.checklist.name
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        ModalActionRow(
                            cancelFocus = cancelFocus,
                            confirmFocus = confirmFocus,
                            confirmLabel = stringResource(R.string.action_delete),
                            confirmEnabled = true,
                            isDestructive = true,
                            onFocusIndexChanged = onFocusIndexChanged,
                            onCancel = { if (isOpen) onRequestClose(true) },
                            onConfirm = { if (isOpen) onConfirmDelete(modalContent.checklist) }
                        )
                    }
                }

                is ChecklistModalContent.ConfigureReminder -> {
                    val targetChecklist = modalContent.checklist
                    val targetItem = modalContent.item
                    val existingReminder = modalContent.existingReminder
                    val existingAutoRestore = modalContent.existingAutoRestore

                    var activeTabIndex by remember(sessionKey) {
                        mutableIntStateOf(
                            if (targetItem != null && modalContent.initialScheduleKind == ReminderEntity.KIND_AUTO_RESTORE) {
                                1
                            } else {
                                0
                            }
                        )
                    }
                    val isAutoRestoreMode = targetItem != null && activeTabIndex == 1
                    val activeScheduleKind = if (isAutoRestoreMode) {
                        ReminderEntity.KIND_AUTO_RESTORE
                    } else {
                        ReminderEntity.KIND_REMINDER
                    }

                    val initialRemTime = remember(sessionKey) {
                        if (existingReminder != null) {
                            existingReminder.hour to existingReminder.minute
                        } else {
                            val now = LocalTime.now()
                            now.hour to now.minute
                        }
                    }
                    val initialAutoRestoreTime = remember(sessionKey) {
                        if (existingAutoRestore != null) {
                            existingAutoRestore.hour to existingAutoRestore.minute
                        } else {
                            val now = LocalTime.now()
                            now.hour to now.minute
                        }
                    }

                    var remHour by remember(sessionKey) { mutableIntStateOf(initialRemTime.first) }
                    var remMinute by remember(sessionKey) { mutableIntStateOf(initialRemTime.second) }
                    var remMask by remember(sessionKey) {
                        mutableIntStateOf(existingReminder?.repeatDaysBitmask ?: 0)
                    }
                    var onlyIfUnchecked by remember(sessionKey) {
                        mutableStateOf(existingReminder?.onlyIfUnchecked ?: true)
                    }

                    var arHour by remember(sessionKey) { mutableIntStateOf(initialAutoRestoreTime.first) }
                    var arMinute by remember(sessionKey) { mutableIntStateOf(initialAutoRestoreTime.second) }
                    var arMask by remember(sessionKey) {
                        mutableIntStateOf(existingAutoRestore?.repeatDaysBitmask ?: 0)
                    }

                    val selectedHour = if (isAutoRestoreMode) arHour else remHour
                    val selectedMinute = if (isAutoRestoreMode) arMinute else remMinute
                    val repeatMask = if (isAutoRestoreMode) arMask else remMask

                    var isDirectInputMode by remember(sessionKey) { mutableStateOf(false) }
                    var smartTimeState by remember(sessionKey) { mutableStateOf(SmartTimeInputState()) }
                    var invalidShakeSignal by remember(sessionKey) { mutableIntStateOf(0) }
                    var pendingPermissionAction by remember(sessionKey) {
                        mutableStateOf<Pair<Boolean, () -> Unit>?>(null)
                    }
                    val notificationPermissionLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        val pending = pendingPermissionAction
                        pendingPermissionAction = null
                        if (granted) {
                            pending?.second?.invoke()
                        } else {
                            if (pending?.first == true) {
                                pending.second.invoke()
                            }
                            onNotificationPermissionDenied()
                        }
                    }
                    val withNotificationPermission: (runOnDeny: Boolean, action: () -> Unit) -> Unit = { runOnDeny, action ->
                        if (
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            pendingPermissionAction = runOnDeny to action
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            action()
                        }
                    }

                    val modalTitle = when {
                        targetItem == null -> stringResource(R.string.dialog_reminder_checklist_title)
                        isAutoRestoreMode -> stringResource(R.string.dialog_auto_restore_item_title)
                        else -> stringResource(R.string.dialog_reminder_item_title)
                    }
                    val targetLabel = if (targetItem == null) {
                        stringResource(R.string.reminder_target_checklist, targetChecklist.name)
                    } else {
                        stringResource(
                            R.string.reminder_target_item,
                            targetItem.label,
                            targetChecklist.name
                        )
                    }
                    val onlyIfUncheckedTitle = stringResource(
                        if (targetItem == null) {
                            R.string.reminder_only_if_unchecked_checklist_title
                        } else {
                            R.string.reminder_only_if_unchecked_item_title
                        }
                    )

                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = isDirectInputMode,
                        confirmEnabled = true,
                        animateSize = targetItem != null,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal,
                        headerContent = {
                            Text(
                                text = modalTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer.copy(alpha = 0.72f)
                            ) {
                                Text(
                                    text = targetLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                            if (targetItem != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                LiquidTabBar(
                                    labels = listOf(
                                        stringResource(R.string.item_modal_tab_reminder),
                                        stringResource(R.string.item_modal_tab_auto_restore)
                                    ),
                                    selectedIndex = activeTabIndex,
                                    onSelect = { newTab ->
                                        if (newTab != activeTabIndex) {
                                            if (isDirectInputMode) {
                                                val resolved = resolveSmartTime(smartTimeState)
                                                if (resolved != null) {
                                                    if (isAutoRestoreMode) {
                                                        arHour = resolved.first
                                                        arMinute = resolved.second
                                                    } else {
                                                        remHour = resolved.first
                                                        remMinute = resolved.second
                                                    }
                                                }
                                                smartTimeState = SmartTimeInputState()
                                                isDirectInputMode = false
                                                expectImeForModal = false
                                                isPrimaryInputFocused = false
                                                keyboardController?.hide()
                                                focusManager.clearFocus()
                                            }
                                            activeTabIndex = newTab
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("item_schedule_mode_tabs")
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        },
                        footerContent = { onFocusIndexChanged ->
                            Spacer(modifier = Modifier.height(16.dp))
                            ModalActionRow(
                                cancelFocus = cancelFocus,
                                confirmFocus = confirmFocus,
                                confirmLabel = stringResource(
                                    if (isAutoRestoreMode) {
                                        R.string.action_save_auto_restore
                                    } else {
                                        R.string.action_save_reminder
                                    }
                                ),
                                confirmEnabled = true,
                                isDestructive = false,
                                onFocusIndexChanged = onFocusIndexChanged,
                                onCancel = { if (isOpen) onRequestClose(true) },
                                onConfirm = {
                                    if (isOpen) {
                                        var saveHour = selectedHour
                                        var saveMinute = selectedMinute
                                        if (isDirectInputMode) {
                                            if (smartTimeState.hasAnyDigit) {
                                                val resolved = resolveSmartTime(smartTimeState)
                                                if (resolved != null) {
                                                    saveHour = resolved.first
                                                    saveMinute = resolved.second
                                                    if (isAutoRestoreMode) {
                                                        arHour = resolved.first
                                                        arMinute = resolved.second
                                                    } else {
                                                        remHour = resolved.first
                                                        remMinute = resolved.second
                                                    }
                                                } else {
                                                    invalidShakeSignal++
                                                    return@ModalActionRow
                                                }
                                            }
                                            smartTimeState = SmartTimeInputState()
                                            isDirectInputMode = false
                                            expectImeForModal = false
                                            isPrimaryInputFocused = false
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                        }
                                        if (isAutoRestoreMode) {
                                            onSaveReminder(
                                                targetChecklist.id,
                                                targetItem?.id,
                                                saveHour,
                                                saveMinute,
                                                arMask,
                                                false,
                                                ReminderEntity.KIND_AUTO_RESTORE
                                            )
                                        } else {
                                            withNotificationPermission(true) {
                                                onSaveReminder(
                                                    targetChecklist.id,
                                                    targetItem?.id,
                                                    saveHour,
                                                    saveMinute,
                                                    remMask,
                                                    onlyIfUnchecked,
                                                    ReminderEntity.KIND_REMINDER
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    ) { _ ->
                        ReminderConfigBody(
                            sessionKey = sessionKey,
                            selectedHour = selectedHour,
                            selectedMinute = selectedMinute,
                            repeatMask = repeatMask,
                            onlyIfUnchecked = onlyIfUnchecked,
                            hasExistingReminder = if (isAutoRestoreMode) {
                                existingAutoRestore != null
                            } else {
                                existingReminder != null
                            },
                            onlyIfUncheckedTitle = onlyIfUncheckedTitle,
                            isDirectInputMode = isDirectInputMode,
                            smartTimeState = smartTimeState,
                            invalidShakeSignal = invalidShakeSignal,
                            primaryFocus = primaryFocus,
                            activeCancelSignal = activeCancelSignal,
                            systemImeHideSignal = systemImeHideSignal,
                            onHourChange = { h ->
                                if (isAutoRestoreMode) arHour = h else remHour = h
                            },
                            onMinuteChange = { m ->
                                if (isAutoRestoreMode) arMinute = m else remMinute = m
                            },
                            onSmartTimeStateChange = { smartTimeState = it },
                            onRepeatMaskChange = { mask ->
                                if (isAutoRestoreMode) arMask = mask else remMask = mask
                            },
                            onOnlyIfUncheckedChange = { onlyIfUnchecked = it },
                            onEnterDirectInput = {
                                isDirectInputMode = true
                                expectImeForModal = true
                                isPrimaryInputFocused = true
                                runCatching {
                                    primaryFocus.requestFocus()
                                    keyboardController?.show()
                                }
                            },
                            onExitDirectInput = { imeAlreadyDismissed ->
                                isDirectInputMode = false
                                if (!imeAlreadyDismissed) {
                                    lastImeHiddenUptimeMs = android.os.SystemClock.uptimeMillis()
                                    expectImeForModal = false
                                    isPrimaryInputFocused = false
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                }
                            },
                            onDirectInputFocusChanged = { focused ->
                                isPrimaryInputFocused = focused
                                if (focused && isDirectInputMode) {
                                    expectImeForModal = true
                                    keyboardController?.show()
                                }
                            },
                            onDeleteExisting = {
                                val targetId = if (isAutoRestoreMode) {
                                    existingAutoRestore?.id
                                } else {
                                    existingReminder?.id
                                } ?: return@ReminderConfigBody
                                if (isOpen) onDeleteReminder(targetId, activeScheduleKind)
                            },
                            isAutoRestoreMode = isAutoRestoreMode
                        )
                    }
                }

                is ChecklistModalContent.ArchivedItems -> {
                    val targetChecklist = modalContent.checklist
                    val archivedItems = archivedItemsByChecklist[targetChecklist.id].orEmpty()
                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = false,
                        confirmEnabled = true,
                        animateSize = true,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal,
                        headerContent = {
                            Text(
                                text = stringResource(R.string.dialog_archived_items_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.secondaryContainer.copy(alpha = 0.72f)
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.archived_items_subtitle_checklist,
                                        targetChecklist.name
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        },
                        footerContent = { onFocusIndexChanged ->
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TactileButton(
                                    onClick = { if (isOpen) onRequestClose(true) },
                                    shape = RoundedCornerShape(50),
                                    containerColor = colorScheme.surfaceContainerHighest,
                                    contentColor = colorScheme.onSurface,
                                    modifier = Modifier
                                        .focusRequester(cancelFocus)
                                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                                        .testTag("archived_modal_close_button")
                                ) {
                                    Text(stringResource(R.string.action_close))
                                }
                            }
                        }
                    ) { _ ->
                        if (archivedItems.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(48.dp),
                                    shape = CircleShape,
                                    color = colorScheme.surfaceContainerHighest
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Archive,
                                            contentDescription = null,
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.archived_items_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.archived_items_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                archivedItems.forEach { archivedItem ->
                                    ArchivedItemCapsuleRow(
                                        item = archivedItem,
                                        onRestore = {
                                            if (isOpen) onUnarchiveItem(archivedItem)
                                        },
                                        onDeleteForever = {
                                            if (isOpen) onDeleteArchivedItemForever(archivedItem)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                is ChecklistModalContent.ItemTagPicker -> {
                    val targetItem = modalContent.item
                    val checklistId = modalContent.checklistId
                    val initialTags = remember(sessionKey) {
                        TagCatalog.parseItemTags(targetItem.tags)
                    }
                    var selectedTags by remember(sessionKey) {
                        mutableStateOf(initialTags)
                    }
                    val mergedTags = remember(globalTagPool, checklistTagPools, checklistId) {
                        globalTagPool + checklistTagPools[checklistId].orEmpty()
                    }

                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = false,
                        confirmEnabled = true,
                        animateSize = true,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal,
                        headerContent = {
                            Text(
                                text = stringResource(R.string.dialog_item_tags_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Text(
                                        text = targetItem.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = colorScheme.surfaceContainerHighest
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.item_tags_limit_counter,
                                            selectedTags.size,
                                            TagCatalog.MAX_TAGS_PER_ITEM
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedTags.size >= TagCatalog.MAX_TAGS_PER_ITEM) {
                                            colorScheme.primary
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        },
                        footerContent = { onFocusIndexChanged ->
                            Spacer(modifier = Modifier.height(16.dp))
                            ModalActionRow(
                                cancelFocus = cancelFocus,
                                confirmFocus = confirmFocus,
                                confirmLabel = stringResource(R.string.action_save),
                                confirmEnabled = true,
                                isDestructive = false,
                                onFocusIndexChanged = { btnIdx -> onFocusIndexChanged(btnIdx) },
                                onCancel = { if (isOpen) onRequestClose(true) },
                                onConfirm = {
                                    if (isOpen) {
                                        onSaveItemTags(
                                            checklistId,
                                            targetItem.id,
                                            initialTags,
                                            selectedTags
                                        )
                                    }
                                }
                            )
                        }
                    ) { _ ->
                        Text(
                            text = stringResource(R.string.item_tags_pool_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        if (mergedTags.isEmpty()) {
                            Text(
                                text = stringResource(R.string.item_tags_pool_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                mergedTags.forEach { tagDef ->
                                    val token = tagDef.storageToken
                                    val isSelected = token in selectedTags
                                    val canToggle = isSelected || selectedTags.size < TagCatalog.MAX_TAGS_PER_ITEM
                                    TactileButton(
                                        onClick = {
                                            if (isSelected) {
                                                selectedTags = selectedTags - token
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (canToggle) {
                                                selectedTags = selectedTags + token
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        },
                                        enabled = canToggle,
                                        shape = RoundedCornerShape(50),
                                        containerColor = if (isSelected) {
                                            colorScheme.primaryContainer
                                        } else {
                                            colorScheme.surfaceContainerHighest
                                        },
                                        contentColor = if (isSelected) {
                                            colorScheme.onPrimaryContainer
                                        } else {
                                            colorScheme.onSurface
                                        },
                                        disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                                        disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) {
                                                colorScheme.primary
                                            } else {
                                                colorScheme.outlineVariant
                                            }
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                        modifier = Modifier.testTag(
                                            "tag_pool_chip_${tagDef.scope.name.lowercase()}_${tagDef.name}"
                                        )
                                    ) {
                                        Icon(
                                            imageVector = TagCatalog.resolveTagIcon(tagDef.iconKey, tagDef.scope),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tagDef.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        )
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is ChecklistModalContent.SelectFilterTag -> {
                    val activeTagToken = modalContent.activeTagToken
                    val checklistId = modalContent.checklistId
                    val mergedTags = remember(globalTagPool, checklistTagPools, checklistId) {
                        globalTagPool + checklistTagPools[checklistId].orEmpty()
                    }
                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = false,
                        confirmEnabled = true,
                        animateSize = true,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal,
                        headerContent = {
                            Text(
                                text = stringResource(R.string.dialog_filter_tag_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.dialog_filter_tag_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                        },
                        footerContent = { onFocusIndexChanged ->
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TactileButton(
                                    onClick = { if (isOpen) onRequestClose(true) },
                                    shape = RoundedCornerShape(50),
                                    containerColor = colorScheme.surfaceContainerHighest,
                                    contentColor = colorScheme.onSurface,
                                    modifier = Modifier
                                        .focusRequester(cancelFocus)
                                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                                        .testTag("filter_tag_modal_close_button")
                                ) {
                                    Text(stringResource(R.string.action_close))
                                }
                            }
                        }
                    ) { _ ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterTagOptionRow(
                                label = stringResource(R.string.filter_tag_all_items),
                                icon = Icons.Rounded.FilterList,
                                isSelected = activeTagToken == null,
                                testTag = "filter_tag_option_all",
                                onClick = {
                                    if (isOpen) onSelectFilterTag(null, checklistId)
                                }
                            )
                            mergedTags.forEach { tagDef ->
                                FilterTagOptionRow(
                                    label = tagDef.name,
                                    icon = TagCatalog.resolveTagIcon(tagDef.iconKey, tagDef.scope),
                                    isSelected = activeTagToken == tagDef.storageToken,
                                    testTag = "filter_tag_option_${tagDef.scope.name.lowercase()}_${tagDef.name}",
                                    onClick = {
                                        if (isOpen) onSelectFilterTag(tagDef.storageToken, checklistId)
                                    }
                                )
                            }
                        }
                    }
                }

                is ChecklistModalContent.MigrateItem -> {
                    val targetItem = modalContent.item
                    val pendingLabel = modalContent.pendingLabel.trim().ifEmpty { targetItem.label }
                    val sourceChecklistId = modalContent.sourceChecklistId
                    val otherChecklists = remember(allChecklists, sourceChecklistId) {
                        allChecklists.filter { it.id != sourceChecklistId }
                    }
                    ModalPanelContainer(
                        panelProgressProvider = { panelProgress.value },
                        translateYPx = translateYPx,
                        isReducedMotion = isReducedMotion,
                        hasTextInput = false,
                        confirmEnabled = otherChecklists.isEmpty(),
                        animateSize = true,
                        primaryFocus = primaryFocus,
                        cancelFocus = cancelFocus,
                        confirmFocus = confirmFocus,
                        onDismissRequest = dismissImeOrCloseModal,
                        headerContent = {
                            Text(
                                text = stringResource(R.string.dialog_migrate_item_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer.copy(alpha = 0.72f)
                            ) {
                                Text(
                                    text = pendingLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                            if (otherChecklists.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.dialog_migrate_item_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                        },
                        footerContent = { onFocusIndexChanged ->
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TactileButton(
                                    onClick = { if (isOpen) onRequestClose(true) },
                                    shape = RoundedCornerShape(50),
                                    containerColor = colorScheme.surfaceContainerHighest,
                                    contentColor = colorScheme.onSurface,
                                    modifier = Modifier
                                        .focusRequester(cancelFocus)
                                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                                        .testTag("migrate_modal_close_button")
                                ) {
                                    Text(stringResource(R.string.action_close))
                                }
                                if (otherChecklists.isEmpty()) {
                                    TactileButton(
                                        onClick = {
                                            if (isOpen) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onSwitchToCreateChecklist()
                                            }
                                        },
                                        shape = RoundedCornerShape(50),
                                        containerColor = colorScheme.primary,
                                        contentColor = colorScheme.onPrimary,
                                        modifier = Modifier
                                            .focusRequester(confirmFocus)
                                            .onFocusChanged { if (it.isFocused) onFocusIndexChanged(1) }
                                            .testTag("migrate_modal_create_checklist_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_create_new_checklist))
                                    }
                                }
                            }
                        }
                    ) { _ ->
                        if (otherChecklists.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("migrate_modal_empty_state")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colorScheme.secondaryContainer,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                                contentDescription = null,
                                                tint = colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.dialog_migrate_item_empty_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.dialog_migrate_item_empty_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 300.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                otherChecklists.forEach { targetChecklist ->
                                    val count = itemsByChecklist[targetChecklist.id]?.size ?: 0
                                    MigrateTargetChecklistRow(
                                        name = targetChecklist.name,
                                        itemCount = count,
                                        testTag = "migrate_target_checklist_${targetChecklist.id}",
                                        onClick = {
                                            if (isOpen) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onConfirmMigrateItem(
                                                    targetItem,
                                                    targetChecklist.id,
                                                    pendingLabel
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalPanelContainer(
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    hasTextInput: Boolean,
    confirmEnabled: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    animateSize: Boolean = false,
    headerContent: (@Composable () -> Unit)? = null,
    footerContent: (@Composable (onFocusIndexChanged: (Int) -> Unit) -> Unit)? = null,
    content: @Composable (onFocusIndexChanged: (Int) -> Unit) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var focusedCycleIndex by remember { mutableIntStateOf(0) }

    val focusCycle = remember(hasTextInput, confirmEnabled, primaryFocus, cancelFocus, confirmFocus) {
        buildList {
            if (hasTextInput) add(0 to primaryFocus)
            val cancelIdx = if (hasTextInput) 1 else 0
            add(cancelIdx to cancelFocus)
            if (confirmEnabled) {
                add((cancelIdx + 1) to confirmFocus)
            }
        }
    }

    Surface(
        modifier = Modifier
            .widthIn(min = 280.dp, max = 400.dp)
            .fillMaxWidth()
            .testTag("modal_panel")
            .graphicsLayer {
                val p = panelProgressProvider().coerceIn(0f, 1f)
                alpha = p
                if (!isReducedMotion) {
                    val sc = lerp(MODAL_START_SCALE, 1f, p)
                    scaleX = sc
                    scaleY = sc
                    translationY = lerp(translateYPx, 0f, p)
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
            }
            .pointerInput(Unit) {
                // 避免點擊面板內非互動空白區域穿透至背後遮罩
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                }
            }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismissRequest()
                        true
                    }
                    Key.Tab -> {
                        if (focusCycle.isNotEmpty()) {
                            val currentPos = focusCycle.indexOfFirst { it.first == focusedCycleIndex }
                            val nextPos = if (event.isShiftPressed) {
                                if (currentPos <= 0) focusCycle.lastIndex else currentPos - 1
                            } else {
                                if (currentPos < 0 || currentPos >= focusCycle.lastIndex) 0 else currentPos + 1
                            }
                            runCatching { focusCycle[nextPos].second.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionDown -> {
                        if (hasTextInput && focusedCycleIndex == 0) {
                            runCatching { cancelFocus.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionUp -> {
                        if (hasTextInput && focusedCycleIndex > 0) {
                            runCatching { primaryFocus.requestFocus() }
                        }
                        true
                    }
                    Key.DirectionLeft -> {
                        if (hasTextInput && focusedCycleIndex == 0) {
                            false
                        } else {
                            val cancelIdx = if (hasTextInput) 1 else 0
                            if (focusedCycleIndex > cancelIdx) {
                                runCatching { cancelFocus.requestFocus() }
                            }
                            true
                        }
                    }
                    Key.DirectionRight -> {
                        if (hasTextInput && focusedCycleIndex == 0) {
                            false
                        } else {
                            val cancelIdx = if (hasTextInput) 1 else 0
                            if (focusedCycleIndex == cancelIdx && confirmEnabled) {
                                runCatching { confirmFocus.requestFocus() }
                            }
                            true
                        }
                    }
                    else -> false
                }
            }
            .semantics { isTraversalGroup = true },
        shape = RoundedCornerShape(24.dp),
        color = colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (animateSize && !isReducedMotion) {
                        Modifier.animateContentSize(
                            animationSpec = spring(
                                dampingRatio = 0.86f,
                                stiffness = 420f
                            )
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            headerContent?.invoke()
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                content { idx -> focusedCycleIndex = idx }
            }
            footerContent?.invoke { idx -> focusedCycleIndex = idx }
        }
    }
}

@Composable
private fun PreviewDraftCapsuleRow(
    draft: ParsedItemDraft,
    onToggleChecked: () -> Unit,
    onRemove: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (draft.isChecked) {
        colorScheme.surfaceContainerLow
    } else {
        colorScheme.surfaceContainer
    }
    val borderColor = if (draft.isChecked) {
        colorScheme.outlineVariant.copy(alpha = 0.45f)
    } else {
        colorScheme.tertiary.copy(alpha = 0.5f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .slideOutCancelClickable(
                shape = RoundedCornerShape(16.dp),
                role = Role.Checkbox,
                onClick = onToggleChecked
            ),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (draft.isChecked) {
                    colorScheme.surfaceContainerHighest
                } else {
                    colorScheme.tertiaryContainer
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (draft.isChecked) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = stringResource(R.string.status_checked),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.status_unchecked),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = draft.label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (draft.isChecked) {
                    colorScheme.onSurface.copy(alpha = 0.5f)
                } else {
                    colorScheme.onSurface
                },
                textDecoration = if (draft.isChecked) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TactileIconButton(
                onClick = onRemove,
                modifier = Modifier.size(28.dp),
                shape = CircleShape,
                contentColor = colorScheme.onSurfaceVariant
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_remove_preview_item, draft.label),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private data class LoadedDocument(
    val titleFallback: String?,
    val content: String
)

private fun readImportDocumentFromUri(context: Context, uri: Uri): LoadedDocument? {
    val content = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }
    }.getOrNull() ?: return null

    var displayName: String? = null
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    displayName = cursor.getString(idx)
                }
            }
        }
    }
    val rawName = displayName ?: uri.lastPathSegment?.substringAfterLast('/')
    val baseTitle = rawName
        ?.substringBeforeLast('.')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    return LoadedDocument(
        titleFallback = baseTitle,
        content = content
    )
}

@Composable
private fun ModalActionRow(
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    confirmLabel: String,
    confirmEnabled: Boolean,
    isDestructive: Boolean,
    onFocusIndexChanged: (Int) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TactileTextButton(
            onClick = onCancel,
            modifier = Modifier
                .focusRequester(cancelFocus)
                .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                .testTag("modal_cancel_button")
        ) {
            Text(stringResource(R.string.action_cancel))
        }
        TactileButton(
            onClick = onConfirm,
            enabled = confirmEnabled,
            shape = RoundedCornerShape(50),
            containerColor = if (isDestructive) colorScheme.error else colorScheme.primary,
            contentColor = if (isDestructive) colorScheme.onError else colorScheme.onPrimary,
            modifier = Modifier
                .focusRequester(confirmFocus)
                .onFocusChanged { if (it.isFocused) onFocusIndexChanged(1) }
                .testTag("modal_confirm_button")
        ) {
            Text(confirmLabel)
        }
    }
}

@Composable
private fun ArchivedItemCapsuleRow(
    item: CheckItemEntity,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("archived_item_card_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (item.isChecked) FontWeight.Normal else FontWeight.Medium,
                color = if (item.isChecked) {
                    colorScheme.onSurface.copy(alpha = 0.55f)
                } else {
                    colorScheme.onSurface
                },
                textDecoration = if (item.isChecked) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TactileIconButton(
                onClick = onRestore,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("unarchive_item_button_${item.id}"),
                shape = CircleShape,
                contentColor = colorScheme.primary
            ) {
                Icon(
                    imageVector = Icons.Rounded.Unarchive,
                    contentDescription = stringResource(R.string.cd_unarchive_item, item.label),
                    modifier = Modifier.size(18.dp)
                )
            }
            TactileIconButton(
                onClick = onDeleteForever,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("delete_archived_item_button_${item.id}"),
                shape = CircleShape,
                contentColor = colorScheme.error
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(
                        R.string.cd_delete_archived_item_forever,
                        item.label
                    ),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FilterTagOptionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .slideOutCancelClickable(
                shape = RoundedCornerShape(16.dp),
                role = Role.RadioButton,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) colorScheme.tertiaryContainer else colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) colorScheme.tertiary else colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) colorScheme.onTertiaryContainer else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) colorScheme.onTertiaryContainer else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MigrateTargetChecklistRow(
    name: String,
    itemCount: Int,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .slideOutCancelClickable(
                shape = RoundedCornerShape(16.dp),
                role = Role.Button,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Checklist,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = stringResource(R.string.migrate_item_target_count, itemCount),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
