package com.example.totalcheck.data.widget

import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.widget.RemoteViews
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig

/**
 * Binds 1/2/3-column grid widget rows, item tiles, status micro-indicators,
 * and trailing blank-space rows for [GridWidgetRenderer].
 */
internal object GridWidgetTileBinder {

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
