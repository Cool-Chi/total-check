package com.example.totalcheck.ui.main

import com.example.totalcheck.R

/**
 * 統一處理標籤池原地再編輯結果的 Snackbar 回饋分支，供清單資訊卡與全域設定面板共用。
 */
internal fun TotalCheckFeedbackCoordinator.showTagUpdateOutcome(
    outcome: MainViewModel.UpdateTagOutcome,
    inGlobalOverlay: Boolean = false,
) {
    when (outcome) {
        is MainViewModel.UpdateTagOutcome.Updated -> {
            if (inGlobalOverlay) {
                showGlobalMessage(R.string.snackbar_updated_pool_tag, outcome.tag.name)
            } else {
                showMessage(R.string.snackbar_updated_pool_tag, outcome.tag.name)
            }
        }

        MainViewModel.UpdateTagOutcome.DuplicateName -> {
            if (inGlobalOverlay) {
                showGlobalMessage(R.string.tag_edit_duplicate_name_error)
            } else {
                showMessage(R.string.tag_edit_duplicate_name_error)
            }
        }

        MainViewModel.UpdateTagOutcome.NoChange -> Unit
    }
}
