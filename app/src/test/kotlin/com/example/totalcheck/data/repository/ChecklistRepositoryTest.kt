package com.example.totalcheck.data.repository

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.parser.AppBackupChecklistEntry
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.parser.TransferItemSpec
import com.example.totalcheck.data.parser.TransferReminderSpec
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.testutil.FakeChecklistDao
import com.example.totalcheck.testutil.FakeLogDao
import com.example.totalcheck.testutil.FakeReminderDao
import com.example.totalcheck.testutil.RecordingRepositoryPorts
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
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

    private fun createHarness(
        initialNowMillis: Long = 1_770_000_000_000L,
        zone: ZoneId = ZoneId.of("UTC"),
        seedProvider: SeedContentProvider = EmptySeedContentProvider,
    ): Harness {
        val dao = FakeChecklistDao()
        val reminderDao = FakeReminderDao()
        val logDao = FakeLogDao()
        val events = ArrayList<String>()
        val ports = RecordingRepositoryPorts(events)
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
            liveUpdateSyncPort = ports.liveUpdateSyncPort,
        )
        return Harness(repo, dao, reminderDao, logDao, ports, events, clockBox)
    }

    private data class Harness(
        val repo: ChecklistRepository,
        val dao: FakeChecklistDao,
        val reminderDao: FakeReminderDao,
        val logDao: FakeLogDao,
        val ports: RecordingRepositoryPorts,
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
            listOf(
                "tx_begin",
                "tx_commit",
                "widget_notify",
                "live_update_notify",
                "tx_begin",
                "tx_commit",
                "widget_notify",
                "live_update_notify",
            ),
            h.events,
        )

        // Checking an item must never alter its in-place ordering (ADR-001)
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
    fun handleReminderLongPress_reusingDisabledLiveReminder_clearsLiveUpdateFields() = runBlocking {
        val zone = ZoneId.of("UTC")
        val baseNow = ZonedDateTime.of(LocalDate.of(2026, 7, 10), LocalTime.of(9, 0), zone).toInstant().toEpochMilli()
        val h = createHarness(initialNowMillis = baseNow, zone = zone)
        val listId = h.repo.addChecklist("Morning")
        val itemId = h.repo.addItem(listId, "Passport")

        val disabledChecklistId = h.reminderDao.insertReminder(
            ReminderEntity(
                checklistId = listId,
                itemId = null,
                hour = 8,
                minute = 0,
                repeatDaysBitmask = 0,
                triggerEpochMillis = 0L,
                onlyIfUnchecked = true,
                isEnabled = false,
                scheduleKind = ReminderEntity.KIND_REMINDER,
                liveUpdateEnabled = true,
                windowEndMinuteOfDay = 600,
                liveIconEmoji = "✈️",
            )
        )
        val disabledItemId = h.reminderDao.insertReminder(
            ReminderEntity(
                checklistId = listId,
                itemId = itemId,
                hour = 8,
                minute = 0,
                repeatDaysBitmask = 0,
                triggerEpochMillis = 0L,
                onlyIfUnchecked = true,
                isEnabled = false,
                scheduleKind = ReminderEntity.KIND_REMINDER,
                liveUpdateEnabled = true,
                windowEndMinuteOfDay = 600,
                liveIconEmoji = "🛂",
            )
        )

        val checklistQuick = h.repo.handleReminderLongPress(checklistId = listId, itemId = null)
        assertEquals(ReminderLongPressOutcome.SET_QUICK_15M, checklistQuick.outcome)
        assertEquals(disabledChecklistId, checklistQuick.reminder!!.id)
        assertTrue(checklistQuick.reminder.isEnabled)
        assertFalse(checklistQuick.reminder.liveUpdateEnabled)
        assertNull(checklistQuick.reminder.windowEndMinuteOfDay)
        assertNull(checklistQuick.reminder.liveIconEmoji)

        val persistedChecklist = h.reminderDao.getReminderById(disabledChecklistId)!!
        assertFalse(persistedChecklist.liveUpdateEnabled)
        assertNull(persistedChecklist.windowEndMinuteOfDay)
        assertNull(persistedChecklist.liveIconEmoji)

        val itemQuick = h.repo.handleReminderLongPress(checklistId = listId, itemId = itemId)
        assertEquals(ReminderLongPressOutcome.SET_QUICK_15M, itemQuick.outcome)
        assertEquals(disabledItemId, itemQuick.reminder!!.id)
        assertTrue(itemQuick.reminder.isEnabled)
        assertFalse(itemQuick.reminder.liveUpdateEnabled)
        assertNull(itemQuick.reminder.windowEndMinuteOfDay)
        assertNull(itemQuick.reminder.liveIconEmoji)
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
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify", "live_update_notify"), h.events)
        assertEquals(1, h.logDao.logs.size)
        assertEquals(ItemStatusLogEntity.ActionType.CHECKED, h.logDao.logs[0].actionType)

        h.events.clear()
        h.repo.toggleItemChecked(itemId)
        assertFalse(h.dao.getItemById(itemId)!!.isChecked)
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify", "live_update_notify"), h.events)
        assertEquals(2, h.logDao.logs.size)
        assertEquals(ItemStatusLogEntity.ActionType.UNCHECKED, h.logDao.logs[1].actionType)
    }

    @Test
    fun prependItemsToChecklist_preservesInputOrderAtTopFiltersBlanksAndNotifiesPostCommit() = runBlocking {
        val h = createHarness(initialNowMillis = 1_770_000_000_000L)
        val listId = h.repo.addChecklist("出國")
        val existingId = h.repo.addItem(listId, "錢包")
        h.events.clear()
        h.ports.liveUpdateSyncPort.reset()
        h.logDao.logs.clear()

        // Prepend two items with a blank entry in between: "護照" must sit at top, "充電器" right below, both above "錢包"
        val prependedIds = h.repo.prependItemsToChecklist(
            checklistId = listId,
            items = listOf(
                ParsedItemDraft(label = "  護照  ", isChecked = false),
                ParsedItemDraft(label = "   ", isChecked = false),
                ParsedItemDraft(label = "充電器", isChecked = true),
            ),
        )
        assertEquals(2, prependedIds.size)
        val orderedAfterPrepend = h.repo.getItemsByChecklist(listId)
        assertEquals(listOf("護照", "充電器", "錢包"), orderedAfterPrepend.map { it.label })
        assertTrue(orderedAfterPrepend[0].sortOrder < orderedAfterPrepend[1].sortOrder)
        assertTrue(orderedAfterPrepend[1].sortOrder < orderedAfterPrepend[2].sortOrder)
        assertFalse(orderedAfterPrepend[0].isChecked)
        assertTrue(orderedAfterPrepend[1].isChecked)
        assertEquals(existingId, orderedAfterPrepend[2].id)
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify", "live_update_notify"), h.events)
        assertEquals(1, h.ports.liveUpdateSyncPort.notifyCount)
        assertEquals(2, h.logDao.logs.count { it.actionType == ItemStatusLogEntity.ActionType.CREATED })

        // Appending must keep tail semantics intact (ADR-001)
        h.events.clear()
        val appendedIds = h.repo.appendItemsToChecklist(
            checklistId = listId,
            items = listOf(ParsedItemDraft(label = "雨傘", isChecked = false)),
        )
        assertEquals(1, appendedIds.size)
        assertEquals(listOf("護照", "充電器", "錢包", "雨傘"), h.repo.getItemsByChecklist(listId).map { it.label })
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify", "live_update_notify"), h.events)

        // All-blank or invalid checklistId inputs must be no-op with zero sync triggers
        h.events.clear()
        h.ports.liveUpdateSyncPort.reset()
        assertTrue(
            h.repo.prependItemsToChecklist(listId, listOf(ParsedItemDraft("  "), ParsedItemDraft(""))).isEmpty()
        )
        assertTrue(
            h.repo.prependItemsToChecklist(0L, listOf(ParsedItemDraft("無效"))).isEmpty()
        )
        assertEquals(0, h.ports.liveUpdateSyncPort.notifyCount)
        assertFalse("widget_notify" in h.events)
        assertFalse("live_update_notify" in h.events)

        // Prepending into an empty checklist uses baseMin = 1 and preserves input order
        val emptyListId = h.repo.addChecklist("空清單")
        h.events.clear()
        val emptyPrepended = h.repo.prependItemsToChecklist(
            checklistId = emptyListId,
            items = listOf(ParsedItemDraft("護照"), ParsedItemDraft("充電器")),
        )
        assertEquals(2, emptyPrepended.size)
        assertEquals(listOf("護照", "充電器"), h.repo.getItemsByChecklist(emptyListId).map { it.label })
        assertEquals(listOf("tx_begin", "tx_commit", "widget_notify", "live_update_notify"), h.events)
    }

    @Test
    fun liveUpdateSyncPort_triggersOnDeleteOverwriteRestoreUpsertReminderAndSyncNow() = runBlocking {
        val zone = ZoneId.of("UTC")
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(LocalDate.of(2026, 9, 1), LocalTime.of(7, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )
        val listId = h.repo.addChecklist("通勤")
        val itemId = h.repo.addItem(listId, "門禁卡")

        // Checklist-level and item-level KIND_REMINDER persist valid live window + emoji; AUTO_RESTORE gets sanitized
        h.events.clear()
        val validWindowRem = h.repo.upsertReminder(
            checklistId = listId,
            itemId = null,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            onlyIfUnchecked = true,
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
            liveIconEmoji = "icon:luggage",
        ).reminder
        assertTrue(validWindowRem.liveUpdateEnabled)
        assertEquals(540, validWindowRem.windowEndMinuteOfDay)
        assertEquals("icon:luggage", validWindowRem.liveIconEmoji)
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("live_update_notify"))

        val validItemWindowRem = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 8,
            minute = 15,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 555,
            liveIconEmoji = "icon:key",
        ).reminder
        assertTrue(validItemWindowRem.liveUpdateEnabled)
        assertEquals(555, validItemWindowRem.windowEndMinuteOfDay)
        assertEquals("icon:key", validItemWindowRem.liveIconEmoji)

        val autoRestoreRem = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
            liveIconEmoji = "🔄",
        ).reminder
        assertFalse(autoRestoreRem.liveUpdateEnabled)
        assertNull(autoRestoreRem.windowEndMinuteOfDay)
        assertNull(autoRestoreRem.liveIconEmoji)

        // deleteChecklist triggers post-commit liveUpdateSyncPort for quick-add binding fallback
        h.events.clear()
        h.repo.deleteChecklist(listId)
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("live_update_notify"))

        // Full overwrite restore persists checklist & item reminder window + emoji fields and triggers liveUpdateSyncPort
        h.events.clear()
        val overwritePayload = AppBackupPayload(
            exportedAtMillis = 1_765_000_000_000L,
            schemaVersion = 1,
            preferences = null,
            globalTags = emptyList(),
            checklists = listOf(
                AppBackupChecklistEntry(
                    name = "還原清單",
                    sortOrder = 0,
                    displayConfig = ChecklistDisplayConfig(),
                    checklistTags = emptyList(),
                    items = listOf(TransferItemSpec(localId = 1, label = "鑰匙")),
                    reminders = listOf(
                        TransferReminderSpec(
                            itemLocalId = null,
                            hour = 23,
                            minute = 0,
                            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
                            liveUpdateEnabled = true,
                            windowEndMinuteOfDay = 30,
                            liveIconEmoji = "text:🌙",
                        ),
                        TransferReminderSpec(
                            itemLocalId = 1,
                            hour = 7,
                            minute = 30,
                            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
                            scheduleKind = "REMINDER",
                            liveUpdateEnabled = true,
                            windowEndMinuteOfDay = 510,
                            liveIconEmoji = "icon:key",
                        ),
                    ),
                )
            ),
        )
        h.repo.importAppBackupOverwrite(overwritePayload, fallbackChecklistName = "Fallback")
        val restoredReminders = h.reminderDao.getAllReminders()
        assertEquals(2, restoredReminders.size)
        val restoredChecklistRem = restoredReminders.first { it.itemId == null }
        val restoredItemRem = restoredReminders.first { it.itemId != null }
        assertTrue(restoredChecklistRem.liveUpdateEnabled)
        assertEquals(30, restoredChecklistRem.windowEndMinuteOfDay)
        assertEquals("text:🌙", restoredChecklistRem.liveIconEmoji)
        assertTrue(restoredItemRem.liveUpdateEnabled)
        assertEquals(510, restoredItemRem.windowEndMinuteOfDay)
        assertEquals("icon:key", restoredItemRem.liveIconEmoji)
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("live_update_notify"))

        // Background receiver direct sync hook
        h.events.clear()
        h.ports.liveUpdateSyncPort.reset()
        h.repo.syncLiveUpdatesNow()
        assertEquals(1, h.ports.liveUpdateSyncPort.notifyNowCount)
        assertEquals(listOf("live_update_notify_now"), h.events)
    }

    @Test
    fun liveUpdateSchedule_isOrthogonalToReminderAndAutoRestoreAndSupports24HrAlwaysOn() = runBlocking {
        val zone = ZoneId.of("UTC")
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(LocalDate.of(2026, 9, 1), LocalTime.of(7, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )
        val listId = h.repo.addChecklist("出門包")
        val itemId = h.repo.addItem(listId, "門禁卡")

        // 1. Single item holds KIND_REMINDER + KIND_AUTO_RESTORE + KIND_LIVE_UPDATE (24hr always-on) orthogonally
        val itemReminder = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
        ).reminder
        val itemAutoRestore = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 22,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            onlyIfUnchecked = false,
            scheduleKind = "AUTO_RESTORE",
        ).reminder

        h.ports.scheduled.clear()
        h.events.clear()
        val itemAlwaysOn = h.repo.saveLiveUpdateSchedule(
            checklistId = listId,
            itemId = itemId,
            isAlwaysOn = true,
            hour = 0,
            minute = 0,
            repeatDaysBitmask = 0,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "icon:wallet",
        ).reminder

        assertEquals("LIVE_UPDATE", itemAlwaysOn.scheduleKind)
        assertTrue(itemAlwaysOn.isEnabled)
        assertTrue(itemAlwaysOn.liveUpdateEnabled)
        assertNull(itemAlwaysOn.windowEndMinuteOfDay)
        assertEquals(0L, itemAlwaysOn.triggerEpochMillis)
        assertEquals("icon:wallet", itemAlwaysOn.liveIconEmoji)
        assertTrue("24hr always-on must not schedule ringing alarm", h.ports.scheduled.isEmpty())
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("live_update_notify"))

        // All 3 schedules coexist on the same item
        assertEquals(3, h.reminderDao.getItemSchedules(itemId).size)
        assertNotNull(h.reminderDao.getReminderById(itemReminder.id))
        assertNotNull(h.reminderDao.getReminderById(itemAutoRestore.id))
        assertNotNull(h.reminderDao.getReminderById(itemAlwaysOn.id))

        // Updating KIND_LIVE_UPDATE to a finite window does not touch KIND_REMINDER or KIND_AUTO_RESTORE
        h.ports.scheduled.clear()
        val itemFiniteLive = h.repo.saveLiveUpdateSchedule(
            checklistId = listId,
            itemId = itemId,
            isAlwaysOn = false,
            hour = 8,
            minute = 30,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            windowEndMinuteOfDay = 600,
            liveIconEmoji = "🔑",
        ).reminder
        assertEquals(itemAlwaysOn.id, itemFiniteLive.id)
        assertEquals("LIVE_UPDATE", itemFiniteLive.scheduleKind)
        assertEquals(600, itemFiniteLive.windowEndMinuteOfDay)
        assertTrue(itemFiniteLive.triggerEpochMillis > h.clockBox[0])
        assertEquals(listOf(itemFiniteLive.id), h.ports.scheduled.map { it.id })
        assertEquals(3, h.reminderDao.getItemSchedules(itemId).size)

        // Invalid non-null windowEndMinuteOfDay (equal to start) must NOT fall back to 24hr always-on
        h.ports.scheduled.clear()
        val invalidWindow = h.repo.saveLiveUpdateSchedule(
            checklistId = listId,
            itemId = itemId,
            isAlwaysOn = false,
            hour = 8,
            minute = 30,
            repeatDaysBitmask = 0,
            windowEndMinuteOfDay = 510,
            liveIconEmoji = "🔑",
        ).reminder
        assertFalse(invalidWindow.liveUpdateEnabled)
        assertFalse(invalidWindow.isEnabled)
        assertNull(invalidWindow.windowEndMinuteOfDay)
        assertTrue(h.ports.scheduled.isEmpty())

        // Disabling item KIND_LIVE_UPDATE preserves KIND_REMINDER and KIND_AUTO_RESTORE
        val disabledItemLive = h.repo.disableLiveUpdateSchedule(checklistId = listId, itemId = itemId)
        assertNotNull(disabledItemLive)
        assertNull(h.reminderDao.getItemLevelReminder(itemId, "LIVE_UPDATE"))
        assertNotNull(h.reminderDao.getItemLevelReminder(itemId, "REMINDER"))
        assertNotNull(h.reminderDao.getItemLevelReminder(itemId, "AUTO_RESTORE"))

        // 2. Checklist holds KIND_REMINDER and KIND_LIVE_UPDATE (24hr always-on) orthogonally
        val checklistReminder = h.repo.upsertReminder(
            checklistId = listId,
            itemId = null,
            hour = 9,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
        ).reminder
        // Legacy KIND_REMINDER with null windowEndMinuteOfDay still sanitizes liveUpdateEnabled to false
        assertFalse(checklistReminder.liveUpdateEnabled)

        h.ports.scheduled.clear()
        val checklistAlwaysOn = h.repo.saveLiveUpdateSchedule(
            checklistId = listId,
            itemId = null,
            isAlwaysOn = true,
            hour = 0,
            minute = 0,
            repeatDaysBitmask = 0,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "icon:luggage",
        ).reminder
        assertEquals("LIVE_UPDATE", checklistAlwaysOn.scheduleKind)
        assertTrue(checklistAlwaysOn.isEnabled)
        assertTrue(checklistAlwaysOn.liveUpdateEnabled)
        assertNull(checklistAlwaysOn.windowEndMinuteOfDay)
        assertEquals("icon:luggage", checklistAlwaysOn.liveIconEmoji)
        assertTrue(h.ports.scheduled.isEmpty())
        assertNotNull(h.reminderDao.getChecklistLevelSchedule(listId, "REMINDER"))
        assertNotNull(h.reminderDao.getChecklistLevelSchedule(listId, "LIVE_UPDATE"))

        // Disabling checklist KIND_LIVE_UPDATE keeps checklist KIND_REMINDER intact
        h.repo.disableLiveUpdateSchedule(checklistId = listId, itemId = null)
        assertNull(h.reminderDao.getChecklistLevelSchedule(listId, "LIVE_UPDATE"))
        assertNotNull(h.reminderDao.getChecklistLevelSchedule(listId, "REMINDER"))
    }

    @Test
    fun importFullChecklist_preservesLiveUpdateAlwaysOnAndFiniteWithoutSchedulingAlwaysOnAlarm() = runBlocking {
        val zone = ZoneId.of("UTC")
        val h = createHarness(
            initialNowMillis = ZonedDateTime.of(LocalDate.of(2026, 9, 1), LocalTime.of(7, 0), zone).toInstant().toEpochMilli(),
            zone = zone,
        )
        val payload = FullChecklistTransferPayload(
            checklistName = "常駐還原",
            items = listOf(TransferItemSpec(localId = 1, label = "鑰匙")),
            checklistTags = emptyList(),
            referencedGlobalTags = emptyList(),
            reminders = listOf(
                TransferReminderSpec(
                    itemLocalId = null,
                    hour = 0,
                    minute = 0,
                    repeatDaysBitmask = 0,
                    onlyIfUnchecked = true,
                    isEnabled = true,
                    scheduleKind = "LIVE_UPDATE",
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = null,
                    liveIconEmoji = "icon:luggage",
                ),
                TransferReminderSpec(
                    itemLocalId = 1,
                    hour = 8,
                    minute = 0,
                    repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
                    onlyIfUnchecked = true,
                    isEnabled = true,
                    scheduleKind = "LIVE_UPDATE",
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 600,
                    liveIconEmoji = "icon:key",
                ),
            ),
        )
        h.ports.scheduled.clear()
        h.repo.importFullChecklist(payload, fallbackChecklistName = "Fallback")

        val imported = h.reminderDao.getAllReminders()
        assertEquals(2, imported.size)
        val alwaysOn = imported.first { it.itemId == null }
        val finite = imported.first { it.itemId != null }

        assertEquals("LIVE_UPDATE", alwaysOn.scheduleKind)
        assertTrue(alwaysOn.isEnabled)
        assertTrue(alwaysOn.liveUpdateEnabled)
        assertNull(alwaysOn.windowEndMinuteOfDay)
        assertEquals(0L, alwaysOn.triggerEpochMillis)
        assertEquals("icon:luggage", alwaysOn.liveIconEmoji)

        assertEquals("LIVE_UPDATE", finite.scheduleKind)
        assertTrue(finite.isEnabled)
        assertTrue(finite.liveUpdateEnabled)
        assertEquals(600, finite.windowEndMinuteOfDay)
        assertTrue(finite.triggerEpochMillis > h.clockBox[0])

        // Only the finite-window schedule registers a start alarm; 24hr always-on schedules 0 alarms
        assertEquals(listOf(finite.id), h.ports.scheduled.map { it.id })
    }

    @Test
    fun upsertItemReminder_syncsFiniteLiveUpdateAndAutoDisablesOnStartEndCollision() = runBlocking {
        val zone = ZoneId.of("UTC")
        val initialNow = ZonedDateTime.of(LocalDate.of(2026, 9, 1), LocalTime.of(7, 0), zone)
            .toInstant()
            .toEpochMilli()
        val h = createHarness(initialNowMillis = initialNow, zone = zone)
        val listId = h.repo.addChecklist("通勤")
        val itemId = h.repo.addItem(listId, "帶藥")

        // 1. Create initial item KIND_REMINDER (08:00 weekdays) + finite KIND_LIVE_UPDATE (08:00 -> 10:00 = 600)
        h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 62,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
        )
        val initialLive = h.repo.saveLiveUpdateSchedule(
            checklistId = listId,
            itemId = itemId,
            isAlwaysOn = false,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 62,
            windowEndMinuteOfDay = 600,
            liveIconEmoji = "icon:medical",
        ).reminder

        // 2. Update item KIND_REMINDER to 09:15 daily -> paired finite KIND_LIVE_UPDATE syncs start/repeat in same tx
        h.ports.scheduled.clear()
        h.ports.cancelledIds.clear()
        h.events.clear()
        val syncedResult = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 9,
            minute = 15,
            repeatDaysBitmask = 127,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
        )
        val syncedLive = syncedResult.syncedLiveUpdate
        assertNotNull(syncedLive)
        assertNull(syncedResult.disabledLiveUpdate)
        assertEquals(initialLive.id, syncedLive!!.id)
        assertEquals(9, syncedLive.hour)
        assertEquals(15, syncedLive.minute)
        assertEquals(127, syncedLive.repeatDaysBitmask)
        assertEquals(600, syncedLive.windowEndMinuteOfDay)
        assertEquals("icon:medical", syncedLive.liveIconEmoji)
        assertTrue(syncedLive.triggerEpochMillis > initialNow)
        assertEquals(listOf(syncedResult.reminder.id, syncedLive.id), h.ports.scheduled.map { it.id })
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("schedule:${syncedLive.id}"))

        // 3. Update item KIND_REMINDER to 10:00 (600 == windowEndMinuteOfDay) -> collision auto-disables KIND_LIVE_UPDATE
        h.ports.scheduled.clear()
        h.ports.cancelledIds.clear()
        h.events.clear()
        val collisionResult = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 10,
            minute = 0,
            repeatDaysBitmask = 127,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
        )
        assertNull(collisionResult.syncedLiveUpdate)
        assertNotNull(collisionResult.disabledLiveUpdate)
        assertEquals(initialLive.id, collisionResult.disabledLiveUpdate!!.id)
        assertNull(h.reminderDao.getItemLevelReminder(itemId, "LIVE_UPDATE"))
        assertEquals(listOf(collisionResult.reminder.id, initialLive.id), h.ports.cancelledIds)
        assertEquals(listOf(collisionResult.reminder.id), h.ports.scheduled.map { it.id })
        assertTrue(h.events.indexOf("tx_commit") < h.events.indexOf("cancel:${initialLive.id}"))

        // 4. 24hr always-on KIND_LIVE_UPDATE (windowEndMinuteOfDay == null) is untouched when KIND_REMINDER updates
        val alwaysOn = h.repo.saveLiveUpdateSchedule(
            checklistId = listId,
            itemId = itemId,
            isAlwaysOn = true,
            hour = 0,
            minute = 0,
            repeatDaysBitmask = 0,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "💊",
        ).reminder
        h.ports.scheduled.clear()
        h.ports.cancelledIds.clear()
        val afterAlwaysOnUpdate = h.repo.upsertReminder(
            checklistId = listId,
            itemId = itemId,
            hour = 0,
            minute = 0,
            repeatDaysBitmask = 127,
            onlyIfUnchecked = true,
            scheduleKind = "REMINDER",
        )
        assertNull(afterAlwaysOnUpdate.syncedLiveUpdate)
        assertNull(afterAlwaysOnUpdate.disabledLiveUpdate)
        val stillAlwaysOn = h.reminderDao.getItemLevelReminder(itemId, "LIVE_UPDATE")
        assertNotNull(stillAlwaysOn)
        assertEquals(alwaysOn.id, stillAlwaysOn!!.id)
        assertNull(stillAlwaysOn.windowEndMinuteOfDay)
        assertTrue(stillAlwaysOn.isEnabled)
    }
}
