package com.example.totalcheck.data.liveupdate

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.totalcheck.MainActivity
import com.example.totalcheck.R
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.NotificationHelper
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class QuickAddSyncOutcome(
    val isActive: Boolean,
    val boundChecklistId: Long?,
    val didFallbackChecklist: Boolean,
    val didAutoDisable: Boolean,
)

interface QuickAddDataSource {
    suspend fun getAllChecklistsWithProgress(): List<LiveChecklistProgress>
}

interface QuickAddSettingsStore {
    suspend fun readSettings(): QuickAddNotificationSettings
    suspend fun writeSettings(settings: QuickAddNotificationSettings)
}

interface QuickAddNotificationPoster {
    fun post(checklist: LiveChecklistProgress): Boolean
    fun cancel()
}

/**
 * 純 Kotlin 可測之軌道 B（選定清單常駐快速新增）同步引擎：
 * 負責目標清單失效回退、零清單安全關閉與單例常駐通知更新。
 */
class QuickAddNotificationEngine(
    private val dataSource: QuickAddDataSource,
    private val settingsStore: QuickAddSettingsStore,
    private val poster: QuickAddNotificationPoster,
    private val mutex: Mutex = Mutex(),
) {

    suspend fun syncNow(): QuickAddSyncOutcome = mutex.withLock {
        val settings = settingsStore.readSettings()
        if (!settings.enabled) {
            poster.cancel()
            return@withLock QuickAddSyncOutcome(
                isActive = false,
                boundChecklistId = null,
                didFallbackChecklist = false,
                didAutoDisable = false,
            )
        }

        val checklists = dataSource.getAllChecklistsWithProgress()
        if (checklists.isEmpty()) {
            settingsStore.writeSettings(
                QuickAddNotificationSettings(enabled = false, checklistId = -1L)
            )
            poster.cancel()
            return@withLock QuickAddSyncOutcome(
                isActive = false,
                boundChecklistId = null,
                didFallbackChecklist = false,
                didAutoDisable = true,
            )
        }

        val resolved = checklists.firstOrNull { it.checklistId == settings.checklistId }
            ?: checklists.first()
        val didFallback = resolved.checklistId != settings.checklistId
        if (didFallback) {
            settingsStore.writeSettings(
                QuickAddNotificationSettings(
                    enabled = true,
                    checklistId = resolved.checklistId,
                )
            )
        }

        val posted = runCatching { poster.post(resolved) }.getOrDefault(false)
        if (!posted) {
            poster.cancel()
        }
        QuickAddSyncOutcome(
            isActive = posted,
            boundChecklistId = resolved.checklistId,
            didFallbackChecklist = didFallback,
            didAutoDisable = false,
        )
    }
}

/**
 * 軌道 B（常駐快速新增通知）單例管理器，固定使用通知 ID 0x30000001。
 * 僅 RemoteInput 回覆動作使用 FLAG_MUTABLE，並強制綁定顯式 Receiver 與唯一 data URI。
 */
object QuickAddNotificationManager {

    const val NOTIFICATION_ID = QUICK_ADD_NOTIFICATION_ID
    const val KEY_QUICK_ADD_TEXT = "key_quick_add_text"
    const val SYNC_DEBOUNCE_MS = 45L

    private val managerMutex = Mutex()
    private val debounceLock = Any()
    private var debounceJob: Job? = null
    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    fun requestSyncDebounced(context: Context) {
        val appContext = context.applicationContext
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(SYNC_DEBOUNCE_MS)
                runSuspendCatching {
                    syncNow(appContext)
                }
            }
        }
    }

    suspend fun syncNow(context: Context): QuickAddSyncOutcome {
        cancelPendingDebounce()
        return createEngine(context).syncNow()
    }

    fun cancel(context: Context) {
        cancelPendingDebounce()
        runCatching {
            NotificationManagerCompat.from(context.applicationContext).cancel(NOTIFICATION_ID)
        }
    }

    private fun cancelPendingDebounce() {
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = null
        }
    }

    private fun createEngine(context: Context): QuickAddNotificationEngine {
        val appContext = context.applicationContext
        return QuickAddNotificationEngine(
            dataSource = AndroidQuickAddDataSource(appContext),
            settingsStore = AndroidQuickAddSettingsStore(appContext),
            poster = AndroidQuickAddNotificationPoster(appContext),
            mutex = managerMutex,
        )
    }
}

private class AndroidQuickAddDataSource(
    private val appContext: Context,
) : QuickAddDataSource {
    override suspend fun getAllChecklistsWithProgress(): List<LiveChecklistProgress> {
        val dao = AppDatabase.getInstance(appContext).checklistDao()
        val checklists = dao.getAllChecklists()
        if (checklists.isEmpty()) return emptyList()
        val activeItemsByChecklist = dao.getAllItems()
            .asSequence()
            .filterNot { it.isArchived }
            .groupBy { it.checklistId }

        return checklists.map { checklist ->
            val items = activeItemsByChecklist[checklist.id].orEmpty()
            LiveChecklistProgress(
                checklistId = checklist.id,
                title = checklist.name,
                checkedCount = items.count { it.isChecked },
                totalCount = items.size,
            )
        }
    }
}

private class AndroidQuickAddSettingsStore(
    private val appContext: Context,
) : QuickAddSettingsStore {
    private val prefsRepo = UserPreferencesRepository(appContext)

    override suspend fun readSettings(): QuickAddNotificationSettings =
        prefsRepo.readQuickAddNotificationSettings()

    override suspend fun writeSettings(settings: QuickAddNotificationSettings) {
        prefsRepo.setQuickAddNotificationSettings(
            enabled = settings.enabled,
            checklistId = settings.checklistId,
        )
    }
}

private class AndroidQuickAddNotificationPoster(
    private val appContext: Context,
) : QuickAddNotificationPoster {

    override fun post(checklist: LiveChecklistProgress): Boolean {
        if (!NotificationHelper.hasNotificationPermission(appContext)) return false
        LiveUpdateNotificationChannels.ensureQuickAddChannel(appContext)
        val localizedContext = AppLanguageManager.wrapContext(appContext)

        val subtitle = if (checklist.totalCount > 0) {
            localizedContext.getString(
                R.string.quick_add_notif_subtitle,
                checklist.title,
                checklist.checkedCount,
                checklist.totalCount,
            )
        } else {
            localizedContext.getString(
                R.string.quick_add_notif_subtitle_empty,
                checklist.title,
            )
        }

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_WIDGET_CHECKLIST_ID, checklist.checklistId)
            data = Uri.parse("totalcheck://quick_add/open/${checklist.checklistId}")
        }
        val openPendingIntent = PendingIntent.getActivity(
            appContext,
            PendingIntentRequestCodes.encode(
                PendingIntentRequestCodes.KIND_QUICK_ADD_OPEN,
                checklist.checklistId,
            ),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val remoteInput = RemoteInput.Builder(QuickAddNotificationManager.KEY_QUICK_ADD_TEXT)
            .setLabel(localizedContext.getString(R.string.quick_add_notif_input_hint))
            .build()

        // 唯一允許使用 FLAG_MUTABLE 之 PendingIntent：強制綁定顯式 Receiver 與唯一 data URI
        val replyIntent = Intent(appContext, LiveNotificationActionReceiver::class.java).apply {
            action = LiveNotificationActionReceiver.ACTION_QUICK_ADD_REPLY
            putExtra(LiveNotificationActionReceiver.EXTRA_CHECKLIST_ID, checklist.checklistId)
            data = Uri.parse("totalcheck://quick_add/reply/${checklist.checklistId}")
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            appContext,
            PendingIntentRequestCodes.encode(
                PendingIntentRequestCodes.KIND_QUICK_ADD_REPLY,
                checklist.checklistId,
            ),
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        val replyAction = NotificationCompat.Action.Builder(
            0,
            localizedContext.getString(R.string.quick_add_notif_action_reply),
            replyPendingIntent,
        )
            .addRemoteInput(remoteInput)
            .setShowsUserInterface(false)
            .build()

        val notification = NotificationCompat.Builder(appContext, QUICK_ADD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(localizedContext.getString(R.string.quick_add_notif_title))
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openPendingIntent)
            .addAction(replyAction)
            .build()

        return try {
            NotificationManagerCompat.from(appContext)
                .notify(QuickAddNotificationManager.NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    override fun cancel() {
        runCatching {
            NotificationManagerCompat.from(appContext)
                .cancel(QuickAddNotificationManager.NOTIFICATION_ID)
        }
    }
}
