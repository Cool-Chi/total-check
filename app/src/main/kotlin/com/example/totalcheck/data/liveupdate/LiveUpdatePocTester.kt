package com.example.totalcheck.data.liveupdate

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.reminder.ReminderReliabilityChecker
import io.github.d4viddf.hyperisland_kit.HyperIslandNotification
import io.github.d4viddf.hyperisland_kit.HyperPicture
import io.github.d4viddf.hyperisland_kit.models.ImageTextInfoLeft
import io.github.d4viddf.hyperisland_kit.models.ImageTextInfoRight
import io.github.d4viddf.hyperisland_kit.models.PicInfo
import io.github.d4viddf.hyperisland_kit.models.TextInfo

/**
 * 裝置於 Live Update / 超級島 PoC 階段之即時環境能力快照（純 Kotlin 資料類別，無 Compose 依賴）。
 */
data class LiveUpdateEnvironmentSnapshot(
    val sdkInt: Int,
    val supportsPromotedNotificationsApi: Boolean,
    val isXiaomiOrHyperOs: Boolean,
    val hasNotificationPermission: Boolean,
    val canPostPromotedNotifications: Boolean,
)

enum class LiveUpdateSettingsTarget {
    PROMOTION_SETTINGS,
    APP_NOTIFICATION_SETTINGS,
    APP_DETAILS_SETTINGS,
    FAILED,
}

data class LiveUpdatePocOutcome(
    val isSuccess: Boolean,
    val step: Int,
    val totalSteps: Int,
    val hyperIslandSupported: Boolean? = null,
    val usedNativeApi36Path: Boolean = false,
    val errorDetail: String? = null,
)

/**
 * Phase 0：Android 16 原生 Live Update 與 HyperIsland Kit 雙通道 PoC 測試引擎。
 * 嚴格隔離於獨立測試頻道（totalcheck_live_poc_channel）與高區段通知 ID，絕不干擾正式提醒頻道與排程。
 */
object LiveUpdatePocTester {

    const val CHANNEL_ID = "totalcheck_live_poc_channel"
    const val NOTIFICATION_ID_ANDROID_16 = 0x200000F1
    const val NOTIFICATION_ID_HYPER_ISLAND = 0x200000F2
    const val TOTAL_STEPS = 3

    private const val API_LEVEL_ANDROID_16 = 36
    private const val PROGRESS_SEGMENT_UNITS = 100
    private const val HYPER_ISLAND_PIC_KEY = "pic.totalcheck.poc"

    fun nextStep(currentStep: Int): Int {
        return if (currentStep !in 1..TOTAL_STEPS) 1 else (currentStep % TOTAL_STEPS) + 1
    }

    fun ensureChannel(context: Context) {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channel = NotificationChannel(
            CHANNEL_ID,
            localizedContext.getString(R.string.notif_channel_live_poc_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = localizedContext.getString(R.string.notif_channel_live_poc_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun inspectEnvironment(context: Context): LiveUpdateEnvironmentSnapshot {
        val appContext = context.applicationContext
        val sdkInt = Build.VERSION.SDK_INT
        val supportsPromotedApi = sdkInt >= API_LEVEL_ANDROID_16
        val hasNotifPermission = NotificationHelper.hasNotificationPermission(appContext)
        val canPostPromoted = if (Build.VERSION.SDK_INT >= API_LEVEL_ANDROID_16) {
            runCatching {
                val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                manager?.canPostPromotedNotifications() == true
            }.getOrDefault(false)
        } else {
            false
        }

        return LiveUpdateEnvironmentSnapshot(
            sdkInt = sdkInt,
            supportsPromotedNotificationsApi = supportsPromotedApi,
            isXiaomiOrHyperOs = ReminderReliabilityChecker.isXiaomiOrHyperOsDevice(),
            hasNotificationPermission = hasNotifPermission,
            canPostPromotedNotifications = canPostPromoted,
        )
    }

    fun openPromotedNotificationSettings(context: Context): LiveUpdateSettingsTarget {
        if (Build.VERSION.SDK_INT >= API_LEVEL_ANDROID_16) {
            val promotedIntent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            if (launchActivitySafely(context, promotedIntent)) {
                return LiveUpdateSettingsTarget.PROMOTION_SETTINGS
            }
        }

        val notifSettingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        if (launchActivitySafely(context, notifSettingsIntent)) {
            return LiveUpdateSettingsTarget.APP_NOTIFICATION_SETTINGS
        }

        val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        if (launchActivitySafely(context, appDetailsIntent)) {
            return LiveUpdateSettingsTarget.APP_DETAILS_SETTINGS
        }

        return LiveUpdateSettingsTarget.FAILED
    }

    fun postAndroid16NativeTest(
        context: Context,
        step: Int = 1,
    ): LiveUpdatePocOutcome {
        val normalizedStep = step.coerceIn(1, TOTAL_STEPS)
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = normalizedStep,
                totalSteps = TOTAL_STEPS,
                usedNativeApi36Path = Build.VERSION.SDK_INT >= API_LEVEL_ANDROID_16,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val stepText = "$normalizedStep/$TOTAL_STEPS"
        val title = localizedContext.getString(R.string.live_diag_notif_native_title, stepText)
        val body = localizedContext.getString(R.string.live_diag_notif_native_body, normalizedStep, TOTAL_STEPS)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_ANDROID_16)

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)

        val usedApi36Path = Build.VERSION.SDK_INT >= API_LEVEL_ANDROID_16
        if (usedApi36Path) {
            val segments = List(TOTAL_STEPS) {
                NotificationCompat.ProgressStyle.Segment(PROGRESS_SEGMENT_UNITS)
            }
            val progressStyle = NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgressSegments(segments)
                .setProgress(normalizedStep * PROGRESS_SEGMENT_UNITS)

            builder
                .setRequestPromotedOngoing(true)
                .setShortCriticalText(stepText)
                .setStyle(progressStyle)
        } else {
            builder.setProgress(TOTAL_STEPS, normalizedStep, false)
        }

        return try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID_ANDROID_16, builder.build())
            LiveUpdatePocOutcome(
                isSuccess = true,
                step = normalizedStep,
                totalSteps = TOTAL_STEPS,
                usedNativeApi36Path = usedApi36Path,
            )
        } catch (error: SecurityException) {
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = normalizedStep,
                totalSteps = TOTAL_STEPS,
                usedNativeApi36Path = usedApi36Path,
                errorDetail = formatThrowable(error),
            )
        } catch (error: Throwable) {
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = normalizedStep,
                totalSteps = TOTAL_STEPS,
                usedNativeApi36Path = usedApi36Path,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun postHyperIslandKitTest(
        context: Context,
        step: Int = 1,
    ): LiveUpdatePocOutcome {
        val normalizedStep = step.coerceIn(1, TOTAL_STEPS)
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val isSupported = runCatching {
            HyperIslandNotification.isSupported(appContext)
        }.getOrDefault(false)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = normalizedStep,
                totalSteps = TOTAL_STEPS,
                hyperIslandSupported = isSupported,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val stepText = "$normalizedStep/$TOTAL_STEPS"
        val title = localizedContext.getString(R.string.live_diag_notif_hyper_title, stepText)
        val body = localizedContext.getString(R.string.live_diag_notif_hyper_body, normalizedStep, TOTAL_STEPS)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_HYPER_ISLAND)

        return runCatching {
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell
            )
            val hyperIslandBuilder = HyperIslandNotification.Builder(appContext, CHANNEL_ID, title)
                .setBaseInfo(
                    title = title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY
                )
                .setSmallIsland(HYPER_ISLAND_PIC_KEY)
                .setBigIslandInfo(
                    left = ImageTextInfoLeft(
                        type = 1,
                        picInfo = PicInfo(type = 1, pic = HYPER_ISLAND_PIC_KEY),
                    ),
                    right = ImageTextInfoRight(
                        type = 2,
                        textInfo = TextInfo(
                            title = stepText,
                            narrowFont = true,
                        ),
                    ),
                )
                .addPicture(appPicture)

            val resourceBundle = hyperIslandBuilder.buildResourceBundle()
            val jsonParam = hyperIslandBuilder.buildJsonParam()

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(TOTAL_STEPS, normalizedStep, false)
                .setContentIntent(contentIntent)
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder
                    }
                )
                .build()

            try {
                NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID_HYPER_ISLAND, notification)
                LiveUpdatePocOutcome(
                    isSuccess = true,
                    step = normalizedStep,
                    totalSteps = TOTAL_STEPS,
                    hyperIslandSupported = isSupported,
                )
            } catch (error: SecurityException) {
                LiveUpdatePocOutcome(
                    isSuccess = false,
                    step = normalizedStep,
                    totalSteps = TOTAL_STEPS,
                    hyperIslandSupported = isSupported,
                    errorDetail = formatThrowable(error),
                )
            }
        }.getOrElse { error ->
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = normalizedStep,
                totalSteps = TOTAL_STEPS,
                hyperIslandSupported = isSupported,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun clearPocNotifications(context: Context) {
        val manager = NotificationManagerCompat.from(context.applicationContext)
        runCatching { manager.cancel(NOTIFICATION_ID_ANDROID_16) }
        runCatching { manager.cancel(NOTIFICATION_ID_HYPER_ISLAND) }
    }

    private fun buildOpenAppPendingIntent(
        context: Context,
        notificationId: Int,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            data = Uri.parse("totalcheck://live_poc/open/$notificationId")
        }
        return PendingIntent.getActivity(
            context,
            PendingIntentRequestCodes.encode(PendingIntentRequestCodes.NOTIF_LIVE_UPDATE_POC, notificationId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun launchActivitySafely(context: Context, intent: Intent): Boolean {
        return try {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun formatThrowable(error: Throwable): String {
        val name = error::class.java.simpleName.ifBlank { "Exception" }
        val message = error.message?.trim().orEmpty()
        return if (message.isNotEmpty()) "$name: $message" else name
    }
}
