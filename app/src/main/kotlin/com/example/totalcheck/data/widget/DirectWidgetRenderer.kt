package com.example.totalcheck.data.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.model.TagCatalog

internal object WidgetDisplayTextFormatter {
    fun formatCounterCountText(
        isAllDone: Boolean,
        uncheckedCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultAllSetShort: String,
        defaultLeftCount: String,
    ): String {
        return if (isAllDone) {
            val customAllDone = displayConfig.allDoneLabel.trim()
            if (customAllDone.isNotEmpty()) {
                "\u2713 $customAllDone"
            } else {
                defaultAllSetShort
            }
        } else {
            val customPrefix = displayConfig.remainingPrefix.trim()
            if (customPrefix.isNotEmpty()) {
                "$customPrefix $uncheckedCount"
            } else {
                defaultLeftCount
            }
        }
    }

    fun formatHeaderFilterLabel(
        isAllDone: Boolean,
        showUncheckedOnly: Boolean,
        uncheckedCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultAllSetShort: String,
        defaultLeftCount: String,
    ): String {
        return if (isAllDone && !showUncheckedOnly) {
            val customAllDone = displayConfig.allDoneLabel.trim()
            if (customAllDone.isNotEmpty()) {
                "\u2713 $customAllDone"
            } else {
                defaultAllSetShort
            }
        } else {
            val customPrefix = displayConfig.remainingPrefix.trim()
            if (customPrefix.isNotEmpty()) {
                "$customPrefix $uncheckedCount"
            } else {
                defaultLeftCount
            }
        }
    }

    fun formatAllSetBadgeText(
        totalCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultAllSetWithCount: String,
    ): String {
        val customAllDone = displayConfig.allDoneLabel.trim()
        return if (customAllDone.isNotEmpty()) {
            "\u2713 $customAllDone ($totalCount)"
        } else {
            defaultAllSetWithCount
        }
    }

    fun formatProgressRatioText(
        checkedCount: Int,
        totalCount: Int,
        displayConfig: ChecklistDisplayConfig,
        defaultProgressRatio: String,
    ): String {
        val customChecked = displayConfig.checkedLabel.trim()
        return if (customChecked.isNotEmpty()) {
            "$customChecked $checkedCount/$totalCount"
        } else {
            defaultProgressRatio
        }
    }

    fun formatSingleColumnItemStatus(
        isChecked: Boolean,
        displayConfig: ChecklistDisplayConfig,
        defaultUncheckedLabel: String,
        defaultCheckedLabel: String,
    ): String {
        return if (isChecked) {
            displayConfig.resolveCheckedLabel(defaultCheckedLabel)
        } else {
            displayConfig.resolveUncheckedLabel(defaultUncheckedLabel)
        }
    }
}

private data class TileSlotIds(
    val containerId: Int,
    val iconId: Int,
    val labelId: Int,
    val reminderIconId: Int,
    val tagIconId: Int,
    val statusTextId: Int? = null,
)

private enum class WidgetSizeTier {
    COMPACT,
    STANDARD,
    EXPANDED
}

private data class ProgressBarGroupIds(
    val activeCuratedDarkId: Int,
    val doneCuratedDarkId: Int,
    val activeCuratedLightId: Int,
    val doneCuratedLightId: Int,
    val activeDynamicDarkId: Int,
    val doneDynamicDarkId: Int,
    val activeDynamicLightId: Int,
    val doneDynamicLightId: Int,
) {
    fun allIds(): IntArray = intArrayOf(
        activeCuratedDarkId,
        doneCuratedDarkId,
        activeCuratedLightId,
        doneCuratedLightId,
        activeDynamicDarkId,
        doneDynamicDarkId,
        activeDynamicLightId,
        doneDynamicLightId,
    )

    fun targetId(variant: WidgetThemeVariant, isAllDone: Boolean): Int = when (variant) {
        WidgetThemeVariant.CURATED_DARK -> if (isAllDone) doneCuratedDarkId else activeCuratedDarkId
        WidgetThemeVariant.CURATED_LIGHT -> if (isAllDone) doneCuratedLightId else activeCuratedLightId
        WidgetThemeVariant.DYNAMIC_DARK -> if (isAllDone) doneDynamicDarkId else activeDynamicDarkId
        WidgetThemeVariant.DYNAMIC_LIGHT -> if (isAllDone) doneDynamicLightId else activeDynamicLightId
    }
}

private data class CounterFlipSlotViewIds(
    val openAppId: Int,
    val titleId: Int,
    val reminderBadgeId: Int,
    val countId: Int,
    val progressGroupIds: ProgressBarGroupIds,
)

private data class FlipSlotViewIds(
    val listViewId: Int,
    val emptyStateId: Int,
    val emptyStatePillId: Int,
    val allSetStateId: Int,
    val allSetBadgeId: Int,
    val btnRecheckId: Int,
    val btnShowAllId: Int,
)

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

    private val FULL_PROGRESS_IDS = ProgressBarGroupIds(
        activeCuratedDarkId = R.id.widget_progress_active_curated_dark,
        doneCuratedDarkId = R.id.widget_progress_done_curated_dark,
        activeCuratedLightId = R.id.widget_progress_active_curated_light,
        doneCuratedLightId = R.id.widget_progress_done_curated_light,
        activeDynamicDarkId = R.id.widget_progress_active_dynamic_dark,
        doneDynamicDarkId = R.id.widget_progress_done_dynamic_dark,
        activeDynamicLightId = R.id.widget_progress_active_dynamic_light,
        doneDynamicLightId = R.id.widget_progress_done_dynamic_light,
    )

    private val SLOT_0_IDS = FlipSlotViewIds(
        listViewId = R.id.widget_list_s0,
        emptyStateId = R.id.widget_empty_state_0,
        emptyStatePillId = R.id.widget_empty_state_pill_0,
        allSetStateId = R.id.widget_all_set_state_0,
        allSetBadgeId = R.id.widget_all_set_badge_0,
        btnRecheckId = R.id.widget_btn_recheck_0,
        btnShowAllId = R.id.widget_btn_show_all_0,
    )

    private val SLOT_1_IDS = FlipSlotViewIds(
        listViewId = R.id.widget_list_s1,
        emptyStateId = R.id.widget_empty_state_1,
        emptyStatePillId = R.id.widget_empty_state_pill_1,
        allSetStateId = R.id.widget_all_set_state_1,
        allSetBadgeId = R.id.widget_all_set_badge_1,
        btnRecheckId = R.id.widget_btn_recheck_1,
        btnShowAllId = R.id.widget_btn_show_all_1,
    )

    private val COUNTER_SLOT_0_IDS = CounterFlipSlotViewIds(
        openAppId = R.id.widget_counter_open_app_0,
        titleId = R.id.widget_counter_title_0,
        reminderBadgeId = R.id.widget_counter_reminder_0,
        countId = R.id.widget_counter_count_0,
        progressGroupIds = ProgressBarGroupIds(
            activeCuratedDarkId = R.id.widget_counter_progress_active_curated_dark_0,
            doneCuratedDarkId = R.id.widget_counter_progress_done_curated_dark_0,
            activeCuratedLightId = R.id.widget_counter_progress_active_curated_light_0,
            doneCuratedLightId = R.id.widget_counter_progress_done_curated_light_0,
            activeDynamicDarkId = R.id.widget_counter_progress_active_dynamic_dark_0,
            doneDynamicDarkId = R.id.widget_counter_progress_done_dynamic_dark_0,
            activeDynamicLightId = R.id.widget_counter_progress_active_dynamic_light_0,
            doneDynamicLightId = R.id.widget_counter_progress_done_dynamic_light_0,
        ),
    )

    private val COUNTER_SLOT_1_IDS = CounterFlipSlotViewIds(
        openAppId = R.id.widget_counter_open_app_1,
        titleId = R.id.widget_counter_title_1,
        reminderBadgeId = R.id.widget_counter_reminder_1,
        countId = R.id.widget_counter_count_1,
        progressGroupIds = ProgressBarGroupIds(
            activeCuratedDarkId = R.id.widget_counter_progress_active_curated_dark_1,
            doneCuratedDarkId = R.id.widget_counter_progress_done_curated_dark_1,
            activeCuratedLightId = R.id.widget_counter_progress_active_curated_light_1,
            doneCuratedLightId = R.id.widget_counter_progress_done_curated_light_1,
            activeDynamicDarkId = R.id.widget_counter_progress_active_dynamic_dark_1,
            doneDynamicDarkId = R.id.widget_counter_progress_done_dynamic_dark_1,
            activeDynamicLightId = R.id.widget_counter_progress_active_dynamic_light_1,
            doneDynamicLightId = R.id.widget_counter_progress_done_dynamic_light_1,
        ),
    )

    private val TILE_0_SINGLE_COL_IDS = TileSlotIds(
        containerId = R.id.tile_0,
        iconId = R.id.tile_0_icon,
        labelId = R.id.tile_0_label,
        reminderIconId = R.id.tile_0_reminder,
        tagIconId = R.id.tile_0_tag,
        statusTextId = R.id.tile_0_status,
    )

    private val TILE_0_MULTI_COL_IDS = TileSlotIds(
        containerId = R.id.tile_0,
        iconId = R.id.tile_0_icon,
        labelId = R.id.tile_0_label,
        reminderIconId = R.id.tile_0_reminder,
        tagIconId = R.id.tile_0_tag,
    )

    private val TILE_1_IDS = TileSlotIds(
        containerId = R.id.tile_1,
        iconId = R.id.tile_1_icon,
        labelId = R.id.tile_1_label,
        reminderIconId = R.id.tile_1_reminder,
        tagIconId = R.id.tile_1_tag,
    )

    private val TILE_2_IDS = TileSlotIds(
        containerId = R.id.tile_2,
        iconId = R.id.tile_2_icon,
        labelId = R.id.tile_2_label,
        reminderIconId = R.id.tile_2_reminder,
        tagIconId = R.id.tile_2_tag,
    )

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
            renderSingleGridWidget(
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
            renderSingleCounterWidget(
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
            renderSingleCounterWidget(
                context = localizedContext,
                manager = manager,
                appWidgetId = appWidgetId,
                snapshot = snapshot,
                isContentFlip = isContentFlip,
            )
        } else {
            renderSingleGridWidget(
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
        snapshot: WidgetUiSnapshot
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        for (appWidgetId in appWidgetIds) {
            val widgetState = snapshot.stateForWidget(appWidgetId)
            renderSingleGridWidget(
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
        snapshot: WidgetUiSnapshot
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = AppWidgetManager.getInstance(appContext)
        for (appWidgetId in appWidgetIds) {
            renderSingleCounterWidget(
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
        val (widthDp, heightDp) = resolveDimensionsDp(context, options)
        val tier = resolveSizeTier(widthDp, heightDp)
        return resolveColumnCount(tier)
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
    ): RemoteViews {
        val rowLayoutRes = when {
            columnCount <= 1 -> R.layout.widget_row_1col
            columnCount >= 3 -> R.layout.widget_row_3col
            else -> R.layout.widget_row_2col
        }
        val rowRv = RemoteViews(context.packageName, rowLayoutRes)
        val item0 = rowItems.getOrNull(0)
        bindTileSlot(
            context = context,
            rowRv = rowRv,
            slotIds = if (columnCount <= 1) TILE_0_SINGLE_COL_IDS else TILE_0_MULTI_COL_IDS,
            item = item0,
            style = style,
            checklistId = checklistId,
            displayConfig = displayConfig,
            hasItemReminder = item0 != null && item0.id in activeItemReminderIds,
            hasAutoRestore = item0 != null && item0.id in activeAutoRestoreItemIds,
        )
        if (columnCount >= 2) {
            val item1 = rowItems.getOrNull(1)
            bindTileSlot(
                context = context,
                rowRv = rowRv,
                slotIds = TILE_1_IDS,
                item = item1,
                style = style,
                checklistId = checklistId,
                displayConfig = displayConfig,
                hasItemReminder = item1 != null && item1.id in activeItemReminderIds,
                hasAutoRestore = item1 != null && item1.id in activeAutoRestoreItemIds,
            )
        }
        if (columnCount >= 3) {
            val item2 = rowItems.getOrNull(2)
            bindTileSlot(
                context = context,
                rowRv = rowRv,
                slotIds = TILE_2_IDS,
                item = item2,
                style = style,
                checklistId = checklistId,
                displayConfig = displayConfig,
                hasItemReminder = item2 != null && item2.id in activeItemReminderIds,
                hasAutoRestore = item2 != null && item2.id in activeAutoRestoreItemIds,
            )
        }
        return rowRv
    }

    internal fun buildBlankSpaceRowRemoteViews(
        context: Context,
        checklistId: Long,
    ): RemoteViews {
        val rowRv = RemoteViews(context.packageName, R.layout.widget_row_blank_space)
        val fillInIntent = Intent().apply {
            putExtra(TotalCheckWidgetReceiver.EXTRA_COMMAND, TotalCheckWidgetReceiver.CMD_OPEN_APP)
            putExtra(TotalCheckWidgetReceiver.EXTRA_CHECKLIST_ID, checklistId)
        }
        rowRv.setOnClickFillInIntent(R.id.widget_blank_space_row, fillInIntent)
        return rowRv
    }

    private fun resolveColumnCount(tier: WidgetSizeTier): Int = when (tier) {
        WidgetSizeTier.COMPACT -> 1
        WidgetSizeTier.STANDARD -> 2
        WidgetSizeTier.EXPANDED -> 3
    }

    private fun renderSingleGridWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetUiSnapshot,
        isContentFlip: Boolean,
        isFilterFlip: Boolean,
    ) {
        val style = resolveWidgetStyle(context, snapshot.themeConfig)
        val options = manager.getAppWidgetOptions(appWidgetId)
        val (widthDp, heightDp) = resolveDimensionsDp(context, options)
        val tier = resolveSizeTier(widthDp, heightDp)

        val widgetState = snapshot.stateForWidget(appWidgetId)
        val activeChecklist = snapshot.resolveActiveChecklist(appWidgetId)
        if (activeChecklist == null) {
            val emptyRv = buildEmptyRemoteViews(context, appWidgetId, style)
            manager.updateAppWidget(appWidgetId, emptyRv)
            return
        }

        val checklistItems = snapshot.itemsForChecklist(activeChecklist.id)
        val reminderSummary = snapshot.reminderSummaryForChecklist(activeChecklist.id)
        val displayConfig = snapshot.displayConfigForChecklist(activeChecklist.id)
        val totalCount = checklistItems.size
        val uncheckedCount = checklistItems.count { !it.isChecked }
        val checkedCount = totalCount - uncheckedCount
        val hasMultipleChecklists = snapshot.checklists.size > 1

        val visibleItems = if (widgetState.showUncheckedOnly) {
            checklistItems.filter { !it.isChecked }
        } else {
            checklistItems
        }
        val showResetButton = tier == WidgetSizeTier.STANDARD || tier == WidgetSizeTier.EXPANDED
        val showExpandedBar = tier == WidgetSizeTier.EXPANDED
        val columnCount = resolveColumnCount(tier)
        val flipSlot = widgetState.checklistFlipSlot and 1
        val activeSlotIds = if (flipSlot == 0) SLOT_0_IDS else SLOT_1_IDS
        val inactiveSlotIds = if (flipSlot == 0) SLOT_1_IDS else SLOT_0_IDS

        val fullRv = buildFullRemoteViews(
            context = context,
            appWidgetId = appWidgetId,
            style = style,
            tier = tier,
            checklist = activeChecklist,
            reminderSummary = reminderSummary,
            displayConfig = displayConfig,
            totalCount = totalCount,
            checkedCount = checkedCount,
            uncheckedCount = uncheckedCount,
            visibleItems = visibleItems,
            showUncheckedOnly = widgetState.showUncheckedOnly,
            isResetConfirmActive = widgetState.isResetConfirmActive,
            hasMultipleChecklists = hasMultipleChecklists,
            showResetButton = showResetButton,
            showExpandedBar = showExpandedBar,
            columnCount = columnCount,
            flipSlot = flipSlot,
            activeSlotIds = activeSlotIds,
            inactiveSlotIds = inactiveSlotIds,
            isContentFlip = isContentFlip,
            isFilterFlip = isFilterFlip,
        )

        manager.updateAppWidget(appWidgetId, fullRv)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && visibleItems.isNotEmpty()) {
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(appWidgetId, activeSlotIds.listViewId)
            if (!isContentFlip) {
                @Suppress("DEPRECATION")
                manager.notifyAppWidgetViewDataChanged(appWidgetId, inactiveSlotIds.listViewId)
            }
        }
    }

    private fun renderSingleCounterWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetUiSnapshot,
        isContentFlip: Boolean,
    ) {
        val style = resolveWidgetStyle(context, snapshot.themeConfig)
        val widgetState = snapshot.stateForWidget(appWidgetId)
        val activeChecklist = snapshot.resolveActiveChecklist(appWidgetId)
        if (activeChecklist == null) {
            val emptyRv = buildEmptyRemoteViews(context, appWidgetId, style)
            manager.updateAppWidget(appWidgetId, emptyRv)
            return
        }

        val options = manager.getAppWidgetOptions(appWidgetId)
        val (widthDp, _) = resolveDimensionsDp(context, options)
        val isWide = widthDp >= 220f

        val checklistItems = snapshot.itemsForChecklist(activeChecklist.id)
        val reminderSummary = snapshot.reminderSummaryForChecklist(activeChecklist.id)
        val displayConfig = snapshot.displayConfigForChecklist(activeChecklist.id)
        val totalCount = checklistItems.size
        val uncheckedCount = checklistItems.count { !it.isChecked }
        val checkedCount = totalCount - uncheckedCount
        val hasMultipleChecklists = snapshot.checklists.size > 1
        val flipSlot = widgetState.checklistFlipSlot and 1
        val activeSlotIds = if (flipSlot == 0) COUNTER_SLOT_0_IDS else COUNTER_SLOT_1_IDS
        val inactiveSlotIds = if (flipSlot == 0) COUNTER_SLOT_1_IDS else COUNTER_SLOT_0_IDS

        val counterRv = buildCounterBarRemoteViews(
            context = context,
            appWidgetId = appWidgetId,
            style = style,
            checklist = activeChecklist,
            reminderSummary = reminderSummary,
            displayConfig = displayConfig,
            totalCount = totalCount,
            checkedCount = checkedCount,
            uncheckedCount = uncheckedCount,
            isWide = isWide,
            isResetConfirmActive = widgetState.isResetConfirmActive,
            hasMultipleChecklists = hasMultipleChecklists,
            flipSlot = flipSlot,
            activeSlotIds = activeSlotIds,
            inactiveSlotIds = inactiveSlotIds,
            isContentFlip = isContentFlip,
        )
        manager.updateAppWidget(appWidgetId, counterRv)
    }

    private fun buildEmptyRemoteViews(
        context: Context,
        appWidgetId: Int,
        style: WidgetThemeStyle,
    ): RemoteViews {
        return RemoteViews(context.packageName, R.layout.widget_empty).apply {
            setInt(R.id.widget_empty_root, "setBackgroundResource", style.containerBgRes)
            setTextColor(R.id.widget_empty_hint, style.textMuted)
            setOnClickPendingIntent(
                R.id.widget_empty_root,
                buildOpenAppPendingIntent(
                    context = context,
                    checklistId = null,
                    appWidgetId = appWidgetId,
                    autoFocusInput = true,
                )
            )
        }
    }

    private fun buildCounterBarRemoteViews(
        context: Context,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        checklist: ChecklistEntity,
        reminderSummary: WidgetReminderSummary,
        displayConfig: ChecklistDisplayConfig,
        totalCount: Int,
        checkedCount: Int,
        uncheckedCount: Int,
        isWide: Boolean,
        isResetConfirmActive: Boolean,
        hasMultipleChecklists: Boolean,
        flipSlot: Int,
        activeSlotIds: CounterFlipSlotViewIds,
        inactiveSlotIds: CounterFlipSlotViewIds,
        isContentFlip: Boolean,
    ): RemoteViews {
        return RemoteViews(context.packageName, R.layout.widget_counter_bar).also { rv ->
            rv.setInt(R.id.widget_counter_root, "setBackgroundResource", style.containerBgRes)

            bindCounterSlot(
                context = context,
                appWidgetId = appWidgetId,
                style = style,
                rv = rv,
                slotIds = activeSlotIds,
                checklist = checklist,
                reminderSummary = reminderSummary,
                displayConfig = displayConfig,
                isWide = isWide,
                totalCount = totalCount,
                checkedCount = checkedCount,
                uncheckedCount = uncheckedCount,
            )

            if (isContentFlip) {
                rv.setDisplayedChild(R.id.widget_counter_flipper, flipSlot)
            } else {
                bindCounterSlot(
                    context = context,
                    appWidgetId = appWidgetId,
                    style = style,
                    rv = rv,
                    slotIds = inactiveSlotIds,
                    checklist = checklist,
                    reminderSummary = reminderSummary,
                    displayConfig = displayConfig,
                    isWide = isWide,
                    totalCount = totalCount,
                    checkedCount = checkedCount,
                    uncheckedCount = uncheckedCount,
                )
            }

            bindResetButtons(
                context = context,
                rv = rv,
                appWidgetId = appWidgetId,
                style = style,
                resetButtonId = R.id.widget_counter_btn_reset,
                confirmButtonId = R.id.widget_counter_btn_reset_confirm,
                checklistId = checklist.id,
                visible = isWide && totalCount > 0,
                isResetConfirmActive = isResetConfirmActive,
            )

            bindSwitchButtons(
                context = context,
                rv = rv,
                appWidgetId = appWidgetId,
                style = style,
                checklistId = checklist.id,
                enabled = hasMultipleChecklists,
                prevButtonId = R.id.widget_counter_btn_prev,
                nextButtonId = R.id.widget_counter_btn_next,
            )
        }
    }

    private fun bindCounterSlot(
        context: Context,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        rv: RemoteViews,
        slotIds: CounterFlipSlotViewIds,
        checklist: ChecklistEntity,
        reminderSummary: WidgetReminderSummary,
        displayConfig: ChecklistDisplayConfig,
        isWide: Boolean,
        totalCount: Int,
        checkedCount: Int,
        uncheckedCount: Int,
    ) {
        val isAllDone = totalCount > 0 && uncheckedCount == 0
        val openAppIntent = buildOpenAppPendingIntent(context, checklist.id, appWidgetId)

        rv.setTextViewText(slotIds.titleId, checklist.name)
        rv.setTextColor(slotIds.titleId, style.textPrimary)
        rv.setOnClickPendingIntent(slotIds.openAppId, openAppIntent)

        if (reminderSummary.hasAnyActiveReminder) {
            val timeText = reminderSummary.primaryTimeText
            val badgeText = if (isWide && timeText != null) {
                "\uD83D\uDD14 $timeText"
            } else {
                "\uD83D\uDD14"
            }
            rv.setViewVisibility(slotIds.reminderBadgeId, View.VISIBLE)
            rv.setTextViewText(slotIds.reminderBadgeId, badgeText)
            rv.setTextColor(slotIds.reminderBadgeId, style.accentPrimary)
        } else {
            rv.setViewVisibility(slotIds.reminderBadgeId, View.GONE)
        }

        val countText = WidgetDisplayTextFormatter.formatCounterCountText(
            isAllDone = isAllDone,
            uncheckedCount = uncheckedCount,
            displayConfig = displayConfig,
            defaultAllSetShort = context.getString(R.string.widget_all_set_short),
            defaultLeftCount = context.getString(R.string.widget_left_count, uncheckedCount),
        )
        rv.setTextViewText(slotIds.countId, countText)
        rv.setTextColor(
            slotIds.countId,
            if (isAllDone) style.accentPrimary else style.accentTertiary
        )

        bindProgressViews(
            context = context,
            rv = rv,
            style = style,
            groupIds = slotIds.progressGroupIds,
            ratioViewId = null,
            displayConfig = displayConfig,
            checkedCount = checkedCount,
            totalCount = totalCount,
            isAllDone = isAllDone,
        )
    }

    private fun bindFullHeaderViews(
        context: Context,
        rv: RemoteViews,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        tier: WidgetSizeTier,
        checklist: ChecklistEntity,
        reminderSummary: WidgetReminderSummary,
        displayConfig: ChecklistDisplayConfig,
        totalCount: Int,
        checkedCount: Int,
        uncheckedCount: Int,
        showUncheckedOnly: Boolean,
        isResetConfirmActive: Boolean,
        hasMultipleChecklists: Boolean,
        showResetButton: Boolean,
        showExpandedBar: Boolean,
        isFilterFlip: Boolean,
    ) {
        val isAllDone = totalCount > 0 && uncheckedCount == 0
        val openAppIntent = buildOpenAppPendingIntent(context, checklist.id, appWidgetId)

        // Primary Header
        rv.setTextViewText(R.id.widget_header_title, checklist.name)
        rv.setTextColor(R.id.widget_header_title, style.textPrimary)
        rv.setOnClickPendingIntent(R.id.widget_header_title, openAppIntent)

        if (reminderSummary.hasAnyActiveReminder) {
            val timeText = reminderSummary.primaryTimeText
            val badgeText = if (tier != WidgetSizeTier.COMPACT && timeText != null) {
                "\uD83D\uDD14 $timeText"
            } else {
                "\uD83D\uDD14"
            }
            rv.setViewVisibility(R.id.widget_header_reminder_badge, View.VISIBLE)
            rv.setTextViewText(R.id.widget_header_reminder_badge, badgeText)
            rv.setInt(R.id.widget_header_reminder_badge, "setBackgroundResource", style.surfacePillBgRes)
            rv.setTextColor(R.id.widget_header_reminder_badge, style.accentPrimary)
            rv.setOnClickPendingIntent(R.id.widget_header_reminder_badge, openAppIntent)
        } else {
            rv.setViewVisibility(R.id.widget_header_reminder_badge, View.GONE)
        }

        // Lock pill label to concise count so toggling filter never squeezes the checklist title.
        val filterLabel = WidgetDisplayTextFormatter.formatHeaderFilterLabel(
            isAllDone = isAllDone,
            showUncheckedOnly = showUncheckedOnly,
            uncheckedCount = uncheckedCount,
            displayConfig = displayConfig,
            defaultAllSetShort = context.getString(R.string.widget_all_set_short),
            defaultLeftCount = context.getString(R.string.widget_left_count, uncheckedCount),
        )
        val filterIntent = buildBroadcastPendingIntent(
            context = context,
            requestKind = REQ_KIND_TOGGLE_FILTER,
            command = TotalCheckWidgetReceiver.CMD_TOGGLE_FILTER,
            appWidgetId = appWidgetId,
        )
        rv.setTextViewText(R.id.widget_btn_filter_normal, filterLabel)
        rv.setInt(
            R.id.widget_btn_filter_normal,
            "setBackgroundResource",
            if (isAllDone) style.primaryPillBgRes else style.buttonPillBgRes
        )
        applyPillBackgroundTint(
            rv = rv,
            viewId = R.id.widget_btn_filter_normal,
            tintColorInt = if (style.hasCustomColors && isAllDone) style.primaryContainer else null
        )
        rv.setTextColor(
            R.id.widget_btn_filter_normal,
            if (isAllDone) style.onPrimaryContainer else style.textPrimary
        )
        rv.setOnClickPendingIntent(R.id.widget_btn_filter_normal, filterIntent)

        rv.setTextViewText(R.id.widget_btn_filter_active, filterLabel)
        rv.setInt(
            R.id.widget_btn_filter_active,
            "setBackgroundResource",
            style.tertiaryPillBgRes
        )
        applyPillBackgroundTint(
            rv = rv,
            viewId = R.id.widget_btn_filter_active,
            tintColorInt = if (style.hasCustomColors) style.accentTertiary else null
        )
        rv.setTextColor(R.id.widget_btn_filter_active, style.onTertiary)
        rv.setOnClickPendingIntent(R.id.widget_btn_filter_active, filterIntent)

        if (isFilterFlip) {
            rv.setDisplayedChild(R.id.widget_filter_pill_flipper, if (showUncheckedOnly) 1 else 0)
        }

        bindResetButtons(
            context = context,
            rv = rv,
            appWidgetId = appWidgetId,
            style = style,
            resetButtonId = R.id.widget_btn_reset,
            confirmButtonId = R.id.widget_btn_reset_confirm,
            checklistId = checklist.id,
            visible = showResetButton && totalCount > 0,
            isResetConfirmActive = isResetConfirmActive,
        )

        bindSwitchButtons(
            context = context,
            rv = rv,
            appWidgetId = appWidgetId,
            style = style,
            checklistId = checklist.id,
            enabled = hasMultipleChecklists
        )

        // Tier 4 Secondary Progress & Quick Add Bar
        if (showExpandedBar) {
            rv.setViewVisibility(R.id.widget_expanded_bar, View.VISIBLE)
            rv.setInt(R.id.widget_progress_pill, "setBackgroundResource", style.surfacePillBgRes)
            bindProgressViews(
                context = context,
                rv = rv,
                style = style,
                groupIds = FULL_PROGRESS_IDS,
                ratioViewId = R.id.widget_progress_ratio,
                displayConfig = displayConfig,
                checkedCount = checkedCount,
                totalCount = totalCount,
                isAllDone = isAllDone,
            )
            rv.setTextColor(R.id.widget_progress_ratio, style.textMuted)
            rv.setInt(R.id.widget_btn_add_short, "setBackgroundResource", style.primaryPillBgRes)
            applyPillBackgroundTint(
                rv = rv,
                viewId = R.id.widget_btn_add_short,
                tintColorInt = if (style.hasCustomColors) style.primaryContainer else null
            )
            rv.setTextColor(R.id.widget_btn_add_short, style.onPrimaryContainer)
            rv.setOnClickPendingIntent(R.id.widget_progress_pill, openAppIntent)
            rv.setOnClickPendingIntent(
                R.id.widget_btn_add_short,
                buildOpenAppPendingIntent(
                    context = context,
                    checklistId = checklist.id,
                    appWidgetId = appWidgetId,
                    autoFocusInput = true,
                )
            )
        } else {
            rv.setViewVisibility(R.id.widget_expanded_bar, View.GONE)
        }
    }

    private fun buildFullRemoteViews(
        context: Context,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        tier: WidgetSizeTier,
        checklist: ChecklistEntity,
        reminderSummary: WidgetReminderSummary,
        displayConfig: ChecklistDisplayConfig,
        totalCount: Int,
        checkedCount: Int,
        uncheckedCount: Int,
        visibleItems: List<CheckItemEntity>,
        showUncheckedOnly: Boolean,
        isResetConfirmActive: Boolean,
        hasMultipleChecklists: Boolean,
        showResetButton: Boolean,
        showExpandedBar: Boolean,
        columnCount: Int,
        flipSlot: Int,
        activeSlotIds: FlipSlotViewIds,
        inactiveSlotIds: FlipSlotViewIds,
        isContentFlip: Boolean,
        isFilterFlip: Boolean,
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_full)
        rv.setInt(R.id.widget_root, "setBackgroundResource", style.containerBgRes)
        val openAppAddIntent = buildOpenAppPendingIntent(
            context = context,
            checklistId = checklist.id,
            appWidgetId = appWidgetId,
            autoFocusInput = true,
        )

        bindFullHeaderViews(
            context = context,
            rv = rv,
            appWidgetId = appWidgetId,
            style = style,
            tier = tier,
            checklist = checklist,
            reminderSummary = reminderSummary,
            displayConfig = displayConfig,
            totalCount = totalCount,
            checkedCount = checkedCount,
            uncheckedCount = uncheckedCount,
            showUncheckedOnly = showUncheckedOnly,
            isResetConfirmActive = isResetConfirmActive,
            hasMultipleChecklists = hasMultipleChecklists,
            showResetButton = showResetButton,
            showExpandedBar = showExpandedBar,
            isFilterFlip = isFilterFlip,
        )

        val activeItemReminderIds = reminderSummary.activeItemRemindersByItemId.keys
        val activeAutoRestoreItemIds = reminderSummary.activeAutoRestoreItemIds

        bindFlipSlotContent(
            context = context,
            rv = rv,
            appWidgetId = appWidgetId,
            style = style,
            slotIds = activeSlotIds,
            checklist = checklist,
            displayConfig = displayConfig,
            totalCount = totalCount,
            visibleItems = visibleItems,
            activeItemReminderIds = activeItemReminderIds,
            activeAutoRestoreItemIds = activeAutoRestoreItemIds,
            columnCount = columnCount,
            openAppAddIntent = openAppAddIntent,
        )

        if (isContentFlip) {
            // Preserve the outgoing slot's existing ListView content during the 140ms fade-out.
            rv.setDisplayedChild(R.id.widget_content_flipper, flipSlot)
        } else {
            // Keep the hidden slot synced for Launcher cold restarts (which default ViewFlipper to child 0).
            bindFlipSlotContent(
                context = context,
                rv = rv,
                appWidgetId = appWidgetId,
                style = style,
                slotIds = inactiveSlotIds,
                checklist = checklist,
                displayConfig = displayConfig,
                totalCount = totalCount,
                visibleItems = visibleItems,
                activeItemReminderIds = activeItemReminderIds,
                activeAutoRestoreItemIds = activeAutoRestoreItemIds,
                columnCount = columnCount,
                openAppAddIntent = openAppAddIntent,
            )
        }

        return rv
    }

    private fun bindFlipSlotContent(
        context: Context,
        rv: RemoteViews,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        slotIds: FlipSlotViewIds,
        checklist: ChecklistEntity,
        displayConfig: ChecklistDisplayConfig,
        totalCount: Int,
        visibleItems: List<CheckItemEntity>,
        activeItemReminderIds: Set<Long>,
        activeAutoRestoreItemIds: Set<Long>,
        columnCount: Int,
        openAppAddIntent: PendingIntent,
    ) {
        when {
            totalCount == 0 -> {
                rv.setViewVisibility(slotIds.listViewId, View.GONE)
                rv.setViewVisibility(slotIds.allSetStateId, View.GONE)
                rv.setViewVisibility(slotIds.emptyStateId, View.VISIBLE)
                rv.setInt(slotIds.emptyStatePillId, "setBackgroundResource", style.buttonPillBgRes)
                rv.setTextColor(slotIds.emptyStatePillId, style.textPrimary)
                rv.setOnClickPendingIntent(slotIds.emptyStatePillId, openAppAddIntent)
            }

            visibleItems.isEmpty() -> {
                rv.setViewVisibility(slotIds.listViewId, View.GONE)
                rv.setViewVisibility(slotIds.emptyStateId, View.GONE)
                rv.setViewVisibility(slotIds.allSetStateId, View.VISIBLE)
                val allSetBadgeText = WidgetDisplayTextFormatter.formatAllSetBadgeText(
                    totalCount = totalCount,
                    displayConfig = displayConfig,
                    defaultAllSetWithCount = context.getString(R.string.widget_all_set_with_count, totalCount),
                )
                rv.setTextViewText(slotIds.allSetBadgeId, allSetBadgeText)
                rv.setInt(slotIds.allSetBadgeId, "setBackgroundResource", style.primaryPillBgRes)
                applyPillBackgroundTint(
                    rv = rv,
                    viewId = slotIds.allSetBadgeId,
                    tintColorInt = if (style.hasCustomColors) style.primaryContainer else null
                )
                rv.setTextColor(slotIds.allSetBadgeId, style.onPrimaryContainer)
                rv.setInt(slotIds.btnRecheckId, "setBackgroundResource", style.buttonPillBgRes)
                rv.setTextColor(slotIds.btnRecheckId, style.textPrimary)
                rv.setOnClickPendingIntent(
                    slotIds.btnRecheckId,
                    buildBroadcastPendingIntent(
                        context = context,
                        requestKind = REQ_KIND_FORCE_RESET,
                        command = TotalCheckWidgetReceiver.CMD_FORCE_RESET,
                        appWidgetId = appWidgetId,
                        checklistId = checklist.id,
                    )
                )
                rv.setInt(slotIds.btnShowAllId, "setBackgroundResource", style.primaryPillBgRes)
                applyPillBackgroundTint(
                    rv = rv,
                    viewId = slotIds.btnShowAllId,
                    tintColorInt = if (style.hasCustomColors) style.primaryContainer else null
                )
                rv.setTextColor(slotIds.btnShowAllId, style.onPrimaryContainer)
                rv.setOnClickPendingIntent(
                    slotIds.btnShowAllId,
                    buildBroadcastPendingIntent(
                        context = context,
                        requestKind = REQ_KIND_SHOW_ALL,
                        command = TotalCheckWidgetReceiver.CMD_SHOW_ALL,
                        appWidgetId = appWidgetId,
                    )
                )
            }

            else -> {
                rv.setViewVisibility(slotIds.emptyStateId, View.GONE)
                rv.setViewVisibility(slotIds.allSetStateId, View.GONE)
                rv.setViewVisibility(slotIds.listViewId, View.VISIBLE)

                val templateIntent = Intent(context, TotalCheckWidgetReceiver::class.java).apply {
                    action = TotalCheckWidgetReceiver.ACTION_WIDGET_COMMAND
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    data = Uri.parse("totalcheck://widget/$appWidgetId/list")
                }
                val templateFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val templatePendingIntent = PendingIntent.getBroadcast(
                    context,
                    encodeRequestCode(REQ_KIND_LIST_TEMPLATE, appWidgetId),
                    templateIntent,
                    templateFlags
                )
                rv.setPendingIntentTemplate(slotIds.listViewId, templatePendingIntent)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    bindCollectionItemsApi31(
                        context = context,
                        rv = rv,
                        listViewId = slotIds.listViewId,
                        visibleItems = visibleItems,
                        displayConfig = displayConfig,
                        activeItemReminderIds = activeItemReminderIds,
                        activeAutoRestoreItemIds = activeAutoRestoreItemIds,
                        columnCount = columnCount,
                        style = style,
                        checklistId = checklist.id,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    val serviceIntent = Intent(context, TotalCheckWidgetViewsService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        data = Uri.parse("${toUri(Intent.URI_INTENT_SCHEME)}#slot_${slotIds.listViewId}")
                    }
                    @Suppress("DEPRECATION")
                    rv.setRemoteAdapter(slotIds.listViewId, serviceIntent)
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun bindCollectionItemsApi31(
        context: Context,
        rv: RemoteViews,
        listViewId: Int,
        visibleItems: List<CheckItemEntity>,
        displayConfig: ChecklistDisplayConfig,
        activeItemReminderIds: Set<Long>,
        activeAutoRestoreItemIds: Set<Long>,
        columnCount: Int,
        style: WidgetThemeStyle,
        checklistId: Long,
    ) {
        val builder = RemoteViews.RemoteCollectionItems.Builder()
            .setHasStableIds(true)
            .setViewTypeCount(4)

        if (columnCount <= 1) {
            for (item in visibleItems) {
                builder.addItem(
                    item.id,
                    buildRowRemoteViews(
                        context = context,
                        rowItems = listOf(item),
                        columnCount = 1,
                        style = style,
                        checklistId = checklistId,
                        displayConfig = displayConfig,
                        activeItemReminderIds = activeItemReminderIds,
                        activeAutoRestoreItemIds = activeAutoRestoreItemIds,
                    )
                )
            }
        } else {
            val size = visibleItems.size
            var idx = 0
            while (idx < size) {
                val end = (idx + columnCount).coerceAtMost(size)
                val rowItems = visibleItems.subList(idx, end)
                builder.addItem(
                    rowItems[0].id,
                    buildRowRemoteViews(
                        context = context,
                        rowItems = rowItems,
                        columnCount = columnCount,
                        style = style,
                        checklistId = checklistId,
                        displayConfig = displayConfig,
                        activeItemReminderIds = activeItemReminderIds,
                        activeAutoRestoreItemIds = activeAutoRestoreItemIds,
                    )
                )
                idx = end
            }
        }

        if (visibleItems.isNotEmpty()) {
            builder.addItem(-1001L, buildBlankSpaceRowRemoteViews(context, checklistId))
            builder.addItem(-1002L, buildBlankSpaceRowRemoteViews(context, checklistId))
        }

        rv.setRemoteAdapter(listViewId, builder.build())
    }

    private fun bindTileSlot(
        context: Context,
        rowRv: RemoteViews,
        slotIds: TileSlotIds,
        item: CheckItemEntity?,
        style: WidgetThemeStyle,
        checklistId: Long,
        displayConfig: ChecklistDisplayConfig,
        hasItemReminder: Boolean = false,
        hasAutoRestore: Boolean = false,
    ) {
        if (item == null) {
            rowRv.setViewVisibility(slotIds.containerId, View.VISIBLE)
            rowRv.setInt(slotIds.containerId, "setBackgroundResource", android.R.color.transparent)
            rowRv.setViewVisibility(slotIds.iconId, View.INVISIBLE)
            rowRv.setTextViewText(slotIds.labelId, "")
            rowRv.setViewVisibility(slotIds.reminderIconId, View.GONE)
            rowRv.setViewVisibility(slotIds.tagIconId, View.GONE)
            slotIds.statusTextId?.let { rowRv.setViewVisibility(it, View.GONE) }
            val fillInIntent = Intent().apply {
                putExtra(TotalCheckWidgetReceiver.EXTRA_COMMAND, TotalCheckWidgetReceiver.CMD_OPEN_APP)
                putExtra(TotalCheckWidgetReceiver.EXTRA_CHECKLIST_ID, checklistId)
            }
            rowRv.setOnClickFillInIntent(slotIds.containerId, fillInIntent)
            return
        }

        rowRv.setViewVisibility(slotIds.containerId, View.VISIBLE)
        val tileBgRes = when {
            hasAutoRestore && item.isChecked -> style.tileAutoRestoreCheckedBgRes
            hasAutoRestore -> style.tileAutoRestoreUncheckedBgRes
            item.isChecked -> style.tileCheckedBgRes
            else -> style.tileUncheckedBgRes
        }
        rowRv.setInt(slotIds.containerId, "setBackgroundResource", tileBgRes)

        val leftIconRes = when {
            item.isChecked -> style.checkIconRes
            hasAutoRestore -> style.autoRestoreDotIconRes
            else -> style.dotIconRes
        }
        rowRv.setViewVisibility(slotIds.iconId, View.VISIBLE)
        rowRv.setImageViewResource(slotIds.iconId, leftIconRes)
        val leftIconTint = if (style.hasCustomColors) {
            when {
                item.isChecked -> style.accentPrimary
                hasAutoRestore -> style.accentPrimary
                else -> style.accentTertiary
            }
        } else {
            null
        }
        applyIconTint(rowRv, slotIds.iconId, leftIconTint)

        rowRv.setTextColor(
            slotIds.labelId,
            if (item.isChecked) style.textMuted else style.textPrimary
        )
        rowRv.setTextViewText(slotIds.labelId, buildStyledLabel(item.label, item.isChecked))

        // 右側固定微符號區：提醒鈴鐺（不被長名稱截斷）
        if (hasItemReminder) {
            rowRv.setViewVisibility(slotIds.reminderIconId, View.VISIBLE)
            rowRv.setImageViewResource(
                slotIds.reminderIconId,
                if (item.isChecked) style.reminderBellMutedIconRes else style.reminderBellIconRes
            )
            applyIconTint(
                rowRv,
                slotIds.reminderIconId,
                if (style.hasCustomColors && !item.isChecked) style.accentTertiary else null
            )
        } else {
            rowRv.setViewVisibility(slotIds.reminderIconId, View.GONE)
        }

        // 右側固定微符號區：標籤極簡圖示（全域實心／清單空心，對齊 [INV-06]）
        val parsedTags = TagCatalog.parseItemTags(item.tags)
        if (parsedTags.isNotEmpty()) {
            val hasGlobalTag = parsedTags.any { !TagCatalog.isChecklistTagToken(it) }
            rowRv.setViewVisibility(slotIds.tagIconId, View.VISIBLE)
            rowRv.setImageViewResource(
                slotIds.tagIconId,
                if (hasGlobalTag) style.tagSolidIconRes else style.tagOutlineIconRes
            )
        } else {
            rowRv.setViewVisibility(slotIds.tagIconId, View.GONE)
        }

        // 單欄模式專屬：右側極簡自訂項目狀態短標（多欄版型無此欄位，防止擠壓）
        slotIds.statusTextId?.let { statusId ->
            val statusLabel = WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = item.isChecked,
                displayConfig = displayConfig,
                defaultUncheckedLabel = context.getString(R.string.status_unchecked),
                defaultCheckedLabel = context.getString(R.string.status_checked),
            )
            rowRv.setViewVisibility(statusId, View.VISIBLE)
            rowRv.setTextViewText(statusId, statusLabel)
            rowRv.setTextColor(
                statusId,
                if (item.isChecked) style.textMuted else style.accentTertiary
            )
        }

        val fillInIntent = Intent().apply {
            putExtra(TotalCheckWidgetReceiver.EXTRA_COMMAND, TotalCheckWidgetReceiver.CMD_TOGGLE_ITEM)
            putExtra(TotalCheckWidgetReceiver.EXTRA_ITEM_ID, item.id)
        }
        rowRv.setOnClickFillInIntent(slotIds.containerId, fillInIntent)
    }

    private fun buildStyledLabel(
        label: String,
        isChecked: Boolean,
    ): CharSequence {
        return if (isChecked) {
            SpannableString(label).apply {
                setSpan(StrikethroughSpan(), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            label
        }
    }

    private fun bindProgressViews(
        context: Context,
        rv: RemoteViews,
        style: WidgetThemeStyle,
        groupIds: ProgressBarGroupIds,
        ratioViewId: Int?,
        displayConfig: ChecklistDisplayConfig,
        checkedCount: Int,
        totalCount: Int,
        isAllDone: Boolean,
    ) {
        val progressPct = if (totalCount > 0) {
            ((checkedCount * 100f) / totalCount.toFloat()).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val targetId = groupIds.targetId(style.variant, isAllDone)
        for (id in groupIds.allIds()) {
            rv.setViewVisibility(id, if (id == targetId) View.VISIBLE else View.GONE)
        }
        rv.setProgressBar(targetId, 100, progressPct, false)
        applyProgressTint(
            rv = rv,
            viewId = targetId,
            tintColorInt = if (style.hasCustomColors) {
                if (isAllDone) style.accentPrimary else style.accentTertiary
            } else {
                null
            }
        )
        if (ratioViewId != null) {
            val ratioText = WidgetDisplayTextFormatter.formatProgressRatioText(
                checkedCount = checkedCount,
                totalCount = totalCount,
                displayConfig = displayConfig,
                defaultProgressRatio = context.getString(R.string.widget_progress_ratio, checkedCount, totalCount),
            )
            rv.setTextViewText(ratioViewId, ratioText)
        }
    }

    private fun applyIconTint(rv: RemoteViews, viewId: Int, tintColorInt: Int?) {
        rv.setInt(viewId, "setColorFilter", tintColorInt ?: 0)
    }

    private fun applyPillBackgroundTint(rv: RemoteViews, viewId: Int, tintColorInt: Int?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorStateList(
                viewId,
                "setBackgroundTintList",
                tintColorInt?.let { ColorStateList.valueOf(it) }
            )
        }
    }

    private fun applyProgressTint(rv: RemoteViews, viewId: Int, tintColorInt: Int?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            rv.setColorStateList(
                viewId,
                "setProgressTintList",
                tintColorInt?.let { ColorStateList.valueOf(it) }
            )
        }
    }

    private fun bindResetButtons(
        context: Context,
        rv: RemoteViews,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        resetButtonId: Int,
        confirmButtonId: Int,
        checklistId: Long,
        visible: Boolean,
        isResetConfirmActive: Boolean,
    ) {
        if (!visible) {
            rv.setViewVisibility(resetButtonId, View.GONE)
            rv.setViewVisibility(confirmButtonId, View.GONE)
            return
        }
        val resetIntent = buildBroadcastPendingIntent(
            context = context,
            requestKind = REQ_KIND_RESET_STAGE,
            command = TotalCheckWidgetReceiver.CMD_RESET_STAGE,
            appWidgetId = appWidgetId,
            checklistId = checklistId,
        )
        if (isResetConfirmActive) {
            rv.setViewVisibility(resetButtonId, View.GONE)
            rv.setViewVisibility(confirmButtonId, View.VISIBLE)
            rv.setInt(confirmButtonId, "setBackgroundResource", style.errorPillBgRes)
            rv.setTextColor(confirmButtonId, style.onErrorContainer)
            rv.setOnClickPendingIntent(confirmButtonId, resetIntent)
        } else {
            rv.setViewVisibility(confirmButtonId, View.GONE)
            rv.setViewVisibility(resetButtonId, View.VISIBLE)
            rv.setInt(resetButtonId, "setBackgroundResource", style.buttonPillBgRes)
            rv.setTextColor(resetButtonId, style.textMuted)
            rv.setOnClickPendingIntent(resetButtonId, resetIntent)
        }
    }

    private fun bindSwitchButtons(
        context: Context,
        rv: RemoteViews,
        appWidgetId: Int,
        style: WidgetThemeStyle,
        checklistId: Long,
        enabled: Boolean,
        prevButtonId: Int = R.id.widget_btn_prev,
        nextButtonId: Int = R.id.widget_btn_next,
    ) {
        val textColor = if (enabled) style.textPrimary else style.textMuted
        rv.setInt(prevButtonId, "setBackgroundResource", style.buttonPillBgRes)
        rv.setInt(nextButtonId, "setBackgroundResource", style.buttonPillBgRes)
        rv.setTextColor(prevButtonId, textColor)
        rv.setTextColor(nextButtonId, textColor)

        rv.setOnClickPendingIntent(
            prevButtonId,
            buildBroadcastPendingIntent(
                context = context,
                requestKind = REQ_KIND_PREV_CHECKLIST,
                command = TotalCheckWidgetReceiver.CMD_SWITCH_CHECKLIST,
                appWidgetId = appWidgetId,
                checklistId = checklistId,
                direction = -1
            )
        )
        rv.setOnClickPendingIntent(
            nextButtonId,
            buildBroadcastPendingIntent(
                context = context,
                requestKind = REQ_KIND_NEXT_CHECKLIST,
                command = TotalCheckWidgetReceiver.CMD_SWITCH_CHECKLIST,
                appWidgetId = appWidgetId,
                checklistId = checklistId,
                direction = 1
            )
        )
    }

    private fun buildBroadcastPendingIntent(
        context: Context,
        requestKind: Int,
        command: String,
        appWidgetId: Int,
        checklistId: Long? = null,
        direction: Int? = null
    ): PendingIntent {
        val intent = Intent(context, TotalCheckWidgetReceiver::class.java).apply {
            action = TotalCheckWidgetReceiver.ACTION_WIDGET_COMMAND
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(TotalCheckWidgetReceiver.EXTRA_COMMAND, command)
            if (checklistId != null) {
                putExtra(TotalCheckWidgetReceiver.EXTRA_CHECKLIST_ID, checklistId)
            }
            if (direction != null) {
                putExtra(TotalCheckWidgetReceiver.EXTRA_DIRECTION, direction)
            }
            data = Uri.parse("totalcheck://widget/$appWidgetId/cmd/$command/${direction ?: 0}")
        }
        return PendingIntent.getBroadcast(
            context,
            encodeRequestCode(requestKind, appWidgetId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildOpenAppPendingIntent(
        context: Context,
        checklistId: Long?,
        appWidgetId: Int,
        autoFocusInput: Boolean = false,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NEW_TASK
            if (checklistId != null && checklistId > 0L) {
                putExtra(MainActivity.EXTRA_WIDGET_CHECKLIST_ID, checklistId)
            }
            if (autoFocusInput) {
                putExtra(MainActivity.EXTRA_AUTO_FOCUS_INPUT, true)
                data = Uri.parse("totalcheck://widget/$appWidgetId/add/${checklistId ?: 0L}")
            } else {
                data = Uri.parse("totalcheck://widget/$appWidgetId/checklist/${checklistId ?: 0L}")
            }
        }
        val requestKind = if (autoFocusInput) REQ_KIND_OPEN_APP_ADD else REQ_KIND_OPEN_APP
        return PendingIntent.getActivity(
            context,
            encodeRequestCode(requestKind, appWidgetId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun resolveDimensionsDp(context: Context, options: Bundle): Pair<Float, Float> {
        val isLandscape =
            context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        var widthDp = if (isLandscape) {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0).toFloat()
        } else {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).toFloat()
        }
        var heightDp = if (isLandscape) {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0).toFloat()
        } else {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).toFloat()
        }

        if ((widthDp <= 0f || heightDp <= 0f) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            val sizes: ArrayList<SizeF>? =
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            if (!sizes.isNullOrEmpty()) {
                val chosen = if (isLandscape) {
                    sizes.maxByOrNull { it.width }
                } else {
                    sizes.minByOrNull { it.width }
                }
                if (chosen != null && chosen.width > 0f && chosen.height > 0f) {
                    widthDp = chosen.width
                    heightDp = chosen.height
                }
            }
        }

        if (widthDp <= 0f) widthDp = 250f
        if (heightDp <= 0f) heightDp = 180f
        return widthDp to heightDp
    }

    private fun resolveSizeTier(widthDp: Float, heightDp: Float): WidgetSizeTier {
        return when {
            widthDp < 240f -> WidgetSizeTier.COMPACT
            widthDp >= 320f && heightDp >= 220f -> WidgetSizeTier.EXPANDED
            else -> WidgetSizeTier.STANDARD
        }
    }
}
