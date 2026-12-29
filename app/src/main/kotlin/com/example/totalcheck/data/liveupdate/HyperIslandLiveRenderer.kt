package com.example.totalcheck.data.liveupdate

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import io.github.d4viddf.hyperisland_kit.HyperIslandNotification
import io.github.d4viddf.hyperisland_kit.HyperPicture
import io.github.d4viddf.hyperisland_kit.models.ImageTextInfoLeft
import io.github.d4viddf.hyperisland_kit.models.ImageTextInfoRight
import io.github.d4viddf.hyperisland_kit.models.PicInfo
import io.github.d4viddf.hyperisland_kit.models.TextInfo

internal data class HyperIslandFloatConfig(
    val enableFloat: Boolean,
    val islandFirstFloat: Boolean,
    val reopen: Boolean,
)

internal data class HyperIslandCardUiState(
    val title: String,
    val subtitlePrefix: String?,
    val subtitleTimeTail: String,
    val subtitleCombined: String,
    val showPrimaryButton: Boolean,
    val primaryButtonLabel: String?,
    val showExtendButton: Boolean,
    val extendButtonLabel: String?,
    val showNavigationRow: Boolean,
    val locatorRemainingCount: Int,
    val locatorCurrentIndex: Int,
)

/**
 * 第一優先層 (小米 / HyperOS): 採經 H4 實機驗證成功之原生 RemoteViews DIY 展開態架構 (ADR-016):
 * - 單項目與清單 100% 共用同一組日/夜間焦點卡片版面 (live_island_card_light / live_island_card_dark),
 *   透過 setCustomRemoteView(light), setCustomNightRemoteView(dark), setCustomIslandExpandRemoteView(dark)
 *   搭配 buildCustomExtras() 合併寫入通知 extras, 同時於未展開小島與大島採左側純圖示搭配右側倒數或精簡狀態.
 * - 上半部統一為左側主圖示 + 中間雙行 (主標 + 對齊精簡副標, 全狀態不隨臨期變色) + 右側毛玻璃半透明膠囊
 *   (最右側固定「已備 / 復原」, 臨期 <= 30 分鐘且非反悔態時於左側按需顯示「+30 分」).
 * - 下半部僅於清單態且剩餘待辦 >= 2 項時顯示一體式低對比膠囊導覽條
 *   (左右 22dp 箭頭 + 540x40 7 格滑動視窗純定位條 Bitmap + 8dp 底部握把避讓間距),
 *   其餘狀態 (單項目態或剩餘 <= 1 項) 整排 View.GONE 收合.
 * - 所有靜默更新, 反悔態與重繪一律鎖定 setEnableFloat(false).setIslandFirstFloat(false).setReopen(false).
 */
class HyperIslandLiveRenderer : LiveSurfaceRenderer {

    override val backend: LiveSurfaceBackend = LiveSurfaceBackend.HYPER_ISLAND

    override fun render(context: Context, snapshot: LiveSessionRenderSnapshot): Boolean {
        val appContext = context.applicationContext
        if (!NotificationHelper.hasNotificationPermission(appContext)) return false

        return runCatching {
            LiveUpdateNotificationChannels.ensureLiveSessionChannel(appContext)
            val isUpdateRedraw = isNotificationCurrentlyActive(appContext, snapshot.notificationId)
            val notification = buildNotification(
                context = appContext,
                snapshot = snapshot,
                isUpdateRedraw = isUpdateRedraw,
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
        isUpdateRedraw: Boolean = false,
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
        val subtitleParts = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            localizedContext = localizedContext,
            snapshot = snapshot,
            formattedEndTime = formattedEndTime,
        )
        val effectiveAccentArgb = resolveEffectiveAccentArgb(
            accentArgb = snapshot.accentArgb,
            isExpiringSoon = snapshot.isExpiringSoon,
            isPendingCloseUndo = snapshot.isPendingCloseUndo,
            isAlwaysOn = snapshot.isAlwaysOn,
        )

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
        val primaryPendingIntent = if (snapshot.isItemSession) {
            LiveSessionSurfaceHelper.buildItemActionPendingIntent(
                context = appContext,
                snapshot = snapshot,
            )
        } else {
            LiveSessionSurfaceHelper.buildChecklistNextItemDonePendingIntent(
                context = appContext,
                snapshot = snapshot,
            )
        }
        val primaryLabel = if (primaryPendingIntent != null) {
            if (snapshot.isItemSession) {
                LiveSessionSurfaceHelper.formatItemActionLabel(localizedContext, snapshot)
            } else {
                LiveSessionSurfaceHelper.formatChecklistNextActionLabel(localizedContext)
            }
        } else {
            null
        }
        val prevPendingIntent = if (!snapshot.isItemSession && snapshot.safeUncheckedCount >= 2) {
            LiveSessionSurfaceHelper.buildChecklistPreviewPrevPendingIntent(appContext, snapshot.checklistId)
        } else {
            null
        }
        val nextPendingIntent = if (!snapshot.isItemSession && snapshot.safeUncheckedCount >= 2) {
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
        val nextLabel = LiveSessionSurfaceHelper.formatNextItemActionLabel(localizedContext)

        val cardState = resolveCardUiState(
            snapshot = snapshot,
            subtitleParts = subtitleParts,
            primaryLabel = primaryLabel,
            hasPrimaryAction = primaryPendingIntent != null,
            extendLabel = extend30mLabel,
            hasExtendAction = extend30mPendingIntent != null,
            hasPrevAction = prevPendingIntent != null,
            hasNextAction = nextPendingIntent != null,
        )

        val islandProgressPercent = resolveIslandProgressPercent(snapshot)
        val iconSpec = LiveIconSpec.decode(snapshot.iconEmoji)
        val darkIconBitmap = LiveIconBitmapRenderer.renderToBitmap(
            context = appContext,
            spec = iconSpec,
            isDarkSurface = true,
        )
        val lightIconBitmap = LiveIconBitmapRenderer.renderToBitmap(
            context = appContext,
            spec = iconSpec,
            isDarkSurface = false,
        )
        val appPicture = if (darkIconBitmap != null) {
            HyperPicture(HYPER_ISLAND_PIC_KEY, darkIconBitmap)
        } else {
            HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
        }

        val cardRootClickIntent = if (snapshot.isItemSession) openIntent else null
        val lightRemoteViews = buildCardRemoteViews(
            packageName = appContext.packageName,
            layoutResId = R.layout.live_island_card_light,
            isDarkSurface = false,
            cardState = cardState,
            iconBitmap = lightIconBitmap,
            cardRootClickIntent = cardRootClickIntent,
            primaryPendingIntent = primaryPendingIntent,
            extendPendingIntent = extend30mPendingIntent,
            prevPendingIntent = prevPendingIntent,
            nextPendingIntent = nextPendingIntent,
        )
        val darkRemoteViews = buildCardRemoteViews(
            packageName = appContext.packageName,
            layoutResId = R.layout.live_island_card_dark,
            isDarkSurface = true,
            cardState = cardState,
            iconBitmap = darkIconBitmap,
            cardRootClickIntent = cardRootClickIntent,
            primaryPendingIntent = primaryPendingIntent,
            extendPendingIntent = extend30mPendingIntent,
            prevPendingIntent = prevPendingIntent,
            nextPendingIntent = nextPendingIntent,
        )

        val floatConfig = resolveFloatConfig(
            isPendingCloseUndo = snapshot.isPendingCloseUndo,
            isUpdateRedraw = isUpdateRedraw,
            isSilentUpdate = snapshot.isSilentUpdate,
        )

        val hyperIslandBuilder = HyperIslandNotification.Builder(
            appContext,
            LIVE_SESSION_CHANNEL_ID,
            cardState.title,
        )
            .setEnableFloat(floatConfig.enableFloat)
            .setIslandFirstFloat(floatConfig.islandFirstFloat)
            .setReopen(floatConfig.reopen)
            .setBaseInfo(
                title = cardState.title,
                content = cardState.subtitleCombined,
                pictureKey = HYPER_ISLAND_PIC_KEY,
            )
            .setSmallIsland(HYPER_ISLAND_PIC_KEY)
            .setCustomRemoteView(lightRemoteViews)
            .setCustomNightRemoteView(darkRemoteViews)
            .setCustomIslandExpandRemoteView(darkRemoteViews)
            .addPicture(appPicture)

        when {
            snapshot.isPendingCloseUndo -> {
                val undoBadgeText = localizedContext.getString(R.string.action_undo)
                hyperIslandBuilder.setBigIslandInfo(
                    left = ImageTextInfoLeft(
                        type = 1,
                        picInfo = PicInfo(type = 1, pic = HYPER_ISLAND_PIC_KEY),
                    ),
                    right = ImageTextInfoRight(
                        type = 2,
                        textInfo = TextInfo(
                            title = undoBadgeText,
                            narrowFont = true,
                        ),
                    ),
                )
            }

            snapshot.isAlwaysOn -> {
                val alwaysOnRightText = if (snapshot.isItemSession) {
                    localizedContext.getString(R.string.live_island_always_on_short)
                } else {
                    LiveSessionSurfaceHelper.formatPrimaryBadgeText(localizedContext, snapshot)
                }
                hyperIslandBuilder.setBigIslandInfo(
                    left = ImageTextInfoLeft(
                        type = 1,
                        picInfo = PicInfo(type = 1, pic = HYPER_ISLAND_PIC_KEY),
                    ),
                    right = ImageTextInfoRight(
                        type = 2,
                        textInfo = TextInfo(
                            title = alwaysOnRightText,
                            narrowFont = true,
                        ),
                    ),
                )
            }

            else -> {
                hyperIslandBuilder.setBigIslandCountdown(
                    countdownTime = snapshot.endAtMillis,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )
            }
        }

        val resourceBundle = hyperIslandBuilder.buildResourceBundle()
        val customExtras = hyperIslandBuilder.buildCustomExtras()
        val jsonParam = hyperIslandBuilder.buildJsonParam()
        val mergedExtras = mergeFocusExtras(
            resourceBundle = resourceBundle,
            customExtras = customExtras,
            jsonParam = jsonParam,
        )

        val progressMax = if (snapshot.isItemSession) 100 else snapshot.safeTotalCount.coerceAtLeast(1)
        val progressCurrent = if (snapshot.isItemSession) {
            islandProgressPercent
        } else {
            snapshot.safeCheckedCount.coerceIn(0, progressMax)
        }

        val notifBuilder = NotificationCompat.Builder(appContext, LIVE_SESSION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(cardState.title)
            .setContentText(cardState.subtitleCombined)
            .setSubText(if (snapshot.isItemSession) timeSubText else snapshot.title)
            .setColor(effectiveAccentArgb)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(progressMax, progressCurrent, false)
            .setDeleteIntent(dismissIntent)
            .addExtras(mergedExtras)
        // 清單態保留 setContentIntent (保留 HyperOS 系統底部下拉小窗握把);
        // 單項目省略 setContentIntent 改由卡片根容器綁定 openIntent, 比照原生手電筒不繪製底部握把.
        if (!snapshot.isItemSession) {
            notifBuilder.setContentIntent(openIntent)
        }
        if (snapshot.isAlwaysOn) {
            notifBuilder
                .setShowWhen(false)
                .setUsesChronometer(false)
        } else {
            notifBuilder
                .setShowWhen(true)
                .setWhen(snapshot.endAtMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }
        if (snapshot.isSilentUpdate) {
            notifBuilder.setSilent(true)
        }
        val systemLargeIcon = if (LiveSessionSurfaceHelper.isSystemNightMode(context)) {
            darkIconBitmap
        } else {
            lightIconBitmap
        }
        if (systemLargeIcon != null) {
            notifBuilder.setLargeIcon(systemLargeIcon)
        }
        if (cardState.showPrimaryButton && primaryPendingIntent != null && cardState.primaryButtonLabel != null) {
            notifBuilder.addAction(0, cardState.primaryButtonLabel, primaryPendingIntent)
        }
        if (cardState.showExtendButton && extend30mPendingIntent != null && cardState.extendButtonLabel != null) {
            notifBuilder.addAction(0, cardState.extendButtonLabel, extend30mPendingIntent)
        }
        if (cardState.showNavigationRow && nextPendingIntent != null) {
            notifBuilder.addAction(0, nextLabel, nextPendingIntent)
        }
        return notifBuilder.build()
    }

    private fun buildCardRemoteViews(
        packageName: String,
        layoutResId: Int,
        isDarkSurface: Boolean,
        cardState: HyperIslandCardUiState,
        iconBitmap: Bitmap?,
        cardRootClickIntent: PendingIntent?,
        primaryPendingIntent: PendingIntent?,
        extendPendingIntent: PendingIntent?,
        prevPendingIntent: PendingIntent?,
        nextPendingIntent: PendingIntent?,
    ): RemoteViews {
        return RemoteViews(packageName, layoutResId).apply {
            if (cardRootClickIntent != null) {
                setOnClickPendingIntent(R.id.live_island_card_root, cardRootClickIntent)
            }
            if (iconBitmap != null) {
                setImageViewBitmap(R.id.live_island_icon, iconBitmap)
            } else {
                setImageViewResource(
                    R.id.live_island_icon,
                    if (isDarkSurface) R.drawable.ic_notification_bell else R.drawable.ic_live_island_bell_light,
                )
            }
            setTextViewText(R.id.live_island_title, cardState.title)
            if (cardState.subtitlePrefix != null) {
                setViewVisibility(R.id.live_island_subtitle_prefix, View.VISIBLE)
                setTextViewText(R.id.live_island_subtitle_prefix, cardState.subtitlePrefix)
            } else {
                setViewVisibility(R.id.live_island_subtitle_prefix, View.GONE)
            }
            setTextViewText(R.id.live_island_subtitle_time, cardState.subtitleTimeTail)

            if (cardState.showExtendButton && extendPendingIntent != null && cardState.extendButtonLabel != null) {
                setViewVisibility(R.id.live_island_btn_extend, View.VISIBLE)
                setTextViewText(R.id.live_island_btn_extend, cardState.extendButtonLabel)
                setOnClickPendingIntent(R.id.live_island_btn_extend, extendPendingIntent)
            } else {
                setViewVisibility(R.id.live_island_btn_extend, View.GONE)
            }

            if (cardState.showPrimaryButton && primaryPendingIntent != null && cardState.primaryButtonLabel != null) {
                setViewVisibility(R.id.live_island_btn_primary, View.VISIBLE)
                setTextViewText(R.id.live_island_btn_primary, cardState.primaryButtonLabel)
                setOnClickPendingIntent(R.id.live_island_btn_primary, primaryPendingIntent)
            } else {
                setViewVisibility(R.id.live_island_btn_primary, View.GONE)
            }

            if (
                cardState.showNavigationRow &&
                cardState.locatorRemainingCount >= 2 &&
                prevPendingIntent != null &&
                nextPendingIntent != null
            ) {
                val locatorBitmap = LiveLocatorBarRenderer.renderToBitmap(
                    remainingCount = cardState.locatorRemainingCount,
                    currentIndex = cardState.locatorCurrentIndex,
                    isDarkSurface = isDarkSurface,
                )
                setViewVisibility(R.id.live_island_nav_row, View.VISIBLE)
                setOnClickPendingIntent(R.id.live_island_btn_prev, prevPendingIntent)
                setOnClickPendingIntent(R.id.live_island_btn_next, nextPendingIntent)
                if (locatorBitmap != null) {
                    setViewVisibility(R.id.live_island_locator_bar, View.VISIBLE)
                    setImageViewBitmap(R.id.live_island_locator_bar, locatorBitmap)
                } else {
                    setViewVisibility(R.id.live_island_locator_bar, View.INVISIBLE)
                }
            } else {
                setViewVisibility(R.id.live_island_nav_row, View.GONE)
            }
        }
    }

    private fun isNotificationCurrentlyActive(
        appContext: Context,
        notificationId: Int,
    ): Boolean {
        return runCatching {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.activeNotifications?.any { it.id == notificationId } == true
        }.getOrDefault(false)
    }

    companion object {
        private const val HYPER_ISLAND_PIC_KEY = "pic.totalcheck.live_session"
        private const val EXTRA_MIUI_FOCUS_PARAM = "miui.focus.param"
        private const val EXTRA_MIUI_FOCUS_PICS = "miui.focus.pics"

        internal const val EXPIRING_AMBER_ACCENT_ARGB: Int = 0xFFF59E0B.toInt()
        internal const val EXPIRING_WINDOW_MINUTES: Long = 30L
        internal const val EXPIRING_PROGRESS_MIN_PERCENT: Int = 15

        internal fun resolveCardUiState(
            snapshot: LiveSessionRenderSnapshot,
            subtitleParts: LiveSessionSurfaceHelper.HyperIslandCardSubtitleParts,
            primaryLabel: String?,
            hasPrimaryAction: Boolean,
            extendLabel: String?,
            hasExtendAction: Boolean,
            hasPrevAction: Boolean,
            hasNextAction: Boolean,
        ): HyperIslandCardUiState {
            val title = if (snapshot.isItemSession) {
                snapshot.title
            } else {
                snapshot.resolvedPreviewItemTitle ?: snapshot.title
            }
            val cleanPrimaryLabel = primaryLabel?.trim()?.takeIf { it.isNotEmpty() }
            val cleanExtendLabel = extendLabel?.trim()?.takeIf { it.isNotEmpty() }
            val showPrimaryButton = if (snapshot.isItemSession) {
                hasPrimaryAction && cleanPrimaryLabel != null
            } else {
                hasPrimaryAction && cleanPrimaryLabel != null && snapshot.safeUncheckedCount > 0
            }
            val showExtendButton =
                !snapshot.isAlwaysOn &&
                snapshot.isExpiringSoon &&
                !snapshot.isPendingCloseUndo &&
                hasExtendAction &&
                cleanExtendLabel != null
            val showNavigationRow =
                !snapshot.isItemSession &&
                snapshot.safeUncheckedCount >= 2 &&
                hasPrevAction &&
                hasNextAction
            val locatorRemainingCount = if (showNavigationRow) snapshot.safeUncheckedCount else 0
            val locatorCurrentIndex = if (showNavigationRow) {
                snapshot.previewIndex.coerceIn(0, snapshot.safeUncheckedCount - 1)
            } else {
                0
            }
            return HyperIslandCardUiState(
                title = title,
                subtitlePrefix = subtitleParts.prefix,
                subtitleTimeTail = subtitleParts.timeTail,
                subtitleCombined = subtitleParts.combinedText,
                showPrimaryButton = showPrimaryButton,
                primaryButtonLabel = if (showPrimaryButton) cleanPrimaryLabel else null,
                showExtendButton = showExtendButton,
                extendButtonLabel = if (showExtendButton) cleanExtendLabel else null,
                showNavigationRow = showNavigationRow,
                locatorRemainingCount = locatorRemainingCount,
                locatorCurrentIndex = locatorCurrentIndex,
            )
        }

        internal fun mergeFocusExtras(
            resourceBundle: Bundle,
            customExtras: Bundle,
            jsonParam: String,
        ): Bundle {
            val merged = Bundle()
            merged.putAll(resourceBundle)
            if (jsonParam.isNotBlank()) {
                merged.putString(EXTRA_MIUI_FOCUS_PARAM, jsonParam)
            }
            val resourcePics = resourceBundle.getBundle(EXTRA_MIUI_FOCUS_PICS)
            val customPics = customExtras.getBundle(EXTRA_MIUI_FOCUS_PICS)

            merged.putAll(customExtras)

            if (resourcePics != null) {
                if (customPics != null) {
                    val combinedPics = Bundle().apply {
                        putAll(resourcePics)
                        putAll(customPics)
                    }
                    merged.putBundle(EXTRA_MIUI_FOCUS_PICS, combinedPics)
                } else if (customExtras.containsKey(EXTRA_MIUI_FOCUS_PICS)) {
                    merged.putBundle(EXTRA_MIUI_FOCUS_PICS, Bundle(resourcePics))
                }
            }

            if (jsonParam.isNotBlank()) {
                merged.putString(EXTRA_MIUI_FOCUS_PARAM, jsonParam)
            }
            return merged
        }

        internal fun resolveItemExpiringProgressPercent(remainingMinutes: Long): Int {
            return ((remainingMinutes.coerceIn(0L, EXPIRING_WINDOW_MINUTES) * 100L) / EXPIRING_WINDOW_MINUTES)
                .toInt()
                .coerceIn(EXPIRING_PROGRESS_MIN_PERCENT, 100)
        }

        internal fun resolveIslandProgressPercent(snapshot: LiveSessionRenderSnapshot): Int {
            return if (snapshot.isItemSession && !snapshot.isAlwaysOn && snapshot.isExpiringSoon && !snapshot.isPendingCloseUndo) {
                resolveItemExpiringProgressPercent(snapshot.remainingMinutes)
            } else {
                snapshot.progressPercent
            }
        }

        internal fun resolveEffectiveAccentArgb(
            accentArgb: Int,
            isExpiringSoon: Boolean,
            isPendingCloseUndo: Boolean,
            isAlwaysOn: Boolean = false,
        ): Int {
            return if (!isAlwaysOn && isExpiringSoon && !isPendingCloseUndo) {
                EXPIRING_AMBER_ACCENT_ARGB
            } else {
                accentArgb
            }
        }

        internal fun resolveFloatConfig(
            isPendingCloseUndo: Boolean,
            isUpdateRedraw: Boolean,
            isSilentUpdate: Boolean = false,
        ): HyperIslandFloatConfig {
            val suppressFloat = isPendingCloseUndo || isUpdateRedraw || isSilentUpdate
            return HyperIslandFloatConfig(
                enableFloat = !suppressFloat,
                islandFirstFloat = !suppressFloat,
                reopen = false,
            )
        }
    }
}
