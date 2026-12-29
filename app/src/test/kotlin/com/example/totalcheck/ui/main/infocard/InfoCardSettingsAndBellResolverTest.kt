package com.example.totalcheck.ui.main.infocard

import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.ChecklistLiveIconEmojiCodec
import com.example.totalcheck.data.preferences.LiveSessionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * Pure JVM tests for UI-19 5-card settings index mapping (#2), UI-16 checklist bell priority (#4, ADR-011),
 * and UI-22d live session contract & countdown formatting.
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

    @Test
    fun checklistLiveSessionActions_exposesDurationStartStopAndPermissionCallbacks() {
        val startedDurations = ArrayList<Long>()
        var stopCount = 0
        var deniedCount = 0
        val actions = ChecklistLiveSessionActions(
            onStartManualLiveSession = { minutes -> startedDurations.add(minutes) },
            onStopLiveSession = { stopCount += 1 },
            onNotificationPermissionDenied = { deniedCount += 1 },
        )

        actions.onStartManualLiveSession(60L)
        actions.onStartManualLiveSession(240L)
        actions.onStopLiveSession()
        actions.onNotificationPermissionDenied()

        assertEquals(listOf(60L, 240L), startedDurations)
        assertEquals(1, stopCount)
        assertEquals(1, deniedCount)
    }

    @Test
    fun formatLiveSessionEndTime_formatsZeroPadded24HourTimeInGivenZone() {
        val utcMorning = Instant.parse("2026-04-12T08:05:00Z").toEpochMilli()
        val utcEvening = Instant.parse("2026-04-12T21:45:00Z").toEpochMilli()

        assertEquals("08:05", formatLiveSessionEndTime(utcMorning, ZoneId.of("UTC")))
        assertEquals("21:45", formatLiveSessionEndTime(utcEvening, ZoneId.of("UTC")))
        assertEquals("16:05", formatLiveSessionEndTime(utcMorning, ZoneId.of("Asia/Taipei")))
    }

    @Test
    fun computeRemainingLiveSessionMinutes_roundsUpPositiveRemaindersAndClampsExpiredToZero() {
        val endAt = 1_000_000L

        assertEquals(0L, computeRemainingLiveSessionMinutes(endAtMillis = endAt, nowMillis = endAt + 5_000L))
        assertEquals(0L, computeRemainingLiveSessionMinutes(endAtMillis = endAt, nowMillis = endAt))
        assertEquals(1L, computeRemainingLiveSessionMinutes(endAtMillis = endAt, nowMillis = endAt - 1L))
        assertEquals(1L, computeRemainingLiveSessionMinutes(endAtMillis = endAt, nowMillis = endAt - 60_000L))
        assertEquals(2L, computeRemainingLiveSessionMinutes(endAtMillis = endAt, nowMillis = endAt - 60_001L))
        assertEquals(120L, computeRemainingLiveSessionMinutes(endAtMillis = endAt, nowMillis = endAt - 7_200_000L))
    }

    @Test
    fun resolveChecklistReminderBellState_recognizesStandaloneChecklistLiveUpdateAndIsolatesItemLiveUpdate() {
        val standaloneChecklistLive = ReminderEntity(
            id = 50L,
            checklistId = 10L,
            itemId = null,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
        )
        assertEquals(
            ChecklistReminderBellVisualState.LIVE_ACTIVE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = null,
                isChecklistReminderSkipped = false,
                hasAnyActiveItemReminder = false,
                activeChecklistLiveUpdate = standaloneChecklistLive,
            ),
        )

        // Strict isolation: item-scoped KIND_LIVE_UPDATE must never light UI-16 as LIVE_ACTIVE
        val itemScopedLive = standaloneChecklistLive.copy(id = 51L, itemId = 99L)
        assertEquals(
            ChecklistReminderBellVisualState.NONE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = null,
                isChecklistReminderSkipped = false,
                hasAnyActiveItemReminder = false,
                activeChecklistLiveUpdate = itemScopedLive,
            ),
        )

        // Disabled checklist KIND_LIVE_UPDATE must not light UI-16
        assertEquals(
            ChecklistReminderBellVisualState.NONE,
            resolveChecklistReminderBellState(
                activeChecklistReminder = null,
                isChecklistReminderSkipped = false,
                hasAnyActiveItemReminder = false,
                activeChecklistLiveUpdate = standaloneChecklistLive.copy(isEnabled = false),
            ),
        )

        // Skipped checklist reminder still takes priority over standalone checklist live update
        val standardChecklistReminder = sampleChecklistSchedule(isEnabled = true, scheduleKind = "REMINDER")
        assertEquals(
            ChecklistReminderBellVisualState.PAUSED,
            resolveChecklistReminderBellState(
                activeChecklistReminder = standardChecklistReminder,
                isChecklistReminderSkipped = true,
                hasAnyActiveItemReminder = false,
                activeChecklistLiveUpdate = standaloneChecklistLive,
            ),
        )
    }

    @Test
    fun isLiveSessionCurrentlyActive_handlesAlwaysOnAndTimedSessions() {
        val alwaysOnSession = ActiveLiveSessionRecord(
            checklistId = 10L,
            itemId = null,
            startAtMillis = 1_000L,
            endAtMillis = 0L,
            source = LiveSessionSource.SCHEDULED,
            dismissed = false,
            isAlwaysOn = true,
        )
        assertTrue(isLiveSessionCurrentlyActive(alwaysOnSession, nowMillis = 999_999_999L))
        assertFalse(isLiveSessionCurrentlyActive(alwaysOnSession.copy(dismissed = true), nowMillis = 2_000L))

        val twoHourManualSession = ActiveLiveSessionRecord(
            checklistId = 10L,
            itemId = null,
            startAtMillis = 1_000L,
            endAtMillis = 7_201_000L,
            source = LiveSessionSource.MANUAL,
            dismissed = false,
            isAlwaysOn = false,
        )
        assertTrue(isLiveSessionCurrentlyActive(twoHourManualSession, nowMillis = 7_200_999L))
        assertFalse(isLiveSessionCurrentlyActive(twoHourManualSession, nowMillis = 7_201_000L))
        assertFalse(isLiveSessionCurrentlyActive(null, nowMillis = 2_000L))
    }

    @Test
    fun checklistLiveSessionActions_wiresAlwaysOnToggleAndLiveIconSpecCallback() {
        var toggledState: Boolean? = null
        val selectedSpecs = ArrayList<String?>()
        val actions = ChecklistLiveSessionActions(
            onStartManualLiveSession = {},
            onStopLiveSession = {},
            onToggleAlwaysOn = { toggledState = it },
            onSelectLiveIconEmoji = { selectedSpecs.add(it) },
            onNotificationPermissionDenied = {},
        )

        actions.onToggleAlwaysOn(true)
        assertEquals(true, toggledState)
        actions.onToggleAlwaysOn(false)
        assertEquals(false, toggledState)
        actions.onSelectLiveIconEmoji("icon:luggage")
        actions.onSelectLiveIconEmoji(null)
        assertEquals(listOf("icon:luggage", null), selectedSpecs)
    }

    @Test
    fun checklistLiveDurationOption_definesOneHourFourHoursAndAlwaysOnSpec() {
        assertEquals(3, ChecklistLiveDurationOption.entries.size)
        assertEquals(60L, ChecklistLiveDurationOption.ONE_HOUR.durationMinutes)
        assertEquals(240L, ChecklistLiveDurationOption.FOUR_HOURS.durationMinutes)
        assertNull(ChecklistLiveDurationOption.ALWAYS_ON.durationMinutes)
    }

    @Test
    fun formatLiveCountdownHms_formatsPreciseSecondsAndClampsExpiredToZero() {
        assertEquals("00:00:00", formatLiveCountdownHms(-5_000L))
        assertEquals("00:00:00", formatLiveCountdownHms(0L))
        assertEquals("00:00:01", formatLiveCountdownHms(1L))
        assertEquals("00:00:01", formatLiveCountdownHms(1_000L))
        assertEquals("00:00:59", formatLiveCountdownHms(59_000L))
        assertEquals("00:01:00", formatLiveCountdownHms(59_001L))
        assertEquals("01:01:01", formatLiveCountdownHms(3_661_000L))
        assertEquals("04:00:00", formatLiveCountdownHms(14_400_000L))
    }

    @Test
    fun checklistLiveIconEmojiCodec_roundTripsLiveIconSpecTokensAndFiltersLegacyBareEmoji() {
        val encoded = ChecklistLiveIconEmojiCodec.serializeMap(
            mapOf(
                1L to "icon:luggage",
                2L to "icon:umbrella",
                3L to "text:帶藥",
                4L to "🎒",
                0L to "icon:key",
                5L to "   ",
                6L to "icon:unknown_key",
            ),
        )
        val decoded = ChecklistLiveIconEmojiCodec.deserializeMap(encoded)
        assertEquals(
            mapOf(
                1L to "icon:luggage",
                2L to "icon:umbrella",
                3L to "text:帶藥",
            ),
            decoded,
        )
        assertEquals(emptyMap<Long, String>(), ChecklistLiveIconEmojiCodec.deserializeMap("{invalid json"))
    }
}
