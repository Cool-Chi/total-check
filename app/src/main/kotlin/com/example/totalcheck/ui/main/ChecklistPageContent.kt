package com.example.totalcheck.ui.main

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot

internal class TabScrollJobHolder(var job: Job? = null)

internal class VisibleListTopTracker(var size: Int, var firstId: Long?)

@Stable
internal class ChecklistPageViewModelHolder(val viewModel: MainViewModel)

internal data class ResetWaveState(
    val waveKey: Int = 0,
    val delaysByItemId: Map<Long, Int> = emptyMap(),
    val triggeredAtUptimeMs: Long = 0L
)

internal class FloatValueHolder(var value: Float)

internal class EditingDraftHolder(var text: String = "")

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
        val elapsed = android.os.SystemClock.uptimeMillis() - lastDeleteUptimeMs
        if (elapsed > chainWindowMs) {
            streakCount = 0
            return baseDurationMs
        }
        return (baseDurationMs - streakCount * stepDecrementMs).coerceAtLeast(minDurationMs)
    }

    fun recordDeleteCompleted() {
        val now = android.os.SystemClock.uptimeMillis()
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChecklistPageContent(
    checklist: ChecklistEntity,
    stableItems: ImmutableList<CheckItemEntity>,
    stableArchivedItems: ImmutableList<CheckItemEntity>,
    archivedItemsCount: Int,
    checklistReminder: ReminderEntity?,
    hasAnyActiveItemReminder: Boolean,
    stableItemRemindersById: ImmutableMap<Long, ReminderEntity>,
    stableItemAutoRestoresById: ImmutableMap<Long, ReminderEntity>,
    canDeleteChecklist: Boolean,
    filterState: ChecklistFilterState,
    stableGlobalTagPool: ImmutableList<TagDefinition>,
    stableChecklistTagPool: ImmutableList<TagDefinition>,
    displayConfig: ChecklistDisplayConfig,
    editingItemId: Long?,
    isActivePageProvider: () -> Boolean,
    isTopInsetFrozenProvider: () -> Boolean,
    isReducedMotion: Boolean,
    viewModelHolder: ChecklistPageViewModelHolder,
    feedbackCoordinator: TotalCheckFeedbackCoordinator,
    progressCollapseFractionProvider: () -> Float,
    observedImeHeightPxProvider: () -> Float,
    bottomOverlayInsetPxProvider: () -> Float,
    baseBottomOverlayInsetPxProvider: () -> Float,
    reminderButtonFocusRequester: FocusRequester,
    renameButtonFocusRequester: FocusRequester,
    deleteButtonFocusRequester: FocusRequester,
    onStartEdit: (Long, String) -> Unit,
    onEditDraftChanged: (Long, String) -> Unit,
    onConfirmEdit: (Long, String) -> Unit,
    onCommitActiveInlineEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onFinishEditForArchive: () -> Unit,
    onClearEditingIfMatches: (Long) -> Unit,
    onOpenModal: (ChecklistModalContent, FocusRequester?) -> Unit,
    onReminderLongPress: (Long, Long?, Boolean) -> Unit,
    onSettingsPanelOpenChanged: (Boolean) -> Unit,
    onSettingsTextInputFocusChanged: (Boolean) -> Unit,
    onExportChecklistJsonFile: (Long) -> Unit
) {
    val items = stableItems.items
    val archivedItems = stableArchivedItems.items
    val globalTagPool = stableGlobalTagPool.items
    val checklistTagPool = stableChecklistTagPool.items
    val mergedAvailableTags = remember(globalTagPool, checklistTagPool) {
        globalTagPool + checklistTagPool
    }
    val showUncheckedOnly = filterState.showUncheckedOnly
    val itemRemindersById = stableItemRemindersById.map
    val itemAutoRestoresById = stableItemAutoRestoresById.map
    val viewModel = viewModelHolder.viewModel
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val imeInsets = WindowInsets.ime
    val imeAnimationTargetInsets = WindowInsets.imeAnimationTarget
    val navBarInsets = WindowInsets.navigationBars
    val configuration = LocalConfiguration.current
    val isHardwareKeyboardAttached = configuration.keyboard != Configuration.KEYBOARD_NOKEYS &&
        configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    val isHardwareKeyboardAttachedState = rememberUpdatedState(isHardwareKeyboardAttached)
    val currentIsActivePageProvider by rememberUpdatedState(isActivePageProvider)
    val currentIsTopInsetFrozenProvider by rememberUpdatedState(isTopInsetFrozenProvider)
    val currentOnCommitActiveInlineEdit by rememberUpdatedState(onCommitActiveInlineEdit)

    val pageCollapseProvider: () -> Float = remember(
        checklist.id,
        progressCollapseFractionProvider
    ) {
        {
            if (currentIsActivePageProvider()) progressCollapseFractionProvider() else 0f
        }
    }
    val pageBottomOverlayInsetPxProvider: () -> Float = remember(
        checklist.id,
        bottomOverlayInsetPxProvider,
        baseBottomOverlayInsetPxProvider
    ) {
        {
            if (currentIsActivePageProvider()) {
                bottomOverlayInsetPxProvider()
            } else {
                baseBottomOverlayInsetPxProvider()
            }
        }
    }

    val stackedListState = remember(checklist.id) { StackedCardListState() }
    val totalCount = items.size
    val uncheckedCount = items.count { !it.isChecked }
    val targetProgress = if (totalCount == 0) 0f else (totalCount - uncheckedCount).toFloat() / totalCount
    val progressAnimatable = remember(checklist.id) { Animatable(targetProgress) }
    var resetWave by remember(checklist.id) { mutableStateOf(ResetWaveState()) }

    val needsProgressAnim = abs(progressAnimatable.targetValue - targetProgress) > 0.0001f ||
        abs(progressAnimatable.value - targetProgress) > 0.0005f
    if (needsProgressAnim) {
        LaunchedEffect(targetProgress, isReducedMotion) {
            if (isReducedMotion) {
                progressAnimatable.snapTo(targetProgress)
            } else if (targetProgress > progressAnimatable.value) {
                progressAnimatable.animateTo(
                    targetValue = targetProgress,
                    initialVelocity = 1.6f,
                    animationSpec = spring(
                        dampingRatio = 0.38f,
                        stiffness = 240f,
                        visibilityThreshold = 0.0005f
                    )
                )
            } else {
                progressAnimatable.animateTo(
                    targetValue = targetProgress,
                    animationSpec = spring(
                        dampingRatio = 0.45f,
                        stiffness = 260f,
                        visibilityThreshold = 0.0005f
                    )
                )
            }
        }
    }

    var stagingCheckedItemIds by remember(checklist.id) { mutableStateOf<Set<Long>>(emptySet()) }
    val stagingJobs = remember(checklist.id) { HashMap<Long, Job>() }
    DisposableEffect(checklist.id) {
        onDispose {
            stagingJobs.values.forEach { it.cancel() }
            stagingJobs.clear()
        }
    }
    if ((!showUncheckedOnly || isReducedMotion) && (stagingCheckedItemIds.isNotEmpty() || stagingJobs.isNotEmpty())) {
        LaunchedEffect(showUncheckedOnly, isReducedMotion) {
            stagingJobs.values.forEach { it.cancel() }
            stagingJobs.clear()
            stagingCheckedItemIds = emptySet()
        }
    }

    val visibleItems = remember(items, filterState, checklist.id, stagingCheckedItemIds) {
        if (!filterState.isActiveForChecklist(checklist.id)) {
            items
        } else {
            items.filter { filterState.matches(it, stagingCheckedItemIds) }
        }
    }

    val currentFirstItemId = visibleItems.firstOrNull()?.id
    val visibleTopTracker = remember(checklist.id) {
        VisibleListTopTracker(size = visibleItems.size, firstId = currentFirstItemId)
    }

    if (visibleItems.size != visibleTopTracker.size || currentFirstItemId != visibleTopTracker.firstId) {
        LaunchedEffect(visibleItems.size, currentFirstItemId) {
            if (visibleItems.size > visibleTopTracker.size && currentFirstItemId != visibleTopTracker.firstId) {
                stackedListState.scrollToTop(animated = !isReducedMotion)
            }
            visibleTopTracker.size = visibleItems.size
            visibleTopTracker.firstId = currentFirstItemId
        }
    }

    val progressCardHeightState = remember(checklist.id) {
        mutableFloatStateOf(with(density) { 142.dp.toPx() })
    }
    val topOverlayInsetPxProvider: () -> Float = remember(
        checklist.id,
        progressCardHeightState,
        pageCollapseProvider
    ) {
        {
            progressCardHeightState.floatValue * (1f - pageCollapseProvider())
        }
    }

    // 進入單項原地編輯時以「單次目標鎖定＋臨界阻尼無過衝曲線」同步驅動：
    // 1. 優先於 Android 11+ 以 WindowInsets.imeAnimationTarget 捕捉最終鍵盤高度並一次性鎖定置中目標，
    //    徹底消除進場中途重校與回退計時造成之「上、下、上」多次移動；
    // 2. 其餘非編輯項目同步縮至 0.92f、淡化至 0.25f，且編輯期間鎖定位置不受鍵盤高度微變干擾；
    // 3. 退出編輯時直達資訊卡完全復原後之最終靜止座標並無縫移交自然佈局（嚴守 [INV-01] 封存錨點例外）。
    val editFocusProgressAnim = remember(checklist.id) { Animatable(0f) }
    val preEditScrollOffsetHolder = remember(checklist.id) { FloatValueHolder(-1f) }
    LaunchedEffect(editingItemId, isReducedMotion) {
        val targetEditId = editingItemId
        if (targetEditId == null) {
            val savedPreEditScroll = preEditScrollOffsetHolder.value
            val exitStartProgress = editFocusProgressAnim.value.coerceIn(0f, 1f)
            val exitStartFloor = stackedListState.editBottomInsetFloorState.floatValue
            val hasAnyFocusState = stackedListState.editFocusKey != null ||
                exitStartProgress > 0.0005f ||
                exitStartFloor > 0.5f ||
                stackedListState.editExitHoldActiveState.value ||
                savedPreEditScroll >= 0f
            if (!hasAnyFocusState) return@LaunchedEffect

            val shouldRestoreScroll = savedPreEditScroll >= 0f &&
                !stackedListState.userScrolledManuallySinceReset &&
                !stackedListState.hasActiveExitAnchor()

            val focusKey = stackedListState.editFocusKey
            val latchedExitTopY = focusKey?.let { stackedListState.getCurrentVisualTopY(it) }
                ?: stackedListState.editFocusDesiredTopYState.floatValue
            if (!latchedExitTopY.isNaN()) {
                stackedListState.editFocusDesiredTopYState.floatValue = latchedExitTopY
            }

            // 計算清單資訊卡完全復原後之最終靜止頂部留白與合法捲動量，避免退場途中遭半收合 maxScroll 截斷或反向拉扯
            val exitFinalTopInset = progressCardHeightState.floatValue
            val postExitBottomInset = baseBottomOverlayInsetPxProvider()
            val postExitUsableH = (
                stackedListState.viewportHeightState.floatValue -
                    exitFinalTopInset -
                    postExitBottomInset
                ).coerceAtLeast(1f)
            val postExitMaxScroll = (stackedListState.currentTotalLinearHeight - postExitUsableH)
                .coerceAtLeast(0f)
            val targetRestScroll = if (shouldRestoreScroll) {
                savedPreEditScroll.coerceIn(0f, postExitMaxScroll)
            } else {
                stackedListState.scrollOffsetPx.coerceIn(0f, postExitMaxScroll)
            }
            val restTopY = if (focusKey != null && !stackedListState.hasActiveExitAnchor()) {
                stackedListState.computeRestTopY(
                    key = focusKey,
                    targetTopInsetPx = exitFinalTopInset,
                    targetScrollPx = targetRestScroll
                ) ?: Float.NaN
            } else {
                Float.NaN
            }

            stackedListState.editFocusIsExiting = true
            stackedListState.editExitHoldActiveState.value = false
            stackedListState.editTopInsetTargetState.floatValue = exitFinalTopInset
            stackedListState.editExitRestTopYState.floatValue = restTopY
            stackedListState.editFocusExitDenom = exitStartProgress.coerceAtLeast(0.001f)
            val exitStartScroll = stackedListState.scrollOffsetPx
            if (shouldRestoreScroll && targetRestScroll > stackedListState.maxScrollPx) {
                withFrameNanos { }
            }

            if (isReducedMotion) {
                editFocusProgressAnim.snapTo(0f)
                stackedListState.editBottomInsetFloorState.floatValue = 0f
                if (shouldRestoreScroll) {
                    stackedListState.setScrollOffsetDirect(targetRestScroll)
                }
                stackedListState.clearEditFocusVisualState()
                preEditScrollOffsetHolder.value = -1f
            } else if (exitStartProgress > 0.0005f) {
                val exitDenom = exitStartProgress.coerceAtLeast(0.001f)
                editFocusProgressAnim.snapTo(exitStartProgress)
                editFocusProgressAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = 1.0f,
                        stiffness = 340f,
                        visibilityThreshold = 0.0005f
                    )
                ) {
                    val pClamped = value.coerceIn(0f, 1f)
                    stackedListState.editFocusProgressState.floatValue = pClamped
                    val ratio = (pClamped / exitDenom).coerceIn(0f, 1f)
                    if (exitStartFloor > 0.5f) {
                        stackedListState.editBottomInsetFloorState.floatValue = exitStartFloor * ratio
                    }
                    if (shouldRestoreScroll) {
                        stackedListState.setScrollOffsetDirect(
                            lerp(targetRestScroll, exitStartScroll, ratio)
                        )
                    }
                }
                stackedListState.editFocusProgressState.floatValue = 0f
                stackedListState.editBottomInsetFloorState.floatValue = 0f
                if (shouldRestoreScroll) {
                    stackedListState.setScrollOffsetDirect(targetRestScroll)
                }
                // 若復歸曲線早於系統鍵盤收合完成，短暫維持靜止座標補償直到資訊卡完全歸位，確保移交零跳動
                if (!restTopY.isNaN() && !stackedListState.hasActiveExitAnchor()) {
                    val remainingTopDelta = abs(exitFinalTopInset - topOverlayInsetPxProvider())
                    if (remainingTopDelta > 0.5f && !stackedListState.userScrolledManuallySinceReset) {
                        stackedListState.editExitHoldActiveState.value = true
                        val holdStartMs = android.os.SystemClock.uptimeMillis()
                        while (
                            stackedListState.editExitHoldActiveState.value &&
                            !stackedListState.userScrolledManuallySinceReset &&
                            android.os.SystemClock.uptimeMillis() - holdStartMs < 450L
                        ) {
                            if (abs(exitFinalTopInset - topOverlayInsetPxProvider()) <= 0.5f) {
                                break
                            }
                            withFrameNanos { }
                        }
                    }
                }
                stackedListState.clearEditFocusVisualState()
                preEditScrollOffsetHolder.value = -1f
            } else {
                stackedListState.editBottomInsetFloorState.floatValue = 0f
                if (shouldRestoreScroll) {
                    stackedListState.animateScrollToOffset(
                        targetScrollPx = targetRestScroll,
                        durationMs = 240,
                        animated = true
                    )
                }
                stackedListState.clearEditFocusVisualState()
                preEditScrollOffsetHolder.value = -1f
            }
            return@LaunchedEffect
        }
        if (visibleItems.none { it.id == targetEditId }) return@LaunchedEffect

        stackedListState.clearExitAnchorLock()
        stackedListState.editExitHoldActiveState.value = false
        stackedListState.userScrolledManuallySinceReset = false
        if (preEditScrollOffsetHolder.value < 0f) {
            preEditScrollOffsetHolder.value = stackedListState.scrollOffsetPx
        }

        // 先等 1 幀：讓項目卡片以編輯態實際行高完成量測並送出焦點與鍵盤喚起請求
        withFrameNanos { }
        if (stackedListState.viewportHeightState.floatValue <= 1f ||
            stackedListState.getCurrentVisualTopY(targetEditId) == null
        ) {
            withFrameNanos { }
        }

        // 單次解析並鎖定最終底部高度基準（絕不於進場後二次重校）
        val softImeThresholdPx = with(density) { 120.dp.toPx() }
        val navBottomPx = navBarInsets.getBottom(density).toFloat()
        val immediateTargetIme = imeAnimationTargetInsets.getBottom(density).toFloat()
        val immediateLiveIme = imeInsets.getBottom(density).toFloat()
        val lockedTargetBottomInset: Float = when {
            immediateTargetIme > navBottomPx + softImeThresholdPx -> immediateTargetIme
            immediateLiveIme > navBottomPx + softImeThresholdPx -> immediateLiveIme
            isHardwareKeyboardAttachedState.value -> navBottomPx
            else -> {
                val awaitedImeTarget = withTimeoutOrNull(110L) {
                    snapshotFlow {
                        val targetB = imeAnimationTargetInsets.getBottom(density).toFloat()
                        val liveB = imeInsets.getBottom(density).toFloat()
                        val navB = navBarInsets.getBottom(density).toFloat()
                        when {
                            targetB > navB + softImeThresholdPx -> targetB
                            liveB > navB + softImeThresholdPx -> liveB
                            else -> 0f
                        }
                    }.first { it > 0f }
                }
                awaitedImeTarget ?: (
                    navBarInsets.getBottom(density).toFloat() +
                        observedImeHeightPxProvider().coerceAtLeast(with(density) { 260.dp.toPx() })
                    )
            }
        }

        val startScroll = stackedListState.scrollOffsetPx
        val targetTopInset = if (currentIsTopInsetFrozenProvider()) {
            progressCardHeightState.floatValue
        } else {
            0f
        }
        val plan = stackedListState.computeEditCenteringPlan(
            key = targetEditId,
            targetTopInsetPx = targetTopInset,
            targetBottomInsetPx = lockedTargetBottomInset
        ) ?: return@LaunchedEffect

        val capturedStartTopY = stackedListState.getCurrentVisualTopY(targetEditId)
            ?: plan.desiredTopYPx
        val startProgress = editFocusProgressAnim.value.coerceIn(0f, 1f)
        val normalizedStartTopY = if (startProgress > 0.001f && startProgress < 0.95f) {
            (capturedStartTopY - plan.desiredTopYPx * startProgress) / (1f - startProgress)
        } else {
            capturedStartTopY
        }

        stackedListState.editFocusKey = targetEditId
        stackedListState.editFocusIsExiting = false
        stackedListState.editFocusExitDenom = 1f
        stackedListState.editExitRestTopYState.floatValue = Float.NaN
        stackedListState.editExitHoldActiveState.value = false
        stackedListState.editTopInsetTargetState.floatValue = targetTopInset
        stackedListState.editFocusStartTopYState.floatValue = normalizedStartTopY
        stackedListState.editFocusDesiredTopYState.floatValue = plan.desiredTopYPx
        stackedListState.editBottomInsetFloorState.floatValue = lockedTargetBottomInset
        if (plan.targetScrollPx > stackedListState.maxScrollPx) {
            withFrameNanos { }
        }

        if (isReducedMotion) {
            editFocusProgressAnim.snapTo(1f)
            stackedListState.editFocusProgressState.floatValue = 1f
            stackedListState.setScrollOffsetDirect(plan.targetScrollPx)
        } else {
            editFocusProgressAnim.snapTo(startProgress)
            val enterDenom = (1f - startProgress).coerceAtLeast(0.001f)
            editFocusProgressAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 1.0f,
                    stiffness = 340f,
                    visibilityThreshold = 0.0005f
                )
            ) {
                val pClamped = value.coerceIn(0f, 1f)
                stackedListState.editFocusProgressState.floatValue = pClamped
                val scrollT = ((pClamped - startProgress) / enterDenom).coerceIn(0f, 1f)
                stackedListState.setScrollOffsetDirect(
                    lerp(startScroll, plan.targetScrollPx, scrollT)
                )
            }
            stackedListState.editFocusProgressState.floatValue = 1f
            stackedListState.setScrollOffsetDirect(plan.targetScrollPx)
        }
    }

    var containerWidthPx by remember(checklist.id) { mutableFloatStateOf(0f) }
    var containerHeightPx by remember(checklist.id) { mutableFloatStateOf(0f) }
    var draggedItemId by remember(checklist.id) { mutableStateOf<Long?>(null) }
    var workingItems by remember(checklist.id) { mutableStateOf<List<CheckItemEntity>>(emptyList()) }
    var initialWorkingItems by remember(checklist.id) { mutableStateOf<List<CheckItemEntity>>(emptyList()) }
    var committedOrderIds by remember(checklist.id) { mutableStateOf<List<Long>?>(null) }
    var draggedItemHeightPx by remember(checklist.id) { mutableFloatStateOf(0f) }
    var rawDragOverlayY by remember(checklist.id) { mutableFloatStateOf(0f) }
    var isSettlingDrop by remember(checklist.id) { mutableStateOf(false) }
    val springTracker = remember(checklist.id) {
        MagneticSpringTracker(
            dampingRatio = 0.85f,
            stiffness = 520f,
            visibilityThreshold = 0.5f,
            velocityThreshold = 4f
        )
    }
    val pointerYInContainerState = remember(checklist.id) { mutableFloatStateOf(0f) }

    val enterRadiusPx = with(density) { 72.dp.toPx() }
    val magneticAttractor = remember(checklist.id, enterRadiusPx) {
        MagneticAttractorState(defaultEnterRadiusPx = enterRadiusPx, commitThreshold = 0.35f)
    }
    val consecutiveDeleteTracker = remember(checklist.id) { ConsecutiveDeleteTracker() }
    val moveToBottomVisualState = remember(checklist.id) { MoveToBottomVisualState() }
    val moveToBottomTransitionSpec: ItemMoveToBottomTransitionSpec = DefaultItemMoveToBottomTransitionSpec
    var slotTopsBuffer by remember(checklist.id) { mutableStateOf(FloatArray(64)) }
    var slotCentersBuffer by remember(checklist.id) { mutableStateOf(FloatArray(64)) }

    val currentVisibleItemsState = rememberUpdatedState(visibleItems)
    val currentShowUncheckedOnlyState = rememberUpdatedState(showUncheckedOnly)
    val isReducedMotionState = rememberUpdatedState(isReducedMotion)
    val currentEditingItemIdState = rememberUpdatedState(editingItemId)

    DisposableEffect(checklist.id) {
        onDispose {
            stackedListState.draggedItemKey = null
            draggedItemId = null
            isSettlingDrop = false
            workingItems = emptyList()
            initialWorkingItems = emptyList()
            committedOrderIds = null
            magneticAttractor.reset()
            moveToBottomVisualState.isArmed = false
            moveToBottomVisualState.isMovingToBottom = false
        }
    }

    LaunchedEffect(visibleItems, committedOrderIds) {
        val committed = committedOrderIds ?: return@LaunchedEffect
        if (visibleItems.map { it.id } == committed) {
            committedOrderIds = null
        } else {
            delay(600L)
            committedOrderIds = null
        }
    }

    val displayedItems = remember(visibleItems, draggedItemId, workingItems, committedOrderIds) {
        when {
            draggedItemId != null && workingItems.isNotEmpty() -> workingItems
            committedOrderIds != null -> {
                val order = committedOrderIds!!
                val byId = visibleItems.associateBy { it.id }
                val ordered = order.mapNotNull { byId[it] }
                val orderSet = order.toSet()
                val extras = visibleItems.filter { it.id !in orderSet }
                ordered + extras
            }
            else -> visibleItems
        }
    }

    val recalculateInsertionAndMagnet: (Float) -> Unit = { rawTopY ->
        val currentDraggedId = draggedItemId
        val currentList = workingItems
        if (currentDraggedId != null && currentList.isNotEmpty()) {
            val currentIndex = currentList.indexOfFirst { it.id == currentDraggedId }
            if (currentIndex >= 0) {
                val requiredSlots = currentList.size + 1
                if (slotTopsBuffer.size < requiredSlots) {
                    slotTopsBuffer = FloatArray(maxOf(requiredSlots, slotTopsBuffer.size * 2))
                }
                if (slotCentersBuffer.size < requiredSlots) {
                    slotCentersBuffer = FloatArray(maxOf(requiredSlots, slotCentersBuffer.size * 2))
                }
                val slotCount = stackedListState.fillCandidateSlotsForDraggedItem(
                    draggedKey = currentDraggedId,
                    draggedHeightPx = draggedItemHeightPx,
                    outSlotTops = slotTopsBuffer,
                    outSlotCenters = slotCentersBuffer
                )
                val count = minOf(currentList.size, slotCount)
                val blendedTopY = magneticAttractor.resolveBlendedTopY(
                    rawTopY = rawTopY,
                    draggedHeightPx = draggedItemHeightPx,
                    slotCount = count,
                    slotTopsY = slotTopsBuffer,
                    slotCentersY = slotCentersBuffer,
                    avgSlotPitchPx = stackedListState.currentAvgSlotPitchPx
                )
                val minY = topOverlayInsetPxProvider().coerceAtLeast(0f)
                val maxY = (containerHeightPx - pageBottomOverlayInsetPxProvider() - draggedItemHeightPx)
                    .coerceAtLeast(minY)
                val clampedTargetY = blendedTopY.coerceIn(minY, maxY)
                if (isReducedMotionState.value) {
                    springTracker.snapTo(clampedTargetY)
                } else {
                    springTracker.setTarget(clampedTargetY)
                }

                if (magneticAttractor.canCommit()) {
                    val targetSlotIdx = magneticAttractor.activeTargetSlotIndex
                    if (targetSlotIdx in 0 until currentList.size && targetSlotIdx != currentIndex) {
                        val mutable = currentList.toMutableList()
                        val moved = mutable.removeAt(currentIndex)
                        mutable.add(targetSlotIdx, moved)
                        workingItems = mutable
                        tactileHaptics.performDragReorderSwap()
                    }
                } else if (initialWorkingItems.isNotEmpty() && currentList != initialWorkingItems) {
                    workingItems = initialWorkingItems
                }
            }
        }
    }

    // 單一 VSYNC 迴圈同時步進連續欠阻尼彈簧與漸變邊緣自動捲動（0 Cancellation Starvation / 0 重組）
    LaunchedEffect(draggedItemId, isSettlingDrop) {
        if (draggedItemId != null && !isSettlingDrop) {
            springTracker.resetFrameClock()
            val maxEdgeZonePx = with(density) { 48.dp.toPx() }
            val maxSpeedPxPerSec = with(density) { 300.dp.toPx() }
            var lastFrameNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    if (!isReducedMotionState.value) {
                        springTracker.stepFrame(frameNanos)
                    }
                    val dtSec = if (lastFrameNanos == 0L) {
                        0f
                    } else {
                        ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    }
                    lastFrameNanos = frameNanos
                    if (!moveToBottomVisualState.isArmed && dtSec > 0f && containerHeightPx > 0f) {
                        val topBound = topOverlayInsetPxProvider().coerceAtLeast(0f)
                        val bottomBound = (containerHeightPx - pageBottomOverlayInsetPxProvider())
                            .coerceAtLeast(topBound + 1f)
                        val activeSpan = (bottomBound - topBound).coerceAtLeast(1f)
                        val edgeZonePx = maxEdgeZonePx
                            .coerceAtMost(activeSpan * 0.22f)
                            .coerceAtLeast(1f)
                        val py = pointerYInContainerState.floatValue
                        val scrollDeltaPx = when {
                            py < (topBound + edgeZonePx) && stackedListState.canScrollBackward -> {
                                val t = (((topBound + edgeZonePx) - py) / edgeZonePx).coerceIn(0f, 1f)
                                -maxSpeedPxPerSec * (t * t) * dtSec
                            }
                            py > (bottomBound - edgeZonePx) && stackedListState.canScrollForward -> {
                                val t = ((py - (bottomBound - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                                maxSpeedPxPerSec * (t * t) * dtSec
                            }
                            else -> 0f
                        }
                        if (scrollDeltaPx != 0f) {
                            val consumed = stackedListState.dispatchRawDelta(scrollDeltaPx)
                            if (consumed != 0f) {
                                recalculateInsertionAndMagnet(rawDragOverlayY)
                            }
                        }
                    }
                }
            }
        }
    }

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        content = {
            CapsuleProgressModule(
                checklistId = checklist.id,
                uncheckedCount = uncheckedCount,
                totalCount = totalCount,
                progressProvider = { progressAnimatable.value },
                filterState = filterState,
                globalTagPool = globalTagPool,
                checklistTagPool = checklistTagPool,
                displayConfig = displayConfig,
                onUpdateDisplayConfig = { updated ->
                    viewModel.updateChecklistDisplayConfig(checklist.id, updated)
                },
                onResetDisplayConfig = {
                    viewModel.resetChecklistDisplayConfig(checklist.id)
                },
                onToggleFilter = { viewModel.toggleFilterUncheckedOnly() },
                onLongClickFilter = {
                    tactileHaptics.performHoldChargeComplete()
                    onOpenModal(
                        ChecklistModalContent.SelectFilterTag(
                            activeTagToken = filterState.effectiveSelectedTagsForChecklist(checklist.id).firstOrNull(),
                            checklistId = checklist.id
                        ),
                        null
                    )
                },
                onReset = {
                    onCancelEdit()
                    stagingJobs.values.forEach { it.cancel() }
                    stagingJobs.clear()
                    stagingCheckedItemIds = emptySet()
                    val checkedInOrder = items.filter { it.isChecked }.map { it.id }
                    if (!isReducedMotion && checkedInOrder.isNotEmpty()) {
                        val delays = checkedInOrder.mapIndexed { idx, id ->
                            id to (20 + idx * 35).coerceAtMost(560)
                        }.toMap()
                        resetWave = ResetWaveState(
                            waveKey = resetWave.waveKey + 1,
                            delaysByItemId = delays,
                            triggeredAtUptimeMs = android.os.SystemClock.uptimeMillis()
                        )
                    } else {
                        resetWave = ResetWaveState(waveKey = resetWave.waveKey + 1)
                    }
                    viewModel.resetChecklist(checklist.id) { checkedSnapshot ->
                        feedbackCoordinator.showUndoable(
                            R.string.snackbar_reset_checklist,
                            checklist.name
                        ) {
                            viewModel.restoreCheckedStates(checkedSnapshot)
                        }
                    }
                },
                canDeleteChecklist = canDeleteChecklist,
                archivedCount = archivedItemsCount,
                archivedItems = archivedItems,
                onUnarchiveItem = { archivedItem ->
                    viewModel.unarchiveItem(archivedItem) {
                        feedbackCoordinator.showMessage(
                            R.string.snackbar_unarchived_item,
                            archivedItem.label
                        )
                    }
                },
                onDeleteArchivedItemForever = { archivedItem ->
                    viewModel.deleteItem(archivedItem) {
                        feedbackCoordinator.showMessage(
                            R.string.snackbar_deleted_archived_item,
                            archivedItem.label
                        )
                    }
                },
                onCreateTagInPool = { name, iconKey, tagScope ->
                    viewModel.createTagInPool(
                        name = name,
                        iconKey = iconKey,
                        scope = tagScope,
                        checklistId = if (tagScope == TagScope.CHECKLIST) checklist.id else null
                    ) { created ->
                        feedbackCoordinator.showMessage(
                            R.string.snackbar_created_pool_tag,
                            created.name
                        )
                    }
                },
                onUpdateTagInPool = { originalTag, newName, newIconKey ->
                    viewModel.updateTagInPool(
                        originalTag = originalTag,
                        newName = newName,
                        newIconKey = newIconKey,
                        checklistId = if (originalTag.scope == TagScope.CHECKLIST) checklist.id else null
                    ) { outcome ->
                        when (outcome) {
                            is MainViewModel.UpdateTagOutcome.Updated -> {
                                feedbackCoordinator.showMessage(
                                    R.string.snackbar_updated_pool_tag,
                                    outcome.tag.name
                                )
                            }
                            MainViewModel.UpdateTagOutcome.DuplicateName -> {
                                feedbackCoordinator.showMessage(R.string.tag_edit_duplicate_name_error)
                            }
                            MainViewModel.UpdateTagOutcome.NoChange -> Unit
                        }
                    }
                },
                onDeleteTagFromPool = { tagDef ->
                    viewModel.deleteTagFromPool(
                        tag = tagDef,
                        checklistId = if (tagDef.scope == TagScope.CHECKLIST) checklist.id else null
                    ) { snapshot ->
                        feedbackCoordinator.showUndoable(
                            R.string.snackbar_deleted_pool_tag,
                            snapshot.tag.name
                        ) {
                            viewModel.restoreDeletedTag(snapshot)
                        }
                    }
                },
                onImportFromClipboard = { onCreatedNewChecklist ->
                    val rawClipboard = ClipboardHelper.getText(context)
                    val fallbackName = context.getString(R.string.transfer_default_imported_list_name)
                    viewModel.importFromClipboardText(
                        targetChecklistId = checklist.id,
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
                },
                onExportTextToClipboard = {
                    val text = viewModel.buildChecklistTextExport(checklist.id)
                    if (text != null) {
                        ClipboardHelper.setText(context, text)
                        feedbackCoordinator.showMessage(R.string.snackbar_transfer_copied_text)
                    }
                },
                onExportJsonToClipboard = {
                    val export = viewModel.buildChecklistFullJsonExport(checklist.id)
                    if (export != null) {
                        ClipboardHelper.setText(context, export.second)
                        feedbackCoordinator.showMessage(R.string.snackbar_transfer_copied_json)
                    }
                },
                onExportJsonToFile = {
                    onExportChecklistJsonFile(checklist.id)
                },
                activeChecklistReminder = checklistReminder,
                hasAnyActiveItemReminder = hasAnyActiveItemReminder,
                onOpenChecklistReminder = {
                    onOpenModal(
                        ChecklistModalContent.ConfigureReminder(
                            checklist = checklist,
                            item = null,
                            existingReminder = checklistReminder,
                        ),
                        reminderButtonFocusRequester
                    )
                },
                onQuickChecklistReminder15m = {
                    onReminderLongPress(
                        checklist.id,
                        null,
                        checklistReminder?.isEnabled == true
                    )
                },
                onRenameChecklist = {
                    onOpenModal(
                        ChecklistModalContent.RenameChecklist(checklist),
                        renameButtonFocusRequester
                    )
                },
                onLongClickRenameChecklist = {
                    tactileHaptics.performHoldChargeComplete()
                    val currentTheme = viewModel.themeConfig.value
                    onOpenModal(
                        ChecklistModalContent.CustomizeThemeColors(
                            isDarkMode = currentTheme?.isDarkMode ?: true,
                            useDynamicColor = currentTheme?.useDynamicColor ?: false,
                            initialPrimaryArgb = currentTheme?.customPrimaryArgb,
                            initialTertiaryArgb = currentTheme?.customTertiaryArgb,
                        ),
                        renameButtonFocusRequester
                    )
                },
                onDeleteChecklist = {
                    onOpenModal(
                        ChecklistModalContent.DeleteChecklistConfirm(
                            checklist = checklist,
                            itemCount = items.size
                        ),
                        deleteButtonFocusRequester
                    )
                },
                onSettingsPanelOpenChanged = onSettingsPanelOpenChanged,
                onSettingsTextInputFocusChanged = onSettingsTextInputFocusChanged,
                reminderButtonFocusRequester = reminderButtonFocusRequester,
                renameButtonFocusRequester = renameButtonFocusRequester,
                deleteButtonFocusRequester = deleteButtonFocusRequester,
                modifier = Modifier
                    .zIndex(20f)
                    .graphicsLayer {
                        val collapse = pageCollapseProvider()
                        val h = size.height
                        translationY = if (collapse >= 0.99f) {
                            -h - 200f
                        } else {
                            -h * collapse
                        }
                        alpha = (1f - collapse * 1.4f).coerceIn(0f, 1f)
                    }
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        containerWidthPx = size.width.toFloat()
                        containerHeightPx = size.height.toFloat()
                    }
                    .pointerInput(checklist.id) {
                        val horizontalInsetPx = with(density) { 16.dp.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            val activeEditId = currentEditingItemIdState.value ?: return@awaitEachGesture
                            val widthPx = containerWidthPx
                            if (widthPx <= 0f) return@awaitEachGesture

                            val isInsideEditingCard = stackedListState.isPointInsideItemVisualBounds(
                                key = activeEditId,
                                x = down.position.x,
                                y = down.position.y,
                                horizontalStartPx = horizontalInsetPx,
                                horizontalEndPx = (widthPx - horizontalInsetPx).coerceAtLeast(horizontalInsetPx)
                            )
                            if (isInsideEditingCard) {
                                return@awaitEachGesture
                            }

                            // 編輯模式下點擊空白處或淡化背景項目：立即消費避免誤觸，放開時自動儲存變更並平滑退出
                            down.consume()
                            val touchSlop = viewConfiguration.touchSlop
                            var movedTooFar = false
                            var pointerCancelled = false
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    pointerCancelled = true
                                    break
                                }
                                change.consume()
                                if (!change.pressed) {
                                    break
                                }
                                val dist = hypot(
                                    change.position.x - down.position.x,
                                    change.position.y - down.position.y
                                )
                                if (dist > touchSlop * 2.5f) {
                                    movedTooFar = true
                                }
                            }
                            if (!pointerCancelled && !movedTooFar && currentEditingItemIdState.value == activeEditId) {
                                currentOnCommitActiveInlineEdit()
                            }
                        }
                    }
                    .pointerInput(checklist.id) {
                        val handleRightInsetPx = with(density) { 14.dp.toPx() }
                        val handleLeftInsetPx = with(density) { 64.dp.toPx() }
                        val moveBottomThresholdPx = with(density) { 56.dp.toPx() }
                        val moveBottomDisarmPx = with(density) { 44.dp.toPx() }
                        val horizontalPullSlopPx = with(density) { 12.dp.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = true,
                                pass = PointerEventPass.Initial
                            )
                            if (draggedItemId != null || isSettlingDrop || currentEditingItemIdState.value != null) {
                                return@awaitEachGesture
                            }
                            val widthPx = containerWidthPx
                            if (widthPx <= 0f) return@awaitEachGesture

                            // O(1) X 軸快速篩除：非右側六點拖曳手把區域直接略過，完全不影響一般點擊或捲動
                            val handleLeftX = widthPx - handleLeftInsetPx
                            val handleRightX = widthPx - handleRightInsetPx
                            if (down.position.x !in handleLeftX..handleRightX) return@awaitEachGesture

                            val itemsNow = currentVisibleItemsState.value
                            if (itemsNow.isEmpty()) return@awaitEachGesture

                            var hitInfo: PlacedStackedItemInfo? = null
                            for (info in stackedListState.placedItemsInfo) {
                                if (info.isCompressed) continue
                                val itemId = info.key as? Long ?: continue
                                if (currentEditingItemIdState.value == itemId) continue
                                if (down.position.y in info.visualTopY..info.visualBottomY) {
                                    hitInfo = info
                                    break
                                }
                            }

                            val matchedInfo = hitInfo ?: return@awaitEachGesture
                            val hitItemId = matchedInfo.key as? Long ?: return@awaitEachGesture

                            // 命中右側六點拖曳手把：立即消費事件並開啟零延遲拖曳與磁吸追蹤
                            down.consume()

                            val rowTopInContainer = matchedInfo.placedTopY
                            val rowHeightPx = matchedInfo.heightPx.coerceAtLeast(1f)
                            val grabOffsetY = down.position.y - rowTopInContainer
                            val startPointerX = down.position.x
                            val minOverlayY = topOverlayInsetPxProvider().coerceAtLeast(0f)
                            val maxOverlayY = (containerHeightPx - pageBottomOverlayInsetPxProvider() - rowHeightPx)
                                .coerceAtLeast(minOverlayY)

                            stackedListState.clearOverscrollImmediate()
                            stackedListState.clearExitAnchorLock()
                            val initialOrder = itemsNow.toList()
                            val startIdx = initialOrder.indexOfFirst { it.id == hitItemId }
                            initialWorkingItems = initialOrder
                            workingItems = initialOrder
                            magneticAttractor.reset(initialSlotIndex = startIdx)
                            moveToBottomVisualState.isArmed = false
                            moveToBottomVisualState.isMovingToBottom = false
                            draggedItemHeightPx = rowHeightPx
                            val startTopY = rowTopInContainer.coerceIn(minOverlayY, maxOverlayY)
                            rawDragOverlayY = startTopY
                            springTracker.snapTo(startTopY)
                            pointerYInContainerState.floatValue = down.position.y
                            stackedListState.draggedItemKey = hitItemId
                            draggedItemId = hitItemId
                            onCancelEdit()
                            tactileHaptics.performDragPickup()

                            var gestureCancelled = false
                            var scopeDisposed = false
                            var isMoveToBottomArmed = false
                            var horizontalPullJob: Job? = null
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        gestureCancelled = true
                                        break
                                    }
                                    if (!change.pressed) {
                                        break
                                    }
                                    change.consume()

                                    val dx = change.position.x - startPointerX
                                    val nextArmed = if (isMoveToBottomArmed) {
                                        dx <= -moveBottomDisarmPx
                                    } else {
                                        dx <= -moveBottomThresholdPx
                                    }
                                    if (nextArmed != isMoveToBottomArmed) {
                                        isMoveToBottomArmed = nextArmed
                                        tactileHaptics.performDragReorderSwap()
                                        if (isMoveToBottomArmed) {
                                            if (initialWorkingItems.isNotEmpty() && workingItems != initialWorkingItems) {
                                                workingItems = initialWorkingItems
                                            }
                                            if (startIdx >= 0) {
                                                magneticAttractor.reset(initialSlotIndex = startIdx)
                                            }
                                        }
                                    }

                                    val effectivePullDx = if (dx < -horizontalPullSlopPx) {
                                        dx + horizontalPullSlopPx
                                    } else {
                                        0f
                                    }
                                    if (
                                        effectivePullDx < 0f ||
                                        moveToBottomVisualState.translationX.value != 0f ||
                                        moveToBottomVisualState.isArmed != isMoveToBottomArmed
                                    ) {
                                        horizontalPullJob?.cancel()
                                        val armedSnapshot = isMoveToBottomArmed
                                        horizontalPullJob = scope.launch {
                                            moveToBottomTransitionSpec.onHorizontalPull(
                                                visualState = moveToBottomVisualState,
                                                effectivePullDxPx = effectivePullDx,
                                                thresholdPx = moveBottomThresholdPx,
                                                isArmed = armedSnapshot
                                            )
                                        }
                                    }

                                    val newPointerY = change.position.y
                                    pointerYInContainerState.floatValue = newPointerY
                                    val minY = topOverlayInsetPxProvider().coerceAtLeast(0f)
                                    val maxY = (containerHeightPx - pageBottomOverlayInsetPxProvider() - draggedItemHeightPx)
                                        .coerceAtLeast(minY)
                                    val nextRawTopY = (newPointerY - grabOffsetY).coerceIn(minY, maxY)
                                    rawDragOverlayY = nextRawTopY
                                    if (isMoveToBottomArmed) {
                                        if (isReducedMotionState.value) {
                                            springTracker.snapTo(startTopY)
                                        } else {
                                            springTracker.setTarget(startTopY)
                                        }
                                    } else {
                                        recalculateInsertionAndMagnet(nextRawTopY)
                                    }
                                }
                            } catch (e: CancellationException) {
                                scopeDisposed = true
                                throw e
                            } finally {
                                horizontalPullJob?.cancel()
                                val activeId = draggedItemId
                                val canCommitMoveToBottom = !gestureCancelled &&
                                    isMoveToBottomArmed &&
                                    activeId != null &&
                                    initialWorkingItems.lastOrNull()?.id != activeId
                                val finalOrderIds = workingItems.map { it.id }
                                val canCommitOrder = !gestureCancelled &&
                                    !canCommitMoveToBottom &&
                                    !isMoveToBottomArmed &&
                                    magneticAttractor.canCommit() &&
                                    finalOrderIds.isNotEmpty()
                                if (scopeDisposed) {
                                    stackedListState.draggedItemKey = null
                                    draggedItemId = null
                                    isSettlingDrop = false
                                    workingItems = emptyList()
                                    initialWorkingItems = emptyList()
                                    magneticAttractor.reset()
                                    moveToBottomVisualState.isArmed = false
                                    moveToBottomVisualState.isMovingToBottom = false
                                } else if (activeId != null && canCommitMoveToBottom) {
                                    isSettlingDrop = true
                                    tactileHaptics.performDragDrop()
                                    val itemToMove = initialWorkingItems.firstOrNull { it.id == activeId }
                                    val movedToBottomList = if (itemToMove != null) {
                                        initialWorkingItems.filter { it.id != activeId } + itemToMove
                                    } else {
                                        initialWorkingItems
                                    }
                                    workingItems = movedToBottomList
                                    committedOrderIds = movedToBottomList.map { it.id }
                                    scope.launch {
                                        try {
                                            moveToBottomTransitionSpec.onCommitMoveToBottom(
                                                visualState = moveToBottomVisualState,
                                                springTracker = springTracker,
                                                resolveTargetBottomTopY = {
                                                    stackedListState.resolveSlotTargetTopY(activeId)
                                                },
                                                isReducedMotion = isReducedMotionState.value,
                                                onCommitOrder = {
                                                    viewModel.moveItemToBottom(
                                                        checklistId = checklist.id,
                                                        itemId = activeId,
                                                        showUncheckedOnly = currentShowUncheckedOnlyState.value
                                                    )
                                                }
                                            )
                                        } finally {
                                            stackedListState.suppressNextReflowFor(activeId)
                                            stackedListState.draggedItemKey = null
                                            draggedItemId = null
                                            isSettlingDrop = false
                                            workingItems = emptyList()
                                            initialWorkingItems = emptyList()
                                            magneticAttractor.reset()
                                        }
                                    }
                                } else if (activeId != null) {
                                    isSettlingDrop = true
                                    if (!gestureCancelled) {
                                        tactileHaptics.performDragDrop()
                                    }
                                    if (canCommitOrder) {
                                        committedOrderIds = finalOrderIds
                                        viewModel.reorderChecklistItems(
                                            checklistId = checklist.id,
                                            reorderedVisibleIds = finalOrderIds,
                                            showUncheckedOnly = currentShowUncheckedOnlyState.value
                                        )
                                    } else if (initialWorkingItems.isNotEmpty()) {
                                        workingItems = initialWorkingItems
                                    }
                                    scope.launch {
                                        val cancelHorizJob = launch {
                                            moveToBottomTransitionSpec.onCancelPull(
                                                visualState = moveToBottomVisualState,
                                                isReducedMotion = isReducedMotionState.value
                                            )
                                        }
                                        try {
                                            val firstFrameNanos = withFrameNanos { it }
                                            val targetY = stackedListState.resolveSlotTargetTopY(activeId)
                                                ?: springTracker.currentValueState.floatValue
                                            if (isReducedMotionState.value) {
                                                springTracker.snapTo(targetY)
                                            } else {
                                                springTracker.setTarget(targetY)
                                                var settled = springTracker.stepFrame(firstFrameNanos)
                                                val settleStartNanos = firstFrameNanos
                                                while (isActive && !settled) {
                                                    withFrameNanos { frameNanos ->
                                                        val elapsedNanos = frameNanos - settleStartNanos
                                                        settled = springTracker.stepFrame(frameNanos) ||
                                                            elapsedNanos >= 500_000_000L
                                                    }
                                                }
                                                springTracker.snapTo(targetY)
                                            }
                                            cancelHorizJob.join()
                                        } finally {
                                            cancelHorizJob.cancel()
                                            moveToBottomVisualState.snapReset()
                                            stackedListState.suppressNextReflowFor(activeId)
                                            stackedListState.draggedItemKey = null
                                            draggedItemId = null
                                            isSettlingDrop = false
                                            workingItems = emptyList()
                                            initialWorkingItems = emptyList()
                                            magneticAttractor.reset()
                                        }
                                    }
                                } else {
                                    stackedListState.draggedItemKey = null
                                    draggedItemId = null
                                    isSettlingDrop = false
                                    workingItems = emptyList()
                                    initialWorkingItems = emptyList()
                                    magneticAttractor.reset()
                                    moveToBottomVisualState.isArmed = false
                                    moveToBottomVisualState.isMovingToBottom = false
                                }
                            }
                        }
                    }
            ) {
                BidirectionalStackedCardList(
                    items = displayedItems,
                    key = { it.id },
                    state = stackedListState,
                    topInsetPxProvider = topOverlayInsetPxProvider,
                    bottomInsetPxProvider = pageBottomOverlayInsetPxProvider,
                    pinnedExpandedKeyProvider = { currentEditingItemIdState.value },
                    scrollEnabled = editingItemId == null,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalSpacing = 10.dp,
                    peekStep = 8.dp,
                    modifier = Modifier.fillMaxSize()
                ) { index, item, slotState ->
                    if (draggedItemId == item.id) {
                        val slotHeightDp = with(density) { draggedItemHeightPx.toDp() }
                            .coerceAtLeast(52.dp)
                        DashedCapsuleEmptySlot(
                            heightDp = slotHeightDp,
                            attractionWeightProvider = { magneticAttractor.weightState.floatValue }
                        )
                    } else {
                        val itemReminder = itemRemindersById[item.id]
                        val itemAutoRestore = itemAutoRestoresById[item.id]
                        CapsuleCheckItemRow(
                            item = item,
                            onToggle = {
                                val wasChecked = item.isChecked
                                val completesChecklist = !wasChecked &&
                                    items.isNotEmpty() &&
                                    items.count { !it.isChecked } == 1
                                if (showUncheckedOnly && !isReducedMotion) {
                                    if (!wasChecked) {
                                        stagingJobs[item.id]?.cancel()
                                        stagingCheckedItemIds = stagingCheckedItemIds + item.id
                                        stagingJobs[item.id] = scope.launch {
                                            delay(220L)
                                            stagingCheckedItemIds = stagingCheckedItemIds - item.id
                                            stagingJobs.remove(item.id)
                                        }
                                    } else {
                                        stagingJobs.remove(item.id)?.cancel()
                                        stagingCheckedItemIds = stagingCheckedItemIds - item.id
                                    }
                                }
                                viewModel.toggleItemChecked(item)
                                if (completesChecklist) {
                                    tactileHaptics.performAllCompleted()
                                } else {
                                    tactileHaptics.performUiToggle()
                                }
                                stackedListState.triggerNeighborRipple(
                                    sourceKey = item.id,
                                    intensity = 1f,
                                    isReducedMotion = isReducedMotion
                                )
                            },
                            isEditing = editingItemId == item.id,
                            isDimmedByOtherEdit = editingItemId != null && editingItemId != item.id,
                            editFocusProgressProvider = {
                                if (stackedListState.editFocusKey == item.id) {
                                    stackedListState.editFocusProgressState.floatValue
                                } else {
                                    0f
                                }
                            },
                            hasAutoRestore = itemAutoRestore?.isEnabled == true,
                            displayConfig = displayConfig,
                            tagPool = mergedAvailableTags,
                            activeItemReminder = itemReminder,
                            onOpenItemReminder = {
                                onOpenModal(
                                    ChecklistModalContent.ConfigureReminder(
                                        checklist = checklist,
                                        item = item,
                                        existingReminder = itemReminder,
                                        existingAutoRestore = itemAutoRestore,
                                    ),
                                    null
                                )
                            },
                            onQuickItemReminder15m = {
                                onReminderLongPress(
                                    checklist.id,
                                    item.id,
                                    itemReminder?.isEnabled == true
                                )
                            },
                            holdDeleteFillDurationMsProvider = {
                                consecutiveDeleteTracker.currentFillDurationMs()
                            },
                            stackDepthProvider = { slotState.depthState.floatValue },
                            isCompressedProvider = { slotState.isCompressed },
                            onCompressedClick = {
                                tactileHaptics.performUiClick()
                                scope.launch {
                                    stackedListState.scrollToExpandItem(
                                        index = index,
                                        animated = !isReducedMotion
                                    )
                                }
                            },
                            resetWaveKey = resetWave.waveKey,
                            resetDelayMs = resetWave.delaysByItemId[item.id],
                            resetTriggeredAtMillis = resetWave.triggeredAtUptimeMs,
                            onStartEdit = { onStartEdit(item.id, item.label) },
                            onEditTags = {
                                onOpenModal(
                                    ChecklistModalContent.ItemTagPicker(
                                        item = item,
                                        checklistId = checklist.id
                                    ),
                                    null
                                )
                            },
                            onLongClickItemTags = {
                                viewModel.quickToggleLastAddedTag(
                                    checklistId = checklist.id,
                                    item = item
                                ) { result ->
                                    feedbackCoordinator.showQuickTagToggleResult(result)
                                }
                            },
                            onEditDraftChanged = { draft -> onEditDraftChanged(item.id, draft) },
                            onConfirmEdit = { newLabel -> onConfirmEdit(item.id, newLabel) },
                            onCancelEdit = onCancelEdit,
                            onArchive = {
                                stagingJobs.remove(item.id)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - item.id
                                preEditScrollOffsetHolder.value = -1f
                                stackedListState.handoffPinnedAnchorBeforeRemoval(item.id)
                                onFinishEditForArchive()
                                viewModel.archiveItem(item) { archivedItem ->
                                    feedbackCoordinator.showUndoable(
                                        R.string.snackbar_archived_item,
                                        archivedItem.label
                                    ) {
                                        viewModel.unarchiveItem(archivedItem)
                                    }
                                }
                            },
                            onMigrate = { draftLabel ->
                                stagingJobs.remove(item.id)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - item.id
                                preEditScrollOffsetHolder.value = -1f
                                onFinishEditForArchive()
                                onOpenModal(
                                    ChecklistModalContent.MigrateItem(
                                        item = item,
                                        pendingLabel = draftLabel,
                                        sourceChecklistId = checklist.id
                                    ),
                                    null
                                )
                            },
                            onDelete = {
                                consecutiveDeleteTracker.recordDeleteCompleted()
                                stagingJobs.remove(item.id)?.cancel()
                                stagingCheckedItemIds = stagingCheckedItemIds - item.id
                                onClearEditingIfMatches(item.id)
                                viewModel.deleteItem(item) { deletedItem ->
                                    feedbackCoordinator.showUndoable(
                                        R.string.snackbar_deleted_item,
                                        deletedItem.label
                                    ) {
                                        consecutiveDeleteTracker.reset()
                                        viewModel.restoreItem(deletedItem)
                                    }
                                }
                            },
                            canMoveUp = index > 0 && draggedItemId == null,
                            canMoveDown = index < displayedItems.lastIndex && draggedItemId == null,
                            onMoveUp = {
                                if (!slotState.isCompressed) {
                                    tactileHaptics.performDragReorderSwap()
                                    viewModel.moveItemByStep(
                                        checklistId = checklist.id,
                                        itemId = item.id,
                                        delta = -1,
                                        showUncheckedOnly = showUncheckedOnly
                                    )
                                }
                            },
                            onMoveDown = {
                                if (!slotState.isCompressed) {
                                    tactileHaptics.performDragReorderSwap()
                                    viewModel.moveItemByStep(
                                        checklistId = checklist.id,
                                        itemId = item.id,
                                        delta = 1,
                                        showUncheckedOnly = showUncheckedOnly
                                    )
                                }
                            }
                        )
                    }
                }

                val draggedItem = remember(draggedItemId, workingItems) {
                    val id = draggedItemId ?: return@remember null
                    workingItems.firstOrNull { it.id == id }
                }
                if (draggedItem != null) {
                    CapsuleCheckItemRow(
                        item = draggedItem,
                        onToggle = {},
                        isEditing = false,
                        isFloatingDragged = !isSettlingDrop,
                        hasAutoRestore = itemAutoRestoresById[draggedItem.id]?.isEnabled == true,
                        displayConfig = displayConfig,
                        tagPool = mergedAvailableTags,
                        activeItemReminder = itemRemindersById[draggedItem.id],
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .graphicsLayer {
                                translationX = moveToBottomVisualState.translationX.value
                                translationY = springTracker.currentValueState.floatValue +
                                    moveToBottomVisualState.translationY.value
                                val dragScale = moveToBottomVisualState.scale.value
                                scaleX = dragScale
                                scaleY = dragScale
                                alpha = moveToBottomVisualState.alpha.value
                            }
                    )
                }
            }
        }
    ) { pageMeasurables, pageConstraints ->
        val progressPlaceable = pageMeasurables[0].measure(
            pageConstraints.copy(minHeight = 0)
        )
        val measuredProgressHeight = progressPlaceable.height.toFloat()
        if (abs(progressCardHeightState.floatValue - measuredProgressHeight) > 0.25f) {
            progressCardHeightState.floatValue = measuredProgressHeight
        }
        val listBoxPlaceable = pageMeasurables[1].measure(pageConstraints)

        layout(pageConstraints.maxWidth, pageConstraints.maxHeight) {
            listBoxPlaceable.placeRelative(0, 0)
            progressPlaceable.placeRelative(0, 0)
        }
    }
}
