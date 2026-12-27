package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupChecklistEntry
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.TransferItemSpec
import com.example.totalcheck.data.parser.TransferTagSpec
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.repository.AppBackupDbChecklistResult
import com.example.totalcheck.data.repository.AppBackupDbImportResult
import com.example.totalcheck.testutil.FakeMainPreferencesPort
import com.example.totalcheck.testutil.FakeMainRepositoryPort
import com.example.totalcheck.testutil.FakeMainWidgetPort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext

/**
 * Pure JVM tests covering [BackupTransferCoordinator] atomic overwrite vs merge restore,
 * main-dispatcher state-reset ordering, failure rollback preservation, and clipboard import flows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupTransferCoordinatorTest {

    private class TaggedDispatcher(
        private val tag: String,
        private val trace: MutableList<String>,
    ) : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            trace.add("dispatch:$tag")
            block.run()
        }
    }

    private fun samplePayload(
        listName: String = "Restored List",
        isDarkMode: Boolean = false,
        customPrimaryArgb: Int? = 0xFF10B981.toInt(),
    ): AppBackupPayload {
        val entry = AppBackupChecklistEntry(
            name = listName,
            sortOrder = 0,
            displayConfig = ChecklistDisplayConfig(uncheckedLabel = "待確認"),
            checklistTags = listOf(TransferTagSpec(name = "裝備", iconKey = "backpack")),
            items = listOf(
                TransferItemSpec(localId = 1, label = "Passport", isChecked = false, sortOrder = 0),
                TransferItemSpec(localId = 2, label = "Old Ticket", isChecked = true, sortOrder = 1, isArchived = true),
            ),
            reminders = emptyList(),
        )
        return AppBackupPayload(
            exportedAtMillis = 1_770_000_000_000L,
            schemaVersion = 1,
            preferences = AppBackupPreferences(
                isDarkMode = isDarkMode,
                useDynamicColor = false,
                appLanguage = AppLanguage.ZH_HANT,
                haptics = HapticSettings(),
                sounds = SoundSettings(),
                customPrimaryArgb = customPrimaryArgb,
                customTertiaryArgb = null,
            ),
            globalTags = listOf(TransferTagSpec(name = "重要", iconKey = "star")),
            checklists = listOf(entry),
        )
    }

    @Test
    fun applyAppBackup_overwriteResetsStateOnMainDispatcherOnlyAfterDbAndPrefsSucceed() = runTest(UnconfinedTestDispatcher()) {
        val baseDispatcher = UnconfinedTestDispatcher(testScheduler)
        val events = ArrayList<String>()
        val ioDispatcher = TaggedDispatcher("io", events)
        val mainDispatcher = TaggedDispatcher("main", events)

        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Old", sortOrder = 0)),
        )
        val prefs = FakeMainPreferencesPort()
        val widgetPort = FakeMainWidgetPort()
        val store = OptimisticOverlayStore(backgroundScope, repo, baseDispatcher, SharingStarted.Eagerly)
        val tagFilterCoordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
        )
        tagFilterCoordinator.selectFilterTag("重要", checklistId = 1L)
        tagFilterCoordinator.toggleFilterUncheckedOnly(2L)
        assertEquals(setOf("重要"), tagFilterCoordinator.filterStateFor(1L).selectedTags)
        assertEquals(true, tagFilterCoordinator.filterStateFor(2L).showUncheckedOnly)

        val payload = samplePayload()
        repo.onImportAppBackupOverwrite = { p, _ ->
            events.add("db_overwrite")
            AppBackupDbImportResult(
                importedChecklists = listOf(AppBackupDbChecklistResult(checklistId = 42L, entry = p.checklists.first())),
                activeItemCount = 1,
                archivedItemCount = 1,
                reminderCount = 0,
            )
        }
        prefs.onApplyFullBackupPreferences = { _, globalTags, pools, configs ->
            events.add("prefs_overwrite")
            prefs.tagPoolFlow.value = globalTags
            prefs.checklistTagPoolsFlow.value = pools
            prefs.checklistDisplayConfigsFlow.value = configs
        }

        val restoredThemes = ArrayList<ThemeConfig>()
        val scrolledIds = ArrayList<Long>()
        val coordinator = BackupTransferCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            widgetPort = widgetPort,
            ioDispatcher = ioDispatcher,
            mainDispatcher = mainDispatcher,
            checklists = store.checklists,
            itemsByChecklist = store.itemsByChecklist,
            archivedItemsByChecklist = store.archivedItemsByChecklist,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            reminders = MutableStateFlow(emptyList<ReminderEntity>()),
            checklistDisplayConfigs = prefs.checklistDisplayConfigsFlow,
            onOverwriteResetState = {
                events.add("reset_state")
                tagFilterCoordinator.clearAllForOverwrite()
            },
            onThemeRestored = { theme ->
                events.add("restore_theme")
                restoredThemes.add(theme)
            },
            onSelectAndScrollChecklist = { id ->
                events.add("scroll:$id")
                scrolledIds.add(id)
            },
        )

        var outcomeResult: Result<AppBackupImportOutcome>? = null
        coordinator.applyAppBackup(
            payload = payload,
            overwriteExisting = true,
            applyPreferences = true,
            fallbackChecklistName = "Fallback",
        ) { outcomeResult = it }
        advanceUntilIdle()

        val outcome = outcomeResult!!.getOrThrow()
        assertTrue(outcome.isOverwrite)
        assertEquals(1, outcome.checklistCount)
        assertEquals(1, outcome.activeItemCount)
        assertEquals(1, outcome.archivedItemCount)
        assertEquals(1, outcome.globalTagCount)

        // Filter state map cleared and checklist tag pool/display config mapped to new DB checklistId=42
        assertEquals(emptyMap<Long, ChecklistFilterState>(), tagFilterCoordinator.filterStatesByChecklist.value)
        assertEquals(listOf(42L), scrolledIds)
        assertEquals(1, restoredThemes.size)
        assertFalse(restoredThemes.first().isDarkMode)
        assertEquals(1, widgetPort.themeChanges.size)
        assertEquals(1, widgetPort.dataChangeCount)
        assertEquals("待確認", prefs.checklistDisplayConfigsFlow.value[42L]?.uncheckedLabel)
        assertEquals(listOf("裝備"), prefs.checklistTagPoolsFlow.value[42L]?.map { it.name })

        // Ordering invariant: DB overwrite -> Prefs overwrite -> dispatch:main -> reset_state -> restore_theme -> scroll
        assertTrue(events.indexOf("db_overwrite") < events.indexOf("prefs_overwrite"))
        assertTrue(events.indexOf("prefs_overwrite") < events.indexOf("dispatch:main"))
        assertTrue(events.indexOf("dispatch:main") < events.indexOf("reset_state"))
        assertTrue(events.indexOf("reset_state") < events.indexOf("scroll:42"))
        store.closeAndJoin()
    }

    @Test
    fun applyAppBackup_overwriteFailurePreservesFilterStateAndSkipsResetAndWidgetNotify() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Existing", sortOrder = 0)),
        )
        val prefs = FakeMainPreferencesPort()
        val widgetPort = FakeMainWidgetPort()
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val tagFilterCoordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
        )
        tagFilterCoordinator.selectFilterTag("重要", checklistId = 1L)
        tagFilterCoordinator.toggleFilterUncheckedOnly(2L)

        val payload = samplePayload()
        repo.onImportAppBackupOverwrite = { p, _ ->
            AppBackupDbImportResult(
                importedChecklists = listOf(AppBackupDbChecklistResult(99L, p.checklists.first())),
                activeItemCount = 1,
                archivedItemCount = 0,
                reminderCount = 0,
            )
        }
        prefs.onApplyFullBackupPreferences = { _, _, _, _ ->
            throw IllegalStateException("DataStore write failure")
        }

        var resetInvoked = false
        var themeRestored = false
        var scrolled = false
        val coordinator = BackupTransferCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            widgetPort = widgetPort,
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            checklists = store.checklists,
            itemsByChecklist = store.itemsByChecklist,
            archivedItemsByChecklist = store.archivedItemsByChecklist,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            reminders = MutableStateFlow(emptyList()),
            checklistDisplayConfigs = prefs.checklistDisplayConfigsFlow,
            onOverwriteResetState = {
                resetInvoked = true
                tagFilterCoordinator.clearAllForOverwrite()
            },
            onThemeRestored = { themeRestored = true },
            onSelectAndScrollChecklist = { scrolled = true },
        )

        var result: Result<AppBackupImportOutcome>? = null
        coordinator.applyAppBackup(
            payload = payload,
            overwriteExisting = true,
            applyPreferences = true,
            fallbackChecklistName = "Fallback",
        ) { result = it }
        advanceUntilIdle()

        assertTrue(result!!.isFailure)
        assertFalse(resetInvoked)
        assertFalse(themeRestored)
        assertFalse(scrolled)
        assertEquals(0, widgetPort.dataChangeCount)
        assertEquals(setOf("重要"), tagFilterCoordinator.filterStateFor(1L).selectedTags)
        assertEquals(true, tagFilterCoordinator.filterStateFor(2L).showUncheckedOnly)
        store.closeAndJoin()
    }

    @Test
    fun applyAppBackup_mergeHonorsApplyPreferencesFlagAndNeverResetsExistingFilters() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Existing", sortOrder = 0)),
        )
        val prefs = FakeMainPreferencesPort(
            initialTags = listOf(TagDefinition("既有", "star", TagScope.GLOBAL)),
        )
        val widgetPort = FakeMainWidgetPort()
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)

        val payload = samplePayload(listName = "Merged")
        repo.onImportAppBackupMerge = { p, _ ->
            AppBackupDbImportResult(
                importedChecklists = listOf(AppBackupDbChecklistResult(77L, p.checklists.first())),
                activeItemCount = 1,
                archivedItemCount = 1,
                reminderCount = 0,
            )
        }

        var passedBackupPrefs: AppBackupPreferences? = payload.preferences
        prefs.onApplyMergedBackupPreferences = { backupPrefs, _, _, _ ->
            passedBackupPrefs = backupPrefs
        }

        var resetInvoked = false
        val restoredThemes = ArrayList<ThemeConfig>()
        val scrolledIds = ArrayList<Long>()
        val coordinator = BackupTransferCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            widgetPort = widgetPort,
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            checklists = store.checklists,
            itemsByChecklist = store.itemsByChecklist,
            archivedItemsByChecklist = store.archivedItemsByChecklist,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            reminders = MutableStateFlow(emptyList()),
            checklistDisplayConfigs = prefs.checklistDisplayConfigsFlow,
            onOverwriteResetState = { resetInvoked = true },
            onThemeRestored = { restoredThemes.add(it) },
            onSelectAndScrollChecklist = { scrolledIds.add(it) },
        )

        // 1. Merge with applyPreferences = false -> passes null backupPrefs & skips theme restore
        var mergeWithoutPrefs: Result<AppBackupImportOutcome>? = null
        coordinator.applyAppBackup(
            payload = payload,
            overwriteExisting = false,
            applyPreferences = false,
            fallbackChecklistName = "Fallback",
        ) { mergeWithoutPrefs = it }
        advanceUntilIdle()

        assertFalse(mergeWithoutPrefs!!.getOrThrow().isOverwrite)
        assertNull(passedBackupPrefs)
        assertFalse(resetInvoked)
        assertTrue(restoredThemes.isEmpty())
        assertEquals(listOf(77L), scrolledIds)
        assertEquals(1, widgetPort.dataChangeCount)

        // 2. Merge with applyPreferences = true -> passes payload.preferences & restores theme
        var mergeWithPrefs: Result<AppBackupImportOutcome>? = null
        coordinator.applyAppBackup(
            payload = payload,
            overwriteExisting = false,
            applyPreferences = true,
            fallbackChecklistName = "Fallback",
        ) { mergeWithPrefs = it }
        advanceUntilIdle()

        assertTrue(mergeWithPrefs!!.isSuccess)
        assertEquals(payload.preferences, passedBackupPrefs)
        assertFalse(resetInvoked)
        assertEquals(1, restoredThemes.size)
        assertEquals(1, widgetPort.themeChanges.size)
        assertEquals(2, widgetPort.dataChangeCount)
        store.closeAndJoin()
    }

    @Test
    fun importFromClipboardText_handlesEmptyInvalidJsonPlainTextAndUndo() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
        )
        repo.onAppendItemsToChecklist = { checklistId, drafts ->
            drafts.mapIndexed { idx, draft ->
                val id = 100L + idx
                repo.itemsFlow.value = repo.itemsFlow.value + CheckItemEntity(
                    id = id,
                    checklistId = checklistId,
                    label = draft.label,
                    isChecked = draft.isChecked,
                    sortOrder = idx,
                )
                id
            }
        }
        val prefs = FakeMainPreferencesPort()
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val coordinator = BackupTransferCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            widgetPort = FakeMainWidgetPort(),
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            checklists = store.checklists,
            itemsByChecklist = store.itemsByChecklist,
            archivedItemsByChecklist = store.archivedItemsByChecklist,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
            reminders = MutableStateFlow(emptyList()),
            checklistDisplayConfigs = prefs.checklistDisplayConfigsFlow,
            onOverwriteResetState = {},
            onThemeRestored = {},
            onSelectAndScrollChecklist = {},
        )

        var emptyOutcome: ClipboardImportOutcome? = null
        coordinator.importFromClipboardText(1L, "   \n  ", "Fallback") { emptyOutcome = it }
        advanceUntilIdle()
        assertEquals(ClipboardImportOutcome.EmptyClipboard, emptyOutcome)

        var invalidOutcome: ClipboardImportOutcome? = null
        coordinator.importFromClipboardText(
            1L,
            """{"format": "totalcheck.checklist.v1", "items": [broken""",
            "Fallback",
        ) { invalidOutcome = it }
        advanceUntilIdle()
        assertTrue(invalidOutcome is ClipboardImportOutcome.InvalidJson)

        var appendedOutcome: ClipboardImportOutcome? = null
        coordinator.importFromClipboardText(1L, "- [ ] Passport\n- [x] Keys", "Fallback") { appendedOutcome = it }
        advanceUntilIdle()
        val appended = appendedOutcome as ClipboardImportOutcome.AppendedItems
        assertEquals(2, appended.count)
        assertEquals(listOf(100L, 101L), appended.insertedItemIds)
        assertEquals(2, repo.itemsFlow.value.size)

        coordinator.undoBulkImportedItems(appended.insertedItemIds)
        advanceUntilIdle()
        assertTrue(repo.itemsFlow.value.isEmpty())
        store.closeAndJoin()
    }
}
