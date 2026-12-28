package com.example.totalcheck.ui.main.list

import com.example.totalcheck.data.local.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for item-level reminder aggregation and UI-28 bell visual state (#4, ADR-011).
 */
class ReminderBellResolverTest {

    private fun sampleItemSchedule(
        id: Long = 1L,
        itemId: Long? = 100L,
        isEnabled: Boolean = true,
        scheduleKind: String = "REMINDER",
        liveUpdateEnabled: Boolean = false,
    ): ReminderEntity = ReminderEntity(
        id = id,
        checklistId = 10L,
        itemId = itemId,
        hour = 9,
        minute = 0,
        isEnabled = isEnabled,
        scheduleKind = scheduleKind,
        liveUpdateEnabled = liveUpdateEnabled,
    )

    @Test
    fun selectChecklistLevelReminder_prioritizesEnabledChecklistReminderOverDisabledRecords() {
        val disabledFirst = sampleItemSchedule(
            id = 1L,
            itemId = null,
            isEnabled = false,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )
        val itemReminder = sampleItemSchedule(
            id = 2L,
            itemId = 100L,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )
        val enabledSecond = sampleItemSchedule(
            id = 3L,
            itemId = null,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = false,
        )

        val selected = selectChecklistLevelReminder(listOf(disabledFirst, itemReminder, enabledSecond))
        assertEquals(3L, selected?.id)
        assertTrue(selected!!.isEnabled)
        assertFalse(selected.liveUpdateEnabled)
    }

    @Test
    fun selectChecklistLevelReminder_fallsBackToDisabledChecklistReminderAndIgnoresAutoRestoreOrItems() {
        val disabledChecklist = sampleItemSchedule(
            id = 10L,
            itemId = null,
            isEnabled = false,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )
        val checklistAutoRestore = sampleItemSchedule(
            id = 11L,
            itemId = null,
            isEnabled = true,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
        )
        val itemReminder = sampleItemSchedule(
            id = 12L,
            itemId = 100L,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )

        assertEquals(
            10L,
            selectChecklistLevelReminder(listOf(checklistAutoRestore, itemReminder, disabledChecklist))?.id,
        )
        assertNull(selectChecklistLevelReminder(listOf(checklistAutoRestore, itemReminder)))
    }

    @Test
    fun hasAnyItemReminder_detectsEnabledLiveReminderOnActiveItem() {
        val reminders = listOf(
            sampleItemSchedule(
                id = 1L,
                itemId = 100L,
                isEnabled = true,
                scheduleKind = "REMINDER",
                liveUpdateEnabled = true,
            )
        )
        val activeIds = setOf(100L, 101L)

        assertTrue(hasAnyActiveItemReminderForChecklist(reminders, activeIds))
    }

    @Test
    fun hasAnyItemReminder_detectsStandardReminderOnActiveItem() {
        val reminders = listOf(
            sampleItemSchedule(
                id = 1L,
                itemId = 100L,
                isEnabled = true,
                scheduleKind = "REMINDER",
                liveUpdateEnabled = false,
            )
        )
        val activeIds = setOf(100L)

        assertTrue(hasAnyActiveItemReminderForChecklist(reminders, activeIds))
    }

    @Test
    fun hasAnyItemReminder_strictlyExcludesAutoRestoreEvenWhenLiveUpdateEnabled() {
        val reminders = listOf(
            sampleItemSchedule(
                id = 2L,
                itemId = 100L,
                isEnabled = true,
                scheduleKind = "AUTO_RESTORE",
                liveUpdateEnabled = true,
            )
        )
        val activeIds = setOf(100L)

        assertFalse(hasAnyActiveItemReminderForChecklist(reminders, activeIds))
    }

    @Test
    fun hasAnyItemReminder_excludesArchivedDisabledAndChecklistScopedReminders() {
        val reminders = listOf(
            sampleItemSchedule(
                id = 1L,
                itemId = 999L,
                isEnabled = true,
                scheduleKind = "REMINDER",
                liveUpdateEnabled = true,
            ),
            sampleItemSchedule(
                id = 2L,
                itemId = 100L,
                isEnabled = false,
                scheduleKind = "REMINDER",
                liveUpdateEnabled = true,
            ),
            sampleItemSchedule(
                id = 3L,
                itemId = null,
                isEnabled = true,
                scheduleKind = "REMINDER",
                liveUpdateEnabled = true,
            ),
        )
        val activeIds = setOf(100L, 101L)

        assertFalse(hasAnyActiveItemReminderForChecklist(reminders, activeIds))
    }

    @Test
    fun resolveItemReminderBellState_prioritizesSkippedOnceOverLiveUpdate() {
        val state = resolveItemReminderBellState(
            hasActiveReminder = true,
            isSkippedOnce = true,
            hasLiveUpdate = true,
        )

        assertEquals(ItemReminderBellVisualState.PAUSED, state)
    }

    @Test
    fun resolveItemReminderBellState_returnsLiveActiveForReminderLiveOrStandaloneLiveUpdate() {
        assertEquals(
            ItemReminderBellVisualState.LIVE_ACTIVE,
            resolveItemReminderBellState(
                hasActiveReminder = true,
                isSkippedOnce = false,
                hasLiveUpdate = true,
            )
        )
        // Standalone KIND_LIVE_UPDATE lights UI-28 wave bell even when no KIND_REMINDER is configured
        assertEquals(
            ItemReminderBellVisualState.LIVE_ACTIVE,
            resolveItemReminderBellState(
                hasActiveReminder = false,
                isSkippedOnce = false,
                hasLiveUpdate = true,
            )
        )
    }

    @Test
    fun resolveItemReminderBellState_returnsActiveForStandardReminderAndNoneWhenInactive() {
        assertEquals(
            ItemReminderBellVisualState.ACTIVE,
            resolveItemReminderBellState(
                hasActiveReminder = true,
                isSkippedOnce = false,
                hasLiveUpdate = false,
            )
        )
        assertEquals(
            ItemReminderBellVisualState.NONE,
            resolveItemReminderBellState(
                hasActiveReminder = false,
                isSkippedOnce = false,
                hasLiveUpdate = false,
            )
        )
    }

    @Test
    fun hasActiveItemLiveUpdate_supportsStandaloneLiveKindAndLegacyReminderFlag() {
        val enabledLiveReminder = sampleItemSchedule(
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )
        val disabledLiveReminder = sampleItemSchedule(
            isEnabled = false,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )
        val standardReminder = sampleItemSchedule(
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = false,
        )
        val autoRestoreLive = sampleItemSchedule(
            isEnabled = true,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
        )
        val standaloneItemLive = sampleItemSchedule(
            id = 5L,
            itemId = 100L,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
        )
        val checklistScopedLive = standaloneItemLive.copy(id = 6L, itemId = null)

        assertTrue(hasActiveItemLiveUpdate(enabledLiveReminder))
        assertTrue(hasActiveItemLiveUpdate(null, standaloneItemLive))
        assertTrue(hasActiveItemLiveUpdate(standardReminder, standaloneItemLive))
        assertFalse(hasActiveItemLiveUpdate(null, standaloneItemLive.copy(isEnabled = false)))
        assertFalse(hasActiveItemLiveUpdate(null, checklistScopedLive))
        assertFalse(hasActiveItemLiveUpdate(disabledLiveReminder))
        assertFalse(hasActiveItemLiveUpdate(standardReminder))
        assertFalse(hasActiveItemLiveUpdate(autoRestoreLive))
        assertFalse(hasActiveItemLiveUpdate(null, null))
    }

    @Test
    fun hasAnyItemReminder_strictlyExcludesItemStandaloneLiveUpdateForUi16Isolation() {
        val itemStandaloneLive = sampleItemSchedule(
            id = 20L,
            itemId = 100L,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
        )
        assertFalse(hasAnyActiveItemReminderForChecklist(listOf(itemStandaloneLive), setOf(100L)))
    }

    @Test
    fun selectChecklistLevelLiveUpdate_selectsOnlyEnabledChecklistScopedLiveUpdate() {
        val itemLive = sampleItemSchedule(
            id = 30L,
            itemId = 100L,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
        )
        val disabledChecklistLive = sampleItemSchedule(
            id = 31L,
            itemId = null,
            isEnabled = false,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
        )
        val enabledChecklistLive = sampleItemSchedule(
            id = 32L,
            itemId = null,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
        )

        assertEquals(
            32L,
            selectChecklistLevelLiveUpdate(listOf(itemLive, disabledChecklistLive, enabledChecklistLive))?.id,
        )
        assertNull(selectChecklistLevelLiveUpdate(listOf(itemLive, disabledChecklistLive)))
    }
}
