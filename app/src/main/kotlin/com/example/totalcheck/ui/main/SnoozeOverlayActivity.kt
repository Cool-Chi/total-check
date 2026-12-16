package com.example.totalcheck.ui.main

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.reminder.SnoozeOverlayContract
import com.example.totalcheck.ui.main.reminder.SnoozeOverlayContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SnoozeOverlayPayload(
    val notificationId: Int,
    val reminderId: Long,
    val checklistId: Long,
    val itemId: Long?,
    val onlyIfUnchecked: Boolean,
    val title: String,
) {
    val isValid: Boolean
        get() = checklistId > 0L || reminderId > 0L
}

/**
 * 獨立透明浮層 Activity：由通知欄「調時間 / Snooze…」直接透過 [android.app.PendingIntent.getActivity] 啟動
 * （遵守 Android 12+ Notification Trampoline 規範）。
 *
 * 隔離策略：
 * - `taskAffinity=""`、`excludeFromRecents="true"`、`noHistory="true"`、`launchMode="singleInstance"`
 *   確保絕不拉起 [com.example.totalcheck.MainActivity] 且不殘留於系統多工清單。
 * - 安全閉環：唯有在 [ReminderScheduler.scheduleSnooze] 成功完成排程後，才清除原通知並 `finish()`；
 *   點擊背景遮罩、系統返回鍵或垂直滑出取消時皆保留原通知不取消。
 */
class SnoozeOverlayActivity : ComponentActivity() {

    private var payloadState by mutableStateOf<SnoozeOverlayPayload?>(null)
    private var sessionId by mutableIntStateOf(0)
    private var sessionStartEpochMillis by mutableLongStateOf(System.currentTimeMillis())

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableSystemWindowTransitions()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val initialPayload = parsePayload(intent)
        if (!initialPayload.isValid) {
            finishWithoutTransition()
            return
        }
        payloadState = initialPayload
        sessionStartEpochMillis = System.currentTimeMillis()

        val prefsRepository = UserPreferencesRepository(applicationContext)

        setContent {
            val payload = payloadState ?: return@setContent
            val themeConfig by prefsRepository.themeConfig.collectAsStateWithLifecycle(initialValue = null)
            val appLanguage by prefsRepository.appLanguage.collectAsStateWithLifecycle(
                initialValue = AppLanguageManager.readCachedLanguage(applicationContext)
            )
            val hapticSettings by prefsRepository.hapticSettings.collectAsStateWithLifecycle(
                initialValue = HapticSettings()
            )
            val soundSettings by prefsRepository.soundSettings.collectAsStateWithLifecycle(
                initialValue = SoundSettings()
            )
            val currentTheme: ThemeConfig = themeConfig ?: return@setContent

            TotalCheckActivityRoot(
                activity = this,
                themeConfig = currentTheme,
                appLanguage = appLanguage,
                hapticSettings = hapticSettings,
                soundSettings = soundSettings,
                syncEdgeToEdgeOnThemeChange = true,
            ) {
                key(sessionId) {
                    SnoozeOverlayContent(
                        title = payload.title,
                        initialNowEpochMillis = sessionStartEpochMillis,
                        onCommitSnooze = { delayMinutes ->
                            commitSnoozeAndCancelNotification(payload, delayMinutes)
                        },
                        onFinished = {
                            finishWithoutTransition()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val updated = parsePayload(intent)
        if (!updated.isValid) {
            finishWithoutTransition()
            return
        }
        payloadState = updated
        sessionStartEpochMillis = System.currentTimeMillis()
        sessionId += 1
    }

    private suspend fun commitSnoozeAndCancelNotification(
        payload: SnoozeOverlayPayload,
        delayMinutes: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        val appContext = applicationContext
        val resolvedChecklistId = if (payload.checklistId > 0L) {
            payload.checklistId
        } else if (payload.reminderId > 0L) {
            runSuspendCatching {
                AppDatabase.getInstance(appContext).reminderDao()
                    .getReminderById(payload.reminderId)?.checklistId
            }.getOrNull() ?: -1L
        } else {
            -1L
        }

        if (resolvedChecklistId <= 0L) return@withContext false

        val scheduled = runCatching {
            ReminderScheduler.scheduleSnooze(
                context = appContext,
                reminderId = payload.reminderId,
                checklistId = resolvedChecklistId,
                itemId = payload.itemId,
                onlyIfUnchecked = payload.onlyIfUnchecked,
                delayMinutes = delayMinutes.coerceIn(1, 180)
            )
            true
        }.getOrDefault(false)

        if (scheduled && payload.notificationId > 0) {
            NotificationHelper.cancelNotificationById(appContext, payload.notificationId)
        }
        scheduled
    }

    private fun parsePayload(intent: Intent?): SnoozeOverlayPayload {
        if (intent == null) {
            return SnoozeOverlayPayload(-1, -1L, -1L, null, true, "")
        }
        val notificationId = intent.getIntExtra(SnoozeOverlayContract.EXTRA_NOTIFICATION_ID, -1)
        val reminderId = intent.getLongExtra(SnoozeOverlayContract.EXTRA_REMINDER_ID, -1L)
        val checklistId = intent.getLongExtra(SnoozeOverlayContract.EXTRA_CHECKLIST_ID, -1L)
        val itemId = intent.getLongExtra(SnoozeOverlayContract.EXTRA_ITEM_ID, -1L).takeIf { it > 0L }
        val onlyIfUnchecked = intent.getBooleanExtra(SnoozeOverlayContract.EXTRA_ONLY_IF_UNCHECKED, true)
        val title = intent.getStringExtra(SnoozeOverlayContract.EXTRA_TITLE).orEmpty().trim()
        return SnoozeOverlayPayload(
            notificationId = notificationId,
            reminderId = reminderId,
            checklistId = checklistId,
            itemId = itemId,
            onlyIfUnchecked = onlyIfUnchecked,
            title = title
        )
    }

    private fun disableSystemWindowTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishWithoutTransition() {
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
