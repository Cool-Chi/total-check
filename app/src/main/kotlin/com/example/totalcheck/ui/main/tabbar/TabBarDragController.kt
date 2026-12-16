package com.example.totalcheck.ui.main.tabbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.example.totalcheck.ui.main.tactile.HOLD_LOCK_DELAY_MS
import com.example.totalcheck.ui.main.tactile.TactileHaptics
import com.example.totalcheck.ui.main.tactile.computeSlideOutPressStrength

@Stable
internal class TabBarDragController(
    private val scope: CoroutineScope,
    private val scrollState: ScrollState,
    private val boundsHolder: TagRowBoundsHolder,
    private val tactileHaptics: TactileHaptics,
    private val startRowSpacerPx: Float,
    private val overlayHorizontalPadPx: Float,
    private val currentChecklistsState: State<List<ChecklistEntity>>,
    private val currentDisplayedChecklistsState: State<List<ChecklistEntity>>,
    private val currentIsReducedMotionState: State<Boolean>,
    private val currentOnReorderChecklistsState: State<(List<Long>) -> Unit>
) {
    var viewportWidthPx by mutableIntStateOf(0)
    var viewportHeightPx by mutableIntStateOf(0)

    var draggedChecklistId by mutableStateOf<Long?>(null)
    var workingChecklists by mutableStateOf<List<ChecklistEntity>>(emptyList())
    var committedOrderIds by mutableStateOf<List<Long>?>(null)
    var draggedVisualWidthPx by mutableFloatStateOf(0f)
    var draggedUnscaledHeightPx by mutableFloatStateOf(0f)
    var dragOverlayX by mutableFloatStateOf(0f)
    var dragGrabOffsetX by mutableFloatStateOf(0f)
    var isSettlingDrop by mutableStateOf(false)
    val dropOffsetAnim = Animatable(0f)
    val pointerXInViewportState = mutableFloatStateOf(0f)
    val latestPointerXRef = mutableFloatStateOf(0f)

    fun syncIncomingChecklists(rawChecklists: List<ChecklistEntity>) {
        val committed = committedOrderIds ?: return
        val incomingIds = rawChecklists.map { it.id }
        if (incomingIds == committed || incomingIds.toSet() != committed.toSet()) {
            committedOrderIds = null
        }
    }

    fun startTabDrag(checklistId: Long) {
        if (
            currentChecklistsState.value.size > 1 &&
            draggedChecklistId == null &&
            !isSettlingDrop
        ) {
            val slotIdx = currentDisplayedChecklistsState.value.indexOfFirst {
                it.id == checklistId
            }
            if (slotIdx in 0 until boundsHolder.count) {
                val vLeft = boundsHolder.visualLefts[slotIdx]
                val vRight = boundsHolder.visualRights[slotIdx]
                val vWidth = (vRight - vLeft).coerceAtLeast(1f)
                val unscaledH = boundsHolder.unscaledHeights[slotIdx]
                    .coerceAtLeast(1f)
                val startViewportX = startRowSpacerPx + vLeft - scrollState.value.toFloat()
                dragGrabOffsetX = (latestPointerXRef.floatValue - startViewportX)
                    .coerceIn(0f, vWidth)
                draggedVisualWidthPx = vWidth
                draggedUnscaledHeightPx = unscaledH
                val minX = overlayHorizontalPadPx
                val maxX = (viewportWidthPx.toFloat() - vWidth - overlayHorizontalPadPx)
                    .coerceAtLeast(minX)
                dragOverlayX = startViewportX.coerceIn(minX, maxX)
                pointerXInViewportState.floatValue = latestPointerXRef.floatValue
                workingChecklists = currentChecklistsState.value.toList()
                draggedChecklistId = checklistId
                tactileHaptics.performDragPickup()
            }
        }
    }

    fun updateDragPointerX(pointerX: Float) {
        pointerXInViewportState.floatValue = pointerX
        val minX = overlayHorizontalPadPx
        val maxX = (viewportWidthPx.toFloat() - draggedVisualWidthPx - overlayHorizontalPadPx)
            .coerceAtLeast(minX)
        dragOverlayX = (pointerX - dragGrabOffsetX).coerceIn(minX, maxX)
        recalculateInsertionSlot()
    }

    fun recalculateInsertionSlot() {
        val currentDraggedId = draggedChecklistId
        val currentList = workingChecklists
        if (currentDraggedId != null && currentList.isNotEmpty()) {
            val currentIndex = currentList.indexOfFirst { it.id == currentDraggedId }
            if (currentIndex >= 0) {
                val floatingLeftInLayout =
                    dragOverlayX + scrollState.value.toFloat() - startRowSpacerPx
                val floatingRightInLayout = floatingLeftInLayout + draggedVisualWidthPx
                var targetIndex = currentIndex
                val trackedCount = minOf(currentList.size, boundsHolder.count)
                for (idx in 0 until trackedCount) {
                    val item = currentList[idx]
                    if (item.id == currentDraggedId) continue
                    val itemCenterX = (boundsHolder.visualLefts[idx] + boundsHolder.visualRights[idx]) / 2f
                    if (idx < currentIndex && floatingLeftInLayout < itemCenterX) {
                        if (idx < targetIndex) targetIndex = idx
                    } else if (idx > currentIndex && floatingRightInLayout > itemCenterX) {
                        if (idx > targetIndex) targetIndex = idx
                    }
                }
                if (targetIndex != currentIndex) {
                    val mutable = currentList.toMutableList()
                    val moved = mutable.removeAt(currentIndex)
                    mutable.add(targetIndex, moved)
                    workingChecklists = mutable
                    tactileHaptics.performDragReorderSwap()
                }
            }
        }
    }

    fun finishDragSettle() {
        val activeId = draggedChecklistId
        val finalOrderIds = workingChecklists.map { it.id }
        if (activeId != null && !isSettlingDrop) {
            isSettlingDrop = true
            tactileHaptics.performDragDrop()
            val currentIds = currentChecklistsState.value.map { it.id }
            if (finalOrderIds.isNotEmpty() && finalOrderIds != currentIds) {
                committedOrderIds = finalOrderIds
                currentOnReorderChecklistsState.value(finalOrderIds)
            }
            val targetIdx = workingChecklists.indexOfFirst { it.id == activeId }
            val targetViewportX = if (targetIdx in 0 until boundsHolder.count) {
                startRowSpacerPx + boundsHolder.visualLefts[targetIdx] - scrollState.value.toFloat()
            } else {
                dragOverlayX
            }
            scope.launch {
                try {
                    if (!currentIsReducedMotionState.value) {
                        val startDelta = dragOverlayX - targetViewportX
                        dropOffsetAnim.snapTo(startDelta)
                        dragOverlayX = targetViewportX
                        dropOffsetAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.8f,
                                stiffness = 420f,
                                visibilityThreshold = 0.5f
                            )
                        )
                    } else {
                        dragOverlayX = targetViewportX
                        dropOffsetAnim.snapTo(0f)
                    }
                } finally {
                    boundsHolder.suppressNextReflowFor(activeId)
                    draggedChecklistId = null
                    isSettlingDrop = false
                    workingChecklists = emptyList()
                    dropOffsetAnim.snapTo(0f)
                }
            }
        }
    }
}

@Composable
internal fun rememberTabBarDragController(
    scope: CoroutineScope,
    scrollState: ScrollState,
    boundsHolder: TagRowBoundsHolder,
    tactileHaptics: TactileHaptics,
    startRowSpacerPx: Float,
    overlayHorizontalPadPx: Float,
    rawChecklists: List<ChecklistEntity>,
    currentChecklistsState: State<List<ChecklistEntity>>,
    currentDisplayedChecklistsState: State<List<ChecklistEntity>>,
    currentIsReducedMotionState: State<Boolean>,
    currentOnReorderChecklistsState: State<(List<Long>) -> Unit>
): TabBarDragController {
    val density = LocalDensity.current
    val controller = remember(
        scope,
        scrollState,
        boundsHolder,
        tactileHaptics,
        startRowSpacerPx,
        overlayHorizontalPadPx
    ) {
        TabBarDragController(
            scope = scope,
            scrollState = scrollState,
            boundsHolder = boundsHolder,
            tactileHaptics = tactileHaptics,
            startRowSpacerPx = startRowSpacerPx,
            overlayHorizontalPadPx = overlayHorizontalPadPx,
            currentChecklistsState = currentChecklistsState,
            currentDisplayedChecklistsState = currentDisplayedChecklistsState,
            currentIsReducedMotionState = currentIsReducedMotionState,
            currentOnReorderChecklistsState = currentOnReorderChecklistsState
        )
    }

    LaunchedEffect(rawChecklists, controller.committedOrderIds) {
        controller.syncIncomingChecklists(rawChecklists)
    }

    LaunchedEffect(controller.draggedChecklistId, controller.isSettlingDrop) {
        if (controller.draggedChecklistId != null && !controller.isSettlingDrop) {
            val maxEdgeZonePx = with(density) { 40.dp.toPx() }
            val maxSpeedPxPerSec = with(density) { 280.dp.toPx() }
            var lastFrameNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    val dtSec = if (lastFrameNanos == 0L) {
                        0f
                    } else {
                        ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    }
                    lastFrameNanos = frameNanos
                    if (dtSec > 0f && controller.viewportWidthPx > 0) {
                        val vw = controller.viewportWidthPx.toFloat()
                        val edgeZonePx = maxEdgeZonePx
                            .coerceAtMost(vw * 0.22f)
                            .coerceAtLeast(1f)
                        val px = controller.pointerXInViewportState.floatValue
                        val scrollDeltaPx = when {
                            px < edgeZonePx && scrollState.value > 0 -> {
                                val t = ((edgeZonePx - px) / edgeZonePx).coerceIn(0f, 1f)
                                -maxSpeedPxPerSec * (t * t) * dtSec
                            }
                            px > (vw - edgeZonePx) && scrollState.value < scrollState.maxValue -> {
                                val t = ((px - (vw - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                                maxSpeedPxPerSec * (t * t) * dtSec
                            }
                            else -> 0f
                        }
                        if (scrollDeltaPx != 0f) {
                            val consumed = scrollState.dispatchRawDelta(scrollDeltaPx)
                            if (consumed != 0f) {
                                controller.recalculateInsertionSlot()
                            }
                        }
                    }
                }
            }
        }
    }

    return controller
}

internal fun Modifier.tabBarViewportDragGesture(
    controller: TabBarDragController
): Modifier = this
    .onSizeChanged {
        controller.viewportWidthPx = it.width
        controller.viewportHeightPx = it.height
    }
    .pointerInput(controller) {
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial
            )
            controller.latestPointerXRef.floatValue = down.position.x
            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) {
                    if (controller.draggedChecklistId != null && !controller.isSettlingDrop) {
                        controller.finishDragSettle()
                    }
                    break
                }
                controller.latestPointerXRef.floatValue = change.position.x
                if (controller.draggedChecklistId != null && !controller.isSettlingDrop) {
                    change.consume()
                    controller.updateDragPointerX(change.position.x)
                }
            }
        }
    }

internal fun Modifier.tabBarRowPressGesture(
    isReducedMotion: Boolean,
    cancelRadiusPx: Float,
    viewConfig: ViewConfiguration,
    scope: CoroutineScope,
    tactileHaptics: TactileHaptics,
    boundsHolder: TagRowBoundsHolder,
    tabPressStates: HashMap<Long, TabPressState>,
    dragController: TabBarDragController,
    currentChecklistsState: State<List<ChecklistEntity>>,
    currentEditingChecklistIdState: State<Long?>,
    resolvedActiveChecklistIdProvider: () -> Long?,
    commitTabInlineRename: () -> Unit,
    startTabInlineRename: (Long) -> Unit,
    currentOnSelectPageState: State<(Int) -> Unit>
): Modifier = pointerInput(isReducedMotion, dragController) {
    var lastSelectedTapId = -1L
    var lastSelectedTapUpTimeMs = 0L
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true)
        if (dragController.draggedChecklistId != null || dragController.isSettlingDrop) {
            return@awaitEachGesture
        }
        val trackedCount = boundsHolder.count
        var hitId = -1L
        var hitLeft = 0f
        var hitRight = 0f
        val h = size.height.toFloat().coerceAtLeast(1f)
        if (down.position.y in 0f..h) {
            for (i in 0 until trackedCount) {
                val id = boundsHolder.idsBuffer[i]
                if (id <= 0L) continue
                val reflowX = boundsHolder.getReflowOffset(id)
                val vLeft = boundsHolder.visualLefts[i] + reflowX
                val vRight = boundsHolder.visualRights[i] + reflowX
                if (down.position.x in vLeft..vRight) {
                    hitId = id
                    hitLeft = vLeft
                    hitRight = vRight
                    break
                }
            }
        }
        val activeEditId = currentEditingChecklistIdState.value
        if (activeEditId != null) {
            if (hitId == activeEditId) {
                // 讓行內編輯器之 BasicTextField 與確認按鈕直接接收觸控
                return@awaitEachGesture
            } else {
                commitTabInlineRename()
            }
        }
        if (hitId <= 0L || hitId == dragController.draggedChecklistId) return@awaitEachGesture

        val wasAlreadySelectedOnDown = hitId == resolvedActiveChecklistIdProvider()
        val pressState = tabPressStates.getOrPut(hitId) { TabPressState() }
        val downTimeMs = down.uptimeMillis
        var longPressFired = false
        var isInsideBounds = true
        var gestureCancelled = false
        var isGestureLocked = false
        var exceededHorizontalSlopEarly = false

        val animateToRest: () -> Unit = {
            pressState.animJob?.cancel()
            if (isReducedMotion) {
                pressState.pressFractionState.floatValue = 0f
                pressState.animJob = scope.launch { pressState.pressAnim.snapTo(0f) }
            } else {
                pressState.animJob = scope.launch {
                    pressState.pressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.82f,
                            stiffness = 620f,
                            visibilityThreshold = 0.002f
                        )
                    ) {
                        pressState.pressFractionState.floatValue = value
                    }
                }
            }
        }

        pressState.animJob?.cancel()
        if (isReducedMotion) {
            pressState.pressFractionState.floatValue = 1f
            pressState.animJob = scope.launch { pressState.pressAnim.snapTo(1f) }
        } else {
            pressState.animJob = scope.launch {
                pressState.pressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.85f,
                        stiffness = 920f,
                        visibilityThreshold = 0.002f
                    )
                ) {
                    pressState.pressFractionState.floatValue = value
                }
            }
        }

        var longPressJob: Job? = null
        if (currentChecklistsState.value.size > 1) {
            longPressJob = scope.launch {
                delay(viewConfig.longPressTimeoutMillis)
                if (isInsideBounds && !gestureCancelled) {
                    longPressFired = true
                    animateToRest()
                    dragController.startTabDrag(hitId)
                }
            }
        }

        try {
            while (true) {
                val mainEvent = awaitPointerEvent(pass = PointerEventPass.Main)
                val mainChange = mainEvent.changes.firstOrNull { it.id == down.id }
                if (mainChange == null || mainChange.isConsumed) {
                    gestureCancelled = true
                    longPressJob?.cancel()
                    animateToRest()
                    break
                }

                var consumedBySelf = false
                if (!isGestureLocked && !exceededHorizontalSlopEarly) {
                    val heldMs = mainChange.uptimeMillis - downTimeMs
                    val movedX = abs(mainChange.position.x - down.position.x)
                    if (heldMs >= HOLD_LOCK_DELAY_MS) {
                        isGestureLocked = true
                    } else if (movedX > viewConfig.touchSlop) {
                        exceededHorizontalSlopEarly = true
                    }
                }
                if (isGestureLocked) {
                    mainChange.consume()
                    consumedBySelf = true
                }

                val event = awaitPointerEvent(pass = PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || (!consumedBySelf && change.isConsumed)) {
                    gestureCancelled = true
                    longPressJob?.cancel()
                    animateToRest()
                    break
                }

                val currentCountNow = boundsHolder.count
                var curLeft = hitLeft
                var curRight = hitRight
                for (i in 0 until currentCountNow) {
                    if (boundsHolder.idsBuffer[i] == hitId) {
                        val reflowX = boundsHolder.getReflowOffset(hitId)
                        curLeft = boundsHolder.visualLefts[i] + reflowX
                        curRight = boundsHolder.visualRights[i] + reflowX
                        break
                    }
                }
                val w = (curRight - curLeft).coerceAtLeast(1f)
                val localPosX = change.position.x - curLeft
                val localPosY = change.position.y
                isInsideBounds = localPosX in 0f..w && localPosY in 0f..h

                if (!change.pressed) {
                    longPressJob?.cancel()
                    animateToRest()
                    if (!longPressFired && isInsideBounds) {
                        val nowMs = change.uptimeMillis
                        if (
                            wasAlreadySelectedOnDown &&
                            lastSelectedTapId == hitId &&
                            (nowMs - lastSelectedTapUpTimeMs) in 1L..360L
                        ) {
                            lastSelectedTapId = -1L
                            lastSelectedTapUpTimeMs = 0L
                            tactileHaptics.performUiToggle()
                            startTabInlineRename(hitId)
                        } else {
                            if (wasAlreadySelectedOnDown) {
                                lastSelectedTapId = hitId
                                lastSelectedTapUpTimeMs = nowMs
                            } else {
                                lastSelectedTapId = -1L
                                lastSelectedTapUpTimeMs = 0L
                            }
                            val realIdx = currentChecklistsState.value.indexOfFirst { it.id == hitId }
                            if (realIdx >= 0) {
                                if (!wasAlreadySelectedOnDown) {
                                    tactileHaptics.performTabSwitch()
                                } else {
                                    tactileHaptics.performUiClick()
                                }
                                currentOnSelectPageState.value(realIdx)
                            }
                        }
                    }
                    break
                }

                val targetStrength = computeSlideOutPressStrength(
                    posX = localPosX,
                    posY = localPosY,
                    widthPx = w,
                    heightPx = h,
                    cancelRadiusPx = cancelRadiusPx
                )
                if (isReducedMotion) {
                    val snapTarget = if (isInsideBounds) 1f else 0f
                    if (pressState.pressFractionState.floatValue != snapTarget) {
                        pressState.pressFractionState.floatValue = snapTarget
                        pressState.animJob?.cancel()
                        pressState.animJob = scope.launch { pressState.pressAnim.snapTo(snapTarget) }
                    }
                } else if (!isInsideBounds) {
                    pressState.animJob?.cancel()
                    pressState.pressFractionState.floatValue = targetStrength
                    pressState.animJob = scope.launch { pressState.pressAnim.snapTo(targetStrength) }
                } else if (pressState.pressAnim.targetValue < 0.999f) {
                    pressState.animJob?.cancel()
                    pressState.animJob = scope.launch {
                        pressState.pressAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = 880f,
                                visibilityThreshold = 0.002f
                            )
                        ) {
                            pressState.pressFractionState.floatValue = value
                        }
                    }
                }
            }
        } finally {
            longPressJob?.cancel()
        }
    }
}

@Composable
internal fun BoxScope.FloatingChecklistTabOverlayHost(
    dragController: TabBarDragController,
    displayedChecklists: List<ChecklistEntity>,
    rawItemsByChecklist: Map<Long, List<CheckItemEntity>>,
    resolvedActiveChecklistIdProvider: () -> Long?,
    isReducedMotion: Boolean
) {
    val floatingChecklist = dragController.draggedChecklistId?.let { id ->
        displayedChecklists.firstOrNull { it.id == id }
    } ?: return

    val floatingItems = rawItemsByChecklist[floatingChecklist.id].orEmpty()
    val floatingUncheckedCount = remember(floatingItems) {
        floatingItems.count { !it.isChecked }
    }
    val floatingSelected = floatingChecklist.id == resolvedActiveChecklistIdProvider()
    // 保留為 State<Float>，延遲至 graphicsLayer 讀取，避免拖曳抬升／落位彈簧期間逐幀重組
    val liftScaleState = animateFloatAsState(
        targetValue = if (dragController.isSettlingDrop || isReducedMotion) 1f else FLOATING_TAG_LIFT_SCALE,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "floatingTabLiftScale"
    )
    val selectionScale = if (floatingSelected && !isReducedMotion) ACTIVE_TAG_SCALE else 1f

    Box(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .graphicsLayer {
                val rawOffset = dragController.dragOverlayX + dragController.dropOffsetAnim.value
                val centerShiftFix = (
                    dragController.draggedVisualWidthPx -
                        dragController.draggedVisualWidthPx / selectionScale
                    ) * 0.5f
                val totalOverlayScale = selectionScale * liftScaleState.value
                translationX = rawOffset + centerShiftFix
                scaleX = totalOverlayScale
                scaleY = totalOverlayScale
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
    ) {
        FloatingChecklistTagOverlay(
            checklist = floatingChecklist,
            totalCount = floatingItems.size,
            uncheckedCount = floatingUncheckedCount,
            isSelected = floatingSelected
        )
    }
}
