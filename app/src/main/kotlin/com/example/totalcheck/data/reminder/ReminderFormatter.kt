package com.example.totalcheck.data.reminder

import android.content.Context
import com.example.totalcheck.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Pure-JVM string lookup contract decoupling [ReminderFormatter] from Android [Context].
 */
interface ReminderStringProvider {
    fun repeatOnce(): String
    fun repeatDaily(): String
    fun repeatWeekdays(): String
    fun repeatWeekends(): String
    fun dayShort(dayOfWeekIndex: Int): String
    fun dayPrefixShort(joinedDays: String): String
}

class ContextReminderStringProvider(
    private val context: Context,
) : ReminderStringProvider {
    override fun repeatOnce(): String = context.getString(R.string.reminder_repeat_once)
    override fun repeatDaily(): String = context.getString(R.string.reminder_repeat_daily)
    override fun repeatWeekdays(): String = context.getString(R.string.reminder_repeat_weekdays)
    override fun repeatWeekends(): String = context.getString(R.string.reminder_repeat_weekends)

    override fun dayShort(dayOfWeekIndex: Int): String {
        val resId = when (dayOfWeekIndex.coerceIn(0, 6)) {
            0 -> R.string.reminder_day_mon
            1 -> R.string.reminder_day_tue
            2 -> R.string.reminder_day_wed
            3 -> R.string.reminder_day_thu
            4 -> R.string.reminder_day_fri
            5 -> R.string.reminder_day_sat
            else -> R.string.reminder_day_sun
        }
        return context.getString(resId)
    }

    override fun dayPrefixShort(joinedDays: String): String =
        context.getString(R.string.reminder_day_prefix_short, joinedDays)
}

object ReminderFormatter {

    const val WEEKDAYS_MASK = 0b0011111 // Mon..Fri (Bit 0..4)
    const val WEEKENDS_MASK = 0b1100000 // Sat..Sun (Bit 5..6)
    const val DAILY_MASK = 0b1111111    // Mon..Sun (Bit 0..6)

    fun formatTime(hour: Int, minute: Int): String {
        return String.format(
            Locale.US,
            "%02d:%02d",
            hour.coerceIn(0, 23),
            minute.coerceIn(0, 59),
        )
    }

    fun formatRepeatSummary(
        strings: ReminderStringProvider,
        repeatDaysBitmask: Int,
    ): String {
        val masked = repeatDaysBitmask and DAILY_MASK
        return when (masked) {
            0 -> strings.repeatOnce()
            DAILY_MASK -> strings.repeatDaily()
            WEEKDAYS_MASK -> strings.repeatWeekdays()
            WEEKENDS_MASK -> strings.repeatWeekends()
            else -> {
                val selected = buildList {
                    for (bitIdx in 0..6) {
                        if ((masked and (1 shl bitIdx)) != 0) {
                            add(strings.dayShort(bitIdx))
                        }
                    }
                }
                strings.dayPrefixShort(selected.joinToString("/"))
            }
        }
    }

    fun formatRepeatSummary(context: Context, repeatDaysBitmask: Int): String =
        formatRepeatSummary(ContextReminderStringProvider(context), repeatDaysBitmask)

    fun formatDateTabLabel(
        targetDateEpochDay: Long,
        referenceDate: LocalDate = LocalDate.now(),
    ): String {
        val targetDate = LocalDate.ofEpochDay(targetDateEpochDay)
        return if (targetDate.year == referenceDate.year) {
            "${targetDate.monthValue}/${targetDate.dayOfMonth}"
        } else {
            val shortYear = (targetDate.year % 100).coerceAtLeast(0)
            String.format(Locale.US, "%02d/%d/%d", shortYear, targetDate.monthValue, targetDate.dayOfMonth)
        }
    }

    fun formatCompactBadge(
        strings: ReminderStringProvider,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long? = null,
        referenceDate: LocalDate = LocalDate.now(),
    ): String {
        val timeText = formatTime(hour, minute)
        val masked = repeatDaysBitmask and DAILY_MASK
        return when {
            masked == 0 && targetDateEpochDay != null -> {
                "${formatDateTabLabel(targetDateEpochDay, referenceDate)} $timeText"
            }
            masked == 0 -> timeText
            else -> "${formatRepeatSummary(strings, masked)} $timeText"
        }
    }

    fun formatCompactBadge(
        context: Context,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long? = null,
        referenceDate: LocalDate = LocalDate.now(),
    ): String = formatCompactBadge(
        strings = ContextReminderStringProvider(context),
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        targetDateEpochDay = targetDateEpochDay,
        referenceDate = referenceDate,
    )

    fun formatSavedSummary(
        strings: ReminderStringProvider,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long? = null,
        referenceDate: LocalDate = LocalDate.now(),
    ): String {
        val timeText = formatTime(hour, minute)
        val masked = repeatDaysBitmask and DAILY_MASK
        if (masked == 0 && targetDateEpochDay != null) {
            return "${formatDateWithWeekday(strings, targetDateEpochDay, referenceDate)} $timeText"
        }
        return "${formatRepeatSummary(strings, repeatDaysBitmask)} $timeText"
    }

    fun formatSavedSummary(
        context: Context,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long? = null,
        referenceDate: LocalDate = LocalDate.now(),
    ): String = formatSavedSummary(
        strings = ContextReminderStringProvider(context),
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        targetDateEpochDay = targetDateEpochDay,
        referenceDate = referenceDate,
    )

    fun formatDateWithWeekday(
        strings: ReminderStringProvider,
        targetDateEpochDay: Long,
        referenceDate: LocalDate = LocalDate.now(),
    ): String {
        val targetDate = LocalDate.ofEpochDay(targetDateEpochDay)
        val dayShort = strings.dayPrefixShort(
            strings.dayShort((targetDate.dayOfWeek.value - 1).coerceIn(0, 6))
        )
        val dateText = if (targetDate.year == referenceDate.year) {
            "${targetDate.monthValue}/${targetDate.dayOfMonth}"
        } else {
            "${targetDate.year}/${targetDate.monthValue}/${targetDate.dayOfMonth}"
        }
        return "$dateText ($dayShort)"
    }

    fun formatDateWithWeekday(
        context: Context,
        targetDateEpochDay: Long,
        referenceDate: LocalDate = LocalDate.now(),
    ): String = formatDateWithWeekday(
        strings = ContextReminderStringProvider(context),
        targetDateEpochDay = targetDateEpochDay,
        referenceDate = referenceDate,
    )

    fun formatNextOccurrence(
        strings: ReminderStringProvider,
        triggerEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        referenceDate: LocalDate = LocalDate.now(zone),
    ): String {
        val targetZdt = Instant.ofEpochMilli(triggerEpochMillis).atZone(zone)
        val targetDate = targetZdt.toLocalDate()
        val daysApart = ChronoUnit.DAYS.between(referenceDate, targetDate)
        val dayShort = strings.dayPrefixShort(
            strings.dayShort((targetZdt.dayOfWeek.value - 1).coerceIn(0, 6))
        )
        val timeText = formatTime(targetZdt.hour, targetZdt.minute)
        return if (daysApart >= 7L) {
            "${targetDate.monthValue}/${targetDate.dayOfMonth} ($dayShort) $timeText"
        } else {
            "$dayShort $timeText"
        }
    }

    fun formatNextOccurrence(
        context: Context,
        triggerEpochMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        referenceDate: LocalDate = LocalDate.now(zone),
    ): String = formatNextOccurrence(
        strings = ContextReminderStringProvider(context),
        triggerEpochMillis = triggerEpochMillis,
        zone = zone,
        referenceDate = referenceDate,
    )
}
