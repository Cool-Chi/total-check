package com.example.totalcheck.data.liveupdate

import android.app.Notification
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper

/**
 * 第二優先層（Android 16 / API 36+）：使用官方 NotificationCompat.ProgressStyle 與
 * setRequestPromotedOngoing(true) + shortCriticalText 輸出系統原生即時動態通知。
 */
class Android16LiveUpdateRenderer : LiveSurfaceRenderer {

    override val backend: LiveSurfaceBackend = LiveSurfaceBackend.ANDROID_16_NATIVE

    override fun render(context: Context, snapshot: LiveSessionRenderSnapshot): Boolean {
        if (Build.VERSION.SDK_INT < API_LEVEL_ANDROID_16) return false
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
        val badgeText = LiveSessionSurfaceHelper.formatPrimaryBadgeText(localizedContext, snapshot)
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

        val progressStyle = buildProgressStyle(snapshot)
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
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(badgeText)
            .setStyle(progressStyle)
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

    private fun buildProgressStyle(snapshot: LiveSessionRenderSnapshot): NotificationCompat.ProgressStyle {
        if (snapshot.isItemSession) {
            val singleSegment = listOf(NotificationCompat.ProgressStyle.Segment(SEGMENT_UNITS))
            val progressValue = if (snapshot.isPendingCloseUndo) SEGMENT_UNITS else 0
            return NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgressSegments(singleSegment)
                .setProgress(progressValue)
        }

        val total = snapshot.safeTotalCount
        val checked = snapshot.safeCheckedCount
        val segments: List<NotificationCompat.ProgressStyle.Segment>
        val progressValue: Int

        when {
            total <= 0 -> {
                segments = listOf(NotificationCompat.ProgressStyle.Segment(SEGMENT_UNITS))
                progressValue = 0
            }

            total <= MAX_DISCRETE_SEGMENTS -> {
                segments = List(total) { NotificationCompat.ProgressStyle.Segment(SEGMENT_UNITS) }
                progressValue = checked * SEGMENT_UNITS
            }

            else -> {
                segments = listOf(NotificationCompat.ProgressStyle.Segment(total * CONTINUOUS_UNITS_PER_ITEM))
                progressValue = checked * CONTINUOUS_UNITS_PER_ITEM
            }
        }

        return NotificationCompat.ProgressStyle()
            .setStyledByProgress(true)
            .setProgressSegments(segments)
            .setProgress(progressValue)
    }

    companion object {
        private const val SEGMENT_UNITS = 100
        private const val CONTINUOUS_UNITS_PER_ITEM = 10
        private const val MAX_DISCRETE_SEGMENTS = 12
    }
}
