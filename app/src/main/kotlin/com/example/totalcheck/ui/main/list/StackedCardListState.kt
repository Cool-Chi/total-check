package com.example.totalcheck.ui.main.list

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.Placeable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs

@Stable
class StackedCardListState {
    private val reflowTracker = StackedCardReflowTracker()

    internal val scrollOffsetState: MutableFloatState = mutableFloatStateOf(0f)
    internal val maxScrollState: MutableFloatState = mutableFloatStateOf(0f)
    internal val viewportHeightState: MutableFloatState = mutableFloatStateOf(0f)
    internal val animFrameNanos: MutableLongState
        get() = reflowTracker.animFrameNanos
    internal val rawOverscrollState: MutableFloatState = mutableFloatStateOf(0f)
    internal val visualOverscrollState: MutableFloatState = mutableFloatStateOf(0f)
    internal val editBottomInsetFloorState: MutableFloatState = mutableFloatStateOf(0f)
    internal val editTopInsetTargetState: MutableFloatState = mutableFloatStateOf(Float.NaN)
    internal val editFocusProgressState: MutableFloatState = mutableFloatStateOf(0f)
    internal val editFocusStartTopYState: MutableFloatState = mutableFloatStateOf(Float.NaN)
    internal val editFocusDesiredTopYState: MutableFloatState = mutableFloatStateOf(Float.NaN)
    internal val editExitRestTopYState: MutableFloatState = mutableFloatStateOf(Float.NaN)
    internal val editExitHoldActiveState: MutableState<Boolean> = mutableStateOf(false)
    internal var editFocusKey: Any? = null
    internal var editFocusIsExiting: Boolean = false
    internal var editFocusExitDenom: Float = 1f
    internal var lastAppliedFocusShiftYPx: Float = 0f
    internal var maxOverscrollPx: Float = 200f
    internal var isReducedMotionEnabled: Boolean = false
    internal var isFlinging: Boolean = false
    internal var isProgrammaticScroll: Boolean = false
    internal var draggedItemKey: Any? = null

    internal var lastPinnedKey: Any? = null
    internal var lastPinnedVisualTopY: Float = 0f
    private var pendingRemovalAnchorHandoff: Boolean = false
    internal var userScrolledManuallySinceReset: Boolean = false
    private var exitAnchorKey: Any? = null
    internal var exitAnchorVisualTopY: Float = 0f
    private var exitAnchorExpireNanos: Long = 0L

    internal val reflowSignal: MutableSharedFlow<Unit>
        get() = reflowTracker.reflowSignal
    internal val activeRippleWaves: ArrayList<NeighborRippleWave>
        get() = reflowTracker.activeRippleWaves
    internal val rippleSourceIndicesBuffer: IntArray
        get() = reflowTracker.rippleSourceIndicesBuffer
    internal var currentRippleFrameNanos: Long
        get() = reflowTracker.currentRippleFrameNanos
        set(value) {
            reflowTracker.currentRippleFrameNanos = value
        }

    // 可重用 O(1) 鍵值索引表：於 Measure 階段重建，取代 Placement 與狀態查詢內之 O(N) indexOf()
    internal val indexByKey = HashMap<Any, Int>(64)

    internal var placeablesBuffer: Array<Placeable?> = arrayOfNulls(32)
    internal var placedTopYsBuffer: FloatArray = FloatArray(32)
    internal var scalesBuffer: FloatArray = FloatArray(32)
    internal var alphasBuffer: FloatArray = FloatArray(32)
    internal var zIndicesBuffer: FloatArray = FloatArray(32)
    internal var originYsBuffer: FloatArray = FloatArray(32)
    internal var depthsBuffer: FloatArray = FloatArray(32)
    internal var visibleFlagsBuffer: BooleanArray = BooleanArray(32)
    internal var isTopStackBuffer: BooleanArray = BooleanArray(32)
    internal var isBottomStackBuffer: BooleanArray = BooleanArray(32)
    internal var currentPlacedCount: Int = 0

    internal var currentItemTops: FloatArray = FloatArray(0)
    internal var currentItemHeights: FloatArray = FloatArray(0)
    internal var currentKeys: List<Any> = emptyList()
    internal var currentTotalLinearHeight: Float = 0f
    internal var currentTopMarginPx: Float = 0f
    internal var currentBottomMarginPx: Float = 0f
    internal var currentTopInsetPx: Float = 0f
    internal var currentBottomInsetPx: Float = 0f
    internal var currentActiveMaxDepth: Float = MAX_STACK_DEPTH
    internal var currentPeekStepPx: Float = 0f
    internal var currentGapPx: Float = 0f
    internal var currentAvgStridePx: Float = 0f

    internal val currentAvgSlotPitchPx: Float
        get() {
            val count = currentKeys.size
            if (count <= 0) return 1f
            val span = (currentTotalLinearHeight - currentTopMarginPx - currentBottomMarginPx + currentGapPx)
                .coerceAtLeast(1f)
            return (span / count).coerceAtLeast(1f)
        }

    internal fun keyIndexOf(key: Any): Int = indexByKey[key] ?: -1

    fun suppressNextReflowFor(key: Any) = reflowTracker.suppressNextReflowFor(key)

    internal fun recordPinnedFrame(key: Any, visualTopY: Float) {
        lastPinnedKey = key
        lastPinnedVisualTopY = visualTopY
    }

    internal fun beginExitAnchorLock(
        key: Any,
        visualTopY: Float,
        nowNanos: Long,
        durationNanos: Long = 900_000_000L
    ) {
        exitAnchorKey = key
        exitAnchorVisualTopY = visualTopY
        exitAnchorExpireNanos = nowNanos + durationNanos
    }

    internal fun activeExitAnchorKey(nowNanos: Long): Any? {
        val k = exitAnchorKey ?: return null
        if (nowNanos >= exitAnchorExpireNanos) {
            exitAnchorKey = null
            return null
        }
        return k
    }

    fun hasActiveExitAnchor(): Boolean = exitAnchorKey != null

    fun clearExitAnchorLock() {
        exitAnchorKey = null
        exitAnchorExpireNanos = 0L
    }

    internal fun consumePendingRemovalAnchorHandoff(): Boolean {
        val pending = pendingRemovalAnchorHandoff
        pendingRemovalAnchorHandoff = false
        return pending
    }

    /**
     * 當單項處於原地編輯鎖定狀態被封存/移除時，將退場視覺錨點無縫轉交給緊鄰的現存卡片，
     * 避免原項目自鍵值陣列消失後導致退場錨點失效與頁面跳動。
     */
    fun handoffPinnedAnchorBeforeRemoval(removedKey: Any) {
        val idx = keyIndexOf(removedKey)
        if (idx < 0) {
            pendingRemovalAnchorHandoff = false
            return
        }
        val prevKey = if (idx - 1 >= 0) currentKeys[idx - 1] else null
        val nextKey = if (idx + 1 < currentKeys.size) currentKeys[idx + 1] else null
        val neighborKey = prevKey ?: nextKey
        if (neighborKey != null) {
            val neighborIdx = if (prevKey != null) idx - 1 else idx + 1
            val neighborVisualTopY = if (
                neighborIdx in 0 until currentPlacedCount &&
                visibleFlagsBuffer[neighborIdx]
            ) {
                placedTopYsBuffer[neighborIdx]
            } else {
                lastPinnedVisualTopY
            }
            if (prevKey == null && nextKey != null) {
                suppressNextReflowFor(nextKey)
            }
            lastPinnedKey = neighborKey
            lastPinnedVisualTopY = neighborVisualTopY
            pendingRemovalAnchorHandoff = true
        } else {
            lastPinnedKey = null
            pendingRemovalAnchorHandoff = false
            clearExitAnchorLock()
        }
    }

    fun resolveSlotTargetTopY(key: Any): Float? {
        val idx = keyIndexOf(key)
        if (idx < 0 || idx >= currentItemTops.size) return null
        if (idx < currentPlacedCount && visibleFlagsBuffer[idx]) {
            return placedTopYsBuffer[idx]
        }
        return currentTopInsetPx + currentItemTops[idx] - scrollOffsetState.floatValue
    }

    fun fillCandidateSlotsForDraggedItem(
        draggedKey: Any,
        draggedHeightPx: Float,
        outSlotTops: FloatArray,
        outSlotCenters: FloatArray
    ): Int {
        val keys = currentKeys
        val heights = currentItemHeights
        val n = minOf(keys.size, heights.size)
        if (n <= 0 || outSlotTops.size < n || outSlotCenters.size < n) return 0

        val topInset = currentTopInsetPx
        val scroll = scrollOffsetState.floatValue
        val gap = currentGapPx
        val halfDragged = draggedHeightPx * 0.5f

        var cursorContentY = currentTopMarginPx
        var slotIdx = 0
        for (i in 0 until n) {
            if (keys[i] == draggedKey) continue
            val slotTopY = topInset + cursorContentY - scroll
            outSlotTops[slotIdx] = slotTopY
            outSlotCenters[slotIdx] = slotTopY + halfDragged
            slotIdx++
            cursorContentY += heights[i] + gap
        }
        val lastSlotTopY = topInset + cursorContentY - scroll
        outSlotTops[slotIdx] = lastSlotTopY
        outSlotCenters[slotIdx] = lastSlotTopY + halfDragged
        return slotIdx + 1
    }

    internal fun clearWhenEmpty() {
        if (maxScrollState.floatValue != 0f) maxScrollState.floatValue = 0f
        if (scrollOffsetState.floatValue != 0f) scrollOffsetState.floatValue = 0f
        clearOverscrollImmediate()
        currentPlacedCount = 0
        currentKeys = emptyList()
        indexByKey.clear()
        currentItemTops = FloatArray(0)
        currentItemHeights = FloatArray(0)
        currentTotalLinearHeight = 0f
        currentAvgStridePx = 0f
        reflowTracker.clear()
        lastPinnedKey = null
        pendingRemovalAnchorHandoff = false
        exitAnchorKey = null
        editFocusKey = null
        editFocusIsExiting = false
        editFocusExitDenom = 1f
        if (!editTopInsetTargetState.floatValue.isNaN()) editTopInsetTargetState.floatValue = Float.NaN
        if (editFocusProgressState.floatValue != 0f) editFocusProgressState.floatValue = 0f
        if (!editFocusStartTopYState.floatValue.isNaN()) editFocusStartTopYState.floatValue = Float.NaN
        if (!editFocusDesiredTopYState.floatValue.isNaN()) editFocusDesiredTopYState.floatValue = Float.NaN
        if (!editExitRestTopYState.floatValue.isNaN()) editExitRestTopYState.floatValue = Float.NaN
        if (editExitHoldActiveState.value) editExitHoldActiveState.value = false
        lastAppliedFocusShiftYPx = 0f
    }

    val placedItemsInfo: List<PlacedStackedItemInfo>
        get() {
            val n = currentPlacedCount
            val keys = currentKeys
            val heights = currentItemHeights
            val count = minOf(n, minOf(keys.size, heights.size))
            if (count <= 0) return emptyList()
            val list = ArrayList<PlacedStackedItemInfo>(count)
            for (i in 0 until count) {
                if (!visibleFlagsBuffer[i]) continue
                list.add(
                    PlacedStackedItemInfo(
                        index = i,
                        key = keys[i],
                        placedTopY = placedTopYsBuffer[i],
                        heightPx = heights[i],
                        scale = scalesBuffer[i],
                        depth = depthsBuffer[i],
                        isTopStack = isTopStackBuffer[i],
                        isBottomStack = isBottomStackBuffer[i]
                    )
                )
            }
            return list
        }

    internal fun ensureBufferCapacity(size: Int) {
        if (placeablesBuffer.size < size) {
            val nextSize = maxOf(size, placeablesBuffer.size * 2)
            placeablesBuffer = arrayOfNulls(nextSize)
            placedTopYsBuffer = FloatArray(nextSize)
            scalesBuffer = FloatArray(nextSize)
            alphasBuffer = FloatArray(nextSize)
            zIndicesBuffer = FloatArray(nextSize)
            originYsBuffer = FloatArray(nextSize)
            depthsBuffer = FloatArray(nextSize)
            visibleFlagsBuffer = BooleanArray(nextSize)
            isTopStackBuffer = BooleanArray(nextSize)
            isBottomStackBuffer = BooleanArray(nextSize)
        }
    }

    val scrollOffsetPx: Float
        get() = scrollOffsetState.floatValue

    val maxScrollPx: Float
        get() = maxScrollState.floatValue

    val canScrollForward: Boolean
        get() = scrollOffsetState.floatValue < maxScrollState.floatValue - 0.5f

    val canScrollBackward: Boolean
        get() = scrollOffsetState.floatValue > 0.5f

    val scrollableState: ScrollableState = ScrollableState { delta ->
        consumeScrollDelta(delta)
    }

    internal fun consumeScrollDelta(delta: Float): Float {
        if (delta == 0f) return 0f
        if (!isProgrammaticScroll && abs(delta) > 0.5f) {
            userScrolledManuallySinceReset = true
            clearExitAnchorLock()
            if (editExitHoldActiveState.value) {
                clearEditFocusVisualState()
            }
        }
        var remainingDelta = delta
        val maxVisual = maxOverscrollPx.coerceAtLeast(1f)

        // 1. 若目前處於邊界過界拉伸狀態，且手勢往反方向推回，優先以初段斜率平滑收回過界量
        computeOverscrollUnwindStep(
            currentVisualPx = visualOverscrollState.floatValue,
            remainingDeltaPx = remainingDelta,
            maxVisualPx = maxVisual,
        )?.let { unwound ->
            visualOverscrollState.floatValue = unwound.nextVisualPx
            rawOverscrollState.floatValue = unwound.nextRawPx
            remainingDelta = unwound.remainingDeltaPx
        }

        // 2. 在合法捲動區間 [0, maxScroll] 內正常消耗捲動位移
        val currentScroll = scrollOffsetState.floatValue
        val maxScroll = maxScrollState.floatValue
        val targetScroll = (currentScroll + remainingDelta).coerceIn(0f, maxScroll)
        val scrollConsumed = targetScroll - currentScroll
        if (scrollConsumed != 0f) {
            scrollOffsetState.floatValue = targetScroll
        }
        val leftoverDelta = remainingDelta - scrollConsumed

        // 3. 抵達邊界後若仍有剩餘手勢位移：手指拖曳進阻尼拉伸，慣性滑動交由 FlingBehavior 緩衝回彈
        if (
            abs(leftoverDelta) > 0.001f &&
            !isReducedMotionEnabled &&
            !isFlinging &&
            !isProgrammaticScroll
        ) {
            val maxRaw = maxVisual * 14f
            val nextRaw = (rawOverscrollState.floatValue - leftoverDelta).coerceIn(-maxRaw, maxRaw)
            rawOverscrollState.floatValue = nextRaw
            visualOverscrollState.floatValue = computeVisualOverscrollPx(nextRaw, maxVisual)
            return delta
        }

        return delta - leftoverDelta
    }

    internal fun currentOverscrollDerivative(): Float = computeOverscrollDerivative(
        rawOverscrollPx = rawOverscrollState.floatValue,
        maxVisualPx = maxOverscrollPx.coerceAtLeast(1f),
    )

    internal fun clearOverscrollImmediate() {
        if (rawOverscrollState.floatValue != 0f) rawOverscrollState.floatValue = 0f
        if (visualOverscrollState.floatValue != 0f) visualOverscrollState.floatValue = 0f
    }

    internal suspend fun runOverscrollSpringToZero(initialVelocityPxPerSec: Float) {
        val startVisual = visualOverscrollState.floatValue
        if (abs(startVisual) < 0.5f && abs(initialVelocityPxPerSec) < 10f) {
            clearOverscrollImmediate()
            return
        }
        if (isReducedMotionEnabled) {
            clearOverscrollImmediate()
            return
        }
        val maxVisual = maxOverscrollPx.coerceAtLeast(1f)
        val isFromBoundaryImpact = abs(startVisual) < 0.5f
        animate(
            initialValue = startVisual,
            targetValue = 0f,
            initialVelocity = initialVelocityPxPerSec,
            animationSpec = spring(
                dampingRatio = 1.0f,
                stiffness = 420f,
                visibilityThreshold = 0.25f
            )
        ) { value, _ ->
            val clampedVisual = if (isFromBoundaryImpact) {
                computeVisualOverscrollPx(value / OVERSCROLL_INITIAL_SLOPE, maxVisual)
            } else {
                value.coerceIn(-maxVisual, maxVisual)
            }
            visualOverscrollState.floatValue = clampedVisual
            rawOverscrollState.floatValue = computeRawFromVisualOverscrollPx(clampedVisual, maxVisual)
        }
        clearOverscrollImmediate()
    }

    internal suspend fun settleOverscrollIfIdle() {
        if (abs(visualOverscrollState.floatValue) <= 0.5f) {
            clearOverscrollImmediate()
            return
        }
        scrollableState.scroll(MutatePriority.Default) {
            runOverscrollSpringToZero(initialVelocityPxPerSec = 0f)
        }
    }

    fun dispatchRawDelta(delta: Float): Float {
        clearOverscrollImmediate()
        val current = scrollOffsetState.floatValue
        val max = maxScrollState.floatValue
        val target = (current + delta).coerceIn(0f, max)
        val consumed = target - current
        if (consumed != 0f) {
            scrollOffsetState.floatValue = target
        }
        return consumed
    }

    suspend fun animateScrollDelta(
        targetDelta: Float,
        animationSpec: AnimationSpec<Float> = spring(dampingRatio = 0.85f, stiffness = 340f)
    ) {
        if (abs(targetDelta) < 0.5f) return
        scrollableState.scroll(MutatePriority.Default) {
            isProgrammaticScroll = true
            try {
                clearOverscrollImmediate()
                var prev = 0f
                animate(
                    initialValue = 0f,
                    targetValue = targetDelta,
                    animationSpec = animationSpec
                ) { value, _ ->
                    prev += scrollBy(value - prev)
                }
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    suspend fun scrollToTop(animated: Boolean = true) {
        clearOverscrollImmediate()
        if (scrollOffsetState.floatValue <= 0.5f) return
        if (animated) {
            animateScrollDelta(targetDelta = -scrollOffsetState.floatValue)
        } else {
            scrollableState.scroll(MutatePriority.Default) {
                isProgrammaticScroll = true
                try {
                    scrollBy(-scrollOffsetState.floatValue)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    suspend fun scrollToExpandItem(index: Int, animated: Boolean = true) {
        if (index !in currentKeys.indices) return
        val maxScroll = maxScrollState.floatValue
        if (maxScroll <= 0.5f) return

        val targetScroll = computeExpandItemTargetScrollPx(
            index = index,
            itemCount = currentKeys.size,
            itemTop = currentItemTops[index],
            itemHeight = currentItemHeights[index],
            viewportHeight = viewportHeightState.floatValue,
            currentScrollOffset = scrollOffsetState.floatValue,
            maxScroll = maxScroll,
            topInsetPx = currentTopInsetPx,
            bottomInsetPx = currentBottomInsetPx,
            topMarginPx = currentTopMarginPx,
            bottomMarginPx = currentBottomMarginPx,
            peekStepPx = currentPeekStepPx,
            activeMaxDepth = currentActiveMaxDepth,
        )
        val delta = targetScroll - scrollOffsetState.floatValue
        if (abs(delta) < 1f) return

        if (animated) {
            animateScrollDelta(targetDelta = delta)
        } else {
            scrollableState.scroll(MutatePriority.Default) {
                scrollBy(delta)
            }
        }
    }

    internal fun computeEditCenteringPlan(
        key: Any,
        targetTopInsetPx: Float,
        targetBottomInsetPx: Float
    ): EditCenteringPlan? {
        val index = keyIndexOf(key)
        if (index !in currentItemTops.indices || index !in currentItemHeights.indices) return null
        val viewportH = viewportHeightState.floatValue
        if (viewportH <= 1f) return null
        return computeEditCenteringPlanGeometry(
            itemTop = currentItemTops[index],
            itemHeight = currentItemHeights[index],
            viewportHeight = viewportH,
            totalLinearHeight = currentTotalLinearHeight,
            targetTopInsetPx = targetTopInsetPx,
            targetBottomInsetPx = targetBottomInsetPx,
            topMarginPx = currentTopMarginPx,
            bottomMarginPx = currentBottomMarginPx,
        )
    }

    internal fun getCurrentVisualTopY(key: Any): Float? {
        val idx = keyIndexOf(key)
        if (idx !in 0 until currentPlacedCount) return null
        if (!visibleFlagsBuffer[idx]) return null
        return placedTopYsBuffer[idx]
    }

    internal fun isPointInsideItemVisualBounds(
        key: Any,
        x: Float,
        y: Float,
        horizontalStartPx: Float,
        horizontalEndPx: Float
    ): Boolean {
        val idx = keyIndexOf(key)
        if (idx !in 0 until currentPlacedCount || idx !in currentItemHeights.indices) return false
        if (!visibleFlagsBuffer[idx]) return false
        val topY = placedTopYsBuffer[idx]
        val bottomY = topY + currentItemHeights[idx]
        return x in horizontalStartPx..horizontalEndPx && y in topY..bottomY
    }

    internal fun setScrollOffsetDirect(targetScrollPx: Float) {
        clearOverscrollImmediate()
        val maxScroll = maxScrollState.floatValue
        val clamped = targetScrollPx.coerceIn(0f, maxScroll)
        if (scrollOffsetState.floatValue != clamped) {
            scrollOffsetState.floatValue = clamped
        }
    }

    internal fun computeRestTopY(
        key: Any,
        targetTopInsetPx: Float,
        targetScrollPx: Float
    ): Float? {
        val index = keyIndexOf(key)
        if (index !in currentItemTops.indices) return null
        return targetTopInsetPx + currentItemTops[index] - targetScrollPx
    }

    internal fun clearEditFocusVisualState() {
        editFocusKey = null
        editFocusIsExiting = false
        editFocusExitDenom = 1f
        editTopInsetTargetState.floatValue = Float.NaN
        editFocusProgressState.floatValue = 0f
        editFocusStartTopYState.floatValue = Float.NaN
        editFocusDesiredTopYState.floatValue = Float.NaN
        editExitRestTopYState.floatValue = Float.NaN
        editExitHoldActiveState.value = false
        lastAppliedFocusShiftYPx = 0f
    }

    suspend fun animateScrollToOffset(
        targetScrollPx: Float,
        durationMs: Int = 240,
        animated: Boolean = true
    ) {
        val delta = targetScrollPx - scrollOffsetState.floatValue
        if (abs(delta) < 0.5f) return
        if (animated) {
            animateScrollDelta(
                targetDelta = delta,
                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
            )
        } else {
            scrollableState.scroll(MutatePriority.Default) {
                isProgrammaticScroll = true
                try {
                    clearOverscrollImmediate()
                    scrollBy(delta)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    fun triggerNeighborRipple(
        sourceKey: Any,
        intensity: Float = 1f,
        isReducedMotion: Boolean = false
    ) {
        reflowTracker.triggerNeighborRipple(
            sourceKey = sourceKey,
            anchorIndex = keyIndexOf(sourceKey),
            totalKeyCount = currentKeys.size,
            intensity = intensity,
            isReducedMotion = isReducedMotion
        )
    }

    internal fun getSlotState(key: Any): StackedCardSlotState = reflowTracker.getSlotState(key)

    internal fun peekReflowOffset(key: Any): Float = reflowTracker.peekReflowOffset(key)

    internal fun syncReflowOnMeasure(
        keys: List<Any>,
        naturalTops: FloatArray,
        isReducedMotion: Boolean
    ) {
        reflowTracker.syncReflowOnMeasure(
            keys = keys,
            naturalTops = naturalTops,
            draggedItemKey = draggedItemKey,
            isReducedMotion = isReducedMotion
        )
    }

    internal fun pruneRemovedKeys(activeKeySet: Set<Any>) = reflowTracker.pruneRemovedKeys(activeKeySet)

    internal fun hasActiveAnimations(): Boolean = reflowTracker.hasActiveAnimations()

    internal fun advanceReflowAnimations(frameNanos: Long) = reflowTracker.advanceReflowAnimations(frameNanos)
}

@Composable
fun rememberStackedCardListState(): StackedCardListState {
    return remember { StackedCardListState() }
}
