package com.example.totalcheck.data.liveupdate

import android.content.Context
import androidx.room.withTransaction
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.NotificationHelper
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
 * 單筆未備清單項目摘要（依主清單原位排序 ORDER BY sortOrder ASC, id DESC）。
 */
data class LiveChecklistUncheckedItem(
    val id: Long,
    val title: String,
)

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
    val uncheckedItems: List<LiveChecklistUncheckedItem> = emptyList(),
) {
    val isAllChecked: Boolean
        get() = totalCount > 0 && checkedCount >= totalCount

    val resolvedUncheckedItems: List<LiveChecklistUncheckedItem>
        get() {
            if (uncheckedItems.isNotEmpty()) return uncheckedItems
            val id = nextUncheckedItemId?.takeIf { it > 0L } ?: return emptyList()
            val label = nextUncheckedItemTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
            return listOf(LiveChecklistUncheckedItem(id = id, title = label))
        }
}

/**
 * 依主清單原位排序契約 (ORDER BY sortOrder ASC, id DESC) 自項目列計算清單進度與未備項目列表，
 * 自動排除封存項目，全數勾選或空清單時未備列表為空且下一項回傳 null。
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
    val uncheckedItems = activeOrdered
        .asSequence()
        .filterNot { it.isChecked }
        .map { LiveChecklistUncheckedItem(id = it.id, title = it.label) }
        .toList()
    val firstUnchecked = uncheckedItems.firstOrNull()
    return LiveChecklistProgress(
        checklistId = checklistId,
        title = title,
        checkedCount = checkedCount,
        totalCount = activeOrdered.size,
        nextUncheckedItemId = firstUnchecked?.id,
        nextUncheckedItemTitle = firstUnchecked?.title,
        uncheckedItems = uncheckedItems,
    )
}

internal data class ResolvedPreviewItem(
    val itemId: Long,
    val title: String,
    val index: Int,
    val uncheckedCount: Int,
)

internal fun resolvePreviewItem(
    uncheckedItems: List<LiveChecklistUncheckedItem>,
    preferredItemId: Long?,
): ResolvedPreviewItem? {
    if (uncheckedItems.isEmpty()) return null
    val matchedIndex = if (preferredItemId != null && preferredItemId > 0L) {
        uncheckedItems.indexOfFirst { it.id == preferredItemId }
    } else {
        -1
    }
    val resolvedIndex = if (matchedIndex >= 0) matchedIndex else 0
    val item = uncheckedItems[resolvedIndex]
    return ResolvedPreviewItem(
        itemId = item.id,
        title = item.title,
        index = resolvedIndex,
        uncheckedCount = uncheckedItems.size,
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
    suspend fun getEnabledAlwaysOnLiveSchedules(): List<ReminderEntity> = emptyList()
    suspend fun disableAlwaysOnLiveSchedule(checklistId: Long, itemId: Long? = null): Boolean = false
}

interface LiveSessionStateStore {
    suspend fun readSessions(): List<ActiveLiveSessionRecord>
    suspend fun writeSessions(records: List<ActiveLiveSessionRecord>)
    suspend fun readChannelMode(): LiveUpdateChannelMode
    suspend fun readAccentArgb(): Int = CorePaletteArgb.DARK_PRIMARY
    suspend fun readChecklistProgressBarStyle(checklistId: Long): LiveProgressBarStyle =
        LiveProgressBarStyle.CONTINUOUS
}

interface LiveSessionAlarmPort {
    fun scheduleEndAlarm(checklistId: Long, endAtMillis: Long)
    fun cancelEndAlarm(checklistId: Long)
    fun scheduleItemEndAlarm(checklistId: Long, itemId: Long, endAtMillis: Long) = Unit
    fun cancelItemEndAlarm(itemId: Long) = Unit
    fun scheduleExpiringWarnAlarm(checklistId: Long, warnAtMillis: Long, endAtMillis: Long) = Unit
    fun cancelExpiringWarnAlarm(checklistId: Long) = Unit
    fun scheduleItemExpiringWarnAlarm(
        checklistId: Long,
        itemId: Long,
        warnAtMillis: Long,
        endAtMillis: Long,
    ) = Unit
    fun cancelItemExpiringWarnAlarm(itemId: Long) = Unit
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

    suspend fun startAlwaysOnSession(
        checklistId: Long,
        itemId: Long? = null,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus = startSessionInternal(
        checklistId = checklistId,
        endAtMillis = 0L,
        source = LiveSessionSource.SCHEDULED,
        itemId = itemId,
        iconEmoji = iconEmoji,
        isAlwaysOn = true,
    )

    /**
     * 儲存或更新排程後立即檢查當前狀態：
     * - 24 小時常駐排程直接建立常駐 Session 上島並清除先前 DISMISSED 標記
     * - 有限時段排程檢查當前時刻是否落於有效時段視窗內，命中則直接啟動
     */
    suspend fun evaluateAndStartIfInWindow(
        reminder: ReminderEntity,
        nowMillis: Long = clock(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): LiveSessionStartStatus {
        if (LiveSessionWindowMath.isAlwaysOnLiveReminder(reminder)) {
            return startAlwaysOnSession(
                checklistId = reminder.checklistId,
                itemId = reminder.itemId,
                iconEmoji = reminder.liveIconEmoji,
            )
        }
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
            alarmPort.cancelItemExpiringWarnAlarm(itemId)
            renderPort.render(
                snapshot = buildItemSnapshot(
                    record = updatedRecord,
                    itemState = itemState.copy(isChecked = true),
                    nowMillis = now,
                    accentArgb = accentArgb,
                    isPendingCloseUndo = true,
                    isSilentUpdate = true,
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

            val fallbackAlarmAt = if (updatedRecord.isAlwaysOn) {
                now + UNDO_FALLBACK_ALARM_DELAY_MS
            } else {
                minOf(updatedRecord.endAtMillis, now + UNDO_FALLBACK_ALARM_DELAY_MS)
            }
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
                isSilentUpdate = true,
            )
            true
        }
    }

    /**
     * 清單級即時動態點擊「上一項／下一項」切換預覽項目：
     * 於 Mutex 內將 previewItemId 循環切換至上一筆或下一筆未備項目，並以靜默模式重繪。
     */
    suspend fun cycleChecklistPreview(
        checklistId: Long,
        delta: Int,
    ): Boolean {
        if (checklistId <= 0L || delta == 0) return false
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val checklistKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = checklistId, itemId = null)
            val existing = current.firstOrNull { it.sessionKey == checklistKey } ?: return@withLock false
            val isExpired = !existing.isAlwaysOn && now >= existing.endAtMillis
            if (existing.dismissed || isExpired) {
                if (isExpired) {
                    cleanupSessionLocked(checklistId = checklistId, itemId = null)
                }
                return@withLock false
            }

            val progress = dataSource.getChecklistProgress(checklistId)
            if (progress == null || progress.isAllChecked) {
                cleanupSessionLocked(checklistId = checklistId, itemId = null)
                return@withLock false
            }

            val unchecked = progress.resolvedUncheckedItems
            if (unchecked.size <= 1) return@withLock false

            val currentResolved = resolvePreviewItem(unchecked, existing.previewItemId) ?: return@withLock false
            val nextIndex = ((currentResolved.index + delta) % unchecked.size + unchecked.size) % unchecked.size
            val nextPreviewItem = unchecked[nextIndex]
            val updatedRecord = existing.copy(previewItemId = nextPreviewItem.id)
            stateStore.writeSessions(
                current.map { record ->
                    if (record.sessionKey == checklistKey) updatedRecord else record
                },
            )

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = updatedRecord,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                    progressBarStyle = progressBarStyle,
                    isSilentUpdate = true,
                ),
                mode = mode,
            )
            true
        }
    }

    /**
     * 使用者於清單級即時動態點擊精準勾選當前預覽項目：
     * 具備重複點擊冪等性，寫入後自動將 previewItemId 推進至下一筆未備項目（末尾則循環至首筆），
     * 若全數勾完則自動收島並取消雙鬧鐘，否則以靜默模式重繪。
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

            val beforeUnchecked = dataSource.getChecklistProgress(checklistId)?.resolvedUncheckedItems.orEmpty()
            val removedIndex = beforeUnchecked.indexOfFirst { it.id == itemId }

            val updated = dataSource.setItemChecked(itemId = itemId, isChecked = true)
            if (!updated) return@withLock false

            val current = stateStore.readSessions()
            val checklistKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = checklistId, itemId = null)
            val existing = current.firstOrNull { it.sessionKey == checklistKey }
            if (existing != null) {
                val afterProgress = dataSource.getChecklistProgress(checklistId)
                val afterUnchecked = afterProgress?.resolvedUncheckedItems.orEmpty()
                if (afterProgress != null && !afterProgress.isAllChecked && afterUnchecked.isNotEmpty()) {
                    val nextIndex = if (removedIndex >= 0) {
                        removedIndex % afterUnchecked.size
                    } else {
                        0
                    }
                    val nextPreviewId = afterUnchecked[nextIndex].id
                    if (existing.previewItemId != nextPreviewId) {
                        stateStore.writeSessions(
                            current.map { record ->
                                if (record.sessionKey == checklistKey) {
                                    record.copy(previewItemId = nextPreviewId)
                                } else {
                                    record
                                }
                            },
                        )
                    }
                }
            }

            reconcileLocked(rescheduleAlarms = false, silentUpdates = true)
            true
        }
    }

    /**
     * 清單級或單項目即時動態點擊「+30 分」延長 30 分鐘：
     * 延長 endAtMillis、立即重排「結束收島鬧鐘」與「臨期 30 分鐘預警鬧鐘」並靜默重繪；
     * 單項目若延長後剩餘超過 30 分鐘，isExpiringSoon 自動歸 false 以隱藏 +30 圓鈕並回復主題色。
     */
    suspend fun extendSession30m(
        checklistId: Long,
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
            if (existing.dismissed || existing.isAlwaysOn) return@withLock false

            if (validItemId != null) {
                if (existing.pendingCloseAtMillis != null) return@withLock false
                val itemState = dataSource.getItemState(validItemId)
                if (itemState == null || itemState.isArchived || itemState.isChecked) {
                    cleanupSessionLocked(checklistId = existing.checklistId, itemId = validItemId)
                    return@withLock false
                }
                val newEndAtMillis = maxOf(existing.endAtMillis, now) + EXTEND_DURATION_MILLIS
                val updatedRecord = existing.copy(endAtMillis = newEndAtMillis)
                stateStore.writeSessions(
                    current.map { record ->
                        if (record.sessionKey == targetKey) updatedRecord else record
                    },
                )
                alarmPort.scheduleItemEndAlarm(
                    checklistId = updatedRecord.checklistId,
                    itemId = validItemId,
                    endAtMillis = newEndAtMillis,
                )
                syncExpiringWarnAlarm(record = updatedRecord, nowMillis = now)

                val mode = stateStore.readChannelMode()
                val accentArgb = stateStore.readAccentArgb()
                renderPort.render(
                    snapshot = buildItemSnapshot(
                        record = updatedRecord,
                        itemState = itemState,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        isPendingCloseUndo = false,
                        isSilentUpdate = true,
                    ),
                    mode = mode,
                )
                return@withLock true
            }

            val progress = dataSource.getChecklistProgress(checklistId)
            if (progress == null || progress.isAllChecked) {
                cleanupSessionLocked(checklistId = checklistId, itemId = null)
                return@withLock false
            }
            val newEndAtMillis = maxOf(existing.endAtMillis, now) + EXTEND_DURATION_MILLIS
            val resolvedPreview = resolvePreviewItem(progress.resolvedUncheckedItems, existing.previewItemId)
            val updatedRecord = existing.copy(
                endAtMillis = newEndAtMillis,
                previewItemId = resolvedPreview?.itemId,
            )
            stateStore.writeSessions(
                current.map { record ->
                    if (record.sessionKey == targetKey) updatedRecord else record
                },
            )
            alarmPort.scheduleEndAlarm(checklistId = checklistId, endAtMillis = newEndAtMillis)
            syncExpiringWarnAlarm(record = updatedRecord, nowMillis = now)

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = updatedRecord,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                    progressBarStyle = progressBarStyle,
                    isSilentUpdate = true,
                ),
                mode = mode,
            )
            true
        }
    }

    /**
     * 臨期 30 分鐘預警鬧鐘觸發處理：
     * 於 Mutex 內嚴格核對 4 項條件（Session 存在、dismissed == false、目標尚未完成、expectedEndAtMillis 一致），
     * 任一不符即靜默略過；全符才以 isSilentUpdate = true 靜默重繪（浮現 +30 並切入琥珀橘預警視覺）。
     */
    suspend fun handleExpiringWarningAlarm(
        checklistId: Long,
        expectedEndAtMillis: Long,
        itemId: Long? = null,
    ): Boolean {
        val validItemId = itemId?.takeIf { it > 0L }
        if ((validItemId == null && checklistId <= 0L) || expectedEndAtMillis <= 0L) return false
        val targetKey = ActiveLiveSessionRecord.sessionKeyFor(
            checklistId = checklistId,
            itemId = validItemId,
        )
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val existing = current.firstOrNull { it.sessionKey == targetKey } ?: return@withLock false
            if (existing.dismissed || existing.isAlwaysOn) return@withLock false
            if (existing.endAtMillis != expectedEndAtMillis) return@withLock false
            if (now >= existing.endAtMillis) return@withLock false

            if (validItemId != null) {
                if (existing.pendingCloseAtMillis != null) return@withLock false
                val itemState = dataSource.getItemState(validItemId) ?: return@withLock false
                if (itemState.isArchived || itemState.isChecked) return@withLock false

                val mode = stateStore.readChannelMode()
                val accentArgb = stateStore.readAccentArgb()
                renderPort.render(
                    snapshot = buildItemSnapshot(
                        record = existing,
                        itemState = itemState,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        isPendingCloseUndo = false,
                        isSilentUpdate = true,
                    ),
                    mode = mode,
                )
                return@withLock true
            }

            val progress = dataSource.getChecklistProgress(checklistId) ?: return@withLock false
            if (progress.isAllChecked) return@withLock false

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = existing,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                    progressBarStyle = progressBarStyle,
                    isSilentUpdate = true,
                ),
                mode = mode,
            )
            true
        }
    }

    /**
     * 使用者於 4 秒反悔寬限期內點擊「復原」：
     * 取消收尾計時、將 DB 改回 isChecked = false、清除 pendingCloseAtMillis 並恢復原結束與預警鬧鐘及「待備」呈現。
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

            if (!existing.isAlwaysOn && now >= existing.endAtMillis) {
                stateStore.writeSessions(current.filterNot { it.sessionKey == sessionKey })
                alarmPort.cancelItemEndAlarm(itemId)
                alarmPort.cancelItemExpiringWarnAlarm(itemId)
                renderPort.cancelItem(itemId)
                reconcileSiblingChecklistSessionLocked(
                    checklistId = existing.checklistId,
                    now = now,
                    mode = mode,
                    accentArgb = accentArgb,
                    isSilentUpdate = true,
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

            if (restoredRecord.isAlwaysOn) {
                alarmPort.cancelItemEndAlarm(itemId)
                alarmPort.cancelItemExpiringWarnAlarm(itemId)
            } else {
                alarmPort.scheduleItemEndAlarm(
                    checklistId = restoredRecord.checklistId,
                    itemId = itemId,
                    endAtMillis = restoredRecord.endAtMillis,
                )
                syncExpiringWarnAlarm(record = restoredRecord, nowMillis = now)
            }
            renderPort.render(
                snapshot = buildItemSnapshot(
                    record = restoredRecord,
                    itemState = itemState.copy(isChecked = false),
                    nowMillis = now,
                    accentArgb = accentArgb,
                    isPendingCloseUndo = false,
                    isSilentUpdate = true,
                ),
                mode = mode,
            )

            reconcileSiblingChecklistSessionLocked(
                checklistId = restoredRecord.checklistId,
                now = now,
                mode = mode,
                accentArgb = accentArgb,
                isSilentUpdate = true,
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
                if (restored.isAlwaysOn) {
                    alarmPort.cancelItemEndAlarm(itemId)
                    alarmPort.cancelItemExpiringWarnAlarm(itemId)
                    if (!restored.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = restored,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = stateStore.readAccentArgb(),
                                isPendingCloseUndo = false,
                                isSilentUpdate = true,
                            ),
                            mode = stateStore.readChannelMode(),
                        )
                    }
                } else if (now < restored.endAtMillis) {
                    alarmPort.scheduleItemEndAlarm(restored.checklistId, itemId, restored.endAtMillis)
                    syncExpiringWarnAlarm(record = restored, nowMillis = now)
                    if (!restored.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = restored,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = stateStore.readAccentArgb(),
                                isPendingCloseUndo = false,
                                isSilentUpdate = true,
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
            alarmPort.cancelItemExpiringWarnAlarm(itemId)
            renderPort.cancelItem(itemId)
            true
        }
    }

    suspend fun stopSession(
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
        itemId: Long? = null,
        disableAlwaysOnSchedule: Boolean = false,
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
                (existing.isAlwaysOn || (existing.endAtMillis > expectedEndAtMillis && now < existing.endAtMillis))
            ) {
                return@withLock false
            }

            if (disableAlwaysOnSchedule) {
                dataSource.disableAlwaysOnLiveSchedule(
                    checklistId = checklistId,
                    itemId = validItemId,
                )
            }
            if (existing != null) {
                stateStore.writeSessions(current.filterNot { it.sessionKey == targetKey })
            }
            if (validItemId != null) {
                undoTimerPort.cancelUndoFinalize(validItemId)
                alarmPort.cancelItemEndAlarm(validItemId)
                alarmPort.cancelItemExpiringWarnAlarm(validItemId)
                renderPort.cancelItem(validItemId)
            } else {
                alarmPort.cancelEndAlarm(checklistId)
                alarmPort.cancelExpiringWarnAlarm(checklistId)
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

            val isExpired = !existing.isAlwaysOn && now >= existing.endAtMillis
            if (isExpired || (validItemId != null && existing.pendingCloseAtMillis != null)) {
                stateStore.writeSessions(current.filterNot { it.sessionKey == targetKey })
                if (validItemId != null) {
                    alarmPort.cancelItemEndAlarm(validItemId)
                    alarmPort.cancelItemExpiringWarnAlarm(validItemId)
                    renderPort.cancelItem(validItemId)
                } else {
                    alarmPort.cancelEndAlarm(checklistId)
                    alarmPort.cancelExpiringWarnAlarm(checklistId)
                    renderPort.cancel(checklistId)
                }
                return@withLock true
            }

            val dismissedUncheckedCount = if (existing.isAlwaysOn && validItemId == null) {
                val progress = dataSource.getChecklistProgress(checklistId)
                if (progress == null) {
                    null
                } else if (progress.resolvedUncheckedItems.isNotEmpty()) {
                    progress.resolvedUncheckedItems.size
                } else {
                    (progress.totalCount - progress.checkedCount).coerceAtLeast(0)
                }
            } else {
                null
            }
            val updated = current.map { record ->
                if (record.sessionKey == targetKey) {
                    record.copy(
                        dismissed = true,
                        dismissedUncheckedCount = dismissedUncheckedCount,
                    )
                } else {
                    record
                }
            }
            stateStore.writeSessions(updated)
            if (validItemId != null) {
                alarmPort.cancelItemExpiringWarnAlarm(validItemId)
                renderPort.cancelItem(validItemId)
            } else {
                alarmPort.cancelExpiringWarnAlarm(checklistId)
                renderPort.cancel(checklistId)
            }
            true
        }
    }

    suspend fun syncAllActiveSessionsNow(silent: Boolean = false) {
        mutex.withLock {
            reconcileLocked(rescheduleAlarms = false, silentUpdates = silent)
        }
    }

    /**
     * 更新進行中之清單層級即時動態圖示 Emoji（同時涵蓋 2 小時手動與 24hr 常駐），
     * 並於通知尚未被使用者滑除時立即靜默重繪。
     */
    suspend fun updateChecklistLiveIconEmoji(
        checklistId: Long,
        iconEmoji: String?,
    ): Boolean {
        if (checklistId <= 0L) return false
        val targetKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = checklistId, itemId = null)
        val sanitizedEmoji = normalizeLiveIconSpec(iconEmoji)
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val existing = current.firstOrNull { it.sessionKey == targetKey } ?: return@withLock false
            if (!existing.isAlwaysOn && now >= existing.endAtMillis) {
                return@withLock false
            }
            val updatedRecord = existing.copy(iconEmoji = sanitizedEmoji)
            if (updatedRecord != existing) {
                stateStore.writeSessions(
                    current.map { record ->
                        if (record.sessionKey == targetKey) updatedRecord else record
                    }
                )
            }
            if (!updatedRecord.dismissed) {
                val progress = dataSource.getChecklistProgress(checklistId) ?: return@withLock false
                if (!progress.isAllChecked) {
                    val mode = stateStore.readChannelMode()
                    val accentArgb = stateStore.readAccentArgb()
                    val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
                    renderPort.render(
                        snapshot = buildChecklistSnapshot(
                            record = updatedRecord,
                            progress = progress,
                            nowMillis = now,
                            accentArgb = accentArgb,
                            progressBarStyle = progressBarStyle,
                            isSilentUpdate = true,
                        ),
                        mode = mode,
                    )
                }
            }
            true
        }
    }

    suspend fun restoreAfterBoot() {
        mutex.withLock {
            reconcileLocked(rescheduleAlarms = true, silentUpdates = false)
        }
    }

    private suspend fun startSessionInternal(
        checklistId: Long,
        endAtMillis: Long,
        source: LiveSessionSource,
        itemId: Long? = null,
        iconEmoji: String? = null,
        startAtOverrideMillis: Long? = null,
        isAlwaysOn: Boolean = false,
    ): LiveSessionStartStatus {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return LiveSessionStartStatus.INVALID_WINDOW
        return mutex.withLock {
            val now = clock()
            if (!isAlwaysOn && endAtMillis <= now) {
                return@withLock LiveSessionStartStatus.INVALID_WINDOW
            }
            val resolvedEndAtMillis = if (isAlwaysOn) 0L else endAtMillis

            val sanitizedEmoji = normalizeLiveIconSpec(iconEmoji)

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
                    endAtMillis = resolvedEndAtMillis,
                    source = source,
                    dismissed = false,
                    itemId = validItemId,
                    iconEmoji = sanitizedEmoji,
                    pendingCloseAtMillis = null,
                    previewItemId = null,
                    isAlwaysOn = isAlwaysOn,
                    dismissedUncheckedCount = null,
                )
                val current = stateStore.readSessions()
                val next = current.filterNot { it.sessionKey == newRecord.sessionKey } + newRecord
                stateStore.writeSessions(next)

                if (isAlwaysOn) {
                    alarmPort.cancelItemEndAlarm(validItemId)
                    alarmPort.cancelItemExpiringWarnAlarm(validItemId)
                } else {
                    alarmPort.scheduleItemEndAlarm(resolvedChecklistId, validItemId, resolvedEndAtMillis)
                    syncExpiringWarnAlarm(record = newRecord, nowMillis = now)
                }

                val mode = stateStore.readChannelMode()
                val accentArgb = stateStore.readAccentArgb()
                renderPort.render(
                    snapshot = buildItemSnapshot(
                        record = newRecord,
                        itemState = itemState,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        isPendingCloseUndo = false,
                        isSilentUpdate = false,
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

            val initialPreviewItemId = progress.resolvedUncheckedItems.firstOrNull()?.id
            val newRecord = ActiveLiveSessionRecord(
                checklistId = checklistId,
                startAtMillis = startAtOverrideMillis ?: now,
                endAtMillis = resolvedEndAtMillis,
                source = source,
                dismissed = false,
                itemId = null,
                iconEmoji = sanitizedEmoji,
                pendingCloseAtMillis = null,
                previewItemId = initialPreviewItemId,
                isAlwaysOn = isAlwaysOn,
                dismissedUncheckedCount = null,
            )
            val current = stateStore.readSessions()
            val next = current.filterNot { it.sessionKey == newRecord.sessionKey } + newRecord
            stateStore.writeSessions(next)

            if (isAlwaysOn) {
                alarmPort.cancelEndAlarm(checklistId)
                alarmPort.cancelExpiringWarnAlarm(checklistId)
            } else {
                alarmPort.scheduleEndAlarm(checklistId, resolvedEndAtMillis)
                syncExpiringWarnAlarm(record = newRecord, nowMillis = now)
            }

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = newRecord,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                    progressBarStyle = progressBarStyle,
                    isSilentUpdate = false,
                ),
                mode = mode,
            )
            LiveSessionStartStatus.STARTED
        }
    }

    private fun syncExpiringWarnAlarm(
        record: ActiveLiveSessionRecord,
        nowMillis: Long,
    ) {
        val validItemId = record.itemId?.takeIf { it > 0L }
        val warnAtMillis = record.endAtMillis - EXPIRING_WARN_LEAD_MILLIS
        val shouldSchedule = !record.isAlwaysOn &&
            !record.dismissed &&
            record.pendingCloseAtMillis == null &&
            warnAtMillis > nowMillis
        if (shouldSchedule) {
            if (validItemId != null) {
                alarmPort.scheduleItemExpiringWarnAlarm(
                    checklistId = record.checklistId,
                    itemId = validItemId,
                    warnAtMillis = warnAtMillis,
                    endAtMillis = record.endAtMillis,
                )
            } else if (record.checklistId > 0L) {
                alarmPort.scheduleExpiringWarnAlarm(
                    checklistId = record.checklistId,
                    warnAtMillis = warnAtMillis,
                    endAtMillis = record.endAtMillis,
                )
            }
        } else {
            if (validItemId != null) {
                alarmPort.cancelItemExpiringWarnAlarm(validItemId)
            } else if (record.checklistId > 0L) {
                alarmPort.cancelExpiringWarnAlarm(record.checklistId)
            }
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
            alarmPort.cancelItemExpiringWarnAlarm(validItemId)
            renderPort.cancelItem(validItemId)
        } else if (checklistId > 0L) {
            alarmPort.cancelEndAlarm(checklistId)
            alarmPort.cancelExpiringWarnAlarm(checklistId)
            renderPort.cancel(checklistId)
        }
    }

    private suspend fun reconcileSiblingChecklistSessionLocked(
        checklistId: Long,
        now: Long,
        mode: LiveUpdateChannelMode,
        accentArgb: Int,
        isSilentUpdate: Boolean = false,
    ) {
        if (checklistId <= 0L) return
        val current = stateStore.readSessions()
        val checklistKey = ActiveLiveSessionRecord.sessionKeyFor(checklistId = checklistId, itemId = null)
        val record = current.firstOrNull { it.sessionKey == checklistKey }
        val progress = dataSource.getChecklistProgress(checklistId)
        if (record == null) {
            if (progress == null || progress.isAllChecked) return
            val alwaysOnChecklistSchedule = dataSource.getEnabledAlwaysOnLiveSchedules().firstOrNull { schedule ->
                schedule.checklistId == checklistId &&
                    schedule.itemId == null &&
                    LiveSessionWindowMath.isAlwaysOnLiveReminder(schedule)
            } ?: return
            val recreated = ActiveLiveSessionRecord(
                checklistId = checklistId,
                startAtMillis = now,
                endAtMillis = 0L,
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
                itemId = null,
                iconEmoji = normalizeLiveIconSpec(alwaysOnChecklistSchedule.liveIconEmoji),
                pendingCloseAtMillis = null,
                previewItemId = progress.resolvedUncheckedItems.firstOrNull()?.id,
                isAlwaysOn = true,
                dismissedUncheckedCount = null,
            )
            stateStore.writeSessions(current + recreated)
            alarmPort.cancelEndAlarm(checklistId)
            alarmPort.cancelExpiringWarnAlarm(checklistId)
            val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
            renderPort.render(
                snapshot = buildChecklistSnapshot(
                    record = recreated,
                    progress = progress,
                    nowMillis = now,
                    accentArgb = accentArgb,
                    progressBarStyle = progressBarStyle,
                    isSilentUpdate = isSilentUpdate,
                ),
                mode = mode,
            )
            return
        }

        val isExpired = !record.isAlwaysOn && now >= record.endAtMillis
        val shouldClose = isExpired || progress == null || progress.isAllChecked
        if (shouldClose) {
            stateStore.writeSessions(current.filterNot { it.sessionKey == checklistKey })
            alarmPort.cancelEndAlarm(checklistId)
            alarmPort.cancelExpiringWarnAlarm(checklistId)
            renderPort.cancel(checklistId)
        } else {
            val currentUncheckedCount = resolveUncheckedCount(progress)
            val resolvedPreview = resolvePreviewItem(progress.resolvedUncheckedItems, record.previewItemId)
            var updated = if (record.previewItemId != resolvedPreview?.itemId) {
                record.copy(previewItemId = resolvedPreview?.itemId)
            } else {
                record
            }
            var didRestoreDismissed = false
            if (updated.isAlwaysOn && updated.dismissed) {
                val previousDismissedCount = updated.dismissedUncheckedCount
                if (previousDismissedCount != null && currentUncheckedCount > previousDismissedCount) {
                    updated = updated.copy(dismissed = false, dismissedUncheckedCount = null)
                    didRestoreDismissed = true
                } else if (previousDismissedCount == null || currentUncheckedCount < previousDismissedCount) {
                    updated = updated.copy(dismissedUncheckedCount = currentUncheckedCount)
                }
            }
            if (updated != record) {
                stateStore.writeSessions(
                    current.map { item -> if (item.sessionKey == checklistKey) updated else item },
                )
            }
            if (!updated.dismissed) {
                val progressBarStyle = stateStore.readChecklistProgressBarStyle(checklistId)
                renderPort.render(
                    snapshot = buildChecklistSnapshot(
                        record = updated,
                        progress = progress,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        progressBarStyle = progressBarStyle,
                        isSilentUpdate = isSilentUpdate && !didRestoreDismissed,
                    ),
                    mode = mode,
                )
            }
        }
    }

    private suspend fun reconcileLocked(
        rescheduleAlarms: Boolean,
        silentUpdates: Boolean = false,
    ) {
        val current = stateStore.readSessions()
        val alwaysOnSchedules = dataSource.getEnabledAlwaysOnLiveSchedules()
            .filter { LiveSessionWindowMath.isAlwaysOnLiveReminder(it) }
        if (current.isEmpty() && alwaysOnSchedules.isEmpty()) return

        val now = clock()
        val mode = stateStore.readChannelMode()
        val accentArgb = stateStore.readAccentArgb()
        val alwaysOnByKey = LinkedHashMap<String, ReminderEntity>(alwaysOnSchedules.size)
        for (schedule in alwaysOnSchedules) {
            val key = ActiveLiveSessionRecord.sessionKeyFor(
                checklistId = schedule.checklistId,
                itemId = schedule.itemId,
            )
            alwaysOnByKey[key] = schedule
        }
        val retained = ArrayList<ActiveLiveSessionRecord>(current.size + alwaysOnByKey.size)
        val handledKeys = HashSet<String>(current.size + alwaysOnByKey.size)
        var stateChanged = false

        for (record in current) {
            val matchingAlwaysOn = alwaysOnByKey[record.sessionKey]
            val itemId = record.itemId?.takeIf { it > 0L }

            if (record.isAlwaysOn && matchingAlwaysOn == null) {
                stateChanged = true
                handledKeys.add(record.sessionKey)
                if (itemId != null) {
                    undoTimerPort.cancelUndoFinalize(itemId)
                    alarmPort.cancelItemEndAlarm(itemId)
                    alarmPort.cancelItemExpiringWarnAlarm(itemId)
                    renderPort.cancelItem(itemId)
                } else {
                    alarmPort.cancelEndAlarm(record.checklistId)
                    alarmPort.cancelExpiringWarnAlarm(record.checklistId)
                    renderPort.cancel(record.checklistId)
                }
                continue
            }

            if (itemId != null) {
                val itemState = dataSource.getItemState(itemId)
                val isExpired = !record.isAlwaysOn && now >= record.endAtMillis
                if (isExpired || itemState == null || itemState.isArchived) {
                    stateChanged = true
                    if (!isExpired || matchingAlwaysOn == null) {
                        handledKeys.add(record.sessionKey)
                    }
                    undoTimerPort.cancelUndoFinalize(itemId)
                    alarmPort.cancelItemEndAlarm(itemId)
                    alarmPort.cancelItemExpiringWarnAlarm(itemId)
                    renderPort.cancelItem(itemId)
                    continue
                }

                handledKeys.add(record.sessionKey)
                val syncedEmoji = if (record.isAlwaysOn && matchingAlwaysOn != null) {
                    normalizeLiveIconSpec(matchingAlwaysOn.liveIconEmoji)
                } else {
                    normalizeLiveIconSpec(record.iconEmoji)
                }
                var workingRecord = if (syncedEmoji != record.iconEmoji) {
                    stateChanged = true
                    record.copy(iconEmoji = syncedEmoji)
                } else {
                    record
                }

                if (itemState.isChecked) {
                    val pendingAt = workingRecord.pendingCloseAtMillis
                    if (pendingAt == null || now >= pendingAt) {
                        stateChanged = true
                        undoTimerPort.cancelUndoFinalize(itemId)
                        alarmPort.cancelItemEndAlarm(itemId)
                        alarmPort.cancelItemExpiringWarnAlarm(itemId)
                        renderPort.cancelItem(itemId)
                        continue
                    }

                    retained.add(workingRecord)
                    if (rescheduleAlarms) {
                        val undoFallbackDelay = UNDO_FALLBACK_ALARM_DELAY_MS - UNDO_CLOSE_DELAY_MS
                        val fallbackAt = if (workingRecord.isAlwaysOn) {
                            pendingAt + undoFallbackDelay
                        } else {
                            minOf(workingRecord.endAtMillis, pendingAt + undoFallbackDelay)
                        }
                        if (fallbackAt > now) {
                            alarmPort.scheduleItemEndAlarm(workingRecord.checklistId, itemId, fallbackAt)
                        }
                        alarmPort.cancelItemExpiringWarnAlarm(itemId)
                    }
                    if (!workingRecord.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = workingRecord,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = accentArgb,
                                isPendingCloseUndo = true,
                                isSilentUpdate = true,
                            ),
                            mode = mode,
                        )
                    }
                    continue
                }

                // Item is unchecked.
                var didRestoreDismissed = false
                if (workingRecord.isAlwaysOn && workingRecord.dismissed && rescheduleAlarms) {
                    workingRecord = workingRecord.copy(dismissed = false)
                    stateChanged = true
                    didRestoreDismissed = true
                }
                if (workingRecord.pendingCloseAtMillis != null) {
                    undoTimerPort.cancelUndoFinalize(itemId)
                    val restored = workingRecord.copy(pendingCloseAtMillis = null)
                    retained.add(restored)
                    stateChanged = true
                    if (restored.isAlwaysOn) {
                        alarmPort.cancelItemEndAlarm(itemId)
                        alarmPort.cancelItemExpiringWarnAlarm(itemId)
                    } else {
                        alarmPort.scheduleItemEndAlarm(restored.checklistId, itemId, restored.endAtMillis)
                        syncExpiringWarnAlarm(record = restored, nowMillis = now)
                    }
                    if (!restored.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = restored,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = accentArgb,
                                isPendingCloseUndo = false,
                                isSilentUpdate = silentUpdates && !didRestoreDismissed,
                            ),
                            mode = mode,
                        )
                    }
                } else {
                    retained.add(workingRecord)
                    if (rescheduleAlarms) {
                        if (workingRecord.isAlwaysOn) {
                            alarmPort.cancelItemEndAlarm(itemId)
                            alarmPort.cancelItemExpiringWarnAlarm(itemId)
                        } else {
                            alarmPort.scheduleItemEndAlarm(workingRecord.checklistId, itemId, workingRecord.endAtMillis)
                            syncExpiringWarnAlarm(record = workingRecord, nowMillis = now)
                        }
                    }
                    if (!workingRecord.dismissed) {
                        renderPort.render(
                            snapshot = buildItemSnapshot(
                                record = workingRecord,
                                itemState = itemState,
                                nowMillis = now,
                                accentArgb = accentArgb,
                                isPendingCloseUndo = false,
                                isSilentUpdate = silentUpdates && !didRestoreDismissed,
                            ),
                            mode = mode,
                        )
                    }
                }
                continue
            }

            val progress = dataSource.getChecklistProgress(record.checklistId)
            val isExpired = !record.isAlwaysOn && now >= record.endAtMillis
            val shouldClose = isExpired ||
                progress == null ||
                progress.isAllChecked

            if (shouldClose) {
                stateChanged = true
                if (!isExpired || matchingAlwaysOn == null) {
                    handledKeys.add(record.sessionKey)
                }
                alarmPort.cancelEndAlarm(record.checklistId)
                alarmPort.cancelExpiringWarnAlarm(record.checklistId)
                renderPort.cancel(record.checklistId)
                continue
            }

            handledKeys.add(record.sessionKey)
            val syncedEmoji = if (record.isAlwaysOn && matchingAlwaysOn != null) {
                normalizeLiveIconSpec(matchingAlwaysOn.liveIconEmoji)
            } else {
                normalizeLiveIconSpec(record.iconEmoji)
            }
            val resolvedPreview = resolvePreviewItem(progress.resolvedUncheckedItems, record.previewItemId)
            val currentUncheckedCount = resolveUncheckedCount(progress)
            var normalizedRecord = record
            if (normalizedRecord.iconEmoji != syncedEmoji) {
                normalizedRecord = normalizedRecord.copy(iconEmoji = syncedEmoji)
                stateChanged = true
            }
            if (normalizedRecord.previewItemId != resolvedPreview?.itemId) {
                normalizedRecord = normalizedRecord.copy(previewItemId = resolvedPreview?.itemId)
                stateChanged = true
            }
            var didRestoreDismissed = false
            if (normalizedRecord.isAlwaysOn && normalizedRecord.dismissed) {
                val previousDismissedCount = normalizedRecord.dismissedUncheckedCount
                val shouldRestore = rescheduleAlarms ||
                    (previousDismissedCount != null && currentUncheckedCount > previousDismissedCount)
                if (shouldRestore) {
                    normalizedRecord = normalizedRecord.copy(
                        dismissed = false,
                        dismissedUncheckedCount = null,
                    )
                    stateChanged = true
                    didRestoreDismissed = true
                } else if (previousDismissedCount == null || currentUncheckedCount < previousDismissedCount) {
                    normalizedRecord = normalizedRecord.copy(
                        dismissedUncheckedCount = currentUncheckedCount,
                    )
                    stateChanged = true
                }
            }
            retained.add(normalizedRecord)
            if (rescheduleAlarms) {
                if (normalizedRecord.isAlwaysOn) {
                    alarmPort.cancelEndAlarm(normalizedRecord.checklistId)
                    alarmPort.cancelExpiringWarnAlarm(normalizedRecord.checklistId)
                } else {
                    alarmPort.scheduleEndAlarm(normalizedRecord.checklistId, normalizedRecord.endAtMillis)
                    syncExpiringWarnAlarm(record = normalizedRecord, nowMillis = now)
                }
            }
            if (!normalizedRecord.dismissed) {
                val progressBarStyle = stateStore.readChecklistProgressBarStyle(normalizedRecord.checklistId)
                renderPort.render(
                    snapshot = buildChecklistSnapshot(
                        record = normalizedRecord,
                        progress = progress,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        progressBarStyle = progressBarStyle,
                        isSilentUpdate = silentUpdates && !didRestoreDismissed,
                    ),
                    mode = mode,
                )
            }
        }

        // Reconcile enabled 24hr always-on schedules that currently have no active session
        // (e.g. item unchecked or auto-restored after 4s close, checklist reset, or boot restore).
        for ((key, schedule) in alwaysOnByKey) {
            if (key in handledKeys) continue
            val sanitizedEmoji = normalizeLiveIconSpec(schedule.liveIconEmoji)
            val scheduleItemId = schedule.itemId?.takeIf { it > 0L }
            if (scheduleItemId != null) {
                val itemState = dataSource.getItemState(scheduleItemId)
                if (itemState == null || itemState.isArchived || itemState.isChecked) {
                    continue
                }
                val resolvedChecklistId = itemState.checklistId.takeIf { it > 0L } ?: schedule.checklistId
                val newRecord = ActiveLiveSessionRecord(
                    checklistId = resolvedChecklistId,
                    startAtMillis = now,
                    endAtMillis = 0L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                    itemId = scheduleItemId,
                    iconEmoji = sanitizedEmoji,
                    pendingCloseAtMillis = null,
                    previewItemId = null,
                    isAlwaysOn = true,
                    dismissedUncheckedCount = null,
                )
                retained.add(newRecord)
                stateChanged = true
                alarmPort.cancelItemEndAlarm(scheduleItemId)
                alarmPort.cancelItemExpiringWarnAlarm(scheduleItemId)
                renderPort.render(
                    snapshot = buildItemSnapshot(
                        record = newRecord,
                        itemState = itemState,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        isPendingCloseUndo = false,
                        isSilentUpdate = silentUpdates,
                    ),
                    mode = mode,
                )
            } else {
                val progress = dataSource.getChecklistProgress(schedule.checklistId)
                if (progress == null || progress.isAllChecked) {
                    continue
                }
                val initialPreviewItemId = progress.resolvedUncheckedItems.firstOrNull()?.id
                val newRecord = ActiveLiveSessionRecord(
                    checklistId = schedule.checklistId,
                    startAtMillis = now,
                    endAtMillis = 0L,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = false,
                    itemId = null,
                    iconEmoji = sanitizedEmoji,
                    pendingCloseAtMillis = null,
                    previewItemId = initialPreviewItemId,
                    isAlwaysOn = true,
                    dismissedUncheckedCount = null,
                )
                retained.add(newRecord)
                stateChanged = true
                alarmPort.cancelEndAlarm(schedule.checklistId)
                alarmPort.cancelExpiringWarnAlarm(schedule.checklistId)
                val progressBarStyle = stateStore.readChecklistProgressBarStyle(schedule.checklistId)
                renderPort.render(
                    snapshot = buildChecklistSnapshot(
                        record = newRecord,
                        progress = progress,
                        nowMillis = now,
                        accentArgb = accentArgb,
                        progressBarStyle = progressBarStyle,
                        isSilentUpdate = silentUpdates,
                    ),
                    mode = mode,
                )
            }
        }

        if (stateChanged) {
            stateStore.writeSessions(retained)
        }
    }

    private fun normalizeLiveIconSpec(raw: String?): String? {
        return LiveIconSpec.decode(raw).encode()
    }

    private fun resolveUncheckedCount(progress: LiveChecklistProgress): Int {
        return if (progress.resolvedUncheckedItems.isNotEmpty()) {
            progress.resolvedUncheckedItems.size
        } else {
            (progress.totalCount - progress.checkedCount).coerceAtLeast(0)
        }
    }

    private fun buildChecklistSnapshot(
        record: ActiveLiveSessionRecord,
        progress: LiveChecklistProgress,
        nowMillis: Long,
        accentArgb: Int,
        progressBarStyle: LiveProgressBarStyle = LiveProgressBarStyle.CONTINUOUS,
        isSilentUpdate: Boolean = false,
    ): LiveSessionRenderSnapshot {
        val remainingMillis = if (record.isAlwaysOn) {
            0L
        } else {
            (record.endAtMillis - nowMillis).coerceAtLeast(0L)
        }
        val remainingMinutes = if (record.isAlwaysOn) {
            0L
        } else {
            ((remainingMillis + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE)
                .coerceAtLeast(1L)
        }
        val isExpiringSoon = !record.isAlwaysOn && remainingMillis in 1L..EXPIRING_WARN_LEAD_MILLIS
        val uncheckedItems = progress.resolvedUncheckedItems
        val resolvedPreview = resolvePreviewItem(uncheckedItems, record.previewItemId)
        val uncheckedCount = resolveUncheckedCount(progress)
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
            iconEmoji = normalizeLiveIconSpec(record.iconEmoji),
            isPendingCloseUndo = false,
            subtitle = null,
            nextUncheckedItemId = resolvedPreview?.itemId ?: progress.nextUncheckedItemId,
            nextUncheckedItemTitle = resolvedPreview?.title ?: progress.nextUncheckedItemTitle,
            currentPreviewItemId = resolvedPreview?.itemId,
            currentPreviewItemTitle = resolvedPreview?.title,
            previewIndex = resolvedPreview?.index ?: 0,
            uncheckedCount = uncheckedCount,
            progressBarStyle = progressBarStyle,
            isExpiringSoon = isExpiringSoon,
            isSilentUpdate = isSilentUpdate,
            isAlwaysOn = record.isAlwaysOn,
        )
    }

    private fun buildItemSnapshot(
        record: ActiveLiveSessionRecord,
        itemState: LiveItemState,
        nowMillis: Long,
        accentArgb: Int,
        isPendingCloseUndo: Boolean,
        isSilentUpdate: Boolean = false,
    ): LiveSessionRenderSnapshot {
        val remainingMillis = if (record.isAlwaysOn) {
            0L
        } else {
            (record.endAtMillis - nowMillis).coerceAtLeast(0L)
        }
        val remainingMinutes = if (record.isAlwaysOn) {
            0L
        } else {
            ((remainingMillis + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE)
                .coerceAtLeast(1L)
        }
        val isExpiringSoon = !record.isAlwaysOn &&
            !isPendingCloseUndo &&
            remainingMillis in 1L..EXPIRING_WARN_LEAD_MILLIS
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
            iconEmoji = normalizeLiveIconSpec(record.iconEmoji),
            isPendingCloseUndo = isPendingCloseUndo,
            subtitle = itemState.checklistTitle.takeIf { it.isNotBlank() },
            isExpiringSoon = isExpiringSoon,
            isSilentUpdate = isSilentUpdate || isPendingCloseUndo,
            isAlwaysOn = record.isAlwaysOn,
        )
    }

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
        const val UNDO_CLOSE_DELAY_MS = 4_000L
        const val UNDO_FALLBACK_ALARM_DELAY_MS = 5_000L
        const val EXTEND_DURATION_MILLIS = 30L * MILLIS_PER_MINUTE
        const val EXPIRING_WARN_LEAD_MILLIS = 30L * MILLIS_PER_MINUTE
    }
}

/**
 * 軌道 A（Live Session）進程級單例協調門面：
 * 透過共用 Mutex 序列化與 45ms 防抖合併高頻 DB 變更，避免通知閃爍或系統限流。
 */
object LiveSessionCoordinator {

    const val DURATION_1_HOUR_MINUTES = 60L
    const val DEFAULT_MANUAL_DURATION_MINUTES = 120L
    const val DURATION_4_HOURS_MINUTES = 240L
    const val SYNC_DEBOUNCE_MS = 45L
    const val UNDO_CLOSE_DELAY_MS = LiveSessionCoordinatorEngine.UNDO_CLOSE_DELAY_MS
    const val UNDO_FALLBACK_ALARM_DELAY_MS = LiveSessionCoordinatorEngine.UNDO_FALLBACK_ALARM_DELAY_MS
    const val EXTEND_DURATION_MILLIS = LiveSessionCoordinatorEngine.EXTEND_DURATION_MILLIS
    const val EXPIRING_WARN_LEAD_MILLIS = LiveSessionCoordinatorEngine.EXPIRING_WARN_LEAD_MILLIS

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

    suspend fun startAlwaysOnSession(
        context: Context,
        checklistId: Long,
        itemId: Long? = null,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus {
        return createEngine(context).startAlwaysOnSession(
            checklistId = checklistId,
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

    suspend fun cycleChecklistPreview(
        context: Context,
        checklistId: Long,
        delta: Int,
    ): Boolean {
        return createEngine(context).cycleChecklistPreview(
            checklistId = checklistId,
            delta = delta,
        )
    }

    suspend fun extendSession30m(
        context: Context,
        checklistId: Long,
        itemId: Long? = null,
    ): Boolean {
        return createEngine(context).extendSession30m(
            checklistId = checklistId,
            itemId = itemId,
        )
    }

    suspend fun handleExpiringWarningAlarm(
        context: Context,
        checklistId: Long,
        expectedEndAtMillis: Long,
        itemId: Long? = null,
    ): Boolean {
        return createEngine(context).handleExpiringWarningAlarm(
            checklistId = checklistId,
            expectedEndAtMillis = expectedEndAtMillis,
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
        disableAlwaysOnSchedule: Boolean = false,
    ): Boolean {
        return createEngine(context).stopSession(
            checklistId = checklistId,
            expectedEndAtMillis = expectedEndAtMillis,
            itemId = itemId,
            disableAlwaysOnSchedule = disableAlwaysOnSchedule,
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

    suspend fun syncAllActiveSessionsNow(
        context: Context,
        silent: Boolean = false,
    ) {
        cancelPendingDebounce()
        createEngine(context).syncAllActiveSessionsNow(silent = silent)
    }

    suspend fun updateChecklistLiveIconEmoji(
        context: Context,
        checklistId: Long,
        iconEmoji: String?,
    ): Boolean {
        return createEngine(context).updateChecklistLiveIconEmoji(
            checklistId = checklistId,
            iconEmoji = iconEmoji,
        )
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

    override suspend fun getEnabledAlwaysOnLiveSchedules(): List<ReminderEntity> {
        val reminderDao = AppDatabase.getInstance(appContext).reminderDao()
        return reminderDao.getEnabledReminders()
            .filter { LiveSessionWindowMath.isAlwaysOnLiveReminder(it) }
    }

    override suspend fun disableAlwaysOnLiveSchedule(
        checklistId: Long,
        itemId: Long?,
    ): Boolean {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return false
        val db = AppDatabase.getInstance(appContext)
        val reminderDao = db.reminderDao()
        val removed = db.withTransaction {
            val existing = if (validItemId == null) {
                reminderDao.getChecklistLevelSchedule(checklistId, ReminderEntity.KIND_LIVE_UPDATE)
            } else {
                reminderDao.getItemLevelReminder(validItemId, ReminderEntity.KIND_LIVE_UPDATE)
            }
            if (existing != null && LiveSessionWindowMath.isAlwaysOnLiveReminder(existing)) {
                reminderDao.deleteReminderById(existing.id)
                existing
            } else {
                null
            }
        }
        if (removed != null) {
            ReminderScheduler.cancelReminder(appContext, removed.id)
            NotificationHelper.cancelNotificationForReminder(appContext, removed.id)
            return true
        }
        return false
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

    override suspend fun readChecklistProgressBarStyle(checklistId: Long): LiveProgressBarStyle {
        return runSuspendCatching {
            prefsRepo.readChecklistLiveProgressStyle(checklistId)
        }.getOrDefault(LiveProgressBarStyle.CONTINUOUS)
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

    override fun scheduleExpiringWarnAlarm(
        checklistId: Long,
        warnAtMillis: Long,
        endAtMillis: Long,
    ) {
        ReminderScheduler.scheduleLiveSessionExpiringWarn(
            context = appContext,
            checklistId = checklistId,
            warnAtMillis = warnAtMillis,
            endAtMillis = endAtMillis,
        )
    }

    override fun cancelExpiringWarnAlarm(checklistId: Long) {
        ReminderScheduler.cancelLiveSessionExpiringWarn(
            context = appContext,
            checklistId = checklistId,
        )
    }

    override fun scheduleItemExpiringWarnAlarm(
        checklistId: Long,
        itemId: Long,
        warnAtMillis: Long,
        endAtMillis: Long,
    ) {
        ReminderScheduler.scheduleLiveSessionExpiringWarn(
            context = appContext,
            checklistId = checklistId,
            warnAtMillis = warnAtMillis,
            endAtMillis = endAtMillis,
            itemId = itemId,
        )
    }

    override fun cancelItemExpiringWarnAlarm(itemId: Long) {
        ReminderScheduler.cancelLiveSessionExpiringWarn(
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
