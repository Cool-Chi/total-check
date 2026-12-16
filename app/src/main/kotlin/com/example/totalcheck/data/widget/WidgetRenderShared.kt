package com.example.totalcheck.data.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig

internal data class TileSlotIds(
    val containerId: Int,
    val iconId: Int,
    val labelId: Int,
    val reminderIconId: Int,
    val tagIconId: Int,
    val statusTextId: Int? = null,
)

internal enum class WidgetSizeTier {
    COMPACT,
    STANDARD,
    EXPANDED,
}

internal data class ProgressBarGroupIds(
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

internal data class CounterFlipSlotViewIds(
    val openAppId: Int,
    val titleId: Int,
    val reminderBadgeId: Int,
    val countId: Int,
    val progressGroupIds: ProgressBarGroupIds,
)

internal data class FlipSlotViewIds(
    val listViewId: Int,
    val emptyStateId: Int,
    val emptyStatePillId: Int,
    val allSetStateId: Int,
    val allSetBadgeId: Int,
    val btnRecheckId: Int,
    val btnShowAllId: Int,
)

internal object WidgetRenderShared {

    fun resolveColumnCount(tier: WidgetSizeTier): Int = when (tier) {
        WidgetSizeTier.COMPACT -> 1
        WidgetSizeTier.STANDARD -> 2
        WidgetSizeTier.EXPANDED -> 3
    }

    fun resolveDimensionsDp(context: Context, options: Bundle): Pair<Float, Float> {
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

    fun resolveSizeTier(widthDp: Float, heightDp: Float): WidgetSizeTier {
        return when {
            widthDp < 240f -> WidgetSizeTier.COMPACT
            widthDp >= 320f && heightDp >= 220f -> WidgetSizeTier.EXPANDED
            else -> WidgetSizeTier.STANDARD
        }
    }

    fun buildEmptyRemoteViews(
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

    fun bindProgressViews(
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
        DirectWidgetRenderer.applyColorStateListCompat(
            rv = rv,
            viewId = targetId,
            methodName = "setProgressTintList",
            tintColorInt = if (style.hasCustomColors) {
                if (isAllDone) style.accentPrimary else style.accentTertiary
            } else {
                null
            },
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

    fun applyIconTint(rv: RemoteViews, viewId: Int, tintColorInt: Int?) {
        rv.setInt(viewId, "setColorFilter", tintColorInt ?: 0)
    }

    fun applyPillBackgroundTint(rv: RemoteViews, viewId: Int, tintColorInt: Int?) {
        DirectWidgetRenderer.applyColorStateListCompat(
            rv = rv,
            viewId = viewId,
            methodName = "setBackgroundTintList",
            tintColorInt = tintColorInt,
        )
    }

    fun bindResetButtons(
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
            requestKind = PendingIntentRequestCodes.WIDGET_RESET_STAGE,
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

    fun bindSwitchButtons(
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
                requestKind = PendingIntentRequestCodes.WIDGET_PREV_CHECKLIST,
                command = TotalCheckWidgetReceiver.CMD_SWITCH_CHECKLIST,
                appWidgetId = appWidgetId,
                checklistId = checklistId,
                direction = -1,
            )
        )
        rv.setOnClickPendingIntent(
            nextButtonId,
            buildBroadcastPendingIntent(
                context = context,
                requestKind = PendingIntentRequestCodes.WIDGET_NEXT_CHECKLIST,
                command = TotalCheckWidgetReceiver.CMD_SWITCH_CHECKLIST,
                appWidgetId = appWidgetId,
                checklistId = checklistId,
                direction = 1,
            )
        )
    }

    fun buildBroadcastPendingIntent(
        context: Context,
        requestKind: Int,
        command: String,
        appWidgetId: Int,
        checklistId: Long? = null,
        direction: Int? = null,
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
            PendingIntentRequestCodes.encode(requestKind, appWidgetId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildOpenAppPendingIntent(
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
        val requestKind = if (autoFocusInput) {
            PendingIntentRequestCodes.WIDGET_OPEN_APP_ADD
        } else {
            PendingIntentRequestCodes.WIDGET_OPEN_APP
        }
        return PendingIntent.getActivity(
            context,
            PendingIntentRequestCodes.encode(requestKind, appWidgetId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
