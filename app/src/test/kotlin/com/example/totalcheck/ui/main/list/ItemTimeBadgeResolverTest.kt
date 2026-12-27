package com.example.totalcheck.ui.main.list

import com.example.totalcheck.data.local.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for UI-27 single-slot time badge priority ([resolveItemTimeBadge], ADR-011).
 */
class ItemTimeBadgeResolverTest {

    private fun sampleReminder(
        id: Long = 1L,
        isEnabled: Boolean = true,
        hour: Int = 9,
        minute: Int = 30,
        repeatDaysBitmask: Int = 0b1111111,
    ): ReminderEntity = ReminderEntity(
        id = id,
        checklistId = 1L,
        itemId = 10L,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        scheduleKind = "REMINDER",
        isEnabled = isEnabled,
    )

    private fun sampleAutoRestore(
        id: Long = 2L,
        isEnabled: Boolean = true,
        hour: Int = 4,
        minute: Int = 0,
        repeatDaysBitmask: Int = 0b1111111,
    ): ReminderEntity = ReminderEntity(
        id = id,
        checklistId = 1L,
        itemId = 10L,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        scheduleKind = "AUTO_RESTORE",
        isEnabled = isEnabled,
    )

    @Test
    fun resolveItemTimeBadge_prioritizesEnabledReminderOverAutoRestoreWhenChecked() {
        val reminder = sampleReminder(id = 11L, hour = 8, minute = 15)
        val autoRestore = sampleAutoRestore(id = 22L, hour = 3, minute = 45)

        val resolved = resolveItemTimeBadge(
            activeItemReminder = reminder,
            activeItemAutoRestore = autoRestore,
            isChecked = true,
            isReminderSkippedOnce = false,
        )

        assertEquals(ItemTimeBadgeKind.REMINDER, resolved!!.kind)
        assertEquals(11L, resolved.schedule.id)
        assertEquals(8, resolved.schedule.hour)
        assertEquals(15, resolved.schedule.minute)
        assertFalse(resolved.isSkippedOnce)
    }

    @Test
    fun resolveItemTimeBadge_hidesAutoRestoreWhenItemIsUnchecked() {
        val autoRestore = sampleAutoRestore(id = 22L)

        val resolved = resolveItemTimeBadge(
            activeItemReminder = null,
            activeItemAutoRestore = autoRestore,
            isChecked = false,
            isReminderSkippedOnce = false,
        )

        assertNull(resolved)
    }

    @Test
    fun resolveItemTimeBadge_showsAutoRestoreWhenCheckedWithoutReminderAndNeverAppliesSkippedOnce() {
        val autoRestore = sampleAutoRestore(id = 22L, hour = 4, minute = 30)

        val resolved = resolveItemTimeBadge(
            activeItemReminder = null,
            activeItemAutoRestore = autoRestore,
            isChecked = true,
            isReminderSkippedOnce = true,
        )

        assertEquals(ItemTimeBadgeKind.AUTO_RESTORE, resolved!!.kind)
        assertEquals(22L, resolved.schedule.id)
        assertEquals(4, resolved.schedule.hour)
        assertEquals(30, resolved.schedule.minute)
        assertFalse(resolved.isSkippedOnce)
    }

    @Test
    fun resolveItemTimeBadge_fallsBackToAutoRestoreWhenReminderIsDisabledAndItemIsChecked() {
        val disabledReminder = sampleReminder(id = 11L, isEnabled = false)
        val enabledAutoRestore = sampleAutoRestore(id = 22L, hour = 5, minute = 0)

        val resolved = resolveItemTimeBadge(
            activeItemReminder = disabledReminder,
            activeItemAutoRestore = enabledAutoRestore,
            isChecked = true,
            isReminderSkippedOnce = true,
        )

        assertEquals(ItemTimeBadgeKind.AUTO_RESTORE, resolved!!.kind)
        assertEquals(22L, resolved.schedule.id)
        assertFalse(resolved.isSkippedOnce)
    }

    @Test
    fun resolveItemTimeBadge_returnsNullWhenAutoRestoreIsDisabled() {
        val disabledAutoRestore = sampleAutoRestore(id = 22L, isEnabled = false)

        val resolved = resolveItemTimeBadge(
            activeItemReminder = null,
            activeItemAutoRestore = disabledAutoRestore,
            isChecked = true,
            isReminderSkippedOnce = false,
        )

        assertNull(resolved)
    }

    @Test
    fun resolveItemTimeBadge_preservesSkippedOnceFlagForEnabledReminder() {
        val reminder = sampleReminder(id = 11L, isEnabled = true, repeatDaysBitmask = 0b0011111)

        val resolved = resolveItemTimeBadge(
            activeItemReminder = reminder,
            activeItemAutoRestore = sampleAutoRestore(id = 22L),
            isChecked = false,
            isReminderSkippedOnce = true,
        )

        assertEquals(ItemTimeBadgeKind.REMINDER, resolved!!.kind)
        assertEquals(11L, resolved.schedule.id)
        assertTrue(resolved.isSkippedOnce)
    }
}
