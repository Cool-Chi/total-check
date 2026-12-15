package com.example.totalcheck.data.widget

import android.content.BroadcastReceiver
import android.content.Context
import com.example.totalcheck.data.preferences.ThemeConfig
import kotlinx.coroutines.flow.StateFlow

/**
 * Facade coordinating widget snapshot storage ([WidgetSnapshotStore]) and command processing
 * ([WidgetActionProcessor]) while preserving a single entry point for receivers and repositories.
 */
object WidgetSyncManager {

    val snapshotFlow: StateFlow<WidgetUiSnapshot?>
        get() = WidgetSnapshotStore.snapshotFlow

    fun getAllActiveWidgetIds(context: Context): IntArray =
        WidgetSnapshotStore.getAllActiveWidgetIds(context)

    suspend fun ensureInitialized(context: Context): WidgetUiSnapshot =
        WidgetSnapshotStore.ensureInitialized(context)

    fun onThemeChanged(context: Context, newThemeConfig: ThemeConfig) =
        WidgetSnapshotStore.onThemeChanged(context, newThemeConfig)

    fun notifyDataChanged(context: Context) =
        WidgetSnapshotStore.notifyDataChanged(context)

    suspend fun notifyDataChangedNow(context: Context) =
        WidgetSnapshotStore.notifyDataChangedNow(context)

    fun onWidgetsDeleted(context: Context, appWidgetIds: IntArray) =
        WidgetSnapshotStore.onWidgetsDeleted(context, appWidgetIds)

    suspend fun onWidgetsDeletedNow(context: Context, appWidgetIds: IntArray) =
        WidgetSnapshotStore.onWidgetsDeletedNow(context, appWidgetIds)

    fun tryHandleFastCommand(
        context: Context,
        appWidgetId: Int,
        command: String,
        itemId: Long,
        checklistId: Long,
        direction: Int,
        onScheduleAsync: (suspend (Context) -> Unit) -> Unit,
    ): Boolean = WidgetActionProcessor.tryHandleFastCommand(
        context = context,
        appWidgetId = appWidgetId,
        command = command,
        itemId = itemId,
        checklistId = checklistId,
        direction = direction,
        onScheduleAsync = onScheduleAsync,
    )

    suspend fun handleColdCommand(
        context: Context,
        appWidgetId: Int,
        command: String,
        itemId: Long,
        checklistId: Long,
        direction: Int,
    ) = WidgetActionProcessor.handleColdCommand(
        context = context,
        appWidgetId = appWidgetId,
        command = command,
        itemId = itemId,
        checklistId = checklistId,
        direction = direction,
    )

    fun launchAsyncWithPendingResult(
        context: Context,
        pendingResult: BroadcastReceiver.PendingResult,
        work: suspend (Context) -> Unit,
    ) = WidgetActionProcessor.launchAsyncWithPendingResult(
        context = context,
        pendingResult = pendingResult,
        work = work,
    )
}
