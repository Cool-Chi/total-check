package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeletedTagSnapshot(
    val tag: TagDefinition,
    val checklistId: Long?,
    val poolIndex: Int,
    val previousTagsByItemId: Map<Long, String>,
    val wasActiveFilterTag: Boolean,
)

sealed interface QuickTagToggleResult {
    data class Added(val tag: TagDefinition) : QuickTagToggleResult
    data class Removed(val tag: TagDefinition) : QuickTagToggleResult
    data object LimitReached : QuickTagToggleResult
    data object NoTagAvailable : QuickTagToggleResult
}

sealed interface UpdateTagOutcome {
    data class Updated(val tag: TagDefinition) : UpdateTagOutcome
    data object DuplicateName : UpdateTagOutcome
    data object NoChange : UpdateTagOutcome
}

/**
 * Coordinates checklist filter state, dual-layer tag pools, item tag assignment,
 * quick-toggle memory, and transactional rollback on tag rename/delete failures.
 */
internal class TagFilterCoordinator(
    private val scope: CoroutineScope,
    private val overlayStore: OptimisticOverlayStore,
    private val repository: MainRepositoryPort,
    private val preferences: MainPreferencesPort,
    private val tagPool: StateFlow<List<TagDefinition>>,
    private val checklistTagPools: StateFlow<Map<Long, List<TagDefinition>>>,
    private val selectedChecklistIdProvider: () -> Long?,
    sharingStarted: SharingStarted = SharingStarted.WhileSubscribed(5_000),
) {
    private val lastAddedTagTokenByChecklist = HashMap<Long, String>()

    private val _filterState = MutableStateFlow(ChecklistFilterState())
    val filterState: StateFlow<ChecklistFilterState> = _filterState.asStateFlow()

    val showUncheckedOnly: StateFlow<Boolean> = _filterState
        .map { it.showUncheckedOnly }
        .stateIn(
            scope = scope,
            started = sharingStarted,
            initialValue = false,
        )

    fun clearForeignChecklistTagFilter(activeChecklistId: Long) {
        _filterState.update { current ->
            val ownerId = current.selectedTagChecklistId
            if (ownerId != null && ownerId != activeChecklistId) {
                val remaining = current.selectedTags.filterNotTo(LinkedHashSet()) {
                    TagCatalog.isChecklistTagToken(it)
                }
                current.copy(
                    selectedTags = remaining,
                    selectedTagChecklistId = null,
                )
            } else {
                current
            }
        }
    }

    fun onChecklistDeleted(checklistId: Long) {
        lastAddedTagTokenByChecklist.remove(checklistId)
    }

    fun clearAllForOverwrite() {
        _filterState.value = ChecklistFilterState()
        lastAddedTagTokenByChecklist.clear()
    }

    fun toggleFilterUncheckedOnly() {
        _filterState.update { it.copy(showUncheckedOnly = !it.showUncheckedOnly) }
    }

    fun updateCategoryFilter(categories: Set<String>) {
        _filterState.update { it.copy(selectedCategories = categories) }
    }

    fun updateTagFilter(tags: Set<String>) {
        _filterState.update { it.copy(selectedTags = tags) }
    }

    fun selectFilterTag(tagToken: String?, checklistId: Long? = null) {
        val clean = tagToken?.let { TagCatalog.sanitizeTagToken(it) }?.takeIf { it.isNotEmpty() }
        val scopedChecklistId = if (clean != null && TagCatalog.isChecklistTagToken(clean)) {
            checklistId ?: selectedChecklistIdProvider()
        } else {
            null
        }
        _filterState.update { current ->
            current.copy(
                selectedTags = if (clean == null) emptySet() else setOf(clean),
                selectedTagChecklistId = scopedChecklistId,
            )
        }
    }

    fun updateSearchQueryFilter(query: String) {
        _filterState.update { it.copy(searchQuery = query) }
    }

    fun clearAllFilters() {
        _filterState.value = ChecklistFilterState()
    }

    fun createTagInPool(
        name: String,
        iconKey: String,
        scope: TagScope = TagScope.GLOBAL,
        checklistId: Long? = null,
        onCreated: (TagDefinition) -> Unit = {},
    ) {
        val cleanName = TagCatalog.sanitizeTagName(name)
        if (cleanName.isEmpty()) return
        if (scope == TagScope.CHECKLIST && (checklistId == null || checklistId <= 0L)) return
        val newTag = TagDefinition(
            name = cleanName,
            iconKey = iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = scope,
        )
        this.scope.launch {
            if (scope == TagScope.CHECKLIST && checklistId != null) {
                preferences.addOrUpdateChecklistTag(checklistId, newTag)
            } else {
                preferences.addOrUpdateTag(newTag)
            }
            onCreated(newTag)
        }
    }

    fun updateTagInPool(
        originalTag: TagDefinition,
        newName: String,
        newIconKey: String,
        checklistId: Long? = null,
        onCompleted: (UpdateTagOutcome) -> Unit = {},
    ) {
        val cleanOldName = TagCatalog.sanitizeTagName(originalTag.name)
        val cleanNewName = TagCatalog.sanitizeTagName(newName)
        if (cleanOldName.isEmpty() || cleanNewName.isEmpty()) return
        val scope = originalTag.scope
        val targetChecklistId = if (scope == TagScope.CHECKLIST) checklistId else null
        if (scope == TagScope.CHECKLIST && (targetChecklistId == null || targetChecklistId <= 0L)) return

        val cleanIconKey = newIconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY }
        val currentPool = if (scope == TagScope.CHECKLIST && targetChecklistId != null) {
            checklistTagPools.value[targetChecklistId].orEmpty()
        } else {
            tagPool.value
        }

        if (cleanNewName != cleanOldName && currentPool.any { it.name == cleanNewName }) {
            onCompleted(UpdateTagOutcome.DuplicateName)
            return
        }
        if (cleanNewName == cleanOldName && cleanIconKey == originalTag.iconKey) {
            onCompleted(UpdateTagOutcome.NoChange)
            return
        }

        val updatedTag = TagDefinition(
            name = cleanNewName,
            iconKey = cleanIconKey,
            scope = scope,
        )
        val oldToken = TagCatalog.encodeTagToken(cleanOldName, scope)
        val newToken = TagCatalog.encodeTagToken(cleanNewName, scope)

        val seq = overlayStore.nextMutationSeq()
        var isFilterAffected = false
        val affectedLastAddedKeys = ArrayList<Long>()
        val optimisticUpdated = LinkedHashMap<Long, String>()

        if (oldToken != newToken) {
            val activeFilter = _filterState.value
            isFilterAffected = oldToken in activeFilter.selectedTags &&
                (targetChecklistId == null || activeFilter.selectedTagChecklistId == targetChecklistId)
            if (isFilterAffected) {
                _filterState.update { current ->
                    val nextTags = current.selectedTags
                        .map { token -> if (token == oldToken) newToken else token }
                        .toSet()
                    current.copy(selectedTags = nextTags)
                }
            }

            if (targetChecklistId != null) {
                if (lastAddedTagTokenByChecklist[targetChecklistId] == oldToken) {
                    affectedLastAddedKeys.add(targetChecklistId)
                    lastAddedTagTokenByChecklist[targetChecklistId] = newToken
                }
            } else {
                val affectedKeys = lastAddedTagTokenByChecklist.entries
                    .filter { it.value == oldToken }
                    .map { it.key }
                for (key in affectedKeys) {
                    affectedLastAddedKeys.add(key)
                    lastAddedTagTokenByChecklist[key] = newToken
                }
            }

            val currentItems = overlayStore.resolvedAllItems.value
            for (item in currentItems) {
                if (targetChecklistId != null && item.checklistId != targetChecklistId) continue
                val parsed = TagCatalog.parseItemTags(item.tags)
                if (oldToken in parsed) {
                    val replaced = parsed
                        .map { token -> if (token == oldToken) newToken else token }
                        .distinct()
                    optimisticUpdated[item.id] = TagCatalog.serializeItemTags(replaced)
                }
            }
            overlayStore.applyOptimisticTags(optimisticUpdated, seq)
        }

        fun rollbackOptimisticTagRename() {
            if (isFilterAffected) {
                _filterState.update { current ->
                    if (newToken in current.selectedTags &&
                        (targetChecklistId == null || current.selectedTagChecklistId == targetChecklistId)
                    ) {
                        val reverted = current.selectedTags
                            .map { token -> if (token == newToken) oldToken else token }
                            .toSet()
                        current.copy(selectedTags = reverted)
                    } else {
                        current
                    }
                }
            }
            for (key in affectedLastAddedKeys) {
                if (lastAddedTagTokenByChecklist[key] == newToken) {
                    lastAddedTagTokenByChecklist[key] = oldToken
                }
            }
            overlayStore.rollbackOptimisticTags(optimisticUpdated.keys, seq)
        }

        overlayStore.enqueueMutation {
            val poolResult = runCatching {
                if (targetChecklistId != null) {
                    preferences.updateChecklistTagInPool(
                        checklistId = targetChecklistId,
                        originalName = cleanOldName,
                        updatedTag = updatedTag,
                    )
                } else {
                    preferences.updateTagInPool(
                        originalName = cleanOldName,
                        updatedTag = updatedTag,
                    )
                }
            }
            if (poolResult.isFailure) {
                val error = poolResult.exceptionOrNull()
                if (error is CancellationException) throw error
                rollbackOptimisticTagRename()
                onCompleted(UpdateTagOutcome.NoChange)
                return@enqueueMutation
            }
            if (poolResult.getOrDefault(false).not()) {
                rollbackOptimisticTagRename()
                onCompleted(UpdateTagOutcome.DuplicateName)
                return@enqueueMutation
            }
            if (oldToken != newToken) {
                val dbResult = runCatching {
                    repository.renameTagAcrossItems(
                        oldTagToken = oldToken,
                        newTagToken = newToken,
                        checklistId = targetChecklistId,
                    )
                }
                if (dbResult.isFailure) {
                    val error = dbResult.exceptionOrNull()
                    if (error is CancellationException) throw error
                    runCatching {
                        val originalRestored = TagDefinition(
                            name = cleanOldName,
                            iconKey = originalTag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                            scope = scope,
                        )
                        if (targetChecklistId != null) {
                            preferences.updateChecklistTagInPool(
                                checklistId = targetChecklistId,
                                originalName = cleanNewName,
                                updatedTag = originalRestored,
                            )
                        } else {
                            preferences.updateTagInPool(
                                originalName = cleanNewName,
                                updatedTag = originalRestored,
                            )
                        }
                    }
                    rollbackOptimisticTagRename()
                    onCompleted(UpdateTagOutcome.NoChange)
                    return@enqueueMutation
                }
                overlayStore.pruneOptimisticTagsIfMatched(optimisticUpdated, seq)
            }
            onCompleted(UpdateTagOutcome.Updated(updatedTag))
        }
    }

    fun deleteTagFromPool(
        tag: TagDefinition,
        checklistId: Long? = null,
        onDeleted: (DeletedTagSnapshot) -> Unit = {},
    ) {
        val cleanName = TagCatalog.sanitizeTagName(tag.name)
        if (cleanName.isEmpty()) return
        val scope = tag.scope
        val targetChecklistId = if (scope == TagScope.CHECKLIST) checklistId else null
        if (scope == TagScope.CHECKLIST && (targetChecklistId == null || targetChecklistId <= 0L)) return

        val targetToken = TagCatalog.encodeTagToken(cleanName, scope)
        val prevFilterState = _filterState.value
        val wasActiveFilterTag = targetToken in prevFilterState.selectedTags &&
            (targetChecklistId == null || prevFilterState.selectedTagChecklistId == targetChecklistId)
        if (wasActiveFilterTag) {
            _filterState.update { current ->
                val remaining = current.selectedTags - targetToken
                current.copy(
                    selectedTags = remaining,
                    selectedTagChecklistId = if (remaining.none { TagCatalog.isChecklistTagToken(it) }) {
                        null
                    } else {
                        current.selectedTagChecklistId
                    },
                )
            }
        }

        val removedLastAddedKeys = ArrayList<Long>()
        if (targetChecklistId != null) {
            if (lastAddedTagTokenByChecklist[targetChecklistId] == targetToken) {
                removedLastAddedKeys.add(targetChecklistId)
                lastAddedTagTokenByChecklist.remove(targetChecklistId)
            }
        } else {
            val matching = lastAddedTagTokenByChecklist.entries
                .filter { it.value == targetToken }
                .map { it.key }
            for (key in matching) {
                removedLastAddedKeys.add(key)
                lastAddedTagTokenByChecklist.remove(key)
            }
        }

        val seq = overlayStore.nextMutationSeq()
        val currentItems = overlayStore.resolvedAllItems.value
        val optimisticUpdated = LinkedHashMap<Long, String>()
        val optimisticPrevSnapshot = LinkedHashMap<Long, String>()
        for (item in currentItems) {
            if (targetChecklistId != null && item.checklistId != targetChecklistId) continue
            val parsed = TagCatalog.parseItemTags(item.tags)
            if (targetToken in parsed) {
                optimisticPrevSnapshot[item.id] = item.tags
                optimisticUpdated[item.id] = TagCatalog.serializeItemTags(
                    parsed.filterNot { it == targetToken }
                )
            }
        }
        overlayStore.applyOptimisticTags(optimisticUpdated, seq)
        overlayStore.enqueueMutation {
            val opResult = runCatching {
                val (removedDef, removedIndex) = if (targetChecklistId != null) {
                    preferences.removeChecklistTag(targetChecklistId, cleanName)
                } else {
                    preferences.removeTag(cleanName)
                }
                val dbSnapshot = repository.stripTagFromAllItems(
                    tagToken = targetToken,
                    checklistId = targetChecklistId,
                )
                Triple(removedDef, removedIndex, dbSnapshot)
            }
            if (opResult.isFailure) {
                val error = opResult.exceptionOrNull()
                if (error is CancellationException) throw error
                if (wasActiveFilterTag) {
                    _filterState.value = prevFilterState
                }
                for (key in removedLastAddedKeys) {
                    lastAddedTagTokenByChecklist[key] = targetToken
                }
                overlayStore.rollbackOptimisticTags(optimisticUpdated.keys, seq)
                return@enqueueMutation
            }
            val (removedDef, removedIndex, dbSnapshot) = opResult.getOrThrow()
            overlayStore.pruneOptimisticTagsIfMatched(optimisticUpdated, seq)
            val mergedPrev = if (dbSnapshot.isNotEmpty()) dbSnapshot else optimisticPrevSnapshot
            onDeleted(
                DeletedTagSnapshot(
                    tag = removedDef ?: tag.copy(name = cleanName, scope = scope),
                    checklistId = targetChecklistId,
                    poolIndex = if (removedIndex >= 0) removedIndex else 0,
                    previousTagsByItemId = mergedPrev,
                    wasActiveFilterTag = wasActiveFilterTag,
                )
            )
        }
    }

    fun restoreDeletedTag(snapshot: DeletedTagSnapshot) {
        val seq = overlayStore.nextMutationSeq()
        val prevFilterState = _filterState.value
        overlayStore.applyOptimisticTags(snapshot.previousTagsByItemId, seq)
        if (snapshot.wasActiveFilterTag) {
            _filterState.update { current ->
                current.copy(
                    selectedTags = setOf(snapshot.tag.storageToken),
                    selectedTagChecklistId = snapshot.checklistId,
                )
            }
        }
        overlayStore.enqueueMutation {
            val result = runCatching {
                if (snapshot.tag.scope == TagScope.CHECKLIST && snapshot.checklistId != null) {
                    preferences.insertChecklistTagAt(
                        checklistId = snapshot.checklistId,
                        tag = snapshot.tag,
                        index = snapshot.poolIndex,
                    )
                } else {
                    preferences.insertTagAt(snapshot.tag, snapshot.poolIndex)
                }
                repository.restoreItemTagsSnapshot(snapshot.previousTagsByItemId)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (snapshot.wasActiveFilterTag) {
                    _filterState.value = prevFilterState
                }
                overlayStore.rollbackOptimisticTags(snapshot.previousTagsByItemId.keys, seq)
            } else {
                overlayStore.pruneOptimisticTagsIfMatched(snapshot.previousTagsByItemId, seq)
            }
        }
    }

    fun updateItemTags(
        checklistId: Long,
        itemId: Long,
        previousTags: List<String>,
        tags: List<String>,
        onUpdated: () -> Unit = {},
    ) {
        val cleanPrev = previousTags.map { TagCatalog.sanitizeTagToken(it) }.filter { it.isNotEmpty() }
        val cleanNext = tags.map { TagCatalog.sanitizeTagToken(it) }.filter { it.isNotEmpty() }
            .distinct()
            .take(TagCatalog.MAX_TAGS_PER_ITEM)
        val newlyAdded = cleanNext.filterNot { it in cleanPrev }
        if (newlyAdded.isNotEmpty()) {
            lastAddedTagTokenByChecklist[checklistId] = newlyAdded.last()
        }
        val serialized = TagCatalog.serializeItemTags(cleanNext)
        val seq = overlayStore.nextMutationSeq()
        val targetMap = mapOf(itemId to serialized)
        overlayStore.applyOptimisticTags(targetMap, seq)
        overlayStore.enqueueMutation {
            val result = runCatching {
                repository.updateItemTags(itemId = itemId, serializedTags = serialized)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                overlayStore.rollbackOptimisticTags(setOf(itemId), seq)
            } else {
                overlayStore.pruneOptimisticTagsIfMatched(targetMap, seq)
                onUpdated()
            }
        }
    }

    fun quickToggleLastAddedTag(
        checklistId: Long,
        item: CheckItemEntity,
        onResult: (QuickTagToggleResult) -> Unit,
    ) {
        val globalTags = tagPool.value
        val localTags = checklistTagPools.value[checklistId].orEmpty()
        val availableTags = globalTags + localTags

        val recordedToken = lastAddedTagTokenByChecklist[checklistId]
        val resolvedTag = recordedToken?.let { token ->
            availableTags.firstOrNull { it.storageToken == token }
        } ?: globalTags.firstOrNull { it.name == TagCatalog.DEFAULT_TAG_NAME }
            ?: globalTags.firstOrNull()

        if (resolvedTag == null) {
            onResult(QuickTagToggleResult.NoTagAvailable)
            return
        }

        val targetToken = resolvedTag.storageToken
        val currentRawTags = overlayStore.currentOptimisticOrDbTags(item)
        val currentTokens = TagCatalog.parseItemTags(currentRawTags)
        if (targetToken in currentTokens) {
            val serialized = TagCatalog.serializeItemTags(currentTokens.filterNot { it == targetToken })
            persistQuickTagChange(item.id, serialized)
            onResult(QuickTagToggleResult.Removed(resolvedTag))
        } else if (currentTokens.size >= TagCatalog.MAX_TAGS_PER_ITEM) {
            onResult(QuickTagToggleResult.LimitReached)
        } else {
            val serialized = TagCatalog.serializeItemTags(currentTokens + targetToken)
            persistQuickTagChange(item.id, serialized)
            onResult(QuickTagToggleResult.Added(resolvedTag))
        }
    }

    private fun persistQuickTagChange(itemId: Long, serialized: String) {
        val seq = overlayStore.nextMutationSeq()
        val targetMap = mapOf(itemId to serialized)
        overlayStore.applyOptimisticTags(targetMap, seq)
        overlayStore.enqueueMutation {
            val result = runCatching {
                repository.updateItemTags(itemId = itemId, serializedTags = serialized)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                overlayStore.rollbackOptimisticTags(setOf(itemId), seq)
            } else {
                overlayStore.pruneOptimisticTagsIfMatched(targetMap, seq)
            }
        }
    }
}
