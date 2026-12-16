package com.example.totalcheck.data.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig

/**
 * Dedicated native RemoteViews renderer for the Grid home-screen widget (UI-48).
 */
internal object GridWidgetRenderer {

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

    fun renderSingleGridWidget(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetUiSnapshot,
        isContentFlip: Boolean,
        isFilterFlip: Boolean,
    ) {
        val style = resolveWidgetStyle(context, snapshot.themeConfig)
        val options = manager.getAppWidgetOptions(appWidgetId)
        val (widthDp, heightDp) = WidgetRenderShared.resolveDimensionsDp(context, options)
        val tier = WidgetRenderShared.resolveSizeTier(widthDp, heightDp)

        val widgetState = snapshot.stateForWidget(appWidgetId)
        val activeChecklist = snapshot.resolveActiveChecklist(appWidgetId)
        if (activeChecklist == null) {
            val emptyRv = WidgetRenderShared.buildEmptyRemoteViews(context, appWidgetId, style)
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
        val columnCount = WidgetRenderShared.resolveColumnCount(tier)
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

    fun buildRowRemoteViews(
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

    fun buildBlankSpaceRowRemoteViews(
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
        val openAppAddIntent = WidgetRenderShared.buildOpenAppPendingIntent(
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
        val openAppIntent = WidgetRenderShared.buildOpenAppPendingIntent(context, checklist.id, appWidgetId)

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

        val filterLabel = WidgetDisplayTextFormatter.formatHeaderFilterLabel(
            isAllDone = isAllDone,
            showUncheckedOnly = showUncheckedOnly,
            uncheckedCount = uncheckedCount,
            displayConfig = displayConfig,
            defaultAllSetShort = context.getString(R.string.widget_all_set_short),
            defaultLeftCount = context.getString(R.string.widget_left_count, uncheckedCount),
        )
        val filterIntent = WidgetRenderShared.buildBroadcastPendingIntent(
            context = context,
            requestKind = PendingIntentRequestCodes.WIDGET_TOGGLE_FILTER,
            command = TotalCheckWidgetReceiver.CMD_TOGGLE_FILTER,
            appWidgetId = appWidgetId,
        )
        rv.setTextViewText(R.id.widget_btn_filter_normal, filterLabel)
        rv.setInt(
            R.id.widget_btn_filter_normal,
            "setBackgroundResource",
            if (isAllDone) style.primaryPillBgRes else style.buttonPillBgRes,
        )
        WidgetRenderShared.applyPillBackgroundTint(
            rv = rv,
            viewId = R.id.widget_btn_filter_normal,
            tintColorInt = if (style.hasCustomColors && isAllDone) style.primaryContainer else null,
        )
        rv.setTextColor(
            R.id.widget_btn_filter_normal,
            if (isAllDone) style.onPrimaryContainer else style.textPrimary,
        )
        rv.setOnClickPendingIntent(R.id.widget_btn_filter_normal, filterIntent)

        rv.setTextViewText(R.id.widget_btn_filter_active, filterLabel)
        rv.setInt(R.id.widget_btn_filter_active, "setBackgroundResource", style.tertiaryPillBgRes)
        WidgetRenderShared.applyPillBackgroundTint(
            rv = rv,
            viewId = R.id.widget_btn_filter_active,
            tintColorInt = if (style.hasCustomColors) style.accentTertiary else null,
        )
        rv.setTextColor(R.id.widget_btn_filter_active, style.onTertiary)
        rv.setOnClickPendingIntent(R.id.widget_btn_filter_active, filterIntent)

        if (isFilterFlip) {
            rv.setDisplayedChild(R.id.widget_filter_pill_flipper, if (showUncheckedOnly) 1 else 0)
        }

        WidgetRenderShared.bindResetButtons(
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

        WidgetRenderShared.bindSwitchButtons(
            context = context,
            rv = rv,
            appWidgetId = appWidgetId,
            style = style,
            checklistId = checklist.id,
            enabled = hasMultipleChecklists,
        )

        if (showExpandedBar) {
            rv.setViewVisibility(R.id.widget_expanded_bar, View.VISIBLE)
            rv.setInt(R.id.widget_progress_pill, "setBackgroundResource", style.surfacePillBgRes)
            WidgetRenderShared.bindProgressViews(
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
            WidgetRenderShared.applyPillBackgroundTint(
                rv = rv,
                viewId = R.id.widget_btn_add_short,
                tintColorInt = if (style.hasCustomColors) style.primaryContainer else null,
            )
            rv.setTextColor(R.id.widget_btn_add_short, style.onPrimaryContainer)
            rv.setOnClickPendingIntent(R.id.widget_progress_pill, openAppIntent)
            rv.setOnClickPendingIntent(
                R.id.widget_btn_add_short,
                WidgetRenderShared.buildOpenAppPendingIntent(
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
                WidgetRenderShared.applyPillBackgroundTint(
                    rv = rv,
                    viewId = slotIds.allSetBadgeId,
                    tintColorInt = if (style.hasCustomColors) style.primaryContainer else null,
                )
                rv.setTextColor(slotIds.allSetBadgeId, style.onPrimaryContainer)
                rv.setInt(slotIds.btnRecheckId, "setBackgroundResource", style.buttonPillBgRes)
                rv.setTextColor(slotIds.btnRecheckId, style.textPrimary)
                rv.setOnClickPendingIntent(
                    slotIds.btnRecheckId,
                    WidgetRenderShared.buildBroadcastPendingIntent(
                        context = context,
                        requestKind = PendingIntentRequestCodes.WIDGET_FORCE_RESET,
                        command = TotalCheckWidgetReceiver.CMD_FORCE_RESET,
                        appWidgetId = appWidgetId,
                        checklistId = checklist.id,
                    )
                )
                rv.setInt(slotIds.btnShowAllId, "setBackgroundResource", style.primaryPillBgRes)
                WidgetRenderShared.applyPillBackgroundTint(
                    rv = rv,
                    viewId = slotIds.btnShowAllId,
                    tintColorInt = if (style.hasCustomColors) style.primaryContainer else null,
                )
                rv.setTextColor(slotIds.btnShowAllId, style.onPrimaryContainer)
                rv.setOnClickPendingIntent(
                    slotIds.btnShowAllId,
                    WidgetRenderShared.buildBroadcastPendingIntent(
                        context = context,
                        requestKind = PendingIntentRequestCodes.WIDGET_SHOW_ALL,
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
                    PendingIntentRequestCodes.encode(PendingIntentRequestCodes.WIDGET_LIST_TEMPLATE, appWidgetId),
                    templateIntent,
                    templateFlags,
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
        WidgetRenderShared.applyIconTint(rowRv, slotIds.iconId, leftIconTint)

        rowRv.setTextColor(
            slotIds.labelId,
            if (item.isChecked) style.textMuted else style.textPrimary,
        )
        rowRv.setTextViewText(slotIds.labelId, buildStyledLabel(item.label, item.isChecked))

        if (hasItemReminder) {
            rowRv.setViewVisibility(slotIds.reminderIconId, View.VISIBLE)
            rowRv.setImageViewResource(
                slotIds.reminderIconId,
                if (item.isChecked) style.reminderBellMutedIconRes else style.reminderBellIconRes,
            )
            WidgetRenderShared.applyIconTint(
                rowRv,
                slotIds.reminderIconId,
                if (style.hasCustomColors && !item.isChecked) style.accentTertiary else null,
            )
        } else {
            rowRv.setViewVisibility(slotIds.reminderIconId, View.GONE)
        }

        val parsedTags = TagCatalog.parseItemTags(item.tags)
        if (parsedTags.isNotEmpty()) {
            val hasGlobalTag = parsedTags.any { !TagCatalog.isChecklistTagToken(it) }
            rowRv.setViewVisibility(slotIds.tagIconId, View.VISIBLE)
            rowRv.setImageViewResource(
                slotIds.tagIconId,
                if (hasGlobalTag) style.tagSolidIconRes else style.tagOutlineIconRes,
            )
        } else {
            rowRv.setViewVisibility(slotIds.tagIconId, View.GONE)
        }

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
                if (item.isChecked) style.textMuted else style.accentTertiary,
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
}
