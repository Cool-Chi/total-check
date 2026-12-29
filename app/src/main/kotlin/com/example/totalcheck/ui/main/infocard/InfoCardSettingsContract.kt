package com.example.totalcheck.ui.main.infocard

import androidx.compose.runtime.Immutable
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.reminder.ReminderFormatter
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

internal const val SETTINGS_CARD_COUNT = 5
private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_MINUTE = 60_000L

internal enum class ChecklistLiveDurationOption(val durationMinutes: Long?) {
    ONE_HOUR(60L),
    FOUR_HOURS(240L),
    ALWAYS_ON(null),
}

internal fun logicalCardIndex(virtualPage: Int): Int {
    return ((virtualPage % SETTINGS_CARD_COUNT) + SETTINGS_CARD_COUNT) % SETTINGS_CARD_COUNT
}

internal fun clampSettingsCardIndex(index: Int): Int {
    return index.coerceIn(0, SETTINGS_CARD_COUNT - 1)
}

@Immutable
internal data class ChecklistLiveSessionActions(
    val isAlwaysOnEnabled: Boolean = false,
    val liveIconEmoji: String? = null,
    val onStartManualLiveSession: (Long) -> Unit = {},
    val onStopLiveSession: () -> Unit = {},
    val onToggleAlwaysOn: (Boolean) -> Unit = {},
    val onSelectLiveIconEmoji: (String?) -> Unit = {},
    val onNotificationPermissionDenied: () -> Unit = {},
)

/**
 * 判斷指定即時動態工作階段於 [nowMillis] 當下是否進行中:
 * 24hr 常駐工作階段 (isAlwaysOn == true, endAtMillis == 0L) 只要未手動關閉即視為進行中;
 * 一般限時工作階段須嚴格早於 endAtMillis.
 */
internal fun isLiveSessionCurrentlyActive(
    session: ActiveLiveSessionRecord?,
    nowMillis: Long,
): Boolean {
    if (session == null || session.dismissed) return false
    return session.isAlwaysOn || nowMillis < session.endAtMillis
}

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

/**
 * 將剩餘毫秒格式化為精確到秒之 HH:MM:SS (正向餘數無條件進位至整秒, 已過期歸零為 00:00:00).
 */
internal fun formatLiveCountdownHms(remainingMillis: Long): String {
    val clamped = remainingMillis.coerceAtLeast(0L)
    val totalSeconds = if (clamped == 0L) {
        0L
    } else {
        (clamped + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND
    }
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
}
