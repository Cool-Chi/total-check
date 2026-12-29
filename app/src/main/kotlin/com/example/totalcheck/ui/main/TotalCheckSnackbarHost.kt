package com.example.totalcheck.ui.main

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.repository.ReminderLongPressOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 底部提示條（UI-36）視覺宿主：隨軟鍵盤與底部快速輸入列高度動態平移，確保提示條永不被遮擋。
 */
@Composable
internal fun TotalCheckSnackbarHost(
    hostState: SnackbarHostState,
    bottomOverlayInsetPxProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    SnackbarHost(
        hostState = hostState,
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .graphicsLayer {
                translationY = -bottomOverlayInsetPxProvider()
            }
    ) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(20.dp),
            containerColor = colorScheme.inverseSurface,
            contentColor = colorScheme.inverseOnSurface,
            actionColor = colorScheme.inversePrimary
        )
    }
}

/**
 * 統一協調主畫面底部提示條（UI-36）與全域設定面板（UI-47c）內之短提示與「復原」操作回饋。
 */
@Stable
internal class TotalCheckFeedbackCoordinator(
    private val mainHostState: SnackbarHostState,
    private val globalSettingsHostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val context: Context,
    private val onUndoHaptic: () -> Unit = {}
) {
    fun showMessage(message: String) {
        scope.launch {
            mainHostState.currentSnackbarData?.dismiss()
            mainHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    fun showMessage(@StringRes resId: Int, vararg formatArgs: Any) {
        showMessage(
            if (formatArgs.isEmpty()) {
                context.getString(resId)
            } else {
                context.getString(resId, *formatArgs)
            }
        )
    }

    fun showUndoable(
        message: String,
        onDismissed: () -> Unit = {},
        onUndo: () -> Unit
    ) {
        scope.launch {
            mainHostState.currentSnackbarData?.dismiss()
            val result = mainHostState.showSnackbar(
                message = message,
                actionLabel = context.getString(R.string.action_undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                onUndoHaptic()
                onUndo()
            } else {
                onDismissed()
            }
        }
    }

    fun showUndoable(
        @StringRes resId: Int,
        vararg formatArgs: Any,
        onDismissed: () -> Unit = {},
        onUndo: () -> Unit
    ) {
        showUndoable(
            message = if (formatArgs.isEmpty()) {
                context.getString(resId)
            } else {
                context.getString(resId, *formatArgs)
            },
            onDismissed = onDismissed,
            onUndo = onUndo
        )
    }

    fun showGlobalMessage(message: String) {
        scope.launch {
            globalSettingsHostState.currentSnackbarData?.dismiss()
            globalSettingsHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    fun showGlobalMessage(@StringRes resId: Int, vararg formatArgs: Any) {
        showGlobalMessage(
            if (formatArgs.isEmpty()) {
                context.getString(resId)
            } else {
                context.getString(resId, *formatArgs)
            }
        )
    }

    fun showGlobalUndoable(message: String, onUndo: () -> Unit) {
        scope.launch {
            globalSettingsHostState.currentSnackbarData?.dismiss()
            val result = globalSettingsHostState.showSnackbar(
                message = message,
                actionLabel = context.getString(R.string.action_undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                onUndoHaptic()
                onUndo()
            }
        }
    }

    fun showGlobalUndoable(@StringRes resId: Int, vararg formatArgs: Any, onUndo: () -> Unit) {
        showGlobalUndoable(
            message = if (formatArgs.isEmpty()) {
                context.getString(resId)
            } else {
                context.getString(resId, *formatArgs)
            },
            onUndo = onUndo
        )
    }

    fun showReminderLongPressResult(
        outcome: ReminderLongPressOutcome,
        reminder: ReminderEntity?,
        onUndo: () -> Unit
    ) {
        val message = when (outcome) {
            ReminderLongPressOutcome.SET_QUICK_15M -> {
                val formattedTime = if (reminder != null) {
                    ReminderFormatter.formatTime(reminder.hour, reminder.minute)
                } else {
                    ""
                }
                context.getString(R.string.snackbar_quick_reminder_15m_set, formattedTime)
            }

            ReminderLongPressOutcome.SKIPPED_PERIODIC_ONCE -> {
                val nextText = if (reminder != null) {
                    ReminderFormatter.formatNextOccurrence(
                        context = context,
                        triggerEpochMillis = reminder.triggerEpochMillis
                    )
                } else {
                    ""
                }
                context.getString(R.string.snackbar_reminder_skipped_once, nextText)
            }

            ReminderLongPressOutcome.CANCELLED -> {
                context.getString(R.string.snackbar_reminder_cancelled)
            }
        }
        showUndoable(message = message, onUndo = onUndo)
    }

    fun showReminderSaved(
        saved: ReminderEntity,
        wasRolledOverToTomorrow: Boolean
    ) {
        if (saved.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE) {
            if (LiveSessionWindowMath.isAlwaysOnLiveReminder(saved)) {
                showMessage(R.string.snackbar_live_update_always_on_saved)
            } else {
                val summaryText = ReminderFormatter.formatSavedSummary(
                    context = context,
                    hour = saved.hour,
                    minute = saved.minute,
                    repeatDaysBitmask = saved.repeatDaysBitmask,
                    targetDateEpochDay = saved.targetDateEpochDay
                )
                showMessage(R.string.snackbar_live_update_saved, summaryText)
            }
            return
        }
        val summaryText = ReminderFormatter.formatSavedSummary(
            context = context,
            hour = saved.hour,
            minute = saved.minute,
            repeatDaysBitmask = saved.repeatDaysBitmask,
            targetDateEpochDay = saved.targetDateEpochDay
        )
        val messageRes = when {
            wasRolledOverToTomorrow -> R.string.snackbar_reminder_date_rolled_tomorrow
            saved.scheduleKind == ReminderEntity.KIND_AUTO_RESTORE -> R.string.snackbar_auto_restore_saved
            else -> R.string.snackbar_reminder_saved
        }
        showMessage(messageRes, summaryText)
    }

    fun showReminderDeleted(scheduleKind: String) {
        val messageRes = when (scheduleKind) {
            ReminderEntity.KIND_AUTO_RESTORE -> R.string.snackbar_auto_restore_deleted
            ReminderEntity.KIND_LIVE_UPDATE -> R.string.snackbar_live_update_deleted
            else -> R.string.snackbar_reminder_deleted
        }
        showMessage(messageRes)
    }

    fun showClipboardImportOutcome(
        outcome: ClipboardImportOutcome,
        onCreatedNewChecklist: () -> Unit,
        onUndoAppended: (List<Long>) -> Unit
    ) {
        when (outcome) {
            is ClipboardImportOutcome.EmptyClipboard -> {
                showMessage(R.string.snackbar_transfer_clipboard_empty)
            }

            is ClipboardImportOutcome.InvalidJson -> {
                showMessage(R.string.snackbar_transfer_invalid_json)
            }

            is ClipboardImportOutcome.AppendedItems -> {
                showUndoable(
                    R.string.snackbar_transfer_appended_items,
                    outcome.count
                ) {
                    onUndoAppended(outcome.insertedItemIds)
                }
            }

            is ClipboardImportOutcome.CreatedChecklistFromJson -> {
                onCreatedNewChecklist()
                showMessage(
                    R.string.snackbar_transfer_created_json_checklist,
                    outcome.checklistName,
                    outcome.activeItemCount,
                    outcome.archivedItemCount,
                    outcome.reminderCount
                )
            }
        }
    }

    fun showQuickTagToggleResult(result: QuickTagToggleResult) {
        val message = when (result) {
            is QuickTagToggleResult.Added -> context.getString(
                R.string.snackbar_quick_tag_added,
                result.tag.name
            )

            is QuickTagToggleResult.Removed -> context.getString(
                R.string.snackbar_quick_tag_removed,
                result.tag.name
            )

            is QuickTagToggleResult.LimitReached -> context.getString(
                R.string.snackbar_quick_tag_limit_reached
            )

            QuickTagToggleResult.NoTagAvailable -> context.getString(
                R.string.snackbar_quick_tag_none_available
            )
        }
        showMessage(message)
    }

    fun showManualLiveSessionOutcome(
        outcome: ManualLiveSessionStartOutcome,
        durationMinutes: Long = 60L,
    ) {
        when (outcome) {
            ManualLiveSessionStartOutcome.Started -> {
                val hours = (durationMinutes / 60L).coerceAtLeast(1L).toInt()
                showMessage(R.string.snackbar_live_session_started_hours, hours)
            }
            ManualLiveSessionStartOutcome.EmptyChecklist -> {
                showMessage(R.string.snackbar_live_session_empty_checklist)
            }
            ManualLiveSessionStartOutcome.AlreadyCompleted -> {
                showMessage(R.string.snackbar_live_session_all_completed)
            }
            ManualLiveSessionStartOutcome.Failed -> {
                showMessage(R.string.snackbar_live_session_start_failed)
            }
        }
    }

    fun showAppBackupRestored(
        isOverwrite: Boolean,
        checklistCount: Int,
        totalItemCount: Int
    ) {
        val msgRes = if (isOverwrite) {
            R.string.snackbar_app_backup_restored_overwrite
        } else {
            R.string.snackbar_app_backup_restored_merge
        }
        showGlobalMessage(msgRes, checklistCount, totalItemCount)
    }
}

@Composable
internal fun rememberTotalCheckFeedbackCoordinator(
    mainHostState: SnackbarHostState,
    globalSettingsHostState: SnackbarHostState,
    scope: CoroutineScope,
    context: Context,
    onUndoHaptic: () -> Unit = {}
): TotalCheckFeedbackCoordinator = remember(mainHostState, globalSettingsHostState, scope, context, onUndoHaptic) {
    TotalCheckFeedbackCoordinator(
        mainHostState = mainHostState,
        globalSettingsHostState = globalSettingsHostState,
        scope = scope,
        context = context,
        onUndoHaptic = onUndoHaptic
    )
}
