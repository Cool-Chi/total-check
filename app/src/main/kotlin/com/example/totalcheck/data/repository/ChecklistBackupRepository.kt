package com.example.totalcheck.data.repository

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.parser.AppBackupChecklistEntry
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.ChecklistTransferCodec
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import java.time.ZoneId

data class FullChecklistImportOutcome(
    val checklistId: Long,
    val checklistName: String,
    val activeItemCount: Int,
    val archivedItemCount: Int,
    val reminderCount: Int,
)

data class AppBackupDbChecklistResult(
    val checklistId: Long,
    val entry: AppBackupChecklistEntry,
)

data class AppBackupDbImportResult(
    val importedChecklists: List<AppBackupDbChecklistResult>,
    val activeItemCount: Int,
    val archivedItemCount: Int,
    val reminderCount: Int,
)

/**
 * Handles single-checklist JSON import and full-app merge/overwrite backup transactions.
 * All multi-table mutations execute inside [TransactionRunner], while system alarms and
 * widget notifications fire strictly after the transaction commits.
 */
class ChecklistBackupRepository(
    private val dao: ChecklistDao,
    private val reminderDao: ReminderDao,
    private val itemStatusLogDao: ItemStatusLogDao,
    private val transactionRunner: TransactionRunner,
    private val reminderPort: ReminderPort,
    private val widgetSyncPort: WidgetSyncPort,
    private val seedIfEmptyInTx: suspend () -> Boolean = { false },
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
    private val liveUpdateSyncPort: LiveUpdateSyncPort = NoOpLiveUpdateSyncPort,
) {
    private suspend fun insertFullChecklistInTx(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
        now: Long,
        zone: ZoneId,
        remindersToScheduleOut: MutableList<ReminderEntity>,
    ): FullChecklistImportOutcome {
        val resolvedName = payload.checklistName.trim().ifBlank { fallbackChecklistName }
        val nextSortOrder = (dao.getMaxChecklistSortOrder() ?: -1) + 1
        val newChecklistId = dao.insertChecklist(
            ChecklistEntity(
                name = resolvedName,
                sortOrder = nextSortOrder,
            )
        )

        val entities = payload.items.mapIndexed { idx, spec ->
            CheckItemEntity(
                checklistId = newChecklistId,
                label = spec.label,
                isChecked = spec.isChecked,
                sortOrder = spec.sortOrder.takeIf { it != 0 || idx == 0 } ?: idx,
                category = spec.category,
                iconKey = spec.iconKey.ifBlank { "default" },
                isArchived = spec.isArchived,
                createdAt = now,
                updatedAt = now,
                lastCheckedAt = if (spec.isChecked) now else null,
                archivedAt = if (spec.isArchived) now else null,
                tags = TagCatalog.serializeItemTags(spec.tags),
                note = spec.note,
                quantity = spec.quantity.coerceAtLeast(1),
                priority = spec.priority,
            )
        }

        val localIdToRoomId = HashMap<Int, Long>(entities.size)
        if (entities.isNotEmpty()) {
            val insertedIds = dao.insertItemsReturningIds(entities)
            val logs = ArrayList<ItemStatusLogEntity>(insertedIds.size)
            for (idx in insertedIds.indices) {
                val roomId = insertedIds[idx]
                localIdToRoomId[payload.items[idx].localId] = roomId
                logs.add(
                    ItemStatusLogEntity(
                        itemId = roomId,
                        checklistId = newChecklistId,
                        actionType = ItemStatusLogEntity.ActionType.CREATED,
                        newValue = entities[idx].label,
                        occurredAt = now,
                    )
                )
            }
            runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
        }

        var restoredReminderCount = 0
        for (remSpec in payload.reminders) {
            val mappedItemId = if (remSpec.itemLocalId == null) {
                null
            } else {
                localIdToRoomId[remSpec.itemLocalId] ?: continue
            }
            val normalizedKind = ChecklistTransferCodec.normalizeScheduleKind(remSpec.scheduleKind)
            val resolvedKind = if (mappedItemId == null && normalizedKind == ReminderEntity.KIND_AUTO_RESTORE) {
                ReminderEntity.KIND_REMINDER
            } else {
                normalizedKind
            }
            val safeHour = remSpec.hour.coerceIn(0, 23)
            val safeMinute = remSpec.minute.coerceIn(0, 59)
            val safeMask = remSpec.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
            val safeTargetDate = if (safeMask == 0) remSpec.targetDateEpochDay else null
            val isLiveEligibleKind = ChecklistTransferCodec.isLiveEligibleScheduleKind(resolvedKind)
            val isAlwaysOnLiveCandidate = resolvedKind == ReminderEntity.KIND_LIVE_UPDATE &&
                remSpec.windowEndMinuteOfDay == null
            val safeWindowEnd = if (isLiveEligibleKind && !isAlwaysOnLiveCandidate) {
                remSpec.windowEndMinuteOfDay?.takeIf { it in 0..1439 }
            } else {
                null
            }
            val safeLiveUpdateEnabled = when {
                !isLiveEligibleKind || !remSpec.liveUpdateEnabled -> false
                isAlwaysOnLiveCandidate -> true
                else -> LiveSessionWindowMath.isValidWindow(safeHour, safeMinute, safeWindowEnd)
            }
            val isAlwaysOnLive = isAlwaysOnLiveCandidate && safeLiveUpdateEnabled
            val safeLiveIconEmoji = if (isLiveEligibleKind) {
                ChecklistTransferCodec.sanitizeLiveIconEmoji(remSpec.liveIconEmoji)
            } else {
                null
            }
            var effectiveEnabled = remSpec.isEnabled
            val effectiveHour = if (isAlwaysOnLive) 0 else safeHour
            val effectiveMinute = if (isAlwaysOnLive) 0 else safeMinute
            val effectiveMask = if (isAlwaysOnLive) 0 else safeMask
            var effectiveTargetDate = if (isAlwaysOnLive) null else safeTargetDate
            val triggerAt = if (effectiveEnabled && !isAlwaysOnLive) {
                if (effectiveMask == 0 && effectiveTargetDate != null) {
                    val exactTrigger = ReminderScheduler.computeExactTargetDateTriggerMillis(
                        hour = effectiveHour,
                        minute = effectiveMinute,
                        targetDateEpochDay = effectiveTargetDate,
                        zone = zone,
                    )
                    if (exactTrigger <= now) {
                        // Past specific-date schedule in imported backup: settle as disabled and clear stale date.
                        effectiveEnabled = false
                        effectiveTargetDate = null
                        0L
                    } else {
                        exactTrigger
                    }
                } else {
                    ReminderScheduler.computeNextTriggerEpochMillis(
                        hour = effectiveHour,
                        minute = effectiveMinute,
                        repeatDaysBitmask = effectiveMask,
                        nowMillis = now,
                        zone = zone,
                    )
                }
            } else {
                0L
            }
            val entity = ReminderEntity(
                checklistId = newChecklistId,
                itemId = mappedItemId,
                hour = effectiveHour,
                minute = effectiveMinute,
                repeatDaysBitmask = effectiveMask,
                triggerEpochMillis = triggerAt,
                onlyIfUnchecked = remSpec.onlyIfUnchecked,
                isEnabled = effectiveEnabled,
                createdAt = now,
                scheduleKind = resolvedKind,
                targetDateEpochDay = effectiveTargetDate,
                liveUpdateEnabled = safeLiveUpdateEnabled,
                windowEndMinuteOfDay = safeWindowEnd,
                liveIconEmoji = safeLiveIconEmoji,
            )
            val savedId = reminderDao.insertReminder(entity)
            val saved = entity.copy(id = savedId)
            val shouldScheduleAlarm = saved.isEnabled &&
                !isAlwaysOnLive &&
                !(resolvedKind == ReminderEntity.KIND_LIVE_UPDATE && !safeLiveUpdateEnabled)
            if (shouldScheduleAlarm) {
                remindersToScheduleOut.add(saved)
            }
            restoredReminderCount += 1
        }

        val activeCount = entities.count { !it.isArchived }
        val archivedCount = entities.count { it.isArchived }
        return FullChecklistImportOutcome(
            checklistId = newChecklistId,
            checklistName = resolvedName,
            activeItemCount = activeCount,
            archivedItemCount = archivedCount,
            reminderCount = restoredReminderCount,
        )
    }

    private suspend fun importBackupEntriesInTx(
        entries: List<AppBackupChecklistEntry>,
        fallbackChecklistName: String,
        now: Long,
        zone: ZoneId,
        remindersToScheduleOut: MutableList<ReminderEntity>,
    ): AppBackupDbImportResult {
        val results = ArrayList<AppBackupDbChecklistResult>(entries.size)
        var totalActive = 0
        var totalArchived = 0
        var totalReminders = 0

        for (entry in entries) {
            val outcome = insertFullChecklistInTx(
                payload = entry.toFullChecklistTransferPayload(),
                fallbackChecklistName = fallbackChecklistName,
                now = now,
                zone = zone,
                remindersToScheduleOut = remindersToScheduleOut,
            )
            results.add(AppBackupDbChecklistResult(checklistId = outcome.checklistId, entry = entry))
            totalActive += outcome.activeItemCount
            totalArchived += outcome.archivedItemCount
            totalReminders += outcome.reminderCount
        }
        return AppBackupDbImportResult(
            importedChecklists = results,
            activeItemCount = totalActive,
            archivedItemCount = totalArchived,
            reminderCount = totalReminders,
        )
    }

    private suspend fun scheduleImportedReminders(reminders: List<ReminderEntity>) {
        for (saved in reminders) {
            runSuspendCatching { reminderPort.scheduleReminder(saved) }
        }
    }

    suspend fun importFullChecklist(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
    ): FullChecklistImportOutcome {
        val now = clock()
        val zone = zoneProvider()
        val remindersToSchedule = ArrayList<ReminderEntity>()
        val outcome = transactionRunner.runInTransaction {
            insertFullChecklistInTx(
                payload = payload,
                fallbackChecklistName = fallbackChecklistName,
                now = now,
                zone = zone,
                remindersToScheduleOut = remindersToSchedule,
            )
        }
        scheduleImportedReminders(remindersToSchedule)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
        return outcome
    }

    suspend fun importAppBackupMerge(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult {
        val now = clock()
        val zone = zoneProvider()
        val remindersToSchedule = ArrayList<ReminderEntity>()
        val result = transactionRunner.runInTransaction {
            importBackupEntriesInTx(
                entries = payload.checklists,
                fallbackChecklistName = fallbackChecklistName,
                now = now,
                zone = zone,
                remindersToScheduleOut = remindersToSchedule,
            )
        }
        scheduleImportedReminders(remindersToSchedule)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
        return result
    }

    suspend fun importAppBackupOverwrite(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult {
        val now = clock()
        val zone = zoneProvider()
        val remindersToSchedule = ArrayList<ReminderEntity>()
        val (existingReminders, result) = transactionRunner.runInTransaction {
            val oldReminders = reminderDao.getAllReminders()
            reminderDao.deleteAllReminders()
            itemStatusLogDao.deleteAllLogs()
            dao.deleteAllChecklists()

            val importResult = importBackupEntriesInTx(
                entries = payload.checklists,
                fallbackChecklistName = fallbackChecklistName,
                now = now,
                zone = zone,
                remindersToScheduleOut = remindersToSchedule,
            )

            if (dao.getChecklistCount() == 0) {
                seedIfEmptyInTx()
            }

            oldReminders to importResult
        }

        reminderPort.cancelAlarmsAndNotifications(existingReminders)
        scheduleImportedReminders(remindersToSchedule)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
        return result
    }
}
