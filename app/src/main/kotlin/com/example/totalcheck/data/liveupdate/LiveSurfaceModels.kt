package com.example.totalcheck.data.liveupdate

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.preferences.AppLanguageManager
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
) {
    val isItemSession: Boolean
        get() = itemId != null && itemId > 0L

    val notificationId: Int
        get() = liveSessionNotificationId(checklistId = checklistId, itemId = itemId)

    val safeTotalCount: Int
        get() = totalCount.coerceAtLeast(0)

    val safeCheckedCount: Int
        get() = if (safeTotalCount == 0) 0 else checkedCount.coerceIn(0, safeTotalCount)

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
        val nextItemId = snapshot.nextUncheckedItemId?.takeIf { it > 0L } ?: return null
        if (snapshot.nextUncheckedItemTitle.isNullOrBlank()) return null

        val appContext = context.applicationContext
        val intent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_LIVE_CHECKLIST_MARK_ITEM
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, snapshot.checklistId)
            putExtra(LiveNotificationActionReceiver.EXTRA_ITEM_ID, nextItemId)
            data = Uri.parse(
                "totalcheck://live_session/checklist/mark_item/${snapshot.checklistId}/$nextItemId",
            )
        }
        return PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(
                PendingIntentRequestCodes.KIND_LIVE_CHECKLIST_MARK_ITEM,
                nextItemId,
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
            val untilShort = formatUntilShort(localizedContext, formattedEndTime)
            val checkedStatusLabel = if (snapshot.isPendingCloseUndo) {
                formatItemStatusLabel(localizedContext, snapshot)
            } else {
                ""
            }
            return formatItemBodyText(
                isPendingCloseUndo = snapshot.isPendingCloseUndo,
                subtitle = snapshot.subtitle,
                checkedStatusLabel = checkedStatusLabel,
                untilShort = untilShort,
            )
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

    fun formatChecklistNextItemHintText(
        localizedContext: Context,
        snapshot: LiveSessionRenderSnapshot,
    ): String? {
        if (snapshot.isItemSession) return null
        if (snapshot.nextUncheckedItemId == null || snapshot.nextUncheckedItemId <= 0L) return null
        val cleanTitle = snapshot.nextUncheckedItemTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        return localizedContext.getString(R.string.live_session_next_item_hint, cleanTitle)
    }

    fun formatChecklistNextActionLabel(
        localizedContext: Context,
    ): String {
        return localizedContext.getString(R.string.status_checked)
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
        if (snapshot.nextUncheckedItemId == null || snapshot.nextUncheckedItemId <= 0L) return null
        return formatStandardChecklistNextActionLabel(
            actionLabel = formatChecklistNextActionLabel(localizedContext),
            nextItemTitle = snapshot.nextUncheckedItemTitle,
        )
    }

    private const val STANDARD_NEXT_ACTION_MAX_TITLE_CHARS = 16
}
