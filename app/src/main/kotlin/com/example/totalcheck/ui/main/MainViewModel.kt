package com.example.totalcheck.ui.main

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.repository.ChecklistRepository
import com.example.totalcheck.data.repository.DeletedChecklistDbSnapshot
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import com.example.totalcheck.data.repository.ReminderLongPressResult
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DeletedChecklistUndoSnapshot(
    val dbSnapshot: DeletedChecklistDbSnapshot,
    val tagPool: List<TagDefinition>,
    val displayConfig: ChecklistDisplayConfig?,
)

class MainViewModel(
    private val repository: MainRepositoryPort,
    private val preferences: MainPreferencesPort,
    private val widgetPort: MainWidgetPort,
    private val notificationPort: MainNotificationPort,
    initialLanguage: AppLanguage = AppLanguage.SYSTEM,
    defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    uptimeMillisProvider: () -> Long = { SystemClock.uptimeMillis() },
) : ViewModel() {

    sealed interface UpdateTagOutcome {
        data class Updated(val tag: TagDefinition) : UpdateTagOutcome
        data object DuplicateName : UpdateTagOutcome
        data object NoChange : UpdateTagOutcome
    }

    private val overlayStore = OptimisticOverlayStore(
        scope = viewModelScope,
        repository = repository,
        defaultDispatcher = defaultDispatcher,
    )

    val reminders: StateFlow<List<ReminderEntity>> = repository.observeAllReminders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val checklists: StateFlow<List<ChecklistEntity>> = overlayStore.checklists
    val itemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>> = overlayStore.itemsByChecklist
    val archivedItemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>> = overlayStore.archivedItemsByChecklist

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
            initialValue = true,
        )

    val useDynamicColor: StateFlow<Boolean> = themeConfig
        .map { it?.useDynamicColor ?: false }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false,
        )

    val appLanguage: StateFlow<AppLanguage> = preferences.appLanguage
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = initialLanguage,
        )

    val hapticSettings: StateFlow<HapticSettings> = preferences.hapticSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HapticSettings(),
        )

    val soundSettings: StateFlow<SoundSettings> = preferences.soundSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SoundSettings(),
        )

    val voiceInputSettings: StateFlow<VoiceInputSettings> = preferences.voiceInputSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = VoiceInputSettings(),
        )

    val tagPool: StateFlow<List<TagDefinition>> = preferences.tagPool
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TagCatalog.DEFAULT_SEED_TAGS,
        )

    val checklistTagPools: StateFlow<Map<Long, List<TagDefinition>>> = preferences.checklistTagPools
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap(),
        )

    val checklistDisplayConfigs: StateFlow<Map<Long, ChecklistDisplayConfig>> = preferences.checklistDisplayConfigs
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap(),
        )

    private val pendingDeletedChecklistSnapshots =
        ConcurrentHashMap<Long, DeletedChecklistUndoSnapshot>()

    private val tagFilterCoordinator = TagFilterCoordinator(
        scope = viewModelScope,
        overlayStore = overlayStore,
        repository = repository,
        preferences = preferences,
        tagPool = tagPool,
        checklistTagPools = checklistTagPools,
        selectedChecklistIdProvider = { _selectedChecklistId.value },
    )

    val filterState: StateFlow<ChecklistFilterState> = tagFilterCoordinator.filterState
    val showUncheckedOnly: StateFlow<Boolean> = tagFilterCoordinator.showUncheckedOnly

    private val _isStartupLoading = MutableStateFlow(true)
    val isStartupLoading: StateFlow<Boolean> = _isStartupLoading.asStateFlow()

    private val backupTransferCoordinator = BackupTransferCoordinator(
        scope = viewModelScope,
        overlayStore = overlayStore,
        repository = repository,
        preferences = preferences,
        widgetPort = widgetPort,
        ioDispatcher = ioDispatcher,
        checklists = checklists,
        itemsByChecklist = itemsByChecklist,
        archivedItemsByChecklist = archivedItemsByChecklist,
        tagPool = tagPool,
        checklistTagPools = checklistTagPools,
        reminders = reminders,
        checklistDisplayConfigs = checklistDisplayConfigs,
        onOverwriteResetState = {
            overlayStore.clearAllOptimisticState()
            tagFilterCoordinator.clearAllForOverwrite()
            pendingDeletedChecklistSnapshots.clear()
        },
        onThemeRestored = { nextTheme -> _themeConfig.value = nextTheme },
        onSelectAndScrollChecklist = { targetId ->
            _selectedChecklistId.value = targetId
            _pendingScrollToChecklistId.value = targetId
        },
    )

    // ---- Fine-grained domain StateFlow slices (coexisting with legacy flows) ----

    val workspaceState: StateFlow<MainWorkspaceState> = combine(
        combine(checklists, itemsByChecklist, archivedItemsByChecklist) { lists, active, archived ->
            Triple(lists, active, archived)
        },
        combine(selectedChecklistId, filterState, isStartupLoading) { selectedId, filter, loading ->
            Triple(selectedId, filter, loading)
        },
    ) { data, ui ->
        MainWorkspaceState(
            checklists = data.first,
            itemsByChecklist = data.second,
            archivedItemsByChecklist = data.third,
            selectedChecklistId = ui.first,
            filterState = ui.second,
            isStartupLoading = ui.third,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainWorkspaceState(),
    )

    val themeState: StateFlow<MainThemeState> = themeConfig
        .map { cfg ->
            MainThemeState(
                themeConfig = cfg,
                isDarkMode = cfg?.isDarkMode ?: true,
                useDynamicColor = cfg?.useDynamicColor ?: false,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MainThemeState(),
        )

    val settingsState: StateFlow<MainSettingsState> = combine(
        combine(appLanguage, hapticSettings, soundSettings, voiceInputSettings) { lang, haptics, sounds, voice ->
            MainSettingsState(
                appLanguage = lang,
                hapticSettings = haptics,
                soundSettings = sounds,
                voiceInputSettings = voice,
            )
        },
        combine(tagPool, checklistTagPools, checklistDisplayConfigs) { globalTags, listTags, displayConfigs ->
            Triple(globalTags, listTags, displayConfigs)
        },
    ) { base, pools ->
        base.copy(
            tagPool = pools.first,
            checklistTagPools = pools.second,
            checklistDisplayConfigs = pools.third,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainSettingsState(
            appLanguage = initialLanguage,
            tagPool = TagCatalog.DEFAULT_SEED_TAGS,
        ),
    )

    val reminderState: StateFlow<MainReminderState> = reminders
        .map { MainReminderState(reminders = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = MainReminderState(),
        )

    init {
        val startupBeginMs = uptimeMillisProvider()
        viewModelScope.launch {
            preferences.themeConfig.collect { config ->
                _themeConfig.value = config
            }
        }
        viewModelScope.launch {
            repository.seedInitialDataIfNeeded()
        }
        viewModelScope.launch {
            combine(
                _themeConfig.filterNotNull(),
                checklists.filter { it.isNotEmpty() },
            ) { _, _ -> Unit }.first()
            val elapsed = uptimeMillisProvider() - startupBeginMs
            val remainingHoldMs = (700L - elapsed).coerceAtLeast(0L)
            if (remainingHoldMs > 0L) {
                delay(remainingHoldMs)
            }
            _isStartupLoading.value = false
        }
    }

    override fun onCleared() {
        overlayStore.close()
        super.onCleared()
    }

    // ---- Checklist selection & lifecycle ----

    fun selectChecklist(checklistId: Long) {
        _selectedChecklistId.value = checklistId
        tagFilterCoordinator.clearForeignChecklistTagFilter(activeChecklistId = checklistId)
    }

    fun selectAndScrollToChecklist(checklistId: Long) {
        if (checklistId <= 0L) return
        _selectedChecklistId.value = checklistId
        _pendingScrollToChecklistId.value = checklistId
        tagFilterCoordinator.clearForeignChecklistTagFilter(activeChecklistId = checklistId)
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
        items: List<ParsedItemDraft>,
        onImported: (ChecklistEntity, Int) -> Unit = { _, _ -> },
    ) {
        val trimmedTitle = title.trim()
        val validItems = items.mapNotNull { draft ->
            val cleanLabel = draft.label.trim()
            if (cleanLabel.isEmpty()) null else draft.copy(label = cleanLabel)
        }
        if (trimmedTitle.isEmpty() || validItems.isEmpty()) return
        viewModelScope.launch {
            val newId = repository.createChecklistWithItems(name = trimmedTitle, items = validItems)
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

    fun renameChecklist(id: Long, newName: String) = overlayStore.renameChecklist(id, newName)

    fun deleteChecklist(
        checklist: ChecklistEntity,
        onDeleted: (DeletedChecklistUndoSnapshot) -> Unit = {},
    ) {
        if (checklists.value.size <= 1) return
        overlayStore.enqueueMutation {
            if (repository.getAllChecklists().size <= 1) return@enqueueMutation
            val dbSnapshot = repository.deleteChecklistWithSnapshot(checklist)
            val (removedTagPool, removedDisplayConfig) =
                preferences.removeChecklistPreferencesAndReturn(checklist.id)
            tagFilterCoordinator.onChecklistDeleted(checklist.id)
            val undoSnapshot = DeletedChecklistUndoSnapshot(
                dbSnapshot = dbSnapshot,
                tagPool = removedTagPool,
                displayConfig = removedDisplayConfig,
            )
            pendingDeletedChecklistSnapshots[checklist.id] = undoSnapshot
            onDeleted(undoSnapshot)
        }
    }

    fun restoreChecklist(snapshot: DeletedChecklistUndoSnapshot) {
        val checklistId = snapshot.dbSnapshot.checklist.id
        pendingDeletedChecklistSnapshots.remove(checklistId)
        overlayStore.enqueueMutation {
            repository.restoreChecklistWithSnapshot(snapshot.dbSnapshot)
            preferences.restoreChecklistPreferences(
                checklistId = checklistId,
                tagPool = snapshot.tagPool,
                displayConfig = snapshot.displayConfig,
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
            preferences.setChecklistDisplayConfig(checklistId, config)
            widgetPort.notifyDataChanged()
        }
    }

    fun updateChecklistQuickInputPlaceholder(checklistId: Long, placeholder: String) {
        if (checklistId <= 0L) return
        viewModelScope.launch {
            preferences.updateChecklistQuickInputPlaceholder(checklistId, placeholder)
        }
    }

    fun resetChecklistDisplayConfig(checklistId: Long) {
        if (checklistId <= 0L) return
        viewModelScope.launch {
            preferences.setChecklistDisplayConfig(checklistId, ChecklistDisplayConfig())
            widgetPort.notifyDataChanged()
        }
    }

    fun reorderChecklists(orderedIds: List<Long>) = overlayStore.reorderChecklists(orderedIds)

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

    // ---- Theme, language, haptics, sound, and voice settings ----

    fun toggleDarkMode() {
        val current = _themeConfig.value ?: return
        val next = !current.isDarkMode
        val nextConfig = current.copy(isDarkMode = next)
        _themeConfig.value = nextConfig
        widgetPort.onThemeChanged(nextConfig)
        viewModelScope.launch { preferences.setDarkMode(next) }
    }

    fun toggleDynamicColor() {
        val current = _themeConfig.value ?: return
        val next = !current.useDynamicColor
        val nextConfig = current.copy(useDynamicColor = next)
        _themeConfig.value = nextConfig
        widgetPort.onThemeChanged(nextConfig)
        viewModelScope.launch { preferences.setUseDynamicColor(next) }
    }

    fun updateCustomThemeColors(customPrimaryArgb: Int?, customTertiaryArgb: Int?) {
        val current = _themeConfig.value ?: ThemeConfig(isDarkMode = true, useDynamicColor = false)
        val nextConfig = current.copy(
            useDynamicColor = false,
            customPrimaryArgb = customPrimaryArgb,
            customTertiaryArgb = customTertiaryArgb,
        )
        _themeConfig.value = nextConfig
        widgetPort.onThemeChanged(nextConfig)
        viewModelScope.launch {
            preferences.setCustomThemeColors(
                customPrimaryArgb = customPrimaryArgb,
                customTertiaryArgb = customTertiaryArgb,
                disableDynamicColor = true,
            )
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferences.setAppLanguage(language)
            widgetPort.notifyDataChanged()
        }
    }

    fun setHapticsMasterEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setHapticsMasterEnabled(enabled) }
    }

    fun setHapticsUiClicksEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setHapticsUiClicksEnabled(enabled) }
    }

    fun setHapticsListAndDragEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setHapticsListAndDragEnabled(enabled) }
    }

    fun setHapticsHoldAndWheelEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setHapticsHoldAndWheelEnabled(enabled) }
    }

    fun setSoundsMasterEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSoundsMasterEnabled(enabled) }
    }

    fun setSoundsUiClicksEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSoundsUiClicksEnabled(enabled) }
    }

    fun setSoundsListAndDragEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSoundsListAndDragEnabled(enabled) }
    }

    fun setSoundsHoldAndWheelEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSoundsHoldAndWheelEnabled(enabled) }
    }

    fun setVoiceInputMode(mode: VoiceInputMode) {
        viewModelScope.launch { preferences.setVoiceInputMode(mode) }
    }

    fun setVoicePreferredService(componentFlattened: String?) {
        viewModelScope.launch { preferences.setVoicePreferredService(componentFlattened) }
    }

    // ---- Tag & filter delegation ----

    fun toggleFilterUncheckedOnly() = tagFilterCoordinator.toggleFilterUncheckedOnly()
    fun updateCategoryFilter(categories: Set<String>) = tagFilterCoordinator.updateCategoryFilter(categories)
    fun updateTagFilter(tags: Set<String>) = tagFilterCoordinator.updateTagFilter(tags)
    fun selectFilterTag(tagToken: String?, checklistId: Long? = null) =
        tagFilterCoordinator.selectFilterTag(tagToken, checklistId)
    fun updateSearchQueryFilter(query: String) = tagFilterCoordinator.updateSearchQueryFilter(query)
    fun clearAllFilters() = tagFilterCoordinator.clearAllFilters()

    fun createTagInPool(
        name: String,
        iconKey: String,
        scope: TagScope = TagScope.GLOBAL,
        checklistId: Long? = null,
        onCreated: (TagDefinition) -> Unit = {},
    ) = tagFilterCoordinator.createTagInPool(name, iconKey, scope, checklistId, onCreated)

    fun updateTagInPool(
        originalTag: TagDefinition,
        newName: String,
        newIconKey: String,
        checklistId: Long? = null,
        onCompleted: (UpdateTagOutcome) -> Unit = {},
    ) = tagFilterCoordinator.updateTagInPool(originalTag, newName, newIconKey, checklistId, onCompleted)

    fun deleteTagFromPool(
        tag: TagDefinition,
        checklistId: Long? = null,
        onDeleted: (DeletedTagSnapshot) -> Unit = {},
    ) = tagFilterCoordinator.deleteTagFromPool(tag, checklistId, onDeleted)

    fun restoreDeletedTag(snapshot: DeletedTagSnapshot) = tagFilterCoordinator.restoreDeletedTag(snapshot)

    fun updateItemTags(
        checklistId: Long,
        itemId: Long,
        previousTags: List<String>,
        tags: List<String>,
        onUpdated: () -> Unit = {},
    ) = tagFilterCoordinator.updateItemTags(checklistId, itemId, previousTags, tags, onUpdated)

    fun quickToggleLastAddedTag(
        checklistId: Long,
        item: CheckItemEntity,
        onResult: (QuickTagToggleResult) -> Unit,
    ) = tagFilterCoordinator.quickToggleLastAddedTag(checklistId, item, onResult)

    // ---- Item mutations & ordering ----

    fun toggleItemChecked(item: CheckItemEntity) = overlayStore.toggleItemChecked(item)
    fun addItem(checklistId: Long, label: String) = overlayStore.addItem(checklistId, label)
    fun renameItem(itemId: Long, newLabel: String) = overlayStore.renameItem(itemId, newLabel)
    fun archiveItem(item: CheckItemEntity, onArchived: (CheckItemEntity) -> Unit = {}) =
        overlayStore.archiveItem(item, onArchived)
    fun unarchiveItem(item: CheckItemEntity, onUnarchived: (CheckItemEntity) -> Unit = {}) =
        overlayStore.unarchiveItem(item, onUnarchived)
    fun deleteItem(item: CheckItemEntity, onDeleted: (CheckItemEntity) -> Unit = {}) =
        overlayStore.deleteItem(item, onDeleted)
    fun restoreItem(item: CheckItemEntity) = overlayStore.restoreItem(item)

    fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        onMigrated: (MigratedItemUndoSnapshot) -> Unit = {},
    ) {
        val allowedTargetTagTokens = (
            tagPool.value + checklistTagPools.value[targetChecklistId].orEmpty()
        ).map { it.storageToken }.toSet()
        overlayStore.migrateItem(
            item = item,
            targetChecklistId = targetChecklistId,
            updatedLabel = updatedLabel,
            allowedTargetTagTokens = allowedTargetTagTokens,
            onMigrated = onMigrated,
        )
    }

    fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) = overlayStore.undoMigrateItem(snapshot)
    fun resetChecklist(checklistId: Long, onReset: (List<Long>) -> Unit = {}) =
        overlayStore.resetChecklist(checklistId, onReset)
    fun restoreCheckedStates(itemIds: List<Long>) = overlayStore.restoreCheckedStates(itemIds)

    fun reorderChecklistItems(
        checklistId: Long,
        reorderedVisibleIds: List<Long>,
        showUncheckedOnly: Boolean,
    ) = overlayStore.reorderChecklistItems(
        checklistId = checklistId,
        reorderedVisibleIds = reorderedVisibleIds,
        isFiltered = showUncheckedOnly || filterState.value.isActive,
    )

    fun moveItemByStep(
        checklistId: Long,
        itemId: Long,
        delta: Int,
        showUncheckedOnly: Boolean,
    ) {
        val visibleItems = resolveVisibleItems(checklistId, showUncheckedOnly)
        val fromIdx = visibleItems.indexOfFirst { it.id == itemId }
        if (fromIdx < 0) return
        val toIdx = (fromIdx + delta).coerceIn(0, visibleItems.lastIndex)
        if (toIdx == fromIdx) return
        val mutableIds = visibleItems.map { it.id }.toMutableList()
        val moved = mutableIds.removeAt(fromIdx)
        mutableIds.add(toIdx, moved)
        reorderChecklistItems(checklistId, mutableIds, showUncheckedOnly)
    }

    fun moveItemToBottom(
        checklistId: Long,
        itemId: Long,
        showUncheckedOnly: Boolean,
    ) {
        val visibleItems = resolveVisibleItems(checklistId, showUncheckedOnly)
        val fromIdx = visibleItems.indexOfFirst { it.id == itemId }
        if (fromIdx < 0 || fromIdx == visibleItems.lastIndex) return
        val mutableIds = visibleItems.map { it.id }.toMutableList()
        val moved = mutableIds.removeAt(fromIdx)
        mutableIds.add(moved)
        reorderChecklistItems(checklistId, mutableIds, showUncheckedOnly)
    }

    private fun resolveVisibleItems(
        checklistId: Long,
        showUncheckedOnly: Boolean,
    ): List<CheckItemEntity> {
        val currentFullItems = itemsByChecklist.value[checklistId].orEmpty()
        val activeFilter = filterState.value
        return when {
            activeFilter.isActive -> currentFullItems.filter { activeFilter.matches(it) }
            showUncheckedOnly -> currentFullItems.filter { !it.isChecked }
            else -> currentFullItems
        }
    }

    // ---- Reminders ----

    fun saveReminder(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String = ReminderEntity.KIND_REMINDER,
        targetDateEpochDay: Long? = null,
        onSaved: (ReminderEntity, Boolean) -> Unit = { _, _ -> },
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
        onHandled: (ReminderLongPressResult) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = repository.handleReminderLongPress(checklistId = checklistId, itemId = itemId)
            onHandled(result)
        }
    }

    fun undoReminderLongPress(result: ReminderLongPressResult) {
        viewModelScope.launch { repository.undoReminderLongPress(result) }
    }

    fun deleteReminder(reminderId: Long, onDeleted: () -> Unit = {}) {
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
        onSent: (Boolean) -> Unit = {},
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
            val posted = notificationPort.sendTestReminderNotification(previewEntity)
            onSent(posted)
        }
    }

    // ---- Backup & transfer delegation ----

    fun buildChecklistTextExport(checklistId: Long): String? =
        backupTransferCoordinator.buildChecklistTextExport(checklistId)

    fun buildChecklistFullJsonExport(checklistId: Long): Pair<String, String>? =
        backupTransferCoordinator.buildChecklistFullJsonExport(checklistId)

    fun importFromClipboardText(
        targetChecklistId: Long,
        rawText: String,
        fallbackChecklistName: String,
        onCompleted: (ClipboardImportOutcome) -> Unit,
    ) = backupTransferCoordinator.importFromClipboardText(
        targetChecklistId = targetChecklistId,
        rawText = rawText,
        fallbackChecklistName = fallbackChecklistName,
        onCompleted = onCompleted,
    )

    fun undoBulkImportedItems(itemIds: List<Long>) =
        backupTransferCoordinator.undoBulkImportedItems(itemIds)

    fun buildFullAppBackupExport(onBuilt: (fileName: String, json: String) -> Unit) =
        backupTransferCoordinator.buildFullAppBackupExport(onBuilt)

    fun applyAppBackup(
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        fallbackChecklistName: String,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit,
    ) = backupTransferCoordinator.applyAppBackup(
        payload = payload,
        overwriteExisting = overwriteExisting,
        applyPreferences = applyPreferences,
        fallbackChecklistName = fallbackChecklistName,
        onCompleted = onCompleted,
    )

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = application.applicationContext
                    val database = AppDatabase.getInstance(appContext)
                    val checklistRepository = ChecklistRepository(
                        context = appContext,
                        dao = database.checklistDao(),
                        reminderDao = database.reminderDao(),
                        itemStatusLogDao = database.itemStatusLogDao(),
                        database = database,
                    )
                    val preferencesRepository = UserPreferencesRepository(appContext)
                    return MainViewModel(
                        repository = AndroidMainRepositoryPort(checklistRepository),
                        preferences = AndroidMainPreferencesPort(preferencesRepository),
                        widgetPort = AndroidMainWidgetPort(appContext),
                        notificationPort = AndroidMainNotificationPort(appContext),
                        initialLanguage = AppLanguageManager.readCachedLanguage(appContext),
                    ) as T
                }
            }
    }
}
