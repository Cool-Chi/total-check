package com.example.totalcheck.data.liveupdate

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper

/**
 * 第三優先層（API 26 至 35 預設與全版本兜底層）：標準 NotificationCompat 進行中進度條通知，
 * 搭配結束時間、原生倒數計時器與單項目操作按鈕確保全版本穩定呈現。
 */
class LegacyOngoingLiveRenderer : LiveSurfaceRenderer {

    override val backend: LiveSurfaceBackend = LiveSurfaceBackend.LEGACY_ONGOING

    override fun render(context: Context, snapshot: LiveSessionRenderSnapshot): Boolean {
        val appContext = context.applicationContext
        if (!NotificationHelper.hasNotificationPermission(appContext)) return false

        return runCatching {
            LiveUpdateNotificationChannels.ensureLiveSessionChannel(appContext)
            val notification = buildNotification(
                context = context,
                snapshot = snapshot,
            )

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(snapshot.notificationId, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }.getOrDefault(false)
    }

    internal fun buildNotification(
        context: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): Notification {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val formattedEndTime = if (snapshot.isAlwaysOn) {
            ""
        } else {
            LiveSessionSurfaceHelper.formatEndTime(localizedContext, snapshot.endAtMillis)
        }
        val timeSubText = LiveSessionSurfaceHelper.formatTimeIndicatorShort(
            localizedContext = localizedContext,
            snapshot = snapshot,
            formattedEndTime = formattedEndTime,
        )
        val effectiveAccentArgb = HyperIslandLiveRenderer.resolveEffectiveAccentArgb(
            accentArgb = snapshot.accentArgb,
            isExpiringSoon = snapshot.isExpiringSoon,
            isPendingCloseUndo = snapshot.isPendingCloseUndo,
            isAlwaysOn = snapshot.isAlwaysOn,
        )
        val displayTitle = if (snapshot.isItemSession) {
            snapshot.title
        } else {
            snapshot.resolvedPreviewItemTitle ?: snapshot.title
        }
        val displayContent = if (snapshot.isItemSession) {
            LiveSessionSurfaceHelper.formatBodyText(localizedContext, snapshot, formattedEndTime)
        } else {
            LiveSessionSurfaceHelper.formatChecklistProgressContent(
                localizedContext = localizedContext,
                snapshot = snapshot,
                formattedEndTime = formattedEndTime,
            )
        }
        val openIntent = LiveSessionSurfaceHelper.buildOpenChecklistPendingIntent(
            context = appContext,
            checklistId = snapshot.checklistId,
            itemId = snapshot.itemId,
        )
        val dismissIntent = LiveSessionSurfaceHelper.buildDismissPendingIntent(
            context = appContext,
            checklistId = snapshot.checklistId,
            endAtMillis = snapshot.endAtMillis,
            itemId = snapshot.itemId,
        )
        val itemActionPendingIntent = LiveSessionSurfaceHelper.buildItemActionPendingIntent(
            context = appContext,
            snapshot = snapshot,
        )
        val itemActionLabel = if (itemActionPendingIntent != null) {
            LiveSessionSurfaceHelper.formatItemActionLabel(localizedContext, snapshot)
        } else {
            null
        }
        val checklistMarkPendingIntent = LiveSessionSurfaceHelper.buildChecklistNextItemDonePendingIntent(
            context = appContext,
            snapshot = snapshot,
        )
        val checklistMarkActionLabel = if (checklistMarkPendingIntent != null) {
            LiveSessionSurfaceHelper.formatChecklistNextActionLabel(localizedContext)
        } else {
            null
        }
        val nextPreviewPendingIntent = if (!snapshot.isItemSession && snapshot.safeUncheckedCount >= 2) {
            LiveSessionSurfaceHelper.buildChecklistPreviewNextPendingIntent(appContext, snapshot.checklistId)
        } else {
            null
        }
        val extend30mPendingIntent = if (snapshot.isAlwaysOn) {
            null
        } else {
            LiveSessionSurfaceHelper.buildExtend30mPendingIntent(
                context = appContext,
                checklistId = snapshot.checklistId,
                itemId = snapshot.itemId,
            )
        }
        val extend30mLabel = LiveSessionSurfaceHelper.formatExtend30mActionLabel(localizedContext)
        val nextItemLabel = LiveSessionSurfaceHelper.formatNextItemActionLabel(localizedContext)
        val isSystemNightMode = LiveSessionSurfaceHelper.isSystemNightMode(context)
        val largeIconBitmap = LiveIconBitmapRenderer.renderToBitmap(
            context = appContext,
            spec = LiveIconSpec.decode(snapshot.iconEmoji),
            isDarkSurface = isSystemNightMode,
        )

        val progressMax = if (snapshot.isItemSession) 100 else snapshot.safeTotalCount.coerceAtLeast(1)
        val progressCurrent = if (snapshot.isItemSession) {
            snapshot.progressPercent
        } else {
            snapshot.safeCheckedCount.coerceIn(0, progressMax)
        }

        val builder = NotificationCompat.Builder(appContext, LIVE_SESSION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(displayTitle)
            .setContentText(displayContent)
            .setSubText(if (snapshot.isItemSession) timeSubText else snapshot.title)
            .setColor(effectiveAccentArgb)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(progressMax, progressCurrent, false)
            .setContentIntent(openIntent)
            .setDeleteIntent(dismissIntent)

        if (snapshot.isAlwaysOn) {
            builder
                .setShowWhen(false)
                .setUsesChronometer(false)
        } else {
            builder
                .setShowWhen(true)
                .setWhen(snapshot.endAtMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }
        if (snapshot.isSilentUpdate) {
            builder.setSilent(true)
        }
        if (largeIconBitmap != null) {
            builder.setLargeIcon(largeIconBitmap)
        }
        if (snapshot.isItemSession) {
            if (itemActionPendingIntent != null && itemActionLabel != null) {
                builder.addAction(0, itemActionLabel, itemActionPendingIntent)
            }
            if (!snapshot.isAlwaysOn && snapshot.isExpiringSoon && !snapshot.isPendingCloseUndo && extend30mPendingIntent != null) {
                builder.addAction(0, extend30mLabel, extend30mPendingIntent)
            }
        } else {
            if (checklistMarkPendingIntent != null && checklistMarkActionLabel != null) {
                builder.addAction(0, checklistMarkActionLabel, checklistMarkPendingIntent)
            }
            if (!snapshot.isAlwaysOn && snapshot.isExpiringSoon && !snapshot.isPendingCloseUndo && extend30mPendingIntent != null) {
                builder.addAction(0, extend30mLabel, extend30mPendingIntent)
            }
            if (nextPreviewPendingIntent != null) {
                builder.addAction(0, nextItemLabel, nextPreviewPendingIntent)
            }
        }

        return builder.build()
    }
}
