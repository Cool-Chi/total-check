package com.example.totalcheck.ui.main.reminder

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.ui.theme.LocalReducedMotion
import java.time.LocalDate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileTextButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

private const val DATE_PICKER_SCRIM_MAX_ALPHA = 0.48f

/**
 * [HOOK-05] 局部模態膠囊日曆彈窗（指定日期選擇器擴充介面）。
 *
 * 設計定位：
 * - 覆蓋於 [ScopedModalHost]（UI-37 彈窗遮罩宿主）上層，承襲 TotalCheck `24.dp` 高對比膠囊表面、
 *   Curated Dark/Light + Dynamic Color 雙軌色盤與零重組動畫管線（`drawBehind` + `graphicsLayer`）。
 * - 目前內嵌 Material 3 [DatePicker] 並透過 [SelectableDates] 限制僅可選擇今天起之未來日期，
 *   同時以 UTC 午夜毫秒與本地 [LocalDate] 無時區誤差轉換。
 * - 未來若欲替換為完全自訂之物理動效日曆元件，僅需於此檔案內替換 [CapsuleDatePickerBody] 實作，
 *   對外簽章（`visible`、`initialDateEpochDay`、`onDismiss`、`onConfirmDate`）維持不變。
 */
@Composable
internal fun CapsuleDatePickerOverlay(
    visible: Boolean,
    initialDateEpochDay: Long?,
    onDismiss: () -> Unit,
    onConfirmDate: (selectedEpochDay: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = LocalReducedMotion.current
    val tactileHaptics = rememberTactileHaptics()
    var shouldRender by remember { mutableStateOf(visible) }
    var openSessionId by remember { mutableIntStateOf(0) }
    var activeInitialEpochDay by remember { mutableStateOf(initialDateEpochDay) }

    val scrimAlpha = remember { Animatable(0f) }
    val cardProgress = remember { Animatable(0f) }

    val currentOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(visible, isReducedMotion) {
        if (visible) {
            activeInitialEpochDay = initialDateEpochDay
            openSessionId += 1
            shouldRender = true
            if (isReducedMotion) {
                scrimAlpha.snapTo(1f)
                cardProgress.snapTo(1f)
            } else {
                coroutineScope {
                    launch {
                        scrimAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 180, easing = LinearEasing)
                        )
                    }
                    launch {
                        cardProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.8f,
                                stiffness = 380f,
                                visibilityThreshold = 0.002f
                            )
                        )
                    }
                }
            }
        } else if (shouldRender) {
            if (isReducedMotion) {
                scrimAlpha.snapTo(0f)
                cardProgress.snapTo(0f)
            } else {
                coroutineScope {
                    launch {
                        scrimAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 150, easing = LinearEasing)
                        )
                    }
                    launch {
                        cardProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 150)
                        )
                    }
                }
            }
            shouldRender = false
        }
    }

    if (!shouldRender) return

    BackHandler(enabled = visible) {
        currentOnDismiss()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("reminder_date_picker_overlay")
            .drawBehind {
                val alpha = scrimAlpha.value.coerceIn(0f, 1f) * DATE_PICKER_SCRIM_MAX_ALPHA
                if (alpha > 0.001f) {
                    drawRect(color = Color.Black.copy(alpha = alpha))
                }
            }
            .pointerInput(visible) {
                detectTapGestures(
                    onTap = {
                        if (visible) {
                            tactileHaptics.performUiClick()
                            currentOnDismiss()
                        }
                    }
                )
            }
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        key(openSessionId) {
            CapsuleDatePickerBody(
                initialDateEpochDay = activeInitialEpochDay,
                cardProgressProvider = { cardProgress.value },
                isReducedMotion = isReducedMotion,
                interactive = visible,
                onDismiss = onDismiss,
                onConfirmDate = onConfirmDate
            )
        }
    }
}

/**
 * [HOOK-05] 內層日曆卡片主體（日後替換自訂日曆元件之主要擴充點）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CapsuleDatePickerBody(
    initialDateEpochDay: Long?,
    cardProgressProvider: () -> Float,
    isReducedMotion: Boolean,
    interactive: Boolean,
    onDismiss: () -> Unit,
    onConfirmDate: (selectedEpochDay: Long) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()

    val today = remember { LocalDate.now() }
    val todayEpochDay = remember(today) { today.toEpochDay() }
    val initialDate = remember(initialDateEpochDay, todayEpochDay) {
        val candidate = initialDateEpochDay?.let { LocalDate.ofEpochDay(it) }
        if (candidate != null && candidate.toEpochDay() >= todayEpochDay) candidate else today
    }
    val initialUtcMillis = remember(initialDate) {
        ReminderScheduler.localDateToUtcMillis(initialDate)
    }
    val futureOnlyDates = remember(todayEpochDay, today.year) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                return ReminderScheduler.utcMillisToLocalDate(utcTimeMillis).toEpochDay() >= todayEpochDay
            }

            override fun isSelectableYear(year: Int): Boolean {
                return year >= today.year
            }
        }
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialUtcMillis,
        yearRange = today.year..(today.year + 10),
        selectableDates = futureOnlyDates,
    )

    val selectedEpochDay = datePickerState.selectedDateMillis?.let { millis ->
        ReminderScheduler.utcMillisToLocalDate(millis).toEpochDay()
    }
    var lastObservedEpochDay by remember { mutableStateOf(selectedEpochDay) }
    LaunchedEffect(selectedEpochDay) {
        if (selectedEpochDay != null && selectedEpochDay != lastObservedEpochDay) {
            lastObservedEpochDay = selectedEpochDay
            tactileHaptics.performUiClick()
        }
    }
    val selectedDateSummary = remember(selectedEpochDay, today) {
        selectedEpochDay?.let { epochDay ->
            ReminderFormatter.formatDateWithWeekday(
                context = context,
                targetDateEpochDay = epochDay,
                referenceDate = today
            )
        }
    }

    val containerColor = colorScheme.surfaceContainerHigh
    val pickerColors = DatePickerDefaults.colors(
        containerColor = containerColor,
        titleContentColor = colorScheme.onSurfaceVariant,
        headlineContentColor = colorScheme.onSurface,
        weekdayContentColor = colorScheme.onSurfaceVariant,
        subheadContentColor = colorScheme.onSurfaceVariant,
        navigationContentColor = colorScheme.onSurface,
        yearContentColor = colorScheme.onSurface,
        disabledYearContentColor = colorScheme.onSurface.copy(alpha = 0.34f),
        currentYearContentColor = colorScheme.primary,
        selectedYearContentColor = colorScheme.onPrimary,
        selectedYearContainerColor = colorScheme.primary,
        dayContentColor = colorScheme.onSurface,
        disabledDayContentColor = colorScheme.onSurface.copy(alpha = 0.28f),
        selectedDayContentColor = colorScheme.onPrimary,
        disabledSelectedDayContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
        selectedDayContainerColor = colorScheme.primary,
        disabledSelectedDayContainerColor = colorScheme.surfaceContainerHighest,
        todayContentColor = colorScheme.primary,
        todayDateBorderColor = colorScheme.primary,
        dividerColor = colorScheme.outlineVariant.copy(alpha = 0.45f),
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 380.dp)
            .graphicsLayer {
                val p = cardProgressProvider().coerceIn(0f, 1f)
                alpha = p
                if (!isReducedMotion) {
                    val sc = lerp(0.94f, 1f, p)
                    scaleX = sc
                    scaleY = sc
                    translationY = lerp(12.dp.toPx(), 0f, p)
                }
            }
            .pointerInput(Unit) {
                // Consume touches inside card so tapping non-interactive padding doesn't dismiss via scrim.
                detectTapGestures { }
            }
            .testTag("reminder_date_picker_card"),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 6.dp,
        shadowElevation = 14.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.dialog_date_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (selectedDateSummary != null) {
                    Spacer(modifier = Modifier.widthIn(min = 8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = colorScheme.primaryContainer.copy(alpha = 0.78f),
                        modifier = Modifier.testTag("reminder_date_picker_selected_pill")
                    ) {
                        Text(
                            text = selectedDateSummary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            DatePicker(
                state = datePickerState,
                title = null,
                headline = null,
                showModeToggle = false,
                colors = pickerColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_material_date_picker")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileTextButton(
                    onClick = { if (interactive) onDismiss() },
                    modifier = Modifier.testTag("date_picker_cancel_button"),
                    contentColor = colorScheme.onSurfaceVariant,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TactileButton(
                    onClick = {
                        val chosen = selectedEpochDay ?: return@TactileButton
                        if (interactive && chosen >= todayEpochDay) {
                            onConfirmDate(chosen)
                        }
                    },
                    enabled = selectedEpochDay != null && selectedEpochDay >= todayEpochDay,
                    clickHaptic = TactileClickFeedback.ToggleConfirm,
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("date_picker_confirm_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm_date),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
