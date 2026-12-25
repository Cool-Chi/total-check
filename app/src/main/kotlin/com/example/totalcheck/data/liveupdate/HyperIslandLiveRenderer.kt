package com.example.totalcheck.data.liveupdate

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import io.github.d4viddf.hyperisland_kit.HyperIslandNotification
import io.github.d4viddf.hyperisland_kit.HyperPicture

/**
 * 第一優先層（小米 / HyperOS）：複用 Phase 0 驗證通過之 hyperisland_kit 焦點通知與進度環簽章，
 * 全程包覆 runCatching，任何建構或系統異常回傳 false 交由路由器自動降級。
 */
class HyperIslandLiveRenderer : LiveSurfaceRenderer {

    override val backend: LiveSurfaceBackend = LiveSurfaceBackend.HYPER_ISLAND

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

            val accentHex = snapshot.accentHex
            val progressPercent = snapshot.progressPercent
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
            val hyperIslandBuilder = HyperIslandNotification.Builder(
                appContext,
                LIVE_SESSION_CHANNEL_ID,
                snapshot.title,
            )
                .setBaseInfo(
                    title = snapshot.title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = snapshot.progressRatioText,
                    progress = progressPercent,
                    color = accentHex,
                )
                .setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = progressPercent,
                    color = accentHex,
                    isCCW = false,
                )
                .addPicture(appPicture)

            val resourceBundle = hyperIslandBuilder.buildResourceBundle()
            val jsonParam = hyperIslandBuilder.buildJsonParam()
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
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder
                    }
                )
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

    companion object {
        private const val HYPER_ISLAND_PIC_KEY = "pic.totalcheck.live_session"
    }
}
