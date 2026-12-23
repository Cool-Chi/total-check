package com.example.totalcheck.ui.main.infocard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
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

internal enum class SettingsPanelPhase {
    COLLAPSED,
    EXPANDING,
    OPEN,
    COLLAPSING
}

/**
 * UI-11 清單資訊卡之蓄力長按手勢與單軸展開／收合狀態機（嚴守 ADR-006 1:1 零重組高度推移）。
 *
 * - 使用非 Snapshot `BooleanArray(1)` 紀錄子動作鈕按壓狀態，消除點擊篩選／提醒／改名／刪除／重置鈕時觸發整張資訊卡重組。
 */
@Stable
internal class InfoCardHoldExpandState(defaultBaseCardHeightPx: Int) {
    private val childActionButtonPressedFlag = BooleanArray(1)

    var isChildActionButtonPressed: Boolean
        get() = childActionButtonPressedFlag[0]
        set(value) {
            childActionButtonPressedFlag[0] = value
        }

    var settingsPhase by mutableStateOf(SettingsPanelPhase.COLLAPSED)
    var isSettingsContentMounted by mutableStateOf(false)
    var lastSettingsCardIndex by mutableIntStateOf(0)
    var openedFromHoldCharge by mutableStateOf(false)

    val baseCardHeightPxHolder = IntArray(1) { defaultBaseCardHeightPx }
    val transitionProgressAnim = Animatable(0f)
    val holdChargeAnim = Animatable(0f)

    val isSettingsPanelActive: Boolean
        get() = settingsPhase != SettingsPanelPhase.COLLAPSED

    val isSettingsInteractionOpen: Boolean
        get() = settingsPhase == SettingsPanelPhase.EXPANDING || settingsPhase == SettingsPanelPhase.OPEN

    fun openSettingsPanel(fromHold: Boolean) {
        if (settingsPhase == SettingsPanelPhase.COLLAPSED || settingsPhase == SettingsPanelPhase.COLLAPSING) {
            openedFromHoldCharge = fromHold
            settingsPhase = SettingsPanelPhase.EXPANDING
        }
    }

    fun closeSettingsPanel(
        keyboardController: SoftwareKeyboardController?,
        focusManager: FocusManager
    ) {
        keyboardController?.hide()
        focusManager.clearFocus()
        openedFromHoldCharge = false
        if (settingsPhase == SettingsPanelPhase.EXPANDING || settingsPhase == SettingsPanelPhase.OPEN) {
            settingsPhase = SettingsPanelPhase.COLLAPSING
        }
    }

    fun computeBorderBlueProgress(): Float {
        val expandP = transitionProgressAnim.value.coerceIn(0f, 1f)
        val chargeP = holdChargeAnim.value.coerceIn(0f, 1f)
        return when (settingsPhase) {
            SettingsPanelPhase.OPEN -> 1f
            SettingsPanelPhase.EXPANDING -> if (openedFromHoldCharge) 1f else expandP
            SettingsPanelPhase.COLLAPSING -> expandP
            SettingsPanelPhase.COLLAPSED -> chargeP
        }
    }
}

@Composable
internal fun rememberInfoCardHoldExpandState(
    isReducedMotion: Boolean,
    onSettingsPanelOpenChanged: (Boolean) -> Unit
): InfoCardHoldExpandState {
    val density = LocalDensity.current
    val defaultBaseHeightPx = with(density) { 126.dp.roundToPx() }
    val state = remember { InfoCardHoldExpandState(defaultBaseHeightPx) }
    val currentOnSettingsPanelOpenChanged by rememberUpdatedState(onSettingsPanelOpenChanged)

    val openExpandSpring = remember {
        spring<Float>(
            dampingRatio = 0.86f,
            stiffness = 270f,
            visibilityThreshold = 0.0005f
        )
    }
    val closeCollapseSpring = remember {
        spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 310f,
            visibilityThreshold = 0.0005f
        )
    }
    val holdReleaseSpring = remember {
        spring<Float>(
            dampingRatio = 0.72f,
            stiffness = 420f,
            visibilityThreshold = 0.001f
        )
    }

    LaunchedEffect(state.isSettingsPanelActive) {
        currentOnSettingsPanelOpenChanged(state.isSettingsPanelActive)
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnSettingsPanelOpenChanged(false)
        }
    }

    LaunchedEffect(state.settingsPhase, isReducedMotion) {
        when (state.settingsPhase) {
            SettingsPanelPhase.COLLAPSED -> {
                state.isSettingsContentMounted = false
                state.openedFromHoldCharge = false
                state.transitionProgressAnim.snapTo(0f)
            }

            SettingsPanelPhase.EXPANDING -> {
                state.isSettingsContentMounted = true
                if (isReducedMotion) {
                    state.holdChargeAnim.snapTo(0f)
                    state.transitionProgressAnim.snapTo(1f)
                    state.settingsPhase = SettingsPanelPhase.OPEN
                } else {
                    coroutineScope {
                        launch {
                            if (state.holdChargeAnim.value > 0.001f) {
                                state.holdChargeAnim.animateTo(0f, animationSpec = holdReleaseSpring)
                            } else {
                                state.holdChargeAnim.snapTo(0f)
                            }
                        }
                        state.transitionProgressAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = openExpandSpring
                        )
                    }
                    state.settingsPhase = SettingsPanelPhase.OPEN
                }
            }

            SettingsPanelPhase.OPEN -> {
                state.isSettingsContentMounted = true
                state.holdChargeAnim.snapTo(0f)
                state.transitionProgressAnim.snapTo(1f)
            }

            SettingsPanelPhase.COLLAPSING -> {
                state.openedFromHoldCharge = false
                state.holdChargeAnim.snapTo(0f)
                if (isReducedMotion) {
                    state.transitionProgressAnim.snapTo(0f)
                    state.isSettingsContentMounted = false
                    state.settingsPhase = SettingsPanelPhase.COLLAPSED
                } else {
                    // 關閉時不需持續震動，單一連續軸直接鏡像平滑收合（外框、關閉鈕與卡片同步收回，無凍結延遲）
                    state.transitionProgressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = closeCollapseSpring
                    )
                    state.transitionProgressAnim.snapTo(0f)
                    state.isSettingsContentMounted = false
                    state.settingsPhase = SettingsPanelPhase.COLLAPSED
                }
            }
        }
    }

    return state
}

internal fun Modifier.infoCardExpandHeightLayout(
    state: InfoCardHoldExpandState,
    minNaturalCardHeightPx: Int,
    extraExpandedHeightPx: Int
): Modifier = layout { measurable, constraints ->
    val p = state.transitionProgressAnim.value.coerceAtLeast(0f)
    if (!state.isSettingsPanelActive && p <= 0.0005f) {
        val placeable = measurable.measure(constraints)
        if (placeable.height >= minNaturalCardHeightPx) {
            state.baseCardHeightPxHolder[0] = placeable.height
        }
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    } else {
        val baseHeight = state.baseCardHeightPxHolder[0].coerceAtLeast(minNaturalCardHeightPx)
        val targetHeight = (baseHeight + (baseHeight + extraExpandedHeightPx) * p)
            .roundToInt()
            .coerceAtLeast(1)
        val clampedHeight = targetHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
        val placeable = measurable.measure(
            constraints.copy(minHeight = clampedHeight, maxHeight = clampedHeight)
        )
        layout(placeable.width, clampedHeight) {
            placeable.placeRelative(0, 0)
        }
    }
}

internal fun Modifier.infoCardHoldExpandGesture(
    state: InfoCardHoldExpandState,
    isReducedMotion: Boolean,
    viewConfig: ViewConfiguration,
    scope: CoroutineScope,
    tactileHaptics: TactileHaptics
): Modifier = pointerInput(state.isSettingsPanelActive, isReducedMotion) {
    if (state.isSettingsPanelActive) return@pointerInput
    val touchSlop = viewConfig.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var cancelled = false
        var fired = false
        var rewindStarted = false
        var holdJob: Job? = null

        fun cancelHoldAndRewind() {
            if (fired || cancelled) return
            cancelled = true
            holdJob?.cancel()
            if (!rewindStarted) {
                rewindStarted = true
                scope.launch {
                    if (state.holdChargeAnim.value > 0.001f) {
                        state.holdChargeAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                        )
                    } else {
                        state.holdChargeAnim.snapTo(0f)
                    }
                }
            }
        }

        holdJob = scope.launch {
            delay(80L)
            if (cancelled || state.isChildActionButtonPressed || state.isSettingsPanelActive) {
                return@launch
            }
            if (isReducedMotion) {
                delay(300L)
                if (!cancelled && !state.isChildActionButtonPressed && !state.isSettingsPanelActive) {
                    fired = true
                    tactileHaptics.performHoldChargeComplete()
                    state.openSettingsPanel(true)
                }
                return@launch
            }
            coroutineScope {
                val hapticJob = launch {
                    while (isActive && !cancelled && !fired) {
                        val p = state.holdChargeAnim.value.coerceIn(0f, 1f)
                        tactileHaptics.performHoldChargePulse(p)
                        val intervalMs = lerp(72f, 34f, p).toLong().coerceAtLeast(30L)
                        delay(intervalMs)
                    }
                }
                state.holdChargeAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = LinearEasing)
                )
                hapticJob.cancel()
            }
            if (!cancelled && !state.isChildActionButtonPressed && !state.isSettingsPanelActive) {
                fired = true
                tactileHaptics.performHoldChargeComplete()
                state.openSettingsPanel(true)
            }
        }

        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed || state.isChildActionButtonPressed) {
                    cancelHoldAndRewind()
                    break
                }
                if (fired) {
                    change.consume()
                }
                val dist = hypot(
                    change.position.x - down.position.x,
                    change.position.y - down.position.y
                )
                if (dist > touchSlop) {
                    cancelHoldAndRewind()
                    break
                }
                if (!change.pressed) {
                    cancelHoldAndRewind()
                    break
                }
            }
        } finally {
            holdJob.cancel()
            if (!fired) {
                cancelHoldAndRewind()
            }
        }
    }
}
