package com.example.totalcheck.data.repository

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.parser.AppBackupChecklistEntry
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.TransferItemSpec
import com.example.totalcheck.data.parser.TransferReminderSpec
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderFormatter
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests exercising [ChecklistRepository], [ReminderRepository], and
 * [ChecklistBackupRepository] through their extracted DI ports
 * ([TransactionRunner], [ReminderPort], [WidgetSyncPort], [SeedContentProvider])
 * with fixed clocks and explicit [ZoneId]s.
 */
class ChecklistRepositoryTest {

    private class FakeChecklistDao : ChecklistDao {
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

    private class FakeReminderDao : ReminderDao {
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

    private class FakeLogDao : ItemStatusLogDao {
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

    private class RecordingPorts(val events: MutableList<String>) {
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
    }

    private fun createHarness(
        initialNowMillis: Long = 1_770_000_000_000L,
        zone: ZoneId = ZoneId.of("UTC"),
        seedProvider: SeedContentProvider = EmptySeedContentProvider,
    ): Harness {
        val dao = FakeChecklistDao()
        val reminderDao = FakeReminderDao()
        val logDao = FakeLogDao()
        val events = ArrayList<String>()
        val ports = RecordingPorts(events)
        val clockBox = longArrayOf(initialNowMillis)
        val repo = ChecklistRepository(
            dao = dao,
            reminderDao = reminderDao,
            itemStatusLogDao = logDao,
            transactionRunner = ports.transactionRunner,
            reminderPort = ports.reminderPort,
            widgetSyncPort = ports.widgetSyncPort,
            seedContentProvider = seedProvider,
            clock = { clockBox[0] },
            zoneProvider = { zone },
        )
        return Harness(repo, dao, reminderDao, logDao, ports, events, clockBox)
    }

    private data class Harness(
        val repo: ChecklistRepository,
        val dao: FakeChecklistDao,
        val reminderDao: FakeReminderDao,
        val logDao: FakeLogDao,
        val ports: RecordingPorts,
        val events: MutableList<String>,
        val clockBox: LongArray,
    )

    @Test
    fun addItem_prependsInPlaceAndNotifiesWidgetAfterTransactionCommit() = runBlocking {
        val h = createHarness(initialNowMillis = 1_770_000_000_000L)

        val listId = h.repo.addChecklist("Carry-on")
        h.events.clear()

        val firstId = h.repo.addItem(listId, "Passport")
        h.clockBox[0] += 1_000L
        val secondId = h.repo.addItem(listId, "Keys")

        val items = h.repo.getItemsByChecklist(listId)
        assertEquals(listOf(secondId, firstId), items.map { it.id })
        assertTrue(items[0].sortOrder < items[1].sortOrder)
        assertEquals(
            listOf("tx_begin", "tx_commit", "widget_notify", "tx_begin", "tx_commit", "widget_notify"),
            h.events,
        )

        // Checking an item must never alter its in-place ordering (ADR-01)
        h.repo.setItemChecked(secondId, true)
        val afterCheck = h.repo.getItemsByChecklist(listId)
        assertEquals(listOf(secondId, firstId), afterCheck.map { it.id })
        assertTrue(afterCheck[0].isChecked)
        assertTrue(h.logDao.logs.any { it.itemId == secondId && it.actionType == ItemStatusLogEntity.ActionType.CHECKED })
    }

    @Test
    fun deleteAndRestoreChecklistSnapshot_cancelsAlarmsPostCommitAndExpiresStaleOneTimeReminder() = runBlocking {
        val zone = ZoneId.of("Asia/Taipei")
        val day1 = LocalDate.of(2026, 6, 10)
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(day1, LocalTime.of(9, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )

        val listId = h.repo.addChecklist("Trip")
        val itemId = h.repo.addItem(listId, "Charger")
        val oneTime = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 10,
            minute = 0,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
            targetDateEpochDay = day1.toEpochDay(),
        ).reminder

        val checklist = h.dao.getChecklistById(listId)!!
        h.events.clear()
        val snapshot = h.repo.deleteChecklistWithSnapshot(checklist)

        assertEquals(1, snapshot.items.size)
        assertEquals(1, snapshot.reminders.size)
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("cancel:${oneTime.id}"))
        assertTrue(h.events.indexOf("cancel:${oneTime.id}") < h.events.indexOf("widget_notify"))

        // Advance clock past the one-time specific-date reminder before restoring
        h.clockBox[0] = ZonedDateTime.of(day1, LocalTime.of(12, 0), zone).toInstant().toEpochMilli()
        h.ports.scheduled.clear()
        h.repo.restoreChecklistWithSnapshot(snapshot)

        val restoredReminder = h.reminderDao.getReminderById(oneTime.id)
        assertNotNull(restoredReminder)
        assertFalse(restoredReminder!!.isEnabled)
        assertTrue(h.ports.scheduled.isEmpty())
    }

    @Test
    fun migrateItem_stripsIncompatibleTagsAndUpdatesReminderChecklistId() = runBlocking {
        val zone = ZoneId.of("UTC")
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(LocalDate.of(2026, 6, 10), LocalTime.of(8, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )

        val sourceList = h.repo.addChecklist("Source")
        val targetList = h.repo.addChecklist("Target")
        val itemId = h.repo.addItem(sourceList, "Adapter")
        val initialSerializedTags = TagCatalog.serializeItemTags(listOf("shared", "#list:only_source"))
        h.repo.updateItemTags(itemId, initialSerializedTags)
        val rem = h.repo.upsertReminder(
            checklistId = sourceList,
            itemId = itemId,
            hour = 11,
            minute = 30,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
        ).reminder

        val item = h.dao.getItemById(itemId)!!
        val undoSnapshot = h.repo.migrateItem(
            item = item,
            targetChecklistId = targetList,
            updatedLabel = "Travel Adapter",
            allowedTargetTagTokens = setOf("shared"),
        )

        assertNotNull(undoSnapshot)
        assertEquals(1, undoSnapshot!!.removedTagCount)
        val migrated = h.dao.getItemById(itemId)!!
        assertEquals(targetList, migrated.checklistId)
        assertEquals("Travel Adapter", migrated.label)
        assertEquals("shared", migrated.tags)
        assertEquals(targetList, h.reminderDao.getReminderById(rem.id)?.checklistId)

        // Undo migration restores original checklist, label, tags, and reminder checklistId
        h.repo.undoMigrateItem(undoSnapshot)
        val undone = h.dao.getItemById(itemId)!!
        assertEquals(sourceList, undone.checklistId)
        assertEquals("Adapter", undone.label)
        assertEquals(initialSerializedTags, undone.tags)
        assertEquals(sourceList, h.reminderDao.getReminderById(rem.id)?.checklistId)
    }

    @Test
    fun renameTagAcrossItems_respectsGlobalAndChecklistScopesAndDeduplicates() = runBlocking {
        val h = createHarness()
        val list1 = h.repo.addChecklist("List1")
        val list2 = h.repo.addChecklist("List2")
        val item1 = h.repo.addItem(list1, "Item1")
        val item2 = h.repo.addItem(list2, "Item2")
        val item3 = h.repo.addItem(list1, "Item3")

        h.repo.updateItemTags(item1, TagCatalog.serializeItemTags(listOf("重要", "#list:電池")))
        h.repo.updateItemTags(item2, TagCatalog.serializeItemTags(listOf("重要", "#list:電池")))
        h.repo.updateItemTags(item3, TagCatalog.serializeItemTags(listOf("重要", "優先")))

        // Checklist-scoped rename only modifies items in list1
        val localUpdated = h.repo.renameTagAcrossItems("#list:電池", "#list:電源", checklistId = list1)
        assertEquals(1, localUpdated)
        assertEquals("重要,#list:電源", h.dao.getItemById(item1)!!.tags)
        assertEquals("重要,#list:電池", h.dao.getItemById(item2)!!.tags)

        // Global rename updates across all checklists and deduplicates when target already exists
        val globalUpdated = h.repo.renameTagAcrossItems("重要", "優先", checklistId = null)
        assertEquals(3, globalUpdated)
        assertEquals("優先,#list:電源", h.dao.getItemById(item1)!!.tags)
        assertEquals("優先,#list:電池", h.dao.getItemById(item2)!!.tags)
        assertEquals("優先", h.dao.getItemById(item3)!!.tags)
    }

    @Test
    fun stripTagFromAllItems_andRestoreItemTagsSnapshot_roundTripsCleanly() = runBlocking {
        val h = createHarness()
        val list1 = h.repo.addChecklist("L1")
        val list2 = h.repo.addChecklist("L2")
        val i1 = h.repo.addItem(list1, "A")
        val i2 = h.repo.addItem(list2, "B")
        h.repo.updateItemTags(i1, "重要,#list:專屬")
        h.repo.updateItemTags(i2, "重要")

        val strippedSnapshot = h.repo.stripTagFromAllItems("重要", checklistId = null)
        assertEquals(mapOf(i1 to "重要,#list:專屬", i2 to "重要"), strippedSnapshot)
        assertEquals("#list:專屬", h.dao.getItemById(i1)!!.tags)
        assertEquals("", h.dao.getItemById(i2)!!.tags)

        h.repo.restoreItemTagsSnapshot(strippedSnapshot)
        assertEquals("重要,#list:專屬", h.dao.getItemById(i1)!!.tags)
        assertEquals("重要", h.dao.getItemById(i2)!!.tags)
    }

    @Test
    fun archiveAndUnarchiveItem_cancelsAlarmsAndDisablesExpiredSpecificDateWhileReschedulingFutureAndPeriodic() = runBlocking {
        val zone = ZoneId.of("Asia/Taipei")
        val day1 = LocalDate.of(2026, 10, 1)
        val day5 = LocalDate.of(2026, 10, 5)
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(day1, LocalTime.of(8, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )

        val listId = h.repo.addChecklist("Pack")
        val itemId = h.repo.addItem(listId, "Passport")

        val specificDateRem = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 9,
            minute = 0,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
            scheduleKind = ReminderEntity.KIND_REMINDER,
            targetDateEpochDay = day1.toEpochDay(),
        ).reminder
        val periodicAutoRestore = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 23,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            onlyIfUnchecked = false,
            scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
        ).reminder

        h.events.clear()
        h.ports.cancelledIds.clear()
        h.repo.archiveItem(h.dao.getItemById(itemId)!!)
        assertTrue(h.dao.getItemById(itemId)!!.isArchived)
        assertTrue(specificDateRem.id in h.ports.cancelledIds)
        assertTrue(periodicAutoRestore.id in h.ports.cancelledIds)
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("cancel:${specificDateRem.id}"))

        // Advance clock to day5 (past day1 specific-date reminder) and unarchive
        h.clockBox[0] = ZonedDateTime.of(day5, LocalTime.of(10, 0), zone).toInstant().toEpochMilli()
        h.ports.scheduled.clear()
        h.ports.cancelledIds.clear()
        h.repo.unarchiveItem(h.dao.getItemById(itemId)!!)

        assertFalse(h.dao.getItemById(itemId)!!.isArchived)
        val afterSpecific = h.reminderDao.getReminderById(specificDateRem.id)!!
        assertFalse(afterSpecific.isEnabled)
        assertNull(afterSpecific.targetDateEpochDay)
        assertTrue(specificDateRem.id in h.ports.cancelledIds)

        val afterPeriodic = h.reminderDao.getReminderById(periodicAutoRestore.id)!!
        assertTrue(afterPeriodic.isEnabled)
        assertTrue(afterPeriodic.triggerEpochMillis > h.clockBox[0])
        assertEquals(listOf(periodicAutoRestore.id), h.ports.scheduled.map { it.id })
    }

    @Test
    fun handleReminderLongPress_cyclesQuick15mSkipOnceCancelAndSupportsUndo() = runBlocking {
        val zone = ZoneId.of("UTC")
        val baseNow = ZonedDateTime.of(LocalDate.of(2026, 7, 10), LocalTime.of(9, 0), zone).toInstant().toEpochMilli()
        val h = createHarness(initialNowMillis = baseNow, zone = zone)
        val listId = h.repo.addChecklist("Morning")

        // 1. No existing reminder -> SET_QUICK_15M at 09:15
        val quick = h.repo.handleReminderLongPress(checklistId = listId, itemId = null)
        assertEquals(ReminderLongPressOutcome.SET_QUICK_15M, quick.outcome)
        assertEquals(9, quick.reminder!!.hour)
        assertEquals(15, quick.reminder.minute)

        // 2. Long press on active one-time reminder -> CANCELLED
        val cancelOneTime = h.repo.handleReminderLongPress(checklistId = listId, itemId = null)
        assertEquals(ReminderLongPressOutcome.CANCELLED, cancelOneTime.outcome)
        assertNull(h.reminderDao.getChecklistLevelReminder(listId))

        // 3. Periodic reminder -> first long press skips once, second cancels, undo restores skipped state
        val daily = h.repo.upsertReminder(
            checklistId = listId,
            itemId = null,
            hour = 10,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            onlyIfUnchecked = true,
        ).reminder

        val skipResult = h.repo.handleReminderLongPress(checklistId = listId, itemId = null)
        assertEquals(ReminderLongPressOutcome.SKIPPED_PERIODIC_ONCE, skipResult.outcome)
        assertTrue(skipResult.reminder!!.triggerEpochMillis > daily.triggerEpochMillis)

        val cancelSkipped = h.repo.handleReminderLongPress(checklistId = listId, itemId = null)
        assertEquals(ReminderLongPressOutcome.CANCELLED, cancelSkipped.outcome)
        assertNull(h.reminderDao.getReminderById(daily.id))

        h.repo.undoReminderLongPress(cancelSkipped)
        val restored = h.reminderDao.getReminderById(daily.id)
        assertNotNull(restored)
        assertEquals(skipResult.reminder.triggerEpochMillis, restored!!.triggerEpochMillis)
    }

    @Test
    fun applyAutoRestoreForItem_unchecksActiveCheckedItemAndSkipsUncheckedOrArchived() = runBlocking {
        val h = createHarness()
        val listId = h.repo.addChecklist("Daily")
        val checkedId = h.repo.addItem(listId, "Keys")
        val uncheckedId = h.repo.addItem(listId, "Wallet")
        val archivedId = h.repo.addItem(listId, "Old Badge")

        h.repo.setItemChecked(checkedId, true)
        h.repo.setItemChecked(archivedId, true)
        h.repo.archiveItem(h.dao.getItemById(archivedId)!!)

        assertTrue(h.repo.applyAutoRestoreForItem(checkedId))
        assertFalse(h.dao.getItemById(checkedId)!!.isChecked)
        assertTrue(h.logDao.logs.any { it.itemId == checkedId && it.actionType == ItemStatusLogEntity.ActionType.AUTO_RESTORED })

        assertFalse(h.repo.applyAutoRestoreForItem(uncheckedId))
        assertFalse(h.repo.applyAutoRestoreForItem(archivedId))
        assertFalse(h.repo.applyAutoRestoreForItem(999L))
    }

    @Test
    fun reorderAndResetWithUndo_preservesOrderAndRestoresCheckedStates() = runBlocking {
        val h = createHarness()
        val list1 = h.repo.addChecklist("First")
        val list2 = h.repo.addChecklist("Second")
        h.repo.reorderChecklists(listOf(list2, list1), h.repo.getAllChecklists())
        assertEquals(listOf(list2, list1), h.repo.getAllChecklists().map { it.id })

        val a = h.repo.addItem(list1, "A")
        val b = h.repo.addItem(list1, "B")
        val c = h.repo.addItem(list1, "C")
        h.repo.reorderChecklistItems(listOf(a, c, b), h.repo.getItemsByChecklist(list1))
        assertEquals(listOf(a, c, b), h.repo.getItemsByChecklist(list1).map { it.id })

        h.repo.setItemChecked(a, true)
        h.repo.setItemChecked(b, true)
        val checkedSnapshot = h.repo.resetChecklistItems(list1)
        assertEquals(setOf(a, b), checkedSnapshot.toSet())
        assertTrue(h.repo.getItemsByChecklist(list1).none { it.isChecked })

        h.repo.restoreCheckedStates(checkedSnapshot)
        assertTrue(h.dao.getItemById(a)!!.isChecked)
        assertTrue(h.dao.getItemById(b)!!.isChecked)
        assertFalse(h.dao.getItemById(c)!!.isChecked)
    }

    @Test
    fun importFullChecklist_disablesExpiredSpecificDateReminderAndSchedulesFuturePostCommit() = runBlocking {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 8, 10)
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(today, LocalTime.of(12, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )

        val payload = FullChecklistTransferPayload(
            checklistName = "  ",
            items = listOf(
                TransferItemSpec(localId = 1, label = "Tent", isChecked = false, sortOrder = 0),
                TransferItemSpec(localId = 2, label = "Old Pegs", isChecked = false, sortOrder = 1, isArchived = true),
            ),
            checklistTags = emptyList(),
            referencedGlobalTags = emptyList(),
            reminders = listOf(
                TransferReminderSpec(
                    itemLocalId = 1,
                    hour = 8,
                    minute = 0,
                    repeatDaysBitmask = 0,
                    targetDateEpochDay = today.minusDays(1).toEpochDay(),
                    isEnabled = true,
                ),
                TransferReminderSpec(
                    itemLocalId = null,
                    hour = 9,
                    minute = 30,
                    repeatDaysBitmask = 0,
                    targetDateEpochDay = today.plusDays(2).toEpochDay(),
                    isEnabled = true,
                ),
            ),
        )

        h.events.clear()
        val outcome = h.repo.importFullChecklist(payload, fallbackChecklistName = "Imported")
        assertEquals("Imported", outcome.checklistName)
        assertEquals(1, outcome.activeItemCount)
        assertEquals(1, outcome.archivedItemCount)
        assertEquals(2, outcome.reminderCount)

        val allReminders = h.reminderDao.getAllReminders()
        val expiredRem = allReminders.first { it.itemId != null }
        val futureRem = allReminders.first { it.itemId == null }
        assertFalse(expiredRem.isEnabled)
        assertNull(expiredRem.targetDateEpochDay)
        assertTrue(futureRem.isEnabled)
        assertEquals(listOf(futureRem.id), h.ports.scheduled.map { it.id })
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("schedule:${futureRem.id}"))
    }

    @Test
    fun importAppBackupOverwriteAndMerge_cancelsOldAlarmsAndSeedsWhenOverwriteIsEmpty() = runBlocking {
        val zone = ZoneId.of("UTC")
        val seedProvider = object : SeedContentProvider {
            override fun loadSeedChecklists(): List<SeedChecklistData> = listOf(
                SeedChecklistData(name = "Seed List", itemLabels = listOf("Phone", "Keys"))
            )
        }
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(LocalDate.of(2026, 9, 1), LocalTime.of(9, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
            seedProvider = seedProvider,
        )

        val existingListId = h.repo.addChecklist("Old List")
        val oldRem = h.repo.upsertReminder(
            checklistId = existingListId,
            itemId = null,
            hour = 10,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            onlyIfUnchecked = true,
        ).reminder

        // Merge keeps existing list and appends backup entry
        val mergePayload = AppBackupPayload(
            exportedAtMillis = 1_760_000_000_000L,
            schemaVersion = 1,
            preferences = null,
            globalTags = emptyList(),
            checklists = listOf(
                AppBackupChecklistEntry(
                    name = "Merged List",
                    sortOrder = 0,
                    displayConfig = ChecklistDisplayConfig(),
                    checklistTags = emptyList(),
                    items = listOf(TransferItemSpec(localId = 1, label = "Water")),
                    reminders = emptyList(),
                )
            ),
        )
        val mergeResult = h.repo.importAppBackupMerge(mergePayload, fallbackChecklistName = "Fallback")
        assertEquals(1, mergeResult.importedChecklists.size)
        assertEquals(2, h.repo.getAllChecklists().size)

        // Overwrite with empty checklists cancels old alarms post-commit and triggers fallback seeding
        h.events.clear()
        h.ports.cancelledIds.clear()
        val emptyOverwrite = AppBackupPayload(
            exportedAtMillis = 1_760_000_000_000L,
            schemaVersion = 1,
            preferences = null,
            globalTags = emptyList(),
            checklists = emptyList(),
        )
        h.repo.importAppBackupOverwrite(emptyOverwrite, fallbackChecklistName = "Fallback")
        assertTrue(oldRem.id in h.ports.cancelledIds)
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("cancel:${oldRem.id}"))
        assertEquals(listOf("Seed List"), h.repo.getAllChecklists().map { it.name })
    }

    @Test
    fun runSuspendCatching_rethrowsCancellationAndWrapsRegularFailures() = runBlocking {
        val ok = runSuspendCatching { 42 }
        assertTrue(ok.isSuccess)
        assertEquals(42, ok.getOrNull())

        val failed = runSuspendCatching<Int> { throw IllegalStateException("boom") }
        assertTrue(failed.isFailure)
        assertEquals("boom", failed.exceptionOrNull()?.message)

        var cancellationRethrown = false
        try {
            runSuspendCatching<Unit> { throw CancellationException("cancelled") }
        } catch (e: CancellationException) {
            cancellationRethrown = (e.message == "cancelled")
        }
        assertTrue("CancellationException must be rethrown", cancellationRethrown)
    }

    @Test
    fun toggleItemChecked_flipsStateAndLogsAtomicallyInsideSingleTransaction() = runBlocking {
        val h = createHarness()
        val listId = h.repo.addChecklist("Atomic")
        val itemId = h.repo.addItem(listId, "Ticket")
        h.events.clear()
        h.logDao.logs.clear()

        h.repo.toggleItemChecked(itemId)
        assertTrue(h.dao.getItemById(itemId)!!.isChecked)
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify"), h.events)
        assertEquals(1, h.logDao.logs.size)
        assertEquals(ItemStatusLogEntity.ActionType.CHECKED, h.logDao.logs[0].actionType)

        h.events.clear()
        h.repo.toggleItemChecked(itemId)
        assertFalse(h.dao.getItemById(itemId)!!.isChecked)
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify"), h.events)
        assertEquals(2, h.logDao.logs.size)
        assertEquals(ItemStatusLogEntity.ActionType.UNCHECKED, h.logDao.logs[1].actionType)
    }
}
