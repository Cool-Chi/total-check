package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.repository.AppBackupDbImportResult
import com.example.totalcheck.data.repository.DeletedChecklistDbSnapshot
import com.example.totalcheck.data.repository.FullChecklistImportOutcome
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import com.example.totalcheck.data.repository.ReminderLongPressOutcome
import com.example.totalcheck.data.repository.ReminderLongPressResult
import com.example.totalcheck.data.repository.UpsertReminderResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests verifying [OptimisticOverlayStore] FIFO serialization, failure rollback,
 * newer-mutation preservation (no clobbering by older failure), and automatic overlay pruning.
 */
class OptimisticOverlayStoreTest {

    private class FakeMainRepositoryPort(
        initialChecklists: List<ChecklistEntity> = emptyList(),
        initialItems: List<CheckItemEntity> = emptyList(),
    ) : MainRepositoryPort {
        val checklistsFlow = MutableStateFlow(initialChecklists)
        val itemsFlow = MutableStateFlow(initialItems)
        val remindersFlow = MutableStateFlow<List<ReminderEntity>>(emptyList())

        var onSetItemChecked: (suspend (Long, Boolean) -> Unit)? = null
        var onUpdateItemLabel: (suspend (Long, String) -> Unit)? = null
        var onReorderItems: (suspend (List<Long>) -> Unit)? = null
        val recordedCalls = ArrayList<String>()

        override fun observeAllChecklists(): Flow<List<ChecklistEntity>> = checklistsFlow
        override suspend fun getAllChecklists(): List<ChecklistEntity> = checklistsFlow.value
        override fun observeAllItems(): Flow<List<CheckItemEntity>> = itemsFlow
        override suspend fun getAllItems(): List<CheckItemEntity> = itemsFlow.value
        override suspend fun getItemsByChecklist(checklistId: Long): List<CheckItemEntity> =
            itemsFlow.value.filter { it.checklistId == checklistId }
        override fun observeAllReminders(): Flow<List<ReminderEntity>> = remindersFlow
        override suspend fun getAllReminders(): List<ReminderEntity> = remindersFlow.value

        override suspend fun setItemChecked(itemId: Long, isChecked: Boolean) {
            recordedCalls.add("checked:$itemId:$isChecked")
            onSetItemChecked?.invoke(itemId, isChecked)
                ?: run {
                    itemsFlow.value = itemsFlow.value.map {
                        if (it.id == itemId) it.copy(isChecked = isChecked) else it
                    }
                }
        }

        override suspend fun updateItemLabel(itemId: Long, newLabel: String) {
            recordedCalls.add("label:$itemId:$newLabel")
            onUpdateItemLabel?.invoke(itemId, newLabel)
                ?: run {
                    itemsFlow.value = itemsFlow.value.map {
                        if (it.id == itemId) it.copy(label = newLabel) else it
                    }
                }
        }

        override suspend fun reorderChecklistItems(
            fullOrderedIds: List<Long>,
            currentItems: List<CheckItemEntity>,
        ) {
            recordedCalls.add("reorder:${fullOrderedIds.joinToString(",")}")
            onReorderItems?.invoke(fullOrderedIds)
                ?: run {
                    val orderById = fullOrderedIds.withIndex().associate { it.value to it.index }
                    itemsFlow.value = itemsFlow.value
                        .map { item -> orderById[item.id]?.let { item.copy(sortOrder = it) } ?: item }
                        .sortedBy { it.sortOrder }
                }
        }

        override suspend fun seedInitialDataIfNeeded() {}
        override suspend fun addChecklist(name: String): Long = 0L
        override suspend fun createChecklistWithItems(name: String, items: List<ParsedItemDraft>): Long = 0L
        override suspend fun appendItemsToChecklist(checklistId: Long, items: List<ParsedItemDraft>): List<Long> = emptyList()
        override suspend fun deleteItemsByIds(itemIds: List<Long>) {}
        override suspend fun renameChecklist(id: Long, newName: String) {}
        override suspend fun deleteChecklistWithSnapshot(checklist: ChecklistEntity): DeletedChecklistDbSnapshot =
            DeletedChecklistDbSnapshot(checklist, emptyList(), emptyList())
        override suspend fun restoreChecklistWithSnapshot(snapshot: DeletedChecklistDbSnapshot) {}
        override suspend fun reorderChecklists(orderedIds: List<Long>, currentChecklists: List<ChecklistEntity>) {}
        override suspend fun addItem(checklistId: Long, label: String): Long = 0L
        override suspend fun updateItemTags(itemId: Long, serializedTags: String) {}
        override suspend fun stripTagFromAllItems(tagToken: String, checklistId: Long?): Map<Long, String> = emptyMap()
        override suspend fun renameTagAcrossItems(oldTagToken: String, newTagToken: String, checklistId: Long?): Int = 0
        override suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>) {}
        override suspend fun restoreItem(item: CheckItemEntity) {}
        override suspend fun archiveItem(item: CheckItemEntity) {}
        override suspend fun unarchiveItem(item: CheckItemEntity) {}
        override suspend fun deleteItem(item: CheckItemEntity) {}
        override suspend fun migrateItem(
            item: CheckItemEntity,
            targetChecklistId: Long,
            updatedLabel: String,
            allowedTargetTagTokens: Set<String>,
        ): MigratedItemUndoSnapshot? = null
        override suspend fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) {}
        override suspend fun resetChecklistItems(checklistId: Long): List<Long> = emptyList()
        override suspend fun restoreCheckedStates(itemIds: List<Long>) {}
        override suspend fun upsertReminder(
            checklistId: Long,
            itemId: Long?,
            hour: Int,
            minute: Int,
            repeatDaysBitmask: Int,
            onlyIfUnchecked: Boolean,
            scheduleKind: String,
            targetDateEpochDay: Long?,
        ): UpsertReminderResult = UpsertReminderResult(ReminderEntity(checklistId = checklistId, hour = hour, minute = minute), false)
        override suspend fun handleReminderLongPress(checklistId: Long, itemId: Long?): ReminderLongPressResult =
            ReminderLongPressResult(ReminderLongPressOutcome.CANCELLED, null, null)
        override suspend fun undoReminderLongPress(result: ReminderLongPressResult) {}
        override suspend fun deleteReminder(reminderId: Long) {}
        override suspend fun importFullChecklist(
            payload: FullChecklistTransferPayload,
            fallbackChecklistName: String,
        ): FullChecklistImportOutcome = FullChecklistImportOutcome(1L, fallbackChecklistName, 0, 0, 0)
        override suspend fun importAppBackupMerge(
            payload: AppBackupPayload,
            fallbackChecklistName: String,
        ): AppBackupDbImportResult = AppBackupDbImportResult(emptyList(), 0, 0, 0)
        override suspend fun importAppBackupOverwrite(
            payload: AppBackupPayload,
            fallbackChecklistName: String,
        ): AppBackupDbImportResult = AppBackupDbImportResult(emptyList(), 0, 0, 0)
    }

    private suspend fun awaitCondition(timeoutMs: Long = 2_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10L)
            }
        }
    }

    @Test
    fun toggleItemChecked_rollsBackToDbStateWhenPersistenceFails() = runBlocking {
        val item = CheckItemEntity(id = 10L, checklistId = 1L, label = "Wallet", isChecked = false, sortOrder = 0)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
            initialItems = listOf(item),
        )
        val gate = CompletableDeferred<Unit>()
        repo.onSetItemChecked = { _, _ ->
            gate.await()
            throw IllegalStateException("disk full")
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = OptimisticOverlayStore(
                scope = scope,
                repository = repo,
                defaultDispatcher = Dispatchers.Default,
                sharingStarted = SharingStarted.Eagerly,
            )
            awaitCondition { store.itemsByChecklist.value[1L]?.firstOrNull()?.id == 10L }

            store.toggleItemChecked(item)
            // Optimistic state updates immediately before DB finishes
            awaitCondition { store.itemsByChecklist.value[1L]?.firstOrNull()?.isChecked == true }
            assertTrue(store.itemsByChecklist.value[1L]!!.first().isChecked)

            // Let DB fail and drain queue -> optimistic overlay must roll back to DB false
            gate.complete(Unit)
            store.closeAndJoin()
            awaitCondition { store.itemsByChecklist.value[1L]?.firstOrNull()?.isChecked == false }
            assertFalse(store.itemsByChecklist.value[1L]!!.first().isChecked)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun rapidMutations_olderFailureDoesNotClobberNewerInFlightMutation() = runBlocking {
        val item = CheckItemEntity(id = 20L, checklistId = 1L, label = "Old", isChecked = false, sortOrder = 0)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
            initialItems = listOf(item),
        )
        val firstGate = CompletableDeferred<Unit>()
        repo.onUpdateItemLabel = { itemId, newLabel ->
            if (newLabel == "FirstFail") {
                firstGate.await()
                throw IllegalStateException("transient IO error")
            }
            repo.itemsFlow.value = repo.itemsFlow.value.map {
                if (it.id == itemId) it.copy(label = newLabel) else it
            }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = OptimisticOverlayStore(
                scope = scope,
                repository = repo,
                defaultDispatcher = Dispatchers.Default,
                sharingStarted = SharingStarted.Eagerly,
            )
            awaitCondition { store.itemsByChecklist.value[1L]?.firstOrNull()?.label == "Old" }

            store.renameItem(20L, "FirstFail")
            store.renameItem(20L, "SecondWin")
            awaitCondition { store.itemsByChecklist.value[1L]?.firstOrNull()?.label == "SecondWin" }

            firstGate.complete(Unit)
            store.closeAndJoin()

            assertEquals(listOf("label:20:FirstFail", "label:20:SecondWin"), repo.recordedCalls)
            awaitCondition { store.itemsByChecklist.value[1L]?.firstOrNull()?.label == "SecondWin" }
            assertEquals("SecondWin", store.itemsByChecklist.value[1L]!!.first().label)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun reorderChecklistItems_appliesOptimisticallyAndPrunesWhenDbCatchesUp() = runBlocking {
        val items = listOf(
            CheckItemEntity(id = 1L, checklistId = 5L, label = "A", sortOrder = 0),
            CheckItemEntity(id = 2L, checklistId = 5L, label = "B", sortOrder = 1),
            CheckItemEntity(id = 3L, checklistId = 5L, label = "C", sortOrder = 2),
        )
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 5L, name = "Pack", sortOrder = 0)),
            initialItems = items,
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = OptimisticOverlayStore(
                scope = scope,
                repository = repo,
                defaultDispatcher = Dispatchers.Default,
                sharingStarted = SharingStarted.Eagerly,
            )
            awaitCondition { store.itemsByChecklist.value[5L]?.map { it.id } == listOf(1L, 2L, 3L) }

            store.reorderChecklistItems(
                checklistId = 5L,
                reorderedVisibleIds = listOf(3L, 1L, 2L),
                isFiltered = false,
            )
            awaitCondition { store.itemsByChecklist.value[5L]?.map { it.id } == listOf(3L, 1L, 2L) }
            store.closeAndJoin()

            assertEquals(listOf("reorder:3,1,2"), repo.recordedCalls)
            assertEquals(listOf(3L, 1L, 2L), repo.itemsFlow.value.map { it.id })
        } finally {
            scope.cancel()
        }
    }
}
