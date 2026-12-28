package com.example.totalcheck.ui.main.list

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.tactile.TactileHaptics

/**
 * 項目卡片六點拖曳手把即時排序、左滑 56dp 移至底部與 VSYNC 邊緣自動捲動狀態機。
 */
@Stable
internal class ItemDragReorderController(
    enterRadiusPx: Float
) {
    var containerWidthPx: Float = 0f
    var containerHeightPx: Float = 0f

    var draggedItemId by mutableStateOf<Long?>(null)
    var workingItems by mutableStateOf<List<CheckItemEntity>>(emptyList())
    var initialWorkingItems: List<CheckItemEntity> = emptyList()
    var committedOrderIds by mutableStateOf<List<Long>?>(null)
    var draggedItemHeightPx by mutableFloatStateOf(0f)
    var rawDragOverlayY: Float = 0f
    var isSettlingDrop by mutableStateOf(false)

    val springTracker = MagneticSpringTracker(
        dampingRatio = 0.85f,
        stiffness = 520f,
        visibilityThreshold = 0.5f,
        velocityThreshold = 4f
    )
    val pointerYInContainerState = mutableFloatStateOf(0f)
    val magneticAttractor = MagneticAttractorState(
        defaultEnterRadiusPx = enterRadiusPx,
        commitThreshold = 0.35f
    )
    val moveToBottomVisualState = MoveToBottomVisualState()
    val moveToBottomTransitionSpec: ItemMoveToBottomTransitionSpec = DefaultItemMoveToBottomTransitionSpec

    private var slotTopsBuffer = FloatArray(64)
    private var slotCentersBuffer = FloatArray(64)

    fun resetActiveDrag(stackedListState: StackedCardListState, clearCommitted: Boolean = false) {
        stackedListState.draggedItemKey = null
        draggedItemId = null
        isSettlingDrop = false
        workingItems = emptyList()
        initialWorkingItems = emptyList()
        if (clearCommitted) {
            committedOrderIds = null
        }
        magneticAttractor.reset()
        moveToBottomVisualState.isArmed = false
        moveToBottomVisualState.isMovingToBottom = false
    }

    fun resolveDisplayedItems(visibleItems: List<CheckItemEntity>): List<CheckItemEntity> {
        val currentDragged = draggedItemId
        val currentWorking = workingItems
        val committed = committedOrderIds
        return when {
            currentDragged != null && currentWorking.isNotEmpty() -> currentWorking
            committed != null -> {
                val byId = visibleItems.associateBy { it.id }
                val ordered = committed.mapNotNull { byId[it] }
                val orderSet = committed.toSet()
                val extras = visibleItems.filter { it.id !in orderSet }
                ordered + extras
            }
            else -> visibleItems
        }
    }

    fun recalculateInsertionAndMagnet(
        rawTopY: Float,
        stackedListState: StackedCardListState,
        topOverlayInsetPxProvider: () -> Float,
        bottomOverlayInsetPxProvider: () -> Float,
        isReducedMotion: Boolean,
        tactileHaptics: TactileHaptics
    ) {
        val currentDraggedId = draggedItemId
        val currentList = workingItems
        if (currentDraggedId == null || currentList.isEmpty()) return
        val currentIndex = currentList.indexOfFirst { it.id == currentDraggedId }
        if (currentIndex < 0) return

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
        val maxY = (containerHeightPx - bottomOverlayInsetPxProvider() - draggedItemHeightPx)
            .coerceAtLeast(minY)
        val clampedTargetY = blendedTopY.coerceIn(minY, maxY)
        if (isReducedMotion) {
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

@Composable
internal fun rememberItemDragReorderController(
    checklistId: Long,
    visibleItems: List<CheckItemEntity>,
    stackedListState: StackedCardListState,
    topOverlayInsetPxProvider: () -> Float,
    bottomOverlayInsetPxProvider: () -> Float,
    isReducedMotionState: State<Boolean>,
    tactileHaptics: TactileHaptics
): ItemDragReorderController {
    val density = LocalDensity.current
    val enterRadiusPx = with(density) { 72.dp.toPx() }
    val controller = remember(checklistId, enterRadiusPx) {
        ItemDragReorderController(enterRadiusPx = enterRadiusPx)
    }

    DisposableEffect(checklistId) {
        onDispose {
            controller.resetActiveDrag(stackedListState, clearCommitted = true)
        }
    }

    LaunchedEffect(visibleItems, controller.committedOrderIds) {
        val committed = controller.committedOrderIds ?: return@LaunchedEffect
        if (visibleItems.map { it.id } == committed) {
            controller.committedOrderIds = null
        } else {
            delay(600L)
            controller.committedOrderIds = null
        }
    }

    // 單一 VSYNC 迴圈同時步進連續欠阻尼彈簧與漸變邊緣自動捲動（0 Cancellation Starvation / 0 重組）
    LaunchedEffect(controller.draggedItemId, controller.isSettlingDrop) {
        if (controller.draggedItemId != null && !controller.isSettlingDrop) {
            controller.springTracker.resetFrameClock()
            val maxEdgeZonePx = with(density) { 48.dp.toPx() }
            val maxSpeedPxPerSec = with(density) { 300.dp.toPx() }
            var lastFrameNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    if (!isReducedMotionState.value) {
                        controller.springTracker.stepFrame(frameNanos)
                    }
                    val dtSec = if (lastFrameNanos == 0L) {
                        0f
                    } else {
                        ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    }
                    lastFrameNanos = frameNanos
                    if (!controller.moveToBottomVisualState.isArmed && dtSec > 0f && controller.containerHeightPx > 0f) {
                        val topBound = topOverlayInsetPxProvider().coerceAtLeast(0f)
                        val bottomBound = (controller.containerHeightPx - bottomOverlayInsetPxProvider())
                            .coerceAtLeast(topBound + 1f)
                        val activeSpan = (bottomBound - topBound).coerceAtLeast(1f)
                        val edgeZonePx = maxEdgeZonePx
                            .coerceAtMost(activeSpan * 0.22f)
                            .coerceAtLeast(1f)
                        val py = controller.pointerYInContainerState.floatValue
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
                                controller.recalculateInsertionAndMagnet(
                                    rawTopY = controller.rawDragOverlayY,
                                    stackedListState = stackedListState,
                                    topOverlayInsetPxProvider = topOverlayInsetPxProvider,
                                    bottomOverlayInsetPxProvider = bottomOverlayInsetPxProvider,
                                    isReducedMotion = isReducedMotionState.value,
                                    tactileHaptics = tactileHaptics
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    return controller
}

internal fun Modifier.itemDragReorderGesture(
    checklistId: Long,
    density: Density,
    scope: CoroutineScope,
    controller: ItemDragReorderController,
    stackedListState: StackedCardListState,
    tactileHaptics: TactileHaptics,
    visibleItemsState: State<List<CheckItemEntity>>,
    showUncheckedOnlyState: State<Boolean>,
    isReducedMotionState: State<Boolean>,
    editingItemIdState: State<Long?>,
    topOverlayInsetPxProvider: () -> Float,
    bottomOverlayInsetPxProvider: () -> Float,
    onCancelEdit: () -> Unit,
    onCommitReorder: (reorderedVisibleIds: List<Long>, showUncheckedOnly: Boolean) -> Unit,
    onCommitMoveToBottom: (itemId: Long, showUncheckedOnly: Boolean) -> Unit
): Modifier = pointerInput(checklistId) {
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
        if (controller.draggedItemId != null || controller.isSettlingDrop || editingItemIdState.value != null) {
            return@awaitEachGesture
        }
        val widthPx = controller.containerWidthPx
        if (widthPx <= 0f) return@awaitEachGesture

        // O(1) X 軸快速篩除：非右側六點拖曳手把區域直接略過，完全不影響一般點擊或捲動
        val handleLeftX = widthPx - handleLeftInsetPx
        val handleRightX = widthPx - handleRightInsetPx
        if (down.position.x !in handleLeftX..handleRightX) return@awaitEachGesture

        val itemsNow = visibleItemsState.value
        if (itemsNow.isEmpty()) return@awaitEachGesture

        var hitInfo: PlacedStackedItemInfo? = null
        for (info in stackedListState.placedItemsInfo) {
            if (info.isCompressed) continue
            val itemId = info.key as? Long ?: continue
            if (editingItemIdState.value == itemId) continue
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
        val maxOverlayY = (controller.containerHeightPx - bottomOverlayInsetPxProvider() - rowHeightPx)
            .coerceAtLeast(minOverlayY)

        stackedListState.clearOverscrollImmediate()
        stackedListState.clearExitAnchorLock()
        val initialOrder = itemsNow.toList()
        val startIdx = initialOrder.indexOfFirst { it.id == hitItemId }
        controller.initialWorkingItems = initialOrder
        controller.workingItems = initialOrder
        controller.magneticAttractor.reset(initialSlotIndex = startIdx)
        controller.moveToBottomVisualState.isArmed = false
        controller.moveToBottomVisualState.isMovingToBottom = false
        controller.draggedItemHeightPx = rowHeightPx
        val startTopY = rowTopInContainer.coerceIn(minOverlayY, maxOverlayY)
        controller.rawDragOverlayY = startTopY
        controller.springTracker.snapTo(startTopY)
        controller.pointerYInContainerState.floatValue = down.position.y
        stackedListState.draggedItemKey = hitItemId
        controller.draggedItemId = hitItemId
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
                        if (controller.initialWorkingItems.isNotEmpty() &&
                            controller.workingItems != controller.initialWorkingItems
                        ) {
                            controller.workingItems = controller.initialWorkingItems
                        }
                        if (startIdx >= 0) {
                            controller.magneticAttractor.reset(initialSlotIndex = startIdx)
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
                    controller.moveToBottomVisualState.translationX.value != 0f ||
                    controller.moveToBottomVisualState.isArmed != isMoveToBottomArmed
                ) {
                    horizontalPullJob?.cancel()
                    val armedSnapshot = isMoveToBottomArmed
                    horizontalPullJob = scope.launch {
                        controller.moveToBottomTransitionSpec.onHorizontalPull(
                            visualState = controller.moveToBottomVisualState,
                            effectivePullDxPx = effectivePullDx,
                            thresholdPx = moveBottomThresholdPx,
                            isArmed = armedSnapshot
                        )
                    }
                }

                val newPointerY = change.position.y
                controller.pointerYInContainerState.floatValue = newPointerY
                val minY = topOverlayInsetPxProvider().coerceAtLeast(0f)
                val maxY = (controller.containerHeightPx - bottomOverlayInsetPxProvider() - controller.draggedItemHeightPx)
                    .coerceAtLeast(minY)
                val nextRawTopY = (newPointerY - grabOffsetY).coerceIn(minY, maxY)
                controller.rawDragOverlayY = nextRawTopY
                if (isMoveToBottomArmed) {
                    if (isReducedMotionState.value) {
                        controller.springTracker.snapTo(startTopY)
                    } else {
                        controller.springTracker.setTarget(startTopY)
                    }
                } else {
                    controller.recalculateInsertionAndMagnet(
                        rawTopY = nextRawTopY,
                        stackedListState = stackedListState,
                        topOverlayInsetPxProvider = topOverlayInsetPxProvider,
                        bottomOverlayInsetPxProvider = bottomOverlayInsetPxProvider,
                        isReducedMotion = isReducedMotionState.value,
                        tactileHaptics = tactileHaptics
                    )
                }
            }
        } catch (e: CancellationException) {
            scopeDisposed = true
            throw e
        } finally {
            horizontalPullJob?.cancel()
            val activeId = controller.draggedItemId
            val canCommitMoveToBottom = !gestureCancelled &&
                isMoveToBottomArmed &&
                activeId != null &&
                controller.initialWorkingItems.lastOrNull()?.id != activeId
            val finalOrderIds = controller.workingItems.map { it.id }
            val canCommitOrder = !gestureCancelled &&
                !canCommitMoveToBottom &&
                !isMoveToBottomArmed &&
                controller.magneticAttractor.canCommit() &&
                finalOrderIds.isNotEmpty()
            if (scopeDisposed) {
                controller.resetActiveDrag(stackedListState)
            } else if (activeId != null && canCommitMoveToBottom) {
                controller.isSettlingDrop = true
                tactileHaptics.performDragDrop()
                val itemToMove = controller.initialWorkingItems.firstOrNull { it.id == activeId }
                val movedToBottomList = if (itemToMove != null) {
                    controller.initialWorkingItems.filter { it.id != activeId } + itemToMove
                } else {
                    controller.initialWorkingItems
                }
                controller.workingItems = movedToBottomList
                controller.committedOrderIds = movedToBottomList.map { it.id }
                scope.launch {
                    try {
                        controller.moveToBottomTransitionSpec.onCommitMoveToBottom(
                            visualState = controller.moveToBottomVisualState,
                            springTracker = controller.springTracker,
                            resolveTargetBottomTopY = {
                                stackedListState.resolveSlotTargetTopY(activeId)
                            },
                            isReducedMotion = isReducedMotionState.value,
                            onCommitOrder = {
                                onCommitMoveToBottom(activeId, showUncheckedOnlyState.value)
                            }
                        )
                    } finally {
                        stackedListState.suppressNextReflowFor(activeId)
                        controller.resetActiveDrag(stackedListState)
                    }
                }
            } else if (activeId != null) {
                controller.isSettlingDrop = true
                if (!gestureCancelled) {
                    tactileHaptics.performDragDrop()
                }
                if (canCommitOrder) {
                    controller.committedOrderIds = finalOrderIds
                    onCommitReorder(finalOrderIds, showUncheckedOnlyState.value)
                } else if (controller.initialWorkingItems.isNotEmpty()) {
                    controller.workingItems = controller.initialWorkingItems
                }
                scope.launch {
                    val cancelHorizJob = launch {
                        controller.moveToBottomTransitionSpec.onCancelPull(
                            visualState = controller.moveToBottomVisualState,
                            isReducedMotion = isReducedMotionState.value
                        )
                    }
                    try {
                        val firstFrameNanos = withFrameNanos { it }
                        val targetY = stackedListState.resolveSlotTargetTopY(activeId)
                            ?: controller.springTracker.currentValueState.floatValue
                        if (isReducedMotionState.value) {
                            controller.springTracker.snapTo(targetY)
                        } else {
                            controller.springTracker.setTarget(targetY)
                            var settled = controller.springTracker.stepFrame(firstFrameNanos)
                            val settleStartNanos = firstFrameNanos
                            while (isActive && !settled) {
                                withFrameNanos { frameNanos ->
                                    val elapsedNanos = frameNanos - settleStartNanos
                                    settled = controller.springTracker.stepFrame(frameNanos) ||
                                        elapsedNanos >= 500_000_000L
                                }
                            }
                            controller.springTracker.snapTo(targetY)
                        }
                        cancelHorizJob.join()
                    } finally {
                        cancelHorizJob.cancel()
                        controller.moveToBottomVisualState.snapReset()
                        stackedListState.suppressNextReflowFor(activeId)
                        controller.resetActiveDrag(stackedListState)
                    }
                }
            } else {
                controller.resetActiveDrag(stackedListState)
            }
        }
    }
}

@Composable
internal fun FloatingDraggedItemOverlay(
    controller: ItemDragReorderController,
    itemRemindersById: ImmutableMap<Long, ReminderEntity>,
    itemAutoRestoresById: ImmutableMap<Long, ReminderEntity>,
    itemLiveUpdatesById: ImmutableMap<Long, ReminderEntity> = ImmutableMap(emptyMap()),
    displayConfig: ChecklistDisplayConfig,
    mergedAvailableTags: ImmutableList<TagDefinition>
) {
    val draggedItem = remember(controller.draggedItemId, controller.workingItems) {
        val id = controller.draggedItemId ?: return@remember null
        controller.workingItems.firstOrNull { it.id == id }
    }
    if (draggedItem != null) {
        CapsuleCheckItemRow(
            item = draggedItem,
            onToggle = {},
            isEditing = false,
            isFloatingDragged = !controller.isSettlingDrop,
            activeItemAutoRestore = itemAutoRestoresById.map[draggedItem.id],
            displayConfig = displayConfig,
            tagPool = mergedAvailableTags,
            activeItemReminder = itemRemindersById.map[draggedItem.id],
            activeItemLiveUpdate = itemLiveUpdatesById.map[draggedItem.id],
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .graphicsLayer {
                    translationX = controller.moveToBottomVisualState.translationX.value
                    translationY = controller.springTracker.currentValueState.floatValue +
                        controller.moveToBottomVisualState.translationY.value
                    val dragScale = controller.moveToBottomVisualState.scale.value
                    scaleX = dragScale
                    scaleY = dragScale
                    alpha = controller.moveToBottomVisualState.alpha.value
                }
        )
    }
}
