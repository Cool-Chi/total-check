package com.example.totalcheck.ui.main.infocard

import androidx.compose.runtime.Immutable
import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.reminder.ReminderFormatter
import java.time.Instant
import java.time.ZoneId

internal const val SETTINGS_CARD_COUNT = 5
private const val MILLIS_PER_MINUTE = 60_000L

internal const val CHECKLIST_LIVE_EMOJI_SLOT_COUNT = 6
internal const val CHECKLIST_LIVE_EMOJI_DEFAULT_SLOT_INDEX = 0
internal const val CHECKLIST_LIVE_EMOJI_MORE_SLOT_INDEX = 5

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
    val onStartManualLiveSession: () -> Unit = {},
    val onStopLiveSession: () -> Unit = {},
    val onToggleAlwaysOn: (Boolean) -> Unit = {},
    val onSelectLiveIconEmoji: (String?) -> Unit = {},
    val onNotificationPermissionDenied: () -> Unit = {},
)

internal data class ChecklistLiveEmojiSlotState(
    val selectedSlotIndex: Int,
    val trailingSlotEmoji: String?,
)

/**
 * 解析 UI-22d 行內固定 6 格即時動態圖示列之高亮槽位:
 * - Slot 0: 預設通知鈴鐺 (selectedEmoji == null)
 * - Slot 1..4: 4 個清單常用 Emoji ([EmojiIconRenderer.CHECKLIST_PRIMARY_LIVE_EMOJIS])
 * - Slot 5: 其餘預設圖示或已存自訂 Emoji (高亮並直接於第 6 格顯示該 Emoji)
 */
internal fun resolveChecklistLiveEmojiSlotState(selectedEmoji: String?): ChecklistLiveEmojiSlotState {
    val normalized = EmojiIconRenderer.sanitizeSingleEmoji(selectedEmoji)
        ?: return ChecklistLiveEmojiSlotState(
            selectedSlotIndex = CHECKLIST_LIVE_EMOJI_DEFAULT_SLOT_INDEX,
            trailingSlotEmoji = null,
        )
    val primaryIndex = EmojiIconRenderer.CHECKLIST_PRIMARY_LIVE_EMOJIS.indexOf(normalized)
    if (primaryIndex >= 0) {
        return ChecklistLiveEmojiSlotState(
            selectedSlotIndex = primaryIndex + 1,
            trailingSlotEmoji = null,
        )
    }
    return ChecklistLiveEmojiSlotState(
        selectedSlotIndex = CHECKLIST_LIVE_EMOJI_MORE_SLOT_INDEX,
        trailingSlotEmoji = normalized,
    )
}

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
