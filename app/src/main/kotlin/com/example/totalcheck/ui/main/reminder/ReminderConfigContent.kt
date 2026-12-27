package com.example.totalcheck.ui.main.reminder

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * M9 - Part 2 flat, zero-nested-containers Smart Reminder configuration body.
 *
 * Designed to live directly inside [ScopedModalHost]'s single outer Surface:
 * - Block A: 3D Tactile Drum Wheel (00..23 / 00..59) + tap-to-4-digit keyboard input
 * - Block B: Cumulative relative quick-add chips (+15m / +1h / +4h / ↺ Now)
 * - Block C: 4-state LiquidTabBar (Weekdays / Weekends / Daily / Specific Date) +
 *   staggered bulk-selection weekday circle row (mutually exclusive with Specific Date)
 * - Block D: Borderless single-line smart filter switch with 2.dp vertical Ripple Feedback
 * - Block E: Edit-only Delete Reminder pill button (no test notification button)
 */
@Composable
internal fun ReminderConfigBody(
    sessionKey: Int,
    selectedHour: Int,
    selectedMinute: Int,
    repeatMask: Int,
    onlyIfUnchecked: Boolean,
    hasExistingReminder: Boolean,
    onlyIfUncheckedTitle: String,
    isDirectInputMode: Boolean,
    smartTimeState: SmartTimeInputState,
    invalidShakeSignal: Int,
    primaryFocus: FocusRequester,
    activeCancelSignal: Int,
    systemImeHideSignal: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    onSmartTimeStateChange: (SmartTimeInputState) -> Unit,
    onRepeatMaskChange: (Int) -> Unit,
    onOnlyIfUncheckedChange: (Boolean) -> Unit,
    onEnterDirectInput: () -> Unit,
    onExitDirectInput: (imeWasFocusLost: Boolean) -> Unit,
    onDirectInputFocusChanged: (Boolean) -> Unit,
    onDeleteExisting: () -> Unit,
    modifier: Modifier = Modifier,
    isAutoRestoreMode: Boolean = false,
    selectedTargetDateEpochDay: Long? = null,
    onTargetDateEpochDayChange: (Long?) -> Unit = {},
    onOpenDatePicker: () -> Unit = {},
    showLiveUpdateSection: Boolean = false,
    liveUpdateEnabled: Boolean = false,
    windowEndHour: Int = 0,
    windowEndMinute: Int = 0,
    isEndTimeExpanded: Boolean = false,
    isEndDirectInputMode: Boolean = false,
    endSmartTimeState: SmartTimeInputState = SmartTimeInputState(),
    endInvalidShakeSignal: Int = 0,
    onToggleLiveUpdate: (Boolean) -> Unit = {},
    onToggleEndTimeExpanded: () -> Unit = {},
    onWindowEndHourChange: (Int) -> Unit = {},
    onWindowEndMinuteChange: (Int) -> Unit = {},
    onEndSmartTimeStateChange: (SmartTimeInputState) -> Unit = {},
    onEnterEndDirectInput: () -> Unit = {},
    onExitEndDirectInput: (imeWasFocusLost: Boolean) -> Unit = {},
    onEndDirectInputFocusChanged: (Boolean) -> Unit = {},
    showLiveEmojiPicker: Boolean = false,
    liveIconEmoji: String? = null,
    onLiveIconEmojiChange: (String?) -> Unit = {},
    onEmojiInputFocusChanged: (Boolean) -> Unit = {},
    onLiveHourTick: (Int) -> Unit = {},
    onLiveMinuteTick: (Int) -> Unit = {},
    onLiveWindowEndHourTick: (Int) -> Unit = {},
    onLiveWindowEndMinuteTick: (Int) -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    var directInputErrorHint by remember(sessionKey) { mutableStateOf(false) }
    var preInputHour by remember(sessionKey) { mutableIntStateOf(selectedHour) }
    var preInputMinute by remember(sessionKey) { mutableIntStateOf(selectedMinute) }
    val shakeOffsetPx = remember(sessionKey) { Animatable(0f) }
    var shakeJob by remember(sessionKey) { mutableStateOf<Job?>(null) }

    val currentHour by rememberUpdatedState(selectedHour)
    val currentMinute by rememberUpdatedState(selectedMinute)
    val currentIsDirectInput by rememberUpdatedState(isDirectInputMode)
    val currentSmartTimeState by rememberUpdatedState(smartTimeState)

    fun triggerInvalidSlotShake() {
        tactileHaptics.performErrorShake()
        directInputErrorHint = true
        if (!isReducedMotion) {
            shakeJob?.cancel()
            shakeJob = scope.launch {
                val amp = with(density) { 4.dp.toPx() }
                shakeOffsetPx.snapTo(0f)
                val keyOffsets = listOf(-amp, amp, -amp * 0.65f, amp * 0.65f, -amp * 0.25f, 0f)
                keyOffsets.forEach { target ->
                    shakeOffsetPx.animateTo(
                        targetValue = target,
                        animationSpec = tween(durationMillis = 36, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    LaunchedEffect(invalidShakeSignal) {
        if (invalidShakeSignal > 0 && currentIsDirectInput) {
            triggerInvalidSlotShake()
        }
    }

    fun tryCommitSmartState(candidate: SmartTimeInputState, allowEmptyFallback: Boolean) {
        if (!candidate.hasAnyDigit) {
            if (allowEmptyFallback) {
                directInputErrorHint = false
                onExitDirectInput(false)
            }
            return
        }
        val resolved = resolveSmartTime(candidate)
        if (resolved != null) {
            directInputErrorHint = false
            onSmartTimeStateChange(SmartTimeInputState())
            onHourChange(resolved.first)
            onMinuteChange(resolved.second)
            onExitDirectInput(false)
        } else {
            triggerInvalidSlotShake()
        }
    }

    // Auto-apply 120ms after all 4 slots are filled so the user briefly sees the final complete time
    LaunchedEffect(smartTimeState.isComplete, isDirectInputMode) {
        if (isDirectInputMode && smartTimeState.isComplete) {
            delay(120L)
            val latest = currentSmartTimeState
            if (currentIsDirectInput && latest.isComplete) {
                tryCommitSmartState(latest, allowEmptyFallback = false)
            }
        }
    }

    // Active cancel from scrim tap or Back button: revert to pre-edit time and return to 3D wheel.
    LaunchedEffect(activeCancelSignal) {
        if (activeCancelSignal > 0 && currentIsDirectInput) {
            onSmartTimeStateChange(SmartTimeInputState())
            directInputErrorHint = false
            onHourChange(preInputHour)
            onMinuteChange(preInputMinute)
            onExitDirectInput(true)
        }
    }

    // System IME dismissed (e.g. keyboard minimize arrow): auto left-pad valid partial input or revert.
    LaunchedEffect(systemImeHideSignal) {
        if (systemImeHideSignal > 0 && currentIsDirectInput) {
            val resolved = resolveSmartTime(currentSmartTimeState)
            if (resolved != null) {
                onHourChange(resolved.first)
                onMinuteChange(resolved.second)
            } else {
                onHourChange(preInputHour)
                onMinuteChange(preInputMinute)
            }
            onSmartTimeStateChange(SmartTimeInputState())
            directInputErrorHint = false
            onExitDirectInput(true)
        }
    }

    val openDirectInput: () -> Unit = {
        tactileHaptics.performUiClick()
        preInputHour = currentHour
        preInputMinute = currentMinute
        onSmartTimeStateChange(SmartTimeInputState())
        directInputErrorHint = false
        onEnterDirectInput()
    }

    val dismissDirectInputWithoutCommit: () -> Unit = {
        if (isDirectInputMode) {
            onSmartTimeStateChange(SmartTimeInputState())
            directInputErrorHint = false
            onExitDirectInput(false)
        }
    }

    val commitBeforeQuickAction: () -> Unit = {
        if (isDirectInputMode) {
            val resolved = resolveSmartTime(currentSmartTimeState)
            if (resolved != null) {
                onHourChange(resolved.first)
                onMinuteChange(resolved.second)
            }
            onSmartTimeStateChange(SmartTimeInputState())
            directInputErrorHint = false
            onExitDirectInput(false)
        }
    }

    // Block C staggered wave trigger (only on preset tab tap, not individual weekday circle clicks)
    var bulkPresetWaveKey by remember(sessionKey) { mutableIntStateOf(0) }
    var bulkPresetTriggeredAt by remember(sessionKey) { mutableLongStateOf(0L) }

    // Block D Ripple Feedback resonance offset shared with label and weekday circle row
    val resonanceOffsetPx = remember(sessionKey) { Animatable(0f) }

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        // ── Block A: 3D Tactile Drum Wheel <-> 4-Digit Direct Keyboard Input ──────────────
        AnimatedContent(
            targetState = isDirectInputMode,
            transitionSpec = {
                if (isReducedMotion) {
                    fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                } else {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = tween(200)))
                        .togetherWith(
                            fadeOut(tween(140)) + scaleOut(targetScale = 0.94f, animationSpec = tween(140))
                        )
                }
            },
            label = "reminder_wheel_input_transition"
        ) { directMode ->
            if (!directMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(WHEEL_HEIGHT),
                    contentAlignment = Alignment.Center
                ) {
                    val wheelSessionKey = sessionKey * 2 + if (isAutoRestoreMode) 1 else 0
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TactileDrumWheel(
                            sessionKey = wheelSessionKey,
                            value = selectedHour,
                            rangeSize = 24,
                            contentDescription = stringResource(R.string.cd_reminder_hour_wheel),
                            onValueSettled = onHourChange,
                            onCenterTap = openDirectInput,
                            onLiveTickChanged = onLiveHourTick,
                            modifier = Modifier.testTag("reminder_hour_wheel")
                        )
                        Text(
                            text = ":",
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontSize = 38.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = colorScheme.onSurface,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .graphicsLayer { translationY = -2.dp.toPx() }
                        )
                        TactileDrumWheel(
                            sessionKey = wheelSessionKey,
                            value = selectedMinute,
                            rangeSize = 60,
                            enableDualSpeed = true,
                            contentDescription = stringResource(R.string.cd_reminder_minute_wheel),
                            onValueSettled = onMinuteChange,
                            onCenterTap = openDirectInput,
                            onLiveTickChanged = onLiveMinuteTick,
                            modifier = Modifier.testTag("reminder_minute_wheel")
                        )
                    }
                }
            } else {
                SmartFourSlotTimeInput(
                    sessionKey = sessionKey,
                    state = smartTimeState,
                    placeholderTime = ReminderFormatter.formatTime(selectedHour, selectedMinute),
                    hasError = directInputErrorHint,
                    shakeOffsetPxProvider = { shakeOffsetPx.value },
                    focusRequester = primaryFocus,
                    onFocusChanged = onDirectInputFocusChanged,
                    onDigitTyped = { ch ->
                        val (nextState, rejected) = applySmartDigit(currentSmartTimeState, ch)
                        if (rejected) {
                            triggerInvalidSlotShake()
                        } else {
                            directInputErrorHint = false
                            tactileHaptics.performUiClick()
                            onSmartTimeStateChange(nextState)
                        }
                    },
                    onBackspace = {
                        directInputErrorHint = false
                        val nextState = applySmartBackspace(currentSmartTimeState)
                        if (nextState != currentSmartTimeState) {
                            tactileHaptics.performUiClick()
                            onSmartTimeStateChange(nextState)
                        }
                    },
                    onDone = {
                        tryCommitSmartState(currentSmartTimeState, allowEmptyFallback = true)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ── Block B: Quick Time Chips Row (UI-44) ──
        ReminderQuickTimeRow(
            isAutoRestoreMode = isAutoRestoreMode,
            isDirectInputMode = isDirectInputMode,
            selectedHour = selectedHour,
            selectedMinute = selectedMinute,
            onSelectAutoRestoreHour = { presetHour ->
                dismissDirectInputWithoutCommit()
                onHourChange(presetHour)
                onMinuteChange(0)
            },
            onAddRelativeMinutes = { deltaMinutes ->
                commitBeforeQuickAction()
                val total = ((currentHour * 60 + currentMinute) + deltaMinutes) % 1440
                val normalizedTotal = if (total < 0) total + 1440 else total
                onHourChange(normalizedTotal / 60)
                onMinuteChange(normalizedTotal % 60)
            },
            onSetNow = { hour, minute ->
                dismissDirectInputWithoutCommit()
                onHourChange(hour)
                onMinuteChange(minute)
            }
        )

        Spacer(modifier = Modifier.height(20.dp))

        // ── Block C: Four-State LiquidTabBar & Staggered Weekday Circles ──
        ReminderRepeatSection(
            repeatMask = repeatMask,
            selectedTargetDateEpochDay = selectedTargetDateEpochDay,
            bulkPresetWaveKey = bulkPresetWaveKey,
            bulkPresetTriggeredAt = bulkPresetTriggeredAt,
            resonanceOffsetPxProvider = { resonanceOffsetPx.value },
            onRepeatMaskChange = onRepeatMaskChange,
            onTargetDateEpochDayChange = onTargetDateEpochDayChange,
            onTriggerBulkPresetWave = { triggeredAt ->
                bulkPresetTriggeredAt = triggeredAt
                bulkPresetWaveKey++
            },
            onOpenDatePicker = {
                commitBeforeQuickAction()
                onOpenDatePicker()
            }
        )

        Spacer(modifier = Modifier.height(18.dp))

        // ── Block D & E: Smart Filter Switch / Auto-Restore Explanation + Edit-Only Delete ──
        ReminderFilterAndDeleteSection(
            isAutoRestoreMode = isAutoRestoreMode,
            onlyIfUnchecked = onlyIfUnchecked,
            onlyIfUncheckedTitle = onlyIfUncheckedTitle,
            hasExistingReminder = hasExistingReminder,
            resonanceOffsetPxProvider = { resonanceOffsetPx.value },
            onToggleOnlyIfUnchecked = { checked ->
                tactileHaptics.performUiToggle()
                onOnlyIfUncheckedChange(checked)
                if (!isReducedMotion) {
                    scope.launch {
                        val amplitudePx = with(density) { 2.dp.toPx() }
                        resonanceOffsetPx.animateTo(
                            targetValue = amplitudePx,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 880f)
                        )
                        resonanceOffsetPx.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f)
                        )
                    }
                }
            },
            onDeleteExisting = onDeleteExisting,
            liveWindowContent = {
                if (showLiveUpdateSection) {
                    ReminderLiveWindowSection(
                        sessionKey = sessionKey,
                        startHour = selectedHour,
                        startMinute = selectedMinute,
                        liveUpdateEnabled = liveUpdateEnabled,
                        windowEndHour = windowEndHour,
                        windowEndMinute = windowEndMinute,
                        isEndTimeExpanded = isEndTimeExpanded,
                        isEndDirectInputMode = isEndDirectInputMode,
                        endSmartTimeState = endSmartTimeState,
                        endInvalidShakeSignal = endInvalidShakeSignal,
                        primaryFocus = primaryFocus,
                        activeCancelSignal = activeCancelSignal,
                        systemImeHideSignal = systemImeHideSignal,
                        onToggleLiveUpdate = onToggleLiveUpdate,
                        onToggleEndTimeExpanded = onToggleEndTimeExpanded,
                        onWindowEndHourChange = onWindowEndHourChange,
                        onWindowEndMinuteChange = onWindowEndMinuteChange,
                        onEndSmartTimeStateChange = onEndSmartTimeStateChange,
                        onEnterEndDirectInput = onEnterEndDirectInput,
                        onExitEndDirectInput = onExitEndDirectInput,
                        onEndDirectInputFocusChanged = onEndDirectInputFocusChanged,
                        showLiveEmojiPicker = showLiveEmojiPicker,
                        liveIconEmoji = liveIconEmoji,
                        onLiveIconEmojiChange = onLiveIconEmojiChange,
                        onEmojiInputFocusChanged = onEmojiInputFocusChanged,
                        onLiveWindowEndHourTick = onLiveWindowEndHourTick,
                        onLiveWindowEndMinuteTick = onLiveWindowEndMinuteTick,
                    )
                }
            },
        )
    }
}
