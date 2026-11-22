package com.example.totalcheck.data.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.repository.ChecklistRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
        val pendingResult = goAsync()
        val wakeLock = runCatching {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                WAKE_LOCK_TAG
            )?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()

        bootScope.launch {
            try {
                val db = AppDatabase.getInstance(appContext)
                val reminderDao = db.reminderDao()
                val checklistDao = db.checklistDao()
                val repository = ChecklistRepository(appContext, checklistDao, reminderDao)

                val enabledReminders = reminderDao.getEnabledReminders()
                val nowMillis = System.currentTimeMillis()
                for (reminder in enabledReminders) {
                    val maskedDays = reminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
                    val isClockChanged =
                        action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
                    if (maskedDays == 0) {
                        val effectiveTriggerMillis = if (isClockChanged && reminder.targetDateEpochDay != null) {
                            ReminderScheduler.computeExactTargetDateTriggerMillis(
                                hour = reminder.hour,
                                minute = reminder.minute,
                                targetDateEpochDay = reminder.targetDateEpochDay
                            )
                        } else {
                            reminder.triggerEpochMillis
                        }
                        if (effectiveTriggerMillis <= nowMillis) {
                            reminderDao.disableAndClearTargetDate(reminder.id)
                            val overdueMillis = nowMillis - effectiveTriggerMillis
                            if (overdueMillis in 0L..OVERDUE_CATCHUP_WINDOW_MS) {
                                if (reminder.scheduleKind == ReminderEntity.KIND_AUTO_RESTORE) {
                                    reminder.itemId?.let { itemId ->
                                        repository.applyAutoRestoreForItem(itemId)
                                    }
                                } else {
                                    NotificationHelper.evaluateAndNotifyIfNeeded(
                                        context = appContext,
                                        reminder = reminder,
                                        isTestNotification = false
                                    )
                                }
                            }
                        } else {
                            val updated = if (effectiveTriggerMillis != reminder.triggerEpochMillis) {
                                reminderDao.setReminderEnabled(
                                    id = reminder.id,
                                    isEnabled = true,
                                    triggerEpochMillis = effectiveTriggerMillis
                                )
                                reminder.copy(triggerEpochMillis = effectiveTriggerMillis)
                            } else {
                                reminder
                            }
                            ReminderScheduler.scheduleReminder(appContext, updated)
                        }
                    } else {
                        val nextTrigger = if (!isClockChanged && reminder.triggerEpochMillis > nowMillis) {
                            reminder.triggerEpochMillis
                        } else {
                            ReminderScheduler.computeNextTriggerEpochMillis(
                                hour = reminder.hour,
                                minute = reminder.minute,
                                repeatDaysBitmask = maskedDays,
                                nowMillis = nowMillis
                            )
                        }
                        val updated = reminder.copy(
                            isEnabled = true,
                            triggerEpochMillis = nextTrigger
                        )
                        if (nextTrigger != reminder.triggerEpochMillis) {
                            reminderDao.setReminderEnabled(
                                id = updated.id,
                                isEnabled = true,
                                triggerEpochMillis = nextTrigger
                            )
                        }
                        ReminderScheduler.scheduleReminder(appContext, updated)
                    }
                }
                repository.syncWidgetsNow()
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) {
                        wakeLock.release()
                    }
                }
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val OVERDUE_CATCHUP_WINDOW_MS = 12L * 60L * 60L * 1000L
        private const val WAKE_LOCK_TAG = "totalcheck:reminder_wake"
        private const val WAKE_LOCK_TIMEOUT_MS = 10_000L
        private val bootScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
