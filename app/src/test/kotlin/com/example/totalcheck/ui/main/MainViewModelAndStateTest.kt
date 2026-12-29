package com.example.totalcheck.ui.main

import com.example.totalcheck.data.liveupdate.LiveSessionStartStatus
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.repository.ReminderLongPressOutcome
import com.example.totalcheck.data.repository.ReminderLongPressResult
import com.example.totalcheck.data.repository.UpsertReminderResult
import com.example.totalcheck.testutil.FakeMainLiveUpdatePort
import com.example.totalcheck.testutil.FakeMainNotificationPort
import com.example.totalcheck.testutil.FakeMainPreferencesPort
import com.example.totalcheck.testutil.FakeMainRepositoryPort
import com.example.totalcheck.testutil.FakeMainWidgetPort
import com.example.totalcheck.ui.main.reminder.SmartTimeInputState
import com.example.totalcheck.ui.main.reminder.applySmartBackspace
import com.example.totalcheck.ui.main.reminder.applySmartDigit
import com.example.totalcheck.ui.main.reminder.resolveSmartTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * Pure JVM coroutine tests covering [SmartTimeInputState], [ChecklistFilterState],
 * [TagFilterCoordinator], and [MainViewModel] state slices with deterministic virtual time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelAndStateTest {

    // ---- SmartTimeInputState (4-slot direct entry) tests ----

    @Test
    fun smartTimeInput_autoPadsSingleHourDigitGreaterThanTwoAndSingleMinuteDigitGreaterThanFive() {
        val state = SmartTimeInputState()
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
        val otherTag = TagDefinition("其他", "bolt", TagScope.GLOBAL)
        val item1 = CheckItemEntity(id = 1L, checklistId = 1L, label = "Passport", tags = "重要")
        val item2 = CheckItemEntity(id = 2L, checklistId = 2L, label = "Wallet", tags = "重要")
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(
                ChecklistEntity(id = 1L, name = "Trip", sortOrder = 0),
                ChecklistEntity(id = 2L, name = "Work", sortOrder = 1),
                ChecklistEntity(id = 3L, name = "Home", sortOrder = 2),
            ),
            initialItems = listOf(item1, item2),
        )
        val prefs = FakeMainPreferencesPort(initialTags = listOf(originalTag, otherTag))
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val coordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
        )
        advanceUntilIdle()
        coordinator.selectFilterTag("重要", checklistId = 1L)
        coordinator.selectFilterTag("重要", checklistId = 2L)
        coordinator.selectFilterTag("其他", checklistId = 3L)

        // Case 1: Preferences returns false (race-condition duplicate) -> optimistic filter & item tags roll back
        prefs.onUpdateTagInPool = { _, _ -> false }
        var outcome1: UpdateTagOutcome? = null
        coordinator.updateTagInPool(originalTag, newName = "必帶", newIconKey = "bolt") { outcome1 = it }
        advanceUntilIdle()
        assertEquals(UpdateTagOutcome.DuplicateName, outcome1)
        assertEquals(setOf("重要"), coordinator.filterStateFor(1L).selectedTags)
        assertEquals(setOf("重要"), coordinator.filterStateFor(2L).selectedTags)
        assertEquals(setOf("其他"), coordinator.filterStateFor(3L).selectedTags)
        assertEquals("重要", store.itemsByChecklist.value[1L]!!.first().tags)

        // Case 2: Preferences throws IllegalStateException -> rolls back cleanly to NoChange across affected lists
        prefs.onUpdateTagInPool = { _, _ -> throw IllegalStateException("datastore write failed") }
        var outcome2: UpdateTagOutcome? = null
        coordinator.updateTagInPool(originalTag, newName = "必帶", newIconKey = "bolt") { outcome2 = it }
        advanceUntilIdle()
        assertEquals(UpdateTagOutcome.NoChange, outcome2)
        assertEquals(setOf("重要"), coordinator.filterStateFor(1L).selectedTags)
        assertEquals(setOf("重要"), coordinator.filterStateFor(2L).selectedTags)
        assertEquals(setOf("其他"), coordinator.filterStateFor(3L).selectedTags)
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
        )
        advanceUntilIdle()
        coordinator.selectFilterTag("重要", checklistId = 1L)

        var outcome: UpdateTagOutcome? = null
        coordinator.updateTagInPool(originalTag, newName = "核心", newIconKey = "bolt") { outcome = it }
        advanceUntilIdle()

        assertEquals(UpdateTagOutcome.NoChange, outcome)
        // DataStore pool compensated back to original tag name and icon
        assertEquals(listOf(originalTag), prefs.tagPoolFlow.value)
        assertEquals(setOf("重要"), coordinator.filterStateFor(1L).selectedTags)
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

        // When item already has 2 different tags, quickToggle reports LimitReached
        val fullItem = repo.itemsFlow.value.first().copy(tags = "其他1,其他2")
        repo.itemsFlow.value = listOf(fullItem)
        advanceUntilIdle()
        var r3: QuickTagToggleResult? = null
        coordinator.quickToggleLastAddedTag(1L, fullItem) { r3 = it }
        assertEquals(QuickTagToggleResult.LimitReached, r3)

        // Delete active filter tag prunes default entry and undo restore brings back both pool entry and active filter
        repo.itemsFlow.value = listOf(item.copy(tags = "#list:電池"))
        advanceUntilIdle()
        coordinator.selectFilterTag("#list:電池", checklistId = 1L)
        var snapshot: DeletedTagSnapshot? = null
        coordinator.deleteTagFromPool(tagLocal, checklistId = 1L) { snapshot = it }
        advanceUntilIdle()
        assertNull(coordinator.filterStatesByChecklist.value[1L])
        assertEquals(setOf(1L), snapshot!!.affectedFilterChecklistIds)
        assertEquals("", repo.itemsFlow.value.first().tags)

        coordinator.restoreDeletedTag(snapshot!!)
        advanceUntilIdle()
        assertEquals(setOf("#list:電池"), coordinator.filterStateFor(1L).selectedTags)
        assertEquals(1L, coordinator.filterStateFor(1L).selectedTagChecklistId)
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
    fun mainViewModel_deleteChecklistGuardsLastListSupportsUndoAndIsolatesPerChecklistFilters() {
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
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.filterStatesByChecklist.collect() }
                advanceTimeBy(700L)
                runCurrent()

                // Each checklist maintains independent filter state across tab switches
                vm.toggleFilterUncheckedOnly(1L)
                vm.selectFilterTag("重要", checklistId = 1L)
                vm.selectChecklist(2L)
                vm.selectFilterTag("#list:專屬", checklistId = 2L)

                assertEquals(true, vm.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
                assertEquals(setOf("重要"), vm.filterStatesByChecklist.value[1L]?.selectedTags)
                assertEquals(false, vm.filterStatesByChecklist.value[2L]?.showUncheckedOnly)
                assertEquals(setOf("#list:專屬"), vm.filterStatesByChecklist.value[2L]?.selectedTags)

                // Switching back to checklist 1 preserves checklist 2's independent filter
                vm.selectChecklist(1L)
                assertEquals(true, vm.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
                assertEquals(setOf("重要"), vm.filterStatesByChecklist.value[1L]?.selectedTags)
                assertEquals(setOf("#list:專屬"), vm.filterStatesByChecklist.value[2L]?.selectedTags)

                // Deleting list2 prunes orphan filter key 2L while preserving list1 filter and capturing preferences snapshot
                var undoSnapshot: DeletedChecklistUndoSnapshot? = null
                vm.deleteChecklist(list2) { undoSnapshot = it }
                runCurrent()
                assertEquals(listOf(list1), repo.checklistsFlow.value)
                assertNull(vm.filterStatesByChecklist.value[2L])
                assertEquals(true, vm.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
                assertEquals(setOf("重要"), vm.filterStatesByChecklist.value[1L]?.selectedTags)
                assertEquals(1, undoSnapshot!!.tagPool.size)
                assertEquals("待買", undoSnapshot.displayConfig!!.uncheckedLabel)

                // Guard: attempting to delete the last remaining checklist is blocked
                var lastDeleted = false
                vm.deleteChecklist(list1) { lastDeleted = true }
                runCurrent()
                assertFalse(lastDeleted)
                assertEquals(listOf(list1), repo.checklistsFlow.value)

                // Undo restores checklist2 along with its tag pool and display config without resurrecting deleted filter key
                vm.restoreChecklist(undoSnapshot)
                runCurrent()
                assertEquals(listOf(1L, 2L), repo.checklistsFlow.value.map { it.id })
                assertNull(vm.filterStatesByChecklist.value[2L])
                assertEquals(1, prefs.checklistTagPoolsFlow.value[2L]?.size)
                assertEquals("待買", prefs.checklistDisplayConfigsFlow.value[2L]?.uncheckedLabel)
                assertEquals(2L, vm.pendingScrollToChecklistId.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_startManualLiveSessionGuardsEmptyAndAllCheckedAndStartsValidChecklist() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(
                        ChecklistEntity(id = 1L, name = "Empty", sortOrder = 0),
                        ChecklistEntity(id = 2L, name = "Done", sortOrder = 1),
                        ChecklistEntity(id = 3L, name = "Active", sortOrder = 2),
                    ),
                    initialItems = listOf(
                        CheckItemEntity(id = 20L, checklistId = 2L, label = "Keys", isChecked = true, sortOrder = 0),
                        CheckItemEntity(id = 30L, checklistId = 3L, label = "Wallet", isChecked = false, sortOrder = 0),
                        CheckItemEntity(id = 31L, checklistId = 3L, label = "Archived", isChecked = true, isArchived = true, sortOrder = 1),
                    ),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = FakeMainPreferencesPort(),
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.itemsByChecklist.collect() }
                runCurrent()

                var emptyOutcome: ManualLiveSessionStartOutcome? = null
                vm.startManualLiveSession(1L) { emptyOutcome = it }
                runCurrent()
                assertEquals(ManualLiveSessionStartOutcome.EmptyChecklist, emptyOutcome)

                var doneOutcome: ManualLiveSessionStartOutcome? = null
                vm.startManualLiveSession(2L) { doneOutcome = it }
                runCurrent()
                assertEquals(ManualLiveSessionStartOutcome.AlreadyCompleted, doneOutcome)
                assertTrue(livePort.startedSessions.isEmpty())

                var startedOutcome: ManualLiveSessionStartOutcome? = null
                vm.startManualLiveSession(3L, durationMinutes = 60L) { startedOutcome = it }
                runCurrent()
                assertEquals(ManualLiveSessionStartOutcome.Started, startedOutcome)
                assertEquals(listOf(3L to 60L), livePort.startedSessions)

                var startedFourHours: ManualLiveSessionStartOutcome? = null
                vm.startManualLiveSession(3L, durationMinutes = 240L) { startedFourHours = it }
                runCurrent()
                assertEquals(ManualLiveSessionStartOutcome.Started, startedFourHours)
                assertEquals(listOf(3L to 60L, 3L to 240L), livePort.startedSessions)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_liveUpdateStateStopSessionSaveWindowAndQuickAddSyncWorkTogether() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val activeRecord = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.MANUAL,
                    dismissed = false,
                )
                val dismissedRecord = ActiveLiveSessionRecord(
                    checklistId = 2L,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = true,
                )
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Carry-On", sortOrder = 0))
                )
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(activeRecord, dismissedRecord),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.liveUpdateState.collect() }
                runCurrent()

                assertEquals(mapOf(1L to activeRecord), vm.liveUpdateState.value.activeSessionsByChecklistId)

                var stopped = false
                vm.stopLiveSession(1L) { stopped = it }
                runCurrent()
                assertTrue(stopped)
                assertEquals(listOf(1L), livePort.stoppedChecklistIds)

                var savedReminder: ReminderEntity? = null
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = null,
                    hour = 8,
                    minute = 30,
                    repeatDaysBitmask = 0,
                    onlyIfUnchecked = true,
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 570,
                ) { saved, _ -> savedReminder = saved }
                runCurrent()
                assertTrue(savedReminder!!.liveUpdateEnabled)
                assertEquals(570, savedReminder!!.windowEndMinuteOfDay)
                assertEquals(570, repo.lastUpsertedReminder?.windowEndMinuteOfDay)

                vm.updateQuickAddNotification(enabled = true, checklistId = 1L)
                vm.setLiveUpdateChannelMode(LiveUpdateChannelMode.ANDROID_NATIVE)
                runCurrent()

                assertEquals(QuickAddNotificationSettings(enabled = true, checklistId = 1L), vm.liveUpdateState.value.quickAddSettings)
                assertEquals(LiveUpdateChannelMode.ANDROID_NATIVE, vm.liveUpdateState.value.channelMode)
                assertEquals(1, livePort.syncQuickAddCount)
                assertEquals(1, livePort.syncActiveSessionsCount)
                assertEquals(0, livePort.syncActiveSessionsSilentCount)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_saveSingleItemReminderWithLiveUpdateForwardsEmojiAndEvaluatesImmediately() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Carry-On", sortOrder = 0)),
                    initialItems = listOf(CheckItemEntity(id = 10L, checklistId = 1L, label = "Medicine", sortOrder = 0)),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = FakeMainPreferencesPort(),
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )

                var callbackReminder: ReminderEntity? = null
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 9,
                    minute = 0,
                    repeatDaysBitmask = 0,
                    onlyIfUnchecked = true,
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 600,
                    liveIconEmoji = "icon:medical",
                ) { saved, _ -> callbackReminder = saved }
                runCurrent()

                assertEquals("icon:medical", repo.lastUpsertedReminder?.liveIconEmoji)
                assertEquals(10L, repo.lastUpsertedReminder?.itemId)
                assertEquals("icon:medical", callbackReminder?.liveIconEmoji)
                assertEquals(1, livePort.evaluatedReminders.size)
                assertEquals(1L, livePort.evaluatedReminders[0].checklistId)
                assertEquals(10L, livePort.evaluatedReminders[0].itemId)
                assertEquals("icon:medical", livePort.evaluatedReminders[0].liveIconEmoji)
                assertTrue(livePort.stoppedTargets.isEmpty())
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_saveAutoRestoreReminderNeverEvaluatesOrStopsLiveSession() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val scheduledChecklistSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = null,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                )
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Carry-On", sortOrder = 0)),
                )
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(scheduledChecklistSession),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )

                vm.saveReminder(
                    checklistId = 1L,
                    itemId = null,
                    hour = 4,
                    minute = 0,
                    repeatDaysBitmask = 0b1111111,
                    onlyIfUnchecked = false,
                    scheduleKind = "AUTO_RESTORE",
                    liveUpdateEnabled = false,
                    windowEndMinuteOfDay = null,
                    liveIconEmoji = null,
                )
                runCurrent()

                assertEquals("AUTO_RESTORE", repo.lastUpsertedReminder?.scheduleKind)
                assertFalse(repo.lastUpsertedReminder!!.liveUpdateEnabled)
                assertNull(repo.lastUpsertedReminder?.windowEndMinuteOfDay)
                assertNull(repo.lastUpsertedReminder?.liveIconEmoji)
                assertTrue(livePort.evaluatedReminders.isEmpty())
                assertTrue(livePort.stoppedTargets.isEmpty())
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_disablingOrOutOfWindowLiveUpdateStopsScheduledSessionOnlyAndPreservesManual() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val manualChecklistSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = null,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.MANUAL,
                    dismissed = false,
                )
                val scheduledItemSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = 10L,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                    iconEmoji = "💊",
                )
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Carry-On", sortOrder = 0)),
                )
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(manualChecklistSession, scheduledItemSession),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )

                // Disabling liveUpdate on checklist 1 must NOT stop the MANUAL checklist session
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = null,
                    hour = 8,
                    minute = 0,
                    repeatDaysBitmask = 0,
                    onlyIfUnchecked = true,
                    liveUpdateEnabled = false,
                    windowEndMinuteOfDay = null,
                )
                runCurrent()
                assertTrue(livePort.stoppedTargets.isEmpty())

                // Disabling liveUpdate on item 10 MUST stop its active SCHEDULED session
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 8,
                    minute = 0,
                    repeatDaysBitmask = 0,
                    onlyIfUnchecked = true,
                    liveUpdateEnabled = false,
                    windowEndMinuteOfDay = null,
                )
                runCurrent()
                assertEquals(listOf(1L to 10L), livePort.stoppedTargets)

                // Moving window out of current time (INVALID_WINDOW) stops stale SCHEDULED session
                livePort.stoppedTargets.clear()
                livePort.nextEvaluateStatus = LiveSessionStartStatus.INVALID_WINDOW
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 22,
                    minute = 0,
                    repeatDaysBitmask = 0,
                    onlyIfUnchecked = true,
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 1380,
                    liveIconEmoji = "💊",
                )
                runCurrent()
                assertEquals(1, livePort.evaluatedReminders.size)
                assertEquals(listOf(1L to 10L), livePort.stoppedTargets)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_deleteAndCancelReminderStopActiveScheduledSession() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val itemReminder = ReminderEntity(
                    id = 42L,
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 9,
                    minute = 0,
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 600,
                    liveIconEmoji = "🔑",
                )
                val checklistReminder = ReminderEntity(
                    id = 43L,
                    checklistId = 2L,
                    itemId = null,
                    hour = 9,
                    minute = 0,
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 600,
                )
                val scheduledItemSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = 10L,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                )
                val scheduledChecklistSession = ActiveLiveSessionRecord(
                    checklistId = 2L,
                    itemId = null,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                )
                val repo = FakeMainRepositoryPort(
                    initialReminders = listOf(itemReminder, checklistReminder),
                ).apply {
                    onHandleReminderLongPress = { _, _ ->
                        ReminderLongPressResult(
                            outcome = ReminderLongPressOutcome.CANCELLED,
                            previousReminder = checklistReminder,
                            reminder = null,
                        )
                    }
                }
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(scheduledItemSession, scheduledChecklistSession),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )

                var deletedCalled = false
                vm.deleteReminder(42L) { deletedCalled = true }
                runCurrent()
                assertTrue(deletedCalled)
                assertEquals(listOf(1L to 10L), livePort.stoppedTargets)

                var longPressOutcome: ReminderLongPressOutcome? = null
                vm.handleReminderLongPress(checklistId = 2L, itemId = null) {
                    longPressOutcome = it.outcome
                }
                runCurrent()
                assertEquals(ReminderLongPressOutcome.CANCELLED, longPressOutcome)
                assertEquals(listOf(1L to 10L, 2L to null), livePort.stoppedTargets)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_liveUpdateStateKeepsChecklistMapScopedAndExposesItemSessionsInList() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val checklistSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = null,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.MANUAL,
                    dismissed = false,
                )
                val itemSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = 10L,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                    iconEmoji = "💊",
                )
                val dismissedItemSession = ActiveLiveSessionRecord(
                    checklistId = 1L,
                    itemId = 11L,
                    startAtMillis = 1_000L,
                    endAtMillis = 3_601_000L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = true,
                    iconEmoji = "🔑",
                )
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(checklistSession, itemSession, dismissedItemSession),
                )
                val vm = MainViewModel(
                    repository = FakeMainRepositoryPort(),
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = FakeMainLiveUpdatePort(),
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.liveUpdateState.collect() }
                runCurrent()

                // activeSessionsByChecklistId must strictly exclude item sessions so checklist settings card is never overwritten
                assertEquals(mapOf(1L to checklistSession), vm.liveUpdateState.value.activeSessionsByChecklistId)
                // activeSessions exposes both checklist and single-item visible sessions (excluding dismissed)
                assertEquals(listOf(checklistSession, itemSession), vm.liveUpdateState.value.activeSessions)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun tagFilterCoordinator_globalTagRenameAndDeleteRestoreSyncAcrossMultipleChecklistsAndPruneDefaults() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val tagImportant = TagDefinition("重要", "star", TagScope.GLOBAL)
        val tagOther = TagDefinition("其他", "bolt", TagScope.GLOBAL)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(
                ChecklistEntity(id = 1L, name = "List1", sortOrder = 0),
                ChecklistEntity(id = 2L, name = "List2", sortOrder = 1),
                ChecklistEntity(id = 3L, name = "List3", sortOrder = 2),
            ),
            initialItems = listOf(
                CheckItemEntity(id = 10L, checklistId = 1L, label = "Passport", tags = "重要"),
                CheckItemEntity(id = 20L, checklistId = 2L, label = "Laptop", tags = "重要"),
            ),
        )
        val prefs = FakeMainPreferencesPort(initialTags = listOf(tagImportant, tagOther))
        val store = OptimisticOverlayStore(backgroundScope, repo, dispatcher, SharingStarted.Eagerly)
        val coordinator = TagFilterCoordinator(
            scope = backgroundScope,
            overlayStore = store,
            repository = repo,
            preferences = prefs,
            tagPool = prefs.tagPoolFlow,
            checklistTagPools = prefs.checklistTagPoolsFlow,
        )
        advanceUntilIdle()

        // Default pruning: toggling unchecked on then off removes checklist key from map
        coordinator.toggleFilterUncheckedOnly(1L)
        assertEquals(true, coordinator.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
        coordinator.toggleFilterUncheckedOnly(1L)
        assertNull(coordinator.filterStatesByChecklist.value[1L])

        // Configure filters across 3 checklists: list 1 (unchecked + 重要), list 2 (重要), list 3 (其他)
        coordinator.toggleFilterUncheckedOnly(1L)
        coordinator.selectFilterTag("重要", checklistId = 1L)
        coordinator.selectFilterTag("重要", checklistId = 2L)
        coordinator.selectFilterTag("其他", checklistId = 3L)

        // Rename global tag "重要" -> "核心": updates list 1 & 2, preserves list 1 showUncheckedOnly & list 3 filter
        var renameOutcome: UpdateTagOutcome? = null
        coordinator.updateTagInPool(tagImportant, newName = "核心", newIconKey = "star") { renameOutcome = it }
        advanceUntilIdle()
        assertEquals(UpdateTagOutcome.Updated(TagDefinition("核心", "star", TagScope.GLOBAL)), renameOutcome)
        assertEquals(true, coordinator.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
        assertEquals(setOf("核心"), coordinator.filterStatesByChecklist.value[1L]?.selectedTags)
        assertEquals(setOf("核心"), coordinator.filterStatesByChecklist.value[2L]?.selectedTags)
        assertEquals(setOf("其他"), coordinator.filterStatesByChecklist.value[3L]?.selectedTags)

        // Delete global tag "核心": clears tag on list 1 (keeping showUncheckedOnly) and prunes list 2 to absent
        val renamedTag = TagDefinition("核心", "star", TagScope.GLOBAL)
        var snapshot: DeletedTagSnapshot? = null
        coordinator.deleteTagFromPool(renamedTag, checklistId = null) { snapshot = it }
        advanceUntilIdle()
        assertEquals(setOf(1L, 2L), snapshot!!.affectedFilterChecklistIds)
        assertEquals(true, coordinator.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
        assertEquals(emptySet<String>(), coordinator.filterStatesByChecklist.value[1L]?.selectedTags)
        assertNull(coordinator.filterStatesByChecklist.value[2L])
        assertEquals(setOf("其他"), coordinator.filterStatesByChecklist.value[3L]?.selectedTags)

        // Restore deleted global tag: restores tag filter to both list 1 & list 2 while keeping list 1 showUncheckedOnly
        coordinator.restoreDeletedTag(snapshot!!)
        advanceUntilIdle()
        assertEquals(true, coordinator.filterStatesByChecklist.value[1L]?.showUncheckedOnly)
        assertEquals(setOf("核心"), coordinator.filterStatesByChecklist.value[1L]?.selectedTags)
        assertEquals(setOf("核心"), coordinator.filterStatesByChecklist.value[2L]?.selectedTags)
        assertEquals(setOf("其他"), coordinator.filterStatesByChecklist.value[3L]?.selectedTags)

        // Clear all filters on list 1 removes only key 1L
        coordinator.clearAllFilters(1L)
        assertNull(coordinator.filterStatesByChecklist.value[1L])
        assertEquals(setOf("核心"), coordinator.filterStatesByChecklist.value[2L]?.selectedTags)
        store.closeAndJoin()
    }

    @Test
    fun mainViewModel_reorderUsesTargetChecklistFilterStateIndependently() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(
                        ChecklistEntity(id = 1L, name = "FilteredList", sortOrder = 0),
                        ChecklistEntity(id = 2L, name = "UnfilteredList", sortOrder = 1),
                    ),
                    initialItems = listOf(
                        CheckItemEntity(id = 11L, checklistId = 1L, label = "A", tags = "重要", sortOrder = 0),
                        CheckItemEntity(id = 12L, checklistId = 1L, label = "B", tags = "", sortOrder = 1),
                        CheckItemEntity(id = 13L, checklistId = 1L, label = "C", tags = "重要", sortOrder = 2),
                        CheckItemEntity(id = 21L, checklistId = 2L, label = "X", tags = "重要", sortOrder = 0),
                        CheckItemEntity(id = 22L, checklistId = 2L, label = "Y", tags = "", sortOrder = 1),
                        CheckItemEntity(id = 23L, checklistId = 2L, label = "Z", tags = "重要", sortOrder = 2),
                    ),
                )
                val vm = MainViewModel(
                    repository = repo,
                    preferences = FakeMainPreferencesPort(),
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.itemsByChecklist.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.filterStatesByChecklist.collect() }
                runCurrent()

                // Filter ONLY checklist 1 by global tag "重要" (visible subset on list 1: [11, 13]; hidden: 12 stays at index 1)
                vm.selectFilterTag("重要", checklistId = 1L)

                // Move item 11 down by 1 step on filtered checklist 1 -> swaps slots of visible items [13, 12, 11] (ADR-001)
                vm.moveItemByStep(checklistId = 1L, itemId = 11L, delta = 1, showUncheckedOnly = false)
                runCurrent()
                assertEquals(
                    listOf(13L, 12L, 11L),
                    vm.itemsByChecklist.value[1L]!!.map { it.id },
                )

                // Move item 21 down by 1 step on unfiltered checklist 2 -> adjacent swap [22, 21, 23] unaffected by list 1 filter
                vm.moveItemByStep(checklistId = 2L, itemId = 21L, delta = 1, showUncheckedOnly = false)
                runCurrent()
                assertEquals(
                    listOf(22L, 21L, 23L),
                    vm.itemsByChecklist.value[2L]!!.map { it.id },
                )
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_manualStartUsesTwoHourDefaultWithSavedEmojiAndStopDisablesAlwaysOn() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "CarryOn", sortOrder = 0)),
                    initialItems = listOf(CheckItemEntity(id = 10L, checklistId = 1L, label = "Keys", isChecked = false)),
                    initialReminders = listOf(
                        ReminderEntity(
                            id = 50L,
                            checklistId = 1L,
                            itemId = null,
                            hour = 0,
                            minute = 0,
                            isEnabled = true,
                            scheduleKind = "LIVE_UPDATE",
                            liveUpdateEnabled = true,
                            windowEndMinuteOfDay = null,
                            liveIconEmoji = "icon:luggage",
                        ),
                    ),
                )
                val prefs = FakeMainPreferencesPort(
                    initialChecklistLiveIconEmojis = mapOf(1L to "icon:luggage"),
                    initialActiveLiveSessions = listOf(
                        ActiveLiveSessionRecord(
                            checklistId = 1L,
                            itemId = null,
                            startAtMillis = 1_000L,
                            endAtMillis = 0L,
                            source = LiveSessionSource.SCHEDULED,
                            dismissed = false,
                            iconEmoji = "icon:luggage",
                            isAlwaysOn = true,
                        ),
                    ),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.itemsByChecklist.collect() }
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.liveUpdateState.collect() }
                runCurrent()

                var startOutcome: ManualLiveSessionStartOutcome? = null
                vm.startManualLiveSession(checklistId = 1L) { startOutcome = it }
                runCurrent()

                assertEquals(ManualLiveSessionStartOutcome.Started, startOutcome)
                assertEquals(listOf(1L to 120L), livePort.startedSessions)
                assertEquals(listOf(1L to "icon:luggage"), livePort.startedSessionEmojis)

                var stopped = false
                vm.stopLiveSession(checklistId = 1L) { stopped = it }
                runCurrent()

                assertTrue(stopped)
                assertTrue("disableLiveUpdate:1:null" in repo.recordedCalls)
                assertEquals(listOf(1L), livePort.stoppedChecklistIds)
                assertFalse(repo.remindersFlow.value.first { it.id == 50L }.isEnabled)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_toggleAlwaysOnAndSetChecklistEmojiSyncStateAndActiveNotification() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 2L, name = "Travel", sortOrder = 0)),
                    initialItems = listOf(CheckItemEntity(id = 20L, checklistId = 2L, label = "Passport", isChecked = false)),
                )
                val prefs = FakeMainPreferencesPort()
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.liveUpdateState.collect() }
                runCurrent()

                // 1. Enable 24h always-on checklist Live Update
                var enableResult = false
                vm.toggleChecklistAlwaysOnLiveUpdate(checklistId = 2L, enabled = true) { enableResult = it }
                runCurrent()

                assertTrue(enableResult)
                val savedAlwaysOn = repo.remindersFlow.value.single()
                assertEquals("LIVE_UPDATE", savedAlwaysOn.scheduleKind)
                assertNull(savedAlwaysOn.itemId)
                assertNull(savedAlwaysOn.windowEndMinuteOfDay)
                assertTrue(savedAlwaysOn.isEnabled)
                assertEquals(1, livePort.evaluatedReminders.size)

                // 2. Update checklist icon token -> persists to DataStore, updates active KIND_LIVE_UPDATE, and triggers live redraw
                var emojiUpdated = false
                vm.setChecklistLiveIconEmoji(checklistId = 2L, emoji = "icon:commute") { emojiUpdated = true }
                runCurrent()

                assertTrue(emojiUpdated)
                assertEquals(mapOf(2L to "icon:commute"), vm.liveUpdateState.value.checklistLiveIconEmojis)
                assertEquals("icon:commute", repo.remindersFlow.value.single().liveIconEmoji)
                assertEquals(listOf(2L to "icon:commute"), livePort.updatedChecklistEmojis)

                // 3. Stop while armed (even before activeLiveSessions emits) disables always-on schedule
                var stoppedArmed = false
                vm.stopLiveSession(checklistId = 2L) { stoppedArmed = it }
                runCurrent()

                assertTrue(stoppedArmed)
                assertFalse(repo.remindersFlow.value.single().isEnabled)

                // 4. Re-enable and disable 24h always-on while active session exists
                vm.toggleChecklistAlwaysOnLiveUpdate(checklistId = 2L, enabled = true)
                runCurrent()
                prefs.activeLiveSessionsFlow.value = listOf(
                    ActiveLiveSessionRecord(
                        checklistId = 2L,
                        itemId = null,
                        startAtMillis = 5_000L,
                        endAtMillis = 0L,
                        source = LiveSessionSource.SCHEDULED,
                        dismissed = false,
                        iconEmoji = "icon:commute",
                        isAlwaysOn = true,
                    ),
                )
                var disableResult = false
                vm.toggleChecklistAlwaysOnLiveUpdate(checklistId = 2L, enabled = false) { disableResult = it }
                runCurrent()

                assertTrue(disableResult)
                assertFalse(repo.remindersFlow.value.single().isEnabled)
                assertEquals(listOf(2L, 2L), livePort.stoppedChecklistIds)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_saveAndDisableItemLiveUpdateSchedulePersistsStandaloneKindAndClearsLegacyFlag() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val legacyReminder = ReminderEntity(
                    id = 70L,
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 8,
                    minute = 30,
                    repeatDaysBitmask = 127,
                    onlyIfUnchecked = true,
                    isEnabled = true,
                    scheduleKind = "REMINDER",
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 570,
                    liveIconEmoji = "💊",
                )
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
                    initialItems = listOf(CheckItemEntity(id = 10L, checklistId = 1L, label = "Meds", isChecked = false)),
                    initialReminders = listOf(legacyReminder),
                )
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(
                        ActiveLiveSessionRecord(
                            checklistId = 1L,
                            itemId = 10L,
                            startAtMillis = 1_000L,
                            endAtMillis = 0L,
                            source = LiveSessionSource.SCHEDULED,
                            dismissed = false,
                            iconEmoji = "💊",
                            isAlwaysOn = true,
                        ),
                    ),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                runCurrent()

                // Save standalone 24h item Live Update (with legacy reminder cleared)
                var saveCallbackRan = false
                vm.saveLiveUpdateSchedule(
                    checklistId = 1L,
                    itemId = 10L,
                    isAlwaysOn = true,
                    hour = 8,
                    minute = 30,
                    repeatDaysBitmask = 0,
                    targetDateEpochDay = null,
                    windowEndMinuteOfDay = null,
                    liveIconEmoji = "icon:medical",
                    legacyReminderToClearLiveFlag = legacyReminder,
                ) { _, _ -> saveCallbackRan = true }
                runCurrent()

                assertTrue(saveCallbackRan)
                assertTrue(repo.recordedCalls.any { it.startsWith("saveLiveUpdate:1:10:true:") && it.endsWith(":icon:medical") })
                assertTrue(repo.recordedCalls.any { it.startsWith("upsertReminder:1:10:false:null:null") })
                assertEquals(1, livePort.evaluatedReminders.size)
                assertEquals("LIVE_UPDATE", livePort.evaluatedReminders.single().scheduleKind)
                assertEquals("icon:medical", livePort.evaluatedReminders.single().liveIconEmoji)

                // Disable item Live Update -> disables record and stops item live session
                var disableCallbackRan = false
                vm.disableLiveUpdateSchedule(
                    checklistId = 1L,
                    itemId = 10L,
                    legacyReminderToClearLiveFlag = null,
                ) { disableCallbackRan = true }
                runCurrent()

                assertTrue(disableCallbackRan)
                assertTrue("disableLiveUpdate:1:10" in repo.recordedCalls)
                assertEquals(listOf(1L to 10L), livePort.stoppedTargets)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mainViewModel_saveReminderSyncsOrStopsPairedItemLiveSession() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val syncedLive = ReminderEntity(
                    id = 81L,
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 9,
                    minute = 0,
                    repeatDaysBitmask = 127,
                    isEnabled = true,
                    scheduleKind = "LIVE_UPDATE",
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 600,
                    liveIconEmoji = "💊",
                )
                val repo = FakeMainRepositoryPort(
                    initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
                    initialItems = listOf(CheckItemEntity(id = 10L, checklistId = 1L, label = "Meds", isChecked = false)),
                )
                val prefs = FakeMainPreferencesPort(
                    initialActiveLiveSessions = listOf(
                        ActiveLiveSessionRecord(
                            checklistId = 1L,
                            itemId = 10L,
                            startAtMillis = 1_000L,
                            endAtMillis = 600_000L,
                            source = LiveSessionSource.SCHEDULED,
                            dismissed = false,
                            iconEmoji = "💊",
                        ),
                    ),
                )
                val livePort = FakeMainLiveUpdatePort()
                val vm = MainViewModel(
                    repository = repo,
                    preferences = prefs,
                    widgetPort = FakeMainWidgetPort(),
                    notificationPort = FakeMainNotificationPort(),
                    liveUpdatePort = livePort,
                    defaultDispatcher = dispatcher,
                    ioDispatcher = dispatcher,
                    uptimeMillisProvider = { testScheduler.currentTime },
                )
                runCurrent()

                // Case 1: paired finite KIND_LIVE_UPDATE synced with new reminder start time -> re-evaluates Live Session
                repo.onUpsertReminderResult = { saved ->
                    UpsertReminderResult(
                        reminder = saved,
                        wasRolledOverToTomorrow = false,
                        syncedLiveUpdate = syncedLive,
                    )
                }
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 9,
                    minute = 0,
                    repeatDaysBitmask = 127,
                    onlyIfUnchecked = true,
                    scheduleKind = "REMINDER",
                )
                runCurrent()
                assertEquals(listOf(81L), livePort.evaluatedReminders.map { it.id })
                assertTrue(livePort.stoppedTargets.isEmpty())

                // Case 2: start == end collision auto-disables paired KIND_LIVE_UPDATE -> stops active item Live Session
                livePort.evaluatedReminders.clear()
                repo.onUpsertReminderResult = { saved ->
                    UpsertReminderResult(
                        reminder = saved,
                        wasRolledOverToTomorrow = false,
                        disabledLiveUpdate = syncedLive,
                    )
                }
                vm.saveReminder(
                    checklistId = 1L,
                    itemId = 10L,
                    hour = 10,
                    minute = 0,
                    repeatDaysBitmask = 127,
                    onlyIfUnchecked = true,
                    scheduleKind = "REMINDER",
                )
                runCurrent()
                assertTrue(livePort.evaluatedReminders.isEmpty())
                assertEquals(listOf(1L to 10L), livePort.stoppedTargets)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
