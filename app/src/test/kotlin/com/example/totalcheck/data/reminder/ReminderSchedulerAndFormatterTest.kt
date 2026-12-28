package com.example.totalcheck.data.reminder

import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.repository.resolveUnarchiveReminderTransition
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Consolidated pure JVM tests for [ReminderScheduler], [ReminderScheduleEngine],
 * [ReminderFormatter], [resolveBootOrClockReminderAction], and PendingIntent request-code
 * partitioning. All tests inject explicit [ZoneId] and fixed timestamps (zero wall-clock drift).
 */
class ReminderSchedulerAndFormatterTest {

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
    fun reminderScheduler_computesNextTriggerAndDetectsSkippedOccurrence() {
        val zone = ZoneId.of("UTC")
        val baseNow = 1_760_000_000_000L
        val nextOneTime = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            nowMillis = baseNow,
            zone = zone,
        )
        assertTrue(nextOneTime > baseNow)

        val dailyMask = ReminderFormatter.DAILY_MASK
        val standardNext = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = dailyMask,
            nowMillis = baseNow,
            zone = zone,
        )
        val skippedNext = ReminderScheduler.computeNextOccurrenceAfterSkip(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = dailyMask,
            currentTriggerEpochMillis = standardNext,
            nowMillis = baseNow,
            zone = zone,
        )
        assertTrue(skippedNext > standardNext)

        val skippedEntity = ReminderEntity(
            id = 1L,
            checklistId = 1L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = dailyMask,
            triggerEpochMillis = skippedNext,
            isEnabled = true
        )
        assertTrue(ReminderScheduler.isPeriodicReminderSkipped(skippedEntity, nowMillis = baseNow, zone = zone))
    }

    @Test
    fun reminderScheduler_specificDateFutureAndTodayPastTimeRollover() {
        val zone = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 21, 14, 30).atZone(zone).toInstant().toEpochMilli()
        val today = LocalDate.of(2026, 11, 21)
        val tomorrow = LocalDate.of(2026, 11, 22)
        val futureDate = LocalDate.of(2026, 12, 5)

        // 1. Future specific date stays on exact requested date & time
        val futureResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 9,
            minute = 15,
            repeatDaysBitmask = 0,
            targetDateEpochDay = futureDate.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertEquals(futureDate.toEpochDay(), futureResolved.targetDateEpochDay)
        assertFalse(futureResolved.wasRolledOverToTomorrow)
        assertEquals(
            LocalDateTime.of(2026, 12, 5, 9, 15).atZone(zone).toInstant().toEpochMilli(),
            futureResolved.triggerEpochMillis
        )

        // 2. Today with future time stays on today
        val todayFutureResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 18,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = today.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertEquals(today.toEpochDay(), todayFutureResolved.targetDateEpochDay)
        assertFalse(todayFutureResolved.wasRolledOverToTomorrow)

        // 3. Today with past time auto-rolls over to tomorrow and updates targetDateEpochDay
        val todayPastResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = today.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertEquals(tomorrow.toEpochDay(), todayPastResolved.targetDateEpochDay)
        assertTrue(todayPastResolved.wasRolledOverToTomorrow)
        assertEquals(
            LocalDateTime.of(2026, 11, 22, 8, 0).atZone(zone).toInstant().toEpochMilli(),
            todayPastResolved.triggerEpochMillis
        )

        // 4. Recurring mask is mutually exclusive with targetDateEpochDay
        val recurringResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            targetDateEpochDay = futureDate.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertNull(recurringResolved.targetDateEpochDay)
        assertFalse(recurringResolved.wasRolledOverToTomorrow)

        // 5. UTC midnight <-> LocalDate round-trip without timezone drift
        val utcMillis = ReminderScheduler.localDateToUtcMillis(futureDate)
        assertEquals(futureDate, ReminderScheduler.utcMillisToLocalDate(utcMillis))
    }

    @Test
    fun reminderFormatter_formatsSameYearAndCrossYearDateLabels() {
        val refDate = LocalDate.of(2026, 11, 21)
        val sameYearDate = LocalDate.of(2026, 12, 5)
        val nextYearDate = LocalDate.of(2027, 1, 8)

        assertEquals("12/5", ReminderFormatter.formatDateTabLabel(sameYearDate.toEpochDay(), refDate))
        assertEquals("27/1/8", ReminderFormatter.formatDateTabLabel(nextYearDate.toEpochDay(), refDate))
    }

    @Test
    fun resolveScheduledDateAndTrigger_marksPastSpecificDateExpiredAndPreservesTodayRollover() {
        val zone = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 21, 14, 30).atZone(zone).toInstant().toEpochMilli()
        val pastDate = LocalDate.of(2026, 11, 20)
        val today = LocalDate.of(2026, 11, 21)
        val tomorrow = LocalDate.of(2026, 11, 22)
        val futureDate = LocalDate.of(2026, 12, 10)

        val pastResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 20,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = pastDate.toEpochDay(),
            nowMillis = now,
            zone = zone,
        )
        assertTrue(pastResolved.isExpired)
        assertFalse(pastResolved.wasRolledOverToTomorrow)
        assertEquals(pastDate.toEpochDay(), pastResolved.targetDateEpochDay)
        assertTrue(pastResolved.triggerEpochMillis <= now)

        val todayPastTimeResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 9,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = today.toEpochDay(),
            nowMillis = now,
            zone = zone,
        )
        assertFalse(todayPastTimeResolved.isExpired)
        assertTrue(todayPastTimeResolved.wasRolledOverToTomorrow)
        assertEquals(tomorrow.toEpochDay(), todayPastTimeResolved.targetDateEpochDay)
        assertTrue(todayPastTimeResolved.triggerEpochMillis > now)

        val futureResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 8,
            minute = 15,
            repeatDaysBitmask = 0,
            targetDateEpochDay = futureDate.toEpochDay(),
            nowMillis = now,
            zone = zone,
        )
        assertFalse(futureResolved.isExpired)
        assertFalse(futureResolved.wasRolledOverToTomorrow)
        assertEquals(futureDate.toEpochDay(), futureResolved.targetDateEpochDay)
    }

    @Test
    fun resolveUnarchiveReminderTransition_disablesExpiredSpecificDateAndKeepsFutureSpecificDate() {
        val zone = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 21, 14, 30).atZone(zone).toInstant().toEpochMilli()
        val yesterday = LocalDate.of(2026, 11, 20)
        val today = LocalDate.of(2026, 11, 21)
        val nextWeek = LocalDate.of(2026, 11, 28)

        val expiredPastDate = ReminderEntity(
            id = 1L,
            checklistId = 10L,
            itemId = 100L,
            hour = 18,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = yesterday.toEpochDay(),
            triggerEpochMillis = LocalDateTime.of(2026, 11, 20, 18, 0).atZone(zone).toInstant().toEpochMilli(),
            isEnabled = true,
        )
        val afterPastUnarchive = resolveUnarchiveReminderTransition(expiredPastDate, now, zone)
        assertFalse(afterPastUnarchive.isEnabled)
        assertEquals(0L, afterPastUnarchive.triggerEpochMillis)
        assertNull(afterPastUnarchive.targetDateEpochDay)

        val expiredTodayTime = ReminderEntity(
            id = 2L,
            checklistId = 10L,
            itemId = 101L,
            hour = 9,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = today.toEpochDay(),
            triggerEpochMillis = LocalDateTime.of(2026, 11, 21, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            isEnabled = true,
        )
        val afterTodayPastUnarchive = resolveUnarchiveReminderTransition(expiredTodayTime, now, zone)
        assertFalse(afterTodayPastUnarchive.isEnabled)
        assertEquals(0L, afterTodayPastUnarchive.triggerEpochMillis)
        assertNull(afterTodayPastUnarchive.targetDateEpochDay)

        val futureSpecificDate = ReminderEntity(
            id = 3L,
            checklistId = 10L,
            itemId = 102L,
            hour = 10,
            minute = 30,
            repeatDaysBitmask = 0,
            targetDateEpochDay = nextWeek.toEpochDay(),
            triggerEpochMillis = 0L,
            isEnabled = true,
        )
        val afterFutureUnarchive = resolveUnarchiveReminderTransition(futureSpecificDate, now, zone)
        assertTrue(afterFutureUnarchive.isEnabled)
        assertEquals(nextWeek.toEpochDay(), afterFutureUnarchive.targetDateEpochDay)
        assertEquals(
            LocalDateTime.of(2026, 11, 28, 10, 30).atZone(zone).toInstant().toEpochMilli(),
            afterFutureUnarchive.triggerEpochMillis,
        )
    }

    @Test
    fun resolveSnoozeStableKey_supportsNegativeAndSyntheticReminderIds() {
        // Positive persisted ID stays intact
        assertEquals(15L, ReminderScheduler.resolveSnoozeStableKey(reminderId = 15L, checklistId = 1L, itemId = null))

        // Negative synthetic ID (e.g. from test notification snooze) is preserved for cancelSnooze
        assertEquals(-42L, ReminderScheduler.resolveSnoozeStableKey(reminderId = -42L, checklistId = 1L, itemId = null))

        // Zero ID produces deterministic non-zero negative keys isolated by target
        val checklistKey1 = ReminderScheduler.resolveSnoozeStableKey(reminderId = 0L, checklistId = 1L, itemId = null)
        val checklistKey2 = ReminderScheduler.resolveSnoozeStableKey(reminderId = 0L, checklistId = 2L, itemId = null)
        val itemKey1 = ReminderScheduler.resolveSnoozeStableKey(reminderId = 0L, checklistId = 1L, itemId = 10L)
        assertTrue(checklistKey1 < 0L)
        assertTrue(checklistKey2 < 0L)
        assertTrue(itemKey1 < 0L)
        assertNotEquals(checklistKey1, checklistKey2)
        assertNotEquals(checklistKey1, itemKey1)
        assertEquals(
            itemKey1,
            ReminderScheduler.resolveSnoozeStableKey(reminderId = 0L, checklistId = 1L, itemId = 10L)
        )
    }

    @Test
    fun resolveBootOrClockReminderAction_recalculatesFloatingOneTimeAndPreservesPeriodicSkipOnce() {
        val taipei = ZoneId.of("Asia/Taipei")
        val tokyo = ZoneId.of("Asia/Tokyo")
        val newYork = ZoneId.of("America/New_York")

        // 1. Floating one-time reminder (targetDateEpochDay == null) recalculates wall-clock hour:minute in new timezone
        val nowInstant = LocalDateTime.of(2026, 11, 21, 7, 0).atZone(taipei).toInstant()
        val nowMillis = nowInstant.toEpochMilli()
        val oldTaipeiTrigger = LocalDateTime.of(2026, 11, 21, 9, 0).atZone(taipei).toInstant().toEpochMilli()
        val floatingOneTime = ReminderEntity(
            id = 10L,
            checklistId = 1L,
            hour = 9,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = null,
            triggerEpochMillis = oldTaipeiTrigger,
            isEnabled = true,
        )
        val floatingAction = resolveBootOrClockReminderAction(
            reminder = floatingOneTime,
            isClockOrTimezoneChanged = true,
            nowMillis = nowMillis,
            zone = newYork,
        )
        assertTrue(floatingAction is BootReminderAction.Schedule)
        val expectedNewYorkTrigger = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 9,
            minute = 0,
            repeatDaysBitmask = 0,
            nowMillis = nowMillis,
            targetDateEpochDay = null,
            zone = newYork,
        )
        assertEquals(expectedNewYorkTrigger, (floatingAction as BootReminderAction.Schedule).triggerEpochMillis)
        assertTrue(floatingAction.persistUpdate)

        // 2. Periodic daily reminder in "skip once" state preserves skip-once and re-anchors to new timezone hour:minute
        val skippedTomorrowTaipei = LocalDateTime.of(2026, 11, 22, 8, 0).atZone(taipei).toInstant().toEpochMilli()
        val skippedDaily = ReminderEntity(
            id = 11L,
            checklistId = 1L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            triggerEpochMillis = skippedTomorrowTaipei,
            isEnabled = true,
        )
        // Shift from Asia/Taipei (UTC+8) to Asia/Tokyo (UTC+9) at 06:00 Taipei (07:00 Tokyo, before 08:00 Tokyo today)
        val morningNowMillis = LocalDateTime.of(2026, 11, 21, 6, 0).atZone(taipei).toInstant().toEpochMilli()
        val skipAction = resolveBootOrClockReminderAction(
            reminder = skippedDaily,
            isClockOrTimezoneChanged = true,
            nowMillis = morningNowMillis,
            zone = tokyo,
        )
        assertTrue(skipAction is BootReminderAction.Schedule)
        val expectedTomorrowTokyo = LocalDateTime.of(2026, 11, 22, 8, 0).atZone(tokyo).toInstant().toEpochMilli()
        assertEquals(expectedTomorrowTokyo, (skipAction as BootReminderAction.Schedule).triggerEpochMillis)
        assertTrue(skipAction.persistUpdate)

        // 3. Expired specific-date reminder disables cleanly on timezone/clock jump
        val pastSpecific = ReminderEntity(
            id = 12L,
            checklistId = 1L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = LocalDate.of(2026, 11, 20).toEpochDay(),
            triggerEpochMillis = LocalDateTime.of(2026, 11, 20, 8, 0).atZone(taipei).toInstant().toEpochMilli(),
            isEnabled = true,
        )
        val pastAction = resolveBootOrClockReminderAction(
            reminder = pastSpecific,
            isClockOrTimezoneChanged = true,
            nowMillis = nowMillis,
            zone = taipei,
        )
        assertTrue(pastAction is BootReminderAction.DisableAndMaybeCatchUp)
    }

    @Test
    fun pendingIntentRequestCodes_haveZeroOverlapAcrossWidgetReminderAndNotificationKinds() {
        val sampleIds = listOf(1, 2, 10_000, 20_000, 65_536, 123_456, -1, -42, -10_000)
        val seenCodes = HashSet<Int>()

        val widgetKinds = listOf(
            PendingIntentRequestCodes.WIDGET_LIST_TEMPLATE,
            PendingIntentRequestCodes.WIDGET_TOGGLE_FILTER,
            PendingIntentRequestCodes.WIDGET_RESET_STAGE,
            PendingIntentRequestCodes.WIDGET_PREV_CHECKLIST,
            PendingIntentRequestCodes.WIDGET_NEXT_CHECKLIST,
            PendingIntentRequestCodes.WIDGET_FORCE_RESET,
            PendingIntentRequestCodes.WIDGET_SHOW_ALL,
            PendingIntentRequestCodes.WIDGET_OPEN_APP,
            PendingIntentRequestCodes.WIDGET_OPEN_APP_ADD,
        )
        for (kind in widgetKinds) {
            for (id in sampleIds) {
                val code = PendingIntentRequestCodes.encode(kind, id)
                assertTrue("Collision for widget kind=$kind id=$id code=$code", seenCodes.add(code))
            }
        }

        val reminderKinds = listOf(
            PendingIntentRequestCodes.REMINDER_FIRE,
            PendingIntentRequestCodes.REMINDER_SHOW_ALARM,
            PendingIntentRequestCodes.REMINDER_SNOOZE,
            PendingIntentRequestCodes.KIND_LIVE_SESSION_END_ALARM,
        )
        for (kind in reminderKinds) {
            for (id in sampleIds) {
                val code = PendingIntentRequestCodes.encode(kind, id.toLong())
                assertTrue("Collision for reminder kind=$kind id=$id code=$code", seenCodes.add(code))
            }
        }

        val notificationKinds = listOf(
            PendingIntentRequestCodes.NOTIF_CONTENT,
            PendingIntentRequestCodes.NOTIF_SNOOZE_ACTION,
            PendingIntentRequestCodes.NOTIF_MARK_ALL_ACTION,
            PendingIntentRequestCodes.NOTIF_MARK_ITEM_ACTION,
            PendingIntentRequestCodes.NOTIF_SNOOZE_OVERLAY_ACTION,
            PendingIntentRequestCodes.KIND_QUICK_ADD_REPLY,
            PendingIntentRequestCodes.KIND_QUICK_ADD_OPEN,
            PendingIntentRequestCodes.KIND_LIVE_SESSION_DISMISS,
            PendingIntentRequestCodes.KIND_LIVE_SESSION_OPEN,
            PendingIntentRequestCodes.NOTIF_LIVE_UPDATE_POC,
        )
        for (kind in notificationKinds) {
            for (id in sampleIds) {
                val code = PendingIntentRequestCodes.encode(kind, id)
                assertTrue("Collision for notification kind=$kind id=$id code=$code", seenCodes.add(code))
            }
        }

        assertEquals(0x13, PendingIntentRequestCodes.KIND_LIVE_SESSION_END_ALARM)
        assertEquals(0x25, PendingIntentRequestCodes.KIND_QUICK_ADD_REPLY)
        assertEquals(0x26, PendingIntentRequestCodes.KIND_QUICK_ADD_OPEN)
        assertEquals(0x27, PendingIntentRequestCodes.KIND_LIVE_SESSION_DISMISS)
        assertEquals(0x28, PendingIntentRequestCodes.KIND_LIVE_SESSION_OPEN)
        assertEquals(0x2F, PendingIntentRequestCodes.NOTIF_LIVE_UPDATE_POC)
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
                referenceDate = LocalDate.of(2026, 6, 10),
            ),
        )
    }

    @Test
    fun scheduleEngine_cancelSnoozeHandlesNegativeSyntheticZeroAndBatchCancel() {
        val gateway = FakeAlarmGateway()
        val engine = ReminderScheduleEngine(
            alarmGateway = gateway,
            clock = { 1_760_000_000_000L },
            zoneProvider = { ZoneId.of("UTC") },
        )

        // Both reminderId == 0 and checklistId <= 0 is a safe no-op
        engine.cancelSnooze(reminderId = 0L, checklistId = 0L, itemId = null)
        assertTrue(gateway.events.isEmpty())

        // Negative synthetic reminderId (e.g. test notification snooze) cancels with matching negative stableKey
        engine.cancelSnooze(reminderId = -99L)
        // Zero reminderId with positive checklistId/itemId uses deterministic synthetic key
        engine.cancelSnooze(reminderId = 0L, checklistId = 4L, itemId = 5L)
        assertEquals(
            listOf("cancelSnooze:-99:-99", "cancelSnooze:0:-129"),
            gateway.events,
        )

        // Batch cancelReminders skips non-positive IDs and cancels fire + snooze for valid IDs
        gateway.events.clear()
        engine.cancelReminders(
            listOf(
                ReminderEntity(id = 0L, checklistId = 1L, hour = 8, minute = 0),
                ReminderEntity(id = 12L, checklistId = 1L, hour = 8, minute = 0),
                ReminderEntity(id = 13L, checklistId = 1L, hour = 9, minute = 0),
            )
        )
        assertEquals(
            listOf("cancelFire:12", "cancelSnooze:12:12", "cancelFire:13", "cancelSnooze:13:13"),
            gateway.events,
        )
    }

    @Test
    fun scheduleEngine_handlesDisabledInvalidIdInexactFallbackAndPastTriggerRecompute() {
        val zone = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 7, 1, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val gateway = FakeAlarmGateway(exactAllowed = false)
        val engine = ReminderScheduleEngine(alarmGateway = gateway, clock = { now }, zoneProvider = { zone })

        // Non-positive ID is ignored completely
        engine.scheduleReminder(ReminderEntity(id = 0L, checklistId = 1L, hour = 12, minute = 0, isEnabled = true))
        assertTrue(gateway.events.isEmpty())

        // Disabled reminder cancels existing alarm
        engine.scheduleReminder(ReminderEntity(id = 3L, checklistId = 1L, hour = 12, minute = 0, isEnabled = false))
        assertEquals(listOf("cancelFire:3", "cancelSnooze:3:3"), gateway.events)

        // Stale triggerEpochMillis (<= now) recomputes next valid occurrence and respects exactAllowed=false
        gateway.events.clear()
        engine.scheduleReminder(
            ReminderEntity(
                id = 4L,
                checklistId = 1L,
                hour = 15,
                minute = 30,
                repeatDaysBitmask = 0,
                triggerEpochMillis = now - 60_000L,
                isEnabled = true,
            )
        )
        val expectedTrigger = LocalDateTime.of(2026, 7, 1, 15, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(1, gateway.events.size)
        assertTrue(gateway.events[0].startsWith("inexactIdle:$expectedTrigger:"))
    }

    @Test
    fun formatter_formatsAllRepeatPresetsCompactBadgeAndCrossYearDateWithWeekday() {
        assertEquals("00:00", ReminderFormatter.formatTime(-5, -1))
        assertEquals("23:59", ReminderFormatter.formatTime(99, 99))

        assertEquals("Once", ReminderFormatter.formatRepeatSummary(FakeReminderStrings, 0))
        assertEquals("Daily", ReminderFormatter.formatRepeatSummary(FakeReminderStrings, ReminderFormatter.DAILY_MASK))
        assertEquals("Weekdays", ReminderFormatter.formatRepeatSummary(FakeReminderStrings, ReminderFormatter.WEEKDAYS_MASK))
        assertEquals("Weekends", ReminderFormatter.formatRepeatSummary(FakeReminderStrings, ReminderFormatter.WEEKENDS_MASK))
        assertEquals("Tue/Thu", ReminderFormatter.formatRepeatSummary(FakeReminderStrings, (1 shl 1) or (1 shl 3)))

        val refDate = LocalDate.of(2026, 11, 21)
        val sameYearDay = LocalDate.of(2026, 12, 25).toEpochDay() // Friday
        val nextYearDay = LocalDate.of(2027, 1, 1).toEpochDay()   // Friday

        assertEquals("08:05", ReminderFormatter.formatCompactBadge(FakeReminderStrings, 8, 5, 0, null, refDate))
        assertEquals("12/25 08:05", ReminderFormatter.formatCompactBadge(FakeReminderStrings, 8, 5, 0, sameYearDay, refDate))
        assertEquals("27/1/1 08:05", ReminderFormatter.formatCompactBadge(FakeReminderStrings, 8, 5, 0, nextYearDay, refDate))
        assertEquals("12/25 (Fri)", ReminderFormatter.formatDateWithWeekday(FakeReminderStrings, sameYearDay, refDate))
        assertEquals("2027/1/1 (Fri)", ReminderFormatter.formatDateWithWeekday(FakeReminderStrings, nextYearDay, refDate))
        assertEquals("Weekdays 07:30", ReminderFormatter.formatSavedSummary(FakeReminderStrings, 7, 30, ReminderFormatter.WEEKDAYS_MASK, null, refDate))
    }

    @Test
    fun resolveBootOrClockReminderAction_handlesNormalBootSkipPreservationAndOverdueDuration() {
        val zone = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 11, 21, 10, 0).atZone(zone).toInstant().toEpochMilli()

        // Normal boot with future periodic trigger keeps existing trigger without DB write
        val futureSkippedTrigger = LocalDateTime.of(2026, 11, 23, 8, 0).atZone(zone).toInstant().toEpochMilli()
        val periodic = ReminderEntity(
            id = 20L,
            checklistId = 1L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            triggerEpochMillis = futureSkippedTrigger,
            isEnabled = true,
        )
        val normalBoot = resolveBootOrClockReminderAction(
            reminder = periodic,
            isClockOrTimezoneChanged = false,
            nowMillis = now,
            zone = zone,
        )
        assertEquals(
            BootReminderAction.Schedule(triggerEpochMillis = futureSkippedTrigger, persistUpdate = false),
            normalBoot,
        )

        // Normal boot with overdue floating one-time returns DisableAndMaybeCatchUp with exact overdueMillis
        val overdueAt = now - 30 * 60_000L
        val overdueOneTime = ReminderEntity(
            id = 21L,
            checklistId = 1L,
            hour = 9,
            minute = 30,
            repeatDaysBitmask = 0,
            triggerEpochMillis = overdueAt,
            isEnabled = true,
        )
        val overdueAction = resolveBootOrClockReminderAction(
            reminder = overdueOneTime,
            isClockOrTimezoneChanged = false,
            nowMillis = now,
            zone = zone,
        )
        assertEquals(BootReminderAction.DisableAndMaybeCatchUp(overdueMillis = 30 * 60_000L), overdueAction)
    }

    @Test
    fun scheduleEngine_scheduleSnoozeClampsNonPositiveDelayMinutesToOneMinute() {
        val zone = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 7, 1, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val gateway = FakeAlarmGateway(exactAllowed = true)
        val engine = ReminderScheduleEngine(alarmGateway = gateway, clock = { now }, zoneProvider = { zone })
        val expectedMinTrigger = now + 60_000L

        engine.scheduleSnooze(
            reminderId = 10L,
            checklistId = 1L,
            itemId = null,
            onlyIfUnchecked = true,
            delayMinutes = 0,
        )
        engine.scheduleSnooze(
            reminderId = 11L,
            checklistId = 1L,
            itemId = null,
            onlyIfUnchecked = true,
            delayMinutes = -5,
        )

        assertEquals(2, gateway.events.size)
        assertTrue(gateway.events[0].startsWith("alarmClock:$expectedMinTrigger:cl=1:"))
        assertTrue(gateway.events[1].startsWith("alarmClock:$expectedMinTrigger:cl=1:"))
    }

    @Test
    fun scheduleEngineBootAndUnarchive_handleAlwaysOnAndFiniteLiveUpdateWithoutAlarmClock() {
        val zone = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 7, 1, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val futureTrigger = LocalDateTime.of(2026, 7, 1, 11, 0).atZone(zone).toInstant().toEpochMilli()
        val gateway = FakeAlarmGateway(exactAllowed = true)
        val engine = ReminderScheduleEngine(alarmGateway = gateway, clock = { now }, zoneProvider = { zone })

        // 1. 24hr always-on KIND_LIVE_UPDATE cancels any stale alarm and schedules 0 alarms
        val alwaysOnLive = ReminderEntity(
            id = 30L,
            checklistId = 2L,
            itemId = 50L,
            hour = 0,
            minute = 0,
            triggerEpochMillis = 0L,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "💊",
        )
        engine.scheduleReminder(alwaysOnLive)
        assertEquals(listOf("cancelFire:30", "cancelSnooze:30:30"), gateway.events)

        // 2. Finite-window KIND_LIVE_UPDATE uses setExactAndAllowWhileIdle (never setAlarmClock)
        gateway.events.clear()
        val finiteLive = ReminderEntity(
            id = 31L,
            checklistId = 2L,
            itemId = null,
            hour = 11,
            minute = 0,
            triggerEpochMillis = futureTrigger,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 780,
            liveIconEmoji = "🎒",
        )
        engine.scheduleReminder(finiteLive)
        assertEquals(1, gateway.events.size)
        assertTrue(gateway.events[0].startsWith("exactIdle:$futureTrigger:"))

        // 3. Boot and clock-change resolution returns SkipAlwaysOnLive for 24hr always-on
        assertEquals(
            BootReminderAction.SkipAlwaysOnLive,
            resolveBootOrClockReminderAction(
                reminder = alwaysOnLive,
                isClockOrTimezoneChanged = false,
                nowMillis = now,
                zone = zone,
            ),
        )
        assertEquals(
            BootReminderAction.SkipAlwaysOnLive,
            resolveBootOrClockReminderAction(
                reminder = alwaysOnLive,
                isClockOrTimezoneChanged = true,
                nowMillis = now,
                zone = zone,
            ),
        )

        // 4. Unarchiving an item with 24hr always-on preserves enabled status without fake trigger timestamp
        val unarchived = resolveUnarchiveReminderTransition(alwaysOnLive, now, zone)
        assertTrue(unarchived.isEnabled)
        assertEquals(0L, unarchived.triggerEpochMillis)
        assertNull(unarchived.windowEndMinuteOfDay)
        assertEquals("LIVE_UPDATE", unarchived.scheduleKind)
    }

    private class FakeReminderFirePort(
        private val remindersById: Map<Long, ReminderEntity>,
        private val liveSchedulesByTarget: Map<Pair<Long, Long?>, ReminderEntity> = emptyMap(),
        private val activeSessions: List<ActiveLiveSessionRecord> = emptyList(),
    ) : ReminderFirePort {
        val disabledIds = ArrayList<Long>()
        val enabledUpdates = ArrayList<Triple<Long, Boolean, Long>>()
        val scheduledReminders = ArrayList<ReminderEntity>()
        val cancelledIds = ArrayList<Long>()
        val standardNotifications = ArrayList<ReminderEntity>()
        val startedAlwaysOn = ArrayList<Triple<Long, Long?, String?>>()
        val startedScheduled = ArrayList<Pair<Pair<Long, Long?>, Long>>()
        var refreshedActiveSessionsCount = 0
        var syncedWidgetsCount = 0
        var syncedLiveUpdatesCount = 0

        override suspend fun getReminderById(reminderId: Long): ReminderEntity? = remindersById[reminderId]

        override suspend fun getTargetLiveUpdateSchedule(checklistId: Long, itemId: Long?): ReminderEntity? =
            liveSchedulesByTarget[checklistId to itemId]

        override suspend fun readActiveLiveSessions(): List<ActiveLiveSessionRecord> = activeSessions

        override suspend fun disableAndClearTargetDate(reminderId: Long) {
            disabledIds.add(reminderId)
        }

        override suspend fun setReminderEnabled(reminderId: Long, isEnabled: Boolean, triggerEpochMillis: Long) {
            enabledUpdates.add(Triple(reminderId, isEnabled, triggerEpochMillis))
        }

        override fun scheduleReminder(reminder: ReminderEntity) {
            scheduledReminders.add(reminder)
        }

        override fun cancelReminder(reminderId: Long) {
            cancelledIds.add(reminderId)
        }

        override suspend fun applyAutoRestoreForItem(itemId: Long) {}

        override suspend fun sendStandardReminderNotification(reminder: ReminderEntity): Boolean {
            standardNotifications.add(reminder)
            return true
        }

        override suspend fun startAlwaysOnLiveSession(checklistId: Long, itemId: Long?, iconEmoji: String?) {
            startedAlwaysOn.add(Triple(checklistId, itemId, iconEmoji))
        }

        override suspend fun startScheduledLiveSession(
            checklistId: Long,
            endAtMillis: Long,
            itemId: Long?,
            iconEmoji: String?,
        ) {
            startedScheduled.add((checklistId to itemId) to endAtMillis)
        }

        override suspend fun refreshActiveLiveSessions() {
            refreshedActiveSessionsCount += 1
        }

        override suspend fun syncWidgetsNow() {
            syncedWidgetsCount += 1
        }

        override suspend fun syncLiveUpdatesNow() {
            syncedLiveUpdatesCount += 1
        }
    }

    @Test
    fun reminderFireLiveOverride_suppressesStandardNotificationWhenTargetLiveActiveAndReschedulesRecurring() = runBlocking {
        val zone = ZoneId.of("UTC")
        // 2026-07-01 (Wednesday) 08:30 UTC
        val fireNow = LocalDateTime.of(2026, 7, 1, 8, 30).atZone(zone).toInstant().toEpochMilli()

        val recurringItemReminder = ReminderEntity(
            id = 101L,
            checklistId = 5L,
            itemId = 77L,
            hour = 8,
            minute = 30,
            repeatDaysBitmask = 127,
            isEnabled = true,
            scheduleKind = "REMINDER",
        )
        val itemWindowedLive = ReminderEntity(
            id = 102L,
            checklistId = 5L,
            itemId = 77L,
            hour = 8,
            minute = 30,
            repeatDaysBitmask = 127,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 600, // 10:00 UTC
            liveIconEmoji = "💊",
        )

        // (a) Simultaneous reminder + active finite KIND_LIVE_UPDATE -> Live Update overrides standard notification, recurring alarm still reschedules
        val portWindowed = FakeReminderFirePort(
            remindersById = mapOf(101L to recurringItemReminder),
            liveSchedulesByTarget = mapOf((5L to 77L) to itemWindowedLive),
        )
        executeFireReminder(reminderId = 101L, port = portWindowed, nowMillis = fireNow, zone = zone)

        assertTrue("Standard notification must be suppressed when Live Update is active", portWindowed.standardNotifications.isEmpty())
        assertEquals(1, portWindowed.startedScheduled.size)
        assertEquals(5L to 77L, portWindowed.startedScheduled.single().first)
        assertEquals(1, portWindowed.scheduledReminders.size)
        assertTrue(portWindowed.scheduledReminders.single().triggerEpochMillis > fireNow)
        assertEquals(1, portWindowed.enabledUpdates.size)
        assertEquals(1, portWindowed.syncedWidgetsCount)

        // (b) 24hr always-on KIND_LIVE_UPDATE on checklist overrides checklist KIND_REMINDER
        val checklistReminder = ReminderEntity(
            id = 103L,
            checklistId = 5L,
            itemId = null,
            hour = 8,
            minute = 30,
            repeatDaysBitmask = 127,
            isEnabled = true,
            scheduleKind = "REMINDER",
        )
        val checklistAlwaysOn = ReminderEntity(
            id = 104L,
            checklistId = 5L,
            itemId = null,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "🎒",
        )
        val portAlwaysOn = FakeReminderFirePort(
            remindersById = mapOf(103L to checklistReminder),
            liveSchedulesByTarget = mapOf((5L to null) to checklistAlwaysOn),
        )
        executeFireReminder(reminderId = 103L, port = portAlwaysOn, nowMillis = fireNow, zone = zone)

        assertTrue(portAlwaysOn.standardNotifications.isEmpty())
        assertEquals(listOf(Triple(5L, null, "🎒")), portAlwaysOn.startedAlwaysOn)
        assertEquals(1, portAlwaysOn.scheduledReminders.size)

        // (c) Already-active manual checklist Live Session overrides standard notification and refreshes island
        val activeManualSession = ActiveLiveSessionRecord(
            checklistId = 5L,
            itemId = null,
            startAtMillis = fireNow - 60_000L,
            endAtMillis = fireNow + 3_600_000L,
            source = LiveSessionSource.MANUAL,
            dismissed = false,
            isAlwaysOn = false,
        )
        val portActiveSession = FakeReminderFirePort(
            remindersById = mapOf(103L to checklistReminder),
            activeSessions = listOf(activeManualSession),
        )
        executeFireReminder(reminderId = 103L, port = portActiveSession, nowMillis = fireNow, zone = zone)

        assertTrue(portActiveSession.standardNotifications.isEmpty())
        assertEquals(1, portActiveSession.refreshedActiveSessionsCount)
        assertEquals(1, portActiveSession.scheduledReminders.size)

        // (d) No Live Update for this target (even if another target on same checklist has an active Live Session) -> sends standard notification normally
        val portStandard = FakeReminderFirePort(
            remindersById = mapOf(101L to recurringItemReminder),
            activeSessions = listOf(activeManualSession), // checklist-level session must NOT suppress item-level reminder
        )
        executeFireReminder(reminderId = 101L, port = portStandard, nowMillis = fireNow, zone = zone)

        assertEquals(listOf(101L), portStandard.standardNotifications.map { it.id })
        assertTrue(portStandard.startedAlwaysOn.isEmpty())
        assertTrue(portStandard.startedScheduled.isEmpty())
        assertEquals(0, portStandard.refreshedActiveSessionsCount)
        assertEquals(1, portStandard.scheduledReminders.size)
    }

    @Test
    fun resolveReminderFireLiveOverrideDecision_respectsTargetIsolationAndDismissedSessions() {
        val zone = ZoneId.of("UTC")
        val fireNow = LocalDateTime.of(2026, 7, 1, 8, 30).atZone(zone).toInstant().toEpochMilli()
        val itemReminder = ReminderEntity(
            id = 201L,
            checklistId = 9L,
            itemId = 44L,
            hour = 8,
            minute = 30,
            isEnabled = true,
            scheduleKind = "REMINDER",
        )
        val dismissedAlwaysOnSession = ActiveLiveSessionRecord(
            checklistId = 9L,
            itemId = 44L,
            startAtMillis = fireNow - 10_000L,
            endAtMillis = 0L,
            source = LiveSessionSource.SCHEDULED,
            dismissed = true,
            isAlwaysOn = true,
        )
        val mismatchedItemLive = ReminderEntity(
            id = 202L,
            checklistId = 9L,
            itemId = 99L,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
        )

        val decision = resolveReminderFireLiveOverrideDecision(
            firingReminder = itemReminder,
            targetLiveSchedule = mismatchedItemLive,
            activeSessions = listOf(dismissedAlwaysOnSession),
            nowMillis = fireNow,
            zone = zone,
        )
        assertEquals(ReminderFireNotificationAction.SEND_STANDARD_NOTIFICATION, decision.action)

        val legacyDecision = resolveReminderFireLiveOverrideDecision(
            firingReminder = itemReminder.copy(liveUpdateEnabled = true, windowEndMinuteOfDay = 600),
            targetLiveSchedule = null,
            activeSessions = emptyList(),
            nowMillis = fireNow,
            zone = zone,
        )
        assertEquals(ReminderFireNotificationAction.OVERRIDE_WITH_LEGACY_LIVE, legacyDecision.action)
    }
}
