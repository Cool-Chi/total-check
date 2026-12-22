package com.example.totalcheck.ui.main.list

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.data.local.CheckItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import com.example.totalcheck.ui.main.FloatValueHolder

/**
 * 嚴守 ADR-005：單項進入原地編輯時之「單次目標鎖定＋臨界阻尼無過衝曲線」置中副作用。
 *
 * 1. Android 11+ 優先以 WindowInsets.imeAnimationTarget（110ms 逾時備援）單次鎖定鍵盤目標高度，
 *    不隨鍵盤微幅動畫二次重校。
 * 2. 退出編輯時直達資訊卡完全復原後之最終靜止座標並無縫移交自然佈局（嚴守 INV-01 封存錨點例外）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineEditCenteringEffect(
    checklistId: Long,
    editingItemId: Long?,
    isReducedMotion: Boolean,
    visibleItems: List<CheckItemEntity>,
    stackedListState: StackedCardListState,
    progressCardHeightState: MutableFloatState,
    preEditScrollOffsetHolder: FloatValueHolder,
    isTopInsetFrozenProvider: () -> Boolean,
    observedImeHeightPxProvider: () -> Float,
    topOverlayInsetPxProvider: () -> Float,
    baseBottomOverlayInsetPxProvider: () -> Float
) {
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeAnimationTargetInsets = WindowInsets.imeAnimationTarget
    val navBarInsets = WindowInsets.navigationBars
    val configuration = LocalConfiguration.current
    val isHardwareKeyboardAttached = configuration.keyboard != Configuration.KEYBOARD_NOKEYS &&
        configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    val isHardwareKeyboardAttachedState = rememberUpdatedState(isHardwareKeyboardAttached)
    val currentVisibleItems by rememberUpdatedState(visibleItems)
    val currentIsTopInsetFrozenProvider by rememberUpdatedState(isTopInsetFrozenProvider)
    val currentObservedImeHeightPxProvider by rememberUpdatedState(observedImeHeightPxProvider)
    val currentTopOverlayInsetPxProvider by rememberUpdatedState(topOverlayInsetPxProvider)
    val currentBaseBottomOverlayInsetPxProvider by rememberUpdatedState(baseBottomOverlayInsetPxProvider)

    val editFocusProgressAnim = remember(checklistId) { Animatable(0f) }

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
            val postExitBottomInset = currentBaseBottomOverlayInsetPxProvider()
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
                    val remainingTopDelta = abs(exitFinalTopInset - currentTopOverlayInsetPxProvider())
                    if (remainingTopDelta > 0.5f && !stackedListState.userScrolledManuallySinceReset) {
                        stackedListState.editExitHoldActiveState.value = true
                        val holdStartMs = SystemClock.uptimeMillis()
                        while (
                            stackedListState.editExitHoldActiveState.value &&
                            !stackedListState.userScrolledManuallySinceReset &&
                            SystemClock.uptimeMillis() - holdStartMs < 450L
                        ) {
                            if (abs(exitFinalTopInset - currentTopOverlayInsetPxProvider()) <= 0.5f) {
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
        if (currentVisibleItems.none { it.id == targetEditId }) return@LaunchedEffect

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
                        currentObservedImeHeightPxProvider().coerceAtLeast(with(density) { 260.dp.toPx() })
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
}

/**
 * 編輯模式下點擊空白處或淡化背景項目：立即消費避免誤觸，放開時自動儲存變更並平滑退出。
 */
internal fun Modifier.inlineEditOutsideTapCommit(
    checklistId: Long,
    density: Density,
    stackedListState: StackedCardListState,
    containerWidthPxProvider: () -> Float,
    editingItemIdState: State<Long?>,
    onCommitActiveInlineEditProvider: () -> Unit
): Modifier = pointerInput(checklistId) {
    val horizontalInsetPx = with(density) { 16.dp.toPx() }
    awaitEachGesture {
        val down = awaitFirstDown(
            requireUnconsumed = false,
            pass = PointerEventPass.Initial
        )
        val activeEditId = editingItemIdState.value ?: return@awaitEachGesture
        val widthPx = containerWidthPxProvider()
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
        if (!pointerCancelled && !movedTooFar && editingItemIdState.value == activeEditId) {
            onCommitActiveInlineEditProvider()
        }
    }
}
