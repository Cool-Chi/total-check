package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppPreferencesSnapshot
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.repository.AppBackupDbImportResult
import com.example.totalcheck.data.repository.DeletedChecklistDbSnapshot
import com.example.totalcheck.data.repository.FullChecklistImportOutcome
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import com.example.totalcheck.data.repository.ReminderLongPressOutcome
import com.example.totalcheck.data.repository.ReminderLongPressResult
import com.example.totalcheck.data.repository.UpsertReminderResult
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM coroutine tests covering [SerialMutationQueue], [OptimisticOverlayStore],
 * [SmartTimeInputState], [ChecklistFilterState], [TagFilterCoordinator], and [MainViewModel]
 * state slices with deterministic virtual time (`kotlinx-coroutines-test`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelAndStateTest {

    private class FakeMainRepositoryPort(
        initialChecklists: List<ChecklistEntity> = emptyList(),
        initialItems: List<CheckItemEntity> = emptyList(),
        initialReminders: List<ReminderEntity> = emptyList(),
    ) : MainRepositoryPort {
        val checklistsFlow = MutableStateFlow(initialChecklists)
        val itemsFlow = MutableStateFlow(initialItems)
        val remindersFlow = MutableStateFlow(initialReminders)

        var onSetItemChecked: (suspend (Long, Boolean) -> Unit)? = null
        var onUpdateItemLabel: (suspend (Long, String) -> Unit)? = null
        var onReorderItems: (suspend (List<Long>) -> Unit)? = null
        var onRenameTagAcrossItems: (suspend (String, String, Long?) -> Int)? = null
        var onStripTagFromAllItems: (suspend (String, Long?) -> Map<Long, String>)? = null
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

        override suspend fun seedInitialDataIfNeeded() {
            recordedCalls.add("seed")
        }

        override suspend fun addChecklist(name: String): Long {
            val nextId = (checklistsFlow.value.maxOfOrNull { it.id } ?: 0L) + 1L
            checklistsFlow.value = checklistsFlow.value + ChecklistEntity(id = nextId, name = name, sortOrder = checklistsFlow.value.size)
            return nextId
        }

        override suspend fun createChecklistWithItems(name: String, items: List<ParsedItemDraft>): Long = addChecklist(name)
        override suspend fun appendItemsToChecklist(checklistId: Long, items: List<ParsedItemDraft>): List<Long> = emptyList()
        override suspend fun deleteItemsByIds(itemIds: List<Long>) {}
        override suspend fun renameChecklist(id: Long, newName: String) {
            checklistsFlow.value = checklistsFlow.value.map { if (it.id == id) it.copy(name = newName) else it }
        }

        override suspend fun deleteChecklistWithSnapshot(checklist: ChecklistEntity): DeletedChecklistDbSnapshot {
            recordedCalls.add("deleteChecklist:${checklist.id}")
            val listItems = itemsFlow.value.filter { it.checklistId == checklist.id }
            val listReminders = remindersFlow.value.filter { it.checklistId == checklist.id }
            checklistsFlow.value = checklistsFlow.value.filterNot { it.id == checklist.id }
            itemsFlow.value = itemsFlow.value.filterNot { it.checklistId == checklist.id }
            remindersFlow.value = remindersFlow.value.filterNot { it.checklistId == checklist.id }
            return DeletedChecklistDbSnapshot(checklist, listItems, listReminders)
        }

        override suspend fun restoreChecklistWithSnapshot(snapshot: DeletedChecklistDbSnapshot) {
            recordedCalls.add("restoreChecklist:${snapshot.checklist.id}")
            checklistsFlow.value = (checklistsFlow.value + snapshot.checklist).sortedBy { it.sortOrder }
            itemsFlow.value = itemsFlow.value + snapshot.items
            remindersFlow.value = remindersFlow.value + snapshot.reminders
        }

        override suspend fun reorderChecklists(orderedIds: List<Long>, currentChecklists: List<ChecklistEntity>) {}
        override suspend fun addItem(checklistId: Long, label: String): Long = 0L

        override suspend fun updateItemTags(itemId: Long, serializedTags: String) {
            recordedCalls.add("tags:$itemId:$serializedTags")
            itemsFlow.value = itemsFlow.value.map {
                if (it.id == itemId) it.copy(tags = serializedTags) else it
            }
        }

        override suspend fun stripTagFromAllItems(tagToken: String, checklistId: Long?): Map<Long, String> {
            recordedCalls.add("stripTag:$tagToken:$checklistId")
            onStripTagFromAllItems?.let { return it(tagToken, checklistId) }
            val prev = LinkedHashMap<Long, String>()
            itemsFlow.value = itemsFlow.value.map { item ->
                if (checklistId != null && item.checklistId != checklistId) return@map item
                val parsed = TagCatalog.parseItemTags(item.tags)
                if (tagToken in parsed) {
                    prev[item.id] = item.tags
                    item.copy(tags = TagCatalog.serializeItemTags(parsed.filterNot { it == tagToken }))
                } else {
                    item
                }
            }
            return prev
        }

        override suspend fun renameTagAcrossItems(oldTagToken: String, newTagToken: String, checklistId: Long?): Int {
            recordedCalls.add("renameTag:$oldTagToken->$newTagToken:$checklistId")
            onRenameTagAcrossItems?.let { return it(oldTagToken, newTagToken, checklistId) }
            var count = 0
            itemsFlow.value = itemsFlow.value.map { item ->
                if (checklistId != null && item.checklistId != checklistId) return@map item
                val parsed = TagCatalog.parseItemTags(item.tags)
                if (oldTagToken in parsed) {
                    count++
                    val next = TagCatalog.serializeItemTags(parsed.map { if (it == oldTagToken) newTagToken else it }.distinct())
                    item.copy(tags = next)
                } else {
                    item
                }
            }
            return count
        }

        override suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>) {
            recordedCalls.add("restoreTags:${previousTagsByItemId.size}")
            itemsFlow.value = itemsFlow.value.map { item ->
                previousTagsByItemId[item.id]?.let { item.copy(tags = it) } ?: item
            }
        }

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
        ): UpsertReminderResult = UpsertReminderResult(
            reminder = ReminderEntity(
                checklistId = checklistId,
                itemId = itemId,
                hour = hour,
                minute = minute,
                repeatDaysBitmask = repeatDaysBitmask,
                onlyIfUnchecked = onlyIfUnchecked,
                scheduleKind = scheduleKind,
                targetDateEpochDay = targetDateEpochDay,
            ),
            wasRolledOverToTomorrow = false,
        )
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

    private class FakeMainPreferencesPort(
        initialTheme: ThemeConfig = ThemeConfig(isDarkMode = true, useDynamicColor = false),
        initialTags: List<TagDefinition> = TagCatalog.DEFAULT_SEED_TAGS,
        initialChecklistTags: Map<Long, List<TagDefinition>> = emptyMap(),
        initialDisplayConfigs: Map<Long, ChecklistDisplayConfig> = emptyMap(),
    ) : MainPreferencesPort {
        val themeFlow = MutableStateFlow(initialTheme)
        val languageFlow = MutableStateFlow(AppLanguage.SYSTEM)
        val hapticsFlow = MutableStateFlow(HapticSettings())
        val soundsFlow = MutableStateFlow(SoundSettings())
        val voiceFlow = MutableStateFlow(VoiceInputSettings())
        val tagPoolFlow = MutableStateFlow(initialTags)
        val checklistTagPoolsFlow = MutableStateFlow(initialChecklistTags)
        val checklistDisplayConfigsFlow = MutableStateFlow(initialDisplayConfigs)

        var onUpdateTagInPool: (suspend (String, TagDefinition) -> Boolean)? = null
        var onUpdateChecklistTagInPool: (suspend (Long, String, TagDefinition) -> Boolean)? = null
        val recordedCalls = ArrayList<String>()

        override val themeConfig: Flow<ThemeConfig> = themeFlow
        override val appLanguage: Flow<AppLanguage> = languageFlow
        override val hapticSettings: Flow<HapticSettings> = hapticsFlow
        override val soundSettings: Flow<SoundSettings> = soundsFlow
        override val voiceInputSettings: Flow<VoiceInputSettings> = voiceFlow
        override val tagPool: Flow<List<TagDefinition>> = tagPoolFlow
        override val checklistTagPools: Flow<Map<Long, List<TagDefinition>>> = checklistTagPoolsFlow
        override val checklistDisplayConfigs: Flow<Map<Long, ChecklistDisplayConfig>> = checklistDisplayConfigsFlow

        override suspend fun setDarkMode(enabled: Boolean) {
            themeFlow.value = themeFlow.value.copy(isDarkMode = enabled)
        }

        override suspend fun setUseDynamicColor(enabled: Boolean) {
            themeFlow.value = themeFlow.value.copy(useDynamicColor = enabled)
        }

        override suspend fun setCustomThemeColors(
            customPrimaryArgb: Int?,
            customTertiaryArgb: Int?,
            disableDynamicColor: Boolean,
        ) {
            recordedCalls.add("customColors:$customPrimaryArgb:$customTertiaryArgb:$disableDynamicColor")
            themeFlow.value = themeFlow.value.copy(
                useDynamicColor = if (disableDynamicColor) false else themeFlow.value.useDynamicColor,
                customPrimaryArgb = customPrimaryArgb,
                customTertiaryArgb = customTertiaryArgb,
            )
        }

        override suspend fun setAppLanguage(language: AppLanguage) { languageFlow.value = language }
        override suspend fun setHapticsMasterEnabled(enabled: Boolean) { hapticsFlow.value = hapticsFlow.value.copy(masterEnabled = enabled) }
        override suspend fun setHapticsUiClicksEnabled(enabled: Boolean) { hapticsFlow.value = hapticsFlow.value.copy(uiClicksEnabled = enabled) }
        override suspend fun setHapticsListAndDragEnabled(enabled: Boolean) { hapticsFlow.value = hapticsFlow.value.copy(listAndDragEnabled = enabled) }
        override suspend fun setHapticsHoldAndWheelEnabled(enabled: Boolean) { hapticsFlow.value = hapticsFlow.value.copy(holdAndWheelEnabled = enabled) }
        override suspend fun setSoundsMasterEnabled(enabled: Boolean) { soundsFlow.value = soundsFlow.value.copy(masterEnabled = enabled) }
        override suspend fun setSoundsUiClicksEnabled(enabled: Boolean) { soundsFlow.value = soundsFlow.value.copy(uiClicksEnabled = enabled) }
        override suspend fun setSoundsListAndDragEnabled(enabled: Boolean) { soundsFlow.value = soundsFlow.value.copy(listAndDragEnabled = enabled) }
        override suspend fun setSoundsHoldAndWheelEnabled(enabled: Boolean) { soundsFlow.value = soundsFlow.value.copy(holdAndWheelEnabled = enabled) }
        override suspend fun setVoiceInputMode(mode: VoiceInputMode) { voiceFlow.value = voiceFlow.value.copy(mode = mode) }
        override suspend fun setVoicePreferredService(componentFlattened: String?) { voiceFlow.value = voiceFlow.value.copy(preferredServiceComponent = componentFlattened) }

        override suspend fun removeChecklistPreferencesAndReturn(checklistId: Long): Pair<List<TagDefinition>, ChecklistDisplayConfig?> {
            val tags = checklistTagPoolsFlow.value[checklistId].orEmpty()
            val cfg = checklistDisplayConfigsFlow.value[checklistId]
            checklistTagPoolsFlow.value = checklistTagPoolsFlow.value - checklistId
            checklistDisplayConfigsFlow.value = checklistDisplayConfigsFlow.value - checklistId
            return tags to cfg
        }

        override suspend fun restoreChecklistPreferences(
            checklistId: Long,
            tagPool: List<TagDefinition>,
            displayConfig: ChecklistDisplayConfig?,
        ) {
            if (tagPool.isNotEmpty()) {
                checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to tagPool)
            }
            if (displayConfig != null) {
                checklistDisplayConfigsFlow.value = checklistDisplayConfigsFlow.value + (checklistId to displayConfig)
            }
        }

        override suspend fun setChecklistDisplayConfig(checklistId: Long, config: ChecklistDisplayConfig) {
            checklistDisplayConfigsFlow.value = checklistDisplayConfigsFlow.value + (checklistId to config)
        }

        override suspend fun updateChecklistQuickInputPlaceholder(checklistId: Long, placeholder: String) {}
        override suspend fun addOrUpdateTag(tag: TagDefinition) {
            tagPoolFlow.value = tagPoolFlow.value.filterNot { it.name == tag.name } + tag
        }

        override suspend fun addOrUpdateChecklistTag(checklistId: Long, tag: TagDefinition) {
            val existing = checklistTagPoolsFlow.value[checklistId].orEmpty().filterNot { it.name == tag.name }
            checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to (existing + tag))
        }

        override suspend fun updateTagInPool(originalName: String, updatedTag: TagDefinition): Boolean {
            recordedCalls.add("updateTagPool:$originalName->${updatedTag.name}")
            onUpdateTagInPool?.let { return it(originalName, updatedTag) }
            val current = tagPoolFlow.value
            if (updatedTag.name != originalName && current.any { it.name == updatedTag.name }) return false
            tagPoolFlow.value = current.map { if (it.name == originalName) updatedTag else it }
            return true
        }

        override suspend fun updateChecklistTagInPool(checklistId: Long, originalName: String, updatedTag: TagDefinition): Boolean {
            recordedCalls.add("updateChecklistTagPool:$checklistId:$originalName->${updatedTag.name}")
            onUpdateChecklistTagInPool?.let { return it(checklistId, originalName, updatedTag) }
            val current = checklistTagPoolsFlow.value[checklistId].orEmpty()
            if (updatedTag.name != originalName && current.any { it.name == updatedTag.name }) return false
            checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to current.map { if (it.name == originalName) updatedTag else it })
            return true
        }

        override suspend fun removeTag(tagName: String): Pair<TagDefinition?, Int> {
            val idx = tagPoolFlow.value.indexOfFirst { it.name == tagName }
            if (idx < 0) return null to -1
            val removed = tagPoolFlow.value[idx]
            tagPoolFlow.value = tagPoolFlow.value.filterNot { it.name == tagName }
            return removed to idx
        }

        override suspend fun removeChecklistTag(checklistId: Long, tagName: String): Pair<TagDefinition?, Int> {
            val list = checklistTagPoolsFlow.value[checklistId].orEmpty()
            val idx = list.indexOfFirst { it.name == tagName }
            if (idx < 0) return null to -1
            val removed = list[idx]
            checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to list.filterNot { it.name == tagName })
            return removed to idx
        }

        override suspend fun insertTagAt(tag: TagDefinition, index: Int) {
            val next = tagPoolFlow.value.filterNot { it.name == tag.name }.toMutableList()
            next.add(index.coerceIn(0, next.size), tag)
            tagPoolFlow.value = next
        }

        override suspend fun insertChecklistTagAt(checklistId: Long, tag: TagDefinition, index: Int) {
            val next = checklistTagPoolsFlow.value[checklistId].orEmpty().filterNot { it.name == tag.name }.toMutableList()
            next.add(index.coerceIn(0, next.size), tag)
            checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to next)
        }

        override suspend fun setChecklistTagPool(checklistId: Long, tags: List<TagDefinition>) {
            checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to tags)
        }

        override suspend fun ensureGlobalTagsExist(tags: List<TagDefinition>) {}

        override suspend fun readAllPreferencesSnapshot(): AppPreferencesSnapshot = AppPreferencesSnapshot(
            themeConfig = themeFlow.value,
            appLanguage = languageFlow.value,
            hapticSettings = hapticsFlow.value,
            soundSettings = soundsFlow.value,
            globalTags = tagPoolFlow.value,
            checklistTagPools = checklistTagPoolsFlow.value,
            checklistDisplayConfigs = checklistDisplayConfigsFlow.value,
        )

        override suspend fun applyFullBackupPreferencesAtomically(
            backupPrefs: AppBackupPreferences?,
            globalTags: List<TagDefinition>,
            checklistTagPools: Map<Long, List<TagDefinition>>,
            checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
        ) {}

        override suspend fun applyMergedBackupPreferencesAtomically(
            backupPrefs: AppBackupPreferences?,
            globalTagsToEnsure: List<TagDefinition>,
            addedChecklistTagPools: Map<Long, List<TagDefinition>>,
            addedChecklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
        ) {}
    }

    private class FakeMainWidgetPort : MainWidgetPort {
        val themeChanges = ArrayList<ThemeConfig>()
        var dataChangeCount = 0

        override fun onThemeChanged(newThemeConfig: ThemeConfig) {
            themeChanges.add(newThemeConfig)
        }

        override fun notifyDataChanged() {
            dataChangeCount += 1
        }
    }

    private class FakeMainNotificationPort : MainNotificationPort {
        var nextResult = true
        override suspend fun sendTestReminderNotification(previewEntity: ReminderEntity): Boolean = nextResult
    }

    // ---- Migrated tests from MainScreenViewModelTest & OptimisticOverlayStoreTest ----

    @Test
    fun serialMutationQueue_executesFifoAndIsolatesTaskFailuresWithRollback() = runTest {
        val queue = SerialMutationQueue(this)
        val trace = CopyOnWriteArrayList<String>()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var optimisticState = "initial"

        queue.enqueue {
            trace.add("task1_start")
            firstStarted.complete(Unit)
            releaseFirst.await()
            optimisticState = "task1_committed"
            trace.add("task1_done")
        }

        queue.enqueue {
            trace.add("task2_start")
            val before = optimisticState
            optimisticState = "task2_optimistic"
            val result = runCatching { throw IllegalStateException("Simulated persistence failure") }
            if (result.isFailure) {
                optimisticState = before
                trace.add("task2_rolled_back")
                throw result.exceptionOrNull()!!
            }
        }

        queue.enqueue {
            trace.add("task3_start:$optimisticState")
            optimisticState = "task3_committed"
            trace.add("task3_done")
        }

        firstStarted.await()
        releaseFirst.complete(Unit)
        queue.closeAndJoin()

        assertEquals("task3_committed", optimisticState)
        assertEquals(
            listOf(
                "task1_start",
                "task1_done",
                "task2_start",
                "task2_rolled_back",
                "task3_start:task1_committed",
                "task3_done"
            ),
            trace.toList()
        )
    }

    @Test
    fun toggleItemChecked_rollsBackToDbStateWhenPersistenceFails() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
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

        val store = OptimisticOverlayStore(
            scope = backgroundScope,
            repository = repo,
            defaultDispatcher = dispatcher,
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()
        assertEquals(10L, store.itemsByChecklist.value[1L]?.firstOrNull()?.id)

        store.toggleItemChecked(item)
        runCurrent()
        assertTrue(store.itemsByChecklist.value[1L]!!.first().isChecked)

        gate.complete(Unit)
        store.closeAndJoin()
        advanceUntilIdle()
        assertFalse(store.itemsByChecklist.value[1L]!!.first().isChecked)
    }

    @Test
    fun rapidMutations_olderFailureDoesNotClobberNewerInFlightMutation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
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

        val store = OptimisticOverlayStore(
            scope = backgroundScope,
            repository = repo,
            defaultDispatcher = dispatcher,
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()

        store.renameItem(20L, "FirstFail")
        store.renameItem(20L, "SecondWin")
        runCurrent()
        assertEquals("SecondWin", store.itemsByChecklist.value[1L]!!.first().label)

        firstGate.complete(Unit)
        store.closeAndJoin()
        advanceUntilIdle()

        assertEquals(listOf("label:20:FirstFail", "label:20:SecondWin"), repo.recordedCalls)
        assertEquals("SecondWin", store.itemsByChecklist.value[1L]!!.first().label)
    }

    @Test
    fun reorderChecklistItems_appliesOptimisticallyAndPrunesWhenDbCatchesUp() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val items = listOf(
            CheckItemEntity(id = 1L, checklistId = 5L, label = "A", sortOrder = 0),
            CheckItemEntity(id = 2L, checklistId = 5L, label = "B", sortOrder = 1),
            CheckItemEntity(id = 3L, checklistId = 5L, label = "C", sortOrder = 2),
        )
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 5L, name = "Pack", sortOrder = 0)),
            initialItems = items,
        )

        val store = OptimisticOverlayStore(
            scope = backgroundScope,
            repository = repo,
            defaultDispatcher = dispatcher,
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L, 3L), store.itemsByChecklist.value[5L]?.map { it.id })

        store.reorderChecklistItems(
            checklistId = 5L,
            reorderedVisibleIds = listOf(3L, 1L, 2L),
            isFiltered = false,
        )
        runCurrent()
        assertEquals(listOf(3L, 1L, 2L), store.itemsByChecklist.value[5L]?.map { it.id })

        store.closeAndJoin()
        advanceUntilIdle()

        assertEquals(listOf("reorder:3,1,2"), repo.recordedCalls)
        assertEquals(listOf(3L, 1L, 2L), repo.itemsFlow.value.map { it.id })
    }

    // ---- SmartTimeInputState (4-slot direct entry) tests ----

    @Test
    fun smartTimeInput_autoPadsSingleHourDigitGreaterThanTwoAndSingleMinuteDigitGreaterThanFive() {
        var state = SmartTimeInputState()
        val (s1, rej1) = applySmartDigit(state, '7')
        assertFalse(rej1)
        assertEquals(2, s1.activeSlotIndex)
        assertTrue(s1.slots[0].isAutoZero)
        assertEquals('0', s1.slots[0].digit)
        assertEquals('7', s1.slots[1].digit)

        val (s2, rej2) = applySmartDigit(s1, '8')
        assertFalse(rej2)
        assertTrue(s2.isComplete)
        assertTrue(s2.slots[2].isAutoZero)
        assertEquals('0', s2.slots[2].digit)
        assertEquals('8', s2.slots[3].digit)
        assertEquals(7 to 8, resolveSmartTime(s2))
    }

    @Test
    fun smartTimeInput_rejectsInvalidHour24To29AndAccepts20To23() {
        val (s1, _) = applySmartDigit(SmartTimeInputState(), '2')
        assertEquals(1, s1.activeSlotIndex)

        for (invalid in '4'..'9') {
            val (next, rejected) = applySmartDigit(s1, invalid)
            assertTrue("Expected digit $invalid after '2' to be rejected", rejected)
            assertEquals(s1, next)
        }

        val (s2, rej2) = applySmartDigit(s1, '3')
        assertFalse(rej2)
        val (s3, rej3) = applySmartDigit(s2, '5')
        assertFalse(rej3)
        val (s4, rej4) = applySmartDigit(s3, '9')
        assertFalse(rej4)
        assertTrue(s4.isComplete)
        assertEquals(23 to 59, resolveSmartTime(s4))

        // Non-digit or extra input past slot 4 is safely ignored without rejection flag
        val (ignored, rejIgnored) = applySmartDigit(s4, '1')
        assertFalse(rejIgnored)
        assertEquals(s4, ignored)
    }

    @Test
    fun smartTimeInput_backspaceClearsAutoZeroPairsAndNormalSlotsCleanly() {
        // Auto-zero hour (07) + auto-zero minute (09)
        var state = SmartTimeInputState()
        state = applySmartDigit(state, '7').first
        state = applySmartDigit(state, '9').first
        assertEquals(4, state.activeSlotIndex)

        // First backspace clears both auto-zero minute slots back to index 2
        state = applySmartBackspace(state)
        assertEquals(2, state.activeSlotIndex)
        assertNull(state.slots[2].digit)
        assertNull(state.slots[3].digit)

        // Second backspace clears both auto-zero hour slots back to index 0
        state = applySmartBackspace(state)
        assertEquals(0, state.activeSlotIndex)
        assertFalse(state.hasAnyDigit)

        // Normal 4-digit entry 14:35 backspaces one slot at a time
        var manual = SmartTimeInputState()
        for (ch in "1435") manual = applySmartDigit(manual, ch).first
        assertEquals(14 to 35, resolveSmartTime(manual))
        manual = applySmartBackspace(manual)
        assertEquals(3, manual.activeSlotIndex)
        assertEquals(14 to 30, resolveSmartTime(manual))
        manual = applySmartBackspace(manual)
        assertEquals(2, manual.activeSlotIndex)
        assertEquals(14 to 0, resolveSmartTime(manual))
    }

    @Test
    fun smartTimeInput_resolveSmartTimeHandlesEmptyAndPartialInputs() {
        assertNull(resolveSmartTime(SmartTimeInputState()))

        val oneHourDigit = applySmartDigit(SmartTimeInputState(), '2').first
        assertEquals(2 to 0, resolveSmartTime(oneHourDigit))

        val twoHourOneMinute = applySmartDigit(
            applySmartDigit(oneHourDigit, '1').first,
            '4',
        ).first
        assertEquals(21 to 40, resolveSmartTime(twoHourOneMinute))
    }

    // ---- ChecklistFilterState tests ----

    @Test
    fun checklistFilterState_isolatesChecklistScopedTagsAndHonorsStagingAndArchived() {
        val checklistToken = TagCatalog.encodeTagToken("電池", TagScope.CHECKLIST)
        val filterForList1 = ChecklistFilterState(
            showUncheckedOnly = false,
            selectedTags = setOf(checklistToken),
            selectedTagChecklistId = 1L,
        )
        val itemOnList1 = CheckItemEntity(id = 10L, checklistId = 1L, label = "AA 電池", tags = checklistToken)
        val itemOnList2 = CheckItemEntity(id = 20L, checklistId = 2L, label = "AA 電池", tags = checklistToken)

        assertTrue(filterForList1.isActiveForChecklist(1L))
        assertFalse(filterForList1.isActiveForChecklist(2L))
        assertTrue(filterForList1.matches(itemOnList1))
        assertTrue(filterForList1.matches(itemOnList2))

        // Archived items never match, while stagingCheckedIds keeps freshly checked items visible during grace window
        val checkedItem = CheckItemEntity(id = 30L, checklistId = 1L, label = "鑰匙", isChecked = true)
        val archivedItem = CheckItemEntity(id = 31L, checklistId = 1L, label = "舊票", isChecked = false, isArchived = true)
        val uncheckedOnly = ChecklistFilterState(showUncheckedOnly = true)
        assertFalse(uncheckedOnly.matches(checkedItem))
        assertTrue(uncheckedOnly.matches(checkedItem, stagingCheckedIds = setOf(30L)))
        assertFalse(uncheckedOnly.matches(archivedItem))
    }

    @Test
    fun checklistFilterState_combinesSearchQueryCategoriesAndGlobalTagsCaseInsensitively() {
        val filter = ChecklistFilterState(
            showUncheckedOnly = true,
            selectedCategories = setOf("tech"),
            selectedTags = setOf("重要"),
            searchQuery = "  usb  ",
        )
        val match = CheckItemEntity(
            id = 1L,
            checklistId = 1L,
            label = "USB-C Charger",
            isChecked = false,
            category = "tech",
            tags = "重要,#list:出差",
        )
        val wrongQuery = match.copy(id = 2L, label = "Lightning Cable")
        val wrongCategory = match.copy(id = 3L, category = "clothing")
        val wrongTag = match.copy(id = 4L, tags = "#list:出差")

        assertTrue(filter.isActive)
        assertTrue(filter.matches(match))
        assertFalse(filter.matches(wrongQuery))
        assertFalse(filter.matches(wrongCategory))
        assertFalse(filter.matches(wrongTag))
    }

    // ---- TagFilterCoordinator tests ----

    @Test
    fun tagFilterCoordinator_updateTagInPoolRollsBackWhenPreferencesRejectsOrThrows() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val originalTag = TagDefinition("重要", "star", TagScope.GLOBAL)
        val item = CheckItemEntity(id = 1L, checklistId = 1L, label = "Passport", tags = "重要")
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Trip", sortOrder = 0)),
            initialItems = listOf(item),
        )
        val prefs = FakeMainPreferencesPort(initialTags = listOf(originalTag))
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val coordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            selectedChecklistIdProvider = { 1L },
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()
        coordinator.selectFilterTag("重要")

        // Case 1: Preferences returns false (race-condition duplicate) -> optimistic filter & item tags roll back
        prefs.onUpdateTagInPool = { _, _ -> false }
        var outcome1: MainViewModel.UpdateTagOutcome? = null
        coordinator.updateTagInPool(originalTag, newName = "必帶", newIconKey = "bolt") { outcome1 = it }
        advanceUntilIdle()
        assertEquals(MainViewModel.UpdateTagOutcome.DuplicateName, outcome1)
        assertEquals(setOf("重要"), coordinator.filterState.value.selectedTags)
        assertEquals("重要", store.itemsByChecklist.value[1L]!!.first().tags)

        // Case 2: Preferences throws IOException -> rolls back cleanly to NoChange
        prefs.onUpdateTagInPool = { _, _ -> throw IllegalStateException("datastore write failed") }
        var outcome2: MainViewModel.UpdateTagOutcome? = null
        coordinator.updateTagInPool(originalTag, newName = "必帶", newIconKey = "bolt") { outcome2 = it }
        advanceUntilIdle()
        assertEquals(MainViewModel.UpdateTagOutcome.NoChange, outcome2)
        assertEquals(setOf("重要"), coordinator.filterState.value.selectedTags)
        assertEquals("重要", store.itemsByChecklist.value[1L]!!.first().tags)
        store.closeAndJoin()
    }

    @Test
    fun tagFilterCoordinator_updateTagInPoolCompensatesPreferencesWhenDbRenameFails() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val originalTag = TagDefinition("重要", "star", TagScope.GLOBAL)
        val item = CheckItemEntity(id = 1L, checklistId = 1L, label = "Keys", tags = "重要")
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
            initialItems = listOf(item),
        )
        repo.onRenameTagAcrossItems = { _, _, _ -> throw IllegalStateException("sqlite locked") }
        val prefs = FakeMainPreferencesPort(initialTags = listOf(originalTag))
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val coordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            selectedChecklistIdProvider = { 1L },
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()
        coordinator.selectFilterTag("重要")

        var outcome: MainViewModel.UpdateTagOutcome? = null
        coordinator.updateTagInPool(originalTag, newName = "核心", newIconKey = "bolt") { outcome = it }
        advanceUntilIdle()

        assertEquals(MainViewModel.UpdateTagOutcome.NoChange, outcome)
        // DataStore pool compensated back to original tag name and icon
        assertEquals(listOf(originalTag), prefs.tagPoolFlow.value)
        assertEquals(setOf("重要"), coordinator.filterState.value.selectedTags)
        assertEquals("重要", store.itemsByChecklist.value[1L]!!.first().tags)
        store.closeAndJoin()
    }

    @Test
    fun tagFilterCoordinator_deleteRestoreAndQuickToggleRespectLimitAndMemory() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val tagImportant = TagDefinition("重要", "star", TagScope.GLOBAL)
        val tagLocal = TagDefinition("電池", "bolt", TagScope.CHECKLIST)
        val item = CheckItemEntity(id = 1L, checklistId = 1L, label = "Camera", tags = "")
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Gear", sortOrder = 0)),
            initialItems = listOf(item),
        )
        val prefs = FakeMainPreferencesPort(
            initialTags = listOf(tagImportant),
            initialChecklistTags = mapOf(1L to listOf(tagLocal)),
        )
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val coordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            selectedChecklistIdProvider = { 1L },
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()

        // Assign checklist tag -> becomes remembered lastAddedTagToken for checklist 1
        coordinator.updateItemTags(checklistId = 1L, itemId = 1L, previousTags = emptyList(), tags = listOf("#list:電池"))
        advanceUntilIdle()
        assertEquals("#list:電池", repo.itemsFlow.value.first().tags)

        // Quick-toggle removes remembered tag, then adds it back
        var r1: QuickTagToggleResult? = null
        coordinator.quickToggleLastAddedTag(1L, repo.itemsFlow.value.first()) { r1 = it }
        assertEquals(QuickTagToggleResult.Removed(tagLocal), r1)
        advanceUntilIdle()

        var r2: QuickTagToggleResult? = null
        coordinator.quickToggleLastAddedTag(1L, repo.itemsFlow.value.first()) { r2 = it }
        assertEquals(QuickTagToggleResult.Added(tagLocal), r2)
        advanceUntilIdle()

        // When item already has MAX_TAGS_PER_ITEM (2) different tags, quickToggle reports LimitReached
        val fullItem = repo.itemsFlow.value.first().copy(tags = "其他1,其他2")
        repo.itemsFlow.value = listOf(fullItem)
        advanceUntilIdle()
        var r3: QuickTagToggleResult? = null
        coordinator.quickToggleLastAddedTag(1L, fullItem) { r3 = it }
        assertEquals(QuickTagToggleResult.LimitReached, r3)

        // Delete active filter tag and undo restore brings back both pool entry and active filter
        repo.itemsFlow.value = listOf(item.copy(tags = "#list:電池"))
        advanceUntilIdle()
        coordinator.selectFilterTag("#list:電池", checklistId = 1L)
        var snapshot: DeletedTagSnapshot? = null
        coordinator.deleteTagFromPool(tagLocal, checklistId = 1L) { snapshot = it }
        advanceUntilIdle()
        assertTrue(coordinator.filterState.value.selectedTags.isEmpty())
        assertEquals("", repo.itemsFlow.value.first().tags)

        coordinator.restoreDeletedTag(snapshot!!)
        advanceUntilIdle()
        assertEquals(setOf("#list:電池"), coordinator.filterState.value.selectedTags)
        assertEquals("#list:電池", repo.itemsFlow.value.first().tags)
        store.closeAndJoin()
    }

    // ---- MainViewModel integration tests (virtual time, zero real wall clock) ----

    @Test
    fun mainViewModel_enforces700msStartupHoldAndPublishesAllFourStateSlices() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val checklist = ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)
                val item = CheckItemEntity(id = 10L, checklistId = 1L, label = "Wallet", sortOrder = 0)
                val reminder = ReminderEntity(id = 100L, checklistId = 1L, hour = 8, minute = 30)
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(checklist),
                    initialItems = listOf(item),
                    initialReminders = listOf(reminder),
                )
                val prefs = FakeMainPreferencesPort(initialTheme = ThemeConfig(isDarkMode = false, useDynamicColor = true))
                val widgetPort = FakeMainWidgetPort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = widgetPort,
                    notificationPort = FakeMainNotificationPort(),
                    initialLanguage = AppLanguage.ZH_HANT,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )

                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.isStartupLoading.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.checklists.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.itemsByChecklist.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.themeState.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.settingsState.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.reminderState.collect() }

                runCurrent()
                // Still holding skeleton before 700ms elapses
                assertTrue(vm.isStartupLoading.value)

                advanceTimeBy(699L)
                runCurrent()
                assertTrue(vm.isStartupLoading.value)

                advanceTimeBy(1L)
                runCurrent()
                assertFalse(vm.isStartupLoading.value)
                assertEquals(listOf(checklist), vm.checklists.value)
                assertEquals(listOf(item), vm.itemsByChecklist.value[1L])
                assertFalse(vm.themeState.value.isDarkMode)
                assertTrue(vm.themeState.value.useDynamicColor)
                assertEquals(listOf(reminder), vm.reminderState.value.reminders)
                assertEquals(TagCatalog.DEFAULT_SEED_TAGS, vm.settingsState.value.tagPool)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_updateCustomThemeColorsDisablesDynamicColorAndNotifiesWidgetImmediately() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0))
                )
                val prefs = FakeMainPreferencesPort(initialTheme = ThemeConfig(isDarkMode = true, useDynamicColor = true))
                val widgetPort = FakeMainWidgetPort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = widgetPort,
                    notificationPort = FakeMainNotificationPort(),
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.themeState.collect() }
                runCurrent()

                vm.updateCustomThemeColors(customPrimaryArgb = 0xFF10B981.toInt(), customTertiaryArgb = 0xFFF59E0B.toInt())
                runCurrent()

                val expected = ThemeConfig(
                    isDarkMode = true,
                    useDynamicColor = false,
                    customPrimaryArgb = 0xFF10B981.toInt(),
                    customTertiaryArgb = 0xFFF59E0B.toInt(),
                )
                assertEquals(expected, vm.themeState.value.themeConfig)
                assertEquals(listOf(expected), widgetPort.themeChanges)
                assertEquals(expected, prefs.themeFlow.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_deleteChecklistGuardsLastListSupportsUndoAndClearsForeignTagFilterOnSwitch() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val list1 = ChecklistEntity(id = 1L, name = "List1", sortOrder = 0)
                val list2 = ChecklistEntity(id = 2L, name = "List2", sortOrder = 1)
                val repo = FakeMainRepositoryPort(initialChecklists = listOf(list1, list2))
                val prefs = FakeMainPreferencesPort(
                    initialChecklistTags = mapOf(
                        2L to listOf(TagDefinition("專屬", "star", TagScope.CHECKLIST))
                    ),
                    initialDisplayConfigs = mapOf(2L to ChecklistDisplayConfig(uncheckedLabel = "待買")),
                )
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.checklists.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.isStartupLoading.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.filterState.collect() }
                advanceTimeBy(700L)
                runCurrent()

                // Selecting checklist 2 with a #list: filter, then switching to checklist 1 clears the foreign #list: tag
                vm.selectChecklist(2L)
                vm.selectFilterTag("#list:專屬", checklistId = 2L)
                assertEquals(setOf("#list:專屬"), vm.filterState.value.selectedTags)

                vm.selectChecklist(1L)
                assertTrue(vm.filterState.value.selectedTags.isEmpty())
                assertNull(vm.filterState.value.selectedTagChecklistId)

                // Deleting list2 succeeds and captures preferences snapshot
                var undoSnapshot: DeletedChecklistUndoSnapshot? = null
                vm.deleteChecklist(list2) { undoSnapshot = it }
                runCurrent()
                assertEquals(listOf(list1), repo.checklistsFlow.value)
                assertEquals(1, undoSnapshot!!.tagPool.size)
                assertEquals("待買", undoSnapshot.displayConfig!!.uncheckedLabel)

                // Guard: attempting to delete the last remaining checklist is blocked
                var lastDeleted = false
                vm.deleteChecklist(list1) { lastDeleted = true }
                runCurrent()
                assertFalse(lastDeleted)
                assertEquals(listOf(list1), repo.checklistsFlow.value)

                // Undo restores checklist2 along with its tag pool and display config
                vm.restoreChecklist(undoSnapshot)
                runCurrent()
                assertEquals(listOf(1L, 2L), repo.checklistsFlow.value.map { it.id })
                assertEquals(1, prefs.checklistTagPoolsFlow.value[2L]?.size)
                assertEquals("待買", prefs.checklistDisplayConfigsFlow.value[2L]?.uncheckedLabel)
                assertEquals(2L, vm.pendingScrollToChecklistId.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
