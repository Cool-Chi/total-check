package com.example.totalcheck.data.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.totalcheck.MainActivity
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.local.ReminderEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class ResolvedSchedule(
    val targetDateEpochDay: Long?,
    val triggerEpochMillis: Long,
    val wasRolledOverToTomorrow: Boolean,
    val isExpired: Boolean = false,
)

/**
 * Pure-Kotlin descriptor for alarm targets scheduled or cancelled through [AlarmGateway].
 */
sealed interface AlarmTarget {
    data class FireReminder(val reminderId: Long) : AlarmTarget

    data class SnoozeReminder(
        val reminderId: Long,
        val checklistId: Long,
        val itemId: Long?,
        val onlyIfUnchecked: Boolean,
        val stableKey: Long,
    ) : AlarmTarget

    data class LiveSessionEnd(
        val checklistId: Long,
        val endAtMillis: Long,
        val itemId: Long? = null,
    ) : AlarmTarget

    data class LiveSessionExpiringWarn(
        val checklistId: Long,
        val endAtMillis: Long,
        val itemId: Long? = null,
    ) : AlarmTarget
}

/**
 * Pure JVM abstraction over Android's [AlarmManager] and [PendingIntent] construction.
 */
interface AlarmGateway {
    fun canScheduleExactAlarms(): Boolean
    fun setAlarmClock(triggerAtMillis: Long, checklistId: Long, target: AlarmTarget)
    fun setExactAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget)
    fun setAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget)
    fun cancelFireAlarm(reminderId: Long)
    fun cancelSnoozeAlarm(reminderId: Long, stableKey: Long)
    fun cancelLiveSessionEndAlarm(checklistId: Long) = Unit
    fun cancelItemLiveSessionEndAlarm(itemId: Long) = Unit
    fun cancelLiveSessionExpiringWarnAlarm(checklistId: Long) = Unit
    fun cancelItemLiveSessionExpiringWarnAlarm(itemId: Long) = Unit
}

/**
 * Stateless, pure-JVM-testable alarm scheduling coordinator.
 */
class ReminderScheduleEngine(
    private val alarmGateway: AlarmGateway,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
) {
    fun scheduleReminder(reminder: ReminderEntity) {
        if (reminder.id <= 0L) return
        if (!reminder.isEnabled) {
            cancelReminder(reminder.id)
            return
        }
        if (reminder.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE) {
            if (!reminder.liveUpdateEnabled || reminder.windowEndMinuteOfDay == null) {
                cancelReminder(reminder.id)
                return
            }
        }
        val nowMillis = clock()
        val zone = zoneProvider()
        val triggerAtMillis = if (reminder.triggerEpochMillis > nowMillis) {
            reminder.triggerEpochMillis
        } else {
            val resolved = ReminderScheduler.resolveScheduledDateAndTrigger(
                hour = reminder.hour,
                minute = reminder.minute,
                repeatDaysBitmask = reminder.repeatDaysBitmask,
                targetDateEpochDay = reminder.targetDateEpochDay,
                nowMillis = nowMillis,
                zone = zone,
            )
            if (resolved.isExpired || resolved.triggerEpochMillis <= nowMillis) {
                cancelReminder(reminder.id)
                return
            }
            resolved.triggerEpochMillis
        }
        val useAlarmClock = reminder.scheduleKind == ReminderEntity.KIND_REMINDER
        scheduleExactOrFallback(
            triggerAtMillis = triggerAtMillis,
            target = AlarmTarget.FireReminder(reminder.id),
            useAlarmClock = useAlarmClock,
            checklistId = reminder.checklistId,
        )
    }

    fun scheduleSnooze(
        reminderId: Long,
        checklistId: Long,
        itemId: Long?,
        onlyIfUnchecked: Boolean,
        delayMinutes: Int = 15,
    ) {
        val safeDelayMinutes = delayMinutes.coerceAtLeast(1)
        val triggerAtMillis = clock() + safeDelayMinutes * 60_000L
        val stableKey = ReminderScheduler.resolveSnoozeStableKey(
            reminderId = reminderId,
            checklistId = checklistId,
            itemId = itemId,
        )
        scheduleExactOrFallback(
            triggerAtMillis = triggerAtMillis,
            target = AlarmTarget.SnoozeReminder(
                reminderId = reminderId,
                checklistId = checklistId,
                itemId = itemId,
                onlyIfUnchecked = onlyIfUnchecked,
                stableKey = stableKey,
            ),
            useAlarmClock = true,
            checklistId = checklistId,
        )
    }

    fun cancelReminder(reminderId: Long) {
        if (reminderId <= 0L) return
        alarmGateway.cancelFireAlarm(reminderId)
        cancelSnooze(reminderId)
    }

    fun cancelSnooze(
        reminderId: Long,
        checklistId: Long = 0L,
        itemId: Long? = null,
    ) {
        if (reminderId == 0L && checklistId <= 0L) return
        val stableKey = ReminderScheduler.resolveSnoozeStableKey(
            reminderId = reminderId,
            checklistId = checklistId,
            itemId = itemId,
        )
        alarmGateway.cancelSnoozeAlarm(reminderId = reminderId, stableKey = stableKey)
    }

    fun cancelReminders(reminders: List<ReminderEntity>) {
        reminders.forEach { cancelReminder(it.id) }
    }

    fun scheduleLiveSessionEnd(
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ) {
        val validItemId = itemId?.takeIf { it > 0L }
        if (checklistId <= 0L && validItemId == null) return
        if (endAtMillis <= clock()) {
            cancelLiveSessionEnd(checklistId = checklistId, itemId = validItemId)
            return
        }
        scheduleExactOrFallback(
            triggerAtMillis = endAtMillis,
            target = AlarmTarget.LiveSessionEnd(
                checklistId = checklistId,
                endAtMillis = endAtMillis,
                itemId = validItemId,
            ),
            useAlarmClock = false,
            checklistId = checklistId,
        )
    }

    fun cancelLiveSessionEnd(
        checklistId: Long,
        itemId: Long? = null,
    ) {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId != null) {
            alarmGateway.cancelItemLiveSessionEndAlarm(validItemId)
        } else {
            if (checklistId <= 0L) return
            alarmGateway.cancelLiveSessionEndAlarm(checklistId)
        }
    }

    fun scheduleLiveSessionExpiringWarn(
        checklistId: Long,
        warnAtMillis: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ) {
        val validItemId = itemId?.takeIf { it > 0L }
        if (checklistId <= 0L && validItemId == null) return
        if (warnAtMillis <= clock() || endAtMillis <= warnAtMillis) {
            cancelLiveSessionExpiringWarn(checklistId = checklistId, itemId = validItemId)
            return
        }
        scheduleExactOrFallback(
            triggerAtMillis = warnAtMillis,
            target = AlarmTarget.LiveSessionExpiringWarn(
                checklistId = checklistId,
                endAtMillis = endAtMillis,
                itemId = validItemId,
            ),
            useAlarmClock = false,
            checklistId = checklistId,
        )
    }

    fun cancelLiveSessionExpiringWarn(
        checklistId: Long,
        itemId: Long? = null,
    ) {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId != null) {
            alarmGateway.cancelItemLiveSessionExpiringWarnAlarm(validItemId)
        } else {
            if (checklistId <= 0L) return
            alarmGateway.cancelLiveSessionExpiringWarnAlarm(checklistId)
        }
    }

    private fun scheduleExactOrFallback(
        triggerAtMillis: Long,
        target: AlarmTarget,
        useAlarmClock: Boolean,
        checklistId: Long,
    ) {
        if (alarmGateway.canScheduleExactAlarms()) {
            try {
                if (useAlarmClock) {
                    alarmGateway.setAlarmClock(
                        triggerAtMillis = triggerAtMillis,
                        checklistId = checklistId,
                        target = target,
                    )
                } else {
                    alarmGateway.setExactAndAllowWhileIdle(
                        triggerAtMillis = triggerAtMillis,
                        target = target,
                    )
                }
                return
            } catch (_: SecurityException) {
                // Smooth fallback to inexact Doze-safe alarm when exact alarm permission is revoked.
            }
        }
        alarmGateway.setAndAllowWhileIdle(
            triggerAtMillis = triggerAtMillis,
            target = target,
        )
    }
}

internal class AndroidAlarmGateway(
    context: Context,
) : AlarmGateway {
    private val appContext = context.applicationContext

    private fun alarmManager(): AlarmManager? =
        appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun canScheduleExactAlarms(): Boolean {
        val manager = alarmManager() ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
    }

    override fun setAlarmClock(triggerAtMillis: Long, checklistId: Long, target: AlarmTarget) {
        val manager = alarmManager() ?: return
        val showIntent = buildAlarmShowPendingIntent(checklistId)
        manager.setAlarmClock(
            AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent),
            buildTargetPendingIntent(target),
        )
    }

    override fun setExactAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
        val manager = alarmManager() ?: return
        manager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            buildTargetPendingIntent(target),
        )
    }

    override fun setAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
        val manager = alarmManager() ?: return
        manager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAtMillis,
            buildTargetPendingIntent(target),
        )
    }

    override fun cancelFireAlarm(reminderId: Long) {
        val manager = alarmManager() ?: return
        manager.cancel(buildFirePendingIntent(reminderId))
    }

    override fun cancelSnoozeAlarm(reminderId: Long, stableKey: Long) {
        val manager = alarmManager() ?: return
        val snoozeIntent = Intent(appContext, ReminderBroadcastReceiver::class.java).apply {
            action = ReminderBroadcastReceiver.ACTION_FIRE_SNOOZE
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, reminderId)
            data = Uri.parse("totalcheck://reminder/snooze/$stableKey")
        }
        val pi = PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(PendingIntentRequestCodes.REMINDER_SNOOZE, stableKey),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.cancel(pi)
    }

    override fun cancelLiveSessionEndAlarm(checklistId: Long) {
        if (checklistId <= 0L) return
        val manager = alarmManager() ?: return
        manager.cancel(buildLiveSessionEndPendingIntent(checklistId = checklistId, endAtMillis = -1L))
    }

    override fun cancelItemLiveSessionEndAlarm(itemId: Long) {
        if (itemId <= 0L) return
        val manager = alarmManager() ?: return
        manager.cancel(
            buildLiveSessionEndPendingIntent(
                checklistId = 0L,
                endAtMillis = -1L,
                itemId = itemId,
            ),
        )
    }

    override fun cancelLiveSessionExpiringWarnAlarm(checklistId: Long) {
        if (checklistId <= 0L) return
        val manager = alarmManager() ?: return
        manager.cancel(buildLiveSessionExpiringWarnPendingIntent(checklistId = checklistId, endAtMillis = -1L))
    }

    override fun cancelItemLiveSessionExpiringWarnAlarm(itemId: Long) {
        if (itemId <= 0L) return
        val manager = alarmManager() ?: return
        manager.cancel(
            buildLiveSessionExpiringWarnPendingIntent(
                checklistId = 0L,
                endAtMillis = -1L,
                itemId = itemId,
            ),
        )
    }

    private fun buildTargetPendingIntent(target: AlarmTarget): PendingIntent = when (target) {
        is AlarmTarget.FireReminder -> buildFirePendingIntent(target.reminderId)
        is AlarmTarget.SnoozeReminder -> buildSnoozePendingIntent(target)
        is AlarmTarget.LiveSessionEnd -> buildLiveSessionEndPendingIntent(
            checklistId = target.checklistId,
            endAtMillis = target.endAtMillis,
            itemId = target.itemId,
        )
        is AlarmTarget.LiveSessionExpiringWarn -> buildLiveSessionExpiringWarnPendingIntent(
            checklistId = target.checklistId,
            endAtMillis = target.endAtMillis,
            itemId = target.itemId,
        )
    }

    private fun buildFirePendingIntent(reminderId: Long): PendingIntent {
        val intent = Intent(appContext, ReminderBroadcastReceiver::class.java).apply {
            action = ReminderBroadcastReceiver.ACTION_FIRE_REMINDER
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, reminderId)
            data = Uri.parse("totalcheck://reminder/fire/$reminderId")
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(PendingIntentRequestCodes.REMINDER_FIRE, reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildSnoozePendingIntent(target: AlarmTarget.SnoozeReminder): PendingIntent {
        val intent = Intent(appContext, ReminderBroadcastReceiver::class.java).apply {
            action = ReminderBroadcastReceiver.ACTION_FIRE_SNOOZE
            putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, target.reminderId)
            putExtra(ReminderBroadcastReceiver.EXTRA_CHECKLIST_ID, target.checklistId)
            if (target.itemId != null) {
                putExtra(ReminderBroadcastReceiver.EXTRA_ITEM_ID, target.itemId)
            }
            putExtra(ReminderBroadcastReceiver.EXTRA_ONLY_IF_UNCHECKED, target.onlyIfUnchecked)
            data = Uri.parse("totalcheck://reminder/snooze/${target.stableKey}")
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(PendingIntentRequestCodes.REMINDER_SNOOZE, target.stableKey),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildAlarmShowPendingIntent(checklistId: Long): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (checklistId > 0L) {
                putExtra(MainActivity.EXTRA_WIDGET_CHECKLIST_ID, checklistId)
            }
            data = Uri.parse("totalcheck://alarm/open/$checklistId")
        }
        val reqCode = PendingIntentRequestCodes.encode(PendingIntentRequestCodes.REMINDER_SHOW_ALARM, checklistId)
        return PendingIntent.getActivity(
            appContext,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildLiveSessionEndPendingIntent(
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ): PendingIntent {
        val validItemId = itemId?.takeIf { it > 0L }
        val intent = Intent().apply {
            component = ComponentName.createRelative(
                appContext.packageName,
                LIVE_NOTIFICATION_ACTION_RECEIVER_CLASS,
            )
            action = ACTION_LIVE_SESSION_END
            if (checklistId > 0L) {
                putExtra(EXTRA_LIVE_CHECKLIST_ID, checklistId)
            }
            if (validItemId != null) {
                putExtra(EXTRA_LIVE_ITEM_ID, validItemId)
            }
            if (endAtMillis > 0L) {
                putExtra(EXTRA_LIVE_END_AT_MILLIS, endAtMillis)
            }
            data = if (validItemId != null) {
                Uri.parse("totalcheck://live_session/item/end/$validItemId")
            } else {
                Uri.parse("totalcheck://live_session/end/$checklistId")
            }
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encodeLiveSessionEnd(
                checklistId = checklistId,
                itemId = validItemId,
            ),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildLiveSessionExpiringWarnPendingIntent(
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ): PendingIntent {
        val validItemId = itemId?.takeIf { it > 0L }
        val intent = Intent().apply {
            component = ComponentName.createRelative(
                appContext.packageName,
                LIVE_NOTIFICATION_ACTION_RECEIVER_CLASS,
            )
            action = ACTION_LIVE_EXPIRING_WARN
            if (checklistId > 0L) {
                putExtra(EXTRA_LIVE_CHECKLIST_ID, checklistId)
            }
            if (validItemId != null) {
                putExtra(EXTRA_LIVE_ITEM_ID, validItemId)
            }
            if (endAtMillis > 0L) {
                putExtra(EXTRA_LIVE_END_AT_MILLIS, endAtMillis)
            }
            data = if (validItemId != null) {
                Uri.parse("totalcheck://live_session/item/warn/$validItemId")
            } else {
                Uri.parse("totalcheck://live_session/warn/$checklistId")
            }
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encodeLiveSessionExpiringWarn(
                checklistId = checklistId,
                itemId = validItemId,
            ),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val LIVE_NOTIFICATION_ACTION_RECEIVER_CLASS =
            ".data.liveupdate.LiveNotificationActionReceiver"
        private const val ACTION_LIVE_SESSION_END =
            "com.example.totalcheck.liveupdate.ACTION_LIVE_SESSION_END"
        private const val ACTION_LIVE_EXPIRING_WARN =
            "com.example.totalcheck.liveupdate.ACTION_LIVE_EXPIRING_WARN"
        private const val EXTRA_LIVE_CHECKLIST_ID = "extra_live_checklist_id"
        private const val EXTRA_LIVE_ITEM_ID = "extra_live_item_id"
        private const val EXTRA_LIVE_END_AT_MILLIS = "extra_live_end_at_millis"
    }
}

object ReminderScheduler {

    private const val MILLIS_PER_DAY = 86_400_000L

    internal fun resolveSnoozeStableKey(
        reminderId: Long,
        checklistId: Long = 0L,
        itemId: Long? = null,
    ): Long {
        return if (reminderId != 0L) {
            reminderId
        } else {
            -((checklistId * 31L + (itemId ?: 0L)).coerceAtLeast(1L))
        }
    }

    /**
     * Converts a local civil [LocalDate] to UTC midnight epoch millis as required by Material 3 DatePicker.
     */
    fun localDateToUtcMillis(date: LocalDate): Long = date.toEpochDay() * MILLIS_PER_DAY

    /**
     * Converts a Material 3 DatePicker UTC midnight epoch millis value back to a civil [LocalDate] without
     * local timezone shift errors.
     */
    fun utcMillisToLocalDate(utcMillis: Long): LocalDate =
        LocalDate.ofEpochDay(Math.floorDiv(utcMillis, MILLIS_PER_DAY))

    fun resolveScheduledDateAndTrigger(
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long? = null,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): ResolvedSchedule {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val masked = repeatDaysBitmask and ReminderFormatter.DAILY_MASK

        if (masked == 0) {
            if (targetDateEpochDay != null) {
                val today = nowZdt.toLocalDate()
                val requestedDate = LocalDate.ofEpochDay(targetDateEpochDay)
                if (requestedDate.isBefore(today)) {
                    val pastCandidate = requestedDate.atTime(targetTime).atZone(zone)
                    return ResolvedSchedule(
                        targetDateEpochDay = requestedDate.toEpochDay(),
                        triggerEpochMillis = pastCandidate.toInstant().toEpochMilli(),
                        wasRolledOverToTomorrow = false,
                        isExpired = true,
                    )
                }
                var effectiveDate = requestedDate
                var rolledOverToTomorrow = false
                var candidate = effectiveDate.atTime(targetTime).atZone(zone)
                if (requestedDate == today && candidate.toInstant().toEpochMilli() <= nowMillis) {
                    effectiveDate = today.plusDays(1)
                    candidate = effectiveDate.atTime(targetTime).atZone(zone)
                    rolledOverToTomorrow = true
                }
                return ResolvedSchedule(
                    targetDateEpochDay = effectiveDate.toEpochDay(),
                    triggerEpochMillis = candidate.toInstant().toEpochMilli(),
                    wasRolledOverToTomorrow = rolledOverToTomorrow,
                    isExpired = false,
                )
            }
            var candidate = nowZdt.toLocalDate().atTime(targetTime).atZone(zone)
            if (candidate.toInstant().toEpochMilli() <= nowMillis) {
                candidate = candidate.plusDays(1)
            }
            return ResolvedSchedule(
                targetDateEpochDay = null,
                triggerEpochMillis = candidate.toInstant().toEpochMilli(),
                wasRolledOverToTomorrow = false,
                isExpired = false,
            )
        }

        for (dayOffset in 0L..7L) {
            val date = nowZdt.toLocalDate().plusDays(dayOffset)
            val bit = 1 shl (date.dayOfWeek.value - 1)
            if ((masked and bit) != 0) {
                val candidate = date.atTime(targetTime).atZone(zone)
                val candidateMillis = candidate.toInstant().toEpochMilli()
                if (candidateMillis > nowMillis) {
                    return ResolvedSchedule(
                        targetDateEpochDay = null,
                        triggerEpochMillis = candidateMillis,
                        wasRolledOverToTomorrow = false,
                        isExpired = false,
                    )
                }
            }
        }
        return ResolvedSchedule(
            targetDateEpochDay = null,
            triggerEpochMillis = nowMillis + MILLIS_PER_DAY,
            wasRolledOverToTomorrow = false,
            isExpired = false,
        )
    }

    fun computeNextTriggerEpochMillis(
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        nowMillis: Long = System.currentTimeMillis(),
        targetDateEpochDay: Long? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        return resolveScheduledDateAndTrigger(
            hour = hour,
            minute = minute,
            repeatDaysBitmask = repeatDaysBitmask,
            targetDateEpochDay = targetDateEpochDay,
            nowMillis = nowMillis,
            zone = zone,
        ).triggerEpochMillis
    }

    fun computeExactTargetDateTriggerMillis(
        hour: Int,
        minute: Int,
        targetDateEpochDay: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return LocalDate.ofEpochDay(targetDateEpochDay)
            .atTime(targetTime)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    fun computeNextOccurrenceAfterSkip(
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        currentTriggerEpochMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val masked = repeatDaysBitmask and ReminderFormatter.DAILY_MASK
        val standardNext = computeNextTriggerEpochMillis(
            hour = hour,
            minute = minute,
            repeatDaysBitmask = masked,
            nowMillis = nowMillis,
            zone = zone,
        )
        if (masked == 0) return standardNext
        val skipAnchor = maxOf(currentTriggerEpochMillis, standardNext) + 60_000L
        return computeNextTriggerEpochMillis(
            hour = hour,
            minute = minute,
            repeatDaysBitmask = masked,
            nowMillis = skipAnchor,
            zone = zone,
        )
    }

    fun isPeriodicReminderSkipped(
        reminder: ReminderEntity,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!reminder.isEnabled) return false
        val masked = reminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
        if (masked == 0) return false
        if (reminder.triggerEpochMillis <= nowMillis) return false
        val standardNext = computeNextTriggerEpochMillis(
            hour = reminder.hour,
            minute = reminder.minute,
            repeatDaysBitmask = masked,
            nowMillis = nowMillis,
            zone = zone,
        )
        return reminder.triggerEpochMillis > standardNext + 60_000L
    }

    fun scheduleReminder(context: Context, reminder: ReminderEntity) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).scheduleReminder(reminder)
    }

    fun scheduleSnooze(
        context: Context,
        reminderId: Long,
        checklistId: Long,
        itemId: Long?,
        onlyIfUnchecked: Boolean,
        delayMinutes: Int = 15,
    ) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).scheduleSnooze(
            reminderId = reminderId,
            checklistId = checklistId,
            itemId = itemId,
            onlyIfUnchecked = onlyIfUnchecked,
            delayMinutes = delayMinutes,
        )
    }

    fun cancelReminder(context: Context, reminderId: Long) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).cancelReminder(reminderId)
    }

    fun cancelSnooze(
        context: Context,
        reminderId: Long,
        checklistId: Long = 0L,
        itemId: Long? = null,
    ) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).cancelSnooze(
            reminderId = reminderId,
            checklistId = checklistId,
            itemId = itemId,
        )
    }

    fun cancelReminders(context: Context, reminders: List<ReminderEntity>) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).cancelReminders(reminders)
    }

    fun scheduleLiveSessionEnd(
        context: Context,
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).scheduleLiveSessionEnd(
            checklistId = checklistId,
            endAtMillis = endAtMillis,
            itemId = itemId,
        )
    }

    fun cancelLiveSessionEnd(
        context: Context,
        checklistId: Long,
        itemId: Long? = null,
    ) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).cancelLiveSessionEnd(
            checklistId = checklistId,
            itemId = itemId,
        )
    }

    fun scheduleLiveSessionExpiringWarn(
        context: Context,
        checklistId: Long,
        warnAtMillis: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).scheduleLiveSessionExpiringWarn(
            checklistId = checklistId,
            warnAtMillis = warnAtMillis,
            endAtMillis = endAtMillis,
            itemId = itemId,
        )
    }

    fun cancelLiveSessionExpiringWarn(
        context: Context,
        checklistId: Long,
        itemId: Long? = null,
    ) {
        ReminderScheduleEngine(AndroidAlarmGateway(context)).cancelLiveSessionExpiringWarn(
            checklistId = checklistId,
            itemId = itemId,
        )
    }
}
