package com.example.totalcheck.data.liveupdate

import android.app.NotificationManager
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
    val circleFillArgb: Int,
    val circleFillHex: String,
    val circleBorderArgb: Int,
    val iconStrokeArgb: Int,
)

internal data class HyperIslandFloatConfig(
    val enableFloat: Boolean,
    val islandFirstFloat: Boolean,
    val reopen: Boolean,
)

internal data class HyperIslandChecklistBaseInfo(
    val title: String,
    val specialTitle: String?,
    val content: String,
)

internal enum class HyperIslandSingleItemActionSlot {
    PRIMARY_TOGGLE,
    EXTEND_30M,
}

internal data class HyperIslandSingleItemActionLayout(
    val topLevelActionCount: Int,
    val textButtonCount: Int,
    val showExtendCapsule: Boolean,
    val extendCapsuleColors: HyperIslandActionColors?,
    val topLevelActionOrder: List<HyperIslandSingleItemActionSlot>,
)

/**
 * 第一優先層 (小米 / HyperOS): 複用經實機驗證之 hyperisland_kit:0.4.5 焦點通知與進度環簽章 (ADR-016):
 * - 清單級模式採三段式互動版面: setBaseInfo(全寬預覽項標題 + 精簡清單名／進度列與截止時間, 移除 specialTitle 膠囊) +
 *   頂層右側勾選圓鈕 addAction(✓, 畫布自繪深色毛玻璃圓底與柔和半透明白細邊框並配透明 actionBgColor) +
 *   底部 addHiddenAction + setTextButtons (3 顆或 1 顆膠囊按鈕),
 *   移除 setHintInfo 且不呼叫 setProgressBar / setStepProgress.
 * - 單項目模式於非臨期態採純圖示瘦身膠囊搭配右側圓鈕 (✓ / ↶); 臨期 <= 30 分鐘且非反悔態時,
 *   大小島同步顯示柔和琥珀橘剩餘進度環, 頂層動作列依 HyperOS 3 由左至右規則先註冊純文字中性系統灰膠囊鈕
 *   (+30 分 / +30m, type = 2, #3E3E40, actions[0]) 再註冊主勾選圓鈕 (✓, actions[1]),
 *   使實機呈現 [+30 分] [✓], 不使用底部滿寬文字按鈕列.
 * - 所有靜默更新, 反悔態與重繪一律鎖定 setEnableFloat(false).setIslandFirstFloat(false).setReopen(false).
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
            val untilShort = LiveSessionSurfaceHelper.formatUntilShort(localizedContext, formattedEndTime)
            val effectiveAccentArgb = resolveEffectiveAccentArgb(
                accentArgb = snapshot.accentArgb,
                isExpiringSoon = snapshot.isExpiringSoon,
                isPendingCloseUndo = snapshot.isPendingCloseUndo,
            )
            val effectiveButtonSeedArgb = resolveEffectiveButtonSeedArgb(
                accentArgb = snapshot.accentArgb,
                isExpiringSoon = snapshot.isExpiringSoon,
                isPendingCloseUndo = snapshot.isPendingCloseUndo,
            )
            val effectiveAccentHex = ThemeColorMath.formatHex(effectiveAccentArgb)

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
            val checklistMarkPendingIntent = LiveSessionSurfaceHelper.buildChecklistNextItemDonePendingIntent(
                context = appContext,
                snapshot = snapshot,
            )
            val checklistMarkActionLabel = if (checklistMarkPendingIntent != null) {
                LiveSessionSurfaceHelper.formatChecklistNextActionLabel(localizedContext)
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
            val extend30mPendingIntent = LiveSessionSurfaceHelper.buildExtend30mPendingIntent(
                context = appContext,
                checklistId = snapshot.checklistId,
                itemId = snapshot.itemId,
            )
            val prevLabel = LiveSessionSurfaceHelper.formatPrevItemActionLabel(localizedContext)
            val nextLabel = LiveSessionSurfaceHelper.formatNextItemActionLabel(localizedContext)
            val extend30mLabel = LiveSessionSurfaceHelper.formatExtend30mActionLabel(localizedContext)

            val islandProgressPercent = resolveIslandProgressPercent(snapshot)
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

            val isUpdateRedraw = isNotificationCurrentlyActive(appContext, snapshot.notificationId)
            val floatConfig = resolveFloatConfig(
                isPendingCloseUndo = snapshot.isPendingCloseUndo,
                isUpdateRedraw = isUpdateRedraw,
                isSilentUpdate = snapshot.isSilentUpdate,
            )

            val hyperIslandBuilder = HyperIslandNotification.Builder(
                appContext,
                LIVE_SESSION_CHANNEL_ID,
                displayTitle,
            )
                .setEnableFloat(floatConfig.enableFloat)
                .setIslandFirstFloat(floatConfig.islandFirstFloat)
                .setReopen(floatConfig.reopen)

            if (!snapshot.isItemSession) {
                val neutralPillColors = resolveItemActionColors(
                    accentArgb = effectiveButtonSeedArgb,
                    isPendingCloseUndo = true,
                )
                val extendPillColors = if (snapshot.isExpiringSoon) {
                    resolveItemActionColors(
                        accentArgb = EXPIRING_AMBER_BUTTON_SEED_ARGB,
                        isPendingCloseUndo = false,
                    )
                } else {
                    neutralPillColors
                }
                val textButtons = ArrayList<HyperAction>(3)
                if (prevPendingIntent != null && nextPendingIntent != null && extend30mPendingIntent != null) {
                    val prevAction = HyperAction(
                        key = HYPER_ISLAND_CHECKLIST_PREV_KEY,
                        title = prevLabel,
                        pendingIntent = prevPendingIntent,
                        actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                        bgColor = neutralPillColors.bgColor,
                        bgColorDark = neutralPillColors.bgColorDark,
                        titleColor = neutralPillColors.titleColor,
                        titleColorDark = neutralPillColors.titleColorDark,
                    )
                    val extendAction = HyperAction(
                        key = HYPER_ISLAND_CHECKLIST_EXTEND_KEY,
                        title = extend30mLabel,
                        pendingIntent = extend30mPendingIntent,
                        actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                        bgColor = extendPillColors.bgColor,
                        bgColorDark = extendPillColors.bgColorDark,
                        titleColor = extendPillColors.titleColor,
                        titleColorDark = extendPillColors.titleColorDark,
                    )
                    val nextAction = HyperAction(
                        key = HYPER_ISLAND_CHECKLIST_NEXT_KEY,
                        title = nextLabel,
                        pendingIntent = nextPendingIntent,
                        actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                        bgColor = neutralPillColors.bgColor,
                        bgColorDark = neutralPillColors.bgColorDark,
                        titleColor = neutralPillColors.titleColor,
                        titleColorDark = neutralPillColors.titleColorDark,
                    )
                    textButtons.add(prevAction)
                    textButtons.add(extendAction)
                    textButtons.add(nextAction)
                } else if (extend30mPendingIntent != null) {
                    val extendAction = HyperAction(
                        key = HYPER_ISLAND_CHECKLIST_EXTEND_KEY,
                        title = extend30mLabel,
                        pendingIntent = extend30mPendingIntent,
                        actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                        bgColor = extendPillColors.bgColor,
                        bgColorDark = extendPillColors.bgColorDark,
                        titleColor = extendPillColors.titleColor,
                        titleColorDark = extendPillColors.titleColorDark,
                    )
                    textButtons.add(extendAction)
                }

                for (button in textButtons) {
                    hyperIslandBuilder.addHiddenAction(button)
                }

                val checklistBaseInfo = resolveChecklistBaseInfo(
                    displayTitle = displayTitle,
                    displayContent = displayContent,
                )
                hyperIslandBuilder.setBaseInfo(
                    title = checklistBaseInfo.title,
                    content = checklistBaseInfo.content,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )

                if (textButtons.isNotEmpty()) {
                    hyperIslandBuilder.setTextButtons(*textButtons.toTypedArray())
                }

                if (checklistMarkPendingIntent != null && checklistMarkActionLabel != null) {
                    val circleStyle = resolveItemCircleActionStyle(
                        accentArgb = effectiveButtonSeedArgb,
                        isPendingCloseUndo = false,
                    )
                    val checkBitmap = EmojiIconRenderer.renderCheckIconBitmap(
                        strokeColorArgb = circleStyle.iconStrokeArgb,
                        backgroundColorArgb = circleStyle.circleFillArgb,
                        borderColorArgb = circleStyle.circleBorderArgb,
                    )
                    if (checkBitmap != null) {
                        val doneCircleAction = HyperAction(
                            key = HYPER_ISLAND_CHECKLIST_DONE_ACTION_KEY,
                            title = checklistMarkActionLabel,
                            bitmap = checkBitmap,
                            pendingIntent = checklistMarkPendingIntent,
                            actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                            actionBgColor = circleStyle.actionBgColorHex,
                        )
                        hyperIslandBuilder.addAction(doneCircleAction)
                    }
                }
            } else {
                val singleItemLayout = resolveSingleItemActionLayout(
                    snapshot = snapshot,
                    hasPrimaryAction = itemActionPendingIntent != null && itemActionLabel != null,
                    hasExtendAction = extend30mPendingIntent != null,
                )
                val itemAction = if (itemActionPendingIntent != null && itemActionLabel != null) {
                    val circleStyle = resolveItemCircleActionStyle(
                        accentArgb = snapshot.accentArgb,
                        isPendingCloseUndo = snapshot.isPendingCloseUndo,
                        isExpiringSoon = snapshot.isExpiringSoon,
                    )
                    val actionBitmap = if (snapshot.isPendingCloseUndo) {
                        EmojiIconRenderer.renderUndoIconBitmap(
                            strokeColorArgb = circleStyle.iconStrokeArgb,
                            backgroundColorArgb = circleStyle.circleFillArgb,
                            borderColorArgb = circleStyle.circleBorderArgb,
                        )
                    } else {
                        EmojiIconRenderer.renderCheckIconBitmap(
                            strokeColorArgb = circleStyle.iconStrokeArgb,
                            backgroundColorArgb = circleStyle.circleFillArgb,
                            borderColorArgb = circleStyle.circleBorderArgb,
                        )
                    }
                    if (actionBitmap != null) {
                        HyperAction(
                            key = HYPER_ISLAND_ITEM_ACTION_KEY,
                            title = itemActionLabel,
                            bitmap = actionBitmap,
                            pendingIntent = itemActionPendingIntent,
                            actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                            actionBgColor = circleStyle.actionBgColorHex,
                        )
                    } else {
                        null
                    }
                } else {
                    null
                }
                val extendCapsuleAction = if (
                    singleItemLayout.showExtendCapsule &&
                    extend30mPendingIntent != null &&
                    singleItemLayout.extendCapsuleColors != null
                ) {
                    val extendColors = singleItemLayout.extendCapsuleColors
                    HyperAction(
                        key = HYPER_ISLAND_ITEM_EXTEND_KEY,
                        title = extend30mLabel,
                        pendingIntent = extend30mPendingIntent,
                        actionIntentType = ACTION_INTENT_TYPE_BROADCAST,
                        bgColor = extendColors.bgColor,
                        bgColorDark = extendColors.bgColorDark,
                        titleColor = extendColors.titleColor,
                        titleColorDark = extendColors.titleColorDark,
                    )
                } else {
                    null
                }
                hyperIslandBuilder.setBaseInfo(
                    title = displayTitle,
                    content = displayContent,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )

                for (slot in singleItemLayout.topLevelActionOrder) {
                    when (slot) {
                        HyperIslandSingleItemActionSlot.PRIMARY_TOGGLE -> {
                            if (itemAction != null) {
                                hyperIslandBuilder.addAction(itemAction)
                            }
                        }
                        HyperIslandSingleItemActionSlot.EXTEND_30M -> {
                            if (extendCapsuleAction != null) {
                                hyperIslandBuilder.addAction(extendCapsuleAction)
                            }
                        }
                    }
                }
            }

            hyperIslandBuilder.setBigIslandProgressCircle(
                pictureKey = HYPER_ISLAND_PIC_KEY,
                title = bigIslandTitle,
                progress = islandProgressPercent,
                color = effectiveAccentHex,
            )

            if (shouldUseSmallIslandCircularProgress(snapshot)) {
                hyperIslandBuilder.setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = islandProgressPercent,
                    color = effectiveAccentHex,
                    isCCW = false,
                )
            } else {
                hyperIslandBuilder.setSmallIsland(HYPER_ISLAND_PIC_KEY)
            }
            hyperIslandBuilder.addPicture(appPicture)

            val resourceBundle = hyperIslandBuilder.buildResourceBundle()
            val jsonParam = hyperIslandBuilder.buildJsonParam()
            val progressMax = if (snapshot.isItemSession) 100 else snapshot.safeTotalCount.coerceAtLeast(1)
            val progressCurrent = if (snapshot.isItemSession) {
                islandProgressPercent
            } else {
                snapshot.safeCheckedCount.coerceIn(0, progressMax)
            }

            val notifBuilder = NotificationCompat.Builder(appContext, LIVE_SESSION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(displayTitle)
                .setContentText(displayContent)
                .setSubText(if (snapshot.isItemSession) untilShort else snapshot.title)
                .setColor(effectiveAccentArgb)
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
            if (snapshot.isSilentUpdate) {
                notifBuilder.setSilent(true)
            }
            if (emojiBitmap != null) {
                notifBuilder.setLargeIcon(emojiBitmap)
            }
            if (snapshot.isItemSession) {
                if (itemActionPendingIntent != null && itemActionLabel != null) {
                    notifBuilder.addAction(0, itemActionLabel, itemActionPendingIntent)
                }
                if (snapshot.isExpiringSoon && !snapshot.isPendingCloseUndo && extend30mPendingIntent != null) {
                    notifBuilder.addAction(0, extend30mLabel, extend30mPendingIntent)
                }
            } else {
                if (checklistMarkPendingIntent != null && checklistMarkActionLabel != null) {
                    notifBuilder.addAction(0, checklistMarkActionLabel, checklistMarkPendingIntent)
                }
                if (extend30mPendingIntent != null) {
                    notifBuilder.addAction(0, extend30mLabel, extend30mPendingIntent)
                }
                if (nextPendingIntent != null) {
                    notifBuilder.addAction(0, nextLabel, nextPendingIntent)
                }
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
        private const val HYPER_ISLAND_ITEM_ACTION_KEY = "act.totalcheck.live_item_toggle"
        private const val HYPER_ISLAND_ITEM_EXTEND_KEY = "act.totalcheck.live_item_extend30m"
        private const val HYPER_ISLAND_CHECKLIST_DONE_ACTION_KEY = "act.totalcheck.live_checklist_done"
        private const val HYPER_ISLAND_CHECKLIST_PREV_KEY = "act.totalcheck.live_checklist_prev"
        private const val HYPER_ISLAND_CHECKLIST_EXTEND_KEY = "act.totalcheck.live_checklist_extend30m"
        private const val HYPER_ISLAND_CHECKLIST_NEXT_KEY = "act.totalcheck.live_checklist_next"
        private const val ACTION_INTENT_TYPE_BROADCAST = 2

        private const val CONTRAST_LIGHT_TEXT_ARGB: Int = 0xFFFFFFFF.toInt()
        private const val CONTRAST_DARK_TEXT_ARGB: Int = 0xFF111111.toInt()
        private const val CONTRAST_LIGHT_TEXT_HEX = "#FFFFFF"
        private const val CONTRAST_DARK_TEXT_HEX = "#111111"

        internal const val TRANSPARENT_ACTION_BG_HEX = "#00000000"
        internal const val GLASS_CIRCLE_BORDER_ARGB: Int = 0x59FFFFFF
        internal const val GLASS_ICON_STROKE_ARGB: Int = 0xFFF2F4F7.toInt()
        internal const val GLASS_ICON_STROKE_HEX = "#F2F4F7"
        internal const val ITEM_EXTEND_CAPSULE_BG_HEX = "#3E3E40"
        internal const val UNDO_GLASS_BG_ARGB: Int = 0xFF4B5563.toInt()
        internal const val UNDO_GLASS_BG_HEX = "#4B5563"
        internal const val EXPIRING_AMBER_ACCENT_ARGB: Int = 0xFFF59E0B.toInt()
        internal const val EXPIRING_AMBER_BUTTON_SEED_ARGB: Int = 0xFFD97706.toInt()
        internal const val EXPIRING_WINDOW_MINUTES: Long = 30L
        internal const val EXPIRING_PROGRESS_MIN_PERCENT: Int = 15

        private const val MIN_GLASS_STROKE_CONTRAST = 4.5
        private const val MIN_GLASS_BG_LUMINANCE = 0.055
        private const val GLASS_MAX_SATURATION = 0.78f
        private const val GLASS_ACHROMATIC_EPSILON = 0.01f
        private const val GLASS_INIT_LIGHTNESS_MIN = 0.30f
        private const val GLASS_INIT_LIGHTNESS_MAX = 0.44f
        private const val GLASS_LIGHTNESS_FLOOR = 0.18f
        private const val GLASS_LIGHTNESS_CEILING = 0.56f
        private const val GLASS_LIGHTNESS_STEP = 0.02f
        private const val GLASS_MAX_ADJUST_STEPS = 20

        internal fun resolveItemExpiringProgressPercent(remainingMinutes: Long): Int {
            return ((remainingMinutes.coerceIn(0L, EXPIRING_WINDOW_MINUTES) * 100L) / EXPIRING_WINDOW_MINUTES)
                .toInt()
                .coerceIn(EXPIRING_PROGRESS_MIN_PERCENT, 100)
        }

        internal fun resolveIslandProgressPercent(snapshot: LiveSessionRenderSnapshot): Int {
            return if (snapshot.isItemSession && snapshot.isExpiringSoon && !snapshot.isPendingCloseUndo) {
                resolveItemExpiringProgressPercent(snapshot.remainingMinutes)
            } else {
                snapshot.progressPercent
            }
        }

        internal fun shouldUseSmallIslandCircularProgress(snapshot: LiveSessionRenderSnapshot): Boolean {
            if (!snapshot.isItemSession) return true
            return snapshot.isPendingCloseUndo || snapshot.isExpiringSoon
        }

        internal fun resolveEffectiveAccentArgb(
            accentArgb: Int,
            isExpiringSoon: Boolean,
            isPendingCloseUndo: Boolean,
        ): Int {
            return if (isExpiringSoon && !isPendingCloseUndo) {
                EXPIRING_AMBER_ACCENT_ARGB
            } else {
                accentArgb
            }
        }

        internal fun resolveEffectiveButtonSeedArgb(
            accentArgb: Int,
            isExpiringSoon: Boolean,
            isPendingCloseUndo: Boolean,
        ): Int {
            return if (isExpiringSoon && !isPendingCloseUndo) {
                EXPIRING_AMBER_BUTTON_SEED_ARGB
            } else {
                accentArgb
            }
        }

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

        /**
         * 純 Kotlin 深色毛玻璃色盤正規化（供 HyperIslandLiveRenderer 與 POC 共用）：
         * 將任意主題強調色正規化為適合深色半透明毛玻璃背景之中明度／中飽和度按鈕底色，
         * 同時確保與偏白符號 (#F2F4F7) 具備 WCAG >= 4.5 對比度，且相對亮度 >= 0.055 不融入黑色底板。
         */
        internal fun normalizeDarkGlassButtonBgArgb(accentArgb: Int): Int {
            val opaque = ThemeColorMath.normalizeOpaqueArgb(accentArgb)
            val hsl = ThemeColorMath.argbToHsl(opaque)
            val hue = hsl[0]
            val rawSat = hsl[1].coerceIn(0f, 1f)
            val sat = if (rawSat < GLASS_ACHROMATIC_EPSILON) {
                0f
            } else {
                rawSat.coerceAtMost(GLASS_MAX_SATURATION)
            }
            var lightness = hsl[2].coerceIn(GLASS_INIT_LIGHTNESS_MIN, GLASS_INIT_LIGHTNESS_MAX)
            var candidate = ThemeColorMath.hslToArgb(hue, sat, lightness)

            var steps = 0
            while (
                ThemeColorMath.contrastRatio(GLASS_ICON_STROKE_ARGB, candidate) < MIN_GLASS_STROKE_CONTRAST &&
                lightness > GLASS_LIGHTNESS_FLOOR &&
                steps < GLASS_MAX_ADJUST_STEPS
            ) {
                lightness = (lightness - GLASS_LIGHTNESS_STEP).coerceAtLeast(GLASS_LIGHTNESS_FLOOR)
                candidate = ThemeColorMath.hslToArgb(hue, sat, lightness)
                steps++
            }

            steps = 0
            while (
                ThemeColorMath.relativeLuminance(candidate) < MIN_GLASS_BG_LUMINANCE &&
                lightness < GLASS_LIGHTNESS_CEILING &&
                steps < GLASS_MAX_ADJUST_STEPS
            ) {
                val nextLightness = (lightness + GLASS_LIGHTNESS_STEP).coerceAtMost(GLASS_LIGHTNESS_CEILING)
                val nextCandidate = ThemeColorMath.hslToArgb(hue, sat, nextLightness)
                if (ThemeColorMath.contrastRatio(GLASS_ICON_STROKE_ARGB, nextCandidate) < MIN_GLASS_STROKE_CONTRAST) {
                    break
                }
                lightness = nextLightness
                candidate = nextCandidate
                steps++
            }

            val hasSafeContrast =
                ThemeColorMath.contrastRatio(GLASS_ICON_STROKE_ARGB, candidate) >= MIN_GLASS_STROKE_CONTRAST
            val hasSafeLuminance = ThemeColorMath.relativeLuminance(candidate) >= MIN_GLASS_BG_LUMINANCE
            return if (hasSafeContrast && hasSafeLuminance) {
                candidate
            } else {
                UNDO_GLASS_BG_ARGB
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

        internal fun resolveChecklistBaseInfo(
            displayTitle: String,
            displayContent: String,
        ): HyperIslandChecklistBaseInfo {
            return HyperIslandChecklistBaseInfo(
                title = displayTitle,
                specialTitle = null,
                content = displayContent,
            )
        }

        internal fun resolveItemExpiringExtendCapsuleColors(): HyperIslandActionColors {
            return HyperIslandActionColors(
                bgColor = ITEM_EXTEND_CAPSULE_BG_HEX,
                bgColorDark = ITEM_EXTEND_CAPSULE_BG_HEX,
                titleColor = CONTRAST_LIGHT_TEXT_HEX,
                titleColorDark = CONTRAST_LIGHT_TEXT_HEX,
            )
        }

        internal fun resolveSingleItemActionLayout(
            snapshot: LiveSessionRenderSnapshot,
            hasPrimaryAction: Boolean,
            hasExtendAction: Boolean,
        ): HyperIslandSingleItemActionLayout {
            val showExtendCapsule =
                snapshot.isItemSession &&
                snapshot.isExpiringSoon &&
                !snapshot.isPendingCloseUndo &&
                hasExtendAction
            val topLevelActionOrder = buildList(2) {
                if (showExtendCapsule) {
                    add(HyperIslandSingleItemActionSlot.EXTEND_30M)
                }
                if (hasPrimaryAction) {
                    add(HyperIslandSingleItemActionSlot.PRIMARY_TOGGLE)
                }
            }
            return HyperIslandSingleItemActionLayout(
                topLevelActionCount = topLevelActionOrder.size,
                textButtonCount = 0,
                showExtendCapsule = showExtendCapsule,
                extendCapsuleColors = if (showExtendCapsule) {
                    resolveItemExpiringExtendCapsuleColors()
                } else {
                    null
                },
                topLevelActionOrder = topLevelActionOrder,
            )
        }

        internal fun resolveItemCircleActionStyle(
            accentArgb: Int,
            isPendingCloseUndo: Boolean,
            isExpiringSoon: Boolean = false,
        ): HyperIslandCircleActionStyle {
            if (isPendingCloseUndo) {
                return HyperIslandCircleActionStyle(
                    actionBgColorHex = TRANSPARENT_ACTION_BG_HEX,
                    circleFillArgb = UNDO_GLASS_BG_ARGB,
                    circleFillHex = UNDO_GLASS_BG_HEX,
                    circleBorderArgb = GLASS_CIRCLE_BORDER_ARGB,
                    iconStrokeArgb = GLASS_ICON_STROKE_ARGB,
                )
            }
            val seedArgb = resolveEffectiveButtonSeedArgb(
                accentArgb = accentArgb,
                isExpiringSoon = isExpiringSoon,
                isPendingCloseUndo = false,
            )
            val normalizedBg = normalizeDarkGlassButtonBgArgb(seedArgb)
            return HyperIslandCircleActionStyle(
                actionBgColorHex = TRANSPARENT_ACTION_BG_HEX,
                circleFillArgb = normalizedBg,
                circleFillHex = ThemeColorMath.formatHex(normalizedBg),
                circleBorderArgb = GLASS_CIRCLE_BORDER_ARGB,
                iconStrokeArgb = GLASS_ICON_STROKE_ARGB,
            )
        }

        internal fun resolveItemActionColors(
            accentArgb: Int,
            isPendingCloseUndo: Boolean,
        ): HyperIslandActionColors {
            if (isPendingCloseUndo) {
                return HyperIslandActionColors(
                    bgColor = UNDO_GLASS_BG_HEX,
                    bgColorDark = UNDO_GLASS_BG_HEX,
                    titleColor = GLASS_ICON_STROKE_HEX,
                    titleColorDark = GLASS_ICON_STROKE_HEX,
                )
            }
            val normalizedBgHex = ThemeColorMath.formatHex(normalizeDarkGlassButtonBgArgb(accentArgb))
            return HyperIslandActionColors(
                bgColor = normalizedBgHex,
                bgColorDark = normalizedBgHex,
                titleColor = GLASS_ICON_STROKE_HEX,
                titleColorDark = GLASS_ICON_STROKE_HEX,
            )
        }
    }
}
