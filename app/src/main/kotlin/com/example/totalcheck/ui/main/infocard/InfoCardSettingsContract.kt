package com.example.totalcheck.ui.main.infocard

import androidx.compose.runtime.Immutable
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.data.reminder.ReminderFormatter
import java.time.Instant
import java.time.ZoneId

internal const val SETTINGS_CARD_COUNT = 5
private const val MILLIS_PER_MINUTE = 60_000L

internal fun logicalCardIndex(virtualPage: Int): Int {
    return ((virtualPage % SETTINGS_CARD_COUNT) + SETTINGS_CARD_COUNT) % SETTINGS_CARD_COUNT
}

internal fun clampSettingsCardIndex(index: Int): Int {
    return index.coerceIn(0, SETTINGS_CARD_COUNT - 1)
}

@Immutable
internal data class ChecklistLiveSessionActions(
    val onStartManualLiveSession: () -> Unit = {},
    val onStopLiveSession: () -> Unit = {},
    val onNotificationPermissionDenied: () -> Unit = {},
    val progressBarStyle: LiveProgressBarStyle = LiveProgressBarStyle.CONTINUOUS,
    val onSelectProgressBarStyle: (LiveProgressBarStyle) -> Unit = {},
)

internal fun formatLiveSessionEndTime(
    endAtMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val localTime = Instant.ofEpochMilli(endAtMillis).atZone(zoneId).toLocalTime()
    return ReminderFormatter.formatTime(localTime.hour, localTime.minute)
}

internal fun computeRemainingLiveSessionMinutes(
    endAtMillis: Long,
    nowMillis: Long,
): Long {
    val remainingMillis = (endAtMillis - nowMillis).coerceAtLeast(0L)
    if (remainingMillis == 0L) return 0L
    return ((remainingMillis + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE).coerceAtLeast(1L)
}
