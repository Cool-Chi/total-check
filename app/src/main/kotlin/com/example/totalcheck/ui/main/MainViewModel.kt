package com.example.totalcheck.ui.main

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupCodec
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.ChecklistTransferCodec
import com.example.totalcheck.data.parser.ClipboardImportPayload
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.repository.ChecklistRepository
import com.example.totalcheck.data.repository.DeletedChecklistDbSnapshot
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import com.example.totalcheck.data.repository.QuickReminderResult
import com.example.totalcheck.data.repository.ReminderLongPressResult
import com.example.totalcheck.data.widget.WidgetSyncManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DeletedTagSnapshot(
    val tag: TagDefinition,
    val checklistId: Long?,
    val poolIndex: Int,
    val previousTagsByItemId: Map<Long, String>,
    val wasActiveFilterTag: Boolean
)

sealed interface QuickTagToggleResult {
    data class Added(val tag: TagDefinition) : QuickTagToggleResult
    data class Removed(val tag: TagDefinition) : QuickTagToggleResult
    data object LimitReached : QuickTagToggleResult
    data object NoTagAvailable : QuickTagToggleResult
}

sealed interface ClipboardImportOutcome {
    data object EmptyClipboard : ClipboardImportOutcome
    data class InvalidJson(val reason: String) : ClipboardImportOutcome
    data class AppendedItems(
        val checklistId: Long,
        val insertedItemIds: List<Long>,
        val count: Int
    ) : ClipboardImportOutcome
    data class CreatedChecklistFromJson(
        val checklistId: Long,
        val checklistName: String,
        val activeItemCount: Int,
        val archivedItemCount: Int,
        val reminderCount: Int
    ) : ClipboardImportOutcome
}

data class AppBackupImportOutcome(
    val checklistCount: Int,
    val activeItemCount: Int,
    val archivedItemCount: Int,
    val reminderCount: Int,
    val globalTagCount: Int,
    val isOverwrite: Boolean
)

data class DeletedChecklistUndoSnapshot(
    val dbSnapshot: DeletedChecklistDbSnapshot,
    val tagPool: List<TagDefinition>,
    val displayConfig: ChecklistDisplayConfig?
)

/**
 * 純 Kotlin FIFO 序列化寫入佇列：確保快速連點勾選、標籤更新、封存、拖曳排序與清單刪改
 * 依使用者觸發順序逐筆寫入持久層，同時隔離單筆非取消例外，不影響後續操作。
 */
internal class SerialMutationQueue(
    scope: CoroutineScope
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

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val repository = ChecklistRepository(
        context = application,
        dao = database.checklistDao(),
        reminderDao = database.reminderDao(),
        itemStatusLogDao = database.itemStatusLogDao(),
    )
    private val preferencesRepository = UserPreferencesRepository(application)

    val reminders: StateFlow<List<ReminderEntity>> = repository.observeAllReminders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val mutationQueue = SerialMutationQueue(viewModelScope)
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
        _optimisticChecklistOrder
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
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _optimisticItemLabels = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val _optimisticItemTags = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val _optimisticCheckedStates = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    private val _optimisticArchivedStates = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    private val _optimisticItemOrders = MutableStateFlow<Map<Long, List<Long>>>(emptyMap())

    private val resolvedAllItems: StateFlow<List<CheckItemEntity>> = combine(
        repository.observeAllItems(),
        _optimisticItemLabels,
        _optimisticItemTags,
        _optimisticCheckedStates,
        _optimisticArchivedStates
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
                        isArchived = resolvedArchived
                    )
                } else {
                    item
                }
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val itemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>> = combine(
        resolvedAllItems,
        _optimisticItemOrders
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
    }.distinctUntilChanged().flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyMap()
    )

    val archivedItemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>> = resolvedAllItems
        .map { items ->
            items
                .filter { it.isArchived }
                .groupBy { it.checklistId }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap()
        )

    private val _selectedChecklistId = MutableStateFlow<Long?>(null)
    val selectedChecklistId: StateFlow<Long?> = _selectedChecklistId.asStateFlow()

    private val _pendingScrollToChecklistId = MutableStateFlow<Long?>(null)
    val pendingScrollToChecklistId: StateFlow<Long?> = _pendingScrollToChecklistId.asStateFlow()

    private val _pendingAutoFocusInput = MutableStateFlow(false)
    val pendingAutoFocusInput: StateFlow<Boolean> = _pendingAutoFocusInput.asStateFlow()

    private val _themeConfig = MutableStateFlow<ThemeConfig?>(null)
    val themeConfig: StateFlow<ThemeConfig?> = _themeConfig.asStateFlow()

    val isDarkMode: StateFlow<Boolean> = themeConfig
        .map { it?.isDarkMode ?: true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = true
        )

    val useDynamicColor: StateFlow<Boolean> = themeConfig
        .map { it?.useDynamicColor ?: false }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    val appLanguage: StateFlow<AppLanguage> = preferencesRepository.appLanguage
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppLanguageManager.readCachedLanguage(application)
        )

    val hapticSettings: StateFlow<HapticSettings> = preferencesRepository.hapticSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HapticSettings()
        )

    val soundSettings: StateFlow<SoundSettings> = preferencesRepository.soundSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SoundSettings()
        )

    val voiceInputSettings: StateFlow<VoiceInputSettings> = preferencesRepository.voiceInputSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VoiceInputSettings()
        )

    val tagPool: StateFlow<List<TagDefinition>> = preferencesRepository.tagPool
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TagCatalog.DEFAULT_SEED_TAGS
        )

    val checklistTagPools: StateFlow<Map<Long, List<TagDefinition>>> =
        preferencesRepository.checklistTagPools
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyMap()
            )

    val checklistDisplayConfigs: StateFlow<Map<Long, ChecklistDisplayConfig>> =
        preferencesRepository.checklistDisplayConfigs
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyMap()
            )

    private val pendingDeletedChecklistSnapshots =
        ConcurrentHashMap<Long, DeletedChecklistUndoSnapshot>()
    private val lastAddedTagTokenByChecklist = HashMap<Long, String>()

    private val _filterState = MutableStateFlow(ChecklistFilterState())
    val filterState: StateFlow<ChecklistFilterState> = _filterState.asStateFlow()

    val showUncheckedOnly: StateFlow<Boolean> = _filterState
        .map { it.showUncheckedOnly }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    private val _isStartupLoading = MutableStateFlow(true)
    val isStartupLoading: StateFlow<Boolean> = _isStartupLoading.asStateFlow()

    init {
        val startupBeginMs = SystemClock.uptimeMillis()
        viewModelScope.launch {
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
        viewModelScope.launch(Dispatchers.Default) {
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
        viewModelScope.launch {
            preferencesRepository.themeConfig.collect { config ->
                _themeConfig.value = config
            }
        }
        viewModelScope.launch {
            repository.seedInitialDataIfNeeded()
        }
        viewModelScope.launch {
            combine(
                _themeConfig.filterNotNull(),
                checklists.filter { it.isNotEmpty() }
            ) { _, _ -> Unit }.first()
            val elapsed = SystemClock.uptimeMillis() - startupBeginMs
            val remainingHoldMs = (700L - elapsed).coerceAtLeast(0L)
            if (remainingHoldMs > 0L) {
                delay(remainingHoldMs)
            }
            _isStartupLoading.value = false
        }
    }

    fun selectChecklist(checklistId: Long) {
        _selectedChecklistId.value = checklistId
        clearForeignChecklistTagFilter(activeChecklistId = checklistId)
    }

    fun selectAndScrollToChecklist(checklistId: Long) {
        if (checklistId <= 0L) return
        _selectedChecklistId.value = checklistId
        _pendingScrollToChecklistId.value = checklistId
        clearForeignChecklistTagFilter(activeChecklistId = checklistId)
    }

    private fun clearForeignChecklistTagFilter(activeChecklistId: Long) {
        _filterState.update { current ->
            val ownerId = current.selectedTagChecklistId
            if (ownerId != null && ownerId != activeChecklistId) {
                val remaining = current.selectedTags.filterNotTo(LinkedHashSet()) {
                    TagCatalog.isChecklistTagToken(it)
                }
                current.copy(
                    selectedTags = remaining,
                    selectedTagChecklistId = null
                )
            } else {
                current
            }
        }
    }

    fun createChecklist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newId = repository.addChecklist(trimmed)
            _pendingScrollToChecklistId.value = newId
        }
    }

    fun importChecklist(
        title: String,
        items: List<com.example.totalcheck.data.parser.ParsedItemDraft>,
        onImported: (ChecklistEntity, Int) -> Unit = { _, _ -> }
    ) {
        val trimmedTitle = title.trim()
        val validItems = items.mapNotNull { draft ->
            val cleanLabel = draft.label.trim()
            if (cleanLabel.isEmpty()) null else draft.copy(label = cleanLabel)
        }
        if (trimmedTitle.isEmpty() || validItems.isEmpty()) return
        viewModelScope.launch {
            val newId = repository.createChecklistWithItems(
                name = trimmedTitle,
                items = validItems
            )
            _pendingScrollToChecklistId.value = newId
            onImported(ChecklistEntity(id = newId, name = trimmedTitle), validItems.size)
        }
    }

    fun clearPendingScroll() {
        _pendingScrollToChecklistId.value = null
    }

    fun requestAutoFocusInput() {
        _pendingAutoFocusInput.value = true
    }

    fun consumeAutoFocusInput() {
        _pendingAutoFocusInput.value = false
    }

    override fun onCleared() {
        mutationQueue.close()
        super.onCleared()
    }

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

    fun deleteChecklist(
        checklist: ChecklistEntity,
        onDeleted: (DeletedChecklistUndoSnapshot) -> Unit = {}
    ) {
        if (checklists.value.size <= 1) return
        mutationQueue.enqueue {
            if (repository.getAllChecklists().size <= 1) return@enqueue
            val dbSnapshot = repository.deleteChecklistWithSnapshot(checklist)
            val (removedTagPool, removedDisplayConfig) =
                preferencesRepository.removeChecklistPreferencesAndReturn(checklist.id)
            lastAddedTagTokenByChecklist.remove(checklist.id)
            val undoSnapshot = DeletedChecklistUndoSnapshot(
                dbSnapshot = dbSnapshot,
                tagPool = removedTagPool,
                displayConfig = removedDisplayConfig
            )
            pendingDeletedChecklistSnapshots[checklist.id] = undoSnapshot
            onDeleted(undoSnapshot)
        }
    }

    fun restoreChecklist(snapshot: DeletedChecklistUndoSnapshot) {
        val checklistId = snapshot.dbSnapshot.checklist.id
        pendingDeletedChecklistSnapshots.remove(checklistId)
        mutationQueue.enqueue {
            repository.restoreChecklistWithSnapshot(snapshot.dbSnapshot)
            preferencesRepository.restoreChecklistPreferences(
                checklistId = checklistId,
                tagPool = snapshot.tagPool,
                displayConfig = snapshot.displayConfig
            )
            _pendingScrollToChecklistId.value = checklistId
        }
    }

    fun discardDeletedChecklistSnapshot(snapshot: DeletedChecklistUndoSnapshot) {
        pendingDeletedChecklistSnapshots.remove(snapshot.dbSnapshot.checklist.id, snapshot)
    }

    fun updateChecklistDisplayConfig(checklistId: Long, config: ChecklistDisplayConfig) {
        if (checklistId <= 0L) return
        viewModelScope.launch {
            preferencesRepository.setChecklistDisplayConfig(checklistId, config)
            WidgetSyncManager.notifyDataChanged(getApplication())
        }
    }

    fun updateChecklistQuickInputPlaceholder(checklistId: Long, placeholder: String) {
        if (checklistId <= 0L) return
        viewModelScope.launch {
            preferencesRepository.updateChecklistQuickInputPlaceholder(checklistId, placeholder)
        }
    }

    fun resetChecklistDisplayConfig(checklistId: Long) {
        if (checklistId <= 0L) return
        viewModelScope.launch {
            preferencesRepository.setChecklistDisplayConfig(checklistId, ChecklistDisplayConfig())
            WidgetSyncManager.notifyDataChanged(getApplication())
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
                repository.reorderChecklists(
                    orderedIds = orderedIds,
                    currentChecklists = freshDb
                )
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

    fun moveChecklistByStep(checklistId: Long, delta: Int) {
        val current = checklists.value
        val fromIdx = current.indexOfFirst { it.id == checklistId }
        if (fromIdx < 0) return
        val toIdx = (fromIdx + delta).coerceIn(0, current.lastIndex)
        if (toIdx == fromIdx) return
        val mutableIds = current.map { it.id }.toMutableList()
        val moved = mutableIds.removeAt(fromIdx)
        mutableIds.add(toIdx, moved)
        reorderChecklists(mutableIds)
    }

    fun toggleDarkMode() {
        val current = _themeConfig.value ?: return
        val next = !current.isDarkMode
        val nextConfig = current.copy(isDarkMode = next)
        _themeConfig.value = nextConfig
        WidgetSyncManager.onThemeChanged(getApplication(), nextConfig)
        viewModelScope.launch {
            preferencesRepository.setDarkMode(next)
        }
    }

    fun toggleDynamicColor() {
        val current = _themeConfig.value ?: return
        val next = !current.useDynamicColor
        val nextConfig = current.copy(useDynamicColor = next)
        _themeConfig.value = nextConfig
        WidgetSyncManager.onThemeChanged(getApplication(), nextConfig)
        viewModelScope.launch {
            preferencesRepository.setUseDynamicColor(next)
        }
    }

    fun updateCustomThemeColors(
        customPrimaryArgb: Int?,
        customTertiaryArgb: Int?,
    ) {
        val current = _themeConfig.value ?: ThemeConfig(isDarkMode = true, useDynamicColor = false)
        val nextConfig = current.copy(
            useDynamicColor = false,
            customPrimaryArgb = customPrimaryArgb,
            customTertiaryArgb = customTertiaryArgb,
        )
        _themeConfig.value = nextConfig
        WidgetSyncManager.onThemeChanged(getApplication(), nextConfig)
        viewModelScope.launch {
            preferencesRepository.setCustomThemeColors(
                customPrimaryArgb = customPrimaryArgb,
                customTertiaryArgb = customTertiaryArgb,
                disableDynamicColor = true,
            )
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferencesRepository.setAppLanguage(language)
            WidgetSyncManager.notifyDataChanged(getApplication())
        }
    }

    fun setHapticsMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHapticsMasterEnabled(enabled)
        }
    }

    fun setHapticsUiClicksEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHapticsUiClicksEnabled(enabled)
        }
    }

    fun setHapticsListAndDragEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHapticsListAndDragEnabled(enabled)
        }
    }

    fun setHapticsHoldAndWheelEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHapticsHoldAndWheelEnabled(enabled)
        }
    }

    fun setSoundsMasterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSoundsMasterEnabled(enabled)
        }
    }

    fun setSoundsUiClicksEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSoundsUiClicksEnabled(enabled)
        }
    }

    fun setSoundsListAndDragEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSoundsListAndDragEnabled(enabled)
        }
    }

    fun setSoundsHoldAndWheelEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSoundsHoldAndWheelEnabled(enabled)
        }
    }

    fun setVoiceInputMode(mode: VoiceInputMode) {
        viewModelScope.launch {
            preferencesRepository.setVoiceInputMode(mode)
        }
    }

    fun setVoicePreferredService(componentFlattened: String?) {
        viewModelScope.launch {
            preferencesRepository.setVoicePreferredService(componentFlattened)
        }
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
            checklistId ?: _selectedChecklistId.value
        } else {
            null
        }
        _filterState.update { current ->
            current.copy(
                selectedTags = if (clean == null) emptySet() else setOf(clean),
                selectedTagChecklistId = scopedChecklistId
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
        onCreated: (TagDefinition) -> Unit = {}
    ) {
        val cleanName = TagCatalog.sanitizeTagName(name)
        if (cleanName.isEmpty()) return
        if (scope == TagScope.CHECKLIST && (checklistId == null || checklistId <= 0L)) return
        val newTag = TagDefinition(
            name = cleanName,
            iconKey = iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = scope
        )
        viewModelScope.launch {
            if (scope == TagScope.CHECKLIST && checklistId != null) {
                preferencesRepository.addOrUpdateChecklistTag(checklistId, newTag)
            } else {
                preferencesRepository.addOrUpdateTag(newTag)
            }
            onCreated(newTag)
        }
    }

    sealed interface UpdateTagOutcome {
        data class Updated(val tag: TagDefinition) : UpdateTagOutcome
        data object DuplicateName : UpdateTagOutcome
        data object NoChange : UpdateTagOutcome
    }

    fun updateTagInPool(
        originalTag: TagDefinition,
        newName: String,
        newIconKey: String,
        checklistId: Long? = null,
        onCompleted: (UpdateTagOutcome) -> Unit = {}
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
            scope = scope
        )
        val oldToken = TagCatalog.encodeTagToken(cleanOldName, scope)
        val newToken = TagCatalog.encodeTagToken(cleanNewName, scope)

        val seq = mutationSeqCounter.incrementAndGet()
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

            val currentItems = resolvedAllItems.value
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
            if (optimisticUpdated.isNotEmpty()) {
                for (itemId in optimisticUpdated.keys) {
                    inFlightTagSeq[itemId] = seq
                }
                _optimisticItemTags.update { it + optimisticUpdated }
            }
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
            if (optimisticUpdated.isNotEmpty()) {
                val idsToRevert = HashSet<Long>()
                for (itemId in optimisticUpdated.keys) {
                    if (inFlightTagSeq.remove(itemId, seq)) {
                        idsToRevert.add(itemId)
                    }
                }
                if (idsToRevert.isNotEmpty()) {
                    _optimisticItemTags.update { it - idsToRevert }
                }
            }
        }

        mutationQueue.enqueue {
            val poolResult = runCatching {
                if (targetChecklistId != null) {
                    preferencesRepository.updateChecklistTagInPool(
                        checklistId = targetChecklistId,
                        originalName = cleanOldName,
                        updatedTag = updatedTag
                    )
                } else {
                    preferencesRepository.updateTagInPool(
                        originalName = cleanOldName,
                        updatedTag = updatedTag
                    )
                }
            }
            if (poolResult.isFailure) {
                val error = poolResult.exceptionOrNull()
                if (error is CancellationException) throw error
                rollbackOptimisticTagRename()
                onCompleted(UpdateTagOutcome.NoChange)
                return@enqueue
            }
            if (poolResult.getOrDefault(false).not()) {
                rollbackOptimisticTagRename()
                onCompleted(UpdateTagOutcome.DuplicateName)
                return@enqueue
            }
            if (oldToken != newToken) {
                val dbResult = runCatching {
                    repository.renameTagAcrossItems(
                        oldTagToken = oldToken,
                        newTagToken = newToken,
                        checklistId = targetChecklistId
                    )
                }
                if (dbResult.isFailure) {
                    val error = dbResult.exceptionOrNull()
                    if (error is CancellationException) throw error
                    runCatching {
                        val originalRestored = TagDefinition(
                            name = cleanOldName,
                            iconKey = originalTag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                            scope = scope
                        )
                        if (targetChecklistId != null) {
                            preferencesRepository.updateChecklistTagInPool(
                                checklistId = targetChecklistId,
                                originalName = cleanNewName,
                                updatedTag = originalRestored
                            )
                        } else {
                            preferencesRepository.updateTagInPool(
                                originalName = cleanNewName,
                                updatedTag = originalRestored
                            )
                        }
                    }
                    rollbackOptimisticTagRename()
                    onCompleted(UpdateTagOutcome.NoChange)
                    return@enqueue
                }
                if (optimisticUpdated.isNotEmpty()) {
                    val idsToPrune = HashSet<Long>()
                    val dbSnapshot = latestDbItemsById
                    for ((itemId, targetTags) in optimisticUpdated) {
                        if (inFlightTagSeq.remove(itemId, seq) && dbSnapshot[itemId]?.tags == targetTags) {
                            idsToPrune.add(itemId)
                        }
                    }
                    if (idsToPrune.isNotEmpty()) {
                        _optimisticItemTags.update { it - idsToPrune }
                    }
                }
            }
            onCompleted(UpdateTagOutcome.Updated(updatedTag))
        }
    }

    fun deleteTagFromPool(
        tag: TagDefinition,
        checklistId: Long? = null,
        onDeleted: (DeletedTagSnapshot) -> Unit = {}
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
                    }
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

        val seq = mutationSeqCounter.incrementAndGet()
        val currentItems = resolvedAllItems.value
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
        if (optimisticUpdated.isNotEmpty()) {
            for (itemId in optimisticUpdated.keys) {
                inFlightTagSeq[itemId] = seq
            }
            _optimisticItemTags.update { it + optimisticUpdated }
        }
        mutationQueue.enqueue {
            val opResult = runCatching {
                val (removedDef, removedIndex) = if (targetChecklistId != null) {
                    preferencesRepository.removeChecklistTag(targetChecklistId, cleanName)
                } else {
                    preferencesRepository.removeTag(cleanName)
                }
                val dbSnapshot = repository.stripTagFromAllItems(
                    tagToken = targetToken,
                    checklistId = targetChecklistId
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
                if (optimisticUpdated.isNotEmpty()) {
                    val idsToRevert = HashSet<Long>()
                    for (itemId in optimisticUpdated.keys) {
                        if (inFlightTagSeq.remove(itemId, seq)) {
                            idsToRevert.add(itemId)
                        }
                    }
                    if (idsToRevert.isNotEmpty()) {
                        _optimisticItemTags.update { it - idsToRevert }
                    }
                }
                return@enqueue
            }
            val (removedDef, removedIndex, dbSnapshot) = opResult.getOrThrow()
            if (optimisticUpdated.isNotEmpty()) {
                val idsToPrune = HashSet<Long>()
                val latestItems = latestDbItemsById
                for ((itemId, targetTags) in optimisticUpdated) {
                    if (inFlightTagSeq.remove(itemId, seq) && latestItems[itemId]?.tags == targetTags) {
                        idsToPrune.add(itemId)
                    }
                }
                if (idsToPrune.isNotEmpty()) {
                    _optimisticItemTags.update { it - idsToPrune }
                }
            }
            val mergedPrev = if (dbSnapshot.isNotEmpty()) dbSnapshot else optimisticPrevSnapshot
            onDeleted(
                DeletedTagSnapshot(
                    tag = removedDef ?: tag.copy(name = cleanName, scope = scope),
                    checklistId = targetChecklistId,
                    poolIndex = if (removedIndex >= 0) removedIndex else 0,
                    previousTagsByItemId = mergedPrev,
                    wasActiveFilterTag = wasActiveFilterTag
                )
            )
        }
    }

    fun restoreDeletedTag(snapshot: DeletedTagSnapshot) {
        val seq = mutationSeqCounter.incrementAndGet()
        val prevFilterState = _filterState.value
        if (snapshot.previousTagsByItemId.isNotEmpty()) {
            for (itemId in snapshot.previousTagsByItemId.keys) {
                inFlightTagSeq[itemId] = seq
            }
            _optimisticItemTags.update { it + snapshot.previousTagsByItemId }
        }
        if (snapshot.wasActiveFilterTag) {
            _filterState.update { current ->
                current.copy(
                    selectedTags = setOf(snapshot.tag.storageToken),
                    selectedTagChecklistId = snapshot.checklistId
                )
            }
        }
        mutationQueue.enqueue {
            val result = runCatching {
                if (snapshot.tag.scope == TagScope.CHECKLIST && snapshot.checklistId != null) {
                    preferencesRepository.insertChecklistTagAt(
                        checklistId = snapshot.checklistId,
                        tag = snapshot.tag,
                        index = snapshot.poolIndex
                    )
                } else {
                    preferencesRepository.insertTagAt(snapshot.tag, snapshot.poolIndex)
                }
                repository.restoreItemTagsSnapshot(snapshot.previousTagsByItemId)
            }
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (snapshot.wasActiveFilterTag) {
                    _filterState.value = prevFilterState
                }
                if (snapshot.previousTagsByItemId.isNotEmpty()) {
                    val idsToRevert = HashSet<Long>()
                    for (itemId in snapshot.previousTagsByItemId.keys) {
                        if (inFlightTagSeq.remove(itemId, seq)) {
                            idsToRevert.add(itemId)
                        }
                    }
                    if (idsToRevert.isNotEmpty()) {
                        _optimisticItemTags.update { it - idsToRevert }
                    }
                }
            } else if (snapshot.previousTagsByItemId.isNotEmpty()) {
                val idsToPrune = HashSet<Long>()
                val latestItems = latestDbItemsById
                for ((itemId, targetTags) in snapshot.previousTagsByItemId) {
                    if (inFlightTagSeq.remove(itemId, seq) && latestItems[itemId]?.tags == targetTags) {
                        idsToPrune.add(itemId)
                    }
                }
                if (idsToPrune.isNotEmpty()) {
                    _optimisticItemTags.update { it - idsToPrune }
                }
            }
        }
    }

    fun updateItemTags(
        checklistId: Long,
        itemId: Long,
        previousTags: List<String>,
        tags: List<String>,
        onUpdated: () -> Unit = {}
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
        val seq = mutationSeqCounter.incrementAndGet()
        inFlightTagSeq[itemId] = seq
        _optimisticItemTags.update { it + (itemId to serialized) }
        mutationQueue.enqueue {
            val result = runCatching {
                repository.updateItemTags(itemId = itemId, serializedTags = serialized)
            }
            val isLatest = inFlightTagSeq.remove(itemId, seq)
            if (result.isFailure) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isLatest) {
                    _optimisticItemTags.update { it - itemId }
                }
            } else {
                if (isLatest && latestDbItemsById[itemId]?.tags == serialized) {
                    _optimisticItemTags.update { it - itemId }
                }
                onUpdated()
            }
        }
    }

    fun quickToggleLastAddedTag(
        checklistId: Long,
        item: CheckItemEntity,
        onResult: (QuickTagToggleResult) -> Unit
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
        val currentRawTags = _optimisticItemTags.value[item.id] ?: item.tags
        val currentTokens = TagCatalog.parseItemTags(currentRawTags)
        if (targetToken in currentTokens) {
            val nextTokens = currentTokens.filterNot { it == targetToken }
            val serialized = TagCatalog.serializeItemTags(nextTokens)
            val seq = mutationSeqCounter.incrementAndGet()
            inFlightTagSeq[item.id] = seq
            _optimisticItemTags.update { it + (item.id to serialized) }
            mutationQueue.enqueue {
                val result = runCatching {
                    repository.updateItemTags(itemId = item.id, serializedTags = serialized)
                }
                val isLatest = inFlightTagSeq.remove(item.id, seq)
                if (result.isFailure) {
                    val error = result.exceptionOrNull()
                    if (error is CancellationException) throw error
                    if (isLatest) {
                        _optimisticItemTags.update { it - item.id }
                    }
                } else if (isLatest && latestDbItemsById[item.id]?.tags == serialized) {
                    _optimisticItemTags.update { it - item.id }
                }
            }
            onResult(QuickTagToggleResult.Removed(resolvedTag))
        } else if (currentTokens.size >= TagCatalog.MAX_TAGS_PER_ITEM) {
            onResult(QuickTagToggleResult.LimitReached)
        } else {
            val nextTokens = currentTokens + targetToken
            val serialized = TagCatalog.serializeItemTags(nextTokens)
            val seq = mutationSeqCounter.incrementAndGet()
            inFlightTagSeq[item.id] = seq
            _optimisticItemTags.update { it + (item.id to serialized) }
            mutationQueue.enqueue {
                val result = runCatching {
                    repository.updateItemTags(itemId = item.id, serializedTags = serialized)
                }
                val isLatest = inFlightTagSeq.remove(item.id, seq)
                if (result.isFailure) {
                    val error = result.exceptionOrNull()
                    if (error is CancellationException) throw error
                    if (isLatest) {
                        _optimisticItemTags.update { it - item.id }
                    }
                } else if (isLatest && latestDbItemsById[item.id]?.tags == serialized) {
                    _optimisticItemTags.update { it - item.id }
                }
            }
            onResult(QuickTagToggleResult.Added(resolvedTag))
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
        onMigrated: (MigratedItemUndoSnapshot) -> Unit = {}
    ) {
        if (item.checklistId == targetChecklistId) return
        val allowedTargetTagTokens = (
            tagPool.value + checklistTagPools.value[targetChecklistId].orEmpty()
        ).map { it.storageToken }.toSet()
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
                allowedTargetTagTokens = allowedTargetTagTokens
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
        showUncheckedOnly: Boolean
    ) {
        val currentFullItems = itemsByChecklist.value[checklistId].orEmpty()
        if (currentFullItems.isEmpty() || reorderedVisibleIds.isEmpty()) return

        val isFiltered = showUncheckedOnly || _filterState.value.isActive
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
                    currentItems = freshItems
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

    fun moveItemByStep(
        checklistId: Long,
        itemId: Long,
        delta: Int,
        showUncheckedOnly: Boolean
    ) {
        val currentFullItems = itemsByChecklist.value[checklistId].orEmpty()
        val activeFilter = _filterState.value
        val visibleItems = when {
            activeFilter.isActive -> currentFullItems.filter { activeFilter.matches(it) }
            showUncheckedOnly -> currentFullItems.filter { !it.isChecked }
            else -> currentFullItems
        }
        val fromIdx = visibleItems.indexOfFirst { it.id == itemId }
        if (fromIdx < 0) return
        val toIdx = (fromIdx + delta).coerceIn(0, visibleItems.lastIndex)
        if (toIdx == fromIdx) return
        val mutableIds = visibleItems.map { it.id }.toMutableList()
        val moved = mutableIds.removeAt(fromIdx)
        mutableIds.add(toIdx, moved)
        reorderChecklistItems(
            checklistId = checklistId,
            reorderedVisibleIds = mutableIds,
            showUncheckedOnly = showUncheckedOnly
        )
    }

    fun moveItemToBottom(
        checklistId: Long,
        itemId: Long,
        showUncheckedOnly: Boolean
    ) {
        val currentFullItems = itemsByChecklist.value[checklistId].orEmpty()
        val activeFilter = _filterState.value
        val visibleItems = when {
            activeFilter.isActive -> currentFullItems.filter { activeFilter.matches(it) }
            showUncheckedOnly -> currentFullItems.filter { !it.isChecked }
            else -> currentFullItems
        }
        val fromIdx = visibleItems.indexOfFirst { it.id == itemId }
        if (fromIdx < 0 || fromIdx == visibleItems.lastIndex) return
        val mutableIds = visibleItems.map { it.id }.toMutableList()
        val moved = mutableIds.removeAt(fromIdx)
        mutableIds.add(moved)
        reorderChecklistItems(
            checklistId = checklistId,
            reorderedVisibleIds = mutableIds,
            showUncheckedOnly = showUncheckedOnly
        )
    }

    fun saveReminder(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String = ReminderEntity.KIND_REMINDER,
        targetDateEpochDay: Long? = null,
        onSaved: (ReminderEntity, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val result = repository.upsertReminder(
                checklistId = checklistId,
                itemId = itemId,
                hour = hour,
                minute = minute,
                repeatDaysBitmask = repeatDaysBitmask,
                onlyIfUnchecked = onlyIfUnchecked,
                scheduleKind = scheduleKind,
                targetDateEpochDay = targetDateEpochDay,
            )
            onSaved(result.reminder, result.wasRolledOverToTomorrow)
        }
    }

    fun handleReminderLongPress(
        checklistId: Long,
        itemId: Long?,
        onHandled: (ReminderLongPressResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.handleReminderLongPress(
                checklistId = checklistId,
                itemId = itemId,
            )
            onHandled(result)
        }
    }

    fun undoReminderLongPress(result: ReminderLongPressResult) {
        viewModelScope.launch {
            repository.undoReminderLongPress(result)
        }
    }

    fun deleteReminder(
        reminderId: Long,
        onDeleted: () -> Unit = {}
    ) {
        if (reminderId <= 0L) return
        viewModelScope.launch {
            repository.deleteReminder(reminderId)
            onDeleted()
        }
    }

    fun sendTestReminderNotification(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        onSent: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val previewEntity = ReminderEntity(
                id = 0L,
                checklistId = checklistId,
                itemId = itemId,
                hour = hour.coerceIn(0, 23),
                minute = minute.coerceIn(0, 59),
                repeatDaysBitmask = repeatDaysBitmask,
                onlyIfUnchecked = onlyIfUnchecked,
                isEnabled = true,
            )
            val posted = NotificationHelper.evaluateAndNotifyIfNeeded(
                context = getApplication(),
                reminder = previewEntity,
                isTestNotification = true,
            )
            onSent(posted)
        }
    }

    fun buildChecklistTextExport(checklistId: Long): String? {
        val checklist = checklists.value.firstOrNull { it.id == checklistId } ?: return null
        val activeItems = itemsByChecklist.value[checklistId].orEmpty()
        return ChecklistTransferCodec.buildItemsMarkdownText(
            checklistName = checklist.name,
            activeItems = activeItems
        )
    }

    fun buildChecklistFullJsonExport(checklistId: Long): Pair<String, String>? {
        val checklist = checklists.value.firstOrNull { it.id == checklistId } ?: return null
        val activeItems = itemsByChecklist.value[checklistId].orEmpty()
        val archivedItems = archivedItemsByChecklist.value[checklistId].orEmpty()
        val checklistTags = checklistTagPools.value[checklistId].orEmpty()
        val globalTags = tagPool.value
        val checklistReminders = reminders.value.filter { it.checklistId == checklistId }
        val displayConfig = checklistDisplayConfigs.value[checklistId] ?: ChecklistDisplayConfig()
        val json = ChecklistTransferCodec.buildFullChecklistJson(
            checklist = checklist,
            allItems = activeItems + archivedItems,
            checklistTags = checklistTags,
            globalTagPool = globalTags,
            reminders = checklistReminders,
            displayConfig = displayConfig
        )
        val fileName = ChecklistTransferCodec.suggestExportFileName(checklist.name)
        return fileName to json
    }

    fun importFromClipboardText(
        targetChecklistId: Long,
        rawText: String,
        fallbackChecklistName: String,
        onCompleted: (ClipboardImportOutcome) -> Unit
    ) {
        viewModelScope.launch {
            when (val parsed = ChecklistTransferCodec.parseClipboardPayload(rawText)) {
                is ClipboardImportPayload.Empty -> {
                    onCompleted(ClipboardImportOutcome.EmptyClipboard)
                }

                is ClipboardImportPayload.InvalidJson -> {
                    onCompleted(ClipboardImportOutcome.InvalidJson(parsed.reason))
                }

                is ClipboardImportPayload.PlainTextItems -> {
                    val insertedIds = repository.appendItemsToChecklist(
                        checklistId = targetChecklistId,
                        items = parsed.items
                    )
                    if (insertedIds.isEmpty()) {
                        onCompleted(ClipboardImportOutcome.EmptyClipboard)
                    } else {
                        onCompleted(
                            ClipboardImportOutcome.AppendedItems(
                                checklistId = targetChecklistId,
                                insertedItemIds = insertedIds,
                                count = insertedIds.size
                            )
                        )
                    }
                }

                is ClipboardImportPayload.FullChecklistJson -> {
                    val payload = parsed.payload
                    val result = repository.importFullChecklist(
                        payload = payload,
                        fallbackChecklistName = fallbackChecklistName
                    )
                    if (payload.checklistTags.isNotEmpty()) {
                        preferencesRepository.setChecklistTagPool(
                            checklistId = result.checklistId,
                            tags = payload.checklistTags.map { spec ->
                                TagDefinition(
                                    name = spec.name,
                                    iconKey = spec.iconKey,
                                    scope = TagScope.CHECKLIST
                                )
                            }
                        )
                    }
                    if (payload.referencedGlobalTags.isNotEmpty()) {
                        preferencesRepository.ensureGlobalTagsExist(
                            payload.referencedGlobalTags.map { spec ->
                                TagDefinition(
                                    name = spec.name,
                                    iconKey = spec.iconKey,
                                    scope = TagScope.GLOBAL
                                )
                            }
                        )
                    }
                    if (!payload.displayConfig.isDefault) {
                        preferencesRepository.setChecklistDisplayConfig(
                            checklistId = result.checklistId,
                            config = payload.displayConfig
                        )
                        WidgetSyncManager.notifyDataChanged(getApplication())
                    }
                    _selectedChecklistId.value = result.checklistId
                    _pendingScrollToChecklistId.value = result.checklistId
                    onCompleted(
                        ClipboardImportOutcome.CreatedChecklistFromJson(
                            checklistId = result.checklistId,
                            checklistName = result.checklistName,
                            activeItemCount = result.activeItemCount,
                            archivedItemCount = result.archivedItemCount,
                            reminderCount = result.reminderCount
                        )
                    )
                }
            }
        }
    }

    fun undoBulkImportedItems(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            repository.deleteItemsByIds(itemIds)
        }
    }

    fun buildFullAppBackupExport(
        onBuilt: (fileName: String, json: String) -> Unit
    ) {
        viewModelScope.launch {
            val (fileName, json) = withContext(Dispatchers.IO) {
                val allChecklists = repository.getAllChecklists()
                val allItems = repository.getAllItems()
                val allReminders = repository.getAllReminders()
                val snapshot = preferencesRepository.readAllPreferencesSnapshot()
                val builtJson = AppBackupCodec.buildAppBackupJson(
                    preferences = AppBackupPreferences(
                        isDarkMode = snapshot.themeConfig.isDarkMode,
                        useDynamicColor = snapshot.themeConfig.useDynamicColor,
                        appLanguage = snapshot.appLanguage,
                        haptics = snapshot.hapticSettings,
                        sounds = snapshot.soundSettings,
                        customPrimaryArgb = snapshot.themeConfig.customPrimaryArgb,
                        customTertiaryArgb = snapshot.themeConfig.customTertiaryArgb,
                    ),
                    globalTags = snapshot.globalTags,
                    checklists = allChecklists,
                    allItems = allItems,
                    allReminders = allReminders,
                    checklistTagPools = snapshot.checklistTagPools,
                    checklistDisplayConfigs = snapshot.checklistDisplayConfigs
                )
                AppBackupCodec.suggestBackupFileName() to builtJson
            }
            onBuilt(fileName, json)
        }
    }

    fun applyAppBackup(
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        fallbackChecklistName: String,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit
    ) {
        mutationQueue.enqueue {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val globalTagDefs = payload.globalTags.map { spec ->
                        TagDefinition(
                            name = spec.name,
                            iconKey = spec.iconKey,
                            scope = TagScope.GLOBAL
                        )
                    }
                    if (overwriteExisting) {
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
                        _filterState.value = ChecklistFilterState()
                        lastAddedTagTokenByChecklist.clear()
                        pendingDeletedChecklistSnapshots.clear()

                        val dbResult = repository.importAppBackupOverwrite(
                            payload = payload,
                            fallbackChecklistName = fallbackChecklistName
                        )

                        val checklistTagPoolMap = LinkedHashMap<Long, List<TagDefinition>>()
                        val checklistDisplayConfigMap = LinkedHashMap<Long, ChecklistDisplayConfig>()
                        for (imported in dbResult.importedChecklists) {
                            if (imported.entry.checklistTags.isNotEmpty()) {
                                checklistTagPoolMap[imported.checklistId] = imported.entry.checklistTags.map { spec ->
                                    TagDefinition(
                                        name = spec.name,
                                        iconKey = spec.iconKey,
                                        scope = TagScope.CHECKLIST
                                    )
                                }
                            }
                            val cleanDisplay = imported.entry.displayConfig.normalized()
                            if (!cleanDisplay.isDefault) {
                                checklistDisplayConfigMap[imported.checklistId] = cleanDisplay
                            }
                        }
                        preferencesRepository.applyFullBackupPreferencesAtomically(
                            backupPrefs = payload.preferences,
                            globalTags = globalTagDefs,
                            checklistTagPools = checklistTagPoolMap,
                            checklistDisplayConfigs = checklistDisplayConfigMap,
                        )

                        payload.preferences?.let { backupPrefs ->
                            val nextTheme = ThemeConfig(
                                isDarkMode = backupPrefs.isDarkMode,
                                useDynamicColor = backupPrefs.useDynamicColor,
                                customPrimaryArgb = backupPrefs.customPrimaryArgb,
                                customTertiaryArgb = backupPrefs.customTertiaryArgb,
                            )
                            _themeConfig.value = nextTheme
                            WidgetSyncManager.onThemeChanged(getApplication(), nextTheme)
                        }
                        WidgetSyncManager.notifyDataChanged(getApplication())

                        val targetChecklistId = dbResult.importedChecklists.firstOrNull()?.checklistId
                            ?: repository.getAllChecklists().firstOrNull()?.id
                        if (targetChecklistId != null) {
                            _selectedChecklistId.value = targetChecklistId
                            _pendingScrollToChecklistId.value = targetChecklistId
                        }

                        AppBackupImportOutcome(
                            checklistCount = dbResult.importedChecklists.size,
                            activeItemCount = dbResult.activeItemCount,
                            archivedItemCount = dbResult.archivedItemCount,
                            reminderCount = dbResult.reminderCount,
                            globalTagCount = globalTagDefs.size,
                            isOverwrite = true
                        )
                    } else {
                        val dbResult = repository.importAppBackupMerge(
                            payload = payload,
                            fallbackChecklistName = fallbackChecklistName
                        )
                        val addedTagPoolMap = LinkedHashMap<Long, List<TagDefinition>>()
                        val addedDisplayConfigMap = LinkedHashMap<Long, ChecklistDisplayConfig>()
                        for (imported in dbResult.importedChecklists) {
                            if (imported.entry.checklistTags.isNotEmpty()) {
                                addedTagPoolMap[imported.checklistId] = imported.entry.checklistTags.map { spec ->
                                    TagDefinition(
                                        name = spec.name,
                                        iconKey = spec.iconKey,
                                        scope = TagScope.CHECKLIST
                                    )
                                }
                            }
                            val cleanDisplay = imported.entry.displayConfig.normalized()
                            if (!cleanDisplay.isDefault) {
                                addedDisplayConfigMap[imported.checklistId] = cleanDisplay
                            }
                        }
                        preferencesRepository.applyMergedBackupPreferencesAtomically(
                            backupPrefs = if (applyPreferences) payload.preferences else null,
                            globalTagsToEnsure = globalTagDefs,
                            addedChecklistTagPools = addedTagPoolMap,
                            addedChecklistDisplayConfigs = addedDisplayConfigMap,
                        )
                        if (applyPreferences) {
                            payload.preferences?.let { backupPrefs ->
                                val nextTheme = ThemeConfig(
                                    isDarkMode = backupPrefs.isDarkMode,
                                    useDynamicColor = backupPrefs.useDynamicColor,
                                    customPrimaryArgb = backupPrefs.customPrimaryArgb,
                                    customTertiaryArgb = backupPrefs.customTertiaryArgb,
                                )
                                _themeConfig.value = nextTheme
                                WidgetSyncManager.onThemeChanged(getApplication(), nextTheme)
                            }
                        }
                        WidgetSyncManager.notifyDataChanged(getApplication())
                        val firstImportedId = dbResult.importedChecklists.firstOrNull()?.checklistId
                        if (firstImportedId != null) {
                            _selectedChecklistId.value = firstImportedId
                            _pendingScrollToChecklistId.value = firstImportedId
                        }

                        AppBackupImportOutcome(
                            checklistCount = dbResult.importedChecklists.size,
                            activeItemCount = dbResult.activeItemCount,
                            archivedItemCount = dbResult.archivedItemCount,
                            reminderCount = dbResult.reminderCount,
                            globalTagCount = globalTagDefs.size,
                            isOverwrite = false
                        )
                    }
                }
            }
            if (result.exceptionOrNull() is CancellationException) {
                throw result.exceptionOrNull()!!
            }
            onCompleted(result)
        }
    }
}
