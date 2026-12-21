package com.example.totalcheck.ui.main

/**
 * 純 Kotlin 介面覆蓋層、行內編輯與設定面板焦點狀態快照（零 Android / Compose 依賴，支援純 JVM 單元測試）。
 */
internal data class UiOverlayState(
    val isGlobalSettingsOpen: Boolean = false,
    val isGlobalSettingsMounted: Boolean = false,
    val isModalOpen: Boolean = false,
    val hasModalContent: Boolean = false,
    val modalSessionKey: Int = 0,
    val editingItemId: Long? = null,
    val editingDraft: String = "",
    val suppressMainImeUntilClosed: Boolean = false,
    val isTabInlineRenameActive: Boolean = false,
    val openSettingsChecklistIds: Set<Long> = emptySet(),
    val settingsFocusedInputCount: Int = 0,
    val isSettingsImeOpen: Boolean = false,
) {
    val isModalPresent: Boolean
        get() = isModalOpen || hasModalContent || isGlobalSettingsOpen || isGlobalSettingsMounted

    val isSettingsTextInputFocused: Boolean
        get() = settingsFocusedInputCount > 0

    fun isActiveChecklistSettingsOpen(activeChecklistId: Long?): Boolean =
        activeChecklistId != null && activeChecklistId in openSettingsChecklistIds

    fun isSettingsEditingText(activeChecklistId: Long?): Boolean =
        isActiveChecklistSettingsOpen(activeChecklistId) &&
            (isSettingsTextInputFocused || isSettingsImeOpen)

    fun shouldFreezeMainIme(activeChecklistId: Long?): Boolean =
        isModalPresent ||
            suppressMainImeUntilClosed ||
            isTabInlineRenameActive ||
            isActiveChecklistSettingsOpen(activeChecklistId)

    fun shouldFreezeQuickBarIme(activeChecklistId: Long?): Boolean =
        isModalPresent ||
            suppressMainImeUntilClosed ||
            isTabInlineRenameActive ||
            isSettingsEditingText(activeChecklistId)

    fun shouldHideQuickInput(activeChecklistId: Long?): Boolean =
        editingItemId != null ||
            isTabInlineRenameActive ||
            isSettingsEditingText(activeChecklistId)
}

internal data class InlineEditCommitResult(
    val nextState: UiOverlayState,
    val renameTarget: Pair<Long, String>? = null,
    val hadActiveEdit: Boolean = false,
)

/**
 * 主畫面協調器之純函式狀態機：
 * 統一管理彈窗／全域設定／行內編輯／資訊卡設定面板之間的互斥、離場競態保護與焦點計數不變量。
 */
internal object UiOverlayStateMachine {

    fun startInlineEdit(
        state: UiOverlayState,
        itemId: Long,
        label: String,
    ): UiOverlayState = state.copy(
        editingItemId = itemId,
        editingDraft = label,
    )

    fun updateEditDraft(
        state: UiOverlayState,
        itemId: Long,
        draft: String,
    ): UiOverlayState {
        if (state.editingItemId != itemId) return state
        return state.copy(editingDraft = draft)
    }

    fun commitActiveInlineEdit(state: UiOverlayState): InlineEditCommitResult {
        val currentEditId = state.editingItemId ?: return InlineEditCommitResult(
            nextState = state,
            renameTarget = null,
            hadActiveEdit = false,
        )
        val trimmed = state.editingDraft.trim()
        val renameTarget = if (trimmed.isNotEmpty()) currentEditId to trimmed else null
        return InlineEditCommitResult(
            nextState = state.copy(
                editingItemId = null,
                editingDraft = "",
            ),
            renameTarget = renameTarget,
            hadActiveEdit = true,
        )
    }

    fun confirmInlineEdit(
        state: UiOverlayState,
        itemId: Long,
        newLabel: String,
    ): InlineEditCommitResult {
        val trimmed = newLabel.trim()
        val renameTarget = if (trimmed.isNotEmpty()) itemId to trimmed else null
        return InlineEditCommitResult(
            nextState = state.copy(
                editingItemId = null,
                editingDraft = "",
            ),
            renameTarget = renameTarget,
            hadActiveEdit = true,
        )
    }

    fun cancelInlineEdit(state: UiOverlayState): UiOverlayState = state.copy(
        editingItemId = null,
        editingDraft = "",
    )

    fun finishEditForArchive(state: UiOverlayState): UiOverlayState = state.copy(
        suppressMainImeUntilClosed = true,
        editingItemId = null,
        editingDraft = "",
    )

    fun clearEditingIfMatches(
        state: UiOverlayState,
        itemId: Long,
    ): UiOverlayState {
        if (state.editingItemId != itemId) return state
        return state.copy(
            editingItemId = null,
            editingDraft = "",
        )
    }

    fun openModal(state: UiOverlayState): InlineEditCommitResult {
        val committed = commitActiveInlineEdit(state)
        return committed.copy(
            nextState = committed.nextState.copy(
                suppressMainImeUntilClosed = true,
                isGlobalSettingsOpen = false,
                modalSessionKey = committed.nextState.modalSessionKey + 1,
                hasModalContent = true,
                isModalOpen = true,
            )
        )
    }

    fun closeModal(state: UiOverlayState): UiOverlayState = state.copy(
        suppressMainImeUntilClosed = true,
        isModalOpen = false,
    )

    fun onModalExited(state: UiOverlayState): UiOverlayState {
        if (state.isModalOpen) return state
        return state.copy(hasModalContent = false)
    }

    fun openGlobalSettings(state: UiOverlayState): InlineEditCommitResult {
        val committed = commitActiveInlineEdit(state)
        return committed.copy(
            nextState = committed.nextState.copy(
                suppressMainImeUntilClosed = true,
                isModalOpen = false,
                isGlobalSettingsMounted = true,
                isGlobalSettingsOpen = true,
            )
        )
    }

    fun requestCloseGlobalSettings(state: UiOverlayState): UiOverlayState = state.copy(
        suppressMainImeUntilClosed = true,
        isGlobalSettingsOpen = false,
    )

    fun onGlobalSettingsExited(state: UiOverlayState): UiOverlayState {
        if (state.isGlobalSettingsOpen) return state
        return state.copy(isGlobalSettingsMounted = false)
    }

    fun onChecklistSettingsPanelOpenChanged(
        state: UiOverlayState,
        checklistId: Long,
        open: Boolean,
    ): UiOverlayState {
        val nextIds = if (open) {
            state.openSettingsChecklistIds + checklistId
        } else {
            state.openSettingsChecklistIds - checklistId
        }
        return state.copy(openSettingsChecklistIds = nextIds)
    }

    fun pruneRemovedChecklistSettings(
        state: UiOverlayState,
        validIds: Set<Long>,
    ): UiOverlayState {
        if (state.openSettingsChecklistIds.none { it !in validIds }) return state
        return state.copy(
            openSettingsChecklistIds = state.openSettingsChecklistIds
                .filterTo(LinkedHashSet()) { it in validIds }
        )
    }

    fun onSettingsTextInputFocusChanged(
        state: UiOverlayState,
        focused: Boolean,
    ): UiOverlayState {
        val nextCount = if (focused) {
            state.settingsFocusedInputCount + 1
        } else {
            (state.settingsFocusedInputCount - 1).coerceAtLeast(0)
        }
        return state.copy(settingsFocusedInputCount = nextCount)
    }

    fun onTabInlineRenameActiveChanged(
        state: UiOverlayState,
        active: Boolean,
    ): UiOverlayState = state.copy(isTabInlineRenameActive = active)

    fun setSuppressMainImeUntilClosed(
        state: UiOverlayState,
        suppress: Boolean,
    ): UiOverlayState = state.copy(suppressMainImeUntilClosed = suppress)

    fun setSettingsImeOpen(
        state: UiOverlayState,
        open: Boolean,
    ): UiOverlayState = state.copy(isSettingsImeOpen = open)

    fun prepareFocusQuickInputForAutoAdd(state: UiOverlayState): UiOverlayState = state.copy(
        editingItemId = null,
        editingDraft = "",
        suppressMainImeUntilClosed = false,
    )
}
