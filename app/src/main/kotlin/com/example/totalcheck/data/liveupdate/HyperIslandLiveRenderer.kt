package com.example.totalcheck.data.liveupdate

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.theme.ThemeColorMath
import io.github.d4viddf.hyperisland_kit.HyperAction
import io.github.d4viddf.hyperisland_kit.HyperIslandNotification
import io.github.d4viddf.hyperisland_kit.HyperPicture

internal data class HyperIslandActionColors(
    val bgColor: String,
    val bgColorDark: String,
    val titleColor: String,
    val titleColorDark: String,
)

internal data class HyperIslandCircleActionStyle(
    val actionBgColorHex: String,
    val iconStrokeArgb: Int,
)

/**
 * 第一優先層（小米 / HyperOS）：複用驗證通過之 hyperisland_kit 焦點通知與進度環簽章，
 * 單項目模式採純圖示瘦身膠囊（未備小島純圖示、反悔態 100% 進度環）搭配頂層右側圓形圖示鈕 (addAction)；
 * 清單級模式於展開態掛載 addHiddenAction + setHintInfo 逐項清點提示條；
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
            val bigIslandTitle = if (snapshot.isItemSession) {
                ""
            } else {
                LiveSessionSurfaceHelper.formatPrimaryBadgeText(localizedContext, snapshot)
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
            val checklistNextPendingIntent = LiveSessionSurfaceHelper.buildChecklistNextItemDonePendingIntent(
                context = appContext,
                snapshot = snapshot,
            )
            val checklistNextHintText = if (checklistNextPendingIntent != null) {
                LiveSessionSurfaceHelper.formatChecklistNextItemHintText(localizedContext, snapshot)
            } else {
                null
            }
            val checklistNextActionLabel = if (checklistNextPendingIntent != null) {
                LiveSessionSurfaceHelper.formatChecklistNextActionLabel(localizedContext)
            } else {
                null
            }
            val standardChecklistActionLabel = if (checklistNextPendingIntent != null) {
                LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel(localizedContext, snapshot)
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

            if (!snapshot.isItemSession &&
                checklistNextPendingIntent != null &&
                checklistNextHintText != null &&
                checklistNextActionLabel != null
            ) {
                val nextActionColors = resolveItemActionColors(
                    accentArgb = snapshot.accentArgb,
                    isPendingCloseUndo = false,
                )
                val nextAction = HyperAction(
                    key = HYPER_ISLAND_CHECKLIST_NEXT_ACTION_KEY,
                    title = checklistNextActionLabel,
                    pendingIntent = checklistNextPendingIntent,
                    actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                    bgColor = nextActionColors.bgColor,
                    bgColorDark = nextActionColors.bgColorDark,
                    titleColor = nextActionColors.titleColor,
                    titleColorDark = nextActionColors.titleColorDark,
                )
                hyperIslandBuilder.addHiddenAction(nextAction)
            }

            hyperIslandBuilder.setBaseInfo(
                title = snapshot.title,
                content = body,
                pictureKey = HYPER_ISLAND_PIC_KEY,
            )

            if (snapshot.isItemSession && itemActionPendingIntent != null && itemActionLabel != null) {
                val circleStyle = resolveItemCircleActionStyle(
                    accentArgb = snapshot.accentArgb,
                    isPendingCloseUndo = snapshot.isPendingCloseUndo,
                )
                val actionBitmap = if (snapshot.isPendingCloseUndo) {
                    EmojiIconRenderer.renderUndoIconBitmap(circleStyle.iconStrokeArgb)
                } else {
                    EmojiIconRenderer.renderCheckIconBitmap(circleStyle.iconStrokeArgb)
                }
                if (actionBitmap != null) {
                    val itemAction = HyperAction(
                        key = HYPER_ISLAND_ITEM_ACTION_KEY,
                        title = itemActionLabel,
                        bitmap = actionBitmap,
                        pendingIntent = itemActionPendingIntent,
                        actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                        actionBgColor = circleStyle.actionBgColorHex,
                    )
                    hyperIslandBuilder.addAction(itemAction)
                }
            } else if (!snapshot.isItemSession &&
                checklistNextPendingIntent != null &&
                checklistNextHintText != null &&
                checklistNextActionLabel != null
            ) {
                hyperIslandBuilder.setHintInfo(
                    title = checklistNextHintText,
                    actionKey = HYPER_ISLAND_CHECKLIST_NEXT_ACTION_KEY,
                )
            }

            hyperIslandBuilder.setBigIslandProgressCircle(
                pictureKey = HYPER_ISLAND_PIC_KEY,
                title = bigIslandTitle,
                progress = progressPercent,
                color = accentHex,
            )

            if (snapshot.isItemSession && !snapshot.isPendingCloseUndo) {
                hyperIslandBuilder.setSmallIsland(HYPER_ISLAND_PIC_KEY)
            } else {
                val smallIslandProgress = if (snapshot.isItemSession) 100 else progressPercent
                hyperIslandBuilder.setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = smallIslandProgress,
                    color = accentHex,
                    isCCW = false,
                )
            }
            hyperIslandBuilder.addPicture(appPicture)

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
            } else if (checklistNextPendingIntent != null && standardChecklistActionLabel != null) {
                notifBuilder.addAction(0, standardChecklistActionLabel, checklistNextPendingIntent)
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
        private const val HYPER_ISLAND_CHECKLIST_NEXT_ACTION_KEY = "act.totalcheck.live_checklist_next_done"
        private const val ACTION_INTENT_TYPE_BROADCAST = 2

        private const val CONTRAST_LIGHT_TEXT_ARGB: Int = 0xFFFFFFFF.toInt()
        private const val CONTRAST_DARK_TEXT_ARGB: Int = 0xFF111111.toInt()
        private const val CONTRAST_LIGHT_TEXT_HEX = "#FFFFFF"
        private const val CONTRAST_DARK_TEXT_HEX = "#111111"
        private const val UNDO_BG_LIGHT_HEX = "#E5E7EB"
        private const val UNDO_BG_DARK_HEX = "#374151"
        private const val UNDO_CIRCLE_BG_ARGB: Int = 0xFF374151.toInt()

        internal fun resolveContrastTextArgb(backgroundArgb: Int): Int {
            val opaqueBg = ThemeColorMath.normalizeOpaqueArgb(backgroundArgb)
            val whiteContrast = ThemeColorMath.contrastRatio(CONTRAST_LIGHT_TEXT_ARGB, opaqueBg)
            val darkContrast = ThemeColorMath.contrastRatio(CONTRAST_DARK_TEXT_ARGB, opaqueBg)
            return if (whiteContrast >= darkContrast) {
                CONTRAST_LIGHT_TEXT_ARGB
            } else {
                CONTRAST_DARK_TEXT_ARGB
            }
        }

        internal fun resolveContrastTextHex(backgroundArgb: Int): String {
            return if (resolveContrastTextArgb(backgroundArgb) == CONTRAST_LIGHT_TEXT_ARGB) {
                CONTRAST_LIGHT_TEXT_HEX
            } else {
                CONTRAST_DARK_TEXT_HEX
            }
        }

        internal fun resolveItemCircleActionStyle(
            accentArgb: Int,
            isPendingCloseUndo: Boolean,
        ): HyperIslandCircleActionStyle {
            if (isPendingCloseUndo) {
                return HyperIslandCircleActionStyle(
                    actionBgColorHex = UNDO_BG_DARK_HEX,
                    iconStrokeArgb = resolveContrastTextArgb(UNDO_CIRCLE_BG_ARGB),
                )
            }
            val normalizedAccent = ThemeColorMath.normalizeOpaqueArgb(accentArgb)
            return HyperIslandCircleActionStyle(
                actionBgColorHex = ThemeColorMath.formatHex(normalizedAccent),
                iconStrokeArgb = resolveContrastTextArgb(normalizedAccent),
            )
        }

        internal fun resolveItemActionColors(
            accentArgb: Int,
            isPendingCloseUndo: Boolean,
        ): HyperIslandActionColors {
            if (isPendingCloseUndo) {
                return HyperIslandActionColors(
                    bgColor = UNDO_BG_LIGHT_HEX,
                    bgColorDark = UNDO_BG_DARK_HEX,
                    titleColor = CONTRAST_DARK_TEXT_HEX,
                    titleColorDark = CONTRAST_LIGHT_TEXT_HEX,
                )
            }
            val normalizedAccent = ThemeColorMath.normalizeOpaqueArgb(accentArgb)
            val accentHex = ThemeColorMath.formatHex(normalizedAccent)
            val contrastTextHex = resolveContrastTextHex(normalizedAccent)
            return HyperIslandActionColors(
                bgColor = accentHex,
                bgColorDark = accentHex,
                titleColor = contrastTextHex,
                titleColorDark = contrastTextHex,
            )
        }
    }
}
