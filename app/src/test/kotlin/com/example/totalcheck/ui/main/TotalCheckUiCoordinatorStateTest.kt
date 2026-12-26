package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.ui.main.modal.buildDiagnosticActiveSessionRows
import com.example.totalcheck.ui.main.settings.global.resolveQuickAddTargetChecklistId
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering [UiOverlayStateMachine] and [UiOverlayState] invariants:
 * modal/global-settings/inline-edit mutual exclusion, exit-animation race guards,
 * settings panel focus tracking, and ADR-005 IME freeze rules.
 */
class TotalCheckUiCoordinatorStateTest {

    @Test
    fun inlineEditLifecycle_trimsValidDraftIgnoresBlankAndFiltersMismatchedItemUpdates() {
        var state = UiOverlayState()

        state = UiOverlayStateMachine.startInlineEdit(state, itemId = 10L, label = "Wallet")
        assertEquals(10L, state.editingItemId)
        assertEquals("Wallet", state.editingDraft)

        // Draft update for another itemId must be ignored
        state = UiOverlayStateMachine.updateEditDraft(state, itemId = 99L, draft = "Wrong")
        assertEquals("Wallet", state.editingDraft)

        // Valid draft update trims cleanly on commit
        state = UiOverlayStateMachine.updateEditDraft(state, itemId = 10L, draft = "  Travel Wallet  ")
        val commitResult = UiOverlayStateMachine.commitActiveInlineEdit(state)
        assertTrue(commitResult.hadActiveEdit)
        assertEquals(10L to "Travel Wallet", commitResult.renameTarget)
        assertNull(commitResult.nextState.editingItemId)
        assertEquals("", commitResult.nextState.editingDraft)

        // Blank draft clears edit mode without emitting rename target
        val blankEdit = UiOverlayStateMachine.startInlineEdit(commitResult.nextState, 11L, "Keys")
            .let { UiOverlayStateMachine.updateEditDraft(it, 11L, "   ") }
        val blankCommit = UiOverlayStateMachine.commitActiveInlineEdit(blankEdit)
        assertTrue(blankCommit.hadActiveEdit)
        assertNull(blankCommit.renameTarget)
        assertNull(blankCommit.nextState.editingItemId)

        // clearEditingIfMatches only clears matching itemId; finishEditForArchive suppresses main IME
        val editing12 = UiOverlayStateMachine.startInlineEdit(UiOverlayState(), 12L, "Badge")
        assertEquals(12L, UiOverlayStateMachine.clearEditingIfMatches(editing12, 99L).editingItemId)
        assertNull(UiOverlayStateMachine.clearEditingIfMatches(editing12, 12L).editingItemId)

        val archived = UiOverlayStateMachine.finishEditForArchive(editing12)
        assertNull(archived.editingItemId)
        assertTrue(archived.suppressMainImeUntilClosed)
    }

    @Test
    fun modalLifecycle_commitsActiveEditIncrementsSessionKeyAndGuardsExitRace() {
        val editing = UiOverlayStateMachine.startInlineEdit(UiOverlayState(), 5L, "Old")
            .let { UiOverlayStateMachine.updateEditDraft(it, 5L, "Renamed") }

        val opened = UiOverlayStateMachine.openModal(editing)
        assertEquals(5L to "Renamed", opened.renameTarget)
        assertNull(opened.nextState.editingItemId)
        assertEquals(1, opened.nextState.modalSessionKey)
        assertTrue(opened.nextState.isModalOpen)
        assertTrue(opened.nextState.hasModalContent)
        assertTrue(opened.nextState.isModalPresent)
        assertTrue(opened.nextState.suppressMainImeUntilClosed)

        // Closing starts exit animation: isModalOpen = false, but isModalPresent remains true until onModalExited
        val closing = UiOverlayStateMachine.closeModal(opened.nextState)
        assertFalse(closing.isModalOpen)
        assertTrue(closing.hasModalContent)
        assertTrue(closing.isModalPresent)

        // Race guard: reopening before previous exit completes -> stale onModalExited must NOT clear content
        val reopened = UiOverlayStateMachine.openModal(closing).nextState
        assertEquals(2, reopened.modalSessionKey)
        val afterStaleExit = UiOverlayStateMachine.onModalExited(reopened)
        assertTrue(afterStaleExit.isModalOpen)
        assertTrue(afterStaleExit.hasModalContent)
        assertTrue(afterStaleExit.isModalPresent)

        // Normal close -> exit clears content completely
        val fullyClosed = UiOverlayStateMachine.onModalExited(UiOverlayStateMachine.closeModal(afterStaleExit))
        assertFalse(fullyClosed.isModalOpen)
        assertFalse(fullyClosed.hasModalContent)
        assertFalse(fullyClosed.isModalPresent)
    }

    @Test
    fun globalSettingsLifecycle_commitsEditAndGuardsReopenExitRace() {
        val editing = UiOverlayStateMachine.startInlineEdit(UiOverlayState(), 7L, "Passport")
            .let { UiOverlayStateMachine.updateEditDraft(it, 7L, "Passport EU") }

        val opened = UiOverlayStateMachine.openGlobalSettings(editing)
        assertEquals(7L to "Passport EU", opened.renameTarget)
        assertTrue(opened.nextState.isGlobalSettingsMounted)
        assertTrue(opened.nextState.isGlobalSettingsOpen)
        assertTrue(opened.nextState.isModalPresent)

        val closing = UiOverlayStateMachine.requestCloseGlobalSettings(opened.nextState)
        assertFalse(closing.isGlobalSettingsOpen)
        assertTrue(closing.isGlobalSettingsMounted)
        assertTrue(closing.isModalPresent)

        // Stale exit after reopening must keep panel mounted
        val reopened = UiOverlayStateMachine.openGlobalSettings(closing).nextState
        val afterStaleExit = UiOverlayStateMachine.onGlobalSettingsExited(reopened)
        assertTrue(afterStaleExit.isGlobalSettingsMounted)
        assertTrue(afterStaleExit.isGlobalSettingsOpen)

        val unmounted = UiOverlayStateMachine.onGlobalSettingsExited(
            UiOverlayStateMachine.requestCloseGlobalSettings(afterStaleExit)
        )
        assertFalse(unmounted.isGlobalSettingsMounted)
        assertFalse(unmounted.isModalPresent)
    }

    @Test
    fun settingsPanelFocusAndImeFreezeRules_enforceAdr05AndClampFocusCounterAtZero() {
        var state = UiOverlayState()

        // Repeated unfocus events never drop below 0
        state = UiOverlayStateMachine.onSettingsTextInputFocusChanged(state, focused = false)
        state = UiOverlayStateMachine.onSettingsTextInputFocusChanged(state, focused = false)
        assertEquals(0, state.settingsFocusedInputCount)
        assertFalse(state.isSettingsTextInputFocused)

        // Open settings panel on checklist 1 only
        state = UiOverlayStateMachine.onChecklistSettingsPanelOpenChanged(state, checklistId = 1L, open = true)
        state = UiOverlayStateMachine.onChecklistSettingsPanelOpenChanged(state, checklistId = 2L, open = true)
        assertTrue(state.shouldFreezeMainIme(activeChecklistId = 1L))
        assertFalse(state.shouldFreezeQuickBarIme(activeChecklistId = 1L))
        assertFalse(state.shouldHideQuickInput(activeChecklistId = 1L))

        // Focusing text input inside active checklist settings freezes & hides quick input bar
        state = UiOverlayStateMachine.onSettingsTextInputFocusChanged(state, focused = true)
        assertTrue(state.isSettingsTextInputFocused)
        assertTrue(state.shouldFreezeQuickBarIme(activeChecklistId = 1L))
        assertTrue(state.shouldHideQuickInput(activeChecklistId = 1L))
        // Different checklist without open settings is unaffected
        assertFalse(state.shouldFreezeMainIme(activeChecklistId = 3L))
        assertFalse(state.shouldHideQuickInput(activeChecklistId = 3L))

        // Pruning removed checklist IDs cleans up stale open panels
        state = UiOverlayStateMachine.pruneRemovedChecklistSettings(state, validIds = setOf(1L))
        assertEquals(setOf(1L), state.openSettingsChecklistIds)

        // Tab inline rename freezes both main IME and quick input bar and hides quick input
        state = UiOverlayStateMachine.onTabInlineRenameActiveChanged(UiOverlayState(), active = true)
        assertTrue(state.shouldFreezeMainIme(activeChecklistId = 1L))
        assertTrue(state.shouldFreezeQuickBarIme(activeChecklistId = 1L))
        assertTrue(state.shouldHideQuickInput(activeChecklistId = 1L))

        // Auto-add quick input clears active edit and lifts IME suppression
        val autoAddReady = UiOverlayStateMachine.prepareFocusQuickInputForAutoAdd(
            UiOverlayState(editingItemId = 4L, editingDraft = "abc", suppressMainImeUntilClosed = true)
        )
        assertNull(autoAddReady.editingItemId)
        assertEquals("", autoAddReady.editingDraft)
        assertFalse(autoAddReady.suppressMainImeUntilClosed)
    }

    @Test
    fun diagnosticsModal_enforcesMutualExclusionWithGlobalSettingsAndInlineEdit() {
        // 1. Opening diagnostics/scoped modal while global settings is open closes global settings
        val globalOpen = UiOverlayStateMachine.openGlobalSettings(UiOverlayState()).nextState
        assertTrue(globalOpen.isGlobalSettingsOpen)
        assertTrue(globalOpen.isGlobalSettingsMounted)

        val editingWhileGlobal = UiOverlayStateMachine.startInlineEdit(globalOpen, 21L, "Keys")
            .let { UiOverlayStateMachine.updateEditDraft(it, 21L, "House Keys") }
        val diagOpened = UiOverlayStateMachine.openModal(editingWhileGlobal)
        assertEquals(21L to "House Keys", diagOpened.renameTarget)
        assertNull(diagOpened.nextState.editingItemId)
        assertTrue(diagOpened.nextState.isModalOpen)
        assertTrue(diagOpened.nextState.hasModalContent)
        assertFalse(diagOpened.nextState.isGlobalSettingsOpen)
        assertTrue(diagOpened.nextState.isModalPresent)

        // Exiting global settings after modal opened unmounts global settings without disturbing modal
        val afterGlobalExit = UiOverlayStateMachine.onGlobalSettingsExited(diagOpened.nextState)
        assertFalse(afterGlobalExit.isGlobalSettingsMounted)
        assertTrue(afterGlobalExit.isModalOpen)
        assertTrue(afterGlobalExit.hasModalContent)
        assertTrue(afterGlobalExit.isModalPresent)

        // 2. Opening global settings while diagnostics/scoped modal is open closes scoped modal
        val switchedToGlobal = UiOverlayStateMachine.openGlobalSettings(afterGlobalExit).nextState
        assertTrue(switchedToGlobal.isGlobalSettingsOpen)
        assertTrue(switchedToGlobal.isGlobalSettingsMounted)
        assertFalse(switchedToGlobal.isModalOpen)

        val afterModalExit = UiOverlayStateMachine.onModalExited(switchedToGlobal)
        assertFalse(afterModalExit.hasModalContent)
        assertTrue(afterModalExit.isGlobalSettingsOpen)
        assertTrue(afterModalExit.isGlobalSettingsMounted)
        assertTrue(afterModalExit.isModalPresent)

        // 3. Closing global settings cleanly restores idle overlay state
        val idle = UiOverlayStateMachine.onGlobalSettingsExited(
            UiOverlayStateMachine.requestCloseGlobalSettings(afterModalExit)
        )
        assertFalse(idle.isModalPresent)
        assertFalse(idle.isModalOpen)
        assertFalse(idle.isGlobalSettingsOpen)
    }

    @Test
    fun resolveQuickAddTargetChecklistId_prefersSavedThenActiveThenFirstChecklist() {
        val checklists = listOf(
            ChecklistEntity(id = 10L, name = "Carry-On", sortOrder = 0),
            ChecklistEntity(id = 20L, name = "Lab", sortOrder = 1),
            ChecklistEntity(id = 30L, name = "Trip Pack", sortOrder = 2),
        )

        // Saved ID exists -> keep saved ID
        assertEquals(
            20L,
            resolveQuickAddTargetChecklistId(
                savedChecklistId = 20L,
                activeChecklistId = 30L,
                checklists = checklists,
            )
        )

        // Saved ID unset or deleted -> fall back to currently active checklist
        assertEquals(
            30L,
            resolveQuickAddTargetChecklistId(
                savedChecklistId = 99L,
                activeChecklistId = 30L,
                checklists = checklists,
            )
        )

        // Neither saved nor active exists -> fall back to first checklist
        assertEquals(
            10L,
            resolveQuickAddTargetChecklistId(
                savedChecklistId = -1L,
                activeChecklistId = 99L,
                checklists = checklists,
            )
        )

        // Empty checklists -> return -1L
        assertEquals(
            -1L,
            resolveQuickAddTargetChecklistId(
                savedChecklistId = 10L,
                activeChecklistId = 10L,
                checklists = emptyList(),
            )
        )
    }

    @Test
    fun buildDiagnosticActiveSessionRows_filtersDismissedAndExpiredAndSortsByEndTime() {
        val utc = ZoneId.of("UTC")
        val nowMillis = 1_700_000_000_000L // 2023-11-14T22:13:20Z
        val checklists = listOf(
            ChecklistEntity(id = 1L, name = "Carry-On", sortOrder = 0),
            ChecklistEntity(id = 2L, name = "Lab", sortOrder = 1),
        )
        val sessions = mapOf(
            1L to ActiveLiveSessionRecord(
                checklistId = 1L,
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 30 * 60_000L, // 22:43 UTC
                source = LiveSessionSource.MANUAL,
                dismissed = false,
            ),
            2L to ActiveLiveSessionRecord(
                checklistId = 2L,
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 10 * 60_000L, // 22:23 UTC
                source = LiveSessionSource.SCHEDULED,
                dismissed = true,
            ),
            3L to ActiveLiveSessionRecord(
                checklistId = 3L,
                startAtMillis = nowMillis - 60_000L,
                endAtMillis = nowMillis - 1L, // expired
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
            ),
            4L to ActiveLiveSessionRecord(
                checklistId = 4L,
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 5 * 60_000L + 1_000L, // 22:18 UTC -> 6m ceiling
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
            ),
        )

        val rows = buildDiagnosticActiveSessionRows(
            activeSessionsByChecklistId = sessions,
            checklists = checklists,
            nowMillis = nowMillis,
            zoneId = utc,
        )

        assertEquals(2, rows.size)
        // Sorted ascending by endAtMillis: #4 first (5m + 1s -> 6m ceiling), #1 second (30m)
        assertEquals(4L, rows[0].checklistId)
        assertNull(rows[0].checklistName)
        assertEquals(LiveSessionSource.SCHEDULED, rows[0].source)
        assertEquals(6L, rows[0].remainingMinutes)
        assertEquals("22:18", rows[0].endTimeLabel)

        assertEquals(1L, rows[1].checklistId)
        assertEquals("Carry-On", rows[1].checklistName)
        assertEquals(LiveSessionSource.MANUAL, rows[1].source)
        assertEquals(30L, rows[1].remainingMinutes)
        assertEquals("22:43", rows[1].endTimeLabel)
    }

    @Test
    fun buildDiagnosticActiveSessionRows_includesChecklistAndSingleItemSessionsWithEmojiAndFallback() {
        val utc = ZoneId.of("UTC")
        val nowMillis = 1_700_000_000_000L // 2023-11-14T22:13:20Z
        val checklists = listOf(
            ChecklistEntity(id = 1L, name = "Carry-On", sortOrder = 0),
        )
        val itemsByChecklist = mapOf(
            1L to listOf(
                CheckItemEntity(id = 10L, checklistId = 1L, label = "Take Medicine", sortOrder = 0),
            ),
        )
        val sessions = listOf(
            ActiveLiveSessionRecord(
                checklistId = 1L,
                itemId = null,
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 30 * 60_000L, // 22:43 UTC
                source = LiveSessionSource.MANUAL,
                dismissed = false,
            ),
            ActiveLiveSessionRecord(
                checklistId = 1L,
                itemId = 10L,
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 10 * 60_000L, // 22:23 UTC
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
                iconEmoji = "💊",
            ),
            ActiveLiveSessionRecord(
                checklistId = 1L,
                itemId = 99L, // missing from itemsByChecklist -> itemLabel = null
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 20 * 60_000L, // 22:33 UTC
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
                iconEmoji = null,
            ),
            ActiveLiveSessionRecord(
                checklistId = 1L,
                itemId = 11L,
                startAtMillis = nowMillis - 10_000L,
                endAtMillis = nowMillis + 15 * 60_000L,
                source = LiveSessionSource.SCHEDULED,
                dismissed = true, // filtered out
            ),
            ActiveLiveSessionRecord(
                checklistId = 1L,
                itemId = 12L,
                startAtMillis = nowMillis - 60_000L,
                endAtMillis = nowMillis - 1L, // expired, filtered out
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
            ),
        )

        val rows = buildDiagnosticActiveSessionRows(
            activeSessions = sessions,
            checklists = checklists,
            itemsByChecklist = itemsByChecklist,
            nowMillis = nowMillis,
            zoneId = utc,
        )

        assertEquals(3, rows.size)

        // Row 0: item #10 (ends earliest at 22:23, 10m left, with emoji)
        assertEquals(1L, rows[0].checklistId)
        assertEquals("Carry-On", rows[0].checklistName)
        assertEquals(10L, rows[0].itemId)
        assertEquals("Take Medicine", rows[0].itemLabel)
        assertEquals("💊", rows[0].iconEmoji)
        assertEquals(10L, rows[0].remainingMinutes)
        assertEquals("22:23", rows[0].endTimeLabel)

        // Row 1: missing item #99 (ends 22:33, 20m left, fallback null label)
        assertEquals(1L, rows[1].checklistId)
        assertEquals(99L, rows[1].itemId)
        assertNull(rows[1].itemLabel)
        assertNull(rows[1].iconEmoji)
        assertEquals(20L, rows[1].remainingMinutes)
        assertEquals("22:33", rows[1].endTimeLabel)

        // Row 2: checklist #1 (ends 22:43, 30m left, itemId = null)
        assertEquals(1L, rows[2].checklistId)
        assertEquals("Carry-On", rows[2].checklistName)
        assertNull(rows[2].itemId)
        assertNull(rows[2].itemLabel)
        assertNull(rows[2].iconEmoji)
        assertEquals(LiveSessionSource.MANUAL, rows[2].source)
        assertEquals(30L, rows[2].remainingMinutes)
        assertEquals("22:43", rows[2].endTimeLabel)
    }
}
