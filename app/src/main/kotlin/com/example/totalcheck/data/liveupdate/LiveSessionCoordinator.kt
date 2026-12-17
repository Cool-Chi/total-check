package com.example.totalcheck.data.liveupdate

import android.content.Context
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.theme.CorePaletteArgb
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
) {
    val isAllChecked: Boolean
        get() = totalCount > 0 && checkedCount >= totalCount
}

enum class LiveSessionStartStatus {
    STARTED,
    ALREADY_COMPLETED,
    CHECKLIST_NOT_FOUND,
    INVALID_WINDOW,
}

interface LiveSessionDataSource {
    suspend fun getChecklistProgress(checklistId: Long): LiveChecklistProgress?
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
}

interface LiveSessionRenderPort {
    fun render(snapshot: LiveSessionRenderSnapshot, mode: LiveUpdateChannelMode): LiveSurfaceBackend?
    fun cancel(checklistId: Long)
}

/**
 * 純 Kotlin 可測之軌道 A（Live Session）生命週期協調核心引擎：
 * 以單一 Mutex 序列化所有狀態轉換與通知推送，確保過期、全勾完自動收島與 DISMISSED 不重彈規則一致。
 */
class LiveSessionCoordinatorEngine(
    private val dataSource: LiveSessionDataSource,
    private val stateStore: LiveSessionStateStore,
    private val alarmPort: LiveSessionAlarmPort,
    private val renderPort: LiveSessionRenderPort,
    private val clock: () -> Long = System::currentTimeMillis,
    private val mutex: Mutex = Mutex(),
) {

    suspend fun startScheduledSession(
        checklistId: Long,
        endAtMillis: Long,
    ): LiveSessionStartStatus = startSessionInternal(
        checklistId = checklistId,
        endAtMillis = endAtMillis,
        source = LiveSessionSource.SCHEDULED,
    )

    suspend fun startManualSession(
        checklistId: Long,
        durationMinutes: Long = LiveSessionCoordinator.DEFAULT_MANUAL_DURATION_MINUTES,
    ): LiveSessionStartStatus {
        if (durationMinutes <= 0L) return LiveSessionStartStatus.INVALID_WINDOW
        val endAtMillis = clock() + durationMinutes * MILLIS_PER_MINUTE
        return startSessionInternal(
            checklistId = checklistId,
            endAtMillis = endAtMillis,
            source = LiveSessionSource.MANUAL,
        )
    }

    suspend fun stopSession(
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
    ): Boolean {
        if (checklistId <= 0L) return false
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val existing = current.firstOrNull { it.checklistId == checklistId }
            if (expectedEndAtMillis != null &&
                existing != null &&
                existing.endAtMillis > expectedEndAtMillis &&
                now < existing.endAtMillis
            ) {
                return@withLock false
            }

            if (existing != null) {
                stateStore.writeSessions(current.filterNot { it.checklistId == checklistId })
            }
            alarmPort.cancelEndAlarm(checklistId)
            renderPort.cancel(checklistId)
            true
        }
    }

    suspend fun markSessionDismissed(
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
    ): Boolean {
        if (checklistId <= 0L) return false
        return mutex.withLock {
            val now = clock()
            val current = stateStore.readSessions()
            val existing = current.firstOrNull { it.checklistId == checklistId } ?: return@withLock false
            if (expectedEndAtMillis != null && existing.endAtMillis != expectedEndAtMillis) {
                return@withLock false
            }

            if (now >= existing.endAtMillis) {
                stateStore.writeSessions(current.filterNot { it.checklistId == checklistId })
                alarmPort.cancelEndAlarm(checklistId)
                renderPort.cancel(checklistId)
                return@withLock true
            }

            val updated = current.map { record ->
                if (record.checklistId == checklistId) {
                    record.copy(dismissed = true)
                } else {
                    record
                }
            }
            stateStore.writeSessions(updated)
            renderPort.cancel(checklistId)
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
    ): LiveSessionStartStatus {
        if (checklistId <= 0L) return LiveSessionStartStatus.INVALID_WINDOW
        return mutex.withLock {
            val now = clock()
            if (endAtMillis <= now) {
                return@withLock LiveSessionStartStatus.INVALID_WINDOW
            }

            val progress = dataSource.getChecklistProgress(checklistId)
            if (progress == null) {
                cleanupSingleLocked(checklistId)
                return@withLock LiveSessionStartStatus.CHECKLIST_NOT_FOUND
            }
            if (progress.isAllChecked) {
                cleanupSingleLocked(checklistId)
                return@withLock LiveSessionStartStatus.ALREADY_COMPLETED
            }

            val newRecord = ActiveLiveSessionRecord(
                checklistId = checklistId,
                startAtMillis = now,
                endAtMillis = endAtMillis,
                source = source,
                dismissed = false,
            )
            val current = stateStore.readSessions()
            val next = current.filterNot { it.checklistId == checklistId } + newRecord
            stateStore.writeSessions(next)

            alarmPort.scheduleEndAlarm(checklistId, endAtMillis)

            val mode = stateStore.readChannelMode()
            val accentArgb = stateStore.readAccentArgb()
            renderPort.render(
                snapshot = buildSnapshot(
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

    private suspend fun cleanupSingleLocked(checklistId: Long) {
        val current = stateStore.readSessions()
        if (current.any { it.checklistId == checklistId }) {
            stateStore.writeSessions(current.filterNot { it.checklistId == checklistId })
        }
        alarmPort.cancelEndAlarm(checklistId)
        renderPort.cancel(checklistId)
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
                    snapshot = buildSnapshot(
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

    private fun buildSnapshot(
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
        )
    }

    companion object {
        private const val MILLIS_PER_MINUTE = 60_000L
    }
}

/**
 * 軌道 A（Live Session）進程級單例協調門面：
 * 透過共用 Mutex 序列化與 45ms 防抖合併高頻 DB 變更，避免通知閃爍或系統限流。
 */
object LiveSessionCoordinator {

    const val DEFAULT_MANUAL_DURATION_MINUTES = 60L
    const val SYNC_DEBOUNCE_MS = 45L

    private val coordinatorMutex = Mutex()
    private val debounceLock = Any()
    private var debounceJob: Job? = null
    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val router = LiveSurfaceRendererRouter()

    suspend fun startScheduledSession(
        context: Context,
        checklistId: Long,
        endAtMillis: Long,
    ): LiveSessionStartStatus {
        return createEngine(context).startScheduledSession(
            checklistId = checklistId,
            endAtMillis = endAtMillis,
        )
    }

    suspend fun startManualSession(
        context: Context,
        checklistId: Long,
        durationMinutes: Long = DEFAULT_MANUAL_DURATION_MINUTES,
    ): LiveSessionStartStatus {
        return createEngine(context).startManualSession(
            checklistId = checklistId,
            durationMinutes = durationMinutes,
        )
    }

    suspend fun stopSession(
        context: Context,
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
    ): Boolean {
        return createEngine(context).stopSession(
            checklistId = checklistId,
            expectedEndAtMillis = expectedEndAtMillis,
        )
    }

    suspend fun markSessionDismissed(
        context: Context,
        checklistId: Long,
        expectedEndAtMillis: Long? = null,
    ): Boolean {
        return createEngine(context).markSessionDismissed(
            checklistId = checklistId,
            expectedEndAtMillis = expectedEndAtMillis,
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
        )
    }
}

private class AndroidLiveSessionDataSource(
    private val appContext: Context,
) : LiveSessionDataSource {
    override suspend fun getChecklistProgress(checklistId: Long): LiveChecklistProgress? {
        val dao = AppDatabase.getInstance(appContext).checklistDao()
        val checklist = dao.getChecklistById(checklistId) ?: return null
        val activeItems = dao.getItemsByChecklist(checklistId).filterNot { it.isArchived }
        val checkedCount = activeItems.count { it.isChecked }
        return LiveChecklistProgress(
            checklistId = checklist.id,
            title = checklist.name,
            checkedCount = checkedCount,
            totalCount = activeItems.size,
        )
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
}
