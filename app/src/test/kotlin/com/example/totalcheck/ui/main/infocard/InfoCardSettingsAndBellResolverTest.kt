package com.example.totalcheck.ui.main.infocard

import com.example.totalcheck.data.local.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure JVM tests for UI-19 5-card settings index mapping (#2) and UI-16 checklist bell priority (#4, ADR-011).
 */
class InfoCardSettingsAndBellResolverTest {

    private fun sampleChecklistSchedule(
        id: Long = 1L,
        isEnabled: Boolean = true,
        scheduleKind: String = "REMINDER",
        liveUpdateEnabled: Boolean = false,
    ): ReminderEntity = ReminderEntity(
        id = id,
        checklistId = 10L,
        itemId = null,
        hour = 8,
        minute = 30,
        isEnabled = isEnabled,
        scheduleKind = scheduleKind,
        liveUpdateEnabled = liveUpdateEnabled,
    )

    @Test
    fun settingsCardCount_matchesFiveCardSpec() {
        assertEquals(5, SETTINGS_CARD_COUNT)
    }

    @Test
    fun logicalCardIndex_mapsFiveCardsAcrossPositiveBaseAndNegativeWrap() {
        assertEquals(0, logicalCardIndex(0))
        assertEquals(1, logicalCardIndex(1))
        assertEquals(2, logicalCardIndex(2))
        assertEquals(3, logicalCardIndex(3))
        assertEquals(4, logicalCardIndex(4))
        assertEquals(0, logicalCardIndex(5))
        assertEquals(0, logicalCardIndex(16_000))
        assertEquals(4, logicalCardIndex(16_004))
        assertEquals(0, logicalCardIndex(16_005))
        assertEquals(4, logicalCardIndex(-1))
        assertEquals(0, logicalCardIndex(-5))
        assertEquals(4, logicalCardIndex(-6))
    }

    @Test
    fun clampSettingsCardIndex_clampsOutOfRangeIndicesToZeroThroughFour() {
        assertEquals(0, clampSettingsCardIndex(-10))
        assertEquals(0, clampSettingsCardIndex(-1))
        assertEquals(0, clampSettingsCardIndex(0))
        assertEquals(3, clampSettingsCardIndex(3))
        assertEquals(4, clampSettingsCardIndex(4))
        assertEquals(4, clampSettingsCardIndex(5))
        assertEquals(4, clampSettingsCardIndex(99))
    }

    @Test
    fun resolveChecklistReminderBellState_prioritizesSkippedOverLiveChecklistAndActiveItem() {
        val liveChecklistReminder = sampleChecklistSchedule(
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )

        val state = resolveChecklistReminderBellState(
            activeChecklistReminder = liveChecklistReminder,
            isChecklistReminderSkipped = true,
            hasAnyActiveItemReminder = true,
        )

        assertEquals(ChecklistReminderBellVisualState.PAUSED, state)
    }

    @Test
    fun resolveChecklistReminderBellState_returnsLiveActiveOnlyWhenChecklistReminderHasLiveUpdate() {
        val liveChecklistReminder = sampleChecklistSchedule(
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )

        val state = resolveChecklistReminderBellState(
            activeChecklistReminder = liveChecklistReminder,
            isChecklistReminderSkipped = false,
            hasAnyActiveItemReminder = false,
        )

        assertEquals(ChecklistReminderBellVisualState.LIVE_ACTIVE, state)
    }

    @Test
    fun resolveChecklistReminderBellState_returnsSolidActiveNotLiveActiveWhenOnlyItemReminderIsActive() {
        val stateWithoutChecklistReminder = resolveChecklistReminderBellState(
            activeChecklistReminder = null,
            isChecklistReminderSkipped = false,
            hasAnyActiveItemReminder = true,
        )
        assertEquals(ChecklistReminderBellVisualState.ACTIVE, stateWithoutChecklistReminder)

        val standardChecklistReminder = sampleChecklistSchedule(
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = false,
        )
        val stateWithStandardChecklistAndItem = resolveChecklistReminderBellState(
            activeChecklistReminder = standardChecklistReminder,
            isChecklistReminderSkipped = false,
            hasAnyActiveItemReminder = true,
        )
        assertEquals(ChecklistReminderBellVisualState.ACTIVE, stateWithStandardChecklistAndItem)
    }

    @Test
    fun resolveChecklistReminderBellState_returnsActiveForStandardChecklistOrItemReminder() {
        val standardChecklistReminder = sampleChecklistSchedule(
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = false,
        )

        assertEquals(
            ChecklistReminderBellVisualState.ACTIVE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = standardChecklistReminder,
                isChecklistReminderSkipped = false,
                hasAnyActiveItemReminder = false,
            )
        )
        assertEquals(
            ChecklistReminderBellVisualState.ACTIVE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = null,
                isChecklistReminderSkipped = false,
                hasAnyActiveItemReminder = true,
            )
        )
    }

    @Test
    fun resolveChecklistReminderBellState_ignoresDisabledOrAutoRestoreScheduleWithStaleLiveFlagAndReturnsNone() {
        val disabledLiveReminder = sampleChecklistSchedule(
            isEnabled = false,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
        )
        val autoRestoreWithLiveFlag = sampleChecklistSchedule(
            isEnabled = true,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
        )

        assertEquals(
            ChecklistReminderBellVisualState.NONE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = disabledLiveReminder,
                isChecklistReminderSkipped = true,
                hasAnyActiveItemReminder = false,
            )
        )
        assertEquals(
            ChecklistReminderBellVisualState.NONE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = autoRestoreWithLiveFlag,
                isChecklistReminderSkipped = false,
                hasAnyActiveItemReminder = false,
            )
        )
    }

    @Test
    fun resolveChecklistReminderBellState_returnsNoneWhenNoRemindersActive() {
        val state = resolveChecklistReminderBellState(
            activeChecklistReminder = null,
            isChecklistReminderSkipped = false,
            hasAnyActiveItemReminder = false,
        )

        assertEquals(ChecklistReminderBellVisualState.NONE, state)
    }
}
