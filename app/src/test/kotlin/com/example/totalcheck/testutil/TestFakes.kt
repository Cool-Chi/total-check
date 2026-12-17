package com.example.totalcheck.testutil

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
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
import com.example.totalcheck.data.repository.LiveUpdateSyncPort
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import com.example.totalcheck.data.repository.ReminderLongPressOutcome
import com.example.totalcheck.data.repository.ReminderLongPressResult
import com.example.totalcheck.data.repository.ReminderPort
import com.example.totalcheck.data.repository.TransactionRunner
import com.example.totalcheck.data.repository.UpsertReminderResult
import com.example.totalcheck.data.repository.WidgetSyncPort
import com.example.totalcheck.ui.main.MainNotificationPort
import com.example.totalcheck.ui.main.MainPreferencesPort
import com.example.totalcheck.ui.main.MainRepositoryPort
import com.example.totalcheck.ui.main.MainWidgetPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Shared in-memory DAO and Port fakes for pure JVM unit tests across repository and UI layers.
 */
internal class FakeChecklistDao : ChecklistDao {
    private var nextChecklistId = 1L
    private var nextItemId = 1L
    private val checklists = LinkedHashMap<Long, ChecklistEntity>()
    private val items = LinkedHashMap<Long, CheckItemEntity>()
    private val checklistsFlow = MutableStateFlow<List<ChecklistEntity>>(emptyList())
    private val itemsFlow = MutableStateFlow<List<CheckItemEntity>>(emptyList())

    private fun emit() {
        checklistsFlow.value = checklists.values.sortedWith(compareBy<ChecklistEntity> { it.sortOrder }.thenBy { it.id })
        itemsFlow.value = items.values.sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
    }

    override fun observeAllChecklists(): Flow<List<ChecklistEntity>> = checklistsFlow
    override suspend fun getAllChecklists(): List<ChecklistEntity> = checklistsFlow.value
    override suspend fun getChecklistById(id: Long): ChecklistEntity? = checklists[id]
    override suspend fun getItemById(itemId: Long): CheckItemEntity? = items[itemId]
    override fun observeAllItems(): Flow<List<CheckItemEntity>> = itemsFlow
    override suspend fun getAllItems(): List<CheckItemEntity> = itemsFlow.value
    override fun observeItemsByChecklist(checklistId: Long): Flow<List<CheckItemEntity>> =
        itemsFlow.map { list -> list.filter { it.checklistId == checklistId } }
    override suspend fun getChecklistCount(): Int = checklists.size
    override suspend fun getMaxChecklistSortOrder(): Int? = checklists.values.maxOfOrNull { it.sortOrder }
    override suspend fun getMinItemSortOrder(checklistId: Long): Int? =
        items.values.filter { it.checklistId == checklistId }.minOfOrNull { it.sortOrder }
    override suspend fun getMaxItemSortOrder(checklistId: Long): Int? =
        items.values.filter { it.checklistId == checklistId }.maxOfOrNull { it.sortOrder }

    override suspend fun insertChecklist(checklist: ChecklistEntity): Long {
        val id = if (checklist.id == 0L) nextChecklistId++ else checklist.id
        if (id >= nextChecklistId) nextChecklistId = id + 1L
        checklists[id] = checklist.copy(id = id)
        emit()
        return id
    }

    override suspend fun updateChecklistName(id: Long, newName: String) {
        checklists[id]?.let { checklists[id] = it.copy(name = newName) }
        emit()
    }

    override suspend fun updateChecklist(checklist: ChecklistEntity) {
        checklists[checklist.id] = checklist
        emit()
    }

    override suspend fun updateChecklists(checklists: List<ChecklistEntity>) {
        checklists.forEach { this.checklists[it.id] = it }
        emit()
    }

    override suspend fun deleteChecklist(id: Long) {
        checklists.remove(id)
        items.entries.removeIf { it.value.checklistId == id }
        emit()
    }

    override suspend fun getItemsByChecklist(checklistId: Long): List<CheckItemEntity> =
        itemsFlow.value.filter { it.checklistId == checklistId }

    override suspend fun deleteChecklist(checklist: ChecklistEntity) = deleteChecklist(checklist.id)

    override suspend fun deleteAllChecklists() {
        checklists.clear()
        items.clear()
        emit()
    }

    override suspend fun insertItem(item: CheckItemEntity): Long {
        val id = if (item.id == 0L) nextItemId++ else item.id
        if (id >= nextItemId) nextItemId = id + 1L
        items[id] = item.copy(id = id)
        emit()
        return id
    }

    override suspend fun insertItems(items: List<CheckItemEntity>) {
        items.forEach { insertItem(it) }
    }

    override suspend fun insertItemsReturningIds(items: List<CheckItemEntity>): List<Long> =
        items.map { insertItem(it) }

    override suspend fun deleteItemsByIds(itemIds: List<Long>) {
        itemIds.forEach { items.remove(it) }
        emit()
    }

    override suspend fun updateItem(item: CheckItemEntity) {
        items[item.id] = item
        emit()
    }

    override suspend fun updateItems(items: List<CheckItemEntity>) {
        items.forEach { this.items[it.id] = it }
        emit()
    }

    override suspend fun updateItemLabel(itemId: Long, newLabel: String, updatedAt: Long) {
        items[itemId]?.let { items[itemId] = it.copy(label = newLabel, updatedAt = updatedAt) }
        emit()
    }

    override suspend fun updateItemTags(itemId: Long, newTags: String, updatedAt: Long) {
        items[itemId]?.let { items[itemId] = it.copy(tags = newTags, updatedAt = updatedAt) }
        emit()
    }

    override suspend fun updateItemArchived(itemId: Long, isArchived: Boolean, updatedAt: Long, archivedAt: Long?) {
        items[itemId]?.let {
            items[itemId] = it.copy(isArchived = isArchived, updatedAt = updatedAt, archivedAt = archivedAt)
        }
        emit()
    }

    override suspend fun deleteItem(item: CheckItemEntity) {
        items.remove(item.id)
        emit()
    }

    override suspend fun updateItemChecked(itemId: Long, isChecked: Boolean, updatedAt: Long) {
        items[itemId]?.let {
            items[itemId] = it.copy(
                isChecked = isChecked,
                updatedAt = updatedAt,
                lastCheckedAt = if (isChecked) updatedAt else it.lastCheckedAt,
            )
        }
        emit()
    }

    override suspend fun toggleItemChecked(itemId: Long, updatedAt: Long) {
        items[itemId]?.let { updateItemChecked(itemId, !it.isChecked, updatedAt) }
    }

    override suspend fun getCheckedItemIds(checklistId: Long): List<Long> =
        items.values.filter { it.checklistId == checklistId && it.isChecked && !it.isArchived }.map { it.id }

    override suspend fun resetChecklistItems(checklistId: Long, updatedAt: Long) {
        items.values.filter { it.checklistId == checklistId && !it.isArchived }.forEach {
            items[it.id] = it.copy(isChecked = false, updatedAt = updatedAt)
        }
        emit()
    }

    override suspend fun checkAllChecklistItems(checklistId: Long, updatedAt: Long) {
        items.values.filter { it.checklistId == checklistId && !it.isArchived }.forEach {
            items[it.id] = it.copy(isChecked = true, updatedAt = updatedAt, lastCheckedAt = updatedAt)
        }
        emit()
    }

    override suspend fun restoreCheckedStates(itemIds: List<Long>, updatedAt: Long) {
        itemIds.forEach { id ->
            items[id]?.let { items[id] = it.copy(isChecked = true, updatedAt = updatedAt, lastCheckedAt = updatedAt) }
        }
        emit()
    }
}

internal class FakeReminderDao : ReminderDao {
    private var nextId = 1L
    private val reminders = LinkedHashMap<Long, ReminderEntity>()
    private val flow = MutableStateFlow<List<ReminderEntity>>(emptyList())

    private fun emit() {
        flow.value = reminders.values.sortedBy { it.id }
    }

    override fun observeAllReminders(): Flow<List<ReminderEntity>> = flow
    override suspend fun getAllReminders(): List<ReminderEntity> = flow.value
    override suspend fun getEnabledReminders(): List<ReminderEntity> = flow.value.filter { it.isEnabled }
    override suspend fun getReminderById(id: Long): ReminderEntity? = reminders[id]
    override suspend fun getChecklistLevelReminder(checklistId: Long): ReminderEntity? =
        reminders.values.firstOrNull {
            it.checklistId == checklistId && it.itemId == null && it.scheduleKind == ReminderEntity.KIND_REMINDER
        }
    override suspend fun getItemLevelReminder(itemId: Long, scheduleKind: String): ReminderEntity? =
        reminders.values.firstOrNull { it.itemId == itemId && it.scheduleKind == scheduleKind }
    override suspend fun getItemSchedules(itemId: Long): List<ReminderEntity> =
        flow.value.filter { it.itemId == itemId }
    override suspend fun getSchedulesForItems(itemIds: List<Long>): List<ReminderEntity> =
        flow.value.filter { it.itemId != null && it.itemId in itemIds }
    override suspend fun getRemindersByChecklist(checklistId: Long): List<ReminderEntity> =
        flow.value.filter { it.checklistId == checklistId }

    override suspend fun insertReminder(reminder: ReminderEntity): Long {
        val id = if (reminder.id == 0L) nextId++ else reminder.id
        if (id >= nextId) nextId = id + 1L
        reminders[id] = reminder.copy(id = id)
        emit()
        return id
    }

    override suspend fun insertReminders(reminders: List<ReminderEntity>) {
        reminders.forEach { insertReminder(it) }
    }

    override suspend fun updateReminder(reminder: ReminderEntity) {
        reminders[reminder.id] = reminder
        emit()
    }

    override suspend fun deleteReminderById(id: Long) {
        reminders.remove(id)
        emit()
    }

    override suspend fun setReminderEnabled(id: Long, isEnabled: Boolean, triggerEpochMillis: Long) {
        reminders[id]?.let { reminders[id] = it.copy(isEnabled = isEnabled, triggerEpochMillis = triggerEpochMillis) }
        emit()
    }

    override suspend fun disableAndClearTargetDate(id: Long) {
        reminders[id]?.let {
            reminders[id] = it.copy(isEnabled = false, triggerEpochMillis = 0L, targetDateEpochDay = null)
        }
        emit()
    }

    override suspend fun updateChecklistIdForItem(itemId: Long, checklistId: Long) {
        reminders.values.filter { it.itemId == itemId }.forEach {
            reminders[it.id] = it.copy(checklistId = checklistId)
        }
        emit()
    }

    override suspend fun deleteAllReminders() {
        reminders.clear()
        emit()
    }
}

internal class FakeLogDao : ItemStatusLogDao {
    private var nextId = 1L
    val logs = ArrayList<ItemStatusLogEntity>()
    private val flow = MutableStateFlow<List<ItemStatusLogEntity>>(emptyList())

    override suspend fun insertLog(log: ItemStatusLogEntity): Long {
        val id = nextId++
        logs.add(log.copy(id = id))
        flow.value = logs.toList()
        return id
    }

    override suspend fun insertLogs(logs: List<ItemStatusLogEntity>) {
        logs.forEach { insertLog(it) }
    }

    override fun observeLogsForItem(itemId: Long, limit: Int): Flow<List<ItemStatusLogEntity>> =
        flow.map { list -> list.filter { it.itemId == itemId }.take(limit) }

    override fun observeLogsForChecklist(checklistId: Long, limit: Int): Flow<List<ItemStatusLogEntity>> =
        flow.map { list -> list.filter { it.checklistId == checklistId }.take(limit) }

    override suspend fun getRecentLogs(limit: Int): List<ItemStatusLogEntity> = logs.takeLast(limit)

    override suspend fun deleteAllLogs() {
        logs.clear()
        flow.value = emptyList()
    }
}

internal class RecordingRepositoryPorts(val events: MutableList<String>) {
    val transactionRunner = object : TransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T {
            events.add("tx_begin")
            val result = block()
            events.add("tx_commit")
            return result
        }
    }

    val scheduled = ArrayList<ReminderEntity>()
    val cancelledIds = ArrayList<Long>()
    val dismissedNotificationIds = ArrayList<Long>()

    val reminderPort = object : ReminderPort {
        override fun scheduleReminder(reminder: ReminderEntity) {
            scheduled.add(reminder)
            events.add("schedule:${reminder.id}")
        }

        override fun cancelReminder(reminderId: Long) {
            cancelledIds.add(reminderId)
            events.add("cancel:$reminderId")
        }

        override fun cancelReminders(reminders: List<ReminderEntity>) {
            reminders.forEach { cancelReminder(it.id) }
        }

        override fun cancelNotificationForReminder(reminderId: Long) {
            dismissedNotificationIds.add(reminderId)
            events.add("dismiss:$reminderId")
        }
    }

    val widgetSyncPort = object : WidgetSyncPort {
        override fun notifyDataChanged() {
            events.add("widget_notify")
        }

        override suspend fun notifyDataChangedNow() {
            events.add("widget_notify_now")
        }
    }

    val liveUpdateSyncPort = FakeLiveUpdateSyncPort(events)
}

internal class FakeLiveUpdateSyncPort(
    private val events: MutableList<String>? = null,
) : LiveUpdateSyncPort {
    var notifyCount: Int = 0
        private set
    var notifyNowCount: Int = 0
        private set

    fun reset() {
        notifyCount = 0
        notifyNowCount = 0
    }

    override fun notifyDataChanged() {
        notifyCount += 1
        events?.add("live_update_notify")
    }

    override suspend fun notifyDataChangedNow() {
        notifyNowCount += 1
        events?.add("live_update_notify_now")
    }
}

internal class FakeMainRepositoryPort(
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
    var onAppendItemsToChecklist: (suspend (Long, List<ParsedItemDraft>) -> List<Long>)? = null
    var onImportFullChecklist: (suspend (FullChecklistTransferPayload, String) -> FullChecklistImportOutcome)? = null
    var onImportAppBackupMerge: (suspend (AppBackupPayload, String) -> AppBackupDbImportResult)? = null
    var onImportAppBackupOverwrite: (suspend (AppBackupPayload, String) -> AppBackupDbImportResult)? = null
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

    override fun onThemeChanged(newThemeConfig: ThemeConfig) {
        themeChanges.add(newThemeConfig)
    }

    override fun notifyDataChanged() {
        dataChangeCount += 1
    }
}

internal class FakeMainNotificationPort : MainNotificationPort {
    var nextResult = true
    override suspend fun sendTestReminderNotification(previewEntity: ReminderEntity): Boolean = nextResult
}
