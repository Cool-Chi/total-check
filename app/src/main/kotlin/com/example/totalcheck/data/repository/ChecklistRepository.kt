package com.example.totalcheck.data.repository

import android.content.Context
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

data class MigratedItemUndoSnapshot(
    val originalItem: CheckItemEntity,
    val targetChecklistId: Long,
    val targetChecklistName: String,
    val updatedLabel: String,
    val removedTagCount: Int,
)

data class DeletedChecklistDbSnapshot(
    val checklist: ChecklistEntity,
    val items: List<CheckItemEntity>,
    val reminders: List<ReminderEntity>,
)

/**
 * Core aggregate repository for checklists, items, in-place ordering, archive/migration,
 * and tag synchronization. Delegates backup transfer and reminder CRUD to focused
 * sub-repositories ([backupRepository] and [reminderRepository]) while preserving a
 * single compatible facade for callers.
 */
class ChecklistRepository(
    private val dao: ChecklistDao,
    private val reminderDao: ReminderDao,
    private val itemStatusLogDao: ItemStatusLogDao,
    private val transactionRunner: TransactionRunner,
    private val reminderPort: ReminderPort,
    private val widgetSyncPort: WidgetSyncPort,
    private val seedContentProvider: SeedContentProvider = EmptySeedContentProvider,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
    backupRepository: ChecklistBackupRepository? = null,
    reminderRepository: ReminderRepository? = null,
) {
    val backupRepository: ChecklistBackupRepository = backupRepository ?: ChecklistBackupRepository(
        dao = dao,
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = transactionRunner,
        reminderPort = reminderPort,
        widgetSyncPort = widgetSyncPort,
        seedIfEmptyInTx = ::seedInitialDataInTx,
        clock = clock,
        zoneProvider = zoneProvider,
    )

    val reminderRepository: ReminderRepository = reminderRepository ?: ReminderRepository(
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = transactionRunner,
        reminderPort = reminderPort,
        widgetSyncPort = widgetSyncPort,
        clock = clock,
        zoneProvider = zoneProvider,
    )

    constructor(
        context: Context,
        dao: ChecklistDao,
        reminderDao: ReminderDao = AppDatabase.getInstance(context).reminderDao(),
        itemStatusLogDao: ItemStatusLogDao = AppDatabase.getInstance(context).itemStatusLogDao(),
        database: AppDatabase = AppDatabase.getInstance(context),
    ) : this(
        dao = dao,
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = RoomTransactionRunner(database),
        reminderPort = AndroidReminderPort(context),
        widgetSyncPort = AndroidWidgetSyncPort(context),
        seedContentProvider = AndroidSeedContentProvider(context),
    )

    fun observeAllChecklists(): Flow<List<ChecklistEntity>> = dao.observeAllChecklists()

    suspend fun getAllChecklists(): List<ChecklistEntity> = dao.getAllChecklists()

    fun observeAllItems(): Flow<List<CheckItemEntity>> = dao.observeAllItems()

    suspend fun getAllItems(): List<CheckItemEntity> = dao.getAllItems()

    fun observeItemsByChecklist(checklistId: Long): Flow<List<CheckItemEntity>> =
        dao.observeItemsByChecklist(checklistId)

    suspend fun getItemsByChecklist(checklistId: Long): List<CheckItemEntity> =
        dao.getItemsByChecklist(checklistId)

    suspend fun addChecklist(name: String): Long {
        val id = transactionRunner.runInTransaction {
            val nextSortOrder = (dao.getMaxChecklistSortOrder() ?: -1) + 1
            dao.insertChecklist(ChecklistEntity(name = name, sortOrder = nextSortOrder))
        }
        widgetSyncPort.notifyDataChanged()
        return id
    }

    suspend fun createChecklistWithItems(
        name: String,
        items: List<ParsedItemDraft>,
    ): Long {
        val newId = transactionRunner.runInTransaction {
            val nextSortOrder = (dao.getMaxChecklistSortOrder() ?: -1) + 1
            val checklist = ChecklistEntity(name = name, sortOrder = nextSortOrder)
            val entities = items.mapIndexed { index, draft ->
                CheckItemEntity(
                    checklistId = 0L,
                    label = draft.label,
                    isChecked = draft.isChecked,
                    sortOrder = index,
                )
            }
            dao.createChecklistWithItems(checklist = checklist, items = entities)
        }
        widgetSyncPort.notifyDataChanged()
        return newId
    }

    suspend fun appendItemsToChecklist(
        checklistId: Long,
        items: List<ParsedItemDraft>,
    ): List<Long> {
        if (checklistId <= 0L || items.isEmpty()) return emptyList()
        val now = clock()
        val insertedIds = transactionRunner.runInTransaction {
            val existingMaxOrder = dao.getItemsByChecklist(checklistId).maxOfOrNull { it.sortOrder } ?: -1
            val entities = items.mapIndexed { index, draft ->
                CheckItemEntity(
                    checklistId = checklistId,
                    label = draft.label.trim(),
                    isChecked = draft.isChecked,
                    sortOrder = existingMaxOrder + 1 + index,
                    createdAt = now,
                    updatedAt = now,
                    lastCheckedAt = if (draft.isChecked) now else null,
                )
            }.filter { it.label.isNotEmpty() }
            if (entities.isEmpty()) return@runInTransaction emptyList()

            val ids = dao.insertItemsReturningIds(entities)
            val logs = ids.mapIndexed { idx, itemId ->
                ItemStatusLogEntity(
                    itemId = itemId,
                    checklistId = checklistId,
                    actionType = ItemStatusLogEntity.ActionType.CREATED,
                    newValue = entities[idx].label,
                    occurredAt = now,
                )
            }
            runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
            ids
        }
        if (insertedIds.isNotEmpty()) {
            widgetSyncPort.notifyDataChanged()
        }
        return insertedIds
    }

    suspend fun deleteItemsByIds(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        val itemSchedules = transactionRunner.runInTransaction {
            val schedules = reminderDao.getSchedulesForItems(itemIds)
            dao.deleteItemsByIds(itemIds)
            schedules
        }
        reminderPort.cancelAlarmsAndNotifications(itemSchedules)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun renameChecklist(id: Long, newName: String) {
        dao.updateChecklistName(id = id, newName = newName)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun updateChecklist(checklist: ChecklistEntity) {
        dao.updateChecklist(checklist)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun deleteChecklist(id: Long) {
        val associated = transactionRunner.runInTransaction {
            val reminders = reminderDao.getRemindersByChecklist(id)
            dao.deleteChecklist(id)
            reminders
        }
        reminderPort.cancelAlarmsAndNotifications(associated)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun deleteChecklist(checklist: ChecklistEntity) {
        val associated = transactionRunner.runInTransaction {
            val reminders = reminderDao.getRemindersByChecklist(checklist.id)
            dao.deleteChecklist(checklist)
            reminders
        }
        reminderPort.cancelAlarmsAndNotifications(associated)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun deleteChecklistWithSnapshot(checklist: ChecklistEntity): DeletedChecklistDbSnapshot {
        val snapshot = transactionRunner.runInTransaction {
            val itemsSnapshot = dao.getItemsByChecklist(checklist.id)
            val remindersSnapshot = reminderDao.getRemindersByChecklist(checklist.id)
            dao.deleteChecklist(checklist.id)
            DeletedChecklistDbSnapshot(
                checklist = checklist,
                items = itemsSnapshot,
                reminders = remindersSnapshot,
            )
        }
        reminderPort.cancelAlarmsAndNotifications(snapshot.reminders)
        widgetSyncPort.notifyDataChanged()
        return snapshot
    }

    suspend fun restoreChecklistWithSnapshot(snapshot: DeletedChecklistDbSnapshot) {
        val now = clock()
        val zone = zoneProvider()
        val archivedItemIds = snapshot.items
            .asSequence()
            .filter { it.isArchived }
            .map { it.id }
            .toSet()
        val remindersToSchedule = transactionRunner.runInTransaction {
            dao.insertChecklist(snapshot.checklist)
            if (snapshot.items.isNotEmpty()) {
                dao.insertItems(snapshot.items)
            }
            val normalizedReminders = snapshot.reminders.map { reminder ->
                resolveUnarchiveReminderTransition(schedule = reminder, nowMillis = now, zone = zone)
            }
            if (normalizedReminders.isNotEmpty()) {
                reminderDao.insertReminders(normalizedReminders)
            }
            normalizedReminders.filter { it.isEnabled && (it.itemId == null || it.itemId !in archivedItemIds) }
        }
        for (reminder in remindersToSchedule) {
            runSuspendCatching { reminderPort.scheduleReminder(reminder) }
        }
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun restoreChecklistWithItems(
        checklist: ChecklistEntity,
        items: List<CheckItemEntity>,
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
        currentChecklists: List<ChecklistEntity>,
    ) {
        if (orderedIds.isEmpty() || currentChecklists.isEmpty()) return
        val didUpdate = transactionRunner.runInTransaction {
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
            widgetSyncPort.notifyDataChanged()
        }
    }

    suspend fun addItem(checklistId: Long, label: String): Long {
        val now = clock()
        val id = transactionRunner.runInTransaction {
            val minOrder = dao.getMinItemSortOrder(checklistId) ?: 1
            val insertedId = dao.insertItem(
                CheckItemEntity(
                    checklistId = checklistId,
                    label = label,
                    isChecked = false,
                    sortOrder = minOrder - 1,
                    createdAt = now,
                    updatedAt = now,
                )
            )
            recordStatusLog(
                itemId = insertedId,
                checklistId = checklistId,
                actionType = ItemStatusLogEntity.ActionType.CREATED,
                newValue = label,
                occurredAt = now,
            )
            insertedId
        }
        widgetSyncPort.notifyDataChanged()
        return id
    }

    suspend fun updateItem(item: CheckItemEntity) {
        val now = clock()
        dao.updateItem(item.copy(updatedAt = now))
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun updateItemLabel(itemId: Long, newLabel: String) {
        val now = clock()
        transactionRunner.runInTransaction {
            val existing = dao.getItemById(itemId)
            dao.updateItemLabel(itemId = itemId, newLabel = newLabel, updatedAt = now)
            if (existing != null && existing.label != newLabel) {
                recordStatusLog(
                    itemId = itemId,
                    checklistId = existing.checklistId,
                    actionType = ItemStatusLogEntity.ActionType.RENAMED,
                    previousValue = existing.label,
                    newValue = newLabel,
                    occurredAt = now,
                )
            }
        }
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun updateItemTags(itemId: Long, serializedTags: String) {
        val now = clock()
        transactionRunner.runInTransaction {
            val existing = dao.getItemById(itemId)
            dao.updateItemTags(itemId = itemId, newTags = serializedTags, updatedAt = now)
            if (existing != null && existing.tags != serializedTags) {
                recordStatusLog(
                    itemId = itemId,
                    checklistId = existing.checklistId,
                    actionType = ItemStatusLogEntity.ActionType.TAGS_UPDATED,
                    previousValue = existing.tags,
                    newValue = serializedTags,
                    occurredAt = now,
                )
            }
        }
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun stripTagFromAllItems(
        tagToken: String,
        checklistId: Long? = null,
    ): Map<Long, String> {
        val cleanTarget = TagCatalog.sanitizeTagToken(tagToken)
        if (cleanTarget.isEmpty()) return emptyMap()
        val now = clock()
        val previousTagsByItemId = transactionRunner.runInTransaction {
            val targetItems = if (checklistId != null) dao.getItemsByChecklist(checklistId) else dao.getAllItems()
            val prevMap = LinkedHashMap<Long, String>()
            val updatedEntities = ArrayList<CheckItemEntity>()
            val logs = ArrayList<ItemStatusLogEntity>()
            for (item in targetItems) {
                val currentTags = TagCatalog.parseItemTags(item.tags)
                if (cleanTarget in currentTags) {
                    prevMap[item.id] = item.tags
                    val nextSerialized = TagCatalog.serializeItemTags(currentTags.filterNot { it == cleanTarget })
                    updatedEntities.add(item.copy(tags = nextSerialized, updatedAt = now))
                    logs.add(
                        ItemStatusLogEntity(
                            itemId = item.id,
                            checklistId = item.checklistId,
                            actionType = ItemStatusLogEntity.ActionType.TAGS_UPDATED,
                            previousValue = item.tags,
                            newValue = nextSerialized,
                            occurredAt = now,
                        )
                    )
                }
            }
            if (updatedEntities.isNotEmpty()) {
                dao.updateItems(updatedEntities)
                runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
            }
            prevMap
        }
        if (previousTagsByItemId.isNotEmpty()) {
            widgetSyncPort.notifyDataChanged()
        }
        return previousTagsByItemId
    }

    suspend fun renameTagAcrossItems(
        oldTagToken: String,
        newTagToken: String,
        checklistId: Long? = null,
    ): Int {
        val cleanOld = TagCatalog.sanitizeTagToken(oldTagToken)
        val cleanNew = TagCatalog.sanitizeTagToken(newTagToken)
        if (cleanOld.isEmpty() || cleanNew.isEmpty() || cleanOld == cleanNew) return 0
        val now = clock()
        val updatedCount = transactionRunner.runInTransaction {
            val targetItems = if (checklistId != null) dao.getItemsByChecklist(checklistId) else dao.getAllItems()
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
                                occurredAt = now,
                            )
                        )
                    }
                }
            }
            if (updatedEntities.isNotEmpty()) {
                dao.updateItems(updatedEntities)
                runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
            }
            updatedEntities.size
        }
        if (updatedCount > 0) {
            widgetSyncPort.notifyDataChanged()
        }
        return updatedCount
    }

    suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>) {
        if (previousTagsByItemId.isEmpty()) return
        val now = clock()
        val didUpdate = transactionRunner.runInTransaction {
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
                            occurredAt = now,
                        )
                    )
                }
            }
            if (updatedEntities.isNotEmpty()) {
                dao.updateItems(updatedEntities)
                runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
                true
            } else {
                false
            }
        }
        if (didUpdate) {
            widgetSyncPort.notifyDataChanged()
        }
    }

    /**
     * Restores a recently deleted item snapshot (Undo flow).
     * Intentionally omits appending a new [ItemStatusLogEntity] entry so Undo recovery
     * does not fabricate duplicate creation/status history events.
     */
    suspend fun restoreItem(item: CheckItemEntity) {
        val now = clock()
        dao.insertItem(item.copy(updatedAt = now))
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun archiveItem(item: CheckItemEntity) {
        val now = clock()
        val schedulesToCancel = transactionRunner.runInTransaction {
            val schedules = reminderDao.getItemSchedules(item.id)
            dao.updateItemArchived(itemId = item.id, isArchived = true, updatedAt = now, archivedAt = now)
            recordStatusLog(
                itemId = item.id,
                checklistId = item.checklistId,
                actionType = ItemStatusLogEntity.ActionType.ARCHIVED,
                previousValue = "active",
                newValue = "archived",
                occurredAt = now,
            )
            schedules
        }
        reminderPort.cancelAlarmsAndNotifications(schedulesToCancel)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun unarchiveItem(item: CheckItemEntity) {
        val now = clock()
        val zone = zoneProvider()
        val (toSchedule, toCancel) = transactionRunner.runInTransaction {
            dao.updateItemArchived(itemId = item.id, isArchived = false, updatedAt = now, archivedAt = null)
            val schedulesToStart = ArrayList<ReminderEntity>()
            val schedulesToStop = ArrayList<ReminderEntity>()
            reminderDao.getItemSchedules(item.id).forEach { schedule ->
                if (schedule.isEnabled) {
                    val transitioned = resolveUnarchiveReminderTransition(
                        schedule = schedule,
                        nowMillis = now,
                        zone = zone,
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
                occurredAt = now,
            )
            schedulesToStart to schedulesToStop
        }
        reminderPort.cancelAlarmsAndNotifications(toCancel)
        toSchedule.forEach { refreshed ->
            runSuspendCatching { reminderPort.scheduleReminder(refreshed) }
        }
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun deleteItem(item: CheckItemEntity) {
        val schedulesToCancel = transactionRunner.runInTransaction {
            val schedules = reminderDao.getItemSchedules(item.id)
            dao.deleteItem(item)
            schedules
        }
        reminderPort.cancelAlarmsAndNotifications(schedulesToCancel)
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        allowedTargetTagTokens: Set<String>,
    ): MigratedItemUndoSnapshot? {
        if (item.checklistId == targetChecklistId) return null
        val now = clock()
        val snapshot = transactionRunner.runInTransaction {
            val targetChecklist = dao.getChecklistById(targetChecklistId) ?: return@runInTransaction null
            val latest = dao.getItemById(item.id) ?: item
            if (latest.checklistId == targetChecklistId) return@runInTransaction null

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
                    updatedAt = now,
                )
            )
            reminderDao.updateChecklistIdForItem(itemId = latest.id, checklistId = targetChecklistId)
            recordStatusLog(
                itemId = latest.id,
                checklistId = targetChecklistId,
                actionType = ItemStatusLogEntity.ActionType.MIGRATED,
                previousValue = latest.checklistId.toString(),
                newValue = targetChecklistId.toString(),
                occurredAt = now,
            )
            MigratedItemUndoSnapshot(
                originalItem = latest,
                targetChecklistId = targetChecklistId,
                targetChecklistName = targetChecklist.name,
                updatedLabel = effectiveLabel,
                removedTagCount = removedTagCount,
            )
        } ?: return null
        widgetSyncPort.notifyDataChanged()
        return snapshot
    }

    suspend fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) {
        val original = snapshot.originalItem
        val now = clock()
        val didUndo = transactionRunner.runInTransaction {
            dao.getChecklistById(original.checklistId) ?: return@runInTransaction false
            dao.updateItem(original.copy(updatedAt = now))
            reminderDao.updateChecklistIdForItem(itemId = original.id, checklistId = original.checklistId)
            recordStatusLog(
                itemId = original.id,
                checklistId = original.checklistId,
                actionType = ItemStatusLogEntity.ActionType.MIGRATED,
                previousValue = snapshot.targetChecklistId.toString(),
                newValue = original.checklistId.toString(),
                occurredAt = now,
            )
            true
        }
        if (didUndo) {
            widgetSyncPort.notifyDataChanged()
        }
    }

    suspend fun setItemChecked(itemId: Long, isChecked: Boolean) {
        val now = clock()
        transactionRunner.runInTransaction {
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
                    occurredAt = now,
                )
            }
        }
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun toggleItemChecked(itemId: Long) {
        val now = clock()
        val didToggle = transactionRunner.runInTransaction {
            val existing = dao.getItemById(itemId) ?: return@runInTransaction false
            val nextChecked = !existing.isChecked
            dao.updateItemChecked(itemId = itemId, isChecked = nextChecked, updatedAt = now)
            recordStatusLog(
                itemId = itemId,
                checklistId = existing.checklistId,
                actionType = if (nextChecked) {
                    ItemStatusLogEntity.ActionType.CHECKED
                } else {
                    ItemStatusLogEntity.ActionType.UNCHECKED
                },
                previousValue = existing.isChecked.toString(),
                newValue = nextChecked.toString(),
                occurredAt = now,
            )
            true
        }
        if (didToggle) {
            widgetSyncPort.notifyDataChanged()
        }
    }

    suspend fun resetChecklistItems(checklistId: Long): List<Long> {
        val now = clock()
        val checkedSnapshot = transactionRunner.runInTransaction {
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
                        occurredAt = now,
                    )
                }
                runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
            }
            snapshot
        }
        widgetSyncPort.notifyDataChanged()
        return checkedSnapshot
    }

    suspend fun checkAllChecklistItems(checklistId: Long) {
        val now = clock()
        transactionRunner.runInTransaction {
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
                        occurredAt = now,
                    )
                }
                runSuspendCatching { itemStatusLogDao.insertLogs(logs) }
            }
        }
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun applyAutoRestoreForItem(itemId: Long): Boolean {
        val now = clock()
        return transactionRunner.runInTransaction {
            val item = dao.getItemById(itemId) ?: return@runInTransaction false
            if (item.isArchived || !item.isChecked) return@runInTransaction false
            dao.updateItemChecked(itemId = item.id, isChecked = false, updatedAt = now)
            recordStatusLog(
                itemId = item.id,
                checklistId = item.checklistId,
                actionType = ItemStatusLogEntity.ActionType.AUTO_RESTORED,
                previousValue = "true",
                newValue = "false",
                occurredAt = now,
            )
            true
        }
    }

    /**
     * Restores previously checked item states after an Undo-reset action.
     * Intentionally omits appending [ItemStatusLogEntity] rows so rolling back a reset
     * does not pollute check history with synthetic check events.
     */
    suspend fun restoreCheckedStates(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        dao.restoreCheckedStates(itemIds = itemIds, updatedAt = clock())
        widgetSyncPort.notifyDataChanged()
    }

    suspend fun reorderChecklistItems(
        fullOrderedIds: List<Long>,
        currentItems: List<CheckItemEntity>,
    ) {
        if (fullOrderedIds.isEmpty() || currentItems.isEmpty()) return
        val checklistId = currentItems.first().checklistId
        val didUpdate = transactionRunner.runInTransaction {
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
            widgetSyncPort.notifyDataChanged()
        }
    }

    suspend fun syncWidgetsNow() {
        widgetSyncPort.notifyDataChangedNow()
    }

    internal suspend fun seedInitialDataInTx(): Boolean {
        if (dao.getChecklistCount() > 0) return false
        val seedLists = seedContentProvider.loadSeedChecklists()
        if (seedLists.isEmpty()) return false

        val allItems = ArrayList<CheckItemEntity>()
        seedLists.forEachIndexed { listIndex, seed ->
            val checklistId = dao.insertChecklist(
                ChecklistEntity(name = seed.name, sortOrder = listIndex)
            )
            seed.itemLabels.forEachIndexed { idx, label ->
                allItems.add(
                    CheckItemEntity(
                        checklistId = checklistId,
                        label = label,
                        isChecked = idx >= 4,
                        sortOrder = idx,
                    )
                )
            }
        }
        if (allItems.isNotEmpty()) {
            dao.insertItems(allItems)
        }
        return true
    }

    suspend fun seedInitialDataIfNeeded() {
        val didSeed = transactionRunner.runInTransaction {
            seedInitialDataInTx()
        }
        if (didSeed) {
            widgetSyncPort.notifyDataChanged()
        }
    }

    // ---- Backup delegation facade ----

    suspend fun importFullChecklist(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
    ): FullChecklistImportOutcome = backupRepository.importFullChecklist(payload, fallbackChecklistName)

    suspend fun importAppBackupMerge(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult = backupRepository.importAppBackupMerge(payload, fallbackChecklistName)

    suspend fun importAppBackupOverwrite(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult = backupRepository.importAppBackupOverwrite(payload, fallbackChecklistName)

    // ---- Reminder delegation facade ----

    fun observeAllReminders(): Flow<List<ReminderEntity>> = reminderRepository.observeAllReminders()

    suspend fun getAllReminders(): List<ReminderEntity> = reminderRepository.getAllReminders()

    suspend fun upsertReminder(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String = ReminderEntity.KIND_REMINDER,
        targetDateEpochDay: Long? = null,
    ): UpsertReminderResult = reminderRepository.upsertReminder(
        checklistId = checklistId,
        itemId = itemId,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        onlyIfUnchecked = onlyIfUnchecked,
        scheduleKind = scheduleKind,
        targetDateEpochDay = targetDateEpochDay,
    )

    suspend fun handleReminderLongPress(
        checklistId: Long,
        itemId: Long?,
    ): ReminderLongPressResult = reminderRepository.handleReminderLongPress(checklistId, itemId)

    suspend fun undoReminderLongPress(result: ReminderLongPressResult) =
        reminderRepository.undoReminderLongPress(result)

    suspend fun deleteReminder(reminderId: Long) = reminderRepository.deleteReminder(reminderId)

    private suspend fun recordStatusLog(
        itemId: Long,
        checklistId: Long,
        actionType: String,
        previousValue: String = "",
        newValue: String = "",
        occurredAt: Long = clock(),
    ) {
        if (itemId <= 0L || checklistId <= 0L) return
        runSuspendCatching {
            itemStatusLogDao.insertLog(
                ItemStatusLogEntity(
                    itemId = itemId,
                    checklistId = checklistId,
                    actionType = actionType,
                    previousValue = previousValue,
                    newValue = newValue,
                    occurredAt = occurredAt,
                )
            )
        }
    }
}
