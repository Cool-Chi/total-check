package com.example.totalcheck.data.reminder

import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.repository.resolveUnarchiveReminderTransition
import com.example.totalcheck.data.widget.DirectWidgetRenderer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPhase2ReliabilityTest {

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
            DirectWidgetRenderer.REQ_KIND_LIST_TEMPLATE,
            DirectWidgetRenderer.REQ_KIND_TOGGLE_FILTER,
            DirectWidgetRenderer.REQ_KIND_RESET_STAGE,
            DirectWidgetRenderer.REQ_KIND_PREV_CHECKLIST,
            DirectWidgetRenderer.REQ_KIND_NEXT_CHECKLIST,
            DirectWidgetRenderer.REQ_KIND_FORCE_RESET,
            DirectWidgetRenderer.REQ_KIND_SHOW_ALL,
            DirectWidgetRenderer.REQ_KIND_OPEN_APP,
            DirectWidgetRenderer.REQ_KIND_OPEN_APP_ADD,
        )
        for (kind in widgetKinds) {
            for (id in sampleIds) {
                val code = DirectWidgetRenderer.encodeRequestCode(kind, id)
                assertTrue("Collision for widget kind=$kind id=$id code=$code", seenCodes.add(code))
            }
        }

        val reminderKinds = listOf(
            ReminderScheduler.REQ_KIND_FIRE,
            ReminderScheduler.REQ_KIND_SHOW_ALARM,
            ReminderScheduler.REQ_KIND_SNOOZE,
        )
        for (kind in reminderKinds) {
            for (id in sampleIds) {
                val code = ReminderScheduler.encodeRequestCode(kind, id.toLong())
                assertTrue("Collision for reminder kind=$kind id=$id code=$code", seenCodes.add(code))
            }
        }

        val notificationKinds = listOf(
            NotificationHelper.REQ_KIND_CONTENT,
            NotificationHelper.REQ_KIND_SNOOZE_ACTION,
            NotificationHelper.REQ_KIND_MARK_ALL_ACTION,
            NotificationHelper.REQ_KIND_MARK_ITEM_ACTION,
            NotificationHelper.REQ_KIND_SNOOZE_OVERLAY_ACTION,
        )
        for (kind in notificationKinds) {
            for (id in sampleIds) {
                val code = NotificationHelper.encodeRequestCode(kind, id)
                assertTrue("Collision for notification kind=$kind id=$id code=$code", seenCodes.add(code))
            }
        }
    }
}
