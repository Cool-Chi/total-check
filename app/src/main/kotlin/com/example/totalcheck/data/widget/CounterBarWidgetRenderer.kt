package com.example.totalcheck.data.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig

/**
 * Dedicated native RemoteViews renderer for the Counter Bar home-screen widget (UI-49).
 */
internal object CounterBarWidgetRenderer {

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

    fun renderSingleCounterWidget(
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
            val emptyRv = WidgetRenderShared.buildEmptyRemoteViews(context, appWidgetId, style)
            manager.updateAppWidget(appWidgetId, emptyRv)
            return
        }

        val options = manager.getAppWidgetOptions(appWidgetId)
        val (widthDp, _) = WidgetRenderShared.resolveDimensionsDp(context, options)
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

            WidgetRenderShared.bindResetButtons(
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

            WidgetRenderShared.bindSwitchButtons(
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
        val openAppIntent = WidgetRenderShared.buildOpenAppPendingIntent(context, checklist.id, appWidgetId)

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
            if (isAllDone) style.accentPrimary else style.accentTertiary,
        )

        WidgetRenderShared.bindProgressViews(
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
}
