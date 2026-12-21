package com.example.totalcheck.data.repository

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.model.TagCatalog

/**
 * Handles atomic batch tag stripping, cross-item tag renaming, and snapshot rollback
 * across checklist items with status-log recording and widget synchronization.
 */
internal class TagSyncHelper(
    private val dao: ChecklistDao,
    private val itemStatusLogDao: ItemStatusLogDao,
    private val transactionRunner: TransactionRunner,
    private val widgetSyncPort: WidgetSyncPort,
    private val clock: () -> Long,
    private val liveUpdateSyncPort: LiveUpdateSyncPort = NoOpLiveUpdateSyncPort,
) {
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
            liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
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
            liveUpdateSyncPort.notifyDataChanged()
        }
    }
}
