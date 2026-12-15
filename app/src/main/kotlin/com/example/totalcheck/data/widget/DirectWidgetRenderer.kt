package com.example.totalcheck.data.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.widget.RemoteViews
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig

/**
 * Dispatcher facade for native RemoteViews home-screen widgets (UI-48 Grid & UI-49 Counter Bar).
 * Also centralizes API 31+ `RemoteViews.setColorStateList` tinting behind an explicit
 * `Build.VERSION_CODES.S` gate (Guard 4 boundary).
 */
object DirectWidgetRenderer {

    internal const val REQ_KIND_LIST_TEMPLATE = 0x01
    internal const val REQ_KIND_TOGGLE_FILTER = 0x02
    internal const val REQ_KIND_RESET_STAGE = 0x03
    internal const val REQ_KIND_PREV_CHECKLIST = 0x04
    internal const val REQ_KIND_NEXT_CHECKLIST = 0x05
    internal const val REQ_KIND_FORCE_RESET = 0x06
    internal const val REQ_KIND_SHOW_ALL = 0x07
    internal const val REQ_KIND_OPEN_APP = 0x08
    internal const val REQ_KIND_OPEN_APP_ADD = 0x09

    internal fun encodeRequestCode(kind: Int, appWidgetId: Int): Int =
        ((kind and 0xFF) shl 24) or (appWidgetId and 0x00FFFFFF)

    internal fun applyColorStateListCompat(
        rv: RemoteViews,
        viewId: Int,
        methodName: String,
        tintColorInt: Int?,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorStateList(
                viewId,
                methodName,
                tintColorInt?.let { ColorStateList.valueOf(it) },
            )
        }
    }

    fun renderAll(context: Context) {
        val snapshot = WidgetSyncManager.snapshotFlow.value ?: return
        renderAll(context, snapshot, isContentFlip = false, isFilterFlip = false)
    }

    fun renderAll(
        context: Context,
        snapshot: WidgetUiSnapshot,
        isContentFlip: Boolean = false,
        isFilterFlip: Boolean = false,
    ) {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = AppWidgetManager.getInstance(appContext)

        val gridProvider = ComponentName(appContext, TotalCheckWidgetReceiver::class.java)
        val gridWidgetIds = manager.getAppWidgetIds(gridProvider)
        for (appWidgetId in gridWidgetIds) {
            GridWidgetRenderer.renderSingleGridWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = isContentFlip,
                isFilterFlip = isFilterFlip,
            )
        }

        val counterProvider = ComponentName(appContext, TotalCheckCounterWidgetReceiver::class.java)
        val counterWidgetIds = manager.getAppWidgetIds(counterProvider)
        for (appWidgetId in counterWidgetIds) {
            CounterBarWidgetRenderer.renderSingleCounterWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = isContentFlip,
            )
        }
    }

    fun renderSingleWidgetById(
        context: Context,
        appWidgetId: Int,
        snapshot: WidgetUiSnapshot,
        isContentFlip: Boolean = false,
        isFilterFlip: Boolean = false,
    ) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        val providerClass = manager.getAppWidgetInfo(appWidgetId)?.provider?.className
        if (providerClass == TotalCheckCounterWidgetReceiver::class.java.name) {
            CounterBarWidgetRenderer.renderSingleCounterWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = isContentFlip,
            )
        } else {
            GridWidgetRenderer.renderSingleGridWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = isContentFlip,
                isFilterFlip = isFilterFlip,
            )
        }
    }

    fun renderWidgetsByIds(
        context: Context,
        appWidgetIds: IntArray,
        snapshot: WidgetUiSnapshot,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        for (appWidgetId in appWidgetIds) {
            val widgetState = snapshot.stateForWidget(appWidgetId)
            GridWidgetRenderer.renderSingleGridWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = false,
                isFilterFlip = widgetState.showUncheckedOnly,
            )
        }
    }

    fun renderCounterWidgetsByIds(
        context: Context,
        appWidgetIds: IntArray,
        snapshot: WidgetUiSnapshot,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        for (appWidgetId in appWidgetIds) {
            CounterBarWidgetRenderer.renderSingleCounterWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = false,
            )
        }
    }

    fun resolveColumnCountForWidget(context: Context, appWidgetId: Int): Int {
        val manager = AppWidgetManager.getInstance(context.applicationContext)
        val options = manager.getAppWidgetOptions(appWidgetId)
        val (widthDp, heightDp) = WidgetRenderShared.resolveDimensionsDp(context, options)
        val tier = WidgetRenderShared.resolveSizeTier(widthDp, heightDp)
        return WidgetRenderShared.resolveColumnCount(tier)
    }

    internal fun buildRowRemoteViews(
        context: Context,
        rowItems: List<CheckItemEntity>,
        columnCount: Int,
        style: WidgetThemeStyle,
        checklistId: Long,
        displayConfig: ChecklistDisplayConfig = ChecklistDisplayConfig(),
        activeItemReminderIds: Set<Long> = emptySet(),
        activeAutoRestoreItemIds: Set<Long> = emptySet(),
    ): RemoteViews = GridWidgetRenderer.buildRowRemoteViews(
        context = context,
        rowItems = rowItems,
        columnCount = columnCount,
        style = style,
        checklistId = checklistId,
        displayConfig = displayConfig,
        activeItemReminderIds = activeItemReminderIds,
        activeAutoRestoreItemIds = activeAutoRestoreItemIds,
    )

    internal fun buildBlankSpaceRowRemoteViews(
        context: Context,
        checklistId: Long,
    ): RemoteViews = GridWidgetRenderer.buildBlankSpaceRowRemoteViews(
        context = context,
        checklistId = checklistId,
    )
}
