package com.example.totalcheck.ui.main.list

import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 連續時間二階欠阻尼彈簧解析解步進器（Zero-Allocation / Frame-0 零延遲響應）。
 * 當目標座標於每幀觸控事件持續更新時完整保留瞬時速度，避免 Animatable.animateTo 被反覆取消重啟而凍結卡頓。
 */
internal class MagneticSpringTracker(
    private val dampingRatio: Float = 0.85f,
    private val stiffness: Float = 520f,
    private val visibilityThreshold: Float = 0.5f,
    private val velocityThreshold: Float = 4f,
) {
    val currentValueState: MutableFloatState = mutableFloatStateOf(0f)
    var targetValue: Float = 0f
        private set
    var velocity: Float = 0f
        private set
    private var lastFrameNanos: Long = 0L

    private val omega0: Float = sqrt(stiffness.coerceAtLeast(1f))
    private val clampedZeta: Float = dampingRatio.coerceIn(0.05f, 0.999f)
    private val alpha: Float = clampedZeta * omega0
    private val omegaD: Float = omega0 * sqrt((1f - clampedZeta * clampedZeta).coerceAtLeast(1e-4f))

    fun snapTo(value: Float) {
        currentValueState.floatValue = value
        targetValue = value
        velocity = 0f
        lastFrameNanos = 0L
    }

    fun setTarget(value: Float) {
        targetValue = value
    }

    fun resetFrameClock() {
        lastFrameNanos = 0L
    }

    /**
     * 推進彈簧至 [frameNanos]，回傳是否已收斂於 [targetValue]。
     */
    fun stepFrame(frameNanos: Long): Boolean {
        val prevNanos = lastFrameNanos
        lastFrameNanos = frameNanos
        if (prevNanos == 0L) {
            return isSettled()
        }
        val dtSec = ((frameNanos - prevNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        if (dtSec <= 0f) {
            return isSettled()
        }

        val target = targetValue
        val x0 = currentValueState.floatValue - target
        val v0 = velocity
        if (abs(x0) <= visibilityThreshold && abs(v0) <= velocityThreshold) {
            currentValueState.floatValue = target
            velocity = 0f
            return true
        }

        val decay = exp(-alpha * dtSec)
        val angle = omegaD * dtSec
        val c = cos(angle)
        val s = sin(angle)
        val aCoeff = x0
        val bCoeff = (v0 + alpha * x0) / omegaD

        val nextOffset = decay * (aCoeff * c + bCoeff * s)
        val nextVelocity = decay * ((bCoeff * omegaD - alpha * aCoeff) * c - (aCoeff * omegaD + alpha * bCoeff) * s)
        val nextValue = target + nextOffset

        if (abs(nextOffset) <= visibilityThreshold && abs(nextVelocity) <= velocityThreshold) {
            currentValueState.floatValue = target
            velocity = 0f
            return true
        }

        currentValueState.floatValue = nextValue
        velocity = nextVelocity
        return false
    }

    fun isSettled(): Boolean {
        return abs(currentValueState.floatValue - targetValue) <= visibilityThreshold &&
            abs(velocity) <= velocityThreshold
    }
}

/**
 * 1D 垂直磁吸狀態機（Hysteresis 雙閾值防抖 + 冪次曲線權重 + 非線性吸附混合，零配置計算）。
 */
internal class MagneticAttractorState(
    private val defaultEnterRadiusPx: Float,
    private val commitThreshold: Float = 0.35f,
) {
    var activeTargetSlotIndex: Int = -1
        private set
    var lastWeight: Float = 0f
        private set
    val weightState: MutableFloatState = mutableFloatStateOf(0f)

    fun reset(initialSlotIndex: Int = -1) {
        activeTargetSlotIndex = initialSlotIndex
        val w = if (initialSlotIndex >= 0) 1f else 0f
        lastWeight = w
        weightState.floatValue = w
    }

    fun resolveBlendedTopY(
        rawTopY: Float,
        draggedHeightPx: Float,
        slotCount: Int,
        slotTopsY: FloatArray,
        slotCentersY: FloatArray,
        avgSlotPitchPx: Float,
    ): Float {
        if (slotCount <= 0) {
            activeTargetSlotIndex = -1
            lastWeight = 0f
            weightState.floatValue = 0f
            return rawTopY
        }
        val rawCenterY = rawTopY + draggedHeightPx * 0.5f
        val enterRadius = maxOf(defaultEnterRadiusPx, avgSlotPitchPx * 1.15f)
        val exitRadius = enterRadius * 1.25f

        val currentIdx = activeTargetSlotIndex
        val currentDist = if (currentIdx in 0 until slotCount) {
            abs(rawCenterY - slotCentersY[currentIdx])
        } else {
            Float.MAX_VALUE
        }

        var bestIdx = if (currentIdx in 0 until slotCount && currentDist <= exitRadius) {
            currentIdx
        } else {
            -1
        }
        var bestDist = if (bestIdx >= 0) currentDist else Float.MAX_VALUE

        for (i in 0 until slotCount) {
            val d = abs(rawCenterY - slotCentersY[i])
            val threshold = if (bestIdx < 0) enterRadius else bestDist * 0.85f
            if (d <= threshold && d < bestDist) {
                bestIdx = i
                bestDist = d
            }
        }

        if (bestIdx < 0) {
            activeTargetSlotIndex = -1
            lastWeight = 0f
            weightState.floatValue = 0f
            return rawTopY
        }

        activeTargetSlotIndex = bestIdx
        val norm = (1f - bestDist / enterRadius).coerceIn(0f, 1f)
        val weight = norm.pow(1.6f)
        lastWeight = weight
        weightState.floatValue = if (weight >= commitThreshold) weight else 0f

        // 非線性視覺吸附映射（維持高跟手度同時於接近槽位時產生明確的磁吸貼合拉力）
        val visualPull = (weight * 0.54f).coerceIn(0f, 0.54f)
        return lerp(rawTopY, slotTopsY[bestIdx], visualPull)
    }

    fun canCommit(): Boolean = activeTargetSlotIndex >= 0 && lastWeight >= commitThreshold
}
