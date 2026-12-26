package com.example.totalcheck.data.liveupdate

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.parser.ChecklistTextParser
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.withBroadcastWakeLock
import com.example.totalcheck.data.repository.ChecklistRepository
import com.example.totalcheck.data.repository.NoOpLiveUpdateSyncPort
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 雙軌通知背景動作接收器（exported="false"）：
 * 全程包覆 withBroadcastWakeLock（ADR-012）與 runSuspendCatching（禁吞 CancellationException），
 * 處理到點收島、手動滑掉標記 DISMISSED、單項目即時動態「已備／復原」按鈕、
 * 清單級即時動態預覽切換／逐項勾選、延長 30 分鐘、臨期 30 分鐘預警鬧鐘與常駐快速新增 RemoteInput 置頂寫入。
 */
class LiveNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in HANDLED_ACTIONS) return

        val appContext = context.applicationContext
        val checklistId = intent.getLongExtra(EXTRA_CHECKLIST_ID, -1L)
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L).takeIf { it > 0L }
        val expectedEndAtMillis = intent.getLongExtra(EXTRA_END_AT_MILLIS, -1L).takeIf { it > 0L }
        val replyText = if (action == ACTION_QUICK_ADD_REPLY) {
            RemoteInput.getResultsFromIntent(intent)
                ?.getCharSequence(QuickAddNotificationManager.KEY_QUICK_ADD_TEXT)
                ?.toString()
                ?.trim()
                .orEmpty()
        } else {
            ""
        }

        withBroadcastWakeLock(
            context = appContext,
            scope = receiverScope,
            tag = WAKE_LOCK_TAG,
        ) {
            when (action) {
                ACTION_LIVE_SESSION_END -> {
                    if (checklistId > 0L || itemId != null) {
                        runSuspendCatching {
                            LiveSessionCoordinator.stopSession(
                                context = appContext,
                                checklistId = checklistId,
                                expectedEndAtMillis = expectedEndAtMillis,
                                itemId = itemId,
                            )
                        }
                    }
                }

                ACTION_LIVE_SESSION_DISMISS -> {
                    if (checklistId > 0L || itemId != null) {
                        runSuspendCatching {
                            LiveSessionCoordinator.markSessionDismissed(
                                context = appContext,
                                checklistId = checklistId,
                                expectedEndAtMillis = expectedEndAtMillis,
                                itemId = itemId,
                            )
                        }
                    }
                }

                ACTION_LIVE_MARK_ITEM_DONE -> {
                    if (itemId != null) {
                        val changed = runSuspendCatching {
                            LiveSessionCoordinator.markItemDoneFromLiveSurface(
                                context = appContext,
                                itemId = itemId,
                            )
                        }.getOrDefault(false)
                        if (changed) {
                            syncExternalSurfacesAfterItemToggle(appContext)
                        }
                    }
                }

                ACTION_LIVE_UNDO_ITEM_DONE -> {
                    if (itemId != null) {
                        val changed = runSuspendCatching {
                            LiveSessionCoordinator.undoItemDoneFromLiveSurface(
                                context = appContext,
                                itemId = itemId,
                            )
                        }.getOrDefault(false)
                        if (changed) {
                            syncExternalSurfacesAfterItemToggle(appContext)
                        }
                    }
                }

                ACTION_LIVE_CHECKLIST_MARK_ITEM -> {
                    if (checklistId > 0L && itemId != null) {
                        val changed = runSuspendCatching {
                            LiveSessionCoordinator.markChecklistItemDoneFromLiveSurface(
                                context = appContext,
                                checklistId = checklistId,
                                itemId = itemId,
                            )
                        }.getOrDefault(false)
                        if (changed) {
                            syncExternalSurfacesAfterItemToggle(appContext)
                        }
                    }
                }

                ACTION_LIVE_PREVIEW_PREV -> {
                    if (checklistId > 0L) {
                        runSuspendCatching {
                            LiveSessionCoordinator.cycleChecklistPreview(
                                context = appContext,
                                checklistId = checklistId,
                                delta = -1,
                            )
                        }
                    }
                }

                ACTION_LIVE_PREVIEW_NEXT -> {
                    if (checklistId > 0L) {
                        runSuspendCatching {
                            LiveSessionCoordinator.cycleChecklistPreview(
                                context = appContext,
                                checklistId = checklistId,
                                delta = 1,
                            )
                        }
                    }
                }

                ACTION_LIVE_EXTEND_30M -> {
                    if (checklistId > 0L || itemId != null) {
                        runSuspendCatching {
                            LiveSessionCoordinator.extendSession30m(
                                context = appContext,
                                checklistId = checklistId,
                                itemId = itemId,
                            )
                        }
                    }
                }

                ACTION_LIVE_EXPIRING_WARN -> {
                    if ((checklistId > 0L || itemId != null) && expectedEndAtMillis != null) {
                        runSuspendCatching {
                            LiveSessionCoordinator.handleExpiringWarningAlarm(
                                context = appContext,
                                checklistId = checklistId,
                                expectedEndAtMillis = expectedEndAtMillis,
                                itemId = itemId,
                            )
                        }
                    }
                }

                ACTION_QUICK_ADD_REPLY -> {
                    handleQuickAddReply(
                        appContext = appContext,
                        intentChecklistId = checklistId,
                        rawReplyText = replyText,
                    )
                }
            }
        }
    }

    private suspend fun syncExternalSurfacesAfterItemToggle(appContext: Context) {
        val db = AppDatabase.getInstance(appContext)
        val repository = ChecklistRepository(
            context = appContext,
            dao = db.checklistDao(),
            reminderDao = db.reminderDao(),
            itemStatusLogDao = db.itemStatusLogDao(),
            database = db,
            liveUpdateSyncPort = NoOpLiveUpdateSyncPort,
        )
        runSuspendCatching { repository.syncWidgetsNow() }
        runSuspendCatching { QuickAddNotificationManager.syncNow(appContext) }
    }

    private suspend fun handleQuickAddReply(
        appContext: Context,
        intentChecklistId: Long,
        rawReplyText: String,
    ) {
        val db = AppDatabase.getInstance(appContext)
        val checklistDao = db.checklistDao()
        val reminderDao = db.reminderDao()
        val repository = ChecklistRepository(
            context = appContext,
            dao = checklistDao,
            reminderDao = reminderDao,
            itemStatusLogDao = db.itemStatusLogDao(),
            database = db,
            liveUpdateSyncPort = AndroidLiveUpdateSyncPort(appContext),
        )

        var didInsertItems = false
        try {
            if (rawReplyText.isNotEmpty()) {
                val resolvedChecklistId = resolveTargetChecklistId(
                    appContext = appContext,
                    intentChecklistId = intentChecklistId,
                )
                if (resolvedChecklistId != null && resolvedChecklistId > 0L) {
                    val parsed = ChecklistTextParser.parse(rawReplyText)
                    if (parsed.items.isNotEmpty()) {
                        val insertedIds = runSuspendCatching {
                            repository.prependItemsToChecklist(
                                checklistId = resolvedChecklistId,
                                items = parsed.items,
                            )
                        }.getOrDefault(emptyList())
                        didInsertItems = insertedIds.isNotEmpty()
                    }
                }
            }
        } finally {
            // 無論寫入筆數是否為零，皆立即重發 0x30000001 以結束系統 RemoteInput 轉圈狀態
            runSuspendCatching { QuickAddNotificationManager.syncNow(appContext) }
            if (didInsertItems) {
                runSuspendCatching { repository.syncWidgetsNow() }
                runSuspendCatching { LiveSessionCoordinator.syncAllActiveSessionsNow(appContext) }
            }
        }
    }

    private suspend fun resolveTargetChecklistId(
        appContext: Context,
        intentChecklistId: Long,
    ): Long? {
        val dao = AppDatabase.getInstance(appContext).checklistDao()
        if (intentChecklistId > 0L && dao.getChecklistById(intentChecklistId) != null) {
            return intentChecklistId
        }
        val storedId = runSuspendCatching {
            UserPreferencesRepository(appContext).readQuickAddNotificationSettings().checklistId
        }.getOrDefault(-1L)
        if (storedId > 0L && dao.getChecklistById(storedId) != null) {
            return storedId
        }
        return dao.getAllChecklists().firstOrNull()?.id
    }

    companion object {
        const val ACTION_LIVE_SESSION_END = "com.example.totalcheck.liveupdate.ACTION_LIVE_SESSION_END"
        const val ACTION_LIVE_SESSION_DISMISS = "com.example.totalcheck.liveupdate.ACTION_LIVE_SESSION_DISMISS"
        const val ACTION_LIVE_MARK_ITEM_DONE = "com.example.totalcheck.liveupdate.ACTION_LIVE_MARK_ITEM_DONE"
        const val ACTION_LIVE_UNDO_ITEM_DONE = "com.example.totalcheck.liveupdate.ACTION_LIVE_UNDO_ITEM_DONE"
        const val ACTION_LIVE_CHECKLIST_MARK_ITEM = "com.example.totalcheck.liveupdate.ACTION_LIVE_CHECKLIST_MARK_ITEM"
        const val ACTION_LIVE_PREVIEW_PREV = "com.example.totalcheck.liveupdate.ACTION_LIVE_PREVIEW_PREV"
        const val ACTION_LIVE_PREVIEW_NEXT = "com.example.totalcheck.liveupdate.ACTION_LIVE_PREVIEW_NEXT"
        const val ACTION_LIVE_EXTEND_30M = "com.example.totalcheck.liveupdate.ACTION_LIVE_EXTEND_30M"
        const val ACTION_LIVE_EXPIRING_WARN = "com.example.totalcheck.liveupdate.ACTION_LIVE_EXPIRING_WARN"
        const val ACTION_QUICK_ADD_REPLY = "com.example.totalcheck.liveupdate.ACTION_QUICK_ADD_REPLY"

        const val EXTRA_CHECKLIST_ID = "extra_live_checklist_id"
        const val EXTRA_ITEM_ID = "extra_live_item_id"
        const val EXTRA_END_AT_MILLIS = "extra_live_end_at_millis"

        private const val WAKE_LOCK_TAG = "totalcheck:live_notif_wake"
        private val HANDLED_ACTIONS = setOf(
            ACTION_LIVE_SESSION_END,
            ACTION_LIVE_SESSION_DISMISS,
            ACTION_LIVE_MARK_ITEM_DONE,
            ACTION_LIVE_UNDO_ITEM_DONE,
            ACTION_LIVE_CHECKLIST_MARK_ITEM,
            ACTION_LIVE_PREVIEW_PREV,
            ACTION_LIVE_PREVIEW_NEXT,
            ACTION_LIVE_EXTEND_30M,
            ACTION_LIVE_EXPIRING_WARN,
            ACTION_QUICK_ADD_REPLY,
        )
        private val receiverExceptionHandler = CoroutineExceptionHandler { _, _ -> }
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + receiverExceptionHandler)
    }
}
