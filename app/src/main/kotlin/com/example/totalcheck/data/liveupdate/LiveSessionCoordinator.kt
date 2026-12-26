package com.example.totalcheck.data.liveupdate

import android.content.Context
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.repository.ChecklistRepository
import com.example.totalcheck.data.repository.NoOpLiveUpdateSyncPort
import com.example.totalcheck.data.theme.CorePaletteArgb
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 單張清單之即時完成進度摘要（純 Kotlin 資料模型，供 Live Session 與常駐快速新增共用）。
 */
data class LiveChecklistProgress(
    val checklistId: Long,
    val title: String,
    val checkedCount: Int,
    val totalCount: Int,
    val nextUncheckedItemId: Long? = null,
    val nextUncheckedItemTitle: String? = null,
) {
    val isAllChecked: Boolean
        get() = totalCount > 0 && checkedCount >= totalCount
}

/**
 * 依主清單原位排序契約 (ORDER BY sortOrder ASC, id DESC) 自項目列計算清單進度與下一項未備項目，
 * 自動排除封存項目，全數勾選或空清單時下一項回傳 null。
 */
internal fun buildChecklistProgressFromItems(
    checklistId: Long,
    title: String,
    items: List<CheckItemEntity>,
): LiveChecklistProgress {
    val activeOrdered = items
        .asSequence()
        .filterNot { it.isArchived }
        .sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
        .toList()
    val checkedCount = activeOrdered.count { it.isChecked }
    val nextUnchecked = activeOrdered.firstOrNull { !it.isChecked }
    return LiveChecklistProgress(
        checklistId = checklistId,
        title = title,
        checkedCount = checkedCount,
        totalCount = activeOrdered.size,
        nextUncheckedItemId = nextUnchecked?.id,
        nextUncheckedItemTitle = nextUnchecked?.label,
    )
}

/**
 * 單項目之即時動態狀態摘要（純 Kotlin 資料模型，0 Compose 依賴）。
 */
data class LiveItemState(
    val itemId: Long,
    val checklistId: Long,
    val itemLabel: String,
    val checklistTitle: String,
    val isChecked: Boolean,
    val isArchived: Boolean = false,
)

enum class LiveSessionStartStatus {
    STARTED,
    ALREADY_COMPLETED,
    CHECKLIST_NOT_FOUND,
    INVALID_WINDOW,
}

interface LiveSessionDataSource {
    suspend fun getChecklistProgress(checklistId: Long): LiveChecklistProgress?
    suspend fun getItemState(itemId: Long): LiveItemState? = null
    suspend fun setItemChecked(itemId: Long, isChecked: Boolean): Boolean = false
}

interface LiveSessionStateStore {
    suspend fun readSessions(): List<ActiveLiveSessionRecord>
    suspend fun writeSessions(records: List<ActiveLiveSessionRecord>)
    suspend fun readChannelMode(): LiveUpdateChannelMode
    suspend fun readAccentArgb(): Int = CorePaletteArgb.DARK_PRIMARY
}

interface LiveSessionAlarmPort {
    fun scheduleEndAlarm(checklistId: Long, endAtMillis: Long)
    fun cancelEndAlarm(checklistId: Long)
    fun scheduleItemEndAlarm(checklistId: Long, itemId: Long, endAtMillis: Long) = Unit
    fun cancelItemEndAlarm(itemId: Long) = Unit
}

interface LiveSessionRenderPort {
    fun render(snapshot: LiveSessionRenderSnapshot, mode: LiveUpdateChannelMode): LiveSurfaceBackend?
    fun cancel(checklistId: Long)
    fun cancelItem(itemId: Long) = Unit
}

/**
 * 單項目即時動態「已備 -> 4 秒可復原 -> 自動收島」延遲收尾計時埠（純 Kotlin 可測）。
 */
interface LiveSessionUndoTimerPort {
    fun scheduleUndoFinalize(
        itemId: Long,
        delayMillis: Long,
        onTimeout: suspend () -> Unit,
    ) = Unit

    fun cancelUndoFinalize(itemId: Long) = Unit
}

object NoOpLiveSessionUndoTimerPort : LiveSessionUndoTimerPort

/**
 * 純 Kotlin 可測之軌道 A（Live Session）生命週期協調核心引擎：
 * 以單一 Mutex 序列化所有狀態轉換與通知推送，支援清單級與單項目即時動態並存、
 * 4 秒按鈕反悔收島狀態機、過期自動收島與 DISMISSED 不重彈規則。
 */
class LiveSessionCoordinatorEngine(
    private val dataSource: LiveSessionDataSource,
    private val stateStore: LiveSessionStateStore,
    private val alarmPort: LiveSessionAlarmPort,
    private val renderPort: LiveSessionRenderPort,
    private val clock: () -> Long = System::currentTimeMillis,
    private val mutex: Mutex = Mutex(),
    private val undoTimerPort: LiveSessionUndoTimerPort = NoOpLiveSessionUndoTimerPort,
) {

    suspend fun startScheduledSession(
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus = startSessionInternal(
        checklistId = checklistId,
        endAtMillis = endAtMillis,
        source = LiveSessionSource.SCHEDULED,
        itemId = itemId,
        iconEmoji = iconEmoji,
    )

    suspend fun startManualSession(
        checklistId: Long,
        durationMinutes: Long = LiveSessionCoordinator.DEFAULT_MANUAL_DURATION_MINUTES,
        itemId: Long? = null,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus {
        if (durationMinutes <= 0L) return LiveSessionStartStatus.INVALID_WINDOW
        val endAtMillis = clock() + durationMinutes * MILLIS_PER_MINUTE
        return startSessionInternal(
            checklistId = checklistId,
            endAtMillis = endAtMillis,
            source = LiveSessionSource.MANUAL,
            itemId = itemId,
            iconEmoji = iconEmoji,
        )
    }

    /**
     * 儲存或更新排程後立即檢查當前時刻是否落於有效時段視窗內；
     * 若命中則直接啟動（或重啟並清除先前 DISMISSED 標記）對應之清單或單項目即時動態。
     */
    suspend fun evaluateAndStartIfInWindow(
        reminder: ReminderEntity,
        nowMillis: Long = clock(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): LiveSessionStartStatus {
        val bounds = LiveSessionWindowMath.resolveActiveWindowForNow(
            reminder = reminder,
            nowMillis = nowMillis,
            zone = zone,
        ) ?: return LiveSessionStartStatus.INVALID_WINDOW

        return startSessionInternal(
            checklistId = reminder.checklistId,
            endAtMillis = bounds.endAtMillis,
            source = LiveSessionSource.SCHEDULED,
            itemId = reminder.itemId,
            iconEmoji = reminder.liveIconEmoji,
            startAtOverrideMillis = bounds.startAtMillis,
        )
    }

    /**
     * 使用者於超級島 / 通知按鈕點擊「已備」：
     * 立即寫入 DB isChecked = true，切入 4 秒可復原寬限狀態並排程 4 秒協程計時與 5 秒保底鬧鐘。
     */
    suspend fun markItemDoneFromLiveSurface(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val sessionKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = 0L, itemId = itemId)
            val existing = current.firstOrNull { it.sessionKey == sessionKey } ?: return@withLock false
            val itemState = dataSource.getItemState(itemId)
            if (itemState == null || itemState.isArchived) {
                cleanupSessionLocked(checklistId = existing.checklistId, itemId = itemId)
                return@withLock false
            }

            if (!itemState.isChecked) {
                val updated = dataSource.setItemChecked(itemId = itemId, isChecked = true)
                if (!updated) return@withLock false
            }

            val pendingCloseAtMillis = now + UNDO_CLOSE_DELAY_MS
            val updatedRecord = existing.copy(
                dismissed = false,
                pendingCloseAtMillis = pendingCloseAtMillis,
            )
            val nextSessions = current.map { record ->
                if (record.sessionKey == sessionKey) updatedRecord else record
            }
            stateStore.writeSessions(nextSessions)

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            renderPort.render(
                snapshot = buildItemSnapshot(
                    record = updatedRecord,
                    itemState = itemState.copy(isChecked = true),
                    nowMillis = now,
                    accentArgb = accentArgb,
                    isPendingCloseUndo = true,
                ),
                mode = mode,
            )

            undoTimerPort.cancelUndoFinalize(itemId)
            undoTimerPort.scheduleUndoFinalize(
                itemId = itemId,
                delayMillis = UNDO_CLOSE_DELAY_MS,
            ) {
                finalizePendingItemClose(
                    itemId = itemId,
                    expectedPendingCloseAtMillis = pendingCloseAtMillis,
                )
            }

            val fallbackAlarmAt = minOf(updatedRecord.endAtMillis, now + UNDO_FALLBACK_ALARM_DELAY_MS)
            if (fallbackAlarmAt > now) {
                alarmPort.scheduleItemEndAlarm(
                    checklistId = updatedRecord.checklistId,
                    itemId = itemId,
                    endAtMillis = fallbackAlarmAt,
                )
            }

            reconcileSiblingChecklistSessionLocked(
                checklistId = updatedRecord.checklistId,
                now = now,
                mode = mode,
                accentArgb = accentArgb,
            )
            true
        }
    }

    /**
     * 使用者於清單級即時動態 HintInfo／標準通知按鈕點擊逐項勾選「已備」：
     * 僅當目標項目存在、未封存、歸屬該清單且尚未勾選時寫入 isChecked = true（具重複點擊冪等性），
     * 不進入 4 秒反悔緩衝態，立即重繪推進至下一項未備項目；若為最後一項則自動收島。
     */
    suspend fun markChecklistItemDoneFromLiveSurface(
        checklistId: Long,
        itemId: Long,
    ): Boolean {
        if (checklistId <= 0L || itemId <= 0L) return false
        return mutex.withLock {
            val itemState = dataSource.getItemState(itemId) ?: return@withLock false
            if (itemState.isArchived || itemState.checklistId != checklistId) {
                return@withLock false
            }
            if (itemState.isChecked) {
                return@withLock false
            }

            val updated = dataSource.setItemChecked(itemId = itemId, isChecked = true)
            if (!updated) return@withLock false

            reconcileLocked(rescheduleAlarms = false)
            true
        }
    }

    /**
     * 使用者於 4 秒反悔寬限期內點擊「復原」：
     * 取消收尾計時、將 DB 改回 isChecked = false、清除 pendingCloseAtMillis 並恢復原結束鬧鐘與「待備」呈現。
     */
    suspend fun undoItemDoneFromLiveSurface(itemId: Long): Boolean {
        if (itemId <= 0L) return false
        undoTimerPort.cancelUndoFinalize(itemId)
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val sessionKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = 0L, itemId = itemId)
            val existing = current.firstOrNull { it.sessionKey == sessionKey } ?: return@withLock false
            val itemState = dataSource.getItemState(itemId)
            if (itemState == null || itemState.isArchived) {
                cleanupSessionLocked(checklistId = existing.checklistId, itemId = itemId)
                return@withLock false
            }

            val updated = dataSource.setItemChecked(itemId = itemId, isChecked = false)
            if (!updated) return@withLock false

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()

            if (now >= existing.endAtMillis) {
                stateStore.writeSessions(current.filterNot { it.sessionKey == sessionKey })
                alarmPort.cancelItemEndAlarm(itemId)
                renderPort.cancelItem(itemId)
                reconcileSiblingChecklistSessionLocked(
                    checklistId = existing.checklistId,
                    now = now,
                    mode = mode,
                    accentArgb = accentArgb,
                )
                return@withLock true
            }

            val restoredRecord = existing.copy(
                dismissed = false,
                pendingCloseAtMillis = null,
            )
            val nextSessions = current.map { record ->
                if (record.sessionKey == sessionKey) restoredRecord else record
            }
            stateStore.writeSessions(nextSessions)

            alarmPort.scheduleItemEndAlarm(
                checklistId = restoredRecord.checklistId,
                itemId = itemId,
                endAtMillis = restoredRecord.endAtMillis,
            )
            renderPort.render(
                snapshot = buildItemSnapshot(
                    record = restoredRecord,
                    itemState = itemState.copy(isChecked = false),
                    nowMillis = now,
                    accentArgb = accentArgb,
                    isPendingCloseUndo = false,
                ),
                mode = mode,
            )

            reconcileSiblingChecklistSessionLocked(
                checklistId = restoredRecord.checklistId,
                now = now,
                mode = mode,
                accentArgb = accentArgb,
            )
            true
        }
    }

    /**
     * 4 秒反悔寬限期到期後執行正式收島；若期間已被復原或已於外部改回未勾，則自動略過。
     */
    suspend fun finalizePendingItemClose(
        itemId: Long,
        expectedPendingCloseAtMillis: Long? = null,
    ): Boolean {
        if (itemId <= 0L) return false
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val sessionKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = 0L, itemId = itemId)
            val existing = current.firstOrNull { it.sessionKey == sessionKey } ?: return@withLock false
            val pendingAt = existing.pendingCloseAtMillis ?: return@withLock false
            if (expectedPendingCloseAtMillis != null && pendingAt != expectedPendingCloseAtMillis) {
                return@withLock false
            }

            val itemState = dataSource.getItemState(itemId)
            if (itemState != null && !itemState.isArchived && !itemState.isChecked) {
                val restored = existing.copy(pendingCloseAtMillis = null)
                stateStore.writeSessions(
                    current.map { record ->
                        if (record.sessionKey == sessionKey) restored else record
                    },
                )
                if (now < restored.endAtMillis) {
                    alarmPort.scheduleItemEndAlarm(restored.checklistId, itemId, restored.endAtMillis)
                    if (!restored.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = restored,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = stateStore.readAccentArgb(),
                                isPendingCloseUndo = false,
                            ),
                            mode = stateStore.readChannelMode(),
                        )
                    }
                }
                return@withLock false
            }

            stateStore.writeSessions(current.filterNot { it.sessionKey == sessionKey })
            undoTimerPort.cancelUndoFinalize(itemId)
            alarmPort.cancelItemEndAlarm(itemId)
            renderPort.cancelItem(itemId)
            true
        }
    }

    suspend fun stopSession(
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
        itemId: Long? = null,
    ): Boolean {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return false
        val targetKey = ActiveLiveSessionRecord.sessionKeyFor(
            checklistId = checklistId,
            itemId = validItemId,
        )
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val existing = current.firstOrNull { it.sessionKey == targetKey }

            val isPendingUndoFallbackDue = validItemId != null &&
                existing != null &&
                existing.pendingCloseAtMillis != null &&
                now >= existing.pendingCloseAtMillis

            if (isPendingUndoFallbackDue && validItemId != null) {
                val itemState = dataSource.getItemState(validItemId)
                if (itemState != null && !itemState.isArchived && !itemState.isChecked) {
                    return@withLock false
                }
            } else if (expectedEndAtMillis != null &&
                existing != null &&
                existing.endAtMillis > expectedEndAtMillis &&
                now < existing.endAtMillis
            ) {
                return@withLock false
            }

            if (existing != null) {
                stateStore.writeSessions(current.filterNot { it.sessionKey == targetKey })
            }
            if (validItemId != null) {
                undoTimerPort.cancelUndoFinalize(validItemId)
                alarmPort.cancelItemEndAlarm(validItemId)
                renderPort.cancelItem(validItemId)
            } else {
                alarmPort.cancelEndAlarm(checklistId)
                renderPort.cancel(checklistId)
            }
            true
        }
    }

    suspend fun markSessionDismissed(
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
        itemId: Long? = null,
    ): Boolean {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return false
        val targetKey = ActiveLiveSessionRecord.sessionKeyFor(
            checklistId = checklistId,
            itemId = validItemId,
        )
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val existing = current.firstOrNull { it.sessionKey == targetKey } ?: return@withLock false
            if (expectedEndAtMillis != null && existing.endAtMillis != expectedEndAtMillis) {
                return@withLock false
            }

            if (validItemId != null) {
                undoTimerPort.cancelUndoFinalize(validItemId)
            }

            if (now >= existing.endAtMillis || (validItemId != null && existing.pendingCloseAtMillis != null)) {
                stateStore.writeSessions(current.filterNot { it.sessionKey == targetKey })
                if (validItemId != null) {
                    alarmPort.cancelItemEndAlarm(validItemId)
                    renderPort.cancelItem(validItemId)
                } else {
                    alarmPort.cancelEndAlarm(checklistId)
                    renderPort.cancel(checklistId)
                }
                return@withLock true
            }

            val updated = current.map { record ->
                if (record.sessionKey == targetKey) {
                    record.copy(dismissed = true)
                } else {
                    record
                }
            }
            stateStore.writeSessions(updated)
            if (validItemId != null) {
                renderPort.cancelItem(validItemId)
            } else {
                renderPort.cancel(checklistId)
            }
            true
        }
    }

    suspend fun syncAllActiveSessionsNow() {
        mutex.withLock {
            reconcileLocked(rescheduleAlarms = false)
        }
    }

    suspend fun restoreAfterBoot() {
        mutex.withLock {
            reconcileLocked(rescheduleAlarms = true)
        }
    }

    private suspend fun startSessionInternal(
        checklistId: Long,
        endAtMillis: Long,
        source: LiveSessionSource,
        itemId: Long? = null,
        iconEmoji: String? = null,
        startAtOverrideMillis: Long? = null,
    ): LiveSessionStartStatus {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return LiveSessionStartStatus.INVALID_WINDOW
        return mutex.withLock {
            val now = clock()
            if (endAtMillis <= now) {
                return@withLock LiveSessionStartStatus.INVALID_WINDOW
            }

            val sanitizedEmoji = EmojiIconRenderer.sanitizeSingleEmoji(iconEmoji)

            if (validItemId != null) {
                val itemState = dataSource.getItemState(validItemId)
                if (itemState == null || itemState.isArchived) {
                    cleanupSessionLocked(checklistId = checklistId, itemId = validItemId)
                    return@withLock LiveSessionStartStatus.CHECKLIST_NOT_FOUND
                }
                if (itemState.isChecked) {
                    cleanupSessionLocked(checklistId = itemState.checklistId, itemId = validItemId)
                    return@withLock LiveSessionStartStatus.ALREADY_COMPLETED
                }

                undoTimerPort.cancelUndoFinalize(validItemId)
                val resolvedChecklistId = itemState.checklistId.takeIf { it > 0L } ?: checklistId
                val newRecord = ActiveLiveSessionRecord(
                    checklistId = resolvedChecklistId,
                    startAtMillis = startAtOverrideMillis ?: now,
                    endAtMillis = endAtMillis,
                    source = source,
                    dismissed = false,
                    itemId = validItemId,
                    iconEmoji = sanitizedEmoji,
                    pendingCloseAtMillis = null,
                )
                val current = stateStore.readSessions()
                val next = current.filterNot { it.sessionKey == newRecord.sessionKey } + newRecord
                stateStore.writeSessions(next)

                alarmPort.scheduleItemEndAlarm(resolvedChecklistId, validItemId, endAtMillis)

                val mode = stateStore.readChannelMode()
                val accentArgb = stateStore.readAccentArgb()
                renderPort.render(
                    snapshot = buildItemSnapshot(
                        record = newRecord,
                        itemState = itemState,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        isPendingCloseUndo = false,
                    ),
                    mode = mode,
                )
                return@withLock LiveSessionStartStatus.STARTED
            }

            val progress = dataSource.getChecklistProgress(checklistId)
            if (progress == null) {
                cleanupSessionLocked(checklistId = checklistId, itemId = null)
                return@withLock LiveSessionStartStatus.CHECKLIST_NOT_FOUND
            }
            if (progress.isAllChecked) {
                cleanupSessionLocked(checklistId = checklistId, itemId = null)
                return@withLock LiveSessionStartStatus.ALREADY_COMPLETED
            }

            val newRecord = ActiveLiveSessionRecord(
                checklistId = checklistId,
                startAtMillis = startAtOverrideMillis ?: now,
                endAtMillis = endAtMillis,
                source = source,
                dismissed = false,
                itemId = null,
                iconEmoji = sanitizedEmoji,
                pendingCloseAtMillis = null,
            )
            val current = stateStore.readSessions()
            val next = current.filterNot { it.sessionKey == newRecord.sessionKey } + newRecord
            stateStore.writeSessions(next)

            alarmPort.scheduleEndAlarm(checklistId, endAtMillis)

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = newRecord,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                ),
                mode = mode,
            )
            LiveSessionStartStatus.STARTED
        }
    }

    private suspend fun cleanupSessionLocked(checklistId: Long, itemId: Long?) {
        val validItemId = itemId?.takeIf { it > 0L }
        val targetKey = ActiveLiveSessionRecord.sessionKeyFor(
            checklistId = checklistId,
            itemId = validItemId,
        )
        val current = stateStore.readSessions()
        if (current.any { it.sessionKey == targetKey }) {
            stateStore.writeSessions(current.filterNot { it.sessionKey == targetKey })
        }
        if (validItemId != null) {
            undoTimerPort.cancelUndoFinalize(validItemId)
            alarmPort.cancelItemEndAlarm(validItemId)
            renderPort.cancelItem(validItemId)
        } else if (checklistId > 0L) {
            alarmPort.cancelEndAlarm(checklistId)
            renderPort.cancel(checklistId)
        }
    }

    private suspend fun reconcileSiblingChecklistSessionLocked(
        checklistId: Long,
        now: Long,
        mode: LiveUpdateChannelMode,
        accentArgb: Int,
    ) {
        if (checklistId <= 0L) return
        val current = stateStore.readSessions()
        val checklistKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = checklistId, itemId = null)
        val record = current.firstOrNull { it.sessionKey == checklistKey } ?: return
        val progress = dataSource.getChecklistProgress(checklistId)
        val shouldClose = now >= record.endAtMillis || progress == null || progress.isAllChecked
        if (shouldClose) {
            stateStore.writeSessions(current.filterNot { it.sessionKey == checklistKey })
            alarmPort.cancelEndAlarm(checklistId)
            renderPort.cancel(checklistId)
        } else if (!record.dismissed) {
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = record,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                ),
                mode = mode,
            )
        }
    }

    private suspend fun reconcileLocked(rescheduleAlarms: Boolean) {
        val current = stateStore.readSessions()
        if (current.isEmpty()) return

        val now = clock()
        val mode = stateStore.readChannelMode()
        val accentArgb = stateStore.readAccentArgb()
        val retained = ArrayList<ActiveLiveSessionRecord>(current.size)
        var stateChanged = false

        for (record in current) {
            val itemId = record.itemId?.takeIf { it > 0L }
            if (itemId != null) {
                val itemState = dataSource.getItemState(itemId)
                if (now >= record.endAtMillis || itemState == null || itemState.isArchived) {
                    stateChanged = true
                    undoTimerPort.cancelUndoFinalize(itemId)
                    alarmPort.cancelItemEndAlarm(itemId)
                    renderPort.cancelItem(itemId)
                    continue
                }

                if (itemState.isChecked) {
                    val pendingAt = record.pendingCloseAtMillis
                    if (pendingAt == null || now >= pendingAt) {
                        stateChanged = true
                        undoTimerPort.cancelUndoFinalize(itemId)
                        alarmPort.cancelItemEndAlarm(itemId)
                        renderPort.cancelItem(itemId)
                        continue
                    }

                    retained.add(record)
                    if (rescheduleAlarms) {
                        val fallbackAt = minOf(
                            record.endAtMillis,
                            pendingAt + (UNDO_FALLBACK_ALARM_DELAY_MS - UNDO_CLOSE_DELAY_MS),
                        )
                        if (fallbackAt > now) {
                            alarmPort.scheduleItemEndAlarm(record.checklistId, itemId, fallbackAt)
                        }
                    }
                    if (!record.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = record,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = accentArgb,
                                isPendingCloseUndo = true,
                            ),
                            mode = mode,
                        )
                    }
                    continue
                }

                // Item is unchecked.
                if (record.pendingCloseAtMillis != null) {
                    undoTimerPort.cancelUndoFinalize(itemId)
                    val restored = record.copy(pendingCloseAtMillis = null)
                    retained.add(restored)
                    stateChanged = true
                    alarmPort.scheduleItemEndAlarm(restored.checklistId, itemId, restored.endAtMillis)
                    if (!restored.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = restored,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = accentArgb,
                                isPendingCloseUndo = false,
                            ),
                            mode = mode,
                        )
                    }
                } else {
                    retained.add(record)
                    if (rescheduleAlarms) {
                        alarmPort.scheduleItemEndAlarm(record.checklistId, itemId, record.endAtMillis)
                    }
                    if (!record.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = record,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = accentArgb,
                                isPendingCloseUndo = false,
                            ),
                            mode = mode,
                        )
                    }
                }
                continue
            }

            val progress = dataSource.getChecklistProgress(record.checklistId)
            val shouldClose = now >= record.endAtMillis ||
                progress == null ||
                progress.isAllChecked

            if (shouldClose) {
                stateChanged = true
                alarmPort.cancelEndAlarm(record.checklistId)
                renderPort.cancel(record.checklistId)
                continue
            }

            retained.add(record)
            if (rescheduleAlarms) {
                alarmPort.scheduleEndAlarm(record.checklistId, record.endAtMillis)
            }
            if (!record.dismissed) {
                renderPort.render(
                    snapshot = buildChecklistSnapshot(
                        record = record,
                        progress = progress,
                        nowMillis = now,
                        accentArgb = accentArgb,
                    ),
                    mode = mode,
                )
            }
        }

        if (stateChanged) {
            stateStore.writeSessions(retained)
        }
    }

    private fun buildChecklistSnapshot(
        record: ActiveLiveSessionRecord,
        progress: LiveChecklistProgress,
        nowMillis: Long,
        accentArgb: Int,
    ): LiveSessionRenderSnapshot {
        val remainingMillis = (record.endAtMillis - nowMillis).coerceAtLeast(0L)
        val remainingMinutes = ((remainingMillis + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE)
            .coerceAtLeast(1L)
        return LiveSessionRenderSnapshot(
            checklistId = progress.checklistId,
            title = progress.title,
            checkedCount = progress.checkedCount,
            totalCount = progress.totalCount,
            startAtMillis = record.startAtMillis,
            endAtMillis = record.endAtMillis,
            remainingMinutes = remainingMinutes,
            accentArgb = accentArgb,
            itemId = null,
            iconEmoji = record.iconEmoji,
            isPendingCloseUndo = false,
            subtitle = null,
            nextUncheckedItemId = progress.nextUncheckedItemId,
            nextUncheckedItemTitle = progress.nextUncheckedItemTitle,
        )
    }

    private fun buildItemSnapshot(
        record: ActiveLiveSessionRecord,
        itemState: LiveItemState,
        nowMillis: Long,
        accentArgb: Int,
        isPendingCloseUndo: Boolean,
    ): LiveSessionRenderSnapshot {
        val remainingMillis = (record.endAtMillis - nowMillis).coerceAtLeast(0L)
        val remainingMinutes = ((remainingMillis + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE)
            .coerceAtLeast(1L)
        return LiveSessionRenderSnapshot(
            checklistId = itemState.checklistId,
            title = itemState.itemLabel,
            checkedCount = if (isPendingCloseUndo) 1 else 0,
            totalCount = 1,
            startAtMillis = record.startAtMillis,
            endAtMillis = record.endAtMillis,
            remainingMinutes = remainingMinutes,
            accentArgb = accentArgb,
            itemId = itemState.itemId,
            iconEmoji = record.iconEmoji,
            isPendingCloseUndo = isPendingCloseUndo,
            subtitle = itemState.checklistTitle.takeIf { it.isNotBlank() },
        )
    }

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        const val UNDO_CLOSE_DELAY_MS = 4_000L
        const val UNDO_FALLBACK_ALARM_DELAY_MS = 5_000L
    }
}

/**
 * 軌道 A（Live Session）進程級單例協調門面：
 * 透過共用 Mutex 序列化與 45ms 防抖合併高頻 DB 變更，避免通知閃爍或系統限流。
 */
object LiveSessionCoordinator {

    const val DEFAULT_MANUAL_DURATION_MINUTES = 60L
    const val SYNC_DEBOUNCE_MS = 45L
    const val UNDO_CLOSE_DELAY_MS = LiveSessionCoordinatorEngine.UNDO_CLOSE_DELAY_MS
    const val UNDO_FALLBACK_ALARM_DELAY_MS = LiveSessionCoordinatorEngine.UNDO_FALLBACK_ALARM_DELAY_MS

    private val coordinatorMutex = Mutex()
    private val debounceLock = Any()
    private var debounceJob: Job? = null
    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val router = LiveSurfaceRendererRouter()
    private val undoTimerPort = AndroidLiveSessionUndoTimerPort(scope)

    suspend fun startScheduledSession(
        context: Context,
        checklistId: Long,
        endAtMillis: Long,
        itemId: Long? = null,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus {
        return createEngine(context).startScheduledSession(
            checklistId = checklistId,
            endAtMillis = endAtMillis,
            itemId = itemId,
            iconEmoji = iconEmoji,
        )
    }

    suspend fun startManualSession(
        context: Context,
        checklistId: Long,
        durationMinutes: Long = DEFAULT_MANUAL_DURATION_MINUTES,
        itemId: Long? = null,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus {
        return createEngine(context).startManualSession(
            checklistId = checklistId,
            durationMinutes = durationMinutes,
            itemId = itemId,
            iconEmoji = iconEmoji,
        )
    }

    suspend fun evaluateAndStartIfInWindow(
        context: Context,
        reminder: ReminderEntity,
    ): LiveSessionStartStatus {
        return createEngine(context).evaluateAndStartIfInWindow(reminder = reminder)
    }

    suspend fun markItemDoneFromLiveSurface(
        context: Context,
        itemId: Long,
    ): Boolean {
        return createEngine(context).markItemDoneFromLiveSurface(itemId = itemId)
    }

    suspend fun markChecklistItemDoneFromLiveSurface(
        context: Context,
        checklistId: Long,
        itemId: Long,
    ): Boolean {
        return createEngine(context).markChecklistItemDoneFromLiveSurface(
            checklistId = checklistId,
            itemId = itemId,
        )
    }

    suspend fun undoItemDoneFromLiveSurface(
        context: Context,
        itemId: Long,
    ): Boolean {
        return createEngine(context).undoItemDoneFromLiveSurface(itemId = itemId)
    }

    suspend fun stopSession(
        context: Context,
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
        itemId: Long? = null,
    ): Boolean {
        return createEngine(context).stopSession(
            checklistId = checklistId,
            expectedEndAtMillis = expectedEndAtMillis,
            itemId = itemId,
        )
    }

    suspend fun markSessionDismissed(
        context: Context,
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
        itemId: Long? = null,
    ): Boolean {
        return createEngine(context).markSessionDismissed(
            checklistId = checklistId,
            expectedEndAtMillis = expectedEndAtMillis,
            itemId = itemId,
        )
    }

    fun requestSyncDebounced(context: Context) {
        val appContext = context.applicationContext
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(SYNC_DEBOUNCE_MS)
                runSuspendCatching {
                    syncAllActiveSessionsNow(appContext)
                }
            }
        }
    }

    suspend fun syncAllActiveSessionsNow(context: Context) {
        cancelPendingDebounce()
        createEngine(context).syncAllActiveSessionsNow()
    }

    suspend fun restoreAfterBoot(context: Context) {
        cancelPendingDebounce()
        createEngine(context).restoreAfterBoot()
    }

    private fun cancelPendingDebounce() {
        synchronized(debounceLock) {
            debounceJob?.cancel()
            debounceJob = null
        }
    }

    private fun createEngine(context: Context): LiveSessionCoordinatorEngine {
        val appContext = context.applicationContext
        return LiveSessionCoordinatorEngine(
            dataSource = AndroidLiveSessionDataSource(appContext),
            stateStore = AndroidLiveSessionStateStore(appContext),
            alarmPort = AndroidLiveSessionAlarmPort(appContext),
            renderPort = AndroidLiveSessionRenderPort(appContext, router),
            mutex = coordinatorMutex,
            undoTimerPort = undoTimerPort,
        )
    }
}

private class AndroidLiveSessionUndoTimerPort(
    private val scope: CoroutineScope,
) : LiveSessionUndoTimerPort {
    private val jobs = ConcurrentHashMap<Long, Job>()

    override fun scheduleUndoFinalize(
        itemId: Long,
        delayMillis: Long,
        onTimeout: suspend () -> Unit,
    ) {
        if (itemId <= 0L) return
        jobs.remove(itemId)?.cancel()
        val job = scope.launch {
            delay(delayMillis.coerceAtLeast(0L))
            runSuspendCatching {
                onTimeout()
            }
        }
        jobs[itemId] = job
        job.invokeOnCompletion {
            jobs.remove(itemId, job)
        }
    }

    override fun cancelUndoFinalize(itemId: Long) {
        jobs.remove(itemId)?.cancel()
    }
}

private class AndroidLiveSessionDataSource(
    private val appContext: Context,
) : LiveSessionDataSource {
    override suspend fun getChecklistProgress(checklistId: Long): LiveChecklistProgress? {
        val dao = AppDatabase.getInstance(appContext).checklistDao()
        val checklist = dao.getChecklistById(checklistId) ?: return null
        val items = dao.getItemsByChecklist(checklistId)
        return buildChecklistProgressFromItems(
            checklistId = checklist.id,
            title = checklist.name,
            items = items,
        )
    }

    override suspend fun getItemState(itemId: Long): LiveItemState? {
        val dao = AppDatabase.getInstance(appContext).checklistDao()
        val item = dao.getItemById(itemId) ?: return null
        val checklist = dao.getChecklistById(item.checklistId) ?: return null
        return LiveItemState(
            itemId = item.id,
            checklistId = checklist.id,
            itemLabel = item.label,
            checklistTitle = checklist.name,
            isChecked = item.isChecked,
            isArchived = item.isArchived,
        )
    }

    override suspend fun setItemChecked(itemId: Long, isChecked: Boolean): Boolean {
        val db = AppDatabase.getInstance(appContext)
        val dao = db.checklistDao()
        val existing = dao.getItemById(itemId) ?: return false
        if (existing.isArchived) return false
        val repository = ChecklistRepository(
            context = appContext,
            dao = dao,
            reminderDao = db.reminderDao(),
            itemStatusLogDao = db.itemStatusLogDao(),
            database = db,
            liveUpdateSyncPort = NoOpLiveUpdateSyncPort,
        )
        repository.setItemChecked(itemId = itemId, isChecked = isChecked)
        return true
    }
}

private class AndroidLiveSessionStateStore(
    private val appContext: Context,
) : LiveSessionStateStore {
    private val prefsRepo = UserPreferencesRepository(appContext)

    override suspend fun readSessions(): List<ActiveLiveSessionRecord> =
        prefsRepo.readActiveLiveSessions()

    override suspend fun writeSessions(records: List<ActiveLiveSessionRecord>) {
        prefsRepo.setActiveLiveSessions(records)
    }

    override suspend fun readChannelMode(): LiveUpdateChannelMode =
        prefsRepo.readLiveUpdateChannelMode()

    override suspend fun readAccentArgb(): Int {
        val themeConfig = runSuspendCatching { prefsRepo.themeConfig.first() }.getOrNull()
            ?: return CorePaletteArgb.DARK_PRIMARY
        return LiveAccentColorResolver.resolveDarkSurfaceAccentArgb(
            context = appContext,
            themeConfig = themeConfig,
        )
    }
}

private class AndroidLiveSessionAlarmPort(
    private val appContext: Context,
) : LiveSessionAlarmPort {
    override fun scheduleEndAlarm(checklistId: Long, endAtMillis: Long) {
        ReminderScheduler.scheduleLiveSessionEnd(
            context = appContext,
            checklistId = checklistId,
            endAtMillis = endAtMillis,
        )
    }

    override fun cancelEndAlarm(checklistId: Long) {
        ReminderScheduler.cancelLiveSessionEnd(
            context = appContext,
            checklistId = checklistId,
        )
    }

    override fun scheduleItemEndAlarm(checklistId: Long, itemId: Long, endAtMillis: Long) {
        ReminderScheduler.scheduleLiveSessionEnd(
            context = appContext,
            checklistId = checklistId,
            endAtMillis = endAtMillis,
            itemId = itemId,
        )
    }

    override fun cancelItemEndAlarm(itemId: Long) {
        ReminderScheduler.cancelLiveSessionEnd(
            context = appContext,
            checklistId = 0L,
            itemId = itemId,
        )
    }
}

private class AndroidLiveSessionRenderPort(
    private val appContext: Context,
    private val router: LiveSurfaceRendererRouter,
) : LiveSessionRenderPort {
    override fun render(
        snapshot: LiveSessionRenderSnapshot,
        mode: LiveUpdateChannelMode,
    ): LiveSurfaceBackend? {
        return router.render(
            context = appContext,
            snapshot = snapshot,
            mode = mode,
        )
    }

    override fun cancel(checklistId: Long) {
        router.cancel(appContext, checklistId)
    }

    override fun cancelItem(itemId: Long) {
        router.cancel(appContext, checklistId = 0L, itemId = itemId)
    }
}
