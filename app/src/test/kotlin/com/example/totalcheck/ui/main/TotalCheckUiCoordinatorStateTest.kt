package com.example.totalcheck.ui.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering [UiOverlayStateMachine] and [UiOverlayState] invariants:
 * modal/global-settings/inline-edit mutual exclusion, exit-animation race guards,
 * settings panel focus tracking, and ADR-05 IME freeze rules.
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
}
