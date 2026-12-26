package com.example.totalcheck.data.liveupdate

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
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
            val localizedContext = AppLanguageManager.wrapContext(appContext)
            val formattedEndTime = LiveSessionSurfaceHelper.formatEndTime(localizedContext, snapshot.endAtMillis)
            val body = LiveSessionSurfaceHelper.formatBodyText(localizedContext, snapshot, formattedEndTime)
            val untilShort = LiveSessionSurfaceHelper.formatUntilShort(localizedContext, formattedEndTime)
            val badgeText = LiveSessionSurfaceHelper.formatPrimaryBadgeText(localizedContext, snapshot)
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
            val checklistNextPendingIntent = LiveSessionSurfaceHelper.buildChecklistNextItemDonePendingIntent(
                context = appContext,
                snapshot = snapshot,
            )
            val standardChecklistActionLabel = if (checklistNextPendingIntent != null) {
                LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel(localizedContext, snapshot)
            } else {
                null
            }
            val emojiBitmap = EmojiIconRenderer.renderToBitmap(snapshot.iconEmoji)

            val progressStyle = buildProgressStyle(snapshot)
            val builder = NotificationCompat.Builder(appContext, LIVE_SESSION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(snapshot.title)
                .setContentText(body)
                .setSubText(untilShort)
                .setColor(snapshot.accentArgb)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(snapshot.endAtMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(badgeText)
                .setStyle(progressStyle)
                .setContentIntent(openIntent)
                .setDeleteIntent(dismissIntent)

            if (emojiBitmap != null) {
                builder.setLargeIcon(emojiBitmap)
            }
            if (itemActionPendingIntent != null && itemActionLabel != null) {
                builder.addAction(0, itemActionLabel, itemActionPendingIntent)
            } else if (checklistNextPendingIntent != null && standardChecklistActionLabel != null) {
                builder.addAction(0, standardChecklistActionLabel, checklistNextPendingIntent)
            }

            val notification = builder.build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(snapshot.notificationId, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }.getOrDefault(false)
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
