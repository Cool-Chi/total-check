package com.example.totalcheck.ui.main.list

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt
import com.example.totalcheck.ui.main.tactile.TactileHaptics

/**
 * UI-33 項目長按刪除環狀態機與外框進度繪製輔助。
 *
 * - 使用非 Snapshot `BooleanArray(1)` 追蹤子按鈕按壓狀態，消除點擊動作鈕時對父卡片之無效重組。
 * - 按住 120ms 後啟動順時針外框填滿與 8 階漸進觸覺回饋，整合 4 秒連刪動態時長；中途放開或移出於 300ms 內線性退回。
 */
internal class HoldToDeleteGestureState {
    private val childButtonPressedFlag = BooleanArray(1)

    var isChildButtonPressed: Boolean
        get() = childButtonPressedFlag[0]
        set(value) {
            childButtonPressedFlag[0] = value
        }

    var isPressed by mutableStateOf(false)
    var isDeleting by mutableStateOf(false)

    val holdRingProgress = Animatable(0f)
    val deleteExitProgress = Animatable(0f)

    private var holdAnimJob: Job? = null

    private val perimeterPath = Path()
    private val progressSegmentPath = Path()
    private val pathMeasure = PathMeasure()
    private var cachedRingSize: Size = Size.Zero

    fun dispose() {
        holdAnimJob?.cancel()
        holdAnimJob = null
    }

    fun triggerHoldDelete(
        scope: CoroutineScope,
        isReducedMotion: Boolean,
        tactileHaptics: TactileHaptics,
        onDelete: () -> Unit
    ) {
        if (isDeleting) return
        isDeleting = true
        isPressed = false
        tactileHaptics.performHoldChargeComplete()
        if (isReducedMotion) {
            onDelete()
        } else {
            scope.launch {
                deleteExitProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 160, easing = LinearEasing)
                )
                onDelete()
            }
        }
    }

    fun startRewindRing(scope: CoroutineScope) {
        holdAnimJob?.cancel()
        holdAnimJob = scope.launch {
            val current = holdRingProgress.value
            if (current > 0f) {
                val rewindDuration = (300f * current).roundToInt().coerceIn(80, 300)
                holdRingProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = rewindDuration, easing = LinearEasing)
                )
            }
        }
    }

    fun cancelHoldAndRewind(scope: CoroutineScope) {
        if (isPressed || holdRingProgress.value > 0.001f || holdAnimJob?.isActive == true) {
            isPressed = false
            startRewindRing(scope)
        }
    }

    internal fun replaceHoldJob(job: Job) {
        holdAnimJob?.cancel()
        holdAnimJob = job
    }

    fun drawHoldDeleteRing(
        drawScope: DrawScope,
        ringProgress: Float,
        cornerRadiusPx: Float,
        ringStrokePx: Float,
        ringFillColor: Color
    ) {
        val size = drawScope.size
        if (ringProgress <= 0.001f || size.width <= 0f || size.height <= 0f) return
        if (cachedRingSize != size) {
            cachedRingSize = size
            buildClockwisePerimeterPath(
                width = size.width,
                height = size.height,
                cornerRadius = cornerRadiusPx,
                strokeWidth = ringStrokePx,
                outPath = perimeterPath
            )
            pathMeasure.setPath(perimeterPath, false)
        }
        val totalLen = pathMeasure.length
        if (totalLen > 0f) {
            progressSegmentPath.reset()
            pathMeasure.getSegment(
                startDistance = 0f,
                stopDistance = totalLen * ringProgress,
                destination = progressSegmentPath,
                startWithMoveTo = true
            )
            drawScope.drawPath(
                path = progressSegmentPath,
                color = ringFillColor,
                style = Stroke(
                    width = ringStrokePx,
                    cap = StrokeCap.Round
                )
            )
        }
    }
}

@Composable
internal fun rememberHoldToDeleteGestureState(itemId: Long): HoldToDeleteGestureState {
    val state = remember(itemId) { HoldToDeleteGestureState() }
    DisposableEffect(itemId) {
        onDispose { state.dispose() }
    }
    return state
}

internal fun Modifier.holdToDeleteCardGesture(
    itemId: Long,
    state: HoldToDeleteGestureState,
    scope: CoroutineScope,
    tactileHaptics: TactileHaptics,
    isEditing: Boolean,
    isDimmedByOtherEdit: Boolean,
    isReducedMotion: Boolean,
    isEditingProvider: () -> Boolean,
    itemCheckedProvider: () -> Boolean,
    visualCheckedProvider: () -> Boolean,
    isCompressedProvider: () -> Boolean,
    onCompressedClickProvider: () -> (() -> Unit)?,
    holdDeleteFillDurationMsProvider: () -> Int,
    onToggleOptimistic: () -> Unit,
    onDelete: () -> Unit
): Modifier = pointerInput(itemId, isEditing, state.isDeleting, isDimmedByOtherEdit, isReducedMotion) {
    if (isEditing || state.isDeleting || isDimmedByOtherEdit) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true)
        if (state.isChildButtonPressed) return@awaitEachGesture
        if (isCompressedProvider()) {
            val touchSlop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed) break
                if (!change.pressed) {
                    val movedDist = hypot(
                        change.position.x - down.position.x,
                        change.position.y - down.position.y
                    )
                    if (movedDist <= touchSlop) {
                        onCompressedClickProvider()?.invoke()
                    }
                    break
                }
            }
            return@awaitEachGesture
        }
        val downItemChecked = itemCheckedProvider()
        val downVisualChecked = visualCheckedProvider()
        state.isPressed = true
        var holdEngaged = false
        var cancelledOrLeft = false
        val touchSlop = viewConfiguration.touchSlop

        val currentHoldJob = scope.launch {
            delay(120L)
            if (
                cancelledOrLeft ||
                state.isDeleting ||
                isEditingProvider() ||
                state.isChildButtonPressed ||
                itemCheckedProvider() != downItemChecked ||
                visualCheckedProvider() != downVisualChecked
            ) {
                return@launch
            }
            holdEngaged = true
            val startVal = state.holdRingProgress.value.coerceIn(0f, 1f)
            val baseFillMs = holdDeleteFillDurationMsProvider().coerceIn(450, 1200)
            val fillDurationMs = ((1f - startVal) * baseFillMs.toFloat())
                .roundToInt()
                .coerceAtLeast(1)
            if (isReducedMotion) {
                tactileHaptics.performHoldChargePulse(0.45f)
                state.holdRingProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = fillDurationMs, easing = LinearEasing)
                )
            } else {
                coroutineScope {
                    val pulseJob = launch {
                        while (isActive && !cancelledOrLeft && !state.isDeleting) {
                            val p = state.holdRingProgress.value.coerceIn(0f, 1f)
                            tactileHaptics.performHoldChargePulse(p)
                            val intervalMs = lerp(78f, 36f, p).toLong().coerceAtLeast(32L)
                            delay(intervalMs)
                        }
                    }
                    state.holdRingProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = fillDurationMs, easing = LinearEasing)
                    )
                    pulseJob.cancel()
                }
            }
            if (
                !cancelledOrLeft &&
                !state.isDeleting &&
                !isEditingProvider() &&
                !state.isChildButtonPressed &&
                itemCheckedProvider() == downItemChecked &&
                visualCheckedProvider() == downVisualChecked &&
                state.holdRingProgress.value >= 0.999f
            ) {
                state.triggerHoldDelete(
                    scope = scope,
                    isReducedMotion = isReducedMotion,
                    tactileHaptics = tactileHaptics,
                    onDelete = onDelete
                )
            }
        }
        state.replaceHoldJob(currentHoldJob)

        while (true) {
            val event = awaitPointerEvent(pass = PointerEventPass.Final)
            val change = event.changes.firstOrNull { it.id == down.id }
            if (
                change == null ||
                change.isConsumed ||
                isEditingProvider() ||
                state.isChildButtonPressed ||
                itemCheckedProvider() != downItemChecked ||
                visualCheckedProvider() != downVisualChecked
            ) {
                cancelledOrLeft = true
                state.isPressed = false
                state.startRewindRing(scope)
                break
            }

            val pos = change.position
            val isInsideBounds = pos.x in 0f..size.width.toFloat() &&
                pos.y in 0f..size.height.toFloat()

            if (!isInsideBounds) {
                cancelledOrLeft = true
                state.isPressed = false
                state.startRewindRing(scope)
                break
            }

            if (!change.pressed) {
                state.isPressed = false
                if (holdEngaged) {
                    if (!state.isDeleting) {
                        cancelledOrLeft = true
                        state.startRewindRing(scope)
                    }
                } else {
                    currentHoldJob.cancel()
                    val movedDist = hypot(pos.x - down.position.x, pos.y - down.position.y)
                    if (movedDist <= touchSlop) {
                        onToggleOptimistic()
                    }
                }
                break
            }
        }
    }
}
