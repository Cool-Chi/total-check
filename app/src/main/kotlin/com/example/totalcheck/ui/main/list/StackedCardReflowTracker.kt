package com.example.totalcheck.ui.main.list

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs

private class ItemReflowAnim(
    var currentOffsetPx: Float = 0f,
    var lastNaturalTopPx: Float? = null,
    var activeAnim: TargetBasedAnimation<Float, AnimationVector1D>? = null,
    var startNanos: Long = 0L
)

/**
 * 負責追蹤堆疊列表項目的重排補間動畫、相鄰卡片漣漪波紋與每列槽位深度狀態。
 * 由 [StackedCardListState] 單向組合持有，避免循環依賴。
 */
internal class StackedCardReflowTracker {
    val animFrameNanos: MutableLongState = mutableLongStateOf(0L)
    val reflowSignal = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val reflowAnims = HashMap<Any, ItemReflowAnim>()
    private val slotStates = HashMap<Any, StackedCardSlotState>()
    private var lastReflowKeys: List<Any> = emptyList()
    private var suppressedReflowKey: Any? = null

    val activeRippleWaves = ArrayList<NeighborRippleWave>(4)
    val rippleSourceIndicesBuffer = IntArray(RIPPLE_MAX_ACTIVE_WAVES)
    var currentRippleFrameNanos: Long = 0L

    fun suppressNextReflowFor(key: Any) {
        suppressedReflowKey = key
    }

    fun clear() {
        lastReflowKeys = emptyList()
        reflowAnims.clear()
        slotStates.clear()
        activeRippleWaves.clear()
        suppressedReflowKey = null
    }

    fun triggerNeighborRipple(
        sourceKey: Any,
        anchorIndex: Int,
        totalKeyCount: Int,
        intensity: Float = 1f,
        isReducedMotion: Boolean = false
    ) {
        if (isReducedMotion || anchorIndex < 0) return
        val maxSpan = maxOf(anchorIndex, (totalKeyCount - 1 - anchorIndex)).coerceAtLeast(0)
        val maxEffectiveDistance = minOf(maxSpan, RIPPLE_MAX_EFFECTIVE_DISTANCE)
        if (activeRippleWaves.size >= RIPPLE_MAX_ACTIVE_WAVES) {
            activeRippleWaves.removeAt(0)
        }
        activeRippleWaves.add(
            NeighborRippleWave(
                sourceKey = sourceKey,
                anchorIndex = anchorIndex,
                intensity = intensity.coerceIn(0.1f, 1.5f),
                durationNanos = RIPPLE_TOGGLE_DURATION_NANOS,
                maxEffectiveDistance = maxEffectiveDistance
            )
        )
        reflowSignal.tryEmit(Unit)
    }

    fun getSlotState(key: Any): StackedCardSlotState {
        return slotStates.getOrPut(key) { StackedCardSlotState() }
    }

    fun peekReflowOffset(key: Any): Float = reflowAnims[key]?.currentOffsetPx ?: 0f

    fun syncReflowOnMeasure(
        keys: List<Any>,
        naturalTops: FloatArray,
        draggedItemKey: Any?,
        isReducedMotion: Boolean
    ) {
        val hadPreviousKeys = lastReflowKeys.isNotEmpty()
        val keysChanged = lastReflowKeys != keys
        if (keysChanged) {
            lastReflowKeys = keys.toList()
        }
        val allowNewReflowSpring = hadPreviousKeys && keysChanged && !isReducedMotion

        for (i in keys.indices) {
            val k = keys[i]
            val naturalTopPx = naturalTops[i]
            val entry = reflowAnims.getOrPut(k) { ItemReflowAnim(lastNaturalTopPx = naturalTopPx) }
            val prevTop = entry.lastNaturalTopPx
            entry.lastNaturalTopPx = naturalTopPx

            if (k == draggedItemKey || k == suppressedReflowKey || isReducedMotion) {
                entry.currentOffsetPx = 0f
                entry.activeAnim = null
                entry.startNanos = 0L
                if (k == suppressedReflowKey) {
                    suppressedReflowKey = null
                }
            } else if (prevTop != null && allowNewReflowSpring) {
                val delta = prevTop - naturalTopPx
                if (abs(delta) > 0.5f) {
                    val startOffset = entry.currentOffsetPx + delta
                    entry.currentOffsetPx = startOffset
                    entry.activeAnim = TargetBasedAnimation(
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                        typeConverter = Float.VectorConverter,
                        initialValue = startOffset,
                        targetValue = 0f
                    )
                    entry.startNanos = 0L
                    reflowSignal.tryEmit(Unit)
                }
            }
        }
    }

    fun pruneRemovedKeys(activeKeySet: Set<Any>) {
        if (reflowAnims.size > activeKeySet.size) {
            val it = reflowAnims.keys.iterator()
            while (it.hasNext()) {
                if (it.next() !in activeKeySet) it.remove()
            }
        }
        if (slotStates.size > activeKeySet.size) {
            val it = slotStates.keys.iterator()
            while (it.hasNext()) {
                if (it.next() !in activeKeySet) it.remove()
            }
        }
    }

    fun hasActiveAnimations(): Boolean {
        if (activeRippleWaves.isNotEmpty()) return true
        for (entry in reflowAnims.values) {
            if (entry.activeAnim != null) return true
        }
        return false
    }

    fun advanceReflowAnimations(frameNanos: Long) {
        var anyChanged = false
        for (entry in reflowAnims.values) {
            val anim = entry.activeAnim ?: continue
            if (entry.startNanos == 0L) {
                entry.startNanos = frameNanos
            }
            val elapsedNanos = (frameNanos - entry.startNanos).coerceAtLeast(0L)
            if (anim.isFinishedFromNanos(elapsedNanos)) {
                entry.currentOffsetPx = 0f
                entry.activeAnim = null
                entry.startNanos = 0L
            } else {
                entry.currentOffsetPx = anim.getValueFromNanos(elapsedNanos)
            }
            anyChanged = true
        }
        if (activeRippleWaves.isNotEmpty()) {
            currentRippleFrameNanos = frameNanos
            var idx = activeRippleWaves.lastIndex
            while (idx >= 0) {
                val wave = activeRippleWaves[idx]
                if (wave.startNanos == 0L) {
                    wave.startNanos = frameNanos
                }
                val elapsedNanos = (frameNanos - wave.startNanos).coerceAtLeast(0L)
                val maxLifeNanos = wave.maxEffectiveDistance * RIPPLE_LAYER_DELAY_NANOS + wave.durationNanos
                if (elapsedNanos >= maxLifeNanos) {
                    activeRippleWaves.removeAt(idx)
                }
                idx--
            }
            anyChanged = true
        }
        if (anyChanged) {
            animFrameNanos.longValue = frameNanos
        }
    }
}
