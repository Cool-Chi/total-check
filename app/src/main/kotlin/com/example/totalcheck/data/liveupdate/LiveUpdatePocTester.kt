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
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.reminder.ReminderReliabilityChecker
import io.github.d4viddf.hyperisland_kit.HyperAction
import io.github.d4viddf.hyperisland_kit.HyperIslandNotification
import io.github.d4viddf.hyperisland_kit.HyperPicture
import io.github.d4viddf.hyperisland_kit.models.TimerInfo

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
    const val NOTIFICATION_ID_HINT_INFO_EXP = 0x21000003
    const val NOTIFICATION_ID_CUSTOM_EXPAND_EXP = 0x21000004
    const val NOTIFICATION_ID_TOP_LEVEL_ACTION_EXP = 0x21000005
    const val NOTIFICATION_ID_PROGRESS_BAR_3BTN_EXP = 0x21000006
    const val NOTIFICATION_ID_STEP_PROGRESS_TIMER_EXP = 0x21000007
    const val TOTAL_STEPS = 3

    private const val API_LEVEL_ANDROID_16 = 36
    private const val PROGRESS_SEGMENT_UNITS = 100
    private const val HYPER_ISLAND_PIC_KEY = "pic.totalcheck.poc"
    private const val HYPER_ISLAND_POC_DOT_PIC_KEY = "pic.totalcheck.poc_dot"
    private const val HYPER_ISLAND_HINT_ACTION_KEY = "act.totalcheck.poc_hint"
    private const val HYPER_ISLAND_TOP_ACTION_KEY = "act.totalcheck.poc_top_action"
    private const val HYPER_ISLAND_POC_F_DONE_KEY = "act.totalcheck.poc_f_done"
    private const val HYPER_ISLAND_POC_F_PREV_KEY = "act.totalcheck.poc_f_prev"
    private const val HYPER_ISLAND_POC_F_EXTEND_KEY = "act.totalcheck.poc_f_extend"
    private const val HYPER_ISLAND_POC_F_NEXT_KEY = "act.totalcheck.poc_f_next"
    private const val HYPER_ISLAND_POC_G_DONE_KEY = "act.totalcheck.poc_g_done"
    private const val HYPER_ISLAND_POC_G_HINT_KEY = "act.totalcheck.poc_g_hint"
    private const val HYPER_ISLAND_ACCENT_HEX = "#38BDF8"
    private const val HYPER_ISLAND_TOP_ACTION_BG_HEX = "#2563EB"
    private const val HYPER_ISLAND_SPECIAL_BG_HEX = "#33FFFFFF"
    private const val HYPER_ISLAND_SPECIAL_TITLE_HEX = "#F2F4F7"
    private const val HYPER_ISLAND_EXP_F_BLUE_ARGB: Int = 0xFF3B82F6.toInt()
    private const val HYPER_ISLAND_EXP_F_BLUE_HEX = "#3B82F6"
    private const val HYPER_ISLAND_EXP_F_BLUE_END_HEX = "#60A5FA"
    private const val HYPER_ISLAND_EXP_G_AMBER_ARGB: Int = 0xFFF59E0B.toInt()
    private const val HYPER_ISLAND_EXP_G_AMBER_HEX = "#F59E0B"
    private const val HYPER_ISLAND_EXP_G_COUNTDOWN_MS = 25L * 60_000L
    private const val ACTION_INTENT_TYPE_ACTIVITY = 1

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
        val progressPercent = ((normalizedStep * 100) / TOTAL_STEPS).coerceIn(1, 100)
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
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = stepText,
                    progress = progressPercent,
                    color = HYPER_ISLAND_ACCENT_HEX
                )
                .setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = progressPercent,
                    color = HYPER_ISLAND_ACCENT_HEX,
                    isCCW = false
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

    fun postHintInfoExperiment(context: Context): LiveUpdatePocOutcome {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val isSupported = runCatching {
            HyperIslandNotification.isSupported(appContext)
        }.getOrDefault(false)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val title = localizedContext.getString(R.string.live_diag_notif_hyper_title, "HintInfo")
        val body = localizedContext.getString(R.string.live_diag_title)
        val actionTitle = localizedContext.getString(R.string.status_checked)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_HINT_INFO_EXP)

        return runCatching {
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
            val hintAction = HyperAction(
                key = HYPER_ISLAND_HINT_ACTION_KEY,
                title = actionTitle,
                pendingIntent = contentIntent,
                actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
            )
            val hyperIslandBuilder = HyperIslandNotification.Builder(appContext, CHANNEL_ID, title)
                .addHiddenAction(hintAction)
                .setBaseInfo(
                    title = title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )
                .setHintInfo(
                    title = actionTitle,
                    actionKey = hintAction.key,
                )
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = actionTitle,
                    progress = 50,
                    color = HYPER_ISLAND_ACCENT_HEX,
                )
                .setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = 50,
                    color = HYPER_ISLAND_ACCENT_HEX,
                    isCCW = false,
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
                .setContentIntent(contentIntent)
                .addAction(0, actionTitle, contentIntent)
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder
                    },
                )
                .build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(NOTIFICATION_ID_HINT_INFO_EXP, notification)
                LiveUpdatePocOutcome(
                    isSuccess = true,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                )
            } catch (error: SecurityException) {
                LiveUpdatePocOutcome(
                    isSuccess = false,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                    errorDetail = formatThrowable(error),
                )
            }
        }.getOrElse { error ->
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun postCustomExpandRemoteViewExperiment(context: Context): LiveUpdatePocOutcome {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val isSupported = runCatching {
            HyperIslandNotification.isSupported(appContext)
        }.getOrDefault(false)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val title = localizedContext.getString(R.string.live_diag_notif_hyper_title, "CustomExpand")
        val body = localizedContext.getString(R.string.live_diag_title)
        val actionTitle = localizedContext.getString(R.string.status_checked)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_CUSTOM_EXPAND_EXP)

        return runCatching {
            val remoteViews = RemoteViews(appContext.packageName, R.layout.live_poc_custom_expand).apply {
                setTextViewText(R.id.poc_expand_title, title)
                setTextViewText(R.id.poc_expand_action_btn, actionTitle)
                setOnClickPendingIntent(R.id.poc_expand_action_btn, contentIntent)
            }
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
            val hyperIslandBuilder = HyperIslandNotification.Builder(appContext, CHANNEL_ID, title)
                .setBaseInfo(
                    title = title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = actionTitle,
                    progress = 50,
                    color = HYPER_ISLAND_ACCENT_HEX,
                )
                .setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = 50,
                    color = HYPER_ISLAND_ACCENT_HEX,
                    isCCW = false,
                )
                .setCustomIslandExpandRemoteView(remoteViews)
                .addPicture(appPicture)

            val resourceBundle = hyperIslandBuilder.buildResourceBundle()
            val customExtras = hyperIslandBuilder.buildCustomExtras()
            val jsonParam = hyperIslandBuilder.buildJsonParam()

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent)
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder.extras.putAll(customExtras)
                        notifBuilder
                    },
                )
                .build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(NOTIFICATION_ID_CUSTOM_EXPAND_EXP, notification)
                LiveUpdatePocOutcome(
                    isSuccess = true,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                )
            } catch (error: SecurityException) {
                LiveUpdatePocOutcome(
                    isSuccess = false,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                    errorDetail = formatThrowable(error),
                )
            }
        }.getOrElse { error ->
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun postTopLevelActionExperiment(context: Context): LiveUpdatePocOutcome {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val isSupported = runCatching {
            HyperIslandNotification.isSupported(appContext)
        }.getOrDefault(false)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val title = localizedContext.getString(R.string.live_diag_notif_hyper_title, "TopAction")
        val body = localizedContext.getString(R.string.live_diag_title)
        val actionTitle = localizedContext.getString(R.string.status_checked)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_TOP_LEVEL_ACTION_EXP)

        return runCatching {
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
            val topAction = HyperAction(
                key = HYPER_ISLAND_TOP_ACTION_KEY,
                title = actionTitle,
                context = appContext,
                drawableRes = R.drawable.ic_notification_bell,
                pendingIntent = contentIntent,
                actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                actionBgColor = HYPER_ISLAND_TOP_ACTION_BG_HEX,
            )
            val hyperIslandBuilder = HyperIslandNotification.Builder(appContext, CHANNEL_ID, title)
                .setBaseInfo(
                    title = title,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                )
                .addAction(topAction)
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = "",
                    progress = 0,
                    color = HYPER_ISLAND_ACCENT_HEX,
                )
                .setSmallIsland(HYPER_ISLAND_PIC_KEY)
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
                .setContentIntent(contentIntent)
                .addAction(0, actionTitle, contentIntent)
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder
                    },
                )
                .build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(NOTIFICATION_ID_TOP_LEVEL_ACTION_EXP, notification)
                LiveUpdatePocOutcome(
                    isSuccess = true,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                )
            } catch (error: SecurityException) {
                LiveUpdatePocOutcome(
                    isSuccess = false,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                    errorDetail = formatThrowable(error),
                )
            }
        }.getOrElse { error ->
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun postProgressBarThreeButtonsExperiment(context: Context): LiveUpdatePocOutcome {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val isSupported = runCatching {
            HyperIslandNotification.isSupported(appContext)
        }.getOrDefault(false)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val title = localizedContext.getString(R.string.live_diag_poc_f_title)
        val specialTitle = localizedContext.getString(R.string.live_diag_poc_exp_checklist_tag)
        val body = localizedContext.getString(R.string.live_diag_poc_f_content)
        val actionTitle = localizedContext.getString(R.string.status_checked)
        val prevLabel = localizedContext.getString(R.string.live_diag_poc_f_btn_prev)
        val extendLabel = localizedContext.getString(R.string.live_diag_poc_f_btn_extend)
        val nextLabel = localizedContext.getString(R.string.live_diag_poc_f_btn_next)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_PROGRESS_BAR_3BTN_EXP)

        return runCatching {
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
            val dotBitmap = EmojiIconRenderer.createProgressForwardDotBitmap(HYPER_ISLAND_EXP_F_BLUE_ARGB)
            val circleStyle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
                accentArgb = HYPER_ISLAND_EXP_F_BLUE_ARGB,
                isPendingCloseUndo = false,
            )
            val checkBitmap = EmojiIconRenderer.renderCheckIconBitmap(
                strokeColorArgb = circleStyle.iconStrokeArgb,
                backgroundColorArgb = circleStyle.circleFillArgb,
                borderColorArgb = circleStyle.circleBorderArgb,
            )
            val capsuleColors = HyperIslandLiveRenderer.resolveItemActionColors(
                accentArgb = HYPER_ISLAND_EXP_F_BLUE_ARGB,
                isPendingCloseUndo = true,
            )

            val prevBtn = HyperAction(
                key = HYPER_ISLAND_POC_F_PREV_KEY,
                title = prevLabel,
                pendingIntent = contentIntent,
                actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                bgColor = capsuleColors.bgColor,
                bgColorDark = capsuleColors.bgColorDark,
                titleColor = capsuleColors.titleColor,
                titleColorDark = capsuleColors.titleColorDark,
            )
            val extendBtn = HyperAction(
                key = HYPER_ISLAND_POC_F_EXTEND_KEY,
                title = extendLabel,
                pendingIntent = contentIntent,
                actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                bgColor = capsuleColors.bgColor,
                bgColorDark = capsuleColors.bgColorDark,
                titleColor = capsuleColors.titleColor,
                titleColorDark = capsuleColors.titleColorDark,
            )
            val nextBtn = HyperAction(
                key = HYPER_ISLAND_POC_F_NEXT_KEY,
                title = nextLabel,
                pendingIntent = contentIntent,
                actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                bgColor = capsuleColors.bgColor,
                bgColorDark = capsuleColors.bgColorDark,
                titleColor = capsuleColors.titleColor,
                titleColorDark = capsuleColors.titleColorDark,
            )

            val hyperIslandBuilder = HyperIslandNotification.Builder(appContext, CHANNEL_ID, title)
                .addHiddenAction(prevBtn)
                .addHiddenAction(extendBtn)
                .addHiddenAction(nextBtn)
                .setBaseInfo(
                    title = title,
                    specialTitle = specialTitle,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    colorSpecialBg = HYPER_ISLAND_SPECIAL_BG_HEX,
                    colorSpecialTitle = HYPER_ISLAND_SPECIAL_TITLE_HEX,
                )
                .setProgressBar(
                    progress = 40,
                    color = HYPER_ISLAND_EXP_F_BLUE_HEX,
                    colorEnd = HYPER_ISLAND_EXP_F_BLUE_END_HEX,
                    picForwardKey = if (dotBitmap != null) HYPER_ISLAND_POC_DOT_PIC_KEY else null,
                )
                .setTextButtons(prevBtn, extendBtn, nextBtn)
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = "2/5",
                    progress = 40,
                    color = HYPER_ISLAND_EXP_F_BLUE_HEX,
                )
                .setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = 40,
                    color = HYPER_ISLAND_EXP_F_BLUE_HEX,
                    isCCW = false,
                )
                .addPicture(appPicture)

            if (dotBitmap != null) {
                hyperIslandBuilder.addPicture(HyperPicture(HYPER_ISLAND_POC_DOT_PIC_KEY, dotBitmap))
            }
            if (checkBitmap != null) {
                val doneCircleAction = HyperAction(
                    key = HYPER_ISLAND_POC_F_DONE_KEY,
                    title = actionTitle,
                    bitmap = checkBitmap,
                    pendingIntent = contentIntent,
                    actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                    actionBgColor = circleStyle.actionBgColorHex,
                )
                hyperIslandBuilder.addAction(doneCircleAction)
            }

            val resourceBundle = hyperIslandBuilder.buildResourceBundle()
            val jsonParam = hyperIslandBuilder.buildJsonParam()

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText(specialTitle)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(5, 2, false)
                .setContentIntent(contentIntent)
                .addAction(0, prevLabel, contentIntent)
                .addAction(0, extendLabel, contentIntent)
                .addAction(0, nextLabel, contentIntent)
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder
                    },
                )
                .build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(NOTIFICATION_ID_PROGRESS_BAR_3BTN_EXP, notification)
                LiveUpdatePocOutcome(
                    isSuccess = true,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                )
            } catch (error: SecurityException) {
                LiveUpdatePocOutcome(
                    isSuccess = false,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                    errorDetail = formatThrowable(error),
                )
            }
        }.getOrElse { error ->
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun postStepProgressTimerExperiment(context: Context): LiveUpdatePocOutcome {
        val appContext = context.applicationContext
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val isSupported = runCatching {
            HyperIslandNotification.isSupported(appContext)
        }.getOrDefault(false)

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = localizedContext.getString(R.string.live_diag_error_permission_missing),
            )
        }

        ensureChannel(appContext)
        val title = localizedContext.getString(R.string.live_diag_poc_g_title)
        val specialTitle = localizedContext.getString(R.string.live_diag_poc_exp_checklist_tag)
        val body = localizedContext.getString(R.string.live_diag_poc_g_content)
        val timerFrontText = localizedContext.getString(R.string.live_diag_poc_g_timer_front)
        val timerMainText = localizedContext.getString(R.string.live_diag_poc_g_timer_main)
        val actionTitle = localizedContext.getString(R.string.status_checked)
        val contentIntent = buildOpenAppPendingIntent(appContext, NOTIFICATION_ID_STEP_PROGRESS_TIMER_EXP)
        val now = System.currentTimeMillis()
        val endAt = now + HYPER_ISLAND_EXP_G_COUNTDOWN_MS

        return runCatching {
            val appPicture = HyperPicture(
                HYPER_ISLAND_PIC_KEY,
                appContext,
                R.drawable.ic_notification_bell,
            )
            val circleStyle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
                accentArgb = HYPER_ISLAND_EXP_G_AMBER_ARGB,
                isPendingCloseUndo = false,
            )
            val checkBitmap = EmojiIconRenderer.renderCheckIconBitmap(
                strokeColorArgb = circleStyle.iconStrokeArgb,
                backgroundColorArgb = circleStyle.circleFillArgb,
                borderColorArgb = circleStyle.circleBorderArgb,
            )
            val hintAction = if (checkBitmap != null) {
                HyperAction(
                    key = HYPER_ISLAND_POC_G_HINT_KEY,
                    title = actionTitle,
                    bitmap = checkBitmap,
                    pendingIntent = contentIntent,
                    actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                    actionBgColor = circleStyle.actionBgColorHex,
                )
            } else {
                val hintColors = HyperIslandLiveRenderer.resolveItemActionColors(
                    accentArgb = HYPER_ISLAND_EXP_G_AMBER_ARGB,
                    isPendingCloseUndo = false,
                )
                HyperAction(
                    key = HYPER_ISLAND_POC_G_HINT_KEY,
                    title = actionTitle,
                    pendingIntent = contentIntent,
                    actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                    bgColor = hintColors.bgColor,
                    bgColorDark = hintColors.bgColorDark,
                    titleColor = hintColors.titleColor,
                    titleColorDark = hintColors.titleColorDark,
                )
            }

            val hyperIslandBuilder = HyperIslandNotification.Builder(appContext, CHANNEL_ID, title)
                .addHiddenAction(hintAction)
                .setBaseInfo(
                    title = title,
                    specialTitle = specialTitle,
                    content = body,
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    colorSpecialBg = HYPER_ISLAND_SPECIAL_BG_HEX,
                    colorSpecialTitle = HYPER_ISLAND_SPECIAL_TITLE_HEX,
                )
                .setStepProgress(
                    currentStep = 2,
                    totalStep = 4,
                    activeColor = HYPER_ISLAND_EXP_G_AMBER_HEX,
                )
                .setHintTimer(
                    frontText1 = timerFrontText,
                    mainText1 = timerMainText,
                    timer = TimerInfo(
                        timerType = -1,
                        timerWhen = endAt,
                        timerTotal = now,
                        timerSystemCurrent = now,
                    ),
                    action = hintAction,
                )
                .setBigIslandProgressCircle(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    title = "2/4",
                    progress = 50,
                    color = HYPER_ISLAND_EXP_G_AMBER_HEX,
                )
                .setSmallIslandCircularProgress(
                    pictureKey = HYPER_ISLAND_PIC_KEY,
                    progress = 50,
                    color = HYPER_ISLAND_EXP_G_AMBER_HEX,
                    isCCW = false,
                )
                .addPicture(appPicture)

            if (checkBitmap != null) {
                val doneCircleAction = HyperAction(
                    key = HYPER_ISLAND_POC_G_DONE_KEY,
                    title = actionTitle,
                    bitmap = checkBitmap,
                    pendingIntent = contentIntent,
                    actionIntentType = ACTION_INTENT_TYPE_ACTIVITY,
                    actionBgColor = circleStyle.actionBgColorHex,
                )
                hyperIslandBuilder.addAction(doneCircleAction)
            }

            val resourceBundle = hyperIslandBuilder.buildResourceBundle()
            val jsonParam = hyperIslandBuilder.buildJsonParam()

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText(specialTitle)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(endAt)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setProgress(4, 2, false)
                .setContentIntent(contentIntent)
                .addAction(0, actionTitle, contentIntent)
                .extend(
                    NotificationCompat.Extender { notifBuilder ->
                        notifBuilder.extras.putString("miui.focus.param", jsonParam)
                        notifBuilder.extras.putAll(resourceBundle)
                        notifBuilder
                    },
                )
                .build()

            try {
                NotificationManagerCompat.from(appContext)
                    .notify(NOTIFICATION_ID_STEP_PROGRESS_TIMER_EXP, notification)
                LiveUpdatePocOutcome(
                    isSuccess = true,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                )
            } catch (error: SecurityException) {
                LiveUpdatePocOutcome(
                    isSuccess = false,
                    step = 1,
                    totalSteps = 1,
                    hyperIslandSupported = isSupported,
                    errorDetail = formatThrowable(error),
                )
            }
        }.getOrElse { error ->
            LiveUpdatePocOutcome(
                isSuccess = false,
                step = 1,
                totalSteps = 1,
                hyperIslandSupported = isSupported,
                errorDetail = formatThrowable(error),
            )
        }
    }

    fun clearPocNotifications(context: Context) {
        val manager = NotificationManagerCompat.from(context.applicationContext)
        runCatching { manager.cancel(NOTIFICATION_ID_ANDROID_16) }
        runCatching { manager.cancel(NOTIFICATION_ID_HYPER_ISLAND) }
        runCatching { manager.cancel(NOTIFICATION_ID_HINT_INFO_EXP) }
        runCatching { manager.cancel(NOTIFICATION_ID_CUSTOM_EXPAND_EXP) }
        runCatching { manager.cancel(NOTIFICATION_ID_TOP_LEVEL_ACTION_EXP) }
        runCatching { manager.cancel(NOTIFICATION_ID_PROGRESS_BAR_3BTN_EXP) }
        runCatching { manager.cancel(NOTIFICATION_ID_STEP_PROGRESS_TIMER_EXP) }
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
