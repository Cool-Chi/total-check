package com.example.totalcheck.data.repository

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.model.TagCatalog

data class MigratedItemUndoSnapshot(
    val originalItem: CheckItemEntity,
    val targetChecklistId: Long,
    val targetChecklistName: String,
    val updatedLabel: String,
    val removedTagCount: Int,
)

/**
 * Collaborator for check-state mutations, reset/check-all, auto-restore,
 * in-place reordering, item migration, and append-only [ItemStatusLogEntity] recording.
 */
internal class ItemStatusMutationHelper(
    private val dao: ChecklistDao,
    private val reminderDao: ReminderDao,
    private val itemStatusLogDao: ItemStatusLogDao,
    private val transactionRunner: TransactionRunner,
    private val widgetSyncPort: WidgetSyncPort,
    private val clock: () -> Long,
    private val liveUpdateSyncPort: LiveUpdateSyncPort = NoOpLiveUpdateSyncPort,
) {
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
        liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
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
        liveUpdateSyncPort.notifyDataChanged()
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

    suspend fun restoreCheckedStates(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        dao.restoreCheckedStates(itemIds = itemIds, updatedAt = clock())
        widgetSyncPort.notifyDataChanged()
        liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
        }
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
        liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
        }
    }

    suspend fun recordStatusLog(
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
