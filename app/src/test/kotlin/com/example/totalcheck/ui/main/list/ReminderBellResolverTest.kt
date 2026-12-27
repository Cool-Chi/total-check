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
    fun resolveItemReminderBellState_returnsLiveActiveOnlyWhenActiveAndLiveUpdateEnabled() {
        assertEquals(
            ItemReminderBellVisualState.LIVE_ACTIVE,
            resolveItemReminderBellState(
                hasActiveReminder = true,
                isSkippedOnce = false,
                hasLiveUpdate = true,
            )
        )
        assertEquals(
            ItemReminderBellVisualState.NONE,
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
    fun hasActiveItemLiveUpdate_enforcesEnabledReminderKindAndLiveFlag() {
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

        assertTrue(hasActiveItemLiveUpdate(enabledLiveReminder))
        assertFalse(hasActiveItemLiveUpdate(disabledLiveReminder))
        assertFalse(hasActiveItemLiveUpdate(standardReminder))
        assertFalse(hasActiveItemLiveUpdate(autoRestoreLive))
        assertFalse(hasActiveItemLiveUpdate(null))
    }
}
