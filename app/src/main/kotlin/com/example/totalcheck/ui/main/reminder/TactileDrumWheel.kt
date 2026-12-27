package com.example.totalcheck.ui.main.reminder

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

internal val WHEEL_HEIGHT = 172.dp
private val WHEEL_WIDTH = 92.dp
private val WHEEL_ROW_STEP = 36.dp
private val WHEEL_CYLINDER_RADIUS = 104.dp
private val FAST_STEP_VELOCITY_THRESHOLD = 950.dp
private const val HAPTIC_DEBOUNCE_MS = 18L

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

/**
 * 零重組 3D 時間滾輪（UI-43）：
 * - 以 TextMeasurer 預先量測 2 位數字，所有旋轉、縮放、淡化皆下沉至 graphicsLayer 與 drawBehind。
 * - 觸控拖曳改採外層 pointerInput 迴圈穿插單步 awaitPointerEventScope，
 *   離開 @RestrictsSuspension 後直接呼叫 continuousTick.snapTo，消除每次指標移動配置短命協程。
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
    enableDualSpeed: Boolean = false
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
    val continuousTick = remember(sessionKey) { Animatable(normalizedInitial.toFloat()) }
    var isDraggingOrFlinging by remember(sessionKey) { mutableStateOf(false) }
    var isFastStepMode by remember(sessionKey) { mutableStateOf(false) }
    var lastSyncedValue by remember(sessionKey) { mutableIntStateOf(normalizedInitial) }
    var logicalTargetTick by remember(sessionKey) { mutableFloatStateOf(normalizedInitial.toFloat()) }
    var activeAnimGen by remember(sessionKey) { mutableIntStateOf(0) }
    var animJob by remember(sessionKey) { mutableStateOf<Job?>(null) }

    val currentOnValueSettled by rememberUpdatedState(onValueSettled)
    val currentOnCenterTap by rememberUpdatedState(onCenterTap)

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
            activeAnimGen++
            animJob?.cancel()
            animJob = null
        }
    }

    // Debounced graded gear haptic feedback:
    // - Fast 5x mode on minute wheel: clicks every 5 ticks moved (preserving starting remainder)
    // - Slow 1x mode / hour wheel: clicks on every integer tick
    // - Modular-equivalent snap jumps (e.g. 60 -> 0) never emit duplicate haptics
    LaunchedEffect(continuousTick, rangeSize, enableDualSpeed, fastTicksPerSecThreshold) {
        var lastVibratedTick = round(continuousTick.value).toInt()
        var lastHapticMs = 0L
        snapshotFlow { round(continuousTick.value).toInt() }.collect { currentTickInt ->
            if (currentTickInt != lastVibratedTick) {
                if (Math.floorMod(currentTickInt, rangeSize) == Math.floorMod(lastVibratedTick, rangeSize)) {
                    lastVibratedTick = currentTickInt
                    return@collect
                }
                val currentSpeedTicks = abs(continuousTick.velocity)
                val isFastStride = enableDualSpeed && isFastStepMode &&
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

    // Sync external target updates (e.g. +15m, +1h, +4h, Now, or 4-digit direct commit).
    // Computes shortest modular delta from lastSyncedValue so rapid multi-taps accumulate monotonically.
    LaunchedEffect(sessionKey, value, isReducedMotion) {
        if (isDraggingOrFlinging) return@LaunchedEffect
        val normalizedTarget = Math.floorMod(value, rangeSize)
        if (normalizedTarget == lastSyncedValue) {
            return@LaunchedEffect
        }
        val delta = computeShortestModularDelta(
            fromValue = lastSyncedValue,
            toValue = normalizedTarget,
            rangeSize = rangeSize,
        )

        // If external change jumped straight without intermediate frames, anchor logicalTargetTick safely
        if (abs(logicalTargetTick - continuousTick.value) > rangeSize * 1.5f) {
            logicalTargetTick = round(continuousTick.value)
        }
        logicalTargetTick += delta
        lastSyncedValue = normalizedTarget
        isFastStepMode = false

        animJob?.cancel()
        val myGen = ++activeAnimGen
        if (isReducedMotion) {
            continuousTick.snapTo(normalizedTarget.toFloat())
            logicalTargetTick = normalizedTarget.toFloat()
        } else {
            val targetSnapshot = logicalTargetTick
            animJob = scope.launch {
                continuousTick.animateTo(
                    targetValue = targetSnapshot,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = 360f,
                        visibilityThreshold = 0.002f
                    )
                )
                if (activeAnimGen == myGen) {
                    val settledMod = Math.floorMod(round(continuousTick.value).toInt(), rangeSize)
                    if (abs(continuousTick.value - settledMod) > 0.5f) {
                        continuousTick.snapTo(settledMod.toFloat())
                        logicalTargetTick = settledMod.toFloat()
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
                while (currentCoroutineContext().isActive) {
                    val down = awaitPointerEventScope {
                        awaitFirstDown(requireUnconsumed = false)
                    }
                    animJob?.cancel()
                    val dragGen = ++activeAnimGen
                    isDraggingOrFlinging = true
                    isFastStepMode = false
                    logicalTargetTick = continuousTick.value

                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    var totalDragPx = 0f
                    var exceededSlop = false
                    var pointerCancelled = false
                    var lastY = down.position.y
                    var lastUptimeMs = down.uptimeMillis
                    var emaSpeedPxPerSec = 0f
                    var runningTick = continuousTick.value

                    try {
                        while (currentCoroutineContext().isActive) {
                            val change = awaitPointerEventScope {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val matched = event.changes.firstOrNull { it.id == down.id }
                                if (matched != null && matched.pressed) {
                                    val stepDy = matched.position.y - lastY
                                    if (!exceededSlop && totalDragPx + abs(stepDy) > slop) {
                                        exceededSlop = true
                                    }
                                    if (exceededSlop) {
                                        matched.consume()
                                    }
                                }
                                matched
                            }
                            if (change == null) {
                                pointerCancelled = true
                                break
                            }
                            if (!change.pressed) {
                                break
                            }
                            val dy = change.position.y - lastY
                            val dtMs = (change.uptimeMillis - lastUptimeMs).coerceAtLeast(1L)
                            lastY = change.position.y
                            lastUptimeMs = change.uptimeMillis
                            totalDragPx += abs(dy)
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (exceededSlop) {
                                val instSpeed = abs(dy) * 1000f / dtMs
                                emaSpeedPxPerSec = emaSpeedPxPerSec * 0.65f + instSpeed * 0.35f
                                val isFastDrag = enableDualSpeed &&
                                    emaSpeedPxPerSec >= fastThresholdPxPerSec
                                isFastStepMode = isFastDrag
                                val stepMultiplier = if (isFastDrag) 5f else 1f
                                runningTick += (-dy / rowStepPx) * stepMultiplier
                                // 離開 awaitPointerEventScope 後直接於外層手勢協程呼叫 snapTo，零短命協程配置
                                continuousTick.snapTo(runningTick)
                            }
                        }
                    } catch (ce: CancellationException) {
                        if (activeAnimGen == dragGen) {
                            isFastStepMode = false
                            isDraggingOrFlinging = false
                        }
                        throw ce
                    }

                    if (pointerCancelled) {
                        val settledMod = Math.floorMod(round(continuousTick.value).toInt(), rangeSize)
                        continuousTick.snapTo(settledMod.toFloat())
                        lastSyncedValue = settledMod
                        logicalTargetTick = settledMod.toFloat()
                        currentOnValueSettled(settledMod)
                        if (activeAnimGen == dragGen) {
                            isFastStepMode = false
                            isDraggingOrFlinging = false
                        }
                    } else if (!exceededSlop) {
                        isFastStepMode = false
                        val relY = down.position.y - (size.height * 0.5f)
                        if (abs(relY) <= rowStepPx * 0.72f) {
                            val settledMod = Math.floorMod(round(continuousTick.value).toInt(), rangeSize)
                            continuousTick.snapTo(settledMod.toFloat())
                            lastSyncedValue = settledMod
                            logicalTargetTick = settledMod.toFloat()
                            currentOnValueSettled(settledMod)
                            if (activeAnimGen == dragGen) {
                                isDraggingOrFlinging = false
                            }
                            currentOnCenterTap()
                        } else {
                            val rowDelta = (relY / rowStepPx).roundToInt().coerceIn(-2, 2)
                            val targetTick = round(continuousTick.value) + rowDelta
                            val myGen = ++activeAnimGen
                            animJob = scope.launch {
                                try {
                                    if (isReducedMotion) {
                                        continuousTick.snapTo(targetTick)
                                    } else {
                                        continuousTick.animateTo(
                                            targetValue = targetTick,
                                            animationSpec = spring(
                                                dampingRatio = 0.78f,
                                                stiffness = 360f,
                                                visibilityThreshold = 0.002f
                                            )
                                        )
                                    }
                                    if (activeAnimGen == myGen) {
                                        val settledMod = Math.floorMod(
                                            round(continuousTick.value).toInt(),
                                            rangeSize
                                        )
                                        continuousTick.snapTo(settledMod.toFloat())
                                        lastSyncedValue = settledMod
                                        logicalTargetTick = settledMod.toFloat()
                                        currentOnValueSettled(settledMod)
                                    }
                                } finally {
                                    if (activeAnimGen == myGen) {
                                        isFastStepMode = false
                                        isDraggingOrFlinging = false
                                    }
                                }
                            }
                        }
                    } else {
                        val releaseVelocityYPx = -velocityTracker.calculateVelocity().y
                        val isFastFling = enableDualSpeed &&
                            abs(releaseVelocityYPx) >= fastThresholdPxPerSec
                        isFastStepMode = isFastFling
                        val speedMultiplier = if (isFastFling) 5f else 1f
                        val maxVelocityTicks = if (isFastFling) 120f else 55f
                        val velocityTicksPerSec = ((releaseVelocityYPx / rowStepPx) * speedMultiplier)
                            .coerceIn(-maxVelocityTicks, maxVelocityTicks)
                        val myGen = ++activeAnimGen
                        animJob = scope.launch {
                            try {
                                if (isReducedMotion) {
                                    continuousTick.snapTo(round(continuousTick.value))
                                } else {
                                    if (abs(velocityTicksPerSec) > 1.8f) {
                                        val decay = exponentialDecay<Float>(
                                            frictionMultiplier = if (isFastFling) 2.0f else 2.6f
                                        )
                                        continuousTick.animateDecay(velocityTicksPerSec, decay)
                                    }
                                    isFastStepMode = false
                                    val nearestTick = round(continuousTick.value)
                                    continuousTick.animateTo(
                                        targetValue = nearestTick,
                                        initialVelocity = if (abs(velocityTicksPerSec) <= 1.8f) {
                                            velocityTicksPerSec
                                        } else {
                                            0f
                                        },
                                        animationSpec = spring(
                                            dampingRatio = 0.78f,
                                            stiffness = 360f,
                                            visibilityThreshold = 0.002f
                                        )
                                    )
                                }
                                if (activeAnimGen == myGen) {
                                    val settledMod = Math.floorMod(
                                        round(continuousTick.value).toInt(),
                                        rangeSize
                                    )
                                    continuousTick.snapTo(settledMod.toFloat())
                                    lastSyncedValue = settledMod
                                    logicalTargetTick = settledMod.toFloat()
                                    currentOnValueSettled(settledMod)
                                }
                            } finally {
                                if (activeAnimGen == myGen) {
                                    isFastStepMode = false
                                    isDraggingOrFlinging = false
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
                        val tick = continuousTick.value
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
                        val tick = continuousTick.value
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
