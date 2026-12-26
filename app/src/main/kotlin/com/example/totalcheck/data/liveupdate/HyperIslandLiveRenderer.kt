package com.example.totalcheck.data.liveupdate

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import io.github.d4viddf.hyperisland_kit.HyperAction
import io.github.d4viddf.hyperisland_kit.HyperIslandNotification
import io.github.d4viddf.hyperisland_kit.HyperPicture

/**
 * 第一優先層（小米 / HyperOS）：複用 Phase 0 驗證通過之 hyperisland_kit 焦點通知與進度環簽章，
 * 支援單項目 Emoji 圖示 Bitmap、狀態文字（無 0/1 分數）與 addHiddenAction + setBaseInfo(actionKeys) 動作按鈕，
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

            val accentHex = snapshot.accentHex
            val progressPercent = snapshot.progressPercent
            val emojiBitmap = EmojiIconRenderer.renderToBitmap(snapshot.iconEmoji)
            val appPicture = if (emojiBitmap != null) {
                HyperPicture(HYPER_ISLAND_PIC_KEY, emojiBitmap)
            } else {
                HyperPicture(
                    HYPER_ISLAND_PIC_KEY,
                    appContext,
                    R.drawable.ic_notification_bell,
                )
            }

            val hyperIslandBuilder = HyperIslandNotification.Builder(
                appContext,
                LIVE_SESSION_CHANNEL_ID,
                snapshot.title,
            )
            val hyperAction = if (itemActionPendingIntent != null && itemActionLabel != null) {
                HyperAction(
                    key = HYPER_ISLAND_ITEM_ACTION_KEY,
                    title = itemActionLabel,
                    pendingIntent = itemActionPendingIntent,
                    actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                ).also { action ->
                    hyperIslandBuilder.addHiddenAction(action)
                }
            } else {
                null
            }

            if (hyperAction != null) {
                hyperIslandBuilder.setBaseInfo(
                    title = snapshot.title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    actionKeys = listOf(hyperAction.key),
                )
            } else {
                hyperIslandBuilder.setBaseInfo(
                    title = snapshot.title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )
            }

            hyperIslandBuilder
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = badgeText,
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
            val progressMax = if (snapshot.isItemSession) 100 else snapshot.safeTotalCount.coerceAtLeast(1)
            val progressCurrent = if (snapshot.isItemSession) {
                progressPercent
            } else {
                snapshot.safeCheckedCount.coerceIn(0, progressMax)
            }

            val notifBuilder = NotificationCompat.Builder(appContext, LIVE_SESSION_CHANNEL_ID)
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
                    NotificationCompat.Extender { builder ->
                        builder.extras.putString("miui.focus.param", jsonParam)
                        builder.extras.putAll(resourceBundle)
                        builder
                    },
                )
            if (emojiBitmap != null) {
                notifBuilder.setLargeIcon(emojiBitmap)
            }
            if (itemActionPendingIntent != null && itemActionLabel != null) {
                notifBuilder.addAction(0, itemActionLabel, itemActionPendingIntent)
            }

            val notification = notifBuilder.build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(snapshot.notificationId, notification)
                true
            } catch (_: SecurityException) {
                false
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val HYPER_ISLAND_PIC_KEY = "pic.totalcheck.live_session"
        private const val HYPER_ISLAND_ITEM_ACTION_KEY = "act.totalcheck.live_item_toggle"
        private const val ACTION_INTENT_TYPE_BROADCAST = 2
    }
}
