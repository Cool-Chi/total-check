package com.example.totalcheck.ui.main.list

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import kotlin.math.abs

internal const val MAX_STACK_DEPTH = 3f
internal const val FADE_OUT_DEPTH = 4f
internal const val SCALE_STEP_PER_LAYER = 0.04f
const val COMPRESSED_STACK_INTERACTION_THRESHOLD = 0.35f

internal const val OVERSCROLL_INITIAL_SLOPE = 0.55f
internal const val OVERSCROLL_BASE_TRANSLATION_RATIO = 0.76f
internal const val OVERSCROLL_ACCORDION_STRETCH_RATIO = 0.24f
internal const val OVERSCROLL_ACCORDION_SPAN_ITEMS = 5f
internal const val OVERSCROLL_FLING_IMPACT_FACTOR = 0.55f

internal const val RIPPLE_LAYER_DELAY_NANOS = 35_000_000L
internal const val RIPPLE_TOGGLE_DURATION_NANOS = 320_000_000L
internal const val RIPPLE_MAX_EFFECTIVE_DISTANCE = 9
internal const val RIPPLE_ATTENUATION_RATE = 0.48f
internal const val RIPPLE_MIN_ATTENUATION = 0.02f
internal const val RIPPLE_MAX_ACTIVE_WAVES = 3

internal fun computeVisualOverscrollPx(rawPx: Float, maxOverscrollPx: Float): Float {
    if (abs(rawPx) < 0.01f || maxOverscrollPx <= 0f) return 0f
    val sign = if (rawPx >= 0f) 1f else -1f
    val absRaw = abs(rawPx)
    val scaled = OVERSCROLL_INITIAL_SLOPE * absRaw
    val damped = (maxOverscrollPx * scaled) / (maxOverscrollPx + scaled)
    return sign * damped
}

internal fun computeRawFromVisualOverscrollPx(visualPx: Float, maxOverscrollPx: Float): Float {
    if (abs(visualPx) < 0.01f || maxOverscrollPx <= 0f) return 0f
    val sign = if (visualPx >= 0f) 1f else -1f
    val maxAllowedVisual = maxOverscrollPx * 0.96f
    val absVisual = abs(visualPx).coerceAtMost(maxAllowedVisual)
    val denom = (OVERSCROLL_INITIAL_SLOPE * (maxOverscrollPx - absVisual)).coerceAtLeast(0.001f)
    val absRaw = (maxOverscrollPx * absVisual) / denom
    return sign * absRaw
}

internal data class OverscrollUnwindResult(
    val nextVisualPx: Float,
    val nextRawPx: Float,
    val remainingDeltaPx: Float,
)

internal fun computeOverscrollUnwindStep(
    currentVisualPx: Float,
    remainingDeltaPx: Float,
    maxVisualPx: Float,
): OverscrollUnwindResult? {
    if (abs(currentVisualPx) <= 0.001f) return null
    val isUnwindingTop = currentVisualPx > 0f && remainingDeltaPx > 0f
    val isUnwindingBottom = currentVisualPx < 0f && remainingDeltaPx < 0f
    if (!isUnwindingTop && !isUnwindingBottom) return null

    val maxRawUnwindNeeded = abs(currentVisualPx) / OVERSCROLL_INITIAL_SLOPE
    val rawUnwindUsed = minOf(abs(remainingDeltaPx), maxRawUnwindNeeded)
    val newVisual = if (currentVisualPx > 0f) {
        (currentVisualPx - rawUnwindUsed * OVERSCROLL_INITIAL_SLOPE).coerceAtLeast(0f)
    } else {
        (currentVisualPx + rawUnwindUsed * OVERSCROLL_INITIAL_SLOPE).coerceAtMost(0f)
    }
    val (resolvedVisual, resolvedRaw) = if (abs(newVisual) < 0.05f) {
        0f to 0f
    } else {
        newVisual to computeRawFromVisualOverscrollPx(newVisual, maxVisualPx)
    }
    val nextRemaining = if (remainingDeltaPx > 0f) {
        remainingDeltaPx - rawUnwindUsed
    } else {
        remainingDeltaPx + rawUnwindUsed
    }
    return OverscrollUnwindResult(resolvedVisual, resolvedRaw, nextRemaining)
}

internal fun computeOverscrollDerivative(rawOverscrollPx: Float, maxVisualPx: Float): Float {
    val absRaw = abs(rawOverscrollPx)
    val denom = maxVisualPx + OVERSCROLL_INITIAL_SLOPE * absRaw
    if (denom <= 0.001f) return OVERSCROLL_INITIAL_SLOPE
    val ratio = maxVisualPx / denom
    return OVERSCROLL_INITIAL_SLOPE * ratio * ratio
}

internal fun computeExpandItemTargetScrollPx(
    index: Int,
    itemCount: Int,
    itemTop: Float,
    itemHeight: Float,
    viewportHeight: Float,
    currentScrollOffset: Float,
    maxScroll: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    topMarginPx: Float,
    bottomMarginPx: Float,
    peekStepPx: Float,
    activeMaxDepth: Float,
): Float {
    val bottom = itemTop + itemHeight
    val effectiveTopBound = topInsetPx + topMarginPx
    val effectiveBottomBound = viewportHeight - bottomInsetPx - bottomMarginPx
    val visualTopAtCurrentScroll = topInsetPx + itemTop - currentScrollOffset
    return if (visualTopAtCurrentScroll < effectiveTopBound + peekStepPx * activeMaxDepth) {
        val layerFactor = minOf(index.toFloat(), activeMaxDepth)
        ((topInsetPx + itemTop) - (effectiveTopBound + peekStepPx * layerFactor)).coerceIn(0f, maxScroll)
    } else {
        val remainingAfter = (itemCount - 1 - index).coerceAtLeast(0).toFloat()
        val layerFactor = minOf(remainingAfter, activeMaxDepth)
        ((topInsetPx + bottom) - (effectiveBottomBound - peekStepPx * layerFactor)).coerceIn(0f, maxScroll)
    }
}

internal fun computeEditCenteringPlanGeometry(
    itemTop: Float,
    itemHeight: Float,
    viewportHeight: Float,
    totalLinearHeight: Float,
    targetTopInsetPx: Float,
    targetBottomInsetPx: Float,
    topMarginPx: Float,
    bottomMarginPx: Float,
): EditCenteringPlan {
    val visibleTop = targetTopInsetPx + topMarginPx
    val visibleBottom = (viewportHeight - targetBottomInsetPx - bottomMarginPx)
        .coerceAtLeast(visibleTop + itemHeight)
    val desiredTopY = ((visibleTop + visibleBottom - itemHeight) * 0.5f)
        .coerceIn(visibleTop, (visibleBottom - itemHeight).coerceAtLeast(visibleTop))
    val usableHeight = (viewportHeight - targetTopInsetPx - targetBottomInsetPx).coerceAtLeast(1f)
    val targetMaxScroll = (totalLinearHeight - usableHeight).coerceAtLeast(0f)
    val rawTargetScroll = (targetTopInsetPx + itemTop) - desiredTopY
    val targetScroll = rawTargetScroll.coerceIn(0f, targetMaxScroll)
    return EditCenteringPlan(
        targetScrollPx = targetScroll,
        desiredTopYPx = desiredTopY,
        targetMaxScrollPx = targetMaxScroll
    )
}

@Immutable
data class PlacedStackedItemInfo(
    val index: Int,
    val key: Any,
    val placedTopY: Float,
    val heightPx: Float,
    val scale: Float,
    val depth: Float,
    val isTopStack: Boolean,
    val isBottomStack: Boolean
) {
    val visualTopY: Float
        get() = when {
            isBottomStack -> placedTopY + heightPx * (1f - scale)
            else -> placedTopY
        }

    val visualBottomY: Float
        get() = when {
            isBottomStack -> placedTopY + heightPx
            else -> placedTopY + heightPx * scale
        }

    val visualCenterY: Float
        get() = (visualTopY + visualBottomY) / 2f

    val isCompressed: Boolean
        get() = depth > COMPRESSED_STACK_INTERACTION_THRESHOLD
}

@Immutable
internal data class EditCenteringPlan(
    val targetScrollPx: Float,
    val desiredTopYPx: Float,
    val targetMaxScrollPx: Float
)

@Stable
class StackedCardSlotState {
    val depthState: MutableFloatState = mutableFloatStateOf(0f)

    // 供手勢與回呼於非組裝階段惰性讀取，避免捲動時觸發 Composition 重組
    val isCompressed: Boolean
        get() = depthState.floatValue > COMPRESSED_STACK_INTERACTION_THRESHOLD
}

internal class NeighborRippleWave(
    val sourceKey: Any,
    val anchorIndex: Int,
    val intensity: Float,
    val durationNanos: Long,
    val maxEffectiveDistance: Int,
    var startNanos: Long = 0L
)
