package com.example.totalcheck.ui.main.reminder

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

/**
 * 8 段非線性等距延後刻度（分鐘），對應軌道上均勻分佈的 0..7 索引位置。
 * 預設停留於索引 2（+15 分鐘），開啟浮層時不自動觸發延後。
 */
internal val SNOOZE_STOPS = intArrayOf(5, 10, 15, 20, 30, 40, 50, 60)
internal const val DEFAULT_STOP_INDEX = 2

@Composable
internal fun SnoozeSliderTrack(
    sliderPosAnim: Animatable<Float, AnimationVector1D>,
    thumbScaleAnim: Animatable<Float, AnimationVector1D>,
    cancelBlendAnim: Animatable<Float, AnimationVector1D>,
    thumbRadiusPx: Float,
    isClosingProvider: () -> Boolean,
    activeStopIndexProvider: () -> Int,
    isCancelArmedProvider: () -> Boolean,
    onActiveStopIndexChange: (Int) -> Unit,
    onCancelArmedChange: (Boolean) -> Unit,
    onCommitStop: (targetIndex: Int, initialVelocityStopsPerSec: Float) -> Unit,
    sliderCd: String,
    stateDesc: String,
    a11yActions: List<CustomAccessibilityAction>,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val trackPrimary = colorScheme.primary
    val trackMuted = colorScheme.outlineVariant
    val trackBg = colorScheme.surfaceContainerHighest
    val onPrimaryDot = colorScheme.onPrimary
    val onSurfaceMutedDot = colorScheme.onSurfaceVariant
    val thumbSurface = colorScheme.surfaceContainerHigh

    val trackHeightDp = 12.dp
    val cancelThresholdPx = with(density) { 64.dp.toPx() }

    val currentIsClosingProvider by rememberUpdatedState(isClosingProvider)
    val currentActiveStopIndexProvider by rememberUpdatedState(activeStopIndexProvider)
    val currentIsCancelArmedProvider by rememberUpdatedState(isCancelArmedProvider)
    val currentOnActiveStopIndexChange by rememberUpdatedState(onActiveStopIndexChange)
    val currentOnCancelArmedChange by rememberUpdatedState(onCancelArmedChange)
    val currentOnCommitStop by rememberUpdatedState(onCommitStop)

    // ─── 零重組單手水平刻度滑軌（放手即確認 + 垂直滑出 >64.dp 取消安全閥） ───
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .testTag("snooze_slider_track")
            .semantics {
                contentDescription = sliderCd
                stateDescription = stateDesc
                customActions = a11yActions
            }
            .pointerInput(Unit) {
                val maxStopIndex = SNOOZE_STOPS.lastIndex
                val maxStopFloat = maxStopIndex.toFloat()

                // 採外層協程迴圈穿插單步 awaitPointerEventScope，
                // 拖曳期間直接呼叫 snapTo，避免每次指標移動配置短命協程物件。
                while (currentCoroutineContext().isActive) {
                    val down = awaitPointerEventScope {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        if (!currentIsClosingProvider()) {
                            firstDown.consume()
                        }
                        firstDown
                    }
                    if (currentIsClosingProvider()) continue

                    val usableWidth = (size.width - thumbRadiusPx * 2f).coerceAtLeast(1f)
                    val trackCenterY = size.height / 2f
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    fun xToStopFloat(x: Float): Float {
                        val fraction = ((x - thumbRadiusPx) / usableWidth).coerceIn(0f, 1f)
                        return fraction * maxStopFloat
                    }

                    val initialPos = xToStopFloat(down.position.x)
                    val initialIdx = initialPos.roundToInt().coerceIn(0, maxStopIndex)
                    currentOnCancelArmedChange(false)
                    cancelBlendAnim.snapTo(0f)
                    sliderPosAnim.snapTo(initialPos)
                    scope.launch {
                        thumbScaleAnim.animateTo(
                            targetValue = 1.16f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = 600f
                            )
                        )
                    }
                    if (initialIdx != currentActiveStopIndexProvider()) {
                        currentOnActiveStopIndexChange(initialIdx)
                        tactileHaptics.performWheelTick()
                    }

                    var pointerId = down.id
                    var cancelledBySystem = false

                    while (currentCoroutineContext().isActive) {
                        val change = awaitPointerEventScope {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val matched = event.changes.firstOrNull { it.id == pointerId }
                                ?: event.changes.firstOrNull()
                            matched?.consume()
                            matched
                        }
                        if (change == null) {
                            cancelledBySystem = true
                            break
                        }
                        pointerId = change.id

                        if (!change.pressed) {
                            break
                        }

                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        val verticalDist = abs(change.position.y - trackCenterY)
                        val nowCancelArmed = verticalDist > cancelThresholdPx
                        if (nowCancelArmed != currentIsCancelArmedProvider()) {
                            currentOnCancelArmedChange(nowCancelArmed)
                            tactileHaptics.performWheelTick()
                            scope.launch {
                                cancelBlendAnim.animateTo(
                                    targetValue = if (nowCancelArmed) 1f else 0f,
                                    animationSpec = tween(durationMillis = 120)
                                )
                            }
                        }

                        if (!nowCancelArmed) {
                            val nextPos = xToStopFloat(change.position.x)
                            val nextIdx = nextPos.roundToInt().coerceIn(0, maxStopIndex)
                            sliderPosAnim.snapTo(nextPos)
                            if (nextIdx != currentActiveStopIndexProvider()) {
                                currentOnActiveStopIndexChange(nextIdx)
                                tactileHaptics.performWheelTick()
                            }
                        }
                    }

                    if (cancelledBySystem) {
                        currentOnCancelArmedChange(false)
                        val restoreStop = currentActiveStopIndexProvider().toFloat()
                        scope.launch {
                            cancelBlendAnim.animateTo(0f, tween(140))
                            thumbScaleAnim.animateTo(1f, spring(0.8f, 420f))
                            sliderPosAnim.animateTo(
                                restoreStop,
                                spring(dampingRatio = 0.78f, stiffness = 360f)
                            )
                        }
                    } else if (currentIsCancelArmedProvider()) {
                        // 垂直拉離超過 64.dp 放手：觸發安全取消閥，平滑彈回預設刻度且不排程、不關閉
                        currentOnCancelArmedChange(false)
                        currentOnActiveStopIndexChange(DEFAULT_STOP_INDEX)
                        scope.launch {
                            cancelBlendAnim.animateTo(0f, tween(140))
                            thumbScaleAnim.animateTo(1f, spring(0.8f, 420f))
                            sliderPosAnim.animateTo(
                                targetValue = DEFAULT_STOP_INDEX.toFloat(),
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = 360f
                                )
                            )
                        }
                    } else {
                        // 放手即確認：計算水平慣性並執行 Velocity-Based Snap
                        val velocityPxPerSec = runCatching {
                            velocityTracker.calculateVelocity().x
                        }.getOrDefault(0f)
                        val stopsPerSec = (velocityPxPerSec / usableWidth) * maxStopFloat
                        val currentPos = sliderPosAnim.value
                        val nearestStop = currentPos.roundToInt().coerceIn(0, maxStopIndex)
                        val projected = (currentPos + stopsPerSec * 0.055f)
                            .roundToInt()
                            .coerceIn(
                                (nearestStop - 1).coerceAtLeast(0),
                                (nearestStop + 1).coerceAtMost(maxStopIndex)
                            )
                        currentOnCommitStop(projected, stopsPerSec)
                    }
                }
            }
            .drawBehind {
                val maxStopFloat = SNOOZE_STOPS.lastIndex.toFloat()
                val startX = thumbRadiusPx
                val endX = (size.width - thumbRadiusPx).coerceAtLeast(startX + 1f)
                val usableW = endX - startX
                val centerY = size.height / 2f
                val trackH = trackHeightDp.toPx()
                val trackTop = centerY - trackH / 2f
                val trackCorner = CornerRadius(trackH / 2f, trackH / 2f)

                val pos = sliderPosAnim.value.coerceIn(0f, maxStopFloat)
                val cancelT = cancelBlendAnim.value.coerceIn(0f, 1f)
                val thumbScale = thumbScaleAnim.value
                val activeColor = lerp(trackPrimary, trackMuted, cancelT)
                val thumbX = startX + (pos / maxStopFloat) * usableW

                // 1. 軌道底槽（全寬圓角膠囊）
                drawRoundRect(
                    color = trackBg,
                    topLeft = Offset(startX - trackH / 2f, trackTop),
                    size = Size(usableW + trackH, trackH),
                    cornerRadius = trackCorner
                )

                // 2. 已選進度段
                val fillWidth = (thumbX - (startX - trackH / 2f)).coerceAtLeast(trackH)
                drawRoundRect(
                    color = activeColor.copy(alpha = 1f - cancelT * 0.35f),
                    topLeft = Offset(startX - trackH / 2f, trackTop),
                    size = Size(fillWidth, trackH),
                    cornerRadius = trackCorner
                )

                // 3. 八段軌道刻度點（主刻度 0, 2, 4, 7 略大，輔助刻度 1, 3, 5, 6 細點）
                for (i in SNOOZE_STOPS.indices) {
                    val tickX = startX + (i / maxStopFloat) * usableW
                    val isMajor = i == 0 || i == 2 || i == 4 || i == 7
                    val radius = if (isMajor) 2.6.dp.toPx() else 1.7.dp.toPx()
                    val isBeforeThumb = tickX <= thumbX
                    val dotColor = if (isBeforeThumb) {
                        onPrimaryDot.copy(alpha = (1f - cancelT * 0.5f) * 0.62f)
                    } else {
                        onSurfaceMutedDot.copy(alpha = if (isMajor) 0.42f else 0.24f)
                    }
                    drawCircle(
                        color = dotColor,
                        radius = radius,
                        center = Offset(tickX, centerY)
                    )
                }

                // 4. 拖曳拇指（按壓外暈 + 實心外環 + 中心高光）
                val baseThumbR = 12.5.dp.toPx() * thumbScale
                if (thumbScale > 1.02f) {
                    drawCircle(
                        color = activeColor.copy(alpha = 0.20f * (1f - cancelT * 0.5f)),
                        radius = baseThumbR + 6.dp.toPx(),
                        center = Offset(thumbX, centerY)
                    )
                }
                drawCircle(
                    color = activeColor,
                    radius = baseThumbR,
                    center = Offset(thumbX, centerY)
                )
                drawCircle(
                    color = thumbSurface,
                    radius = baseThumbR * 0.50f,
                    center = Offset(thumbX, centerY)
                )
            }
    )
}

@Composable
internal fun SnoozeScaleLabelsRow(
    activeStopIndex: Int,
    isCancelArmed: Boolean,
    horizontalInsetPx: Float,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val label5m = stringResource(R.string.snooze_stop_5m)
    val label15m = stringResource(R.string.snooze_stop_15m)
    val label30m = stringResource(R.string.snooze_stop_30m)
    val label1h = stringResource(R.string.snooze_stop_1h)

    Layout(
        modifier = modifier,
        content = {
            for (i in SNOOZE_STOPS.indices) {
                val majorLabel = when (i) {
                    0 -> label5m
                    2 -> label15m
                    4 -> label30m
                    7 -> label1h
                    else -> null
                }
                val isSelected = i == activeStopIndex && !isCancelArmed
                if (majorLabel != null) {
                    Text(
                        text = majorLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isSelected) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
                        },
                        maxLines = 1
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 5.dp else 3.dp)
                            .background(
                                color = if (isSelected) {
                                    colorScheme.primary
                                } else {
                                    colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                                },
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val maxHeight = placeables.maxOfOrNull { it.height } ?: 0
        val totalWidth = constraints.maxWidth
        val maxIdx = (placeables.size - 1).coerceAtLeast(1)
        val usableWidth = (totalWidth - horizontalInsetPx * 2f).coerceAtLeast(1f)

        layout(totalWidth, maxHeight) {
            placeables.forEachIndexed { index, placeable ->
                val centerX = horizontalInsetPx + (index.toFloat() / maxIdx) * usableWidth
                val rawX = (centerX - placeable.width / 2f).roundToInt()
                val clampedX = rawX.coerceIn(0, (totalWidth - placeable.width).coerceAtLeast(0))
                val y = (maxHeight - placeable.height) / 2
                placeable.placeRelative(clampedX, y)
            }
        }
    }
}
