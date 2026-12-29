package com.example.totalcheck.testutil

import com.example.totalcheck.data.liveupdate.LiveSessionStartStatus
import com.example.totalcheck.data.liveupdate.QuickAddSyncOutcome
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppPreferencesSnapshot
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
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
import com.example.totalcheck.ui.main.MainLiveUpdatePort
import com.example.totalcheck.ui.main.MainNotificationPort
import com.example.totalcheck.ui.main.MainPreferencesPort
import com.example.totalcheck.ui.main.MainRepositoryPort
import com.example.totalcheck.ui.main.MainWidgetPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeMainRepositoryPort(
    initialChecklists: List<ChecklistEntity> = emptyList(),
    initialItems: List<CheckItemEntity> = emptyList(),
    initialReminders: List<ReminderEntity> = emptyList(),
) : MainRepositoryPort {
    val checklistsFlow = MutableStateFlow(initialChecklists)
    val itemsFlow = MutableStateFlow(initialItems)
    val remindersFlow = MutableStateFlow(initialReminders)

    var lastUpsertedReminder: ReminderEntity? = null
    var onSetItemChecked: (suspend (Long, Boolean) -> Unit)? = null
    var onUpdateItemLabel: (suspend (Long, String) -> Unit)? = null
    var onReorderItems: (suspend (List<Long>) -> Unit)? = null
    var onRenameTagAcrossItems: (suspend (String, String, Long?) -> Int)? = null
    var onStripTagFromAllItems: (suspend (String, Long?) -> Map<Long, String>)? = null
    var onAppendItemsToChecklist: (suspend (Long, List<ParsedItemDraft>) -> List<Long>)? = null
    var onImportFullChecklist: (suspend (FullChecklistTransferPayload, String) -> FullChecklistImportOutcome)? = null
    var onImportAppBackupMerge: (suspend (AppBackupPayload, String) -> AppBackupDbImportResult)? = null
    var onImportAppBackupOverwrite: (suspend (AppBackupPayload, String) -> AppBackupDbImportResult)? = null
    var onHandleReminderLongPress: (suspend (Long, Long?) -> ReminderLongPressResult)? = null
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
        checklistsFlow.value = checklistsFlow.value + ChecklistEntity(
            id = nextId,
            name = name,
            sortOrder = checklistsFlow.value.size,
        )
        return nextId
    }

    override suspend fun createChecklistWithItems(name: String, items: List<ParsedItemDraft>): Long = addChecklist(name)

    override suspend fun appendItemsToChecklist(checklistId: Long, items: List<ParsedItemDraft>): List<Long> {
        recordedCalls.add("appendItems:$checklistId:${items.size}")
        onAppendItemsToChecklist?.let { return it(checklistId, items) }
        return emptyList()
    }

    override suspend fun deleteItemsByIds(itemIds: List<Long>) {
        recordedCalls.add("deleteItems:${itemIds.joinToString(",")}")
        itemsFlow.value = itemsFlow.value.filterNot { it.id in itemIds }
    }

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

    var onUpsertReminderResult: ((ReminderEntity) -> UpsertReminderResult)? = null

    override suspend fun upsertReminder(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String,
        targetDateEpochDay: Long?,
        liveUpdateEnabled: Boolean,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
    ): UpsertReminderResult {
        val saved = ReminderEntity(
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
        lastUpsertedReminder = saved
        recordedCalls.add(
            "upsertReminder:$checklistId:$itemId:$liveUpdateEnabled:$windowEndMinuteOfDay:$liveIconEmoji"
        )
        onUpsertReminderResult?.let { return it(saved) }
        return UpsertReminderResult(reminder = saved, wasRolledOverToTomorrow = false)
    }

    override suspend fun handleReminderLongPress(checklistId: Long, itemId: Long?): ReminderLongPressResult {
        recordedCalls.add("reminderLongPress:$checklistId:$itemId")
        onHandleReminderLongPress?.let { return it(checklistId, itemId) }
        return ReminderLongPressResult(ReminderLongPressOutcome.CANCELLED, null, null)
    }

    override suspend fun undoReminderLongPress(result: ReminderLongPressResult) {}

    override suspend fun deleteReminder(reminderId: Long) {
        recordedCalls.add("deleteReminder:$reminderId")
        remindersFlow.value = remindersFlow.value.filterNot { it.id == reminderId }
    }

    override suspend fun saveLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long?,
        isAlwaysOn: Boolean,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long?,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
    ): UpsertReminderResult {
        val existing = remindersFlow.value.firstOrNull {
            it.checklistId == checklistId &&
                it.itemId == itemId &&
                it.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
        }
        val nextId = existing?.id ?: ((remindersFlow.value.maxOfOrNull { it.id } ?: 0L) + 1L)
        val saved = ReminderEntity(
            id = nextId,
            checklistId = checklistId,
            itemId = itemId,
            hour = if (isAlwaysOn) 0 else hour,
            minute = if (isAlwaysOn) 0 else minute,
            repeatDaysBitmask = if (isAlwaysOn) 0 else repeatDaysBitmask,
            onlyIfUnchecked = true,
            isEnabled = true,
            scheduleKind = ReminderEntity.KIND_LIVE_UPDATE,
            targetDateEpochDay = if (isAlwaysOn) null else targetDateEpochDay,
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = if (isAlwaysOn) null else windowEndMinuteOfDay,
            liveIconEmoji = liveIconEmoji,
        )
        remindersFlow.value = remindersFlow.value.filterNot {
            it.checklistId == checklistId &&
                it.itemId == itemId &&
                it.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
        } + saved
        lastUpsertedReminder = saved
        recordedCalls.add(
            "saveLiveUpdate:$checklistId:$itemId:$isAlwaysOn:${saved.hour}:${saved.minute}:${saved.windowEndMinuteOfDay}:${saved.liveIconEmoji}",
        )
        return UpsertReminderResult(reminder = saved, wasRolledOverToTomorrow = false)
    }

    override suspend fun disableLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long?,
    ): ReminderEntity? {
        recordedCalls.add("disableLiveUpdate:$checklistId:$itemId")
        val target = remindersFlow.value.firstOrNull {
            it.checklistId == checklistId &&
                it.itemId == itemId &&
                it.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
        } ?: return null
        val disabled = target.copy(isEnabled = false, liveUpdateEnabled = false)
        remindersFlow.value = remindersFlow.value.map {
            if (it.id == target.id) disabled else it
        }
        return disabled
    }

    override suspend fun importFullChecklist(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
    ): FullChecklistImportOutcome {
        recordedCalls.add("importFullChecklist:$fallbackChecklistName")
        onImportFullChecklist?.let { return it(payload, fallbackChecklistName) }
        return FullChecklistImportOutcome(1L, fallbackChecklistName, 0, 0, 0)
    }

    override suspend fun importAppBackupMerge(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult {
        recordedCalls.add("importBackupMerge:${payload.checklists.size}")
        onImportAppBackupMerge?.let { return it(payload, fallbackChecklistName) }
        return AppBackupDbImportResult(emptyList(), 0, 0, 0)
    }

    override suspend fun importAppBackupOverwrite(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult {
        recordedCalls.add("importBackupOverwrite:${payload.checklists.size}")
        onImportAppBackupOverwrite?.let { return it(payload, fallbackChecklistName) }
        return AppBackupDbImportResult(emptyList(), 0, 0, 0)
    }
}

internal class FakeMainPreferencesPort(
    initialTheme: ThemeConfig = ThemeConfig(isDarkMode = true, useDynamicColor = false),
    initialTags: List<TagDefinition> = TagCatalog.DEFAULT_SEED_TAGS,
    initialChecklistTags: Map<Long, List<TagDefinition>> = emptyMap(),
    initialDisplayConfigs: Map<Long, ChecklistDisplayConfig> = emptyMap(),
    initialActiveLiveSessions: List<ActiveLiveSessionRecord> = emptyList(),
    initialQuickAddSettings: QuickAddNotificationSettings = QuickAddNotificationSettings(),
    initialLiveUpdateChannelMode: LiveUpdateChannelMode = LiveUpdateChannelMode.AUTO,
    initialChecklistLiveIconEmojis: Map<Long, String> = emptyMap(),
) : MainPreferencesPort {
    val themeFlow = MutableStateFlow(initialTheme)
    val languageFlow = MutableStateFlow(AppLanguage.SYSTEM)
    val hapticsFlow = MutableStateFlow(HapticSettings())
    val soundsFlow = MutableStateFlow(SoundSettings())
    val voiceFlow = MutableStateFlow(VoiceInputSettings())
    val tagPoolFlow = MutableStateFlow(initialTags)
    val checklistTagPoolsFlow = MutableStateFlow(initialChecklistTags)
    val checklistDisplayConfigsFlow = MutableStateFlow(initialDisplayConfigs)
    val activeLiveSessionsFlow = MutableStateFlow(initialActiveLiveSessions)
    val quickAddSettingsFlow = MutableStateFlow(initialQuickAddSettings)
    val liveUpdateChannelModeFlow = MutableStateFlow(initialLiveUpdateChannelMode)
    val checklistLiveIconEmojisFlow = MutableStateFlow(initialChecklistLiveIconEmojis)

    var onUpdateTagInPool: (suspend (String, TagDefinition) -> Boolean)? = null
    var onUpdateChecklistTagInPool: (suspend (Long, String, TagDefinition) -> Boolean)? = null
    var onApplyFullBackupPreferences: (
        suspend (
            AppBackupPreferences?,
            List<TagDefinition>,
            Map<Long, List<TagDefinition>>,
            Map<Long, ChecklistDisplayConfig>,
        ) -> Unit
    )? = null
    var onApplyMergedBackupPreferences: (
        suspend (
            AppBackupPreferences?,
            List<TagDefinition>,
            Map<Long, List<TagDefinition>>,
            Map<Long, ChecklistDisplayConfig>,
        ) -> Unit
    )? = null
    val recordedCalls = ArrayList<String>()

    override val themeConfig: Flow<ThemeConfig> = themeFlow
    override val appLanguage: Flow<AppLanguage> = languageFlow
    override val hapticSettings: Flow<HapticSettings> = hapticsFlow
    override val soundSettings: Flow<SoundSettings> = soundsFlow
    override val voiceInputSettings: Flow<VoiceInputSettings> = voiceFlow
    override val tagPool: Flow<List<TagDefinition>> = tagPoolFlow
    override val checklistTagPools: Flow<Map<Long, List<TagDefinition>>> = checklistTagPoolsFlow
    override val checklistDisplayConfigs: Flow<Map<Long, ChecklistDisplayConfig>> = checklistDisplayConfigsFlow
    override val activeLiveSessions: Flow<List<ActiveLiveSessionRecord>> = activeLiveSessionsFlow
    override val quickAddNotificationSettings: Flow<QuickAddNotificationSettings> = quickAddSettingsFlow
    override val liveUpdateChannelMode: Flow<LiveUpdateChannelMode> = liveUpdateChannelModeFlow
    override val checklistLiveIconEmojis: Flow<Map<Long, String>> = checklistLiveIconEmojisFlow

    override suspend fun setChecklistLiveIconEmoji(checklistId: Long, emoji: String?) {
        recordedCalls.add("checklistLiveEmoji:$checklistId:$emoji")
        val updated = checklistLiveIconEmojisFlow.value.toMutableMap()
        if (emoji.isNullOrBlank()) {
            updated.remove(checklistId)
        } else {
            updated[checklistId] = emoji
        }
        checklistLiveIconEmojisFlow.value = updated
    }

    override suspend fun setDarkMode(enabled: Boolean) { themeFlow.value = themeFlow.value.copy(isDarkMode = enabled) }
    override suspend fun setUseDynamicColor(enabled: Boolean) { themeFlow.value = themeFlow.value.copy(useDynamicColor = enabled) }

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

    override suspend fun setQuickAddNotificationSettings(enabled: Boolean, checklistId: Long) {
        recordedCalls.add("quickAdd:$enabled:$checklistId")
        quickAddSettingsFlow.value = QuickAddNotificationSettings(
            enabled = enabled,
            checklistId = if (checklistId > 0L) checklistId else -1L,
        )
    }

    override suspend fun setLiveUpdateChannelMode(mode: LiveUpdateChannelMode) {
        recordedCalls.add("liveChannelMode:${mode.storageCode}")
        liveUpdateChannelModeFlow.value = mode
    }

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
        if (tagPool.isNotEmpty()) checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + (checklistId to tagPool)
        if (displayConfig != null) checklistDisplayConfigsFlow.value = checklistDisplayConfigsFlow.value + (checklistId to displayConfig)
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

    override suspend fun ensureGlobalTagsExist(tags: List<TagDefinition>) {
        val existingNames = tagPoolFlow.value.map { it.name }.toSet()
        tagPoolFlow.value = tagPoolFlow.value + tags.filterNot { it.name in existingNames }
    }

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
    ) {
        recordedCalls.add("applyFullBackupPrefs:tags=${globalTags.size}:pools=${checklistTagPools.size}")
        onApplyFullBackupPreferences?.let {
            it(backupPrefs, globalTags, checklistTagPools, checklistDisplayConfigs)
            return
        }
        tagPoolFlow.value = globalTags
        checklistTagPoolsFlow.value = checklistTagPools
        checklistDisplayConfigsFlow.value = checklistDisplayConfigs
    }

    override suspend fun applyMergedBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTagsToEnsure: List<TagDefinition>,
        addedChecklistTagPools: Map<Long, List<TagDefinition>>,
        addedChecklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) {
        recordedCalls.add("applyMergedBackupPrefs:hasPrefs=${backupPrefs != null}:tags=${globalTagsToEnsure.size}")
        onApplyMergedBackupPreferences?.let {
            it(backupPrefs, globalTagsToEnsure, addedChecklistTagPools, addedChecklistDisplayConfigs)
            return
        }
        ensureGlobalTagsExist(globalTagsToEnsure)
        checklistTagPoolsFlow.value = checklistTagPoolsFlow.value + addedChecklistTagPools
        checklistDisplayConfigsFlow.value = checklistDisplayConfigsFlow.value + addedChecklistDisplayConfigs
    }
}

internal class FakeMainWidgetPort : MainWidgetPort {
    val themeChanges = ArrayList<ThemeConfig>()
    var dataChangeCount = 0

    override fun onThemeChanged(newThemeConfig: ThemeConfig) { themeChanges.add(newThemeConfig) }
    override fun notifyDataChanged() { dataChangeCount += 1 }
}

internal class FakeMainNotificationPort : MainNotificationPort {
    var nextResult = true
    override suspend fun sendTestReminderNotification(previewEntity: ReminderEntity): Boolean = nextResult
}

internal class FakeMainLiveUpdatePort : MainLiveUpdatePort {
    val startedSessions = ArrayList<Pair<Long, Long>>()
    val startedSessionEmojis = ArrayList<Pair<Long, String?>>()
    val updatedChecklistEmojis = ArrayList<Pair<Long, String?>>()
    val stoppedChecklistIds = ArrayList<Long>()
    val stoppedTargets = ArrayList<Pair<Long, Long?>>()
    val evaluatedReminders = ArrayList<ReminderEntity>()
    var syncActiveSessionsCount = 0
    var syncActiveSessionsSilentCount = 0
    var syncQuickAddCount = 0
    var nextStartStatus: LiveSessionStartStatus = LiveSessionStartStatus.STARTED
    var nextEvaluateStatus: LiveSessionStartStatus = LiveSessionStartStatus.STARTED
    var nextStopResult: Boolean = true
    var nextUpdateEmojiResult: Boolean = true
    var nextQuickAddOutcome: QuickAddSyncOutcome = QuickAddSyncOutcome(
        isActive = true,
        boundChecklistId = 1L,
        didFallbackChecklist = false,
        didAutoDisable = false,
    )

    override suspend fun startManualSession(
        checklistId: Long,
        durationMinutes: Long,
        iconEmoji: String?,
    ): LiveSessionStartStatus {
        startedSessions.add(checklistId to durationMinutes)
        startedSessionEmojis.add(checklistId to iconEmoji)
        return nextStartStatus
    }

    override suspend fun stopSession(checklistId: Long, itemId: Long?): Boolean {
        stoppedTargets.add(checklistId to itemId)
        if (itemId == null) {
            stoppedChecklistIds.add(checklistId)
        }
        return nextStopResult
    }

    override suspend fun evaluateAndStartIfInWindow(reminder: ReminderEntity): LiveSessionStartStatus {
        evaluatedReminders.add(reminder)
        return nextEvaluateStatus
    }

    override suspend fun updateChecklistLiveIconEmoji(
        checklistId: Long,
        iconEmoji: String?,
    ): Boolean {
        updatedChecklistEmojis.add(checklistId to iconEmoji)
        return nextUpdateEmojiResult
    }

    override suspend fun syncActiveSessionsNow() {
        syncActiveSessionsCount += 1
    }

    override suspend fun syncActiveSessionsSilent() {
        syncActiveSessionsSilentCount += 1
    }

    override suspend fun syncQuickAddNotificationNow(): QuickAddSyncOutcome {
        syncQuickAddCount += 1
        return nextQuickAddOutcome
    }
}
