package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.local.ReminderEntity
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 純 Kotlin 時段視窗數學模型（0 android.*、0 Compose 依賴）。
 *
 * 負責判定清單層級提醒是否具備合法之 Live Session 時段視窗，以及計算當日或跨午夜結束時間戳。
 */
object LiveSessionWindowMath {

    const val MIN_MINUTE_OF_DAY = 0
    const val MAX_MINUTE_OF_DAY = 1439
    const val MINUTES_PER_DAY = 1440

    fun minuteOfDay(hour: Int, minute: Int): Int {
        return hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)
    }

    fun isValidMinuteOfDay(minuteOfDay: Int?): Boolean {
        return minuteOfDay != null && minuteOfDay in MIN_MINUTE_OF_DAY..MAX_MINUTE_OF_DAY
    }

    /**
     * 檢核起訖分鐘數是否構成合法時段視窗：
     * 起訖皆須落於 0..1439 且不得相等。
     */
    fun isValidWindow(startMinuteOfDay: Int, endMinuteOfDay: Int?): Boolean {
        if (startMinuteOfDay !in MIN_MINUTE_OF_DAY..MAX_MINUTE_OF_DAY) return false
        if (endMinuteOfDay == null || endMinuteOfDay !in MIN_MINUTE_OF_DAY..MAX_MINUTE_OF_DAY) return false
        return endMinuteOfDay != startMinuteOfDay
    }

    fun isValidWindow(startHour: Int, startMinute: Int, windowEndMinuteOfDay: Int?): Boolean {
        if (startHour !in 0..23 || startMinute !in 0..59) return false
        return isValidWindow(startHour * 60 + startMinute, windowEndMinuteOfDay)
    }

    /**
     * 當結束分鐘數小於起始分鐘數時，視為跨午夜延續至隔日。
     */
    fun isCrossMidnight(startMinuteOfDay: Int, endMinuteOfDay: Int): Boolean {
        return isValidWindow(startMinuteOfDay, endMinuteOfDay) && endMinuteOfDay < startMinuteOfDay
    }

    /**
     * 僅允許清單層級（itemId == null）、類型為 KIND_REMINDER、已開啟 liveUpdateEnabled
     * 且起訖時段合法之排程觸發 Live Session；KIND_AUTO_RESTORE 與單品排程一律排除。
     */
    fun isEligibleLiveSessionReminder(reminder: ReminderEntity): Boolean {
        if (!reminder.liveUpdateEnabled) return false
        if (reminder.itemId != null) return false
        if (reminder.scheduleKind != ReminderEntity.KIND_REMINDER) return false
        return isValidWindow(
            startHour = reminder.hour,
            startMinute = reminder.minute,
            windowEndMinuteOfDay = reminder.windowEndMinuteOfDay
        )
    }

    /**
     * 計算時段視窗持續分鐘數（當日為 end - start，跨午夜為 1440 - start + end）。
     * 若時段不合法則回傳 null。
     */
    fun computeDurationMinutes(startMinuteOfDay: Int, endMinuteOfDay: Int?): Int? {
        if (!isValidWindow(startMinuteOfDay, endMinuteOfDay)) return null
        val end = endMinuteOfDay!!
        return if (end > startMinuteOfDay) {
            end - startMinuteOfDay
        } else {
            (MINUTES_PER_DAY - startMinuteOfDay) + end
        }
    }

    /**
     * 依指定時區計算時段視窗結束時間戳（毫秒）：
     * - endMinute > startMinute：當日之 endHour:endMinute
     * - endMinute < startMinute：跨午夜至隔日之 endHour:endMinute
     * 若時段不合法則回傳 null。
     */
    fun computeWindowEndEpochMillis(
        startEpochMillis: Long,
        startHour: Int,
        startMinute: Int,
        windowEndMinuteOfDay: Int?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (!isValidWindow(startHour, startMinute, windowEndMinuteOfDay)) return null
        val startMinuteOfDay = startHour * 60 + startMinute
        val endMinuteOfDay = windowEndMinuteOfDay!!
        val startZdt = Instant.ofEpochMilli(startEpochMillis).atZone(zone)
        val targetDate = if (endMinuteOfDay > startMinuteOfDay) {
            startZdt.toLocalDate()
        } else {
            startZdt.toLocalDate().plusDays(1)
        }
        val endTime = LocalTime.of(endMinuteOfDay / 60, endMinuteOfDay % 60)
        var endZdt = ZonedDateTime.of(targetDate, endTime, zone)
        if (endZdt.toInstant().toEpochMilli() <= startEpochMillis) {
            endZdt = endZdt.withLaterOffsetAtOverlap()
        }
        val resolvedMillis = endZdt.toInstant().toEpochMilli()
        return resolvedMillis.takeIf { it > startEpochMillis }
    }

    fun computeWindowEndEpochMillis(
        reminder: ReminderEntity,
        startEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (!isEligibleLiveSessionReminder(reminder)) return null
        return computeWindowEndEpochMillis(
            startEpochMillis = startEpochMillis,
            startHour = reminder.hour,
            startMinute = reminder.minute,
            windowEndMinuteOfDay = reminder.windowEndMinuteOfDay,
            zone = zone,
        )
    }
}
