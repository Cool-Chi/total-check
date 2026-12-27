package com.example.totalcheck.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.LiveSessionCoordinator
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.repository.ChecklistRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class ReminderBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appContext = context.applicationContext
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val checklistId = intent.getLongExtra(EXTRA_CHECKLIST_ID, -1L)
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L).takeIf { it > 0L }
        val onlyIfUnchecked = intent.getBooleanExtra(EXTRA_ONLY_IF_UNCHECKED, true)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)

        withBroadcastWakeLock(context = appContext, scope = receiverScope) {
            val db = AppDatabase.getInstance(appContext)
            val reminderDao = db.reminderDao()
            val checklistDao = db.checklistDao()
            val repository = ChecklistRepository(appContext, checklistDao, reminderDao)

            when (action) {
                ACTION_FIRE_REMINDER -> {
                    if (reminderId <= 0L) return@withBroadcastWakeLock
                    val reminder = reminderDao.getReminderById(reminderId) ?: return@withBroadcastWakeLock
                    if (!reminder.isEnabled) return@withBroadcastWakeLock
                    if (LiveSessionWindowMath.isAlwaysOnLiveReminder(reminder)) {
                        ReminderScheduler.cancelReminder(appContext, reminder.id)
                        repository.syncLiveUpdatesNow()
                        return@withBroadcastWakeLock
                    }

                    val maskedDays = reminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
                    if (maskedDays == 0) {
                        // One-time reminder (including specific-date): auto-disable and clear targetDate after firing.
                        reminderDao.disableAndClearTargetDate(reminder.id)
                    } else {
                        // Recurring reminder: compute and schedule next occurrence.
                        val nextTrigger = ReminderScheduler.computeNextTriggerEpochMillis(
                            hour = reminder.hour,
                            minute = reminder.minute,
                            repeatDaysBitmask = maskedDays
                        )
                        val updated = reminder.copy(
                            isEnabled = true,
                            triggerEpochMillis = nextTrigger
                        )
                        reminderDao.setReminderEnabled(
                            id = updated.id,
                            isEnabled = true,
                            triggerEpochMillis = nextTrigger
                        )
                        ReminderScheduler.scheduleReminder(appContext, updated)
                    }

                    when (reminder.scheduleKind) {
                        ReminderEntity.KIND_AUTO_RESTORE -> {
                            val itemIdTarget = reminder.itemId
                            if (itemIdTarget != null) {
                                repository.applyAutoRestoreForItem(itemIdTarget)
                            }
                        }
                        ReminderEntity.KIND_LIVE_UPDATE -> {
                            if (LiveSessionWindowMath.isEligibleLiveSessionReminder(reminder)) {
                                val nowMillis = System.currentTimeMillis()
                                val endAtMillis = LiveSessionWindowMath.computeWindowEndEpochMillis(
                                    reminder = reminder,
                                    startEpochMillis = nowMillis,
                                )
                                if (endAtMillis != null && endAtMillis > nowMillis) {
                                    runSuspendCatching {
                                        LiveSessionCoordinator.startScheduledSession(
                                            context = appContext,
                                            checklistId = reminder.checklistId,
                                            endAtMillis = endAtMillis,
                                            itemId = reminder.itemId,
                                            iconEmoji = reminder.liveIconEmoji,
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            val didNotify = NotificationHelper.evaluateAndNotifyIfNeeded(
                                context = appContext,
                                reminder = reminder,
                                isTestNotification = false
                            )
                            if (didNotify && LiveSessionWindowMath.isEligibleLiveSessionReminder(reminder)) {
                                val nowMillis = System.currentTimeMillis()
                                val endAtMillis = LiveSessionWindowMath.computeWindowEndEpochMillis(
                                    reminder = reminder,
                                    startEpochMillis = nowMillis,
                                )
                                if (endAtMillis != null && endAtMillis > nowMillis) {
                                    runSuspendCatching {
                                        LiveSessionCoordinator.startScheduledSession(
                                            context = appContext,
                                            checklistId = reminder.checklistId,
                                            endAtMillis = endAtMillis,
                                            itemId = reminder.itemId,
                                            iconEmoji = reminder.liveIconEmoji,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    repository.syncWidgetsNow()
                    repository.syncLiveUpdatesNow()
                }

                    ACTION_FIRE_SNOOZE -> {
                        val candidateReminder = if (reminderId > 0L) {
                            reminderDao.getReminderById(reminderId)
                        } else if (checklistId > 0L) {
                            ReminderEntity(
                                id = 0L,
                                checklistId = checklistId,
                                itemId = itemId,
                                hour = 0,
                                minute = 0,
                                onlyIfUnchecked = onlyIfUnchecked,
                                isEnabled = true
                            )
                        } else {
                            null
                        }
                        val targetReminder = candidateReminder ?: return@withBroadcastWakeLock

                        NotificationHelper.evaluateAndNotifyIfNeeded(
                            context = appContext,
                            reminder = targetReminder,
                            isTestNotification = false
                        )
                    }

                    ACTION_SNOOZE_5M,
                    ACTION_SNOOZE_15M -> {
                        val defaultDelay = if (action == ACTION_SNOOZE_5M) 5 else 15
                        val delayMinutes = intent
                            .getIntExtra(EXTRA_SNOOZE_MINUTES, defaultDelay)
                            .coerceIn(1, 180)
                        val resolvedChecklistId = if (checklistId > 0L) {
                            checklistId
                        } else {
                            reminderDao.getReminderById(reminderId)?.checklistId ?: -1L
                        }
                        if (resolvedChecklistId > 0L) {
                            ReminderScheduler.scheduleSnooze(
                                context = appContext,
                                reminderId = reminderId,
                                checklistId = resolvedChecklistId,
                                itemId = itemId,
                                onlyIfUnchecked = onlyIfUnchecked,
                                delayMinutes = delayMinutes
                            )
                            NotificationHelper.cancelNotificationById(appContext, notificationId)
                        }
                    }

                    ACTION_MARK_ALL_CHECKED -> {
                        NotificationHelper.cancelNotificationById(appContext, notificationId)
                        ReminderScheduler.cancelSnooze(
                            context = appContext,
                            reminderId = reminderId,
                            checklistId = checklistId,
                            itemId = null,
                        )
                        if (checklistId > 0L) {
                            repository.checkAllChecklistItems(checklistId)
                            repository.syncWidgetsNow()
                            repository.syncLiveUpdatesNow()
                        }
                    }

                    ACTION_MARK_ITEM_CHECKED -> {
                        NotificationHelper.cancelNotificationById(appContext, notificationId)
                        ReminderScheduler.cancelSnooze(
                            context = appContext,
                            reminderId = reminderId,
                            checklistId = checklistId,
                            itemId = itemId,
                        )
                        if (itemId != null && itemId > 0L) {
                            repository.setItemChecked(itemId = itemId, isChecked = true)
                            repository.syncWidgetsNow()
                            repository.syncLiveUpdatesNow()
                        }
                    }
                }
        }
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "com.example.totalcheck.reminder.ACTION_FIRE_REMINDER"
        const val ACTION_FIRE_SNOOZE = "com.example.totalcheck.reminder.ACTION_FIRE_SNOOZE"
        const val ACTION_SNOOZE_5M = "com.example.totalcheck.reminder.ACTION_SNOOZE_5M"
        const val ACTION_SNOOZE_15M = "com.example.totalcheck.reminder.ACTION_SNOOZE_15M"
        const val ACTION_MARK_ALL_CHECKED = "com.example.totalcheck.reminder.ACTION_MARK_ALL_CHECKED"
        const val ACTION_MARK_ITEM_CHECKED = "com.example.totalcheck.reminder.ACTION_MARK_ITEM_CHECKED"

        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_CHECKLIST_ID = "extra_reminder_checklist_id"
        const val EXTRA_ITEM_ID = "extra_reminder_item_id"
        const val EXTRA_ONLY_IF_UNCHECKED = "extra_reminder_only_if_unchecked"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"

        private val receiverExceptionHandler = CoroutineExceptionHandler { _, _ -> }
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + receiverExceptionHandler)
    }
}
