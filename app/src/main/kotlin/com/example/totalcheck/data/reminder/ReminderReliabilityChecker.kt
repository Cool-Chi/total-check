package com.example.totalcheck.data.reminder

import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

enum class ReliabilityIssue {
    NOTIFICATIONS,
    EXACT_ALARM,
    BATTERY_OPTIMIZATION,
}

data class ReminderReliabilityStatus(
    val notificationsEnabled: Boolean,
    val exactAlarmAllowed: Boolean,
    val supportsExactAlarmSetting: Boolean,
    val ignoringBatteryOptimizations: Boolean,
    val isXiaomiFamilyDevice: Boolean,
    val supportsPromotedNotificationsApi: Boolean = false,
    val canPostPromotedNotifications: Boolean = false,
) {
    val hasAnyIssue: Boolean
        get() = !notificationsEnabled || !exactAlarmAllowed || !ignoringBatteryOptimizations

    fun hasIssueForMode(isAutoRestoreMode: Boolean): Boolean {
        return if (isAutoRestoreMode) {
            !exactAlarmAllowed || !ignoringBatteryOptimizations
        } else {
            hasAnyIssue
        }
    }

    fun primaryMissingIssue(isAutoRestoreMode: Boolean): ReliabilityIssue? {
        return when {
            !isAutoRestoreMode && !notificationsEnabled -> ReliabilityIssue.NOTIFICATIONS
            !exactAlarmAllowed -> ReliabilityIssue.EXACT_ALARM
            !ignoringBatteryOptimizations -> ReliabilityIssue.BATTERY_OPTIMIZATION
            else -> null
        }
    }

    fun missingIssueCount(isAutoRestoreMode: Boolean): Int {
        var count = 0
        if (!isAutoRestoreMode && !notificationsEnabled) count++
        if (!exactAlarmAllowed) count++
        if (!ignoringBatteryOptimizations) count++
        return count
    }
}

object ReminderReliabilityChecker {

    fun inspect(context: Context): ReminderReliabilityStatus {
        val appContext = context.applicationContext
        val notificationsEnabled = NotificationHelper.hasNotificationPermission(appContext)
        val supportsExactAlarmSetting = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val exactAlarmAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            alarmManager?.canScheduleExactAlarms() == true
        } else {
            true
        }
        val ignoringBatteryOptimizations = runCatching {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: true
        }.getOrDefault(true)

        val supportsPromotedNotificationsApi = Build.VERSION.SDK_INT >= API_LEVEL_ANDROID_16
        val canPostPromotedNotifications = if (supportsPromotedNotificationsApi) {
            runCatching {
                val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                manager?.canPostPromotedNotifications() == true
            }.getOrDefault(false)
        } else {
            false
        }

        return ReminderReliabilityStatus(
            notificationsEnabled = notificationsEnabled,
            exactAlarmAllowed = exactAlarmAllowed,
            supportsExactAlarmSetting = supportsExactAlarmSetting,
            ignoringBatteryOptimizations = ignoringBatteryOptimizations,
            isXiaomiFamilyDevice = isXiaomiOrHyperOsDevice(),
            supportsPromotedNotificationsApi = supportsPromotedNotificationsApi,
            canPostPromotedNotifications = canPostPromotedNotifications,
        )
    }

    fun isXiaomiOrHyperOsDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase(Locale.US)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.US)
        val fingerprint = Build.FINGERPRINT.orEmpty().lowercase(Locale.US)
        val tokens = listOf("xiaomi", "redmi", "poco", "blackshark")
        return tokens.any { token ->
            manufacturer.contains(token) || brand.contains(token) || fingerprint.contains(token)
        }
    }

    fun openSettingsForIssue(context: Context, issue: ReliabilityIssue) {
        when (issue) {
            ReliabilityIssue.NOTIFICATIONS -> openNotificationSettings(context)
            ReliabilityIssue.EXACT_ALARM -> openExactAlarmSettings(context)
            ReliabilityIssue.BATTERY_OPTIMIZATION -> openBatteryOptimizationSettings(context)
        }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        if (!launchSafely(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
            if (launchSafely(context, intent)) {
                return
            }
        }
        openAppDetailsSettings(context)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        if (!launchSafely(context, intent)) {
            openAppDetailsSettings(context)
        }
    }

    fun openPromotedNotificationSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= API_LEVEL_ANDROID_16) {
            val promotedIntent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            if (launchSafely(context, promotedIntent)) {
                return true
            }
        }
        val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        if (launchSafely(context, notifIntent)) {
            return true
        }
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        return launchSafely(context, detailsIntent)
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        launchSafely(context, intent)
    }

    private fun launchSafely(context: Context, intent: Intent): Boolean {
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

    private const val API_LEVEL_ANDROID_16 = 36
}
