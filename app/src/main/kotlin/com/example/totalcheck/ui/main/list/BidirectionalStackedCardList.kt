package com.example.totalcheck.ui.main.list

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

/**
 * UI-23 項目堆疊列表：自訂零重組 Layout 與 Placement 物理計算引擎（嚴守 ADR-006 1:1 高度推移）。
 * 於 Measure 階段一次建構 O(1) indexByKey 查詢表，消除 Placement 階段 O(N^2) indexOf 掃描。
 */
@Composable
fun <T> BidirectionalStackedCardList(
    items: List<T>,
    key: (T) -> Any,
    state: StackedCardListState = rememberStackedCardListState(),
    topInsetPxProvider: () -> Float = { 0f },
    bottomInsetPxProvider: () -> Float = { 0f },
    pinnedExpandedKeyProvider: () -> Any? = { null },
    scrollEnabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    verticalSpacing: Dp = 10.dp,
    peekStep: Dp = 8.dp,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int, item: T, slotState: StackedCardSlotState) -> Unit
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val tactileHaptics = rememberTactileHaptics()

    val currentItems by rememberUpdatedState(items)
    val currentKeySelector by rememberUpdatedState(key)
    val currentReducedMotion by rememberUpdatedState(isReducedMotion)

    LaunchedEffect(state) {
        state.reflowSignal.collect {
            while (state.hasActiveAnimations()) {
                withFrameNanos { frameNanos ->
                    state.advanceReflowAnimations(frameNanos)
                }
            }
        }
    }

    val topPaddingPx = with(density) { contentPadding.calculateTopPadding().toPx() }
    val bottomPaddingPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
    val startPaddingPx = with(density) { contentPadding.calculateStartPadding(layoutDirection).roundToPx() }
    val endPaddingPx = with(density) { contentPadding.calculateEndPadding(layoutDirection).roundToPx() }
    val gapPx = with(density) { verticalSpacing.toPx() }
    val peekStepPx = with(density) { peekStep.toPx() }
    val defaultCardHeightPx = with(density) { 62.dp.roundToPx() }
    val minExpandedHeightPx = with(density) { 78.dp.toPx() }
    val maxRipplePushPx = with(density) { 6.dp.toPx() }
    val maxOverscrollPx = with(density) { 72.dp.toPx() }
    state.maxOverscrollPx = maxOverscrollPx
    state.isReducedMotionEnabled = isReducedMotion

    LaunchedEffect(state, isReducedMotion) {
        if (isReducedMotion) {
            state.clearOverscrollImmediate()
        }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.scrollableState.isScrollInProgress }
            .collect { inProgress ->
                if (!inProgress && abs(state.visualOverscrollState.floatValue) > 0.5f) {
                    state.settleOverscrollIfIdle()
                }
            }
    }

    // 列表上下滑動沉厚震動回饋：每跨越一個項目步距觸發一次低頻沉厚震動（程式自動捲動不觸發）
    LaunchedEffect(state, density, tactileHaptics) {
        val fallbackStridePx = with(density) { 72.dp.toPx() }
        var lastStepIndex = Int.MIN_VALUE
        snapshotFlow { state.scrollOffsetState.floatValue }.collect { offsetPx ->
            val stridePx = state.currentAvgStridePx.takeIf { it > 1f } ?: fallbackStridePx
            val currentStepIndex = floor(offsetPx / stridePx).toInt()
            if (lastStepIndex == Int.MIN_VALUE) {
                lastStepIndex = currentStepIndex
                return@collect
            }
            if (!state.scrollableState.isScrollInProgress || state.isProgrammaticScroll) {
                lastStepIndex = currentStepIndex
                return@collect
            }
            if (currentStepIndex != lastStepIndex) {
                lastStepIndex = currentStepIndex
                tactileHaptics.performListScrollDetent()
            }
        }
    }

    // 列表頂部／底部邊界過捲動沉厚回饋：手指拉出達門檻時觸發單次回彈震動，縮回安全帶後解鎖
    LaunchedEffect(state, density, tactileHaptics) {
        val triggerPx = with(density) { 14.dp.toPx() }
        val resetPx = with(density) { 4.dp.toPx() }
        var boundaryArmed = false
        snapshotFlow { state.visualOverscrollState.floatValue }.collect { visualOverscroll ->
            val absVal = abs(visualOverscroll)
            if (absVal <= resetPx) {
                boundaryArmed = false
            } else if (!boundaryArmed && absVal >= triggerPx && !state.isProgrammaticScroll && !state.isFlinging) {
                boundaryArmed = true
                tactileHaptics.performListBoundaryThud()
            }
        }
    }

    val baseFlingBehavior = ScrollableDefaults.flingBehavior()
    val overscrollFlingBehavior = remember(state, baseFlingBehavior, tactileHaptics) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                if (state.isReducedMotionEnabled) {
                    state.clearOverscrollImmediate()
                    return with(baseFlingBehavior) { performFling(initialVelocity) }
                }

                val startVisual = state.visualOverscrollState.floatValue
                if (abs(startVisual) > 0.5f) {
                    val isFlingingBackIntoList =
                        (startVisual > 0f && initialVelocity > 0f) ||
                            (startVisual < 0f && initialVelocity < 0f)
                    if (!isFlingingBackIntoList) {
                        val slope = state.currentOverscrollDerivative()
                        val visualVel = (-initialVelocity * slope).coerceIn(-1400f, 1400f)
                        state.runOverscrollSpringToZero(initialVelocityPxPerSec = visualVel)
                        return 0f
                    }
                }

                state.isFlinging = true
                val remainingVelocity = try {
                    with(baseFlingBehavior) { performFling(initialVelocity) }
                } finally {
                    state.isFlinging = false
                }

                val postFlingVisual = state.visualOverscrollState.floatValue
                if (abs(postFlingVisual) > 0.5f) {
                    state.runOverscrollSpringToZero(initialVelocityPxPerSec = 0f)
                    return 0f
                }

                val atTopBoundary =
                    state.scrollOffsetState.floatValue <= 0.5f && remainingVelocity < -80f
                val atBottomBoundary =
                    state.scrollOffsetState.floatValue >= state.maxScrollState.floatValue - 0.5f &&
                        remainingVelocity > 80f
                if (atTopBoundary || atBottomBoundary) {
                    tactileHaptics.performListBoundaryThud()
                    val maxImpactVel = state.maxOverscrollPx * 22f
                    val impactVisualVel = (-remainingVelocity * OVERSCROLL_FLING_IMPACT_FACTOR)
                        .coerceIn(-maxImpactVel, maxImpactVel)
                    state.runOverscrollSpringToZero(initialVelocityPxPerSec = impactVisualVel)
                    return 0f
                }

                return remainingVelocity
            }
        }
    }

    Box(
        modifier = modifier
            .testTag("checklist_items_list")
            .clipToBounds()
            .semantics {
                verticalScrollAxisRange = ScrollAxisRange(
                    value = { state.scrollOffsetState.floatValue },
                    maxValue = { state.maxScrollState.floatValue.coerceAtLeast(1f) }
                )
                if (scrollEnabled) {
                    scrollBy { _, y ->
                        scope.launch {
                            state.scrollableState.scroll(MutatePriority.Default) {
                                scrollBy(y)
                            }
                        }
                        true
                    }
                }
            }
            .onKeyEvent { event ->
                if (scrollEnabled && event.type == KeyEventType.KeyDown) {
                    val h = state.viewportHeightState.floatValue
                    when (event.key) {
                        Key.PageDown -> {
                            if (state.canScrollForward && h > 0f) {
                                scope.launch { state.animateScrollDelta(h * 0.75f) }
                                true
                            } else false
                        }
                        Key.PageUp -> {
                            if (state.canScrollBackward && h > 0f) {
                                scope.launch { state.animateScrollDelta(-h * 0.75f) }
                                true
                            } else false
                        }
                        Key.DirectionDown -> {
                            if (state.canScrollForward) {
                                scope.launch { state.animateScrollDelta(defaultCardHeightPx + gapPx) }
                                true
                            } else false
                        }
                        Key.DirectionUp -> {
                            if (state.canScrollBackward) {
                                scope.launch { state.animateScrollDelta(-(defaultCardHeightPx + gapPx)) }
                                true
                            } else false
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .scrollable(
                state = state.scrollableState,
                orientation = Orientation.Vertical,
                enabled = scrollEnabled,
                reverseDirection = true,
                flingBehavior = overscrollFlingBehavior
            )
    ) {
        // 直接預組裝 Layout：徹底移除 SubcomposeLayout 在滑動與拖曳期間的子組合開銷
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                items.forEachIndexed { index, item ->
                    val itemKey = key(item)
                    key(itemKey) {
                        val slotState = remember(itemKey) { state.getSlotState(itemKey) }
                        itemContent(index, item, slotState)
                    }
                }
            }
        ) { measurables, constraints ->
            val itemsList = currentItems
            val keySelector = currentKeySelector
            val reducedMotion = currentReducedMotion

            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val viewportH = height.toFloat()
            if (state.viewportHeightState.floatValue != viewportH) {
                state.viewportHeightState.floatValue = viewportH
            }

            val count = minOf(measurables.size, itemsList.size)
            if (count == 0 || width <= 0 || height <= 0) {
                state.clearWhenEmpty()
                return@Layout layout(width, height) {}
            }

            state.ensureBufferCapacity(count)
            val placeables = state.placeablesBuffer
            val keys = ArrayList<Any>(count)
            val indexByKey = state.indexByKey
            indexByKey.clear()

            val itemWidth = (width - startPaddingPx - endPaddingPx).coerceAtLeast(1)
            val itemConstraints = Constraints(
                minWidth = itemWidth,
                maxWidth = itemWidth,
                minHeight = 0,
                maxHeight = constraints.maxHeight
            )

            val finalTops = FloatArray(count)
            val finalHeights = FloatArray(count)
            var cursorY = topPaddingPx

            for (i in 0 until count) {
                val k = keySelector(itemsList[i])
                keys.add(k)
                indexByKey[k] = i
                val p = measurables[i].measure(itemConstraints)
                placeables[i] = p
                val h = p.height.toFloat()
                finalTops[i] = cursorY
                finalHeights[i] = h
                cursorY += h + gapPx
            }
            state.pruneRemovedKeys(indexByKey.keys)

            val totalLinearHeight = cursorY - gapPx + bottomPaddingPx
            state.syncReflowOnMeasure(
                keys = keys,
                naturalTops = finalTops,
                isReducedMotion = reducedMotion
            )

            state.currentItemTops = finalTops
            state.currentItemHeights = finalHeights
            state.currentKeys = keys
            state.currentTotalLinearHeight = totalLinearHeight
            state.currentTopMarginPx = topPaddingPx
            state.currentBottomMarginPx = bottomPaddingPx
            state.currentPeekStepPx = peekStepPx
            state.currentGapPx = gapPx

            val contentSpan = (totalLinearHeight - topPaddingPx - bottomPaddingPx + gapPx).coerceAtLeast(1f)
            val avgStride = (contentSpan / count).coerceAtLeast(1f)
            state.currentAvgStridePx = avgStride
            val effectiveStride = (avgStride - peekStepPx).coerceAtLeast(1f)

            layout(width, height) {
                // 【Placement 與圖層階段】：零配置陣列計算堆疊座標，捲動與鍵盤升降期間 0 重組、0 重測
                @Suppress("UNUSED_VARIABLE")
                val frameTick = state.animFrameNanos.longValue

                val topInsetPx = topInsetPxProvider().coerceIn(0f, viewportH * 0.7f)
                val bottomInsetPx = bottomInsetPxProvider().coerceIn(0f, viewportH * 0.85f)
                val pinnedKey = pinnedExpandedKeyProvider()

                state.currentTopInsetPx = topInsetPx
                state.currentBottomInsetPx = bottomInsetPx

                val focusProgressRaw = state.editFocusProgressState.floatValue
                val focusProgressClamped = focusProgressRaw.coerceIn(0f, 1f)
                val isExitHoldActive = state.editFocusIsExiting && state.editExitHoldActiveState.value
                val isFocusEffectActive = abs(focusProgressRaw) > 0.0005f ||
                    focusProgressClamped > 0.0005f ||
                    isExitHoldActive

                val lockedTopForMaxScroll = state.editTopInsetTargetState.floatValue
                val effectiveTopForMaxScroll = if (isFocusEffectActive && !lockedTopForMaxScroll.isNaN()) {
                    lockedTopForMaxScroll
                } else {
                    topInsetPx
                }
                val effectiveBottomForMaxScroll = maxOf(
                    bottomInsetPx,
                    state.editBottomInsetFloorState.floatValue
                )
                val usableHeight = (viewportH - effectiveTopForMaxScroll - effectiveBottomForMaxScroll)
                    .coerceAtLeast(1f)
                val maxScroll = (totalLinearHeight - usableHeight).coerceAtLeast(0f)
                if (abs(state.maxScrollState.floatValue - maxScroll) > 0.05f ||
                    (maxScroll == 0f && state.maxScrollState.floatValue != 0f)
                ) {
                    state.maxScrollState.floatValue = maxScroll
                }

                val effectiveTopBound = topInsetPx + topPaddingPx
                // 底部堆疊邊界採用即時 bottomInsetPx，避免編輯首幀預配 editBottomInsetFloor 時底部背景卡片瞬壓跳動
                val effectiveBottomBound = (viewportH - bottomInsetPx - bottomPaddingPx)
                    .coerceAtLeast(effectiveTopBound + 1f)
                val availableInnerH = (effectiveBottomBound - effectiveTopBound).coerceAtLeast(0f)

                val maxAllowedHeadroom = ((availableInnerH - minExpandedHeightPx) / 2f).coerceAtLeast(0f)
                val effectiveMaxStackPx = (peekStepPx * MAX_STACK_DEPTH).coerceAtMost(maxAllowedHeadroom)
                val activeMaxDepth = (effectiveMaxStackPx / peekStepPx.coerceAtLeast(1f)).coerceAtLeast(0f)
                state.currentActiveMaxDepth = activeMaxDepth

                val needsExitAnchorCheck = pinnedKey == null &&
                    (state.lastPinnedKey != null || state.hasActiveExitAnchor())
                val nowNanos = if (needsExitAnchorCheck) System.nanoTime() else 0L
                if (pinnedKey == null && state.lastPinnedKey != null) {
                    if (state.consumePendingRemovalAnchorHandoff()) {
                        state.beginExitAnchorLock(
                            key = state.lastPinnedKey!!,
                            visualTopY = state.lastPinnedVisualTopY,
                            nowNanos = nowNanos
                        )
                    }
                    state.lastPinnedKey = null
                }

                if (pinnedKey == null && state.hasActiveExitAnchor()) {
                    val activeAnchorKey = state.activeExitAnchorKey(nowNanos)
                    if (activeAnchorKey != null) {
                        val anchorIdx = state.keyIndexOf(activeAnchorKey)
                        if (anchorIdx in 0 until count) {
                            val anchorH = finalHeights[anchorIdx]
                            val topStackReserve = if (maxScroll > 0.5f && activeMaxDepth > 0f) {
                                peekStepPx * minOf(anchorIdx.toFloat(), activeMaxDepth)
                            } else {
                                0f
                            }
                            val bottomStackReserve = if (maxScroll > 0.5f && activeMaxDepth > 0f) {
                                peekStepPx * minOf((count - 1 - anchorIdx).toFloat(), activeMaxDepth)
                            } else {
                                0f
                            }
                            val safeMinY = effectiveTopBound + topStackReserve
                            val safeMaxY = (effectiveBottomBound - anchorH - bottomStackReserve)
                                .coerceAtLeast(safeMinY)
                            val desiredY = state.exitAnchorVisualTopY.coerceIn(safeMinY, safeMaxY)
                            val idealScroll = (topInsetPx + finalTops[anchorIdx] - desiredY)
                                .coerceIn(0f, maxScroll)
                            if (abs(idealScroll - state.scrollOffsetState.floatValue) > 0.25f) {
                                state.scrollOffsetState.floatValue = idealScroll
                            }
                            if (reducedMotion) {
                                state.clearExitAnchorLock()
                            }
                        } else {
                            state.clearExitAnchorLock()
                        }
                    }
                }

                val clampedScroll = state.scrollOffsetState.floatValue.coerceIn(0f, maxScroll)
                if (clampedScroll != state.scrollOffsetState.floatValue) {
                    state.scrollOffsetState.floatValue = clampedScroll
                }
                val visualOverscrollPx = if (reducedMotion || pinnedKey != null || state.draggedItemKey != null) {
                    0f
                } else {
                    state.visualOverscrollState.floatValue
                }

                val topHeadroomPx = if (maxScroll > 0.5f && activeMaxDepth > 0f) {
                    peekStepPx * (clampedScroll / effectiveStride).coerceIn(0f, activeMaxDepth)
                } else {
                    0f
                }
                val topPinY = effectiveTopBound + topHeadroomPx

                val remainingBottomScroll = (maxScroll - clampedScroll).coerceAtLeast(0f)
                val bottomHeadroomPx = if (maxScroll > 0.5f && activeMaxDepth > 0f) {
                    peekStepPx * (remainingBottomScroll / effectiveStride).coerceIn(0f, activeMaxDepth)
                } else {
                    0f
                }
                val bottomPinBottomY = effectiveBottomBound - bottomHeadroomPx

                val placedTopYs = state.placedTopYsBuffer
                val scales = state.scalesBuffer
                val alphas = state.alphasBuffer
                val zIndices = state.zIndicesBuffer
                val originYs = state.originYsBuffer
                val depths = state.depthsBuffer
                val visibleFlags = state.visibleFlagsBuffer
                val isTopFlags = state.isTopStackBuffer
                val isBottomFlags = state.isBottomStackBuffer

                val focusKey = state.editFocusKey
                val focusBgScale = if (isFocusEffectActive) lerp(1f, 0.92f, focusProgressClamped) else 1f
                val focusBgAlpha = if (isFocusEffectActive) lerp(1f, 0.25f, focusProgressClamped) else 1f

                var activeFocusShiftY = 0f
                if (isFocusEffectActive) {
                    val desiredTopY = state.editFocusDesiredTopYState.floatValue
                    if (focusKey != null && !desiredTopY.isNaN()) {
                        val focusIdx = state.keyIndexOf(focusKey)
                        if (focusIdx in 0 until count) {
                            val naturalFocusTopY = topInsetPx +
                                (finalTops[focusIdx] + state.peekReflowOffset(focusKey)) -
                                clampedScroll
                            if (!state.editFocusIsExiting) {
                                val startTopY = state.editFocusStartTopYState.floatValue
                                    .takeUnless { it.isNaN() }
                                    ?: naturalFocusTopY
                                val idealFocusTopY = startTopY + (desiredTopY - startTopY) * focusProgressRaw
                                activeFocusShiftY = idealFocusTopY - naturalFocusTopY
                            } else {
                                val exitRatio = if (isExitHoldActive) {
                                    0f
                                } else {
                                    (focusProgressClamped / state.editFocusExitDenom.coerceAtLeast(0.001f))
                                        .coerceIn(0f, 1f)
                                }
                                val restTopY = state.editExitRestTopYState.floatValue
                                activeFocusShiftY = if (!restTopY.isNaN()) {
                                    val idealExitTopY = restTopY + (desiredTopY - restTopY) * exitRatio
                                    idealExitTopY - naturalFocusTopY
                                } else {
                                    (desiredTopY - naturalFocusTopY) * exitRatio
                                }
                            }
                            state.lastAppliedFocusShiftYPx = activeFocusShiftY
                        } else {
                            // 編輯項目於封存／刪除流程中自列表移除：維持上次位移量隨退場進度平滑歸零
                            val exitRatio = (focusProgressClamped / state.editFocusExitDenom.coerceAtLeast(0.001f))
                                .coerceIn(0f, 1f)
                            activeFocusShiftY = state.lastAppliedFocusShiftYPx * exitRatio
                        }
                    } else {
                        activeFocusShiftY = 0f
                    }
                } else {
                    state.lastAppliedFocusShiftYPx = 0f
                }

                for (i in 0 until count) {
                    val k = keys[i]
                    val h = finalHeights[i]
                    val reflowOffsetPx = state.peekReflowOffset(k)
                    val rawTop = topInsetPx + (finalTops[i] + reflowOffsetPx) - clampedScroll
                    val rawBottom = rawTop + h
                    val isFocusCard = isFocusEffectActive && focusKey != null && k == focusKey
                    val isPinnedExpanded = (pinnedKey != null && k == pinnedKey) || isFocusCard

                    if (isPinnedExpanded) {
                        val placedTopY = if (isFocusCard) {
                            rawTop + activeFocusShiftY
                        } else {
                            val minY = effectiveTopBound
                            val maxY = (effectiveBottomBound - h).coerceAtLeast(minY)
                            rawTop.coerceIn(minY, maxY)
                        }
                        val slotDepthState = state.getSlotState(k).depthState
                        if (slotDepthState.floatValue != 0f) {
                            slotDepthState.floatValue = 0f
                        }
                        if (pinnedKey != null && k == pinnedKey) {
                            state.recordPinnedFrame(k, placedTopY)
                        }

                        placedTopYs[i] = placedTopY
                        scales[i] = 1f
                        alphas[i] = 1f
                        zIndices[i] = 20f
                        originYs[i] = 0.5f
                        depths[i] = 0f
                        visibleFlags[i] = true
                        isTopFlags[i] = false
                        isBottomFlags[i] = false
                        continue
                    }

                    val stride = (h + gapPx).coerceAtLeast(1f)
                    val rawTopDepth = if (maxScroll > 0.5f && activeMaxDepth > 0f && rawTop < topPinY) {
                        (topPinY - rawTop) / stride
                    } else {
                        0f
                    }
                    val rawBottomDepth = if (maxScroll > 0.5f && activeMaxDepth > 0f && rawBottom > bottomPinBottomY) {
                        (rawBottom - bottomPinBottomY) / stride
                    } else {
                        0f
                    }

                    val isTopStack = rawTopDepth > 0f && rawTopDepth >= rawBottomDepth
                    val isBottomStack = !isTopStack && rawBottomDepth > 0f
                    val depth = if (isTopStack) rawTopDepth else if (isBottomStack) rawBottomDepth else 0f

                    val clampedSlotDepth = depth.coerceIn(0f, FADE_OUT_DEPTH + 0.15f)
                    val slotDepthState = state.getSlotState(k).depthState
                    val prevSlotDepth = slotDepthState.floatValue
                    if ((clampedSlotDepth == 0f && prevSlotDepth != 0f) ||
                        abs(prevSlotDepth - clampedSlotDepth) > 0.004f
                    ) {
                        slotDepthState.floatValue = clampedSlotDepth
                    }

                    if (depth > FADE_OUT_DEPTH + 0.1f) {
                        visibleFlags[i] = false
                        continue
                    }

                    val clampedScaleDepth = depth.coerceIn(0f, FADE_OUT_DEPTH)
                    val baseScale = if (reducedMotion) {
                        (1f - (SCALE_STEP_PER_LAYER * 0.5f) * clampedScaleDepth.coerceAtMost(MAX_STACK_DEPTH))
                    } else {
                        (1f - SCALE_STEP_PER_LAYER * clampedScaleDepth).coerceAtLeast(0.75f)
                    }

                    val baseAlpha = if (depth <= MAX_STACK_DEPTH) {
                        1f
                    } else {
                        (1f - (depth - MAX_STACK_DEPTH)).coerceIn(0f, 1f)
                    }

                    val basePlacedTopY: Float
                    val originY: Float

                    if (isTopStack) {
                        val stackVisualDepth = depth.coerceAtMost(activeMaxDepth)
                        val extraFade = (depth - activeMaxDepth).coerceAtLeast(0f)
                        val tuckInPx = extraFade * (peekStepPx * 0.5f)
                        basePlacedTopY = topPinY - peekStepPx * stackVisualDepth + tuckInPx
                        originY = 0f
                    } else if (isBottomStack) {
                        val stackVisualDepth = depth.coerceAtMost(activeMaxDepth)
                        val extraFade = (depth - activeMaxDepth).coerceAtLeast(0f)
                        val tuckInPx = extraFade * (peekStepPx * 0.5f)
                        val placedBottomY = bottomPinBottomY + peekStepPx * stackVisualDepth - tuckInPx
                        basePlacedTopY = placedBottomY - h
                        originY = 1f
                    } else {
                        basePlacedTopY = rawTop
                        originY = 0.5f
                    }

                    val itemOverscrollOffsetPx = if (abs(visualOverscrollPx) <= 0.05f) {
                        0f
                    } else if (visualOverscrollPx > 0f) {
                        val t = (i.toFloat() / OVERSCROLL_ACCORDION_SPAN_ITEMS).coerceIn(0f, 1f)
                        val oneMinusT = 1f - t
                        val easeOut = 1f - oneMinusT * oneMinusT
                        visualOverscrollPx * (
                            OVERSCROLL_BASE_TRANSLATION_RATIO +
                                OVERSCROLL_ACCORDION_STRETCH_RATIO * easeOut
                            )
                    } else {
                        val distFromBottom = (count - 1 - i).coerceAtLeast(0)
                        val t = (distFromBottom.toFloat() / OVERSCROLL_ACCORDION_SPAN_ITEMS).coerceIn(0f, 1f)
                        val oneMinusT = 1f - t
                        val easeOut = 1f - oneMinusT * oneMinusT
                        visualOverscrollPx * (
                            OVERSCROLL_BASE_TRANSLATION_RATIO +
                                OVERSCROLL_ACCORDION_STRETCH_RATIO * easeOut
                            )
                    }

                    val placedTopY = basePlacedTopY + itemOverscrollOffsetPx + activeFocusShiftY

                    val zIndex = when {
                        k == state.draggedItemKey -> 0f
                        depth <= 0f -> 10f
                        else -> (10f - depth).coerceAtLeast(0f)
                    }

                    placedTopYs[i] = placedTopY
                    scales[i] = baseScale * focusBgScale
                    alphas[i] = baseAlpha * focusBgAlpha
                    zIndices[i] = zIndex
                    originYs[i] = originY
                    depths[i] = depth
                    visibleFlags[i] = true
                    isTopFlags[i] = isTopStack
                    isBottomFlags[i] = isBottomStack
                }

                state.currentPlacedCount = count

                val rippleWaves = state.activeRippleWaves
                val waveCount = minOf(rippleWaves.size, state.rippleSourceIndicesBuffer.size)
                val hasActiveRipple = !reducedMotion && waveCount > 0
                val rippleFrameNanos = state.currentRippleFrameNanos
                val piF = PI.toFloat()
                val rippleSourceIndices = state.rippleSourceIndicesBuffer
                if (hasActiveRipple) {
                    for (w in 0 until waveCount) {
                        rippleSourceIndices[w] = state.keyIndexOf(rippleWaves[w].sourceKey)
                    }
                }

                for (i in 0 until count) {
                    if (!visibleFlags[i]) continue
                    val placeable = placeables[i] ?: continue
                    var rippleOffsetY = 0f
                    var rippleScaleAdd = 0f
                    if (hasActiveRipple) {
                        val itemDepth = depths[i]
                        val stackVisibility = (1f - (itemDepth / 2.5f)).coerceIn(0f, 1f)
                        if (stackVisibility > 0.01f) {
                            for (w in 0 until waveCount) {
                                val wave = rippleWaves[w]
                                val waveStart = wave.startNanos
                                if (waveStart == 0L) continue
                                val elapsedNanos = (rippleFrameNanos - waveStart).coerceAtLeast(0L)
                                val currentSourceIdx = rippleSourceIndices[w]
                                val distance: Int
                                val direction: Float
                                if (currentSourceIdx >= 0) {
                                    val diff = i - currentSourceIdx
                                    if (diff == 0) {
                                        distance = 0
                                        direction = 0f
                                    } else {
                                        distance = abs(diff)
                                        direction = if (diff < 0) -1f else 1f
                                    }
                                } else {
                                    val virtualSourceIdx = (wave.anchorIndex - 0.5f)
                                        .coerceIn(-0.5f, (count - 0.5f))
                                    val diff = i.toFloat() - virtualSourceIdx
                                    distance = ceil(abs(diff)).roundToInt().coerceAtLeast(1)
                                    direction = if (diff < 0f) -1f else 1f
                                }
                                if (distance > RIPPLE_MAX_EFFECTIVE_DISTANCE) continue
                                val localElapsedNanos = elapsedNanos - distance * RIPPLE_LAYER_DELAY_NANOS
                                if (localElapsedNanos in 1L until wave.durationNanos) {
                                    val u = (localElapsedNanos.toFloat() / wave.durationNanos.toFloat())
                                        .coerceIn(0f, 1f)
                                    val scaleEnv = (sin(u * piF) * (1f - u) * 1.74f).coerceIn(0f, 1f)
                                    if (distance == 0) {
                                        rippleScaleAdd += 0.012f * wave.intensity * stackVisibility * scaleEnv
                                    } else {
                                        val attenuation = exp(-RIPPLE_ATTENUATION_RATE * (distance - 1))
                                        if (attenuation >= RIPPLE_MIN_ATTENUATION) {
                                            val oneMinusU = 1f - u
                                            val pushWave = sin(u * piF * 1.45f) * oneMinusU * oneMinusU * 2.01f
                                            val weight = wave.intensity * attenuation * stackVisibility
                                            rippleOffsetY += direction * maxRipplePushPx * weight * pushWave
                                            rippleScaleAdd += 0.014f * weight * scaleEnv
                                        }
                                    }
                                }
                            }
                            rippleOffsetY = rippleOffsetY.coerceIn(
                                -maxRipplePushPx * 1.35f,
                                maxRipplePushPx * 1.35f
                            )
                            rippleScaleAdd = rippleScaleAdd.coerceIn(0f, 0.028f)
                        }
                    }

                    val topY = (placedTopYs[i] + rippleOffsetY).roundToInt()
                    val sc = scales[i] * (1f + rippleScaleAdd)
                    val al = alphas[i]
                    val z = zIndices[i]
                    val oy = originYs[i]
                    placeable.placeRelativeWithLayer(
                        x = startPaddingPx,
                        y = topY,
                        zIndex = z
                    ) {
                        scaleX = sc
                        scaleY = sc
                        alpha = al
                        transformOrigin = TransformOrigin(0.5f, oy)
                    }
                }
            }
        }
    }
}
