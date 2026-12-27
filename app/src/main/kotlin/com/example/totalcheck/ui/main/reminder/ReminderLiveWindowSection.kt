package com.example.totalcheck.ui.main.reminder

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 提醒排程之即時動態（Live Update）時段視窗設定區（清單級與單項目提醒皆適用）：
 * 提供開關、結束時間摘要列（含跨日隔日標示與相等阻止提示）、可展開複用之 UI-43 滾輪／四格直輸，
 * 以及單項目提醒專屬之自訂 Emoji 圖示選擇器。
 */
@Composable
internal fun ReminderLiveWindowSection(
    sessionKey: Int,
    startHour: Int,
    startMinute: Int,
    liveUpdateEnabled: Boolean,
    windowEndHour: Int,
    windowEndMinute: Int,
    isEndTimeExpanded: Boolean,
    isEndDirectInputMode: Boolean,
    endSmartTimeState: SmartTimeInputState,
    endInvalidShakeSignal: Int,
    primaryFocus: FocusRequester,
    activeCancelSignal: Int,
    systemImeHideSignal: Int,
    onToggleLiveUpdate: (Boolean) -> Unit,
    onToggleEndTimeExpanded: () -> Unit,
    onWindowEndHourChange: (Int) -> Unit,
    onWindowEndMinuteChange: (Int) -> Unit,
    onEndSmartTimeStateChange: (SmartTimeInputState) -> Unit,
    onEnterEndDirectInput: () -> Unit,
    onExitEndDirectInput: (imeWasFocusLost: Boolean) -> Unit,
    onEndDirectInputFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showLiveEmojiPicker: Boolean = false,
    liveIconEmoji: String? = null,
    onLiveIconEmojiChange: (String?) -> Unit = {},
    onEmojiInputFocusChanged: (Boolean) -> Unit = {},
    onLiveWindowEndHourTick: (Int) -> Unit = {},
    onLiveWindowEndMinuteTick: (Int) -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    val startMinuteOfDay = LiveSessionWindowMath.minuteOfDay(startHour, startMinute)
    val endMinuteOfDay = LiveSessionWindowMath.minuteOfDay(windowEndHour, windowEndMinute)
    val isWindowValid = LiveSessionWindowMath.isValidWindow(startMinuteOfDay, endMinuteOfDay)
    val isCrossMidnight = LiveSessionWindowMath.isCrossMidnight(startMinuteOfDay, endMinuteOfDay)
    val endTimeFormatted = ReminderFormatter.formatTime(windowEndHour, windowEndMinute)

    var directInputErrorHint by remember(sessionKey) { mutableStateOf(false) }
    var preInputHour by remember(sessionKey) { mutableIntStateOf(windowEndHour) }
    var preInputMinute by remember(sessionKey) { mutableIntStateOf(windowEndMinute) }
    val shakeOffsetPx = remember(sessionKey) { Animatable(0f) }
    var shakeJob by remember(sessionKey) { mutableStateOf<Job?>(null) }

    val currentEndHour by rememberUpdatedState(windowEndHour)
    val currentEndMinute by rememberUpdatedState(windowEndMinute)
    val currentIsEndDirectInput by rememberUpdatedState(isEndDirectInputMode)
    val currentEndSmartTimeState by rememberUpdatedState(endSmartTimeState)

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

    LaunchedEffect(endInvalidShakeSignal) {
        if (endInvalidShakeSignal > 0 && currentIsEndDirectInput) {
            triggerInvalidSlotShake()
        }
    }

    fun tryCommitEndSmartState(candidate: SmartTimeInputState, allowEmptyFallback: Boolean) {
        if (!candidate.hasAnyDigit) {
            if (allowEmptyFallback) {
                directInputErrorHint = false
                onExitEndDirectInput(false)
            }
            return
        }
        val resolved = resolveSmartTime(candidate)
        if (resolved != null) {
            directInputErrorHint = false
            onEndSmartTimeStateChange(SmartTimeInputState())
            onWindowEndHourChange(resolved.first)
            onWindowEndMinuteChange(resolved.second)
            onExitEndDirectInput(false)
        } else {
            triggerInvalidSlotShake()
        }
    }

    LaunchedEffect(endSmartTimeState.isComplete, isEndDirectInputMode) {
        if (isEndDirectInputMode && endSmartTimeState.isComplete) {
            delay(120L)
            val latest = currentEndSmartTimeState
            if (currentIsEndDirectInput && latest.isComplete) {
                tryCommitEndSmartState(latest, allowEmptyFallback = false)
            }
        }
    }

    LaunchedEffect(activeCancelSignal) {
        if (activeCancelSignal > 0 && currentIsEndDirectInput) {
            onEndSmartTimeStateChange(SmartTimeInputState())
            directInputErrorHint = false
            onWindowEndHourChange(preInputHour)
            onWindowEndMinuteChange(preInputMinute)
            onExitEndDirectInput(true)
        }
    }

    LaunchedEffect(systemImeHideSignal) {
        if (systemImeHideSignal > 0 && currentIsEndDirectInput) {
            val resolved = resolveSmartTime(currentEndSmartTimeState)
            if (resolved != null) {
                onWindowEndHourChange(resolved.first)
                onWindowEndMinuteChange(resolved.second)
            } else {
                onWindowEndHourChange(preInputHour)
                onWindowEndMinuteChange(preInputMinute)
            }
            onEndSmartTimeStateChange(SmartTimeInputState())
            directInputErrorHint = false
            onExitEndDirectInput(true)
        }
    }

    val openEndDirectInput: () -> Unit = {
        tactileHaptics.performUiClick()
        preInputHour = currentEndHour
        preInputMinute = currentEndMinute
        onEndSmartTimeStateChange(SmartTimeInputState())
        directInputErrorHint = false
        onEnterEndDirectInput()
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (isEndTimeExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 200),
        label = "live_window_end_chevron"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.reminder_live_update_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.reminder_live_update_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = liveUpdateEnabled,
                onCheckedChange = { checked ->
                    tactileHaptics.performUiToggle()
                    onToggleLiveUpdate(checked)
                },
                modifier = Modifier.testTag("reminder_live_update_switch")
            )
        }

        AnimatedVisibility(
            visible = liveUpdateEnabled,
            enter = if (isReducedMotion) fadeIn(tween(1)) else fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = if (isReducedMotion) fadeOut(tween(1)) else fadeOut(tween(140)) + shrinkVertically(tween(180)),
            label = "reminder_live_window_body"
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (!isWindowValid) {
                            colorScheme.error.copy(alpha = 0.55f)
                        } else {
                            colorScheme.outlineVariant.copy(alpha = 0.55f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            tactileHaptics.performUiClick()
                            onToggleEndTimeExpanded()
                        }
                        .testTag("reminder_live_window_end_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.reminder_live_window_end_time_label),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCrossMidnight) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer.copy(alpha = 0.82f),
                                modifier = Modifier.testTag("reminder_live_window_next_day_badge")
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.reminder_live_window_next_day_badge,
                                        endTimeFormatted
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            Text(
                                text = endTimeFormatted,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (!isWindowValid) colorScheme.error else colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = chevronRotation }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = !isWindowValid,
                    enter = fadeIn(tween(if (isReducedMotion) 1 else 150)),
                    exit = fadeOut(tween(if (isReducedMotion) 1 else 120)),
                    label = "reminder_live_window_invalid_banner"
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.errorContainer.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reminder_live_window_invalid_hint")
                    ) {
                        Text(
                            text = stringResource(R.string.reminder_live_window_same_time_error),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isEndTimeExpanded,
                    enter = if (isReducedMotion) fadeIn(tween(1)) else fadeIn(tween(180)) + expandVertically(tween(220)),
                    exit = if (isReducedMotion) fadeOut(tween(1)) else fadeOut(tween(140)) + shrinkVertically(tween(180)),
                    label = "reminder_live_window_end_picker"
                ) {
                    AnimatedContent(
                        targetState = isEndDirectInputMode,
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
                        label = "reminder_end_wheel_input_transition"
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
                                        sessionKey = sessionKey * 31 + 1,
                                        value = windowEndHour,
                                        rangeSize = 24,
                                        contentDescription = stringResource(R.string.cd_reminder_end_hour_wheel),
                                        onValueSettled = onWindowEndHourChange,
                                        onCenterTap = openEndDirectInput,
                                        onLiveTickChanged = onLiveWindowEndHourTick,
                                        modifier = Modifier.testTag("reminder_end_hour_wheel")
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
                                        sessionKey = sessionKey * 31 + 2,
                                        value = windowEndMinute,
                                        rangeSize = 60,
                                        enableDualSpeed = true,
                                        contentDescription = stringResource(R.string.cd_reminder_end_minute_wheel),
                                        onValueSettled = onWindowEndMinuteChange,
                                        onCenterTap = openEndDirectInput,
                                        onLiveTickChanged = onLiveWindowEndMinuteTick,
                                        modifier = Modifier.testTag("reminder_end_minute_wheel")
                                    )
                                }
                            }
                        } else {
                            SmartFourSlotTimeInput(
                                sessionKey = sessionKey * 31 + 3,
                                state = endSmartTimeState,
                                placeholderTime = endTimeFormatted,
                                hasError = directInputErrorHint,
                                shakeOffsetPxProvider = { shakeOffsetPx.value },
                                focusRequester = primaryFocus,
                                onFocusChanged = onEndDirectInputFocusChanged,
                                onDigitTyped = { ch ->
                                    val (nextState, rejected) = applySmartDigit(currentEndSmartTimeState, ch)
                                    if (rejected) {
                                        triggerInvalidSlotShake()
                                    } else {
                                        directInputErrorHint = false
                                        tactileHaptics.performUiClick()
                                        onEndSmartTimeStateChange(nextState)
                                    }
                                },
                                onBackspace = {
                                    directInputErrorHint = false
                                    val nextState = applySmartBackspace(currentEndSmartTimeState)
                                    if (nextState != currentEndSmartTimeState) {
                                        tactileHaptics.performUiClick()
                                        onEndSmartTimeStateChange(nextState)
                                    }
                                },
                                onDone = {
                                    tryCommitEndSmartState(currentEndSmartTimeState, allowEmptyFallback = true)
                                }
                            )
                        }
                    }
                }

                if (showLiveEmojiPicker) {
                    Spacer(modifier = Modifier.height(2.dp))
                    ReminderLiveEmojiPickerSection(
                        selectedEmoji = liveIconEmoji,
                        onSelectEmoji = onLiveIconEmojiChange,
                        onInputFocusChanged = onEmojiInputFocusChanged,
                    )
                }
            }
        }
    }
}
