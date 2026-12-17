package com.example.totalcheck.ui.main.reminder

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.main.modal.LiquidTabBar
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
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

@Composable
internal fun ReminderQuickTimeRow(
    isAutoRestoreMode: Boolean,
    isDirectInputMode: Boolean,
    selectedHour: Int,
    selectedMinute: Int,
    onSelectAutoRestoreHour: (Int) -> Unit,
    onAddRelativeMinutes: (Int) -> Unit,
    onSetNow: (hour: Int, minute: Int) -> Unit,
) {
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
                    onClick = { onSelectAutoRestoreHour(presetHour) },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            QUICK_ADD_TIME_OPTIONS.forEach { option ->
                QuickTimeCapsuleChip(
                    label = stringResource(option.labelResId),
                    testTag = option.testTag,
                    onClick = { onAddRelativeMinutes(option.deltaMinutes) },
                    modifier = Modifier.weight(1f)
                )
            }
            QuickTimeCapsuleChip(
                label = stringResource(R.string.reminder_quick_now),
                testTag = "reminder_quick_now",
                onClick = {
                    val now = LocalTime.now()
                    onSetNow(now.hour, now.minute)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun ReminderRepeatSection(
    repeatMask: Int,
    selectedTargetDateEpochDay: Long?,
    bulkPresetWaveKey: Int,
    bulkPresetTriggeredAt: Long,
    resonanceOffsetPxProvider: () -> Float,
    onRepeatMaskChange: (Int) -> Unit,
    onTargetDateEpochDayChange: (Long?) -> Unit,
    onTriggerBulkPresetWave: (Long) -> Unit,
    onOpenDatePicker: () -> Unit,
) {
    val context = LocalContext.current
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
                onOpenDatePicker()
            } else {
                onTargetDateEpochDayChange(null)
                val tappedMask = REPEAT_PRESET_MASKS[index]
                if (selectedPresetIndex == index) {
                    onRepeatMaskChange(0)
                } else {
                    onRepeatMaskChange(tappedMask)
                    onTriggerBulkPresetWave(SystemClock.uptimeMillis())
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
                translationY = resonanceOffsetPxProvider()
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
}

@Composable
internal fun ReminderFilterAndDeleteSection(
    isAutoRestoreMode: Boolean,
    onlyIfUnchecked: Boolean,
    onlyIfUncheckedTitle: String,
    hasExistingReminder: Boolean,
    resonanceOffsetPxProvider: () -> Float,
    onToggleOnlyIfUnchecked: (Boolean) -> Unit,
    onDeleteExisting: () -> Unit,
    liveWindowContent: @Composable () -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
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
                        translationY = resonanceOffsetPxProvider()
                    }
            )
            Switch(
                checked = onlyIfUnchecked,
                onCheckedChange = onToggleOnlyIfUnchecked,
                modifier = Modifier.testTag("reminder_only_unchecked_switch")
            )
        }
        liveWindowContent()
    }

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
