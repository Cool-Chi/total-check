package com.example.totalcheck.data.repository

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.parser.ChecklistTransferCodec
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

data class UpsertReminderResult(
    val reminder: ReminderEntity,
    val wasRolledOverToTomorrow: Boolean,
)

enum class ReminderLongPressOutcome {
    SET_QUICK_15M,
    SKIPPED_PERIODIC_ONCE,
    CANCELLED,
}

data class ReminderLongPressResult(
    val outcome: ReminderLongPressOutcome,
    val reminder: ReminderEntity?,
    val previousReminder: ReminderEntity?,
)

/**
 * Resolves a reminder's effective state when restoring/unarchiving an item or checklist.
 * Expired specific-date one-time reminders are disabled and have their stale targetDate cleared
 * so they never resurrect as future alarms.
 */
internal fun resolveUnarchiveReminderTransition(
    schedule: ReminderEntity,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): ReminderEntity {
    if (!schedule.isEnabled) return schedule
    val maskedDays = schedule.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
    if (maskedDays == 0 && schedule.targetDateEpochDay != null) {
        val exactTrigger = ReminderScheduler.computeExactTargetDateTriggerMillis(
            hour = schedule.hour,
            minute = schedule.minute,
            targetDateEpochDay = schedule.targetDateEpochDay,
            zone = zone,
        )
        return if (exactTrigger <= nowMillis) {
            schedule.copy(
                isEnabled = false,
                triggerEpochMillis = 0L,
                targetDateEpochDay = null,
            )
        } else {
            schedule.copy(triggerEpochMillis = exactTrigger)
        }
    }

    if (schedule.triggerEpochMillis > nowMillis) {
        return schedule
    }
    val refreshedTrigger = ReminderScheduler.computeNextTriggerEpochMillis(
        hour = schedule.hour,
        minute = schedule.minute,
        repeatDaysBitmask = schedule.repeatDaysBitmask,
        nowMillis = nowMillis,
        targetDateEpochDay = null,
        zone = zone,
    )
    return schedule.copy(triggerEpochMillis = refreshedTrigger)
}

/**
 * Handles reminder & auto-restore schedule CRUD, long-press quick set/skip/cancel,
 * and undo flows. Database mutations stay inside [TransactionRunner] while system alarms
 * and widget refreshes execute post-commit.
 */
class ReminderRepository(
    private val reminderDao: ReminderDao,
    private val itemStatusLogDao: ItemStatusLogDao,
    private val transactionRunner: TransactionRunner,
    private val reminderPort: ReminderPort,
    private val widgetSyncPort: WidgetSyncPort,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
    private val liveUpdateSyncPort: LiveUpdateSyncPort = NoOpLiveUpdateSyncPort,
) {
    fun observeAllReminders(): Flow<List<ReminderEntity>> = reminderDao.observeAllReminders()

    suspend fun getAllReminders(): List<ReminderEntity> = reminderDao.getAllReminders()

    suspend fun upsertReminder(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String = ReminderEntity.KIND_REMINDER,
        targetDateEpochDay: Long? = null,
        liveUpdateEnabled: Boolean = false,
        windowEndMinuteOfDay: Int? = null,
        liveIconEmoji: String? = null,
    ): UpsertReminderResult {
        val resolvedKind = if (itemId == null) ReminderEntity.KIND_REMINDER else scheduleKind
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        val maskedDays = repeatDaysBitmask and ReminderFormatter.DAILY_MASK
        val isLiveEligibleKind = resolvedKind == ReminderEntity.KIND_REMINDER
        val sanitizedWindowEnd = if (isLiveEligibleKind) {
            windowEndMinuteOfDay?.takeIf { LiveSessionWindowMath.isValidMinuteOfDay(it) }
        } else {
            null
        }
        val sanitizedLiveUpdateEnabled = isLiveEligibleKind &&
            liveUpdateEnabled &&
            LiveSessionWindowMath.isValidWindow(clampedHour, clampedMinute, sanitizedWindowEnd)
        val sanitizedLiveIconEmoji = if (isLiveEligibleKind) {
            ChecklistTransferCodec.sanitizeLiveIconEmoji(liveIconEmoji)
        } else {
            null
        }
        val now = clock()
        val zone = zoneProvider()
        val initialResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = clampedHour,
            minute = clampedMinute,
            repeatDaysBitmask = maskedDays,
            targetDateEpochDay = if (maskedDays == 0) targetDateEpochDay else null,
            nowMillis = now,
            zone = zone,
        )
        val resolved = if (initialResolved.isExpired) {
            val todayEpochDay = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
            ReminderScheduler.resolveScheduledDateAndTrigger(
                hour = clampedHour,
                minute = clampedMinute,
                repeatDaysBitmask = maskedDays,
                targetDateEpochDay = todayEpochDay,
                nowMillis = now,
                zone = zone,
            ).copy(wasRolledOverToTomorrow = true)
        } else {
            initialResolved
        }

        val (previousReminderId, saved) = transactionRunner.runInTransaction {
            val existing = if (itemId == null) {
                reminderDao.getChecklistLevelReminder(checklistId)
            } else {
                reminderDao.getItemLevelReminder(itemId, resolvedKind)
            }
            val persisted = if (existing != null) {
                val updated = existing.copy(
                    hour = clampedHour,
                    minute = clampedMinute,
                    repeatDaysBitmask = maskedDays,
                    triggerEpochMillis = resolved.triggerEpochMillis,
                    onlyIfUnchecked = onlyIfUnchecked,
                    isEnabled = true,
                    scheduleKind = resolvedKind,
                    targetDateEpochDay = resolved.targetDateEpochDay,
                    liveUpdateEnabled = sanitizedLiveUpdateEnabled,
                    windowEndMinuteOfDay = sanitizedWindowEnd,
                    liveIconEmoji = sanitizedLiveIconEmoji,
                )
                reminderDao.updateReminder(updated)
                updated
            } else {
                val created = ReminderEntity(
                    checklistId = checklistId,
                    itemId = itemId,
                    hour = clampedHour,
                    minute = clampedMinute,
                    repeatDaysBitmask = maskedDays,
                    triggerEpochMillis = resolved.triggerEpochMillis,
                    onlyIfUnchecked = onlyIfUnchecked,
                    isEnabled = true,
                    scheduleKind = resolvedKind,
                    targetDateEpochDay = resolved.targetDateEpochDay,
                    liveUpdateEnabled = sanitizedLiveUpdateEnabled,
                    windowEndMinuteOfDay = sanitizedWindowEnd,
                    liveIconEmoji = sanitizedLiveIconEmoji,
                )
                val newId = reminderDao.insertReminder(created)
                created.copy(id = newId)
            }
            if (itemId != null) {
                val dateSuffix = resolved.targetDateEpochDay?.let { "@$it" }.orEmpty()
                recordScheduleLog(
                    itemId = itemId,
                    checklistId = checklistId,
                    newValue = "$resolvedKind:${ReminderFormatter.formatTime(clampedHour, clampedMinute)}/$maskedDays$dateSuffix",
                    occurredAt = now,
                )
            }
            existing?.id to persisted
        }

        if (previousReminderId != null) {
            reminderPort.cancelReminder(previousReminderId)
            reminderPort.cancelNotificationForReminder(previousReminderId)
        }
        reminderPort.scheduleReminder(saved)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
        return UpsertReminderResult(
            reminder = saved,
            wasRolledOverToTomorrow = resolved.wasRolledOverToTomorrow,
        )
    }

    suspend fun handleReminderLongPress(
        checklistId: Long,
        itemId: Long?,
    ): ReminderLongPressResult {
        val now = clock()
        val zone = zoneProvider()
        val quickTargetTime = Instant.ofEpochMilli(now).atZone(zone).toLocalTime().plusMinutes(15)

        val (result, cancelId, scheduleEntity) = transactionRunner.runInTransaction {
            val existing = if (itemId == null) {
                reminderDao.getChecklistLevelReminder(checklistId)
            } else {
                reminderDao.getItemLevelReminder(itemId)
            }
            if (existing == null || !existing.isEnabled) {
                val quickResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
                    hour = quickTargetTime.hour,
                    minute = quickTargetTime.minute,
                    repeatDaysBitmask = 0,
                    targetDateEpochDay = null,
                    nowMillis = now,
                    zone = zone,
                )
                val saved = if (existing != null) {
                    val updated = existing.copy(
                        hour = quickTargetTime.hour,
                        minute = quickTargetTime.minute,
                        repeatDaysBitmask = 0,
                        triggerEpochMillis = quickResolved.triggerEpochMillis,
                        onlyIfUnchecked = true,
                        isEnabled = true,
                        scheduleKind = ReminderEntity.KIND_REMINDER,
                        targetDateEpochDay = null,
                        liveUpdateEnabled = false,
                        windowEndMinuteOfDay = null,
                        liveIconEmoji = null,
                    )
                    reminderDao.updateReminder(updated)
                    updated
                } else {
                    val created = ReminderEntity(
                        checklistId = checklistId,
                        itemId = itemId,
                        hour = quickTargetTime.hour,
                        minute = quickTargetTime.minute,
                        repeatDaysBitmask = 0,
                        triggerEpochMillis = quickResolved.triggerEpochMillis,
                        onlyIfUnchecked = true,
                        isEnabled = true,
                        scheduleKind = ReminderEntity.KIND_REMINDER,
                        targetDateEpochDay = null,
                    )
                    val newId = reminderDao.insertReminder(created)
                    created.copy(id = newId)
                }
                if (itemId != null) {
                    recordScheduleLog(
                        itemId = itemId,
                        checklistId = checklistId,
                        newValue = "${ReminderEntity.KIND_REMINDER}:${ReminderFormatter.formatTime(quickTargetTime.hour, quickTargetTime.minute)}/0",
                        occurredAt = now,
                    )
                }
                return@runInTransaction Triple(
                    ReminderLongPressResult(
                        outcome = ReminderLongPressOutcome.SET_QUICK_15M,
                        reminder = saved,
                        previousReminder = existing,
                    ),
                    existing?.id,
                    saved,
                )
            }

            val maskedDays = existing.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
            val isOneTime = maskedDays == 0
            val isAlreadySkipped = !isOneTime &&
                ReminderScheduler.isPeriodicReminderSkipped(existing, nowMillis = now, zone = zone)

            if (isOneTime || isAlreadySkipped) {
                reminderDao.deleteReminderById(existing.id)
                return@runInTransaction Triple(
                    ReminderLongPressResult(
                        outcome = ReminderLongPressOutcome.CANCELLED,
                        reminder = null,
                        previousReminder = existing,
                    ),
                    existing.id,
                    null,
                )
            }

            val nextAfterSkip = ReminderScheduler.computeNextOccurrenceAfterSkip(
                hour = existing.hour,
                minute = existing.minute,
                repeatDaysBitmask = maskedDays,
                currentTriggerEpochMillis = existing.triggerEpochMillis,
                nowMillis = now,
                zone = zone,
            )
            val skipped = existing.copy(
                triggerEpochMillis = nextAfterSkip,
                isEnabled = true,
            )
            reminderDao.updateReminder(skipped)
            Triple(
                ReminderLongPressResult(
                    outcome = ReminderLongPressOutcome.SKIPPED_PERIODIC_ONCE,
                    reminder = skipped,
                    previousReminder = existing,
                ),
                existing.id,
                skipped,
            )
        }

        if (cancelId != null) {
            reminderPort.cancelReminder(cancelId)
            reminderPort.cancelNotificationForReminder(cancelId)
        }
        if (scheduleEntity != null) {
            reminderPort.scheduleReminder(scheduleEntity)
        }
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
        return result
    }

    suspend fun undoReminderLongPress(result: ReminderLongPressResult) {
        val prev = result.previousReminder
        if (prev == null) {
            result.reminder?.id?.let { deleteReminder(it) }
            return
        }
        undoQuickReminder(
            savedReminderId = result.reminder?.id ?: prev.id,
            previousReminder = prev,
        )
    }

    private suspend fun undoQuickReminder(
        savedReminderId: Long,
        previousReminder: ReminderEntity?,
    ) {
        if (previousReminder == null) {
            deleteReminder(savedReminderId)
            return
        }
        val now = clock()
        val zone = zoneProvider()
        val restored = transactionRunner.runInTransaction {
            val transitioned = resolveUnarchiveReminderTransition(
                schedule = previousReminder,
                nowMillis = now,
                zone = zone,
            )
            reminderDao.insertReminder(transitioned)
            transitioned
        }
        reminderPort.cancelReminder(savedReminderId)
        reminderPort.cancelNotificationForReminder(savedReminderId)
        if (restored.isEnabled) {
            reminderPort.scheduleReminder(restored)
        } else {
            reminderPort.cancelReminder(restored.id)
        }
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun deleteReminder(reminderId: Long) {
        transactionRunner.runInTransaction {
            reminderDao.deleteReminderById(reminderId)
        }
        reminderPort.cancelReminder(reminderId)
        reminderPort.cancelNotificationForReminder(reminderId)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
    }

    private suspend fun recordScheduleLog(
        itemId: Long,
        checklistId: Long,
        newValue: String,
        occurredAt: Long,
    ) {
        if (itemId <= 0L || checklistId <= 0L) return
        runSuspendCatching {
            itemStatusLogDao.insertLog(
                ItemStatusLogEntity(
                    itemId = itemId,
                    checklistId = checklistId,
                    actionType = ItemStatusLogEntity.ActionType.SCHEDULE_UPDATED,
                    newValue = newValue,
                    occurredAt = occurredAt,
                )
            )
        }
    }
}
