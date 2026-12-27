package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.local.ReminderEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [LiveSessionWindowMath] covering same-day windows, cross-midnight rollover,
 * equal start/end rejection, item-level KIND_REMINDER support, AUTO_RESTORE exclusions,
 * active window resolution, and timezone/DST stability.
 */
class LiveSessionWindowMathTest {

    @Test
    fun sameDayWindow_computesExactEndTimestampAndDuration() {
        val taipei = ZoneId.of("Asia/Taipei")
        val startMillis = LocalDateTime.of(2026, 11, 21, 8, 0).atZone(taipei).toInstant().toEpochMilli()
        val endMinuteOfDay = 9 * 60 + 30 // 09:30

        assertTrue(LiveSessionWindowMath.isValidWindow(8, 0, endMinuteOfDay))
        assertFalse(LiveSessionWindowMath.isCrossMidnight(8 * 60, endMinuteOfDay))
        assertEquals(90, LiveSessionWindowMath.computeDurationMinutes(8 * 60, endMinuteOfDay))

        val expectedEnd = LocalDateTime.of(2026, 11, 21, 9, 30).atZone(taipei).toInstant().toEpochMilli()
        val computed = LiveSessionWindowMath.computeWindowEndEpochMillis(
            startEpochMillis = startMillis,
            startHour = 8,
            startMinute = 0,
            windowEndMinuteOfDay = endMinuteOfDay,
            zone = taipei,
        )
        assertEquals(expectedEnd, computed)

        val reminder = ReminderEntity(
            id = 1L,
            checklistId = 10L,
            itemId = null,
            hour = 8,
            minute = 0,
            scheduleKind = ReminderEntity.KIND_REMINDER,
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = endMinuteOfDay,
        )
        assertTrue(LiveSessionWindowMath.isEligibleLiveSessionReminder(reminder))
        assertEquals(expectedEnd, LiveSessionWindowMath.computeWindowEndEpochMillis(reminder, startMillis, taipei))
    }

    @Test
    fun crossMidnightWindow_rollsOverToNextCalendarDayInInjectedZone() {
        val taipei = ZoneId.of("Asia/Taipei")
        val startMillis = LocalDateTime.of(2026, 11, 21, 23, 30).atZone(taipei).toInstant().toEpochMilli()
        val endMinuteOfDay = 1 * 60 + 15 // 01:15 next day

        assertTrue(LiveSessionWindowMath.isValidWindow(23, 30, endMinuteOfDay))
        assertTrue(LiveSessionWindowMath.isCrossMidnight(23 * 60 + 30, endMinuteOfDay))
        assertEquals(105, LiveSessionWindowMath.computeDurationMinutes(23 * 60 + 30, endMinuteOfDay))

        val expectedEnd = LocalDateTime.of(2026, 11, 22, 1, 15).atZone(taipei).toInstant().toEpochMilli()
        val computed = LiveSessionWindowMath.computeWindowEndEpochMillis(
            startEpochMillis = startMillis,
            startHour = 23,
            startMinute = 30,
            windowEndMinuteOfDay = endMinuteOfDay,
            zone = taipei,
        )
        assertEquals(expectedEnd, computed)

        // Boundary 23:59 -> 00:00 (1 minute cross-midnight)
        val almostMidnightStart = LocalDateTime.of(2026, 12, 31, 23, 59).atZone(taipei).toInstant().toEpochMilli()
        val newYearEnd = LocalDateTime.of(2027, 1, 1, 0, 0).atZone(taipei).toInstant().toEpochMilli()
        assertEquals(1, LiveSessionWindowMath.computeDurationMinutes(1439, 0))
        assertEquals(
            newYearEnd,
            LiveSessionWindowMath.computeWindowEndEpochMillis(almostMidnightStart, 23, 59, 0, taipei)
        )
    }

    @Test
    fun equalStartAndEndOrOutOfRangeValues_areRejected() {
        val utc = ZoneId.of("UTC")
        val startMillis = LocalDateTime.of(2026, 8, 1, 8, 15).atZone(utc).toInstant().toEpochMilli()
        val sameMinute = 8 * 60 + 15

        assertFalse(LiveSessionWindowMath.isValidWindow(8, 15, sameMinute))
        assertFalse(LiveSessionWindowMath.isValidWindow(8, 15, null))
        assertFalse(LiveSessionWindowMath.isValidWindow(8, 15, -1))
        assertFalse(LiveSessionWindowMath.isValidWindow(8, 15, 1440))
        assertFalse(LiveSessionWindowMath.isValidWindow(-1, 0, 60))
        assertFalse(LiveSessionWindowMath.isValidWindow(24, 0, 60))
        assertFalse(LiveSessionWindowMath.isValidWindow(8, 60, 600))
        assertNull(LiveSessionWindowMath.computeDurationMinutes(sameMinute, sameMinute))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(startMillis, 8, 15, sameMinute, utc))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(startMillis, 8, 15, null, utc))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(startMillis, 8, 15, 1440, utc))

        val equalReminder = ReminderEntity(
            id = 2L,
            checklistId = 10L,
            itemId = null,
            hour = 8,
            minute = 15,
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = sameMinute,
        )
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(equalReminder))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(equalReminder, startMillis, utc))
    }

    @Test
    fun itemLevelReminderIsEligibleWhileAutoRestoreAndDisabledAreExcluded() {
        val utc = ZoneId.of("UTC")
        val startMillis = LocalDateTime.of(2026, 8, 1, 8, 0).atZone(utc).toInstant().toEpochMilli()
        val expectedEnd = LocalDateTime.of(2026, 8, 1, 9, 0).atZone(utc).toInstant().toEpochMilli()

        val autoRestore = ReminderEntity(
            id = 3L,
            checklistId = 10L,
            itemId = null,
            hour = 8,
            minute = 0,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
        )
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(autoRestore))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(autoRestore, startMillis, utc))

        val itemAutoRestore = ReminderEntity(
            id = 40L,
            checklistId = 10L,
            itemId = 99L,
            hour = 8,
            minute = 0,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
        )
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(itemAutoRestore))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(itemAutoRestore, startMillis, utc))

        val itemLevel = ReminderEntity(
            id = 4L,
            checklistId = 10L,
            itemId = 99L,
            hour = 8,
            minute = 0,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
        )
        assertTrue(LiveSessionWindowMath.isEligibleLiveSessionReminder(itemLevel))
        assertEquals(expectedEnd, LiveSessionWindowMath.computeWindowEndEpochMillis(itemLevel, startMillis, utc))

        val disabledLive = ReminderEntity(
            id = 5L,
            checklistId = 10L,
            itemId = null,
            hour = 8,
            minute = 0,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = false,
            windowEndMinuteOfDay = 540,
        )
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(disabledLive))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(disabledLive, startMillis, utc))
    }

    @Test
    fun dstTransition_resolvesFutureEndTimestampCleanly() {
        val newYork = ZoneId.of("America/New_York")
        // Spring-forward: 2026-03-08 01:30 EST -> 03:30 EDT (1 hour elapsed wall clock)
        val springStart = LocalDateTime.of(2026, 3, 8, 1, 30).atZone(newYork).toInstant().toEpochMilli()
        val springEnd = LiveSessionWindowMath.computeWindowEndEpochMillis(
            startEpochMillis = springStart,
            startHour = 1,
            startMinute = 30,
            windowEndMinuteOfDay = 3 * 60 + 30,
            zone = newYork,
        )
        assertEquals(
            LocalDateTime.of(2026, 3, 8, 3, 30).atZone(newYork).toInstant().toEpochMilli(),
            springEnd,
        )

        // Fall-back: 2026-11-01 00:30 EDT -> 02:30 EST
        val fallStart = LocalDateTime.of(2026, 11, 1, 0, 30).atZone(newYork).toInstant().toEpochMilli()
        val fallEnd = LiveSessionWindowMath.computeWindowEndEpochMillis(
            startEpochMillis = fallStart,
            startHour = 0,
            startMinute = 30,
            windowEndMinuteOfDay = 2 * 60 + 30,
            zone = newYork,
        )
        assertEquals(
            LocalDateTime.of(2026, 11, 1, 2, 30).atZone(newYork).toInstant().toEpochMilli(),
            fallEnd,
        )
    }

    @Test
    fun resolveActiveWindowForNow_handlesSameDayCrossMidnightWeekdaysAndTargetDate() {
        val taipei = ZoneId.of("Asia/Taipei")

        // 1. Same-day window 08:00..10:00 (2026-11-20 is Friday)
        val sameDayRem = ReminderEntity(
            id = 10L,
            checklistId = 1L,
            itemId = 77L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 600,
        )
        val sameDayStart = LocalDateTime.of(2026, 11, 20, 8, 0).atZone(taipei).toInstant().toEpochMilli()
        val sameDayEnd = LocalDateTime.of(2026, 11, 20, 10, 0).atZone(taipei).toInstant().toEpochMilli()
        val insideMorning = LocalDateTime.of(2026, 11, 20, 8, 30).atZone(taipei).toInstant().toEpochMilli()
        val beforeMorning = LocalDateTime.of(2026, 11, 20, 7, 59).atZone(taipei).toInstant().toEpochMilli()

        assertEquals(
            ActiveWindowBounds(sameDayStart, sameDayEnd),
            LiveSessionWindowMath.resolveActiveWindowForNow(sameDayRem, insideMorning, taipei),
        )
        assertNull(LiveSessionWindowMath.resolveActiveWindowForNow(sameDayRem, beforeMorning, taipei))
        assertNull(LiveSessionWindowMath.resolveActiveWindowForNow(sameDayRem, sameDayEnd, taipei))
        assertNull(
            LiveSessionWindowMath.resolveActiveWindowForNow(
                sameDayRem.copy(isEnabled = false),
                insideMorning,
                taipei,
            ),
        )

        // 2. Cross-midnight 22:00..02:00 on weekdays (Mon..Fri = 0x1F)
        val crossNightRem = ReminderEntity(
            id = 11L,
            checklistId = 1L,
            itemId = 88L,
            hour = 22,
            minute = 0,
            repeatDaysBitmask = 0x1F,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 120,
        )
        val friNightStart = LocalDateTime.of(2026, 11, 20, 22, 0).atZone(taipei).toInstant().toEpochMilli()
        val satEarlyEnd = LocalDateTime.of(2026, 11, 21, 2, 0).atZone(taipei).toInstant().toEpochMilli()
        val fri2300 = LocalDateTime.of(2026, 11, 20, 23, 0).atZone(taipei).toInstant().toEpochMilli()
        val sat0030 = LocalDateTime.of(2026, 11, 21, 0, 30).atZone(taipei).toInstant().toEpochMilli()
        val mon0030 = LocalDateTime.of(2026, 11, 23, 0, 30).atZone(taipei).toInstant().toEpochMilli()

        assertEquals(
            ActiveWindowBounds(friNightStart, satEarlyEnd),
            LiveSessionWindowMath.resolveActiveWindowForNow(crossNightRem, fri2300, taipei),
        )
        assertEquals(
            ActiveWindowBounds(friNightStart, satEarlyEnd),
            LiveSessionWindowMath.resolveActiveWindowForNow(crossNightRem, sat0030, taipei),
        )
        // Sunday is not in Mon..Fri mask so Monday 00:30 must NOT match
        assertNull(LiveSessionWindowMath.resolveActiveWindowForNow(crossNightRem, mon0030, taipei))

        // 3. Specific target date: tomorrow must NOT trigger today; matching date triggers
        val tomorrowEpochDay = LocalDate.of(2026, 11, 21).toEpochDay()
        val futureDateRem = sameDayRem.copy(targetDateEpochDay = tomorrowEpochDay)
        assertNull(LiveSessionWindowMath.resolveActiveWindowForNow(futureDateRem, insideMorning, taipei))

        val tomorrowMorning = LocalDateTime.of(2026, 11, 21, 9, 0).atZone(taipei).toInstant().toEpochMilli()
        val tomorrowStart = LocalDateTime.of(2026, 11, 21, 8, 0).atZone(taipei).toInstant().toEpochMilli()
        val tomorrowEnd = LocalDateTime.of(2026, 11, 21, 10, 0).atZone(taipei).toInstant().toEpochMilli()
        assertEquals(
            ActiveWindowBounds(tomorrowStart, tomorrowEnd),
            LiveSessionWindowMath.resolveActiveWindowForNow(futureDateRem, tomorrowMorning, taipei),
        )
    }

    @Test
    fun liveUpdateKind_supports24HrAlwaysOnAndFiniteWindowWhileExcludingInvalidOrDisabled() {
        val taipei = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 20, 9, 0).atZone(taipei).toInstant().toEpochMilli()

        assertEquals("LIVE_UPDATE", ReminderEntity.KIND_LIVE_UPDATE)

        // 1. 24hr always-on single-item and checklist KIND_LIVE_UPDATE
        val alwaysOnItem = ReminderEntity(
            id = 20L,
            checklistId = 1L,
            itemId = 55L,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "💊",
        )
        assertTrue(LiveSessionWindowMath.isAlwaysOnLiveReminder(alwaysOnItem))
        assertTrue(LiveSessionWindowMath.isEligibleLiveSessionReminder(alwaysOnItem))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(alwaysOnItem, now, taipei))
        assertNull(LiveSessionWindowMath.resolveActiveWindowForNow(alwaysOnItem, now, taipei))

        val alwaysOnChecklist = alwaysOnItem.copy(id = 21L, itemId = null, liveIconEmoji = "🎒")
        assertTrue(LiveSessionWindowMath.isAlwaysOnLiveReminder(alwaysOnChecklist))
        assertTrue(LiveSessionWindowMath.isEligibleLiveSessionReminder(alwaysOnChecklist))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(alwaysOnChecklist, now, taipei))
        assertNull(LiveSessionWindowMath.resolveActiveWindowForNow(alwaysOnChecklist, now, taipei))

        // 2. Disabled or liveUpdateEnabled=false KIND_LIVE_UPDATE is excluded
        assertFalse(LiveSessionWindowMath.isAlwaysOnLiveReminder(alwaysOnItem.copy(isEnabled = false)))
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(alwaysOnItem.copy(isEnabled = false)))
        assertFalse(LiveSessionWindowMath.isAlwaysOnLiveReminder(alwaysOnItem.copy(liveUpdateEnabled = false)))
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(alwaysOnItem.copy(liveUpdateEnabled = false)))

        // 3. Finite-window KIND_LIVE_UPDATE (same-day and cross-midnight) is eligible and not always-on
        val finiteLiveUpdate = ReminderEntity(
            id = 22L,
            checklistId = 1L,
            itemId = 55L,
            hour = 8,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 600,
        )
        val expectedStart = LocalDateTime.of(2026, 11, 20, 8, 0).atZone(taipei).toInstant().toEpochMilli()
        val expectedEnd = LocalDateTime.of(2026, 11, 20, 10, 0).atZone(taipei).toInstant().toEpochMilli()
        assertFalse(LiveSessionWindowMath.isAlwaysOnLiveReminder(finiteLiveUpdate))
        assertTrue(LiveSessionWindowMath.isEligibleLiveSessionReminder(finiteLiveUpdate))
        assertEquals(expectedEnd, LiveSessionWindowMath.computeWindowEndEpochMillis(finiteLiveUpdate, expectedStart, taipei))
        assertEquals(
            ActiveWindowBounds(expectedStart, expectedEnd),
            LiveSessionWindowMath.resolveActiveWindowForNow(finiteLiveUpdate, now, taipei),
        )

        val equalStartEndLive = finiteLiveUpdate.copy(windowEndMinuteOfDay = 480)
        assertFalse(LiveSessionWindowMath.isAlwaysOnLiveReminder(equalStartEndLive))
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(equalStartEndLive))

        // 4. Legacy KIND_REMINDER or KIND_AUTO_RESTORE with windowEndMinuteOfDay == null are never always-on
        val legacyWithoutEnd = alwaysOnItem.copy(scheduleKind = "REMINDER")
        assertFalse(LiveSessionWindowMath.isAlwaysOnLiveReminder(legacyWithoutEnd))
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(legacyWithoutEnd))

        val autoRestoreWithoutEnd = alwaysOnItem.copy(scheduleKind = "AUTO_RESTORE")
        assertFalse(LiveSessionWindowMath.isAlwaysOnLiveReminder(autoRestoreWithoutEnd))
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(autoRestoreWithoutEnd))
    }
}
