package com.example.totalcheck.data.widget

import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderFormatter

data class WidgetReminderSummary(
    val checklistReminder: ReminderEntity? = null,
    val activeItemRemindersByItemId: Map<Long, ReminderEntity> = emptyMap(),
    val activeAutoRestoreItemIds: Set<Long> = emptySet(),
) {
    val hasAnyActiveReminder: Boolean
        get() = (checklistReminder != null && checklistReminder.isEnabled) ||
            activeItemRemindersByItemId.isNotEmpty()

    val primaryTimeText: String?
        get() = checklistReminder?.takeIf { it.isEnabled }?.let {
            ReminderFormatter.formatTime(it.hour, it.minute)
        } ?: activeItemRemindersByItemId.values.firstOrNull()?.let {
            ReminderFormatter.formatTime(it.hour, it.minute)
        }
}

internal fun buildWidgetReminderSummaries(
    enabledReminders: List<ReminderEntity>,
): Map<Long, WidgetReminderSummary> {
    return enabledReminders
        .filter { it.isEnabled }
        .groupBy { it.checklistId }
        .mapValues { (_, list) ->
            val normalReminders = list.filter { it.scheduleKind == ReminderEntity.KIND_REMINDER }
            val checklistReminder = normalReminders.firstOrNull { it.itemId == null }
            val itemReminders = normalReminders.mapNotNull { r ->
                r.itemId?.let { itemId -> itemId to r }
            }.toMap()
            val autoRestoreItemIds = list
                .asSequence()
                .filter { it.scheduleKind == ReminderEntity.KIND_AUTO_RESTORE }
                .mapNotNull { it.itemId }
                .toSet()
            WidgetReminderSummary(
                checklistReminder = checklistReminder,
                activeItemRemindersByItemId = itemReminders,
                activeAutoRestoreItemIds = autoRestoreItemIds,
            )
        }
}

internal object WidgetDisplayTextFormatter {
    fun formatCounterCountText(
        isAllDone: Boolean,
        uncheckedCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultAllSetShort: String,
        defaultLeftCount: String,
    ): String {
        return if (isAllDone) {
            val customAllDone = displayConfig.allDoneLabel.trim()
            if (customAllDone.isNotEmpty()) {
                "\u2713 $customAllDone"
            } else {
                defaultAllSetShort
            }
        } else {
            val customPrefix = displayConfig.remainingPrefix.trim()
            if (customPrefix.isNotEmpty()) {
                "$customPrefix $uncheckedCount"
            } else {
                defaultLeftCount
            }
        }
    }

    fun formatHeaderFilterLabel(
        isAllDone: Boolean,
        showUncheckedOnly: Boolean,
        uncheckedCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultAllSetShort: String,
        defaultLeftCount: String,
    ): String {
        return if (isAllDone && !showUncheckedOnly) {
            val customAllDone = displayConfig.allDoneLabel.trim()
            if (customAllDone.isNotEmpty()) {
                "\u2713 $customAllDone"
            } else {
                defaultAllSetShort
            }
        } else {
            val customPrefix = displayConfig.remainingPrefix.trim()
            if (customPrefix.isNotEmpty()) {
                "$customPrefix $uncheckedCount"
            } else {
                defaultLeftCount
            }
        }
    }

    fun formatAllSetBadgeText(
        totalCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultAllSetWithCount: String,
    ): String {
        val customAllDone = displayConfig.allDoneLabel.trim()
        return if (customAllDone.isNotEmpty()) {
            "\u2713 $customAllDone ($totalCount)"
        } else {
            defaultAllSetWithCount
        }
    }

    fun formatProgressRatioText(
        checkedCount: Int,
        totalCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultProgressRatio: String,
    ): String {
        val customChecked = displayConfig.checkedLabel.trim()
        return if (customChecked.isNotEmpty()) {
            "$customChecked $checkedCount/$totalCount"
        } else {
            defaultProgressRatio
        }
    }

    fun formatSingleColumnItemStatus(
        isChecked: Boolean,
        displayConfig: ChecklistDisplayConfig,
        defaultUncheckedLabel: String,
        defaultCheckedLabel: String,
    ): String {
        return if (isChecked) {
            displayConfig.resolveCheckedLabel(defaultCheckedLabel)
        } else {
            displayConfig.resolveUncheckedLabel(defaultUncheckedLabel)
        }
    }
}
