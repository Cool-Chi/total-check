package com.example.totalcheck.data.liveupdate

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.theme.CorePaletteArgb
import com.example.totalcheck.data.theme.ThemeColorMath
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val LIVE_SESSION_CHANNEL_ID = "totalcheck_live_session_channel"
const val QUICK_ADD_CHANNEL_ID = "totalcheck_quick_add_channel"
const val LIVE_SESSION_NOTIFICATION_ID_NAMESPACE = 0x20000000
const val LIVE_ITEM_SESSION_NOTIFICATION_ID_NAMESPACE = 0x22000000
const val QUICK_ADD_NOTIFICATION_ID = 0x30000001
const val API_LEVEL_ANDROID_16 = 36

/**
 * 獨立於既有提醒編號空間之清單級 Live Session 通知 ID 計算 (高 8 位固定為 0x20).
 */
fun liveSessionNotificationId(checklistId: Long): Int {
    return LIVE_SESSION_NOTIFICATION_ID_NAMESPACE or (checklistId.toInt() and 0x00FFFFFF)
}

/**
 * 獨立於清單級 (0x20) 與 PoC (0x21) 之單項目 Live Session 通知 ID 計算 (高 8 位固定為 0x22).
 */
fun liveItemSessionNotificationId(itemId: Long): Int {
    return LIVE_ITEM_SESSION_NOTIFICATION_ID_NAMESPACE or (itemId.toInt() and 0x00FFFFFF)
}

fun liveSessionNotificationId(checklistId: Long, itemId: Long?): Int {
    return if (itemId != null && itemId > 0L) {
        liveItemSessionNotificationId(itemId)
    } else {
        liveSessionNotificationId(checklistId)
    }
}

/**
 * 渲染 Live Session 通知與超級島所需之不可變快照 (純 Kotlin 資料模型, 無 Compose 依賴).
 */
data class LiveSessionRenderSnapshot(
    val checklistId: Long,
    val title: String,
    val checkedCount: Int,
    val totalCount: Int,
    val startAtMillis: Long,
    val endAtMillis: Long,
    val remainingMinutes: Long,
    val accentArgb: Int = CorePaletteArgb.DARK_PRIMARY,
    val itemId: Long? = null,
    val iconEmoji: String? = null,
    val isPendingCloseUndo: Boolean = false,
    val subtitle: String? = null,
    val nextUncheckedItemId: Long? = null,
    val nextUncheckedItemTitle: String? = null,
    val currentPreviewItemId: Long? = nextUncheckedItemId,
    val currentPreviewItemTitle: String? = nextUncheckedItemTitle,
    val previewIndex: Int = 0,
    val uncheckedCount: Int = (totalCount - checkedCount).coerceAtLeast(0),
    val progressBarStyle: LiveProgressBarStyle = LiveProgressBarStyle.CONTINUOUS,
    val isExpiringSoon: Boolean = false,
    val isSilentUpdate: Boolean = false,
    val isAlwaysOn: Boolean = false,
) {
    val isItemSession: Boolean
        get() = itemId != null && itemId > 0L

    val resolvedIconSpec: LiveIconSpec
        get() = LiveIconSpec.decode(iconEmoji)

    val notificationId: Int
        get() = liveSessionNotificationId(checklistId = checklistId, itemId = itemId)

    val safeTotalCount: Int
        get() = totalCount.coerceAtLeast(0)

    val safeCheckedCount: Int
        get() = if (safeTotalCount == 0) 0 else checkedCount.coerceIn(0, safeTotalCount)

    val safeUncheckedCount: Int
        get() = uncheckedCount.coerceAtLeast(0)

    val resolvedPreviewItemId: Long?
        get() = (currentPreviewItemId ?: nextUncheckedItemId)?.takeIf { it > 0L }

    val resolvedPreviewItemTitle: String?
        get() = (currentPreviewItemTitle ?: nextUncheckedItemTitle)?.trim()?.takeIf { it.isNotEmpty() }

    val progressRatioText: String
        get() = "$safeCheckedCount/$safeTotalCount"

    val progressPercent: Int
        get() = if (isItemSession) {
            if (isPendingCloseUndo) 100 else 0
        } else if (safeTotalCount <= 0) {
            0
        } else {
            ((safeCheckedCount * 100) / safeTotalCount).coerceIn(0, 100)
        }

    val accentHex: String
        get() = ThemeColorMath.formatHex(accentArgb)
}

/**
 * 純 Kotlin 清單即時動態進度視覺格式化器（0 Android / Compose 依賴，便於三層渲染器共用與 JVM 單測）。
 */
object LiveChecklistVisualFormatter {

    const val DEFAULT_CONTINUOUS_SLOTS = 5
    const val DEFAULT_MAX_VISIBLE_DOTS = 6
    internal const val MAX_COMPACT_CHECKLIST_TITLE_CHARS = 8
    private const val BLOCK_FILLED = '▓'
    private const val BLOCK_EMPTY = '░'
    private const val DOT_CURRENT = '●'
    private const val DOT_OTHER = '○'
    private const val ELLIPSIS_CHAR = '…'

    internal fun compactChecklistTitle(
        rawTitle: String?,
        maxChars: Int = MAX_COMPACT_CHECKLIST_TITLE_CHARS,
    ): String? {
        val cleaned = rawTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val safeMax = maxChars.coerceAtLeast(2)
        return if (cleaned.length <= safeMax) {
            cleaned
        } else {
            cleaned.take(safeMax - 1) + ELLIPSIS_CHAR
        }
    }

    fun formatContinuousBar(
        checkedCount: Int,
        totalCount: Int,
        slots: Int = DEFAULT_CONTINUOUS_SLOTS,
    ): String {
        val safeSlots = slots.coerceAtLeast(1)
        if (totalCount <= 0) {
            return BLOCK_EMPTY.toString().repeat(safeSlots)
        }
        val clampedChecked = checkedCount.coerceIn(0, totalCount)
        val filled = when {
            clampedChecked == 0 -> 0
            clampedChecked >= totalCount -> safeSlots
            safeSlots == 1 -> 1
            else -> ((clampedChecked * safeSlots + totalCount / 2) / totalCount)
                .coerceIn(1, safeSlots - 1)
        }
        val sb = StringBuilder(safeSlots)
        repeat(filled) { sb.append(BLOCK_FILLED) }
        repeat(safeSlots - filled) { sb.append(BLOCK_EMPTY) }
        return sb.toString()
    }

    fun formatStepLocatorDots(
        previewIndex: Int,
        uncheckedCount: Int,
        maxVisibleDots: Int = DEFAULT_MAX_VISIBLE_DOTS,
    ): String {
        if (uncheckedCount <= 0) return ""
        val safeMax = maxVisibleDots.coerceAtLeast(1)
        val safeIndex = previewIndex.coerceIn(0, uncheckedCount - 1)
        if (uncheckedCount <= safeMax) {
            val sb = StringBuilder(uncheckedCount)
            for (i in 0 until uncheckedCount) {
                sb.append(if (i == safeIndex) DOT_CURRENT else DOT_OTHER)
            }
            return sb.toString()
        }
        val windowStart = (safeIndex - safeMax / 2).coerceIn(0, uncheckedCount - safeMax)
        val localIndex = safeIndex - windowStart
        val hasLeadingMore = windowStart > 0
        val hasTrailingMore = windowStart + safeMax < uncheckedCount
        val sb = StringBuilder(safeMax + 2)
        if (hasLeadingMore) sb.append('‹')
        for (i in 0 until safeMax) {
            sb.append(if (i == localIndex) DOT_CURRENT else DOT_OTHER)
        }
        if (hasTrailingMore) sb.append('›')
        return sb.toString()
    }

    fun formatChecklistProgressLine(
        style: LiveProgressBarStyle,
        checkedCount: Int,
        totalCount: Int,
        previewIndex: Int,
        uncheckedCount: Int,
        stepIndicatorText: String?,
        untilCompactText: String,
        checklistTitle: String? = null,
    ): String {
        val titlePrefix = compactChecklistTitle(checklistTitle)?.let { "$it · " }.orEmpty()
        if (totalCount <= 0) return "$titlePrefix$untilCompactText"
        val progressBody = when (style) {
            LiveProgressBarStyle.CONTINUOUS -> {
                val bar = formatContinuousBar(checkedCount = checkedCount, totalCount = totalCount)
                val safeChecked = checkedCount.coerceIn(0, totalCount)
                "$bar $safeChecked/$totalCount · $untilCompactText"
            }
            LiveProgressBarStyle.STEP_LOCATOR -> {
                if (uncheckedCount <= 0) {
                    val bar = formatContinuousBar(checkedCount = checkedCount, totalCount = totalCount)
                    val safeChecked = checkedCount.coerceIn(0, totalCount)
                    "$bar $safeChecked/$totalCount · $untilCompactText"
                } else {
                    val dots = formatStepLocatorDots(
                        previewIndex = previewIndex,
                        uncheckedCount = uncheckedCount,
                    )
                    val cleanStep = stepIndicatorText?.trim()?.takeIf { it.isNotEmpty() }
                    if (cleanStep != null) {
                        "$dots $cleanStep · $untilCompactText"
                    } else {
                        "$dots · $untilCompactText"
                    }
                }
            }
        }
        return "$titlePrefix$progressBody"
    }
}

/**
 * 統一註冊軌道 A（Live Session）與軌道 B（常駐快速新增）雙通知頻道。
 */
object LiveUpdateNotificationChannels {

    fun ensureLiveSessionChannel(context: Context) {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channel = NotificationChannel(
            LIVE_SESSION_CHANNEL_ID,
            localizedContext.getString(R.string.notif_channel_live_session_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = localizedContext.getString(R.string.notif_channel_live_session_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun ensureQuickAddChannel(context: Context) {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channel = NotificationChannel(
            QUICK_ADD_CHANNEL_ID,
            localizedContext.getString(R.string.notif_channel_quick_add_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = localizedContext.getString(R.string.notif_channel_quick_add_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }
        manager.createNotificationChannel(channel)
    }
}

/**
 * 純離線色盤推導輔助：為超級島深色膠囊與即時動態通知推導高對比主強調色（預設 #38BDF8）。
 */
object LiveAccentColorResolver {

    fun resolveDarkSurfaceAccentArgb(
        customPrimaryArgb: Int?,
        useDynamicColor: Boolean = false,
        dynamicPrimaryDarkArgb: Int? = null,
    ): Int {
        if (useDynamicColor && dynamicPrimaryDarkArgb != null) {
            return ThemeColorMath.normalizeOpaqueArgb(dynamicPrimaryDarkArgb)
        }
        if (customPrimaryArgb != null) {
            return ThemeColorMath.deriveAccentPalette(
                seedArgb = customPrimaryArgb,
                darkTheme = true,
            ).accent
        }
        return CorePaletteArgb.DARK_PRIMARY
    }

    fun resolveDarkSurfaceAccentArgb(
        context: Context,
        themeConfig: ThemeConfig,
    ): Int {
        val dynamicDarkPrimary = if (themeConfig.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                ContextCompat.getColor(context.applicationContext, android.R.color.system_accent1_200)
            }.getOrNull()
        } else {
            null
        }
        return resolveDarkSurfaceAccentArgb(
            customPrimaryArgb = themeConfig.customPrimaryArgb,
            useDynamicColor = themeConfig.useDynamicColor,
            dynamicPrimaryDarkArgb = dynamicDarkPrimary,
        )
    }
}

/**
 * 軌道 A 通知共用之安全 PendingIntent 與在地化文案建構工具。
 */
internal object LiveSessionSurfaceHelper {

    fun isSystemNightMode(context: Context): Boolean {
        return runCatching {
            val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            nightMask == Configuration.UI_MODE_NIGHT_YES
        }.getOrDefault(false)
    }

    fun buildOpenChecklistPendingIntent(
        context: Context,
        checklistId: Long,
        itemId: Long? = null,
    ): PendingIntent {
        val appContext = context.applicationContext
        val uriString = if (itemId != null && itemId > 0L) {
            "totalcheck://live_session/item/open/$checklistId/$itemId"
        } else {
            "totalcheck://live_session/open/$checklistId"
        }
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_WIDGET_CHECKLIST_ID, checklistId)
            data = Uri.parse(uriString)
        }
        return PendingIntent.getActivity(
            appContext,
            PendingIntentRequestCodes.encodeLiveSessionOpen(checklistId = checklistId, itemId = itemId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildDismissPendingIntent(
        context: Context,
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
    ): PendingIntent {
        val appContext = context.applicationContext
        val validItemId = itemId?.takeIf { it > 0L }
        val uriString = if (validItemId != null) {
            "totalcheck://live_session/item/dismiss/$validItemId"
        } else {
            "totalcheck://live_session/dismiss/$checklistId"
        }
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_SESSION_DISMISS
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklistId)
            putExtra(LiveNotificationActionReceiver.EXTRA_END_AT_MILLIS, endAtMillis)
            if (validItemId != null) {
                putExtra(LiveNotificationActionReceiver.EXTRA_ITEM_ID, validItemId)
            }
            data = Uri.parse(uriString)
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encodeLiveSessionDismiss(checklistId = checklistId, itemId = validItemId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildMarkItemDonePendingIntent(
        context: Context,
        checklistId: Long,
        itemId: Long,
    ): PendingIntent {
        val appContext = context.applicationContext
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_MARK_ITEM_DONE
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklistId)
            putExtra(LiveNotificationActionReceiver.EXTRA_ITEM_ID, itemId)
            data = Uri.parse("totalcheck://live_session/item/done/$itemId")
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(PendingIntentRequestCodes.KIND_LIVE_MARK_ITEM_DONE, itemId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildUndoItemDonePendingIntent(
        context: Context,
        checklistId: Long,
        itemId: Long,
    ): PendingIntent {
        val appContext = context.applicationContext
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_UNDO_ITEM_DONE
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklistId)
            putExtra(LiveNotificationActionReceiver.EXTRA_ITEM_ID, itemId)
            data = Uri.parse("totalcheck://live_session/item/undo/$itemId")
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(PendingIntentRequestCodes.KIND_LIVE_UNDO_ITEM_DONE, itemId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildItemActionPendingIntent(
        context: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): PendingIntent? {
        val itemId = snapshot.itemId?.takeIf { it > 0L } ?: return null
        return if (snapshot.isPendingCloseUndo) {
            buildUndoItemDonePendingIntent(context, snapshot.checklistId, itemId)
        } else {
            buildMarkItemDonePendingIntent(context, snapshot.checklistId, itemId)
        }
    }

    fun buildChecklistNextItemDonePendingIntent(
        context: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): PendingIntent? {
        if (snapshot.isItemSession) return null
        if (snapshot.checklistId <= 0L) return null
        val targetItemId = snapshot.resolvedPreviewItemId ?: return null
        if (snapshot.resolvedPreviewItemTitle.isNullOrBlank()) return null

        val appContext = context.applicationContext
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_CHECKLIST_MARK_ITEM
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, snapshot.checklistId)
            putExtra(LiveNotificationActionReceiver.EXTRA_ITEM_ID, targetItemId)
            data = Uri.parse(
                "totalcheck://live_session/checklist/mark_item/${snapshot.checklistId}/$targetItemId",
            )
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(
                PendingIntentRequestCodes.KIND_LIVE_CHECKLIST_MARK_ITEM,
                targetItemId,
            ),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildChecklistPreviewPrevPendingIntent(
        context: Context,
        checklistId: Long,
    ): PendingIntent? {
        if (checklistId <= 0L) return null
        val appContext = context.applicationContext
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_PREVIEW_PREV
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklistId)
            data = Uri.parse("totalcheck://live_session/checklist/preview_prev/$checklistId")
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(
                PendingIntentRequestCodes.KIND_LIVE_PREVIEW_PREV,
                checklistId,
            ),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildChecklistPreviewNextPendingIntent(
        context: Context,
        checklistId: Long,
    ): PendingIntent? {
        if (checklistId <= 0L) return null
        val appContext = context.applicationContext
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_PREVIEW_NEXT
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklistId)
            data = Uri.parse("totalcheck://live_session/checklist/preview_next/$checklistId")
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(
                PendingIntentRequestCodes.KIND_LIVE_PREVIEW_NEXT,
                checklistId,
            ),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun buildExtend30mPendingIntent(
        context: Context,
        checklistId: Long,
        itemId: Long? = null,
    ): PendingIntent? {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return null
        val appContext = context.applicationContext
        val uriString = if (validItemId != null) {
            "totalcheck://live_session/item/extend30m/$validItemId"
        } else {
            "totalcheck://live_session/checklist/extend30m/$checklistId"
        }
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_EXTEND_30M
            if (checklistId > 0L) {
                putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklistId)
            }
            if (validItemId != null) {
                putExtra(LiveNotificationActionReceiver.EXTRA_ITEM_ID, validItemId)
            }
            data = Uri.parse(uriString)
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encodeLiveSessionExtend30m(
                checklistId = checklistId,
                itemId = validItemId,
            ),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun formatEndTime(
        context: Context,
        endAtMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val localTime = Instant.ofEpochMilli(endAtMillis).atZone(zone).toLocalTime()
        val pattern = if (runCatching { DateFormat.is24HourFormat(context) }.getOrDefault(true)) {
            "HH:mm"
        } else {
            "h:mm a"
        }
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(localTime)
    }

    fun formatItemStatusLabel(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): String {
        return if (snapshot.isPendingCloseUndo) {
            localizedContext.getString(R.string.status_checked)
        } else {
            localizedContext.getString(R.string.status_unchecked)
        }
    }

    fun formatItemActionLabel(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): String {
        return if (snapshot.isPendingCloseUndo) {
            localizedContext.getString(R.string.action_undo)
        } else {
            localizedContext.getString(R.string.status_checked)
        }
    }

    fun formatPrimaryBadgeText(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): String {
        return if (snapshot.isItemSession) {
            formatItemStatusLabel(localizedContext, snapshot)
        } else {
            snapshot.progressRatioText
        }
    }

    internal fun formatItemBodyText(
        isPendingCloseUndo: Boolean,
        subtitle: String?,
        checkedStatusLabel: String,
        untilShort: String,
    ): String {
        if (isPendingCloseUndo) {
            return "$checkedStatusLabel · $untilShort"
        }
        val cleanSubtitle = subtitle?.trim()?.takeIf { it.isNotEmpty() }
        return if (cleanSubtitle != null) {
            "$cleanSubtitle · $untilShort"
        } else {
            untilShort
        }
    }

    fun formatBodyText(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
        formattedEndTime: String,
    ): String {
        if (snapshot.isItemSession) {
            val timeIndicator = formatTimeIndicatorShort(localizedContext, snapshot, formattedEndTime)
            val checkedStatusLabel = if (snapshot.isPendingCloseUndo) {
                formatItemStatusLabel(localizedContext, snapshot)
            } else {
                ""
            }
            return formatItemBodyText(
                isPendingCloseUndo = snapshot.isPendingCloseUndo,
                subtitle = snapshot.subtitle,
                checkedStatusLabel = checkedStatusLabel,
                untilShort = timeIndicator,
            )
        }
        if (snapshot.isAlwaysOn) {
            val alwaysOnLabel = formatAlwaysOnLabel(localizedContext)
            return if (snapshot.safeTotalCount > 0) {
                "${snapshot.safeCheckedCount}/${snapshot.safeTotalCount} · $alwaysOnLabel"
            } else {
                alwaysOnLabel
            }
        }
        return if (snapshot.safeTotalCount > 0) {
            localizedContext.getString(
                R.string.live_session_content_until,
                snapshot.safeCheckedCount,
                snapshot.safeTotalCount,
                formattedEndTime,
            )
        } else {
            localizedContext.getString(
                R.string.live_session_content_empty_until,
                formattedEndTime,
            )
        }
    }

    fun formatUntilShort(
        localizedContext: Context,
        formattedEndTime: String,
    ): String {
        return localizedContext.getString(R.string.live_session_until_short, formattedEndTime)
    }

    fun formatUntilCompact(
        localizedContext: Context,
        formattedEndTime: String,
    ): String {
        return localizedContext.getString(R.string.live_session_until_compact, formattedEndTime)
    }

    fun formatAlwaysOnLabel(
        localizedContext: Context,
    ): String {
        return localizedContext.getString(R.string.live_session_always_on)
    }

    fun formatTimeIndicatorShort(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
        formattedEndTime: String,
    ): String {
        return if (snapshot.isAlwaysOn) {
            formatAlwaysOnLabel(localizedContext)
        } else {
            formatUntilShort(localizedContext, formattedEndTime)
        }
    }

    fun formatTimeIndicatorCompact(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
        formattedEndTime: String,
    ): String {
        return if (snapshot.isAlwaysOn) {
            formatAlwaysOnLabel(localizedContext)
        } else {
            formatUntilCompact(localizedContext, formattedEndTime)
        }
    }

    internal data class HyperIslandCardSubtitleParts(
        val prefix: String?,
        val timeTail: String,
    ) {
        val combinedText: String
            get() = if (prefix != null) "$prefix$timeTail" else timeTail
    }

    internal fun formatHyperIslandCardSubtitleParts(
        isItemSession: Boolean,
        isPendingCloseUndo: Boolean,
        checklistTitle: String?,
        previewItemTitle: String?,
        itemSubtitle: String?,
        checkedStatusLabel: String,
        untilCompactText: String,
    ): HyperIslandCardSubtitleParts {
        val cleanUntil = untilCompactText.trim()
        val prefix = if (isItemSession) {
            if (isPendingCloseUndo) {
                checkedStatusLabel.trim().takeIf { it.isNotEmpty() }
            } else {
                LiveChecklistVisualFormatter.compactChecklistTitle(itemSubtitle)
            }
        } else {
            val cleanChecklist = checklistTitle?.trim()?.takeIf { it.isNotEmpty() }
            val cleanPreview = previewItemTitle?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanChecklist != null && cleanPreview != null && cleanChecklist != cleanPreview) {
                LiveChecklistVisualFormatter.compactChecklistTitle(cleanChecklist)
            } else {
                null
            }
        }
        val timeTail = if (prefix != null && cleanUntil.isNotEmpty()) {
            " · $cleanUntil"
        } else {
            cleanUntil
        }
        return HyperIslandCardSubtitleParts(
            prefix = prefix,
            timeTail = timeTail,
        )
    }

    fun formatHyperIslandCardSubtitleParts(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
        formattedEndTime: String,
    ): HyperIslandCardSubtitleParts {
        val untilCompact = formatTimeIndicatorCompact(localizedContext, snapshot, formattedEndTime)
        val checkedStatusLabel = if (snapshot.isItemSession && snapshot.isPendingCloseUndo) {
            formatItemStatusLabel(localizedContext, snapshot)
        } else {
            ""
        }
        return formatHyperIslandCardSubtitleParts(
            isItemSession = snapshot.isItemSession,
            isPendingCloseUndo = snapshot.isPendingCloseUndo,
            checklistTitle = snapshot.title,
            previewItemTitle = snapshot.resolvedPreviewItemTitle,
            itemSubtitle = snapshot.subtitle,
            checkedStatusLabel = checkedStatusLabel,
            untilCompactText = untilCompact,
        )
    }

    fun formatChecklistProgressContent(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
        formattedEndTime: String,
    ): String {
        if (snapshot.safeTotalCount <= 0) {
            return if (snapshot.isAlwaysOn) {
                formatAlwaysOnLabel(localizedContext)
            } else {
                localizedContext.getString(
                    R.string.live_session_content_empty_until,
                    formattedEndTime,
                )
            }
        }
        val untilCompact = formatTimeIndicatorCompact(localizedContext, snapshot, formattedEndTime)
        val stepIndicator = if (snapshot.safeUncheckedCount > 0) {
            val oneBasedIndex = (snapshot.previewIndex + 1).coerceIn(1, snapshot.safeUncheckedCount)
            localizedContext.getString(
                R.string.live_checklist_step_indicator,
                oneBasedIndex,
                snapshot.safeUncheckedCount,
            )
        } else {
            null
        }
        val compactTitle = snapshot.title.trim().takeIf { title ->
            val previewTitle = snapshot.resolvedPreviewItemTitle?.trim()
            previewTitle != null && title.isNotEmpty() && title != previewTitle
        }
        return LiveChecklistVisualFormatter.formatChecklistProgressLine(
            style = snapshot.progressBarStyle,
            checkedCount = snapshot.safeCheckedCount,
            totalCount = snapshot.safeTotalCount,
            previewIndex = snapshot.previewIndex,
            uncheckedCount = snapshot.safeUncheckedCount,
            stepIndicatorText = stepIndicator,
            untilCompactText = untilCompact,
            checklistTitle = compactTitle,
        )
    }

    fun formatChecklistNextActionLabel(
        localizedContext: Context,
    ): String {
        return localizedContext.getString(R.string.status_checked)
    }

    fun formatPrevItemActionLabel(
        localizedContext: Context,
    ): String {
        return localizedContext.getString(R.string.live_action_prev_item)
    }

    fun formatNextItemActionLabel(
        localizedContext: Context,
    ): String {
        return localizedContext.getString(R.string.live_action_next_item)
    }

    fun formatExtend30mActionLabel(
        localizedContext: Context,
    ): String {
        return localizedContext.getString(R.string.live_action_extend_30m)
    }

    internal fun formatStandardChecklistNextActionLabel(
        actionLabel: String,
        nextItemTitle: String?,
        maxTitleChars: Int = STANDARD_NEXT_ACTION_MAX_TITLE_CHARS,
    ): String? {
        val cleanAction = actionLabel.trim().takeIf { it.isNotEmpty() } ?: return null
        val cleanTitle = nextItemTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val boundedTitle = if (cleanTitle.length > maxTitleChars && maxTitleChars > 1) {
            cleanTitle.take(maxTitleChars - 1) + "…"
        } else {
            cleanTitle
        }
        return "$cleanAction · $boundedTitle"
    }

    fun formatStandardChecklistNextActionLabel(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): String? {
        if (snapshot.isItemSession) return null
        if (snapshot.resolvedPreviewItemId == null) return null
        return formatStandardChecklistNextActionLabel(
            actionLabel = formatChecklistNextActionLabel(localizedContext),
            nextItemTitle = snapshot.resolvedPreviewItemTitle,
        )
    }

    private const val STANDARD_NEXT_ACTION_MAX_TITLE_CHARS = 16
}
