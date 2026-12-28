package com.example.totalcheck.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.LiveSessionCoordinator
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.repository.ChecklistRepository
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

internal enum class ReminderFireNotificationAction {
    SEND_STANDARD_NOTIFICATION,
    OVERRIDE_WITH_ALWAYS_ON_LIVE,
    OVERRIDE_WITH_WINDOWED_LIVE,
    OVERRIDE_WITH_LEGACY_LIVE,
    OVERRIDE_REFRESH_ACTIVE_SESSION,
}

internal data class ReminderFireLiveOverrideDecision(
    val action: ReminderFireNotificationAction,
    val liveSchedule: ReminderEntity? = null,
    val windowEndEpochMillis: Long? = null,
)

/**
 * 純 Kotlin 通知覆蓋判定:
 * 當 KIND_REMINDER 到點時, 若同目標 (同 checklistId + itemId 嚴格隔離) 已啟用 24hr 常駐即時動態,
 * 或當下落在 KIND_LIVE_UPDATE / 舊相容時段視窗內, 或已有未滑除未過期之活躍即時動態 Session,
 * 一律由即時動態覆蓋並跳過一般提醒通知, 嚴禁同時彈出兩條通知.
 */
internal fun resolveReminderFireLiveOverrideDecision(
    firingReminder: ReminderEntity,
    targetLiveSchedule: ReminderEntity?,
    activeSessions: List<ActiveLiveSessionRecord>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): ReminderFireLiveOverrideDecision {
    val targetChecklistId = firingReminder.checklistId
    val targetItemId = firingReminder.itemId?.takeIf { it > 0L }

    val matchingLiveSchedule = targetLiveSchedule?.takeIf { schedule ->
        schedule.isEnabled &&
            schedule.liveUpdateEnabled &&
            schedule.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE &&
            schedule.checklistId == targetChecklistId &&
            (schedule.itemId?.takeIf { it > 0L } == targetItemId)
    }
    if (matchingLiveSchedule != null) {
        if (LiveSessionWindowMath.isAlwaysOnLiveReminder(matchingLiveSchedule)) {
            return ReminderFireLiveOverrideDecision(
                action = ReminderFireNotificationAction.OVERRIDE_WITH_ALWAYS_ON_LIVE,
                liveSchedule = matchingLiveSchedule,
            )
        }
        val activeBounds = LiveSessionWindowMath.resolveActiveWindowForNow(
            reminder = matchingLiveSchedule,
            nowMillis = nowMillis,
            zone = zone,
        )
        if (activeBounds != null && activeBounds.endAtMillis > nowMillis) {
            return ReminderFireLiveOverrideDecision(
                action = ReminderFireNotificationAction.OVERRIDE_WITH_WINDOWED_LIVE,
                liveSchedule = matchingLiveSchedule,
                windowEndEpochMillis = activeBounds.endAtMillis,
            )
        }
    }

    if (firingReminder.scheduleKind == ReminderEntity.KIND_REMINDER &&
        LiveSessionWindowMath.isEligibleLiveSessionReminder(firingReminder)
    ) {
        val endAtMillis = LiveSessionWindowMath.computeWindowEndEpochMillis(
            reminder = firingReminder,
            startEpochMillis = nowMillis,
            zone = zone,
        )
        if (endAtMillis != null && endAtMillis > nowMillis) {
            return ReminderFireLiveOverrideDecision(
                action = ReminderFireNotificationAction.OVERRIDE_WITH_LEGACY_LIVE,
                liveSchedule = firingReminder,
                windowEndEpochMillis = endAtMillis,
            )
        }
    }

    val targetSessionKey = ActiveLiveSessionRecord.sessionKeyFor(
        checklistId = targetChecklistId,
        itemId = targetItemId,
    )
    val hasActiveSession = activeSessions.any { record ->
        record.sessionKey == targetSessionKey &&
            !record.dismissed &&
            (record.isAlwaysOn || nowMillis < record.endAtMillis)
    }
    if (hasActiveSession) {
        return ReminderFireLiveOverrideDecision(
            action = ReminderFireNotificationAction.OVERRIDE_REFRESH_ACTIVE_SESSION,
        )
    }

    return ReminderFireLiveOverrideDecision(
        action = ReminderFireNotificationAction.SEND_STANDARD_NOTIFICATION,
    )
}

internal interface ReminderFirePort {
    suspend fun getReminderById(reminderId: Long): ReminderEntity?
    suspend fun getTargetLiveUpdateSchedule(checklistId: Long, itemId: Long?): ReminderEntity?
    suspend fun readActiveLiveSessions(): List<ActiveLiveSessionRecord>
    suspend fun disableAndClearTargetDate(reminderId: Long)
    suspend fun setReminderEnabled(reminderId: Long, isEnabled: Boolean, triggerEpochMillis: Long)
    fun scheduleReminder(reminder: ReminderEntity)
    fun cancelReminder(reminderId: Long)
    suspend fun applyAutoRestoreForItem(itemId: Long)
    suspend fun sendStandardReminderNotification(reminder: ReminderEntity): Boolean
    suspend fun startAlwaysOnLiveSession(checklistId: Long, itemId: Long?, iconEmoji: String?)
    suspend fun startScheduledLiveSession(checklistId: Long, endAtMillis: Long, itemId: Long?, iconEmoji: String?)
    suspend fun refreshActiveLiveSessions()
    suspend fun syncWidgetsNow()
    suspend fun syncLiveUpdatesNow()
}

/**
 * 純 Kotlin 可測之 ACTION_FIRE_REMINDER 核心流程:
 * 1. 先完成單次停用或週期下次鬧鐘重排 (確保重複鬧鐘鏈絕不因覆蓋而中斷);
 * 2. 依 scheduleKind 分派自動復原, 獨立即時動態或清點提醒 (即時動態生效時覆蓋一般通知);
 * 3. 最後同步小工具與即時動態狀態.
 */
internal suspend fun executeFireReminder(
    reminderId: Long,
    port: ReminderFirePort,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    if (reminderId <= 0L) return
    val reminder = port.getReminderById(reminderId) ?: return
    if (!reminder.isEnabled) return
    if (LiveSessionWindowMath.isAlwaysOnLiveReminder(reminder)) {
        port.cancelReminder(reminder.id)
        port.syncLiveUpdatesNow()
        return
    }

    val maskedDays = reminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
    if (maskedDays == 0) {
        port.disableAndClearTargetDate(reminder.id)
    } else {
        val nextTrigger = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = reminder.hour,
            minute = reminder.minute,
            repeatDaysBitmask = maskedDays,
            nowMillis = nowMillis,
            zone = zone,
        )
        val updated = reminder.copy(
            isEnabled = true,
            triggerEpochMillis = nextTrigger,
        )
        port.setReminderEnabled(
            reminderId = updated.id,
            isEnabled = true,
            triggerEpochMillis = nextTrigger,
        )
        port.scheduleReminder(updated)
    }

    when (reminder.scheduleKind) {
        ReminderEntity.KIND_AUTO_RESTORE -> {
            val itemIdTarget = reminder.itemId
            if (itemIdTarget != null) {
                port.applyAutoRestoreForItem(itemIdTarget)
            }
        }
        ReminderEntity.KIND_LIVE_UPDATE -> {
            if (LiveSessionWindowMath.isEligibleLiveSessionReminder(reminder)) {
                val endAtMillis = LiveSessionWindowMath.computeWindowEndEpochMillis(
                    reminder = reminder,
                    startEpochMillis = nowMillis,
                    zone = zone,
                )
                if (endAtMillis != null && endAtMillis > nowMillis) {
                    runSuspendCatching {
                        port.startScheduledLiveSession(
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
            val targetLiveSchedule = runSuspendCatching {
                port.getTargetLiveUpdateSchedule(reminder.checklistId, reminder.itemId)
            }.getOrNull()
            val activeSessions = runSuspendCatching {
                port.readActiveLiveSessions()
            }.getOrDefault(emptyList())
            val decision = resolveReminderFireLiveOverrideDecision(
                firingReminder = reminder,
                targetLiveSchedule = targetLiveSchedule,
                activeSessions = activeSessions,
                nowMillis = nowMillis,
                zone = zone,
            )
            when (decision.action) {
                ReminderFireNotificationAction.OVERRIDE_WITH_ALWAYS_ON_LIVE -> {
                    val liveSchedule = decision.liveSchedule
                    if (liveSchedule != null) {
                        runSuspendCatching {
                            port.startAlwaysOnLiveSession(
                                checklistId = liveSchedule.checklistId,
                                itemId = liveSchedule.itemId,
                                iconEmoji = liveSchedule.liveIconEmoji,
                            )
                        }
                    }
                }
                ReminderFireNotificationAction.OVERRIDE_WITH_WINDOWED_LIVE,
                ReminderFireNotificationAction.OVERRIDE_WITH_LEGACY_LIVE -> {
                    val liveSchedule = decision.liveSchedule
                    val endAtMillis = decision.windowEndEpochMillis
                    if (liveSchedule != null && endAtMillis != null && endAtMillis > nowMillis) {
                        runSuspendCatching {
                            port.startScheduledLiveSession(
                                checklistId = liveSchedule.checklistId,
                                endAtMillis = endAtMillis,
                                itemId = liveSchedule.itemId,
                                iconEmoji = liveSchedule.liveIconEmoji,
                            )
                        }
                    }
                }
                ReminderFireNotificationAction.OVERRIDE_REFRESH_ACTIVE_SESSION -> {
                    runSuspendCatching {
                        port.refreshActiveLiveSessions()
                    }
                }
                ReminderFireNotificationAction.SEND_STANDARD_NOTIFICATION -> {
                    port.sendStandardReminderNotification(reminder)
                }
            }
        }
    }
    port.syncWidgetsNow()
    port.syncLiveUpdatesNow()
}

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
                    val prefsRepo = UserPreferencesRepository(appContext)
                    val firePort = object : ReminderFirePort {
                        override suspend fun getReminderById(reminderId: Long): ReminderEntity? =
                            reminderDao.getReminderById(reminderId)

                        override suspend fun getTargetLiveUpdateSchedule(
                            checklistId: Long,
                            itemId: Long?,
                        ): ReminderEntity? = if (itemId == null) {
                            reminderDao.getChecklistLevelSchedule(checklistId, ReminderEntity.KIND_LIVE_UPDATE)
                        } else {
                            reminderDao.getItemLevelReminder(itemId, ReminderEntity.KIND_LIVE_UPDATE)
                        }

                        override suspend fun readActiveLiveSessions(): List<ActiveLiveSessionRecord> =
                            prefsRepo.readActiveLiveSessions()

                        override suspend fun disableAndClearTargetDate(reminderId: Long) {
                            reminderDao.disableAndClearTargetDate(reminderId)
                        }

                        override suspend fun setReminderEnabled(
                            reminderId: Long,
                            isEnabled: Boolean,
                            triggerEpochMillis: Long,
                        ) {
                            reminderDao.setReminderEnabled(reminderId, isEnabled, triggerEpochMillis)
                        }

                        override fun scheduleReminder(reminder: ReminderEntity) {
                            ReminderScheduler.scheduleReminder(appContext, reminder)
                        }

                        override fun cancelReminder(reminderId: Long) {
                            ReminderScheduler.cancelReminder(appContext, reminderId)
                        }

                        override suspend fun applyAutoRestoreForItem(itemId: Long) {
                            repository.applyAutoRestoreForItem(itemId)
                        }

                        override suspend fun sendStandardReminderNotification(reminder: ReminderEntity): Boolean =
                            NotificationHelper.evaluateAndNotifyIfNeeded(
                                context = appContext,
                                reminder = reminder,
                                isTestNotification = false,
                            )

                        override suspend fun startAlwaysOnLiveSession(
                            checklistId: Long,
                            itemId: Long?,
                            iconEmoji: String?,
                        ) {
                            LiveSessionCoordinator.startAlwaysOnSession(
                                context = appContext,
                                checklistId = checklistId,
                                itemId = itemId,
                                iconEmoji = iconEmoji,
                            )
                        }

                        override suspend fun startScheduledLiveSession(
                            checklistId: Long,
                            endAtMillis: Long,
                            itemId: Long?,
                            iconEmoji: String?,
                        ) {
                            LiveSessionCoordinator.startScheduledSession(
                                context = appContext,
                                checklistId = checklistId,
                                endAtMillis = endAtMillis,
                                itemId = itemId,
                                iconEmoji = iconEmoji,
                            )
                        }

                        override suspend fun refreshActiveLiveSessions() {
                            LiveSessionCoordinator.syncAllActiveSessionsNow(appContext)
                        }

                        override suspend fun syncWidgetsNow() {
                            repository.syncWidgetsNow()
                        }

                        override suspend fun syncLiveUpdatesNow() {
                            repository.syncLiveUpdatesNow()
                        }
                    }
                    executeFireReminder(
                        reminderId = reminderId,
                        port = firePort,
                        nowMillis = System.currentTimeMillis(),
                    )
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
