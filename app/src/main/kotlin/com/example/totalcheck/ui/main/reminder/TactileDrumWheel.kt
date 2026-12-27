package com.example.totalcheck.ui.main.reminder

import android.os.SystemClock
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

internal val WHEEL_HEIGHT = 172.dp
private val WHEEL_WIDTH = 92.dp
private val WHEEL_ROW_STEP = 36.dp
private val WHEEL_CYLINDER_RADIUS = 104.dp
private val FAST_STEP_VELOCITY_THRESHOLD = 950.dp
internal const val HAPTIC_DEBOUNCE_MS = 18L

internal const val WHEEL_FLING_MIN_VELOCITY_TICKS = 0.9f
internal const val WHEEL_DECAY_FRICTION_NORMAL = 1.2f
internal const val WHEEL_DECAY_FRICTION_FAST = 0.9f
internal const val WHEEL_DECAY_ABS_VELOCITY_THRESHOLD = 0.8f
private const val COMPOSE_EXPONENTIAL_DECAY_BASE_FRICTION = 4.2f

internal fun computeShortestModularDelta(
    fromValue: Int,
    toValue: Int,
    rangeSize: Int,
): Int {
    if (rangeSize <= 0) return 0
    val normalizedFrom = Math.floorMod(fromValue, rangeSize)
    val normalizedTo = Math.floorMod(toValue, rangeSize)
    var delta = normalizedTo - normalizedFrom
    val half = rangeSize / 2
    if (delta > half) delta -= rangeSize
    if (delta < -half) delta += rangeSize
    return delta
}

internal fun shouldEmitWheelTickHaptic(
    lastVibratedTick: Int,
    currentTickInt: Int,
    rangeSize: Int,
    requiredStep: Int,
): Boolean {
    if (rangeSize <= 0 || currentTickInt == lastVibratedTick) return false
    if (Math.floorMod(currentTickInt, rangeSize) == Math.floorMod(lastVibratedTick, rangeSize)) {
        return false
    }
    return abs(currentTickInt - lastVibratedTick) >= requiredStep.coerceAtLeast(1)
}

internal fun resolveLiveSyncedWheelValue(
    currentTickInt: Int,
    rangeSize: Int,
    lastSyncedValue: Int,
    isDraggingOrFlinging: Boolean,
): Int? {
    if (!isDraggingOrFlinging || rangeSize <= 0) return null
    val liveMod = Math.floorMod(currentTickInt, rangeSize)
    return if (liveMod != lastSyncedValue) liveMod else null
}

internal fun resolveWheelDecayFrictionMultiplier(isFastFling: Boolean): Float {
    return if (isFastFling) WHEEL_DECAY_FRICTION_FAST else WHEEL_DECAY_FRICTION_NORMAL
}

internal fun shouldRunWheelFlingDecay(velocityTicksPerSec: Float): Boolean {
    return abs(velocityTicksPerSec) > WHEEL_FLING_MIN_VELOCITY_TICKS
}

internal fun estimateWheelDecayTravelTicks(
    velocityTicksPerSec: Float,
    isFastFling: Boolean,
): Float {
    if (!shouldRunWheelFlingDecay(velocityTicksPerSec)) return 0f
    val friction = COMPOSE_EXPONENTIAL_DECAY_BASE_FRICTION *
        resolveWheelDecayFrictionMultiplier(isFastFling)
    return abs(velocityTicksPerSec) / friction
}

/**
 * 純 Kotlin 執行期手勢與動畫協調狀態 (非 Compose State, 確保高頻狀態切換零重組, ADR-019).
 */
private class WheelRuntimeState(initialValue: Int) {
    var isDraggingOrFlinging: Boolean = false
    var isFastStepMode: Boolean = false
    var lastSyncedValue: Int = initialValue
    var logicalTargetTick: Float = initialValue.toFloat()
    var activeAnimGen: Int = 0
    var animJob: Job? = null
    var currentVelocityTicks: Float = 0f
}

/**
 * 零重組 3D 時間滾輪 (UI-43, ADR-014 / ADR-019):
 * - 以 TextMeasurer 預先量測 2 位數字, 所有旋轉, 縮放, 淡化皆下沉至 graphicsLayer 與 drawBehind.
 * - 以單一 awaitEachGesture 封閉整段 down -> move -> up/cancel 狀態機, 拖曳同步寫入 tickState 零鎖無空窗;
 *   慣性衰減與整點對齊改採 AnimationState 搭配代數保護 (activeAnimGen), 徹底消除 MutatorMutex 搶鎖與連續滑動漏接.
 */
@Composable
internal fun TactileDrumWheel(
    sessionKey: Int,
    value: Int,
    rangeSize: Int,
    contentDescription: String,
    onValueSettled: (Int) -> Unit,
    onCenterTap: () -> Unit,
    modifier: Modifier = Modifier,
    enableDualSpeed: Boolean = false,
    onLiveTickChanged: ((Int) -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val viewConfig = LocalViewConfiguration.current
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    val selectedTextColor = colorScheme.primary
    val unselectedTextColor = colorScheme.onSurfaceVariant

    val textMeasurer = rememberTextMeasurer()
    val boldDigitStyle = MaterialTheme.typography.displaySmall.copy(
        fontSize = 42.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
        lineHeight = 46.sp
    )
    val subDigitStyle = MaterialTheme.typography.displaySmall.copy(
        fontSize = 42.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        lineHeight = 46.sp
    )
    val measuredBoldDigits = remember(textMeasurer, boldDigitStyle, rangeSize) {
        List(rangeSize) { idx ->
            textMeasurer.measure(
                text = String.format(Locale.US, "%02d", idx),
                style = boldDigitStyle
            )
        }
    }
    val measuredSubDigits = remember(textMeasurer, subDigitStyle, rangeSize, enableDualSpeed) {
        if (!enableDualSpeed) {
            measuredBoldDigits
        } else {
            List(rangeSize) { idx ->
                textMeasurer.measure(
                    text = String.format(Locale.US, "%02d", idx),
                    style = subDigitStyle
                )
            }
        }
    }

    val rowStepPx = with(density) { WHEEL_ROW_STEP.toPx() }
    val cylinderRadiusPx = with(density) { WHEEL_CYLINDER_RADIUS.toPx() }
    val fastThresholdPxPerSec = with(density) { FAST_STEP_VELOCITY_THRESHOLD.toPx() }
    val fastTicksPerSecThreshold = fastThresholdPxPerSec / rowStepPx
    val normalizedInitial = Math.floorMod(value, rangeSize)
    val tickState = remember(sessionKey) { mutableFloatStateOf(normalizedInitial.toFloat()) }
    val runtime = remember(sessionKey) { WheelRuntimeState(normalizedInitial) }

    val currentOnValueSettled by rememberUpdatedState(onValueSettled)
    val currentOnCenterTap by rememberUpdatedState(onCenterTap)
    val currentOnLiveTickChanged by rememberUpdatedState(onLiveTickChanged)

    val fadeBrush = remember {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.22f to Color.Black,
            0.78f to Color.Black,
            1.0f to Color.Transparent
        )
    }

    DisposableEffect(sessionKey) {
        onDispose {
            runtime.activeAnimGen++
            runtime.animJob?.cancel()
            runtime.animJob = null
            runtime.currentVelocityTicks = 0f
        }
    }

    // Debounced graded gear haptic feedback (ADR-014):
    // - Fast 5x mode on minute wheel: clicks every 5 ticks moved (preserving starting remainder)
    // - Slow 1x mode / hour wheel: clicks on every integer tick
    // - Modular-equivalent snap jumps (e.g. 60 -> 0) never emit duplicate haptics
    // - Reads runtime.isFastStepMode directly inside collect (never as key) to avoid restart on speed change
    LaunchedEffect(tickState, rangeSize, enableDualSpeed, fastTicksPerSecThreshold) {
        var lastVibratedTick = round(tickState.floatValue).toInt()
        var lastHapticMs = 0L
        snapshotFlow { round(tickState.floatValue).toInt() }.collect { currentTickInt ->
            if (currentTickInt != lastVibratedTick) {
                if (Math.floorMod(currentTickInt, rangeSize) == Math.floorMod(lastVibratedTick, rangeSize)) {
                    lastVibratedTick = currentTickInt
                    return@collect
                }
                val currentSpeedTicks = abs(runtime.currentVelocityTicks)
                val isFastStride = enableDualSpeed && runtime.isFastStepMode &&
                    (currentSpeedTicks == 0f || currentSpeedTicks >= fastTicksPerSecThreshold * 2.0f)
                val requiredStep = if (isFastStride) 5 else 1
                if (shouldEmitWheelTickHaptic(lastVibratedTick, currentTickInt, rangeSize, requiredStep)) {
                    val nowMs = SystemClock.uptimeMillis()
                    if (nowMs - lastHapticMs >= HAPTIC_DEBOUNCE_MS) {
                        tactileHaptics.performWheelTick()
                        lastHapticMs = nowMs
                    }
                    lastVibratedTick = currentTickInt
                }
            }
        }
    }

    // Non-recomposition live integer-tick reporting while dragging or flinging:
    // Emits crossed modular integer ticks to parent's plain Kotlin Ref without mutating
    // Compose state or lastSyncedValue, keeping continuous fast swipes 100% zero-recomposition (ADR-019).
    LaunchedEffect(sessionKey, tickState, rangeSize) {
        var lastReportedLiveValue = if (rangeSize > 0) {
            Math.floorMod(round(tickState.floatValue).toInt(), rangeSize)
        } else {
            0
        }
        snapshotFlow { round(tickState.floatValue).toInt() }
            .distinctUntilChanged()
            .collect { currentTickInt ->
                val liveMod = resolveLiveSyncedWheelValue(
                    currentTickInt = currentTickInt,
                    rangeSize = rangeSize,
                    lastSyncedValue = lastReportedLiveValue,
                    isDraggingOrFlinging = runtime.isDraggingOrFlinging,
                )
                if (liveMod != null) {
                    lastReportedLiveValue = liveMod
                    currentOnLiveTickChanged?.invoke(liveMod)
                } else if (!runtime.isDraggingOrFlinging && rangeSize > 0) {
                    lastReportedLiveValue = Math.floorMod(currentTickInt, rangeSize)
                }
            }
    }

    // Sync external target updates (e.g. +15m, +1h, +4h, Now, or 4-digit direct commit).
    // Computes shortest modular delta from lastSyncedValue so rapid multi-taps accumulate monotonically.
    LaunchedEffect(sessionKey, value, isReducedMotion) {
        if (runtime.isDraggingOrFlinging) return@LaunchedEffect
        val normalizedTarget = Math.floorMod(value, rangeSize)
        if (normalizedTarget == runtime.lastSyncedValue) {
            return@LaunchedEffect
        }
        val delta = computeShortestModularDelta(
            fromValue = runtime.lastSyncedValue,
            toValue = normalizedTarget,
            rangeSize = rangeSize,
        )

        // If external change jumped straight without intermediate frames, anchor logicalTargetTick safely
        if (abs(runtime.logicalTargetTick - tickState.floatValue) > rangeSize * 1.5f) {
            runtime.logicalTargetTick = round(tickState.floatValue)
        }
        runtime.logicalTargetTick += delta
        runtime.lastSyncedValue = normalizedTarget
        runtime.isFastStepMode = false

        runtime.animJob?.cancel()
        runtime.animJob = null
        runtime.currentVelocityTicks = 0f
        val myGen = ++runtime.activeAnimGen
        if (isReducedMotion) {
            tickState.floatValue = normalizedTarget.toFloat()
            runtime.logicalTargetTick = normalizedTarget.toFloat()
        } else {
            val targetSnapshot = runtime.logicalTargetTick
            val startTick = tickState.floatValue
            runtime.animJob = scope.launch {
                try {
                    val animState = AnimationState(initialValue = startTick)
                    animState.animateTo(
                        targetValue = targetSnapshot,
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = 360f,
                            visibilityThreshold = 0.002f
                        )
                    ) {
                        if (runtime.activeAnimGen != myGen) {
                            cancelAnimation()
                            return@animateTo
                        }
                        tickState.floatValue = this.value
                        runtime.currentVelocityTicks = this.velocity
                    }
                    if (runtime.activeAnimGen == myGen) {
                        val settledMod = Math.floorMod(round(tickState.floatValue).toInt(), rangeSize)
                        if (abs(tickState.floatValue - settledMod) > 0.5f) {
                            tickState.floatValue = settledMod.toFloat()
                            runtime.logicalTargetTick = settledMod.toFloat()
                        }
                    }
                } finally {
                    if (runtime.activeAnimGen == myGen) {
                        runtime.currentVelocityTicks = 0f
                    }
                }
            }
        }
    }

    val stateDesc = String.format(Locale.US, "%02d", Math.floorMod(value, rangeSize))

    Box(
        modifier = modifier
            .width(WHEEL_WIDTH)
            .height(WHEEL_HEIGHT)
            .semantics {
                this.contentDescription = contentDescription
                this.stateDescription = stateDesc
            }
            .pointerInput(sessionKey, rangeSize, isReducedMotion, enableDualSpeed) {
                val slop = viewConfig.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 立即消費 DOWN 以阻斷外層 ModalPanelContainer verticalScroll 搶奪垂直手勢
                    down.consume()

                    runtime.animJob?.cancel()
                    runtime.animJob = null
                    runtime.currentVelocityTicks = 0f
                    val dragGen = ++runtime.activeAnimGen
                    runtime.isDraggingOrFlinging = true
                    runtime.isFastStepMode = false
                    var runningTick = tickState.floatValue
                    runtime.logicalTargetTick = runningTick

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPointerInputChange(down)
                    var totalDragPx = 0f
                    var exceededSlop = false
                    var pointerCancelled = false
                    var lastY = down.position.y
                    var lastUptimeMs = down.uptimeMillis
                    var emaSpeedPxPerSec = 0f

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val matched = event.changes.firstOrNull { it.id == down.id }
                            if (matched == null) {
                                pointerCancelled = true
                                break
                            }
                            if (!matched.pressed) {
                                if (matched.isConsumed || event.type != PointerEventType.Release) {
                                    pointerCancelled = true
                                } else {
                                    matched.consume()
                                }
                                break
                            }
                            if (matched.isConsumed) {
                                pointerCancelled = true
                                break
                            }

                            val dy = matched.position.y - lastY
                            val dtMs = (matched.uptimeMillis - lastUptimeMs).coerceAtLeast(1L)
                            lastY = matched.position.y
                            lastUptimeMs = matched.uptimeMillis
                            totalDragPx += abs(dy)
                            if (!exceededSlop && totalDragPx >= slop) {
                                exceededSlop = true
                            }
                            matched.consume()
                            velocityTracker.addPointerInputChange(matched)

                            if (exceededSlop) {
                                val instSpeed = abs(dy) * 1000f / dtMs
                                emaSpeedPxPerSec = emaSpeedPxPerSec * 0.65f + instSpeed * 0.35f
                                val isFastDrag = enableDualSpeed &&
                                    emaSpeedPxPerSec >= fastThresholdPxPerSec
                                runtime.isFastStepMode = isFastDrag
                                val stepMultiplier = if (isFastDrag) 5f else 1f
                                runningTick += (-dy / rowStepPx) * stepMultiplier
                                tickState.floatValue = runningTick
                                runtime.logicalTargetTick = runningTick
                            }
                        }
                    } catch (ce: CancellationException) {
                        if (runtime.activeAnimGen == dragGen) {
                            runtime.isFastStepMode = false
                            runtime.isDraggingOrFlinging = false
                            runtime.currentVelocityTicks = 0f
                        }
                        throw ce
                    }

                    if (pointerCancelled) {
                        val settledMod = Math.floorMod(round(tickState.floatValue).toInt(), rangeSize)
                        tickState.floatValue = settledMod.toFloat()
                        runtime.lastSyncedValue = settledMod
                        runtime.logicalTargetTick = settledMod.toFloat()
                        currentOnValueSettled(settledMod)
                        if (runtime.activeAnimGen == dragGen) {
                            runtime.isFastStepMode = false
                            runtime.isDraggingOrFlinging = false
                            runtime.currentVelocityTicks = 0f
                        }
                    } else if (!exceededSlop) {
                        runtime.isFastStepMode = false
                        val relY = down.position.y - (size.height * 0.5f)
                        if (abs(relY) <= rowStepPx * 0.72f) {
                            val settledMod = Math.floorMod(round(tickState.floatValue).toInt(), rangeSize)
                            tickState.floatValue = settledMod.toFloat()
                            runtime.lastSyncedValue = settledMod
                            runtime.logicalTargetTick = settledMod.toFloat()
                            currentOnValueSettled(settledMod)
                            if (runtime.activeAnimGen == dragGen) {
                                runtime.isDraggingOrFlinging = false
                                runtime.currentVelocityTicks = 0f
                            }
                            currentOnCenterTap()
                        } else {
                            val rowDelta = (relY / rowStepPx).roundToInt().coerceIn(-2, 2)
                            val targetTick = round(tickState.floatValue) + rowDelta
                            val myGen = ++runtime.activeAnimGen
                            if (isReducedMotion) {
                                val settledMod = Math.floorMod(round(targetTick).toInt(), rangeSize)
                                tickState.floatValue = settledMod.toFloat()
                                runtime.lastSyncedValue = settledMod
                                runtime.logicalTargetTick = settledMod.toFloat()
                                currentOnValueSettled(settledMod)
                                if (runtime.activeAnimGen == myGen) {
                                    runtime.isFastStepMode = false
                                    runtime.isDraggingOrFlinging = false
                                    runtime.currentVelocityTicks = 0f
                                }
                            } else {
                                val startTick = tickState.floatValue
                                runtime.animJob = scope.launch {
                                    try {
                                        val animState = AnimationState(initialValue = startTick)
                                        animState.animateTo(
                                            targetValue = targetTick,
                                            animationSpec = spring(
                                                dampingRatio = 0.78f,
                                                stiffness = 360f,
                                                visibilityThreshold = 0.002f
                                            )
                                        ) {
                                            if (runtime.activeAnimGen != myGen) {
                                                cancelAnimation()
                                                return@animateTo
                                            }
                                            tickState.floatValue = this.value
                                            runtime.currentVelocityTicks = this.velocity
                                        }
                                        if (runtime.activeAnimGen == myGen) {
                                            val settledMod = Math.floorMod(
                                                round(tickState.floatValue).toInt(),
                                                rangeSize
                                            )
                                            tickState.floatValue = settledMod.toFloat()
                                            runtime.lastSyncedValue = settledMod
                                            runtime.logicalTargetTick = settledMod.toFloat()
                                            currentOnValueSettled(settledMod)
                                        }
                                    } finally {
                                        if (runtime.activeAnimGen == myGen) {
                                            runtime.isFastStepMode = false
                                            runtime.isDraggingOrFlinging = false
                                            runtime.currentVelocityTicks = 0f
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val releaseVelocityYPx = -velocityTracker.calculateVelocity().y
                        val isFastFling = enableDualSpeed &&
                            abs(releaseVelocityYPx) >= fastThresholdPxPerSec
                        runtime.isFastStepMode = isFastFling
                        val speedMultiplier = if (isFastFling) 5f else 1f
                        val maxVelocityTicks = if (isFastFling) 120f else 55f
                        val velocityTicksPerSec = ((releaseVelocityYPx / rowStepPx) * speedMultiplier)
                            .coerceIn(-maxVelocityTicks, maxVelocityTicks)
                        val myGen = ++runtime.activeAnimGen
                        if (isReducedMotion) {
                            val settledMod = Math.floorMod(round(tickState.floatValue).toInt(), rangeSize)
                            tickState.floatValue = settledMod.toFloat()
                            runtime.lastSyncedValue = settledMod
                            runtime.logicalTargetTick = settledMod.toFloat()
                            currentOnValueSettled(settledMod)
                            if (runtime.activeAnimGen == myGen) {
                                runtime.isFastStepMode = false
                                runtime.isDraggingOrFlinging = false
                                runtime.currentVelocityTicks = 0f
                            }
                        } else {
                            val startTick = tickState.floatValue
                            runtime.animJob = scope.launch {
                                try {
                                    val animState = AnimationState(
                                        initialValue = startTick,
                                        initialVelocity = velocityTicksPerSec,
                                    )
                                    val runDecay = shouldRunWheelFlingDecay(velocityTicksPerSec)
                                    if (runDecay) {
                                        val decay = exponentialDecay<Float>(
                                            frictionMultiplier = resolveWheelDecayFrictionMultiplier(isFastFling),
                                            absVelocityThreshold = WHEEL_DECAY_ABS_VELOCITY_THRESHOLD,
                                        )
                                        animState.animateDecay(decay) {
                                            if (runtime.activeAnimGen != myGen) {
                                                cancelAnimation()
                                                return@animateDecay
                                            }
                                            tickState.floatValue = this.value
                                            runtime.currentVelocityTicks = this.velocity
                                        }
                                    }
                                    if (runtime.activeAnimGen == myGen) {
                                        runtime.isFastStepMode = false
                                        val nearestTick = round(animState.value)
                                        animState.animateTo(
                                            targetValue = nearestTick,
                                            animationSpec = spring(
                                                dampingRatio = 0.80f,
                                                stiffness = 360f,
                                                visibilityThreshold = 0.002f
                                            ),
                                            sequentialAnimation = runDecay,
                                        ) {
                                            if (runtime.activeAnimGen != myGen) {
                                                cancelAnimation()
                                                return@animateTo
                                            }
                                            tickState.floatValue = this.value
                                            runtime.currentVelocityTicks = this.velocity
                                        }
                                    }
                                    if (runtime.activeAnimGen == myGen) {
                                        val settledMod = Math.floorMod(
                                            round(tickState.floatValue).toInt(),
                                            rangeSize
                                        )
                                        tickState.floatValue = settledMod.toFloat()
                                        runtime.lastSyncedValue = settledMod
                                        runtime.logicalTargetTick = settledMod.toFloat()
                                        currentOnValueSettled(settledMod)
                                    }
                                } finally {
                                    if (runtime.activeAnimGen == myGen) {
                                        runtime.isFastStepMode = false
                                        runtime.isDraggingOrFlinging = false
                                        runtime.currentVelocityTicks = 0f
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
            }
    ) {
        for (slotIdx in 0 until 7) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val tick = tickState.floatValue
                        val centerInt = floor(tick + 0.5f).toInt()
                        val rem = Math.floorMod(centerInt, 7)
                        val deltaFromCenter = Math.floorMod(slotIdx - rem + 3, 7) - 3
                        val slotTick = centerInt + deltaFromCenter
                        val offsetRows = slotTick - tick
                        val absOffset = abs(offsetRows)
                        val angleDeg = (offsetRows * 21f).coerceIn(-68f, 68f)
                        val angleRad = Math.toRadians(angleDeg.toDouble()).toFloat()
                        val scale = lerp(1.0f, 0.72f, (absOffset / 2f).coerceIn(0f, 1f))
                        rotationX = -angleDeg
                        scaleX = scale
                        scaleY = scale
                        translationY = sin(angleRad) * cylinderRadiusPx
                        cameraDistance = 12f * density.density
                        alpha = 1f - ((absOffset - 2.0f) / 0.85f).coerceIn(0f, 1f)
                    }
                    .drawBehind {
                        val tick = tickState.floatValue
                        val centerInt = floor(tick + 0.5f).toInt()
                        val rem = Math.floorMod(centerInt, 7)
                        val deltaFromCenter = Math.floorMod(slotIdx - rem + 3, 7) - 3
                        val slotTick = centerInt + deltaFromCenter
                        val offsetRows = slotTick - tick
                        val modValue = Math.floorMod(slotTick, rangeSize)
                        val isMajorTick = !enableDualSpeed || (modValue % 5 == 0)
                        val centerProximity = (1f - (abs(offsetRows) / 0.7f)).coerceIn(0f, 1f)
                        val layout = if (isMajorTick || centerProximity >= 0.5f) {
                            measuredBoldDigits[modValue]
                        } else {
                            measuredSubDigits[modValue]
                        }
                        val baseColor = lerpColor(unselectedTextColor, selectedTextColor, centerProximity)
                        val subAlphaFactor = if (isMajorTick) {
                            1f
                        } else {
                            lerp(0.78f, 1f, centerProximity)
                        }
                        val color = baseColor.copy(alpha = baseColor.alpha * subAlphaFactor)
                        drawText(
                            textLayoutResult = layout,
                            color = color,
                            topLeft = Offset(
                                x = (size.width - layout.size.width) * 0.5f,
                                y = (size.height - layout.size.height) * 0.5f
                            )
                        )
                    }
            )
        }
    }
}
