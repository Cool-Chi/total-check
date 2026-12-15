package com.example.totalcheck.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.totalcheck.R
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.parser.AppBackupChecklistEntry
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.widget.WidgetSyncManager
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

data class FullChecklistImportOutcome(
    val checklistId: Long,
    val checklistName: String,
    val activeItemCount: Int,
    val archivedItemCount: Int,
    val reminderCount: Int
)

data class AppBackupDbChecklistResult(
    val checklistId: Long,
    val entry: AppBackupChecklistEntry
)

data class AppBackupDbImportResult(
    val importedChecklists: List<AppBackupDbChecklistResult>,
    val activeItemCount: Int,
    val archivedItemCount: Int,
    val reminderCount: Int
)

data class MigratedItemUndoSnapshot(
    val originalItem: CheckItemEntity,
    val targetChecklistId: Long,
    val targetChecklistName: String,
    val updatedLabel: String,
    val removedTagCount: Int
)

data class UpsertReminderResult(
    val reminder: ReminderEntity,
    val wasRolledOverToTomorrow: Boolean
)

data class QuickReminderResult(
    val saved: ReminderEntity,
    val previousReminder: ReminderEntity?
)

enum class ReminderLongPressOutcome {
    SET_QUICK_15M,
    SKIPPED_PERIODIC_ONCE,
    CANCELLED
}

data class ReminderLongPressResult(
    val outcome: ReminderLongPressOutcome,
    val reminder: ReminderEntity?,
    val previousReminder: ReminderEntity?
)

data class DeletedChecklistDbSnapshot(
    val checklist: ChecklistEntity,
    val items: List<CheckItemEntity>,
    val reminders: List<ReminderEntity>,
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

class ChecklistRepository(
    context: Context,
    private val dao: ChecklistDao,
    private val reminderDao: ReminderDao = AppDatabase.getInstance(context).reminderDao(),
    private val itemStatusLogDao: ItemStatusLogDao = AppDatabase.getInstance(context).itemStatusLogDao(),
    private val database: AppDatabase = AppDatabase.getInstance(context),
) {
    private val appContext = context.applicationContext

    fun observeAllChecklists(): Flow<List<ChecklistEntity>> = dao.observeAllChecklists()

    suspend fun getAllChecklists(): List<ChecklistEntity> = dao.getAllChecklists()

    fun observeAllItems(): Flow<List<CheckItemEntity>> = dao.observeAllItems()

    suspend fun getAllItems(): List<CheckItemEntity> = dao.getAllItems()

    fun observeItemsByChecklist(checklistId: Long): Flow<List<CheckItemEntity>> =
        dao.observeItemsByChecklist(checklistId)

    suspend fun getItemsByChecklist(checklistId: Long): List<CheckItemEntity> =
        dao.getItemsByChecklist(checklistId)

    suspend fun addChecklist(name: String): Long {
        val id = database.withTransaction {
            val nextSortOrder = (dao.getMaxChecklistSortOrder() ?: -1) + 1
            dao.insertChecklist(ChecklistEntity(name = name, sortOrder = nextSortOrder))
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return id
    }

    suspend fun createChecklistWithItems(
        name: String,
        items: List<ParsedItemDraft>
    ): Long {
        val newId = database.withTransaction {
            val nextSortOrder = (dao.getMaxChecklistSortOrder() ?: -1) + 1
            val checklist = ChecklistEntity(name = name, sortOrder = nextSortOrder)
            val entities = items.mapIndexed { index, draft ->
                CheckItemEntity(
                    checklistId = 0L,
                    label = draft.label,
                    isChecked = draft.isChecked,
                    sortOrder = index
                )
            }
            dao.createChecklistWithItems(checklist = checklist, items = entities)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return newId
    }

    suspend fun appendItemsToChecklist(
        checklistId: Long,
        items: List<ParsedItemDraft>
    ): List<Long> {
        if (checklistId <= 0L || items.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val insertedIds = database.withTransaction {
            val existingMaxOrder = dao.getItemsByChecklist(checklistId).maxOfOrNull { it.sortOrder } ?: -1
            val entities = items.mapIndexed { index, draft ->
                CheckItemEntity(
                    checklistId = checklistId,
                    label = draft.label.trim(),
                    isChecked = draft.isChecked,
                    sortOrder = existingMaxOrder + 1 + index,
                    createdAt = now,
                    updatedAt = now,
                    lastCheckedAt = if (draft.isChecked) now else null
                )
            }.filter { it.label.isNotEmpty() }
            if (entities.isEmpty()) return@withTransaction emptyList()

            val ids = dao.insertItemsReturningIds(entities)
            val logs = ids.mapIndexed { idx, itemId ->
                ItemStatusLogEntity(
                    itemId = itemId,
                    checklistId = checklistId,
                    actionType = ItemStatusLogEntity.ActionType.CREATED,
                    newValue = entities[idx].label,
                    occurredAt = now
                )
            }
            runCatching { itemStatusLogDao.insertLogs(logs) }
            ids
        }
        if (insertedIds.isNotEmpty()) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return insertedIds
    }

    suspend fun deleteItemsByIds(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        val itemSchedules = database.withTransaction {
            val schedules = reminderDao.getSchedulesForItems(itemIds)
            dao.deleteItemsByIds(itemIds)
            schedules
        }
        if (itemSchedules.isNotEmpty()) {
            ReminderScheduler.cancelReminders(appContext, itemSchedules)
            itemSchedules.forEach { NotificationHelper.cancelNotificationForReminder(appContext, it.id) }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    private suspend fun insertFullChecklistInTx(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
        now: Long,
        remindersToScheduleOut: MutableList<ReminderEntity>
    ): FullChecklistImportOutcome {
        val resolvedName = payload.checklistName.trim().ifBlank { fallbackChecklistName }
        val nextSortOrder = (dao.getMaxChecklistSortOrder() ?: -1) + 1
        val newChecklistId = dao.insertChecklist(
            ChecklistEntity(
                name = resolvedName,
                sortOrder = nextSortOrder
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
                priority = spec.priority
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
                        occurredAt = now
                    )
                )
            }
            runCatching { itemStatusLogDao.insertLogs(logs) }
        }

        var restoredReminderCount = 0
        for (remSpec in payload.reminders) {
            val mappedItemId = if (remSpec.itemLocalId == null) {
                null
            } else {
                localIdToRoomId[remSpec.itemLocalId] ?: continue
            }
            val safeHour = remSpec.hour.coerceIn(0, 23)
            val safeMinute = remSpec.minute.coerceIn(0, 59)
            val safeMask = remSpec.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
            val safeTargetDate = if (safeMask == 0) remSpec.targetDateEpochDay else null
            var effectiveEnabled = remSpec.isEnabled
            var effectiveTargetDate = safeTargetDate
            val triggerAt = if (effectiveEnabled) {
                if (safeMask == 0 && safeTargetDate != null) {
                    val exactTrigger = ReminderScheduler.computeExactTargetDateTriggerMillis(
                        hour = safeHour,
                        minute = safeMinute,
                        targetDateEpochDay = safeTargetDate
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
                        hour = safeHour,
                        minute = safeMinute,
                        repeatDaysBitmask = safeMask,
                        nowMillis = now
                    )
                }
            } else {
                0L
            }
            val entity = ReminderEntity(
                checklistId = newChecklistId,
                itemId = mappedItemId,
                hour = safeHour,
                minute = safeMinute,
                repeatDaysBitmask = safeMask,
                triggerEpochMillis = triggerAt,
                onlyIfUnchecked = remSpec.onlyIfUnchecked,
                isEnabled = effectiveEnabled,
                createdAt = now,
                scheduleKind = remSpec.scheduleKind,
                targetDateEpochDay = effectiveTargetDate
            )
            val savedId = reminderDao.insertReminder(entity)
            val saved = entity.copy(id = savedId)
            if (saved.isEnabled) {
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
            reminderCount = restoredReminderCount
        )
    }

    suspend fun importFullChecklist(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String
    ): FullChecklistImportOutcome {
        val now = System.currentTimeMillis()
        val remindersToSchedule = ArrayList<ReminderEntity>()
        val outcome = database.withTransaction {
            insertFullChecklistInTx(
                payload = payload,
                fallbackChecklistName = fallbackChecklistName,
                now = now,
                remindersToScheduleOut = remindersToSchedule
            )
        }
        for (saved in remindersToSchedule) {
            runCatching { ReminderScheduler.scheduleReminder(appContext, saved) }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return outcome
    }

    suspend fun importAppBackupMerge(
        payload: AppBackupPayload,
        fallbackChecklistName: String
    ): AppBackupDbImportResult {
        val now = System.currentTimeMillis()
        val remindersToSchedule = ArrayList<ReminderEntity>()
        val result = database.withTransaction {
            val results = ArrayList<AppBackupDbChecklistResult>(payload.checklists.size)
            var totalActive = 0
            var totalArchived = 0
            var totalReminders = 0

            for (entry in payload.checklists) {
                val outcome = insertFullChecklistInTx(
                    payload = entry.toFullChecklistTransferPayload(),
                    fallbackChecklistName = fallbackChecklistName,
                    now = now,
                    remindersToScheduleOut = remindersToSchedule
                )
                results.add(AppBackupDbChecklistResult(checklistId = outcome.checklistId, entry = entry))
                totalActive += outcome.activeItemCount
                totalArchived += outcome.archivedItemCount
                totalReminders += outcome.reminderCount
            }
            AppBackupDbImportResult(
                importedChecklists = results,
                activeItemCount = totalActive,
                archivedItemCount = totalArchived,
                reminderCount = totalReminders
            )
        }
        for (saved in remindersToSchedule) {
            runCatching { ReminderScheduler.scheduleReminder(appContext, saved) }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return result
    }

    suspend fun importAppBackupOverwrite(
        payload: AppBackupPayload,
        fallbackChecklistName: String
    ): AppBackupDbImportResult {
        val now = System.currentTimeMillis()
        val remindersToSchedule = ArrayList<ReminderEntity>()
        val (existingReminders, result) = database.withTransaction {
            val oldReminders = reminderDao.getAllReminders()
            reminderDao.deleteAllReminders()
            itemStatusLogDao.deleteAllLogs()
            dao.deleteAllChecklists()

            val results = ArrayList<AppBackupDbChecklistResult>(payload.checklists.size)
            var totalActive = 0
            var totalArchived = 0
            var totalReminders = 0

            for (entry in payload.checklists) {
                val outcome = insertFullChecklistInTx(
                    payload = entry.toFullChecklistTransferPayload(),
                    fallbackChecklistName = fallbackChecklistName,
                    now = now,
                    remindersToScheduleOut = remindersToSchedule
                )
                results.add(AppBackupDbChecklistResult(checklistId = outcome.checklistId, entry = entry))
                totalActive += outcome.activeItemCount
                totalArchived += outcome.archivedItemCount
                totalReminders += outcome.reminderCount
            }

            if (dao.getChecklistCount() == 0) {
                seedInitialDataInTx()
            }

            oldReminders to AppBackupDbImportResult(
                importedChecklists = results,
                activeItemCount = totalActive,
                archivedItemCount = totalArchived,
                reminderCount = totalReminders
            )
        }

        if (existingReminders.isNotEmpty()) {
            ReminderScheduler.cancelReminders(appContext, existingReminders)
            existingReminders.forEach { reminder ->
                NotificationHelper.cancelNotificationForReminder(appContext, reminder.id)
            }
        }
        for (saved in remindersToSchedule) {
            runCatching { ReminderScheduler.scheduleReminder(appContext, saved) }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return result
    }

    suspend fun renameChecklist(id: Long, newName: String) {
        dao.updateChecklistName(id = id, newName = newName)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun updateChecklist(checklist: ChecklistEntity) {
        dao.updateChecklist(checklist)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun deleteChecklist(id: Long) {
        val associated = database.withTransaction {
            val reminders = reminderDao.getRemindersByChecklist(id)
            dao.deleteChecklist(id)
            reminders
        }
        cancelReminderAlarmsAndNotifications(associated)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun deleteChecklist(checklist: ChecklistEntity) {
        val associated = database.withTransaction {
            val reminders = reminderDao.getRemindersByChecklist(checklist.id)
            dao.deleteChecklist(checklist)
            reminders
        }
        cancelReminderAlarmsAndNotifications(associated)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun deleteChecklistWithSnapshot(checklist: ChecklistEntity): DeletedChecklistDbSnapshot {
        val snapshot = database.withTransaction {
            val itemsSnapshot = dao.getItemsByChecklist(checklist.id)
            val remindersSnapshot = reminderDao.getRemindersByChecklist(checklist.id)
            dao.deleteChecklist(checklist.id)
            DeletedChecklistDbSnapshot(
                checklist = checklist,
                items = itemsSnapshot,
                reminders = remindersSnapshot,
            )
        }
        cancelReminderAlarmsAndNotifications(snapshot.reminders)
        WidgetSyncManager.notifyDataChanged(appContext)
        return snapshot
    }

    suspend fun restoreChecklistWithSnapshot(snapshot: DeletedChecklistDbSnapshot) {
        val now = System.currentTimeMillis()
        val archivedItemIds = snapshot.items
            .asSequence()
            .filter { it.isArchived }
            .map { it.id }
            .toSet()
        val remindersToSchedule = database.withTransaction {
            dao.insertChecklist(snapshot.checklist)
            if (snapshot.items.isNotEmpty()) {
                dao.insertItems(snapshot.items)
            }
            val normalizedReminders = snapshot.reminders.map { reminder ->
                resolveUnarchiveReminderTransition(schedule = reminder, nowMillis = now)
            }
            if (normalizedReminders.isNotEmpty()) {
                reminderDao.insertReminders(normalizedReminders)
            }
            normalizedReminders.filter { it.isEnabled && (it.itemId == null || it.itemId !in archivedItemIds) }
        }
        for (reminder in remindersToSchedule) {
            runCatching { ReminderScheduler.scheduleReminder(appContext, reminder) }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun restoreChecklistWithItems(
        checklist: ChecklistEntity,
        items: List<CheckItemEntity>
    ) {
        restoreChecklistWithSnapshot(
            DeletedChecklistDbSnapshot(
                checklist = checklist,
                items = items,
                reminders = emptyList(),
            )
        )
    }

    suspend fun reorderChecklists(
        orderedIds: List<Long>,
        currentChecklists: List<ChecklistEntity>
    ) {
        if (orderedIds.isEmpty() || currentChecklists.isEmpty()) return
        val didUpdate = database.withTransaction {
            val fresh = dao.getAllChecklists().ifEmpty { currentChecklists }
            val byId = fresh.associateBy { it.id }
            val updated = orderedIds.mapIndexedNotNull { index, id ->
                val entity = byId[id] ?: return@mapIndexedNotNull null
                if (entity.sortOrder != index) entity.copy(sortOrder = index) else null
            }
            if (updated.isNotEmpty()) {
                dao.updateChecklists(updated)
                true
            } else {
                false
            }
        }
        if (didUpdate) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
    }

    suspend fun addItem(checklistId: Long, label: String): Long {
        val now = System.currentTimeMillis()
        val id = database.withTransaction {
            val minOrder = dao.getMinItemSortOrder(checklistId) ?: 1
            val insertedId = dao.insertItem(
                CheckItemEntity(
                    checklistId = checklistId,
                    label = label,
                    isChecked = false,
                    sortOrder = minOrder - 1,
                    createdAt = now,
                    updatedAt = now
                )
            )
            recordStatusLog(
                itemId = insertedId,
                checklistId = checklistId,
                actionType = ItemStatusLogEntity.ActionType.CREATED,
                newValue = label,
                occurredAt = now
            )
            insertedId
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return id
    }

    suspend fun updateItem(item: CheckItemEntity) {
        val now = System.currentTimeMillis()
        dao.updateItem(item.copy(updatedAt = now))
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun updateItemLabel(itemId: Long, newLabel: String) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getItemById(itemId)
            dao.updateItemLabel(itemId = itemId, newLabel = newLabel, updatedAt = now)
            if (existing != null && existing.label != newLabel) {
                recordStatusLog(
                    itemId = itemId,
                    checklistId = existing.checklistId,
                    actionType = ItemStatusLogEntity.ActionType.RENAMED,
                    previousValue = existing.label,
                    newValue = newLabel,
                    occurredAt = now
                )
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun updateItemTags(itemId: Long, serializedTags: String) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getItemById(itemId)
            dao.updateItemTags(itemId = itemId, newTags = serializedTags, updatedAt = now)
            if (existing != null && existing.tags != serializedTags) {
                recordStatusLog(
                    itemId = itemId,
                    checklistId = existing.checklistId,
                    actionType = ItemStatusLogEntity.ActionType.TAGS_UPDATED,
                    previousValue = existing.tags,
                    newValue = serializedTags,
                    occurredAt = now
                )
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun stripTagFromAllItems(
        tagToken: String,
        checklistId: Long? = null
    ): Map<Long, String> {
        val cleanTarget = TagCatalog.sanitizeTagToken(tagToken)
        if (cleanTarget.isEmpty()) return emptyMap()
        val now = System.currentTimeMillis()
        val previousTagsByItemId = database.withTransaction {
            val targetItems = if (checklistId != null) {
                dao.getItemsByChecklist(checklistId)
            } else {
                dao.getAllItems()
            }
            val prevMap = LinkedHashMap<Long, String>()
            val updatedEntities = ArrayList<CheckItemEntity>()
            val logs = ArrayList<ItemStatusLogEntity>()
            for (item in targetItems) {
                val currentTags = TagCatalog.parseItemTags(item.tags)
                if (cleanTarget in currentTags) {
                    prevMap[item.id] = item.tags
                    val nextSerialized = TagCatalog.serializeItemTags(
                        currentTags.filterNot { it == cleanTarget }
                    )
                    updatedEntities.add(item.copy(tags = nextSerialized, updatedAt = now))
                    logs.add(
                        ItemStatusLogEntity(
                            itemId = item.id,
                            checklistId = item.checklistId,
                            actionType = ItemStatusLogEntity.ActionType.TAGS_UPDATED,
                            previousValue = item.tags,
                            newValue = nextSerialized,
                            occurredAt = now
                        )
                    )
                }
            }
            if (updatedEntities.isNotEmpty()) {
                dao.updateItems(updatedEntities)
                runCatching { itemStatusLogDao.insertLogs(logs) }
            }
            prevMap
        }
        if (previousTagsByItemId.isNotEmpty()) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return previousTagsByItemId
    }

    suspend fun renameTagAcrossItems(
        oldTagToken: String,
        newTagToken: String,
        checklistId: Long? = null
    ): Int {
        val cleanOld = TagCatalog.sanitizeTagToken(oldTagToken)
        val cleanNew = TagCatalog.sanitizeTagToken(newTagToken)
        if (cleanOld.isEmpty() || cleanNew.isEmpty() || cleanOld == cleanNew) return 0
        val now = System.currentTimeMillis()
        val updatedCount = database.withTransaction {
            val targetItems = if (checklistId != null) {
                dao.getItemsByChecklist(checklistId)
            } else {
                dao.getAllItems()
            }
            val updatedEntities = ArrayList<CheckItemEntity>()
            val logs = ArrayList<ItemStatusLogEntity>()
            for (item in targetItems) {
                val currentTags = TagCatalog.parseItemTags(item.tags)
                if (cleanOld in currentTags) {
                    val replacedTags = currentTags
                        .map { token -> if (token == cleanOld) cleanNew else token }
                        .distinct()
                    val nextSerialized = TagCatalog.serializeItemTags(replacedTags)
                    if (nextSerialized != item.tags) {
                        updatedEntities.add(item.copy(tags = nextSerialized, updatedAt = now))
                        logs.add(
                            ItemStatusLogEntity(
                                itemId = item.id,
                                checklistId = item.checklistId,
                                actionType = ItemStatusLogEntity.ActionType.TAGS_UPDATED,
                                previousValue = item.tags,
                                newValue = nextSerialized,
                                occurredAt = now
                            )
                        )
                    }
                }
            }
            if (updatedEntities.isNotEmpty()) {
                dao.updateItems(updatedEntities)
                runCatching { itemStatusLogDao.insertLogs(logs) }
            }
            updatedEntities.size
        }
        if (updatedCount > 0) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return updatedCount
    }

    suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>) {
        if (previousTagsByItemId.isEmpty()) return
        val now = System.currentTimeMillis()
        val didUpdate = database.withTransaction {
            val allItems = dao.getAllItems().associateBy { it.id }
            val updatedEntities = ArrayList<CheckItemEntity>()
            val logs = ArrayList<ItemStatusLogEntity>()
            for ((itemId, previousSerialized) in previousTagsByItemId) {
                val existing = allItems[itemId] ?: continue
                if (existing.tags != previousSerialized) {
                    updatedEntities.add(existing.copy(tags = previousSerialized, updatedAt = now))
                    logs.add(
                        ItemStatusLogEntity(
                            itemId = existing.id,
                            checklistId = existing.checklistId,
                            actionType = ItemStatusLogEntity.ActionType.TAGS_UPDATED,
                            previousValue = existing.tags,
                            newValue = previousSerialized,
                            occurredAt = now
                        )
                    )
                }
            }
            if (updatedEntities.isNotEmpty()) {
                dao.updateItems(updatedEntities)
                runCatching { itemStatusLogDao.insertLogs(logs) }
                true
            } else {
                false
            }
        }
        if (didUpdate) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
    }

    suspend fun restoreItem(item: CheckItemEntity) {
        val now = System.currentTimeMillis()
        dao.insertItem(item.copy(updatedAt = now))
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun archiveItem(item: CheckItemEntity) {
        val now = System.currentTimeMillis()
        val schedulesToCancel = database.withTransaction {
            val schedules = reminderDao.getItemSchedules(item.id)
            dao.updateItemArchived(
                itemId = item.id,
                isArchived = true,
                updatedAt = now,
                archivedAt = now
            )
            recordStatusLog(
                itemId = item.id,
                checklistId = item.checklistId,
                actionType = ItemStatusLogEntity.ActionType.ARCHIVED,
                previousValue = "active",
                newValue = "archived",
                occurredAt = now
            )
            schedules
        }
        cancelReminderAlarmsAndNotifications(schedulesToCancel)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun unarchiveItem(item: CheckItemEntity) {
        val now = System.currentTimeMillis()
        val (toSchedule, toCancel) = database.withTransaction {
            dao.updateItemArchived(
                itemId = item.id,
                isArchived = false,
                updatedAt = now,
                archivedAt = null
            )
            val schedulesToStart = ArrayList<ReminderEntity>()
            val schedulesToStop = ArrayList<ReminderEntity>()
            reminderDao.getItemSchedules(item.id).forEach { schedule ->
                if (schedule.isEnabled) {
                    val transitioned = resolveUnarchiveReminderTransition(
                        schedule = schedule,
                        nowMillis = now,
                    )
                    if (transitioned != schedule) {
                        reminderDao.updateReminder(transitioned)
                    }
                    if (transitioned.isEnabled) {
                        schedulesToStart.add(transitioned)
                    } else {
                        schedulesToStop.add(transitioned)
                    }
                }
            }
            recordStatusLog(
                itemId = item.id,
                checklistId = item.checklistId,
                actionType = ItemStatusLogEntity.ActionType.UNARCHIVED,
                previousValue = "archived",
                newValue = "active",
                occurredAt = now
            )
            schedulesToStart to schedulesToStop
        }
        cancelReminderAlarmsAndNotifications(toCancel)
        toSchedule.forEach { refreshed ->
            runCatching { ReminderScheduler.scheduleReminder(appContext, refreshed) }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun deleteItem(item: CheckItemEntity) {
        val schedulesToCancel = database.withTransaction {
            val schedules = reminderDao.getItemSchedules(item.id)
            dao.deleteItem(item)
            schedules
        }
        cancelReminderAlarmsAndNotifications(schedulesToCancel)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        allowedTargetTagTokens: Set<String>
    ): MigratedItemUndoSnapshot? {
        if (item.checklistId == targetChecklistId) return null
        val now = System.currentTimeMillis()
        val snapshot = database.withTransaction {
            val targetChecklist = dao.getChecklistById(targetChecklistId) ?: return@withTransaction null
            val latest = dao.getItemById(item.id) ?: item
            if (latest.checklistId == targetChecklistId) return@withTransaction null

            val effectiveLabel = updatedLabel.trim().ifEmpty { latest.label }
            val originalTags = TagCatalog.parseItemTags(latest.tags)
            val compatibleTags = originalTags.filter { it in allowedTargetTagTokens }
            val removedTagCount = (originalTags.size - compatibleTags.size).coerceAtLeast(0)
            val serializedTags = TagCatalog.serializeItemTags(compatibleTags)
            val nextSortOrder = (dao.getMaxItemSortOrder(targetChecklistId) ?: -1) + 1

            dao.updateItem(
                latest.copy(
                    checklistId = targetChecklistId,
                    label = effectiveLabel,
                    sortOrder = nextSortOrder,
                    tags = serializedTags,
                    updatedAt = now
                )
            )
            reminderDao.updateChecklistIdForItem(
                itemId = latest.id,
                checklistId = targetChecklistId
            )
            recordStatusLog(
                itemId = latest.id,
                checklistId = targetChecklistId,
                actionType = ItemStatusLogEntity.ActionType.MIGRATED,
                previousValue = latest.checklistId.toString(),
                newValue = targetChecklistId.toString(),
                occurredAt = now
            )
            MigratedItemUndoSnapshot(
                originalItem = latest,
                targetChecklistId = targetChecklistId,
                targetChecklistName = targetChecklist.name,
                updatedLabel = effectiveLabel,
                removedTagCount = removedTagCount
            )
        } ?: return null
        WidgetSyncManager.notifyDataChanged(appContext)
        return snapshot
    }

    suspend fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) {
        val original = snapshot.originalItem
        val now = System.currentTimeMillis()
        val didUndo = database.withTransaction {
            dao.getChecklistById(original.checklistId) ?: return@withTransaction false
            dao.updateItem(original.copy(updatedAt = now))
            reminderDao.updateChecklistIdForItem(
                itemId = original.id,
                checklistId = original.checklistId
            )
            recordStatusLog(
                itemId = original.id,
                checklistId = original.checklistId,
                actionType = ItemStatusLogEntity.ActionType.MIGRATED,
                previousValue = snapshot.targetChecklistId.toString(),
                newValue = original.checklistId.toString(),
                occurredAt = now
            )
            true
        }
        if (didUndo) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
    }

    suspend fun setItemChecked(itemId: Long, isChecked: Boolean) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val existing = dao.getItemById(itemId)
            dao.updateItemChecked(itemId = itemId, isChecked = isChecked, updatedAt = now)
            if (existing != null && existing.isChecked != isChecked) {
                recordStatusLog(
                    itemId = itemId,
                    checklistId = existing.checklistId,
                    actionType = if (isChecked) {
                        ItemStatusLogEntity.ActionType.CHECKED
                    } else {
                        ItemStatusLogEntity.ActionType.UNCHECKED
                    },
                    previousValue = existing.isChecked.toString(),
                    newValue = isChecked.toString(),
                    occurredAt = now
                )
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun toggleItemChecked(itemId: Long) {
        val existing = dao.getItemById(itemId) ?: return
        setItemChecked(itemId = itemId, isChecked = !existing.isChecked)
    }

    suspend fun resetChecklistItems(checklistId: Long): List<Long> {
        val now = System.currentTimeMillis()
        val checkedSnapshot = database.withTransaction {
            val snapshot = dao.getCheckedItemIds(checklistId)
            dao.resetChecklistItems(checklistId = checklistId, updatedAt = now)
            if (snapshot.isNotEmpty()) {
                val logs = snapshot.map { id ->
                    ItemStatusLogEntity(
                        itemId = id,
                        checklistId = checklistId,
                        actionType = ItemStatusLogEntity.ActionType.RESET,
                        previousValue = "true",
                        newValue = "false",
                        occurredAt = now
                    )
                }
                runCatching { itemStatusLogDao.insertLogs(logs) }
            }
            snapshot
        }
        WidgetSyncManager.notifyDataChanged(appContext)
        return checkedSnapshot
    }

    suspend fun checkAllChecklistItems(checklistId: Long) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val uncheckedIds = dao.getItemsByChecklist(checklistId)
                .filter { !it.isArchived && !it.isChecked }
                .map { it.id }
            dao.checkAllChecklistItems(checklistId = checklistId, updatedAt = now)
            if (uncheckedIds.isNotEmpty()) {
                val logs = uncheckedIds.map { id ->
                    ItemStatusLogEntity(
                        itemId = id,
                        checklistId = checklistId,
                        actionType = ItemStatusLogEntity.ActionType.CHECKED,
                        previousValue = "false",
                        newValue = "true",
                        occurredAt = now
                    )
                }
                runCatching { itemStatusLogDao.insertLogs(logs) }
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun applyAutoRestoreForItem(itemId: Long): Boolean {
        val now = System.currentTimeMillis()
        return database.withTransaction {
            val item = dao.getItemById(itemId) ?: return@withTransaction false
            if (item.isArchived || !item.isChecked) return@withTransaction false
            dao.updateItemChecked(itemId = item.id, isChecked = false, updatedAt = now)
            recordStatusLog(
                itemId = item.id,
                checklistId = item.checklistId,
                actionType = ItemStatusLogEntity.ActionType.AUTO_RESTORED,
                previousValue = "true",
                newValue = "false",
                occurredAt = now
            )
            true
        }
    }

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
    ): UpsertReminderResult {
        val resolvedKind = if (itemId == null) ReminderEntity.KIND_REMINDER else scheduleKind
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        val maskedDays = repeatDaysBitmask and ReminderFormatter.DAILY_MASK
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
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

        val (previousReminderId, saved) = database.withTransaction {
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
                )
                val newId = reminderDao.insertReminder(created)
                created.copy(id = newId)
            }
            if (itemId != null) {
                val dateSuffix = resolved.targetDateEpochDay?.let { "@$it" }.orEmpty()
                recordStatusLog(
                    itemId = itemId,
                    checklistId = checklistId,
                    actionType = ItemStatusLogEntity.ActionType.SCHEDULE_UPDATED,
                    newValue = "$resolvedKind:${ReminderFormatter.formatTime(clampedHour, clampedMinute)}/$maskedDays$dateSuffix",
                    occurredAt = now,
                )
            }
            existing?.id to persisted
        }

        if (previousReminderId != null) {
            ReminderScheduler.cancelReminder(appContext, previousReminderId)
            NotificationHelper.cancelNotificationForReminder(appContext, previousReminderId)
        }
        ReminderScheduler.scheduleReminder(appContext, saved)
        WidgetSyncManager.notifyDataChanged(appContext)
        return UpsertReminderResult(
            reminder = saved,
            wasRolledOverToTomorrow = resolved.wasRolledOverToTomorrow,
        )
    }

    suspend fun handleReminderLongPress(
        checklistId: Long,
        itemId: Long?,
    ): ReminderLongPressResult {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val quickTargetTime = LocalTime.now(zone).plusMinutes(15)

        val (result, cancelId, scheduleEntity) = database.withTransaction {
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
                    recordStatusLog(
                        itemId = itemId,
                        checklistId = checklistId,
                        actionType = ItemStatusLogEntity.ActionType.SCHEDULE_UPDATED,
                        newValue = "${ReminderEntity.KIND_REMINDER}:${ReminderFormatter.formatTime(quickTargetTime.hour, quickTargetTime.minute)}/0",
                        occurredAt = now,
                    )
                }
                return@withTransaction Triple(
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
                return@withTransaction Triple(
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
            ReminderScheduler.cancelReminder(appContext, cancelId)
            NotificationHelper.cancelNotificationForReminder(appContext, cancelId)
        }
        if (scheduleEntity != null) {
            ReminderScheduler.scheduleReminder(appContext, scheduleEntity)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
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

    suspend fun scheduleQuickReminderIn15Min(
        checklistId: Long,
        itemId: Long?,
    ): QuickReminderResult {
        val existing = if (itemId == null) {
            reminderDao.getChecklistLevelReminder(checklistId)
        } else {
            reminderDao.getItemLevelReminder(itemId)
        }
        val targetTime = LocalTime.now().plusMinutes(15)
        val upsertResult = upsertReminder(
            checklistId = checklistId,
            itemId = itemId,
            hour = targetTime.hour,
            minute = targetTime.minute,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
            targetDateEpochDay = null,
        )
        return QuickReminderResult(
            saved = upsertResult.reminder,
            previousReminder = existing,
        )
    }

    suspend fun undoQuickReminder(
        savedReminderId: Long,
        previousReminder: ReminderEntity?,
    ) {
        if (previousReminder == null) {
            deleteReminder(savedReminderId)
            return
        }
        val now = System.currentTimeMillis()
        val restored = database.withTransaction {
            val transitioned = resolveUnarchiveReminderTransition(
                schedule = previousReminder,
                nowMillis = now,
            )
            reminderDao.insertReminder(transitioned)
            transitioned
        }
        ReminderScheduler.cancelReminder(appContext, savedReminderId)
        NotificationHelper.cancelNotificationForReminder(appContext, savedReminderId)
        if (restored.isEnabled) {
            ReminderScheduler.scheduleReminder(appContext, restored)
        } else {
            ReminderScheduler.cancelReminder(appContext, restored.id)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun deleteReminder(reminderId: Long) {
        database.withTransaction {
            reminderDao.deleteReminderById(reminderId)
        }
        ReminderScheduler.cancelReminder(appContext, reminderId)
        NotificationHelper.cancelNotificationForReminder(appContext, reminderId)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun syncWidgetsNow() {
        WidgetSyncManager.notifyDataChangedNow(appContext)
    }

    private fun cancelReminderAlarmsAndNotifications(associated: List<ReminderEntity>) {
        if (associated.isNotEmpty()) {
            ReminderScheduler.cancelReminders(appContext, associated)
            associated.forEach { reminder ->
                NotificationHelper.cancelNotificationForReminder(appContext, reminder.id)
            }
        }
    }

    suspend fun restoreCheckedStates(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        dao.restoreCheckedStates(itemIds)
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    private suspend fun recordStatusLog(
        itemId: Long,
        checklistId: Long,
        actionType: String,
        previousValue: String = "",
        newValue: String = "",
        occurredAt: Long = System.currentTimeMillis()
    ) {
        if (itemId <= 0L || checklistId <= 0L) return
        runCatching {
            itemStatusLogDao.insertLog(
                ItemStatusLogEntity(
                    itemId = itemId,
                    checklistId = checklistId,
                    actionType = actionType,
                    previousValue = previousValue,
                    newValue = newValue,
                    occurredAt = occurredAt
                )
            )
        }
    }

    suspend fun reorderChecklistItems(
        fullOrderedIds: List<Long>,
        currentItems: List<CheckItemEntity>
    ) {
        if (fullOrderedIds.isEmpty() || currentItems.isEmpty()) return
        val checklistId = currentItems.first().checklistId
        val didUpdate = database.withTransaction {
            val freshItems = dao.getItemsByChecklist(checklistId).ifEmpty { currentItems }
            val byId = freshItems.associateBy { it.id }
            val updated = fullOrderedIds.mapIndexedNotNull { index, id ->
                val entity = byId[id] ?: return@mapIndexedNotNull null
                if (entity.sortOrder != index) entity.copy(sortOrder = index) else null
            }
            if (updated.isNotEmpty()) {
                dao.updateItems(updated)
                true
            } else {
                false
            }
        }
        if (didUpdate) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
    }

    private suspend fun seedInitialDataInTx(): Boolean {
        if (dao.getChecklistCount() > 0) return false

        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val res = localizedContext.resources
        val carryOnId = dao.insertChecklist(
            ChecklistEntity(name = localizedContext.getString(R.string.seed_checklist_carry_on), sortOrder = 0)
        )
        val labId = dao.insertChecklist(
            ChecklistEntity(name = localizedContext.getString(R.string.seed_checklist_lab), sortOrder = 1)
        )
        val travelId = dao.insertChecklist(
            ChecklistEntity(name = localizedContext.getString(R.string.seed_checklist_travel), sortOrder = 2)
        )

        val carryOnItems = res.getStringArray(R.array.seed_items_carry_on).mapIndexed { idx, label ->
            CheckItemEntity(checklistId = carryOnId, label = label, isChecked = idx >= 4, sortOrder = idx)
        }
        val labItems = res.getStringArray(R.array.seed_items_lab).mapIndexed { idx, label ->
            CheckItemEntity(checklistId = labId, label = label, isChecked = idx >= 4, sortOrder = idx)
        }
        val travelItems = res.getStringArray(R.array.seed_items_travel).mapIndexed { idx, label ->
            CheckItemEntity(checklistId = travelId, label = label, isChecked = idx >= 4, sortOrder = idx)
        }

        dao.insertItems(carryOnItems + labItems + travelItems)
        return true
    }

    suspend fun seedInitialDataIfNeeded() {
        val didSeed = database.withTransaction {
            seedInitialDataInTx()
        }
        if (didSeed) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
    }
}
