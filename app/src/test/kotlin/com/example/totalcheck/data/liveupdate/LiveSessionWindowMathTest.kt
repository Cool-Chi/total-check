package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.local.ReminderEntity
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [LiveSessionWindowMath] covering same-day windows, cross-midnight rollover,
 * equal start/end rejection, AUTO_RESTORE and item-level exclusions, and timezone/DST stability.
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
    fun autoRestoreItemLevelAndDisabledReminders_areExcludedFromLiveSession() {
        val utc = ZoneId.of("UTC")
        val startMillis = LocalDateTime.of(2026, 8, 1, 8, 0).atZone(utc).toInstant().toEpochMilli()

        val autoRestore = ReminderEntity(
            id = 3L,
            checklistId = 10L,
            itemId = null,
            hour = 8,
            minute = 0,
            scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 9 * 60,
        )
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(autoRestore))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(autoRestore, startMillis, utc))

        val itemLevel = ReminderEntity(
            id = 4L,
            checklistId = 10L,
            itemId = 99L,
            hour = 8,
            minute = 0,
            scheduleKind = ReminderEntity.KIND_REMINDER,
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 9 * 60,
        )
        assertFalse(LiveSessionWindowMath.isEligibleLiveSessionReminder(itemLevel))
        assertNull(LiveSessionWindowMath.computeWindowEndEpochMillis(itemLevel, startMillis, utc))

        val disabledLive = ReminderEntity(
            id = 5L,
            checklistId = 10L,
            itemId = null,
            hour = 8,
            minute = 0,
            scheduleKind = ReminderEntity.KIND_REMINDER,
            liveUpdateEnabled = false,
            windowEndMinuteOfDay = 9 * 60,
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
}
