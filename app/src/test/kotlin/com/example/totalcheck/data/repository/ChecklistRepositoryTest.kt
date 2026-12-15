package com.example.totalcheck.data.repository

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogDao
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderDao
import com.example.totalcheck.data.local.ReminderEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests exercising [ChecklistRepository] through its extracted DI ports
 * ([TransactionRunner], [ReminderPort], [WidgetSyncPort]) without Robolectric or Android runtime.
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

    @Test
    fun addItem_prependsInPlaceAndNotifiesWidgetAfterTransactionCommit() = runBlocking {
        val dao = FakeChecklistDao()
        val reminderDao = FakeReminderDao()
        val logDao = FakeLogDao()
        val events = ArrayList<String>()
        val ports = RecordingPorts(events)
        var now = 1_770_000_000_000L

        val repo = ChecklistRepository(
            dao = dao,
            reminderDao = reminderDao,
            itemStatusLogDao = logDao,
            transactionRunner = ports.transactionRunner,
            reminderPort = ports.reminderPort,
            widgetSyncPort = ports.widgetSyncPort,
            clock = { now },
            zoneProvider = { ZoneId.of("UTC") },
        )

        val listId = repo.addChecklist("Carry-on")
        events.clear()

        val firstId = repo.addItem(listId, "Passport")
        now += 1_000L
        val secondId = repo.addItem(listId, "Keys")

        val items = repo.getItemsByChecklist(listId)
        assertEquals(listOf(secondId, firstId), items.map { it.id })
        assertTrue(items[0].sortOrder < items[1].sortOrder)
        assertEquals(
            listOf("tx_begin", "tx_commit", "widget_notify", "tx_begin", "tx_commit", "widget_notify"),
            events,
        )

        // Checking an item must never alter its in-place ordering
        repo.setItemChecked(secondId, true)
        val afterCheck = repo.getItemsByChecklist(listId)
        assertEquals(listOf(secondId, firstId), afterCheck.map { it.id })
        assertTrue(afterCheck[0].isChecked)
        assertTrue(logDao.logs.any { it.itemId == secondId && it.actionType == ItemStatusLogEntity.ActionType.CHECKED })
    }

    @Test
    fun deleteAndRestoreChecklistSnapshot_cancelsAlarmsPostCommitAndExpiresStaleOneTimeReminder() = runBlocking {
        val dao = FakeChecklistDao()
        val reminderDao = FakeReminderDao()
        val logDao = FakeLogDao()
        val events = ArrayList<String>()
        val ports = RecordingPorts(events)
        val zone = ZoneId.of("Asia/Taipei")
        val day1 = LocalDate.of(2026, 6, 10)
        var now = ZonedDateTime.of(day1, LocalTime.of(9, 0), zone).toInstant().toEpochMilli()

        val repo = ChecklistRepository(
            dao = dao,
            reminderDao = reminderDao,
            itemStatusLogDao = logDao,
            transactionRunner = ports.transactionRunner,
            reminderPort = ports.reminderPort,
            widgetSyncPort = ports.widgetSyncPort,
            clock = { now },
            zoneProvider = { zone },
        )

        val listId = repo.addChecklist("Trip")
        val itemId = repo.addItem(listId, "Charger")
        val oneTime = repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 10,
            minute = 0,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
            targetDateEpochDay = day1.toEpochDay(),
        ).reminder

        val checklist = dao.getChecklistById(listId)!!
        events.clear()
        val snapshot = repo.deleteChecklistWithSnapshot(checklist)

        assertEquals(1, snapshot.items.size)
        assertEquals(1, snapshot.reminders.size)
        assertTrue(events.indexOf("tx_commit") < events.indexOf("cancel:${oneTime.id}"))
        assertTrue(events.indexOf("cancel:${oneTime.id}") < events.indexOf("widget_notify"))

        // Advance clock past the one-time specific-date reminder before restoring
        now = ZonedDateTime.of(day1, LocalTime.of(12, 0), zone).toInstant().toEpochMilli()
        ports.scheduled.clear()
        repo.restoreChecklistWithSnapshot(snapshot)

        val restoredReminder = reminderDao.getReminderById(oneTime.id)
        assertNotNull(restoredReminder)
        assertFalse(restoredReminder!!.isEnabled)
        assertTrue(ports.scheduled.isEmpty())
    }

    @Test
    fun migrateItem_stripsIncompatibleTagsAndUpdatesReminderChecklistId() = runBlocking {
        val dao = FakeChecklistDao()
        val reminderDao = FakeReminderDao()
        val logDao = FakeLogDao()
        val ports = RecordingPorts(ArrayList())
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(LocalDate.of(2026, 6, 10), LocalTime.of(8, 0), zone).toInstant().toEpochMilli()

        val repo = ChecklistRepository(
            dao = dao,
            reminderDao = reminderDao,
            itemStatusLogDao = logDao,
            transactionRunner = ports.transactionRunner,
            reminderPort = ports.reminderPort,
            widgetSyncPort = ports.widgetSyncPort,
            clock = { now },
            zoneProvider = { zone },
        )

        val sourceList = repo.addChecklist("Source")
        val targetList = repo.addChecklist("Target")
        val itemId = repo.addItem(sourceList, "Adapter")
        repo.updateItemTags(itemId, "shared,#list:only_source")
        val rem = repo.upsertReminder(
            checklistId = sourceList,
            itemId = itemId,
            hour = 11,
            minute = 30,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
        ).reminder

        val item = dao.getItemById(itemId)!!
        val undoSnapshot = repo.migrateItem(
            item = item,
            targetChecklistId = targetList,
            updatedLabel = "Travel Adapter",
            allowedTargetTagTokens = setOf("shared"),
        )

        assertNotNull(undoSnapshot)
        assertEquals(1, undoSnapshot!!.removedTagCount)
        val migrated = dao.getItemById(itemId)!!
        assertEquals(targetList, migrated.checklistId)
        assertEquals("Travel Adapter", migrated.label)
        assertEquals("shared", migrated.tags)
        assertEquals(targetList, reminderDao.getReminderById(rem.id)?.checklistId)
    }
}
