package com.example.totalcheck.data.repository

import android.content.Context
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.AndroidLiveUpdateSyncPort
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

data class DeletedChecklistDbSnapshot(
    val checklist: ChecklistEntity,
    val items: List<CheckItemEntity>,
    val reminders: List<ReminderEntity>,
)

/**
 * Core aggregate repository for checklists, items, in-place ordering, archive/migration,
 * and tag synchronization. Delegates backup transfer, reminder CRUD, batch tag syncing,
 * and initial seeding to focused collaborators while preserving a single compatible facade.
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
    private val liveUpdateSyncPort: LiveUpdateSyncPort = NoOpLiveUpdateSyncPort,
) {
    private val seeder = DefaultChecklistSeeder(
        dao = dao,
        seedContentProvider = seedContentProvider,
    )

    private val tagSyncHelper = TagSyncHelper(
        dao = dao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = transactionRunner,
        widgetSyncPort = widgetSyncPort,
        clock = clock,
        liveUpdateSyncPort = liveUpdateSyncPort,
    )

    private val itemStatusHelper = ItemStatusMutationHelper(
        dao = dao,
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = transactionRunner,
        widgetSyncPort = widgetSyncPort,
        clock = clock,
        liveUpdateSyncPort = liveUpdateSyncPort,
    )

    val backupRepository: ChecklistBackupRepository = backupRepository ?: ChecklistBackupRepository(
        dao = dao,
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = transactionRunner,
        reminderPort = reminderPort,
        widgetSyncPort = widgetSyncPort,
        seedIfEmptyInTx = seeder::seedInitialDataInTx,
        clock = clock,
        zoneProvider = zoneProvider,
        liveUpdateSyncPort = liveUpdateSyncPort,
    )

    val reminderRepository: ReminderRepository = reminderRepository ?: ReminderRepository(
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = transactionRunner,
        reminderPort = reminderPort,
        widgetSyncPort = widgetSyncPort,
        clock = clock,
        zoneProvider = zoneProvider,
        liveUpdateSyncPort = liveUpdateSyncPort,
    )

    constructor(
        context: Context,
        dao: ChecklistDao,
        reminderDao: ReminderDao = AppDatabase.getInstance(context).reminderDao(),
        itemStatusLogDao: ItemStatusLogDao = AppDatabase.getInstance(context).itemStatusLogDao(),
        database: AppDatabase = AppDatabase.getInstance(context),
        liveUpdateSyncPort: LiveUpdateSyncPort = AndroidLiveUpdateSyncPort(context),
    ) : this(
        dao = dao,
        reminderDao = reminderDao,
        itemStatusLogDao = itemStatusLogDao,
        transactionRunner = RoomTransactionRunner(database),
        reminderPort = AndroidReminderPort(context),
        widgetSyncPort = AndroidWidgetSyncPort(context),
        seedContentProvider = AndroidSeedContentProvider(context),
        liveUpdateSyncPort = liveUpdateSyncPort,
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
        liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
        }
        return insertedIds
    }

    suspend fun prependItemsToChecklist(
        checklistId: Long,
        items: List<ParsedItemDraft>,
    ): List<Long> {
        if (checklistId <= 0L || items.isEmpty()) return emptyList()
        val now = clock()
        val insertedIds = transactionRunner.runInTransaction {
            val validDrafts = items.mapNotNull { draft ->
                val cleanLabel = draft.label.trim()
                if (cleanLabel.isEmpty()) null else draft.copy(label = cleanLabel)
            }
            if (validDrafts.isEmpty()) return@runInTransaction emptyList()

            val baseMin = dao.getMinItemSortOrder(checklistId) ?: 1
            val entities = validDrafts.mapIndexed { index, draft ->
                CheckItemEntity(
                    checklistId = checklistId,
                    label = draft.label,
                    isChecked = draft.isChecked,
                    sortOrder = baseMin - validDrafts.size + index,
                    createdAt = now,
                    updatedAt = now,
                    lastCheckedAt = if (draft.isChecked) now else null,
                )
            }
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
            liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun renameChecklist(id: Long, newName: String) {
        dao.updateChecklistName(id = id, newName = newName)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun updateChecklist(checklist: ChecklistEntity) {
        dao.updateChecklist(checklist)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun deleteChecklist(id: Long) {
        val associated = transactionRunner.runInTransaction {
            val reminders = reminderDao.getRemindersByChecklist(id)
            dao.deleteChecklist(id)
            reminders
        }
        reminderPort.cancelAlarmsAndNotifications(associated)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun deleteChecklist(checklist: ChecklistEntity) {
        val associated = transactionRunner.runInTransaction {
            val reminders = reminderDao.getRemindersByChecklist(checklist.id)
            dao.deleteChecklist(checklist)
            reminders
        }
        reminderPort.cancelAlarmsAndNotifications(associated)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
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
            normalizedReminders.filter {
                it.isEnabled &&
                    !LiveSessionWindowMath.isAlwaysOnLiveReminder(it) &&
                    (it.itemId == null || it.itemId !in archivedItemIds)
            }
        }
        for (reminder in remindersToSchedule) {
            runSuspendCatching { reminderPort.scheduleReminder(reminder) }
        }
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
        return id
    }

    suspend fun updateItem(item: CheckItemEntity) {
        val now = clock()
        dao.updateItem(item.copy(updatedAt = now))
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun stripTagFromAllItems(
        tagToken: String,
        checklistId: Long? = null,
    ): Map<Long, String> = tagSyncHelper.stripTagFromAllItems(tagToken, checklistId)

    suspend fun renameTagAcrossItems(
        oldTagToken: String,
        newTagToken: String,
        checklistId: Long? = null,
    ): Int = tagSyncHelper.renameTagAcrossItems(oldTagToken, newTagToken, checklistId)

    suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>) =
        tagSyncHelper.restoreItemTagsSnapshot(previousTagsByItemId)

    /**
     * Restores a recently deleted item snapshot (Undo flow).
     * Intentionally omits appending a new [ItemStatusLogEntity] entry so Undo recovery
     * does not fabricate duplicate creation/status history events.
     */
    suspend fun restoreItem(item: CheckItemEntity) {
        val now = clock()
        dao.insertItem(item.copy(updatedAt = now))
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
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
                        if (!LiveSessionWindowMath.isAlwaysOnLiveReminder(transitioned)) {
                            schedulesToStart.add(transitioned)
                        }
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
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun deleteItem(item: CheckItemEntity) {
        val schedulesToCancel = transactionRunner.runInTransaction {
            val schedules = reminderDao.getItemSchedules(item.id)
            dao.deleteItem(item)
            schedules
        }
        reminderPort.cancelAlarmsAndNotifications(schedulesToCancel)
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
    }

    suspend fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        allowedTargetTagTokens: Set<String>,
    ): MigratedItemUndoSnapshot? = itemStatusHelper.migrateItem(
        item = item,
        targetChecklistId = targetChecklistId,
        updatedLabel = updatedLabel,
        allowedTargetTagTokens = allowedTargetTagTokens,
    )

    suspend fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) =
        itemStatusHelper.undoMigrateItem(snapshot)

    suspend fun setItemChecked(itemId: Long, isChecked: Boolean) =
        itemStatusHelper.setItemChecked(itemId, isChecked)

    suspend fun toggleItemChecked(itemId: Long) =
        itemStatusHelper.toggleItemChecked(itemId)

    suspend fun resetChecklistItems(checklistId: Long): List<Long> =
        itemStatusHelper.resetChecklistItems(checklistId)

    suspend fun checkAllChecklistItems(checklistId: Long) =
        itemStatusHelper.checkAllChecklistItems(checklistId)

    suspend fun applyAutoRestoreForItem(itemId: Long): Boolean =
        itemStatusHelper.applyAutoRestoreForItem(itemId)

    /**
     * Restores previously checked item states after an Undo-reset action.
     * Intentionally omits appending [ItemStatusLogEntity] rows so rolling back a reset
     * does not pollute check history with synthetic check events.
     */
    suspend fun restoreCheckedStates(itemIds: List<Long>) =
        itemStatusHelper.restoreCheckedStates(itemIds)

    suspend fun reorderChecklistItems(
        fullOrderedIds: List<Long>,
        currentItems: List<CheckItemEntity>,
    ) = itemStatusHelper.reorderChecklistItems(fullOrderedIds, currentItems)

    suspend fun syncWidgetsNow() {
        widgetSyncPort.notifyDataChangedNow()
    }

    suspend fun syncLiveUpdatesNow() {
        liveUpdateSyncPort.notifyDataChangedNow()
    }

    internal suspend fun seedInitialDataInTx(): Boolean = seeder.seedInitialDataInTx()

    suspend fun seedInitialDataIfNeeded() {
        val didSeed = transactionRunner.runInTransaction {
            seeder.seedInitialDataInTx()
        }
        if (didSeed) {
            widgetSyncPort.notifyDataChanged()
            liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateEnabled: Boolean = false,
        windowEndMinuteOfDay: Int? = null,
        liveIconEmoji: String? = null,
    ): UpsertReminderResult = reminderRepository.upsertReminder(
        checklistId = checklistId,
        itemId = itemId,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        onlyIfUnchecked = onlyIfUnchecked,
        scheduleKind = scheduleKind,
        targetDateEpochDay = targetDateEpochDay,
        liveUpdateEnabled = liveUpdateEnabled,
        windowEndMinuteOfDay = windowEndMinuteOfDay,
        liveIconEmoji = liveIconEmoji,
    )

    suspend fun handleReminderLongPress(
        checklistId: Long,
        itemId: Long?,
    ): ReminderLongPressResult = reminderRepository.handleReminderLongPress(checklistId, itemId)

    suspend fun undoReminderLongPress(result: ReminderLongPressResult) =
        reminderRepository.undoReminderLongPress(result)

    suspend fun saveLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long? = null,
        isAlwaysOn: Boolean = false,
        hour: Int = 0,
        minute: Int = 0,
        repeatDaysBitmask: Int = 0,
        targetDateEpochDay: Long? = null,
        windowEndMinuteOfDay: Int? = null,
        liveIconEmoji: String? = null,
    ): UpsertReminderResult = reminderRepository.saveLiveUpdateSchedule(
        checklistId = checklistId,
        itemId = itemId,
        isAlwaysOn = isAlwaysOn,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        targetDateEpochDay = targetDateEpochDay,
        windowEndMinuteOfDay = windowEndMinuteOfDay,
        liveIconEmoji = liveIconEmoji,
    )

    suspend fun disableLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long? = null,
    ): ReminderEntity? = reminderRepository.disableLiveUpdateSchedule(
        checklistId = checklistId,
        itemId = itemId,
    )

    suspend fun deleteReminder(reminderId: Long) = reminderRepository.deleteReminder(reminderId)

    private suspend fun recordStatusLog(
        itemId: Long,
        checklistId: Long,
        actionType: String,
        previousValue: String = "",
        newValue: String = "",
        occurredAt: Long = clock(),
    ) = itemStatusHelper.recordStatusLog(
        itemId = itemId,
        checklistId = checklistId,
        actionType = actionType,
        previousValue = previousValue,
        newValue = newValue,
        occurredAt = occurredAt,
    )
}
