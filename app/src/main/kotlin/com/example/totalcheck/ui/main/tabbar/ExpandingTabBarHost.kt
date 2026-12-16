package com.example.totalcheck.ui.main.tabbar

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.MainViewModel

@Composable
internal fun ExpandingTabBarHost(
    viewModel: MainViewModel,
    stableChecklists: ImmutableList<ChecklistEntity>,
    pagerState: PagerState,
    distantTabTransitionProvider: () -> DistantTabTransition?,
    activeChecklistIdProvider: () -> Long?,
    onSelectPage: (Int) -> Unit,
    onReorderChecklists: (List<Long>) -> Unit,
    onRenameChecklist: (Long, String) -> Unit,
    onInlineRenameActiveChanged: (Boolean) -> Unit,
    onMoveChecklistLeft: (Long) -> Unit,
    onMoveChecklistRight: (Long) -> Unit,
    onAddChecklist: () -> Unit,
    addButtonFocusRequester: FocusRequester
) {
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val stableItemsByChecklist = remember(itemsByChecklist) { ImmutableMap(itemsByChecklist) }

    ExpandingChecklistTabBar(
        checklists = stableChecklists,
        itemsByChecklist = stableItemsByChecklist,
        pagerState = pagerState,
        distantTabTransitionProvider = distantTabTransitionProvider,
        activeChecklistIdProvider = activeChecklistIdProvider,
        onSelectPage = onSelectPage,
        onReorderChecklists = onReorderChecklists,
        onRenameChecklist = onRenameChecklist,
        onInlineRenameActiveChanged = onInlineRenameActiveChanged,
        onMoveChecklistLeft = onMoveChecklistLeft,
        onMoveChecklistRight = onMoveChecklistRight,
        onAddChecklist = onAddChecklist,
        addButtonFocusRequester = addButtonFocusRequester
    )
}
