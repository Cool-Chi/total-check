package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.local.ReminderEntity
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 當前命中的即時動態有效時段邊界（毫秒時間戳）。
 */
data class ActiveWindowBounds(
    val startAtMillis: Long,
    val endAtMillis: Long,
)

/**
 * 純 Kotlin 時段視窗數學模型（0 android.*、0 Compose 依賴）。
 *
 * 負責判定清單或單項目提醒是否具備合法之 Live Session 時段視窗，以及計算當日或跨午夜結束時間戳。
 */
object LiveSessionWindowMath {

    const val MIN_MINUTE_OF_DAY = 0
    const val MAX_MINUTE_OF_DAY = 1439
    const val MINUTES_PER_DAY = 1440
    private const val DAILY_WEEKDAY_MASK = 0x7F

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
     * 判定排程是否為 24 小時不間斷常駐即時動態 (`KIND_LIVE_UPDATE` 且無結束時間 `windowEndMinuteOfDay == null`).
     */
    fun isAlwaysOnLiveReminder(reminder: ReminderEntity): Boolean {
        return reminder.isEnabled &&
            reminder.liveUpdateEnabled &&
            reminder.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE &&
            reminder.windowEndMinuteOfDay == null
    }

    /**
     * 允許清單層級（itemId == null）與單項目層級（itemId != null）觸發 Live Session：
     * - `KIND_LIVE_UPDATE`：支援 24 小時常駐（windowEndMinuteOfDay == null 且啟用）或合法有限時段視窗
     * - `KIND_REMINDER`：保留既有向後相容之有限時段視窗
     * - `KIND_AUTO_RESTORE`：一律排除
     */
    fun isEligibleLiveSessionReminder(reminder: ReminderEntity): Boolean {
        if (!reminder.liveUpdateEnabled) return false
        return when (reminder.scheduleKind) {
            ReminderEntity.KIND_LIVE_UPDATE -> {
                if (reminder.windowEndMinuteOfDay == null) {
                    reminder.isEnabled
                } else {
                    isValidWindow(
                        startHour = reminder.hour,
                        startMinute = reminder.minute,
                        windowEndMinuteOfDay = reminder.windowEndMinuteOfDay,
                    )
                }
            }
            ReminderEntity.KIND_REMINDER -> isValidWindow(
                startHour = reminder.hour,
                startMinute = reminder.minute,
                windowEndMinuteOfDay = reminder.windowEndMinuteOfDay,
            )
            else -> false
        }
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
        if (isAlwaysOnLiveReminder(reminder)) return null
        if (!isEligibleLiveSessionReminder(reminder)) return null
        return computeWindowEndEpochMillis(
            startEpochMillis = startEpochMillis,
            startHour = reminder.hour,
            startMinute = reminder.minute,
            windowEndMinuteOfDay = reminder.windowEndMinuteOfDay,
            zone = zone,
        )
    }

    /**
     * 判斷目前時刻 [nowMillis] 是否正落於 [reminder] 的有效即時動態時段視窗 `[start, end)` 內。
     * 24 小時常駐排程不具有限結束時間，固定回傳 null。
     * 支援當日、跨午夜（檢查昨日起算之跨夜視窗與今日視窗）、週期位元遮罩與單次指定日期。
     */
    fun resolveActiveWindowForNow(
        reminder: ReminderEntity,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ActiveWindowBounds? {
        if (!reminder.isEnabled) return null
        if (isAlwaysOnLiveReminder(reminder)) return null
        if (!isEligibleLiveSessionReminder(reminder)) return null

        val startMinuteOfDay = reminder.hour * 60 + reminder.minute
        val endMinuteOfDay = reminder.windowEndMinuteOfDay ?: return null
        val crossMidnight = isCrossMidnight(startMinuteOfDay, endMinuteOfDay)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val candidateDates = if (crossMidnight) {
            listOf(today.minusDays(1), today)
        } else {
            listOf(today)
        }
        val maskedDays = reminder.repeatDaysBitmask and DAILY_WEEKDAY_MASK
        val startTime = LocalTime.of(reminder.hour, reminder.minute)

        for (date in candidateDates) {
            val matchesSchedule = when {
                maskedDays != 0 -> {
                    val dayBit = 1 shl (date.dayOfWeek.value - 1)
                    (maskedDays and dayBit) != 0
                }
                reminder.targetDateEpochDay != null -> {
                    date.toEpochDay() == reminder.targetDateEpochDay
                }
                else -> true
            }
            if (!matchesSchedule) continue

            val startMillis = ZonedDateTime.of(date, startTime, zone).toInstant().toEpochMilli()
            val endMillis = computeWindowEndEpochMillis(
                startEpochMillis = startMillis,
                startHour = reminder.hour,
                startMinute = reminder.minute,
                windowEndMinuteOfDay = endMinuteOfDay,
                zone = zone,
            ) ?: continue

            if (nowMillis in startMillis until endMillis) {
                return ActiveWindowBounds(
                    startAtMillis = startMillis,
                    endAtMillis = endMillis,
                )
            }
        }
        return null
    }
}
