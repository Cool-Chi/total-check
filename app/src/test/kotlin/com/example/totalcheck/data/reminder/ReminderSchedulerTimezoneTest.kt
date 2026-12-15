package com.example.totalcheck.data.reminder

import com.example.totalcheck.data.local.ReminderEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering cross-midnight, DST Spring-Forward / Fall-Back transitions,
 * [ReminderScheduleEngine] with fake [AlarmGateway], and [ReminderFormatter] with fake
 * [ReminderStringProvider] across explicit [ZoneId]s.
 */
class ReminderSchedulerTimezoneTest {

    private class FakeAlarmGateway(
        var exactAllowed: Boolean = true,
        var throwSecurityOnExact: Boolean = false,
    ) : AlarmGateway {
        val events = ArrayList<String>()

        override fun canScheduleExactAlarms(): Boolean = exactAllowed

        override fun setAlarmClock(triggerAtMillis: Long, checklistId: Long, target: AlarmTarget) {
            if (throwSecurityOnExact) throw SecurityException("revoked")
            events.add("alarmClock:$triggerAtMillis:cl=$checklistId:$target")
        }

        override fun setExactAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
            if (throwSecurityOnExact) throw SecurityException("revoked")
            events.add("exactIdle:$triggerAtMillis:$target")
        }

        override fun setAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
            events.add("inexactIdle:$triggerAtMillis:$target")
        }

        override fun cancelFireAlarm(reminderId: Long) {
            events.add("cancelFire:$reminderId")
        }

        override fun cancelSnoozeAlarm(reminderId: Long, stableKey: Long) {
            events.add("cancelSnooze:$reminderId:$stableKey")
        }
    }

    private object FakeReminderStrings : ReminderStringProvider {
        private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        override fun repeatOnce(): String = "Once"
        override fun repeatDaily(): String = "Daily"
        override fun repeatWeekdays(): String = "Weekdays"
        override fun repeatWeekends(): String = "Weekends"
        override fun dayShort(dayOfWeekIndex: Int): String = days[dayOfWeekIndex.coerceIn(0, 6)]
        override fun dayPrefixShort(joinedDays: String): String = joinedDays
    }

    @Test
    fun crossMidnight_rollsToNextCalendarDayInExplicitZone() {
        val taipei = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 8, 15, 23, 55).atZone(taipei).toInstant().toEpochMilli()

        val next = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 0,
            minute = 10,
            repeatDaysBitmask = 0,
            nowMillis = now,
            zone = taipei,
        )
        val expected = LocalDateTime.of(2026, 8, 16, 0, 10).atZone(taipei).toInstant().toEpochMilli()
        assertEquals(expected, next)
    }

    @Test
    fun dstSpringForwardAndFallBack_produceValidFutureInstantsWithoutStalling() {
        val newYork = ZoneId.of("America/New_York")

        // 2026-03-08 is US Spring-Forward (02:00 -> 03:00 gap). Scheduling 02:30 at 01:30 must resolve forward cleanly.
        val beforeSpringGap = LocalDateTime.of(2026, 3, 8, 1, 30).atZone(newYork).toInstant().toEpochMilli()
        val springTrigger = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 2,
            minute = 30,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            nowMillis = beforeSpringGap,
            zone = newYork,
        )
        assertTrue(springTrigger > beforeSpringGap)
        val springZdt = Instant.ofEpochMilli(springTrigger).atZone(newYork)
        assertEquals(LocalDate.of(2026, 3, 8), springZdt.toLocalDate())
        assertEquals(3, springZdt.hour) // Java time advances gap 02:30 -> 03:30 EDT

        // Skip-once from the Spring-Forward day must land on 2026-03-09 02:30 EDT (valid wall time)
        val afterSkipSpring = ReminderScheduler.computeNextOccurrenceAfterSkip(
            hour = 2,
            minute = 30,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            currentTriggerEpochMillis = springTrigger,
            nowMillis = beforeSpringGap,
            zone = newYork,
        )
        val afterSkipZdt = Instant.ofEpochMilli(afterSkipSpring).atZone(newYork)
        assertEquals(LocalDate.of(2026, 3, 9), afterSkipZdt.toLocalDate())
        assertEquals(2, afterSkipZdt.hour)
        assertEquals(30, afterSkipZdt.minute)

        // 2026-11-01 is US Fall-Back (01:00..01:59 occurs twice). Scheduling 01:30 at 00:30 must land on 2026-11-01.
        val beforeFallBack = LocalDateTime.of(2026, 11, 1, 0, 30).atZone(newYork).toInstant().toEpochMilli()
        val fallTrigger = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 1,
            minute = 30,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            nowMillis = beforeFallBack,
            zone = newYork,
        )
        assertTrue(fallTrigger > beforeFallBack)
        val fallZdt = Instant.ofEpochMilli(fallTrigger).atZone(newYork)
        assertEquals(LocalDate.of(2026, 11, 1), fallZdt.toLocalDate())
        assertEquals(1, fallZdt.hour)
        assertEquals(30, fallZdt.minute)
    }

    @Test
    fun scheduleEngine_routesAlarmKindsFallbacksCancellationsAndSnooze() {
        val zone = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 7, 1, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val futureTrigger = LocalDateTime.of(2026, 7, 1, 11, 0).atZone(zone).toInstant().toEpochMilli()

        val gateway = FakeAlarmGateway(exactAllowed = true)
        val engine = ReminderScheduleEngine(alarmGateway = gateway, clock = { now }, zoneProvider = { zone })

        // Normal reminder uses setAlarmClock
        engine.scheduleReminder(
            ReminderEntity(
                id = 5L,
                checklistId = 2L,
                hour = 11,
                minute = 0,
                triggerEpochMillis = futureTrigger,
                isEnabled = true,
                scheduleKind = ReminderEntity.KIND_REMINDER,
            )
        )
        assertEquals(1, gateway.events.size)
        assertTrue(gateway.events[0].startsWith("alarmClock:$futureTrigger:cl=2:"))

        // Auto-restore uses setExactAndAllowWhileIdle
        gateway.events.clear()
        engine.scheduleReminder(
            ReminderEntity(
                id = 6L,
                checklistId = 2L,
                itemId = 99L,
                hour = 11,
                minute = 0,
                triggerEpochMillis = futureTrigger,
                isEnabled = true,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
            )
        )
        assertEquals(1, gateway.events.size)
        assertTrue(gateway.events[0].startsWith("exactIdle:$futureTrigger:"))

        // SecurityException falls back smoothly to setAndAllowWhileIdle
        gateway.events.clear()
        gateway.throwSecurityOnExact = true
        engine.scheduleSnooze(
            reminderId = 0L,
            checklistId = 3L,
            itemId = 7L,
            onlyIfUnchecked = true,
            delayMinutes = 15,
        )
        val expectedSnoozeAt = now + 15 * 60_000L
        assertEquals(1, gateway.events.size)
        assertTrue(gateway.events[0].startsWith("inexactIdle:$expectedSnoozeAt:"))
        assertTrue(gateway.events[0].contains("stableKey=-100")) // -(3 * 31 + 7) = -100

        // Expired specific-date reminder cancels instead of scheduling
        gateway.events.clear()
        gateway.throwSecurityOnExact = false
        engine.scheduleReminder(
            ReminderEntity(
                id = 8L,
                checklistId = 2L,
                hour = 9,
                minute = 0,
                repeatDaysBitmask = 0,
                targetDateEpochDay = LocalDate.of(2026, 6, 30).toEpochDay(),
                triggerEpochMillis = 0L,
                isEnabled = true,
            )
        )
        assertEquals(listOf("cancelFire:8", "cancelSnooze:8:8"), gateway.events)
    }

    @Test
    fun formatter_withStringProviderAndExplicitZone_formatsDeterministicallyAcrossZones() {
        // 2026-06-15 20:00 UTC is Mon 20:00 in UTC, but Tue 2026-06-16 04:00 in Asia/Taipei
        val instantMillis = LocalDateTime.of(2026, 6, 15, 20, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()

        val utcFormatted = ReminderFormatter.formatNextOccurrence(
            strings = FakeReminderStrings,
            triggerEpochMillis = instantMillis,
            zone = ZoneId.of("UTC"),
            referenceDate = LocalDate.of(2026, 6, 15),
        )
        assertEquals("Mon 20:00", utcFormatted)

        val taipeiFormatted = ReminderFormatter.formatNextOccurrence(
            strings = FakeReminderStrings,
            triggerEpochMillis = instantMillis,
            zone = ZoneId.of("Asia/Taipei"),
            referenceDate = LocalDate.of(2026, 6, 15),
        )
        assertEquals("Tue 04:00", taipeiFormatted)

        // >= 7 days apart includes month/day prefix
        val farFormatted = ReminderFormatter.formatNextOccurrence(
            strings = FakeReminderStrings,
            triggerEpochMillis = instantMillis,
            zone = ZoneId.of("UTC"),
            referenceDate = LocalDate.of(2026, 6, 1),
        )
        assertEquals("6/15 (Mon) 20:00", farFormatted)

        assertEquals(
            "6/15 (Mon) 08:30",
            ReminderFormatter.formatSavedSummary(
                strings = FakeReminderStrings,
                hour = 8,
                minute = 30,
                repeatDaysBitmask = 0,
                targetDateEpochDay = LocalDate.of(2026, 6, 15).toEpochDay(),
                referenceDate = LocalDate.of(2026, 6, 10),
            ),
        )
        assertEquals(
            "Mon/Wed 07:15",
            ReminderFormatter.formatCompactBadge(
                strings = FakeReminderStrings,
                hour = 7,
                minute = 15,
                repeatDaysBitmask = (1 shl 0) or (1 shl 2),
            ),
        )
    }
}
