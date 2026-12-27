package com.example.totalcheck.data.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.LiveSessionCoordinator
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.liveupdate.QuickAddNotificationManager
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.repository.ChecklistRepository
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

internal sealed interface BootReminderAction {
    data object SkipAlwaysOnLive : BootReminderAction
    data class DisableAndMaybeCatchUp(val overdueMillis: Long) : BootReminderAction
    data class Schedule(val triggerEpochMillis: Long, val persistUpdate: Boolean) : BootReminderAction
}

internal fun resolveBootOrClockReminderAction(
    reminder: ReminderEntity,
    isClockOrTimezoneChanged: Boolean,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): BootReminderAction {
    if (LiveSessionWindowMath.isAlwaysOnLiveReminder(reminder)) {
        return BootReminderAction.SkipAlwaysOnLive
    }
    val maskedDays = reminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
    if (maskedDays == 0) {
        if (reminder.targetDateEpochDay != null) {
            val effectiveTriggerMillis = if (isClockOrTimezoneChanged) {
                ReminderScheduler.computeExactTargetDateTriggerMillis(
                    hour = reminder.hour,
                    minute = reminder.minute,
                    targetDateEpochDay = reminder.targetDateEpochDay,
                    zone = zone,
                )
            } else {
                reminder.triggerEpochMillis
            }
            return if (effectiveTriggerMillis <= nowMillis) {
                BootReminderAction.DisableAndMaybeCatchUp(overdueMillis = nowMillis - effectiveTriggerMillis)
            } else {
                BootReminderAction.Schedule(
                    triggerEpochMillis = effectiveTriggerMillis,
                    persistUpdate = effectiveTriggerMillis != reminder.triggerEpochMillis,
                )
            }
        }

        if (isClockOrTimezoneChanged) {
            val recalculated = ReminderScheduler.computeNextTriggerEpochMillis(
                hour = reminder.hour,
                minute = reminder.minute,
                repeatDaysBitmask = 0,
                nowMillis = nowMillis,
                targetDateEpochDay = null,
                zone = zone,
            )
            return BootReminderAction.Schedule(
                triggerEpochMillis = recalculated,
                persistUpdate = recalculated != reminder.triggerEpochMillis,
            )
        }

        return if (reminder.triggerEpochMillis <= nowMillis) {
            BootReminderAction.DisableAndMaybeCatchUp(overdueMillis = nowMillis - reminder.triggerEpochMillis)
        } else {
            BootReminderAction.Schedule(
                triggerEpochMillis = reminder.triggerEpochMillis,
                persistUpdate = false,
            )
        }
    }

    if (!isClockOrTimezoneChanged && reminder.triggerEpochMillis > nowMillis) {
        return BootReminderAction.Schedule(
            triggerEpochMillis = reminder.triggerEpochMillis,
            persistUpdate = false,
        )
    }

    val standardNext = ReminderScheduler.computeNextTriggerEpochMillis(
        hour = reminder.hour,
        minute = reminder.minute,
        repeatDaysBitmask = maskedDays,
        nowMillis = nowMillis,
        zone = zone,
    )

    val resolvedTrigger = if (isClockOrTimezoneChanged && reminder.triggerEpochMillis > standardNext) {
        // Preserve active skip-once (or multi-skip) occurrence while re-anchoring to the new
        // timezone's local wall-clock hour:minute by snapping to the nearest future valid occurrence.
        var bestCandidate = standardNext
        var bestDistance = abs(standardNext - reminder.triggerEpochMillis)
        var cursor = standardNext
        repeat(14) {
            val nextOccurrence = ReminderScheduler.computeNextOccurrenceAfterSkip(
                hour = reminder.hour,
                minute = reminder.minute,
                repeatDaysBitmask = maskedDays,
                currentTriggerEpochMillis = cursor,
                nowMillis = nowMillis,
                zone = zone,
            )
            if (nextOccurrence <= cursor) return@repeat
            val dist = abs(nextOccurrence - reminder.triggerEpochMillis)
            if (dist < bestDistance) {
                bestDistance = dist
                bestCandidate = nextOccurrence
                cursor = nextOccurrence
            } else {
                return@repeat
            }
        }
        bestCandidate
    } else {
        standardNext
    }

    return BootReminderAction.Schedule(
        triggerEpochMillis = resolvedTrigger,
        persistUpdate = resolvedTrigger != reminder.triggerEpochMillis,
    )
}

class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val handledActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
        if (action !in handledActions) return

        val appContext = context.applicationContext
        withBroadcastWakeLock(context = appContext, scope = bootScope) {
            val db = AppDatabase.getInstance(appContext)
                val reminderDao = db.reminderDao()
                val checklistDao = db.checklistDao()
                val repository = ChecklistRepository(appContext, checklistDao, reminderDao)

                val enabledReminders = reminderDao.getEnabledReminders()
                val nowMillis = System.currentTimeMillis()
                val isClockChanged =
                    action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
                val zone = ZoneId.systemDefault()

                for (reminder in enabledReminders) {
                    when (
                        val decision = resolveBootOrClockReminderAction(
                            reminder = reminder,
                            isClockOrTimezoneChanged = isClockChanged,
                            nowMillis = nowMillis,
                            zone = zone,
                        )
                    ) {
                        is BootReminderAction.SkipAlwaysOnLive -> {
                            ReminderScheduler.cancelReminder(appContext, reminder.id)
                        }

                        is BootReminderAction.DisableAndMaybeCatchUp -> {
                            reminderDao.disableAndClearTargetDate(reminder.id)
                            if (decision.overdueMillis in 0L..OVERDUE_CATCHUP_WINDOW_MS) {
                                when (reminder.scheduleKind) {
                                    ReminderEntity.KIND_AUTO_RESTORE -> {
                                        reminder.itemId?.let { itemId ->
                                            repository.applyAutoRestoreForItem(itemId)
                                        }
                                    }
                                    ReminderEntity.KIND_LIVE_UPDATE -> {
                                        runSuspendCatching {
                                            LiveSessionCoordinator.evaluateAndStartIfInWindow(
                                                context = appContext,
                                                reminder = reminder,
                                            )
                                        }
                                    }
                                    else -> {
                                        NotificationHelper.evaluateAndNotifyIfNeeded(
                                            context = appContext,
                                            reminder = reminder,
                                            isTestNotification = false
                                        )
                                    }
                                }
                            }
                        }

                        is BootReminderAction.Schedule -> {
                            val updated = if (decision.persistUpdate) {
                                reminderDao.setReminderEnabled(
                                    id = reminder.id,
                                    isEnabled = true,
                                    triggerEpochMillis = decision.triggerEpochMillis,
                                )
                                reminder.copy(
                                    isEnabled = true,
                                    triggerEpochMillis = decision.triggerEpochMillis,
                                )
                            } else {
                                reminder
                            }
                            ReminderScheduler.scheduleReminder(appContext, updated)
                        }
                    }
                }
            repository.syncWidgetsNow()
            runSuspendCatching { LiveSessionCoordinator.restoreAfterBoot(appContext) }
            runSuspendCatching { QuickAddNotificationManager.syncNow(appContext) }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val OVERDUE_CATCHUP_WINDOW_MS = 12L * 60L * 60L * 1000L
        private val bootExceptionHandler = CoroutineExceptionHandler { _, _ -> }
        private val bootScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + bootExceptionHandler)
    }
}
