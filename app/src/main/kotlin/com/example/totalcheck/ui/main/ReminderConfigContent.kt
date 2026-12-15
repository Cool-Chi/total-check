package com.example.totalcheck.ui.main

import android.os.SystemClock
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.util.Locale

private val AUTO_RESTORE_PRESET_HOURS = intArrayOf(0, 6, 12, 18)
private val REPEAT_PRESET_MASKS = intArrayOf(
    ReminderFormatter.WEEKDAYS_MASK,
    ReminderFormatter.WEEKENDS_MASK,
    ReminderFormatter.DAILY_MASK
)

private data class QuickAddTimeOption(
    val labelResId: Int,
    val testTag: String,
    val deltaMinutes: Int
)

private val QUICK_ADD_TIME_OPTIONS = listOf(
    QuickAddTimeOption(R.string.reminder_quick_plus_15m, "reminder_quick_15m", 15),
    QuickAddTimeOption(R.string.reminder_quick_plus_1h, "reminder_quick_1h", 60),
    QuickAddTimeOption(R.string.reminder_quick_plus_4h, "reminder_quick_4h", 240)
)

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
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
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
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TactileDrumWheel(
                            sessionKey = sessionKey,
                            value = selectedHour,
                            rangeSize = 24,
                            contentDescription = stringResource(R.string.cd_reminder_hour_wheel),
                            onValueSettled = onHourChange,
                            onCenterTap = openDirectInput,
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
                            sessionKey = sessionKey,
                            value = selectedMinute,
                            rangeSize = 60,
                            enableDualSpeed = true,
                            contentDescription = stringResource(R.string.cd_reminder_minute_wheel),
                            onValueSettled = onMinuteChange,
                            onCenterTap = openDirectInput,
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

        val addRelativeMinutes: (Int) -> Unit = { deltaMinutes ->
            commitBeforeQuickAction()
            val total = ((currentHour * 60 + currentMinute) + deltaMinutes) % 1440
            val normalizedTotal = if (total < 0) total + 1440 else total
            onHourChange(normalizedTotal / 60)
            onMinuteChange(normalizedTotal % 60)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isAutoRestoreMode) {
                AUTO_RESTORE_PRESET_HOURS.forEach { presetHour ->
                    val label = ReminderFormatter.formatTime(presetHour, 0)
                    val isSelected = !isDirectInputMode &&
                        selectedHour == presetHour &&
                        selectedMinute == 0
                    QuickTimeCapsuleChip(
                        label = label,
                        testTag = String.format(Locale.US, "auto_restore_quick_%02d", presetHour),
                        isSelected = isSelected,
                        useTabularNumbers = true,
                        contentDescription = stringResource(R.string.cd_auto_restore_quick_time, label),
                        onClick = {
                            dismissDirectInputWithoutCommit()
                            onHourChange(presetHour)
                            onMinuteChange(0)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                QUICK_ADD_TIME_OPTIONS.forEach { option ->
                    QuickTimeCapsuleChip(
                        label = stringResource(option.labelResId),
                        testTag = option.testTag,
                        onClick = { addRelativeMinutes(option.deltaMinutes) },
                        modifier = Modifier.weight(1f)
                    )
                }
                QuickTimeCapsuleChip(
                    label = stringResource(R.string.reminder_quick_now),
                    testTag = "reminder_quick_now",
                    onClick = {
                        dismissDirectInputWithoutCommit()
                        val now = LocalTime.now()
                        onHourChange(now.hour)
                        onMinuteChange(now.minute)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Block C: Four-State LiquidTabBar (Weekdays / Weekends / Daily / Specific Date) ──
        val normalizedMask = repeatMask and ReminderFormatter.DAILY_MASK
        val effectiveTargetDate = if (normalizedMask == 0) selectedTargetDateEpochDay else null
        val weekdaysLabel = stringResource(R.string.reminder_tab_weekdays)
        val weekendsLabel = stringResource(R.string.reminder_tab_weekends)
        val dailyLabel = stringResource(R.string.reminder_tab_daily)
        val dateTabLabel = if (effectiveTargetDate != null) {
            ReminderFormatter.formatDateTabLabel(effectiveTargetDate)
        } else {
            stringResource(R.string.reminder_tab_specific_date)
        }
        val dateTabContentDesc = if (effectiveTargetDate != null) {
            val formattedFull = ReminderFormatter.formatDateWithWeekday(context, effectiveTargetDate)
            stringResource(R.string.cd_reminder_specific_date_selected, formattedFull)
        } else {
            stringResource(R.string.cd_reminder_specific_date_tab)
        }
        val presetLabels = remember(weekdaysLabel, weekendsLabel, dailyLabel, dateTabLabel) {
            listOf(weekdaysLabel, weekendsLabel, dailyLabel, dateTabLabel)
        }
        val tabContentDescriptions = remember(dateTabContentDesc) {
            listOf(null, null, null, dateTabContentDesc)
        }
        val selectedPresetIndex = when {
            effectiveTargetDate != null -> 3
            normalizedMask == ReminderFormatter.WEEKDAYS_MASK -> 0
            normalizedMask == ReminderFormatter.WEEKENDS_MASK -> 1
            normalizedMask == ReminderFormatter.DAILY_MASK -> 2
            else -> null
        }

        LiquidTabBar(
            labels = presetLabels,
            selectedIndex = selectedPresetIndex,
            itemContentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            tabContentDescriptions = tabContentDescriptions,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            hapticOnSelectedClick = true,
            onSelect = { index ->
                if (index == 3) {
                    commitBeforeQuickAction()
                    onOpenDatePicker()
                } else {
                    onTargetDateEpochDayChange(null)
                    val tappedMask = REPEAT_PRESET_MASKS[index]
                    if (selectedPresetIndex == index) {
                        onRepeatMaskChange(0)
                    } else {
                        onRepeatMaskChange(tappedMask)
                        bulkPresetTriggeredAt = SystemClock.uptimeMillis()
                        bulkPresetWaveKey++
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminder_repeat_liquid_tabs")
        )

        Spacer(modifier = Modifier.height(10.dp))

        val dayMon = stringResource(R.string.reminder_day_mon)
        val dayTue = stringResource(R.string.reminder_day_tue)
        val dayWed = stringResource(R.string.reminder_day_wed)
        val dayThu = stringResource(R.string.reminder_day_thu)
        val dayFri = stringResource(R.string.reminder_day_fri)
        val daySat = stringResource(R.string.reminder_day_sat)
        val daySun = stringResource(R.string.reminder_day_sun)
        val dayLabels = remember(dayMon, dayTue, dayWed, dayThu, dayFri, daySat, daySun) {
            listOf(dayMon, dayTue, dayWed, dayThu, dayFri, daySat, daySun)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = resonanceOffsetPx.value
                },
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            dayLabels.forEachIndexed { bitIdx, dayLabel ->
                val bit = 1 shl bitIdx
                val isDaySelected = (normalizedMask and bit) != 0
                StaggeredWeekdayCircle(
                    label = dayLabel,
                    bitIndex = bitIdx,
                    selected = isDaySelected,
                    waveKey = bulkPresetWaveKey,
                    waveTriggeredAtMs = bulkPresetTriggeredAt,
                    onClick = {
                        onTargetDateEpochDayChange(null)
                        val nextMask = if (isDaySelected) {
                            normalizedMask and bit.inv()
                        } else {
                            normalizedMask or bit
                        }
                        onRepeatMaskChange(nextMask)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reminder_weekday_$bitIdx")
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // ── Block D: Smart Filter Switch or Auto-Restore Explanation ──────────────────────
        if (isAutoRestoreMode) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.primaryContainer.copy(alpha = 0.52f),
                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Text(
                    text = stringResource(R.string.auto_restore_desc_title),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = onlyIfUncheckedTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            translationY = resonanceOffsetPx.value
                        }
                )
                Switch(
                    checked = onlyIfUnchecked,
                    onCheckedChange = { checked ->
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
                    modifier = Modifier.testTag("reminder_only_unchecked_switch")
                )
            }
        }

        // ── Block E: Edit-Only Delete Button (Test Notification Button Hidden) ────────────
        if (hasExistingReminder) {
            Spacer(modifier = Modifier.height(14.dp))
            TactileButton(
                onClick = onDeleteExisting,
                clickHaptic = TactileClickFeedback.DestructiveConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_delete_button"),
                shape = RoundedCornerShape(50),
                containerColor = colorScheme.errorContainer.copy(alpha = 0.72f),
                contentColor = colorScheme.onErrorContainer,
                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isAutoRestoreMode) {
                            R.string.action_delete_auto_restore
                        } else {
                            R.string.action_delete_reminder
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun QuickTimeCapsuleChip(
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    useTabularNumbers: Boolean = false,
    contentDescription: String? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val pillShape = RoundedCornerShape(50)
    val bgColor = if (isSelected) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }
    val borderColor = if (isSelected) {
        colorScheme.primary.copy(alpha = 0.72f)
    } else {
        Color.Transparent
    }
    val textColor = if (isSelected) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurface
    }
    val textStyle = if (useTabularNumbers) {
        MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    } else {
        MaterialTheme.typography.labelMedium
    }

    Box(
        modifier = modifier
            .height(36.dp)
            .testTag(testTag)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
            .slideOutCancelClickable(
                shape = pillShape,
                role = Role.Button,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onClick = onClick
            )
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    color = bgColor,
                    cornerRadius = CornerRadius(r, r)
                )
                if (borderColor.alpha > 0f) {
                    val strokePx = 1.dp.toPx()
                    val half = strokePx * 0.5f
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(half, half),
                        size = Size(
                            width = (size.width - strokePx).coerceAtLeast(0f),
                            height = (size.height - strokePx).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius((r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f)),
                        style = Stroke(width = strokePx)
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = textStyle,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StaggeredWeekdayCircle(
    label: String,
    bitIndex: Int,
    selected: Boolean,
    waveKey: Int,
    waveTriggeredAtMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current

    var visualSelected by remember { mutableStateOf(selected) }
    var lastConsumedWaveKey by remember { mutableIntStateOf(0) }
    val pulseScale = remember { Animatable(1f) }
    val fillProgress = remember { Animatable(if (selected) 1f else 0f) }

    // Single deterministic coroutine handling both preset staggered wave and individual taps
    LaunchedEffect(selected, waveKey) {
        if (waveKey > 0 && waveKey != lastConsumedWaveKey) {
            lastConsumedWaveKey = waveKey
            if (!isReducedMotion) {
                val delayMs = bitIndex * 25L
                val elapsed = (SystemClock.uptimeMillis() - waveTriggeredAtMs).coerceAtLeast(0L)
                val remaining = (delayMs - elapsed).coerceAtLeast(0L)
                if (remaining > 0L) delay(remaining)
            }
            visualSelected = selected
            if (selected && !isReducedMotion) {
                pulseScale.animateTo(
                    targetValue = 1.05f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 780f)
                )
                pulseScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f)
                )
            }
        } else {
            visualSelected = selected
            if (isReducedMotion) pulseScale.snapTo(1f)
        }
    }

    LaunchedEffect(visualSelected, isReducedMotion) {
        val target = if (visualSelected) 1f else 0f
        if (isReducedMotion) {
            fillProgress.snapTo(target)
        } else {
            fillProgress.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 460f)
            )
        }
    }

    val selectedBg = colorScheme.primary
    val unselectedBg = colorScheme.surfaceContainerHighest.copy(alpha = 0.68f)
    val selectedText = colorScheme.onPrimary
    val unselectedText = colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .height(36.dp)
            .graphicsLayer {
                val sc = pulseScale.value
                scaleX = sc
                scaleY = sc
            }
            .slideOutCancelClickable(
                shape = CircleShape,
                role = Role.Checkbox,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onClick = onClick
            )
            .drawBehind {
                val p = fillProgress.value.coerceIn(0f, 1f)
                drawCircle(color = lerpColor(unselectedBg, selectedBg, p))
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (visualSelected) selectedText else unselectedText,
            maxLines = 1
        )
    }
}
