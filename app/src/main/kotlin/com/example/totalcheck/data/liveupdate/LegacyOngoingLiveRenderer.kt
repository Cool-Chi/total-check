package com.example.totalcheck.data.liveupdate

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper

/**
 * 第三優先層（API 26 至 35 預設與全版本兜底層）：標準 NotificationCompat 進行中進度條通知，
 * 搭配結束時間與原生倒數計時器確保全版本穩定呈現。
 */
class LegacyOngoingLiveRenderer : LiveSurfaceRenderer {

    override val backend: LiveSurfaceBackend = LiveSurfaceBackend.LEGACY_ONGOING

    override fun render(context: Context, snapshot: LiveSessionRenderSnapshot): Boolean {
        val appContext = context.applicationContext
        if (!NotificationHelper.hasNotificationPermission(appContext)) return false

        return runCatching {
            LiveUpdateNotificationChannels.ensureLiveSessionChannel(appContext)
            val localizedContext = AppLanguageManager.wrapContext(appContext)
            val formattedEndTime = LiveSessionSurfaceHelper.formatEndTime(localizedContext, snapshot.endAtMillis)
            val body = LiveSessionSurfaceHelper.formatBodyText(localizedContext, snapshot, formattedEndTime)
            val untilShort = LiveSessionSurfaceHelper.formatUntilShort(localizedContext, formattedEndTime)
            val openIntent = LiveSessionSurfaceHelper.buildOpenChecklistPendingIntent(appContext, snapshot.checklistId)
            val dismissIntent = LiveSessionSurfaceHelper.buildDismissPendingIntent(
                context = appContext,
                checklistId = snapshot.checklistId,
                endAtMillis = snapshot.endAtMillis,
            )

            val progressMax = snapshot.safeTotalCount.coerceAtLeast(1)
            val progressCurrent = snapshot.safeCheckedCount.coerceIn(0, progressMax)

            val notification = NotificationCompat.Builder(appContext, LIVE_SESSION_CHANNEL_ID)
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
                .setProgress(progressMax, progressCurrent, false)
                .setContentIntent(openIntent)
                .setDeleteIntent(dismissIntent)
                .build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(liveSessionNotificationId(snapshot.checklistId), notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }.getOrDefault(false)
    }
}
