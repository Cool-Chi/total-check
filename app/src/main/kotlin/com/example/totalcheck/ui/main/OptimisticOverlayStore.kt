package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 純 Kotlin FIFO 序列化寫入佇列：確保快速連點勾選、標籤更新、封存、拖曳排序與清單刪改
 * 依使用者觸發順序逐筆寫入持久層，同時隔離單筆非取消例外，不影響後續操作。
 */
internal class SerialMutationQueue(
    scope: CoroutineScope,
) {
    private val channel = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    val consumerJob: Job = scope.launch {
        for (task in channel) {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Single task failure is isolated so the queue keeps serving later mutations.
            }
        }
    }

    fun enqueue(block: suspend () -> Unit): Boolean {
        return channel.trySend(block).isSuccess
    }

    fun close() {
        channel.close()
    }

    suspend fun closeAndJoin() {
        channel.close()
        consumerJob.join()
    }
}

/**
 * Pure-Kotlin optimistic overlay state store & FIFO mutation coordinator.
 * Keeps rapid UI edits instantaneous while guaranteeing serialized DB writes,
 * failure rollback without clobbering newer in-flight mutations, and automatic
 * overlay pruning once Room emissions catch up.
 */
internal class OptimisticOverlayStore(
    scope: CoroutineScope,
    private val repository: MainRepositoryPort,
    defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    sharingStarted: SharingStarted = SharingStarted.WhileSubscribed(5_000),
) {
    private val mutationQueue = SerialMutationQueue(scope)
    private val mutationSeqCounter = AtomicLong(0L)
    private val inFlightChecklistOrderSeq = AtomicLong(0L)
    private val inFlightLabelSeq = ConcurrentHashMap<Long, Long>()
    private val inFlightTagSeq = ConcurrentHashMap<Long, Long>()
    private val inFlightCheckedSeq = ConcurrentHashMap<Long, Long>()
    private val inFlightArchivedSeq = ConcurrentHashMap<Long, Long>()
    private val inFlightItemOrderSeq = ConcurrentHashMap<Long, Long>()

    @Volatile
    private var latestDbItemsById: Map<Long, CheckItemEntity> = emptyMap()

    @Volatile
    private var latestActiveDbIdsByChecklist: Map<Long, List<Long>> = emptyMap()

    private val _latestDbChecklists = MutableStateFlow<List<ChecklistEntity>>(emptyList())
    private val _optimisticChecklistOrder = MutableStateFlow<List<Long>?>(null)

    val checklists: StateFlow<List<ChecklistEntity>> = combine(
        _latestDbChecklists,
        _optimisticChecklistOrder,
    ) { dbList, optimisticOrder ->
        if (optimisticOrder == null || dbList.isEmpty()) {
            dbList
        } else {
            val dbIds = dbList.map { it.id }
            if (dbIds == optimisticOrder || dbIds.toSet() != optimisticOrder.toSet()) {
                dbList
            } else {
                val byId = dbList.associateBy { it.id }
                optimisticOrder.mapNotNull { byId[it] }
            }
        }
    }.stateIn(
        scope = scope,
        started = sharingStarted,
        initialValue = emptyList(),
    )

    private val _optimisticItemLabels = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val _optimisticItemTags = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val _optimisticCheckedStates = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    private val _optimisticArchivedStates = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    private val _optimisticItemOrders = MutableStateFlow<Map<Long, List<Long>>>(emptyMap())

    val resolvedAllItems: StateFlow<List<CheckItemEntity>> = combine(
        repository.observeAllItems(),
        _optimisticItemLabels,
        _optimisticItemTags,
        _optimisticCheckedStates,
        _optimisticArchivedStates,
    ) { items, optimisticLabels, optimisticTags, optimisticChecked, optimisticArchived ->
        if (
            optimisticLabels.isEmpty() &&
            optimisticTags.isEmpty() &&
            optimisticChecked.isEmpty() &&
            optimisticArchived.isEmpty()
        ) {
            items
        } else {
            items.map { item ->
                val resolvedLabel = optimisticLabels[item.id] ?: item.label
                val resolvedTags = optimisticTags[item.id] ?: item.tags
                val resolvedChecked = optimisticChecked[item.id] ?: item.isChecked
                val resolvedArchived = optimisticArchived[item.id] ?: item.isArchived
                if (
                    resolvedLabel != item.label ||
                    resolvedTags != item.tags ||
                    resolvedChecked != item.isChecked ||
                    resolvedArchived != item.isArchived
                ) {
                    item.copy(
                        label = resolvedLabel,
                        tags = resolvedTags,
                        isChecked = resolvedChecked,
                        isArchived = resolvedArchived,
                    )
                } else {
                    item
                }
            }
        }
    }.distinctUntilChanged().flowOn(defaultDispatcher).stateIn(
        scope = scope,
        started = sharingStarted,
        initialValue = emptyList(),
    )

    val itemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>> = combine(
        resolvedAllItems,
        _optimisticItemOrders,
    ) { items, optimisticOrders ->
        val grouped = items
            .filter { !it.isArchived }
            .groupBy { it.checklistId }
        if (optimisticOrders.isEmpty()) {
            grouped
        } else {
            grouped.mapValues { (checklistId, dbList) ->
                val targetOrder = optimisticOrders[checklistId]
                if (targetOrder == null) {
                    dbList
                } else {
                    val dbIds = dbList.map { it.id }
                    if (dbIds == targetOrder || dbIds.toSet() != targetOrder.toSet()) {
                        dbList
                    } else {
                        val byId = dbList.associateBy { it.id }
                        targetOrder.mapNotNull { byId[it] }
                    }
                }
            }
        }
    }.distinctUntilChanged().flowOn(defaultDispatcher).stateIn(
        scope = scope,
        started = sharingStarted,
        initialValue = emptyMap(),
    )

    val archivedItemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>> = resolvedAllItems
        .map { items ->
            items
                .filter { it.isArchived }
                .groupBy { it.checklistId }
        }
        .distinctUntilChanged()
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = scope,
            started = sharingStarted,
            initialValue = emptyMap(),
        )

    init {
        scope.launch {
            repository.observeAllChecklists().collect { dbList ->
                _latestDbChecklists.value = dbList
                val opt = _optimisticChecklistOrder.value
                if (opt != null && inFlightChecklistOrderSeq.get() == 0L) {
                    val dbIds = dbList.map { it.id }
                    if (dbIds == opt || dbIds.toSet() != opt.toSet()) {
                        _optimisticChecklistOrder.compareAndSet(opt, null)
                    }
                }
            }
        }
        scope.launch(defaultDispatcher) {
            repository.observeAllItems().collect { dbItems ->
                val byId = dbItems.associateBy { it.id }
                latestDbItemsById = byId
                val activeIdsByChecklist = dbItems
                    .filter { !it.isArchived }
                    .groupBy { it.checklistId }
                    .mapValues { (_, list) -> list.map { it.id } }
                latestActiveDbIdsByChecklist = activeIdsByChecklist

                if (_optimisticItemLabels.value.isNotEmpty()) {
                    _optimisticItemLabels.update { map ->
                        map.filterKeys { id ->
                            inFlightLabelSeq.containsKey(id) ||
                                (byId[id]?.let { it.label != map[id] } ?: false)
                        }
                    }
                }
                if (_optimisticItemTags.value.isNotEmpty()) {
                    _optimisticItemTags.update { map ->
                        map.filterKeys { id ->
                            inFlightTagSeq.containsKey(id) ||
                                (byId[id]?.let { it.tags != map[id] } ?: false)
                        }
                    }
                }
                if (_optimisticCheckedStates.value.isNotEmpty()) {
                    _optimisticCheckedStates.update { map ->
                        map.filterKeys { id ->
                            inFlightCheckedSeq.containsKey(id) ||
                                (byId[id]?.let { it.isChecked != map[id] } ?: false)
                        }
                    }
                }
                if (_optimisticArchivedStates.value.isNotEmpty()) {
                    _optimisticArchivedStates.update { map ->
                        map.filterKeys { id ->
                            inFlightArchivedSeq.containsKey(id) ||
                                (byId[id]?.let { it.isArchived != map[id] } ?: false)
                        }
                    }
                }
                if (_optimisticItemOrders.value.isNotEmpty()) {
                    _optimisticItemOrders.update { orders ->
                        orders.filter { (cid, targetOrder) ->
                            if (inFlightItemOrderSeq.containsKey(cid)) {
                                true
                            } else {
                                val dbIds = activeIdsByChecklist[cid] ?: return@filter false
                                dbIds != targetOrder && dbIds.toSet() == targetOrder.toSet()
                            }
                        }
                    }
                }
            }
        }
    }

    fun nextMutationSeq(): Long = mutationSeqCounter.incrementAndGet()

    fun enqueueMutation(block: suspend () -> Unit): Boolean = mutationQueue.enqueue(block)

    fun close() {
        mutationQueue.close()
    }

    suspend fun closeAndJoin() {
        mutationQueue.closeAndJoin()
    }

    fun clearAllOptimisticState() {
        inFlightChecklistOrderSeq.set(0L)
        inFlightLabelSeq.clear()
        inFlightTagSeq.clear()
        inFlightCheckedSeq.clear()
        inFlightArchivedSeq.clear()
        inFlightItemOrderSeq.clear()
        _optimisticChecklistOrder.value = null
        _optimisticItemLabels.value = emptyMap()
        _optimisticItemTags.value = emptyMap()
        _optimisticCheckedStates.value = emptyMap()
        _optimisticArchivedStates.value = emptyMap()
        _optimisticItemOrders.value = emptyMap()
    }

    // ---- Tag overlay hooks for TagFilterCoordinator ----

    fun currentOptimisticOrDbTags(item: CheckItemEntity): String =
        _optimisticItemTags.value[item.id] ?: item.tags

    fun applyOptimisticTags(updates: Map<Long, String>, seq: Long) {
        if (updates.isEmpty()) return
        for (itemId in updates.keys) {
            inFlightTagSeq[itemId] = seq
        }
        _optimisticItemTags.update { it + updates }
    }

    fun rollbackOptimisticTags(itemIds: Set<Long>, seq: Long) {
        if (itemIds.isEmpty()) return
        val idsToRevert = HashSet<Long>()
        for (itemId in itemIds) {
            if (inFlightTagSeq.remove(itemId, seq)) {
                idsToRevert.add(itemId)
            }
        }
        if (idsToRevert.isNotEmpty()) {
            _optimisticItemTags.update { it - idsToRevert }
        }
    }

    fun pruneOptimisticTagsIfMatched(targets: Map<Long, String>, seq: Long) {
        if (targets.isEmpty()) return
        val idsToPrune = HashSet<Long>()
        val dbSnapshot = latestDbItemsById
        for ((itemId, targetTags) in targets) {
            if (inFlightTagSeq.remove(itemId, seq) && dbSnapshot[itemId]?.tags == targetTags) {
                idsToPrune.add(itemId)
            }
        }
        if (idsToPrune.isNotEmpty()) {
            _optimisticItemTags.update { it - idsToPrune }
        }
    }

    // ---- Checklist & Item optimistic mutations ----

    fun renameChecklist(id: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val previous = _latestDbChecklists.value
        _latestDbChecklists.value = previous.map {
            if (it.id == id) it.copy(name = trimmed) else it
        }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.renameChecklist(id = id, newName = trimmed)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                runCatching { repository.getAllChecklists() }
                    .onSuccess { fresh -> _latestDbChecklists.value = fresh }
                    .onFailure { _latestDbChecklists.value = previous }
            }
        }
    }

    fun reorderChecklists(orderedIds: List<Long>) {
        val current = checklists.value
        if (current.size <= 1 || orderedIds.isEmpty()) return
        if (orderedIds.toSet() != current.map { it.id }.toSet()) return
        val seq = mutationSeqCounter.incrementAndGet()
        inFlightChecklistOrderSeq.set(seq)
        _optimisticChecklistOrder.value = orderedIds
        mutationQueue.enqueue {
            val result = runCatching {
                val freshDb = repository.observeAllChecklists().first()
                repository.reorderChecklists(orderedIds = orderedIds, currentChecklists = freshDb)
            }
            val isLatest = inFlightChecklistOrderSeq.compareAndSet(seq, 0L)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticChecklistOrder.compareAndSet(orderedIds, null)
                }
            } else if (isLatest) {
                val dbIds = _latestDbChecklists.value.map { it.id }
                if (dbIds == orderedIds || dbIds.toSet() != orderedIds.toSet()) {
                    _optimisticChecklistOrder.compareAndSet(orderedIds, null)
                }
            }
        }
    }

    fun toggleItemChecked(item: CheckItemEntity) {
        val currentChecked = _optimisticCheckedStates.value[item.id] ?: item.isChecked
        val nextChecked = !currentChecked
        val seq = mutationSeqCounter.incrementAndGet()
        inFlightCheckedSeq[item.id] = seq
        _optimisticCheckedStates.update { it + (item.id to nextChecked) }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.setItemChecked(itemId = item.id, isChecked = nextChecked)
            }
            val isLatest = inFlightCheckedSeq.remove(item.id, seq)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticCheckedStates.update { it - item.id }
                }
            } else if (isLatest && latestDbItemsById[item.id]?.isChecked == nextChecked) {
                _optimisticCheckedStates.update { it - item.id }
            }
        }
    }

    fun addItem(checklistId: Long, label: String) {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return
        mutationQueue.enqueue {
            repository.addItem(checklistId = checklistId, label = trimmed)
        }
    }

    fun renameItem(itemId: Long, newLabel: String) {
        val trimmed = newLabel.trim()
        if (trimmed.isEmpty()) return
        val seq = mutationSeqCounter.incrementAndGet()
        inFlightLabelSeq[itemId] = seq
        _optimisticItemLabels.update { it + (itemId to trimmed) }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.updateItemLabel(itemId = itemId, newLabel = trimmed)
            }
            val isLatest = inFlightLabelSeq.remove(itemId, seq)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticItemLabels.update { it - itemId }
                }
            } else if (isLatest && latestDbItemsById[itemId]?.label == trimmed) {
                _optimisticItemLabels.update { it - itemId }
            }
        }
    }

    fun archiveItem(item: CheckItemEntity, onArchived: (CheckItemEntity) -> Unit = {}) {
        val seq = mutationSeqCounter.incrementAndGet()
        inFlightArchivedSeq[item.id] = seq
        _optimisticArchivedStates.update { it + (item.id to true) }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.archiveItem(item)
            }
            val isLatest = inFlightArchivedSeq.remove(item.id, seq)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticArchivedStates.update { it - item.id }
                }
            } else {
                if (isLatest && latestDbItemsById[item.id]?.isArchived == true) {
                    _optimisticArchivedStates.update { it - item.id }
                }
                onArchived(item)
            }
        }
    }

    fun unarchiveItem(item: CheckItemEntity, onUnarchived: (CheckItemEntity) -> Unit = {}) {
        val seq = mutationSeqCounter.incrementAndGet()
        inFlightArchivedSeq[item.id] = seq
        _optimisticArchivedStates.update { it + (item.id to false) }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.unarchiveItem(item)
            }
            val isLatest = inFlightArchivedSeq.remove(item.id, seq)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticArchivedStates.update { it - item.id }
                }
            } else {
                if (isLatest && latestDbItemsById[item.id]?.isArchived == false) {
                    _optimisticArchivedStates.update { it - item.id }
                }
                onUnarchived(item)
            }
        }
    }

    fun deleteItem(item: CheckItemEntity, onDeleted: (CheckItemEntity) -> Unit = {}) {
        mutationQueue.enqueue {
            repository.deleteItem(item)
            onDeleted(item)
        }
    }

    fun restoreItem(item: CheckItemEntity) {
        mutationQueue.enqueue {
            repository.restoreItem(item)
        }
    }

    fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        allowedTargetTagTokens: Set<String>,
        onMigrated: (MigratedItemUndoSnapshot) -> Unit = {},
    ) {
        if (item.checklistId == targetChecklistId) return
        inFlightLabelSeq.remove(item.id)
        inFlightItemOrderSeq.remove(item.checklistId)
        inFlightItemOrderSeq.remove(targetChecklistId)
        _optimisticItemLabels.update { it - item.id }
        _optimisticItemOrders.update { it - item.checklistId - targetChecklistId }
        mutationQueue.enqueue {
            val snapshot = repository.migrateItem(
                item = item,
                targetChecklistId = targetChecklistId,
                updatedLabel = updatedLabel,
                allowedTargetTagTokens = allowedTargetTagTokens,
            )
            if (snapshot != null) {
                onMigrated(snapshot)
            }
        }
    }

    fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) {
        inFlightLabelSeq.remove(snapshot.originalItem.id)
        inFlightItemOrderSeq.remove(snapshot.originalItem.checklistId)
        inFlightItemOrderSeq.remove(snapshot.targetChecklistId)
        _optimisticItemLabels.update { it - snapshot.originalItem.id }
        _optimisticItemOrders.update { it - snapshot.originalItem.checklistId - snapshot.targetChecklistId }
        mutationQueue.enqueue {
            repository.undoMigrateItem(snapshot)
        }
    }

    fun resetChecklist(checklistId: Long, onReset: (List<Long>) -> Unit = {}) {
        val checklistItemIds = itemsByChecklist.value[checklistId].orEmpty().map { it.id }
        val seq = mutationSeqCounter.incrementAndGet()
        if (checklistItemIds.isNotEmpty()) {
            for (itemId in checklistItemIds) {
                inFlightCheckedSeq[itemId] = seq
            }
            _optimisticCheckedStates.update { current ->
                current + checklistItemIds.associateWith { false }
            }
        }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.resetChecklistItems(checklistId)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (checklistItemIds.isNotEmpty()) {
                    val idsToRevert = HashSet<Long>()
                    for (itemId in checklistItemIds) {
                        if (inFlightCheckedSeq.remove(itemId, seq)) {
                            idsToRevert.add(itemId)
                        }
                    }
                    if (idsToRevert.isNotEmpty()) {
                        _optimisticCheckedStates.update { it - idsToRevert }
                    }
                }
            } else {
                if (checklistItemIds.isNotEmpty()) {
                    val idsToPrune = HashSet<Long>()
                    val latestItems = latestDbItemsById
                    for (itemId in checklistItemIds) {
                        if (inFlightCheckedSeq.remove(itemId, seq) && latestItems[itemId]?.isChecked == false) {
                            idsToPrune.add(itemId)
                        }
                    }
                    if (idsToPrune.isNotEmpty()) {
                        _optimisticCheckedStates.update { it - idsToPrune }
                    }
                }
                onReset(result.getOrThrow())
            }
        }
    }

    fun restoreCheckedStates(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        val seq = mutationSeqCounter.incrementAndGet()
        for (itemId in itemIds) {
            inFlightCheckedSeq[itemId] = seq
        }
        _optimisticCheckedStates.update { current ->
            current + itemIds.associateWith { true }
        }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.restoreCheckedStates(itemIds)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                val idsToRevert = HashSet<Long>()
                for (itemId in itemIds) {
                    if (inFlightCheckedSeq.remove(itemId, seq)) {
                        idsToRevert.add(itemId)
                    }
                }
                if (idsToRevert.isNotEmpty()) {
                    _optimisticCheckedStates.update { it - idsToRevert }
                }
            } else {
                val idsToPrune = HashSet<Long>()
                val latestItems = latestDbItemsById
                for (itemId in itemIds) {
                    if (inFlightCheckedSeq.remove(itemId, seq) && latestItems[itemId]?.isChecked == true) {
                        idsToPrune.add(itemId)
                    }
                }
                if (idsToPrune.isNotEmpty()) {
                    _optimisticCheckedStates.update { it - idsToPrune }
                }
            }
        }
    }

    fun reorderChecklistItems(
        checklistId: Long,
        reorderedVisibleIds: List<Long>,
        isFiltered: Boolean,
    ) {
        val currentFullItems = itemsByChecklist.value[checklistId].orEmpty()
        if (currentFullItems.isEmpty() || reorderedVisibleIds.isEmpty()) return

        val reorderedSet = reorderedVisibleIds.toHashSet()
        val fullOrderedIds = if (!isFiltered) {
            val remaining = currentFullItems.filter { it.id !in reorderedSet }.map { it.id }
            reorderedVisibleIds + remaining
        } else {
            val iterator = reorderedVisibleIds.iterator()
            val mapped = currentFullItems.map { item ->
                if (item.id in reorderedSet && iterator.hasNext()) {
                    iterator.next()
                } else {
                    item.id
                }
            }.toMutableList()
            while (iterator.hasNext()) {
                mapped.add(iterator.next())
            }
            mapped
        }
        if (fullOrderedIds == currentFullItems.map { it.id }) return

        val seq = mutationSeqCounter.incrementAndGet()
        inFlightItemOrderSeq[checklistId] = seq
        _optimisticItemOrders.update { it + (checklistId to fullOrderedIds) }
        mutationQueue.enqueue {
            val result = runCatching {
                val freshItems = repository.getItemsByChecklist(checklistId)
                repository.reorderChecklistItems(
                    fullOrderedIds = fullOrderedIds,
                    currentItems = freshItems,
                )
            }
            val isLatest = inFlightItemOrderSeq.remove(checklistId, seq)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticItemOrders.update { it - checklistId }
                }
            } else if (isLatest) {
                val dbIds = latestActiveDbIdsByChecklist[checklistId]
                if (dbIds == null || dbIds == fullOrderedIds || dbIds.toSet() != fullOrderedIds.toSet()) {
                    _optimisticItemOrders.update { it - checklistId }
                }
            }
        }
    }
}
