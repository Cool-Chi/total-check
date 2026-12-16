package com.example.totalcheck.data.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.repository.ChecklistRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WidgetInstanceState(
    val selectedChecklistId: Long? = null,
    val showUncheckedOnly: Boolean = false,
    val isResetConfirmActive: Boolean = false,
    val checklistFlipSlot: Int = 0,
)

/**
 * Pure-Kotlin FIFO serialization pipeline for widget persistence and storage refreshes.
 * Guarantees that any refresh enqueued after an optimistic mutation waits until the
 * mutation has persisted (or rolled back from storage on failure), preventing stale DB
 * reads from overwriting optimistic widget snapshots.
 */
internal class WidgetMutationPipeline<T>(
    scope: CoroutineScope,
    private val applySnapshot: (T) -> Unit,
    private val onRollbackRendered: (T) -> Unit = {},
    private val onRefreshRendered: (T) -> Unit = {},
) {
    private sealed interface Command<T> {
        data class Persist<T>(
            val action: suspend () -> Unit,
            val loadRollbackSnapshot: suspend () -> T?,
            val completion: CompletableDeferred<Result<Unit>>,
        ) : Command<T>

        data class Refresh<T>(
            val loadSnapshot: suspend () -> T?,
            val completion: CompletableDeferred<Unit>,
        ) : Command<T>
    }

    private val channel = Channel<Command<T>>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (cmd in channel) {
                when (cmd) {
                    is Command.Persist -> handlePersist(cmd)
                    is Command.Refresh -> handleRefreshWithCoalescing(cmd)
                }
            }
        }
    }

    private suspend fun handlePersist(cmd: Command.Persist<T>) {
        val result = runCatching { cmd.action() }
        if (result.isFailure) {
            val error = result.exceptionOrNull()
            if (error is CancellationException) {
                cmd.completion.cancel(error)
                throw error
            }
            val rollbackResult = runCatching {
                cmd.loadRollbackSnapshot()?.let { recovered ->
                    applySnapshot(recovered)
                    onRollbackRendered(recovered)
                }
            }
            val rollbackErr = rollbackResult.exceptionOrNull()
            if (rollbackErr is CancellationException) {
                cmd.completion.cancel(rollbackErr)
                throw rollbackErr
            }
        }
        cmd.completion.complete(result)
    }

    private suspend fun handleRefreshWithCoalescing(first: Command.Refresh<T>) {
        var latestRefresh = first
        val coalescedCompletions = mutableListOf(first.completion)
        var nextPersist: Command.Persist<T>? = null

        while (true) {
            val next = channel.tryReceive().getOrNull() ?: break
            when (next) {
                is Command.Refresh -> {
                    latestRefresh = next
                    coalescedCompletions.add(next.completion)
                }
                is Command.Persist -> {
                    nextPersist = next
                    break
                }
            }
        }

        val refreshResult = runCatching {
            latestRefresh.loadSnapshot()?.let { refreshed ->
                applySnapshot(refreshed)
                onRefreshRendered(refreshed)
            }
        }
        val refreshErr = refreshResult.exceptionOrNull()
        if (refreshErr is CancellationException) {
            coalescedCompletions.forEach { it.cancel(refreshErr) }
            throw refreshErr
        }
        coalescedCompletions.forEach { it.complete(Unit) }

        if (nextPersist != null) {
            handlePersist(nextPersist)
        }
    }

    fun submitPersist(
        action: suspend () -> Unit,
        loadRollbackSnapshot: suspend () -> T?,
    ): Deferred<Result<Unit>> {
        val completion = CompletableDeferred<Result<Unit>>()
        channel.trySend(
            Command.Persist(
                action = action,
                loadRollbackSnapshot = loadRollbackSnapshot,
                completion = completion,
            )
        )
        return completion
    }

    suspend fun enqueueRefresh(loadSnapshot: suspend () -> T?) {
        val completion = CompletableDeferred<Unit>()
        channel.trySend(
            Command.Refresh(
                loadSnapshot = loadSnapshot,
                completion = completion,
            )
        )
        completion.await()
    }
}

data class WidgetUiSnapshot(
    val checklists: List<ChecklistEntity>,
    val itemsByChecklist: Map<Long, List<CheckItemEntity>>,
    val widgetStates: Map<Int, WidgetInstanceState> = emptyMap(),
    val themeConfig: ThemeConfig = ThemeConfig(isDarkMode = true, useDynamicColor = false),
    val remindersByChecklist: Map<Long, WidgetReminderSummary> = emptyMap(),
    val displayConfigsByChecklist: Map<Long, ChecklistDisplayConfig> = emptyMap(),
) {
    fun stateForWidget(appWidgetId: Int): WidgetInstanceState =
        widgetStates[appWidgetId] ?: WidgetInstanceState()

    fun resolveActiveChecklist(appWidgetId: Int): ChecklistEntity? {
        val preferredId = widgetStates[appWidgetId]?.selectedChecklistId
        return checklists.firstOrNull { it.id == preferredId } ?: checklists.firstOrNull()
    }

    fun itemsForChecklist(checklistId: Long): List<CheckItemEntity> =
        itemsByChecklist[checklistId].orEmpty()

    fun reminderSummaryForChecklist(checklistId: Long): WidgetReminderSummary =
        remindersByChecklist[checklistId] ?: WidgetReminderSummary()

    fun displayConfigForChecklist(checklistId: Long): ChecklistDisplayConfig =
        displayConfigsByChecklist[checklistId] ?: ChecklistDisplayConfig()
}

/**
 * In-memory snapshot cache, FIFO mutation/refresh pipeline, orphan widget preference pruning,
 * and two-stage reset confirmation timer bookkeeping shared by [WidgetSyncManager] and
 * [WidgetActionProcessor].
 */
internal object WidgetSnapshotStore {

    private const val NOTIFY_DEBOUNCE_MS = 45L

    private val coroutineExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + coroutineExceptionHandler)
    val snapshotLock = Any()

    private var notifyDebounceJob: Job? = null

    private val _snapshotFlow = MutableStateFlow<WidgetUiSnapshot?>(null)
    val snapshotFlow: StateFlow<WidgetUiSnapshot?> = _snapshotFlow.asStateFlow()

    @Volatile
    private var overrideThemeConfig: ThemeConfig? = null

    @Volatile
    var cachedAppContext: Context? = null

    val resetConfirmChecklistByWidget = mutableMapOf<Int, Long>()
    val resetConfirmDeadlineByWidget = mutableMapOf<Int, Long>()
    val resetGenerationByWidget = mutableMapOf<Int, Long>()
    val resetRevertJobByWidget = mutableMapOf<Int, Job>()
    val toggleGenerationByWidget = mutableMapOf<Int, Long>()

    val pipeline = WidgetMutationPipeline<WidgetUiSnapshot>(
        scope = scope,
        applySnapshot = { refreshed ->
            mergeAndStoreRefreshedSnapshot(refreshed)
        },
        onRollbackRendered = { recovered ->
            val ctx = cachedAppContext ?: return@WidgetMutationPipeline
            val snapshotToRender = synchronized(snapshotLock) { _snapshotFlow.value } ?: recovered
            runCatching {
                DirectWidgetRenderer.renderAll(
                    context = ctx,
                    snapshot = snapshotToRender,
                    isContentFlip = false,
                    isFilterFlip = false,
                )
            }
        },
        onRefreshRendered = { refreshed ->
            val ctx = cachedAppContext ?: return@WidgetMutationPipeline
            val snapshotToRender = synchronized(snapshotLock) { _snapshotFlow.value } ?: refreshed
            runCatching {
                DirectWidgetRenderer.renderAll(
                    context = ctx,
                    snapshot = snapshotToRender,
                    isContentFlip = false,
                    isFilterFlip = false,
                )
            }
        },
    )

    fun currentSnapshotLocked(): WidgetUiSnapshot? = _snapshotFlow.value

    fun setSnapshotLocked(snapshot: WidgetUiSnapshot?) {
        _snapshotFlow.value = snapshot
    }

    fun getAllActiveWidgetIds(context: Context): IntArray {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        val manager = AppWidgetManager.getInstance(appContext)
        val gridIds = manager.getAppWidgetIds(
            ComponentName(appContext, TotalCheckWidgetReceiver::class.java)
        )
        val counterIds = manager.getAppWidgetIds(
            ComponentName(appContext, TotalCheckCounterWidgetReceiver::class.java)
        )
        return gridIds + counterIds
    }

    suspend fun ensureInitialized(context: Context): WidgetUiSnapshot {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        _snapshotFlow.value?.let { return it }
        // Seed initial data outside the pipeline so any notifyDataChanged cannot re-enter.
        runSuspendCatching {
            val db = AppDatabase.getInstance(appContext)
            val dao = db.checklistDao()
            if (dao.getChecklistCount() == 0) {
                ChecklistRepository(appContext, dao, db.reminderDao()).seedInitialDataIfNeeded()
            }
        }
        pipeline.enqueueRefresh {
            if (_snapshotFlow.value != null) {
                null
            } else {
                loadSnapshotFromStorage(
                    appContext = appContext,
                    preserveResetState = false,
                )
            }
        }
        return _snapshotFlow.value ?: loadSnapshotFromStorage(
            appContext = appContext,
            preserveResetState = false,
        ).also { loaded ->
            synchronized(snapshotLock) {
                if (_snapshotFlow.value == null) {
                    _snapshotFlow.value = loaded
                }
            }
        }
    }

    fun onThemeChanged(context: Context, newThemeConfig: ThemeConfig) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        overrideThemeConfig = newThemeConfig
        if (getAllActiveWidgetIds(appContext).isEmpty()) {
            synchronized(snapshotLock) {
                _snapshotFlow.value = null
            }
            return
        }
        val updatedSnapshot = synchronized(snapshotLock) {
            _snapshotFlow.value?.let { current ->
                current.copy(themeConfig = newThemeConfig).also {
                    _snapshotFlow.value = it
                }
            }
        }
        if (updatedSnapshot != null) {
            scope.launch {
                runCatching {
                    DirectWidgetRenderer.renderAll(
                        context = appContext,
                        snapshot = updatedSnapshot,
                        isContentFlip = false,
                        isFilterFlip = false,
                    )
                }
            }
        } else {
            notifyDataChanged(appContext)
        }
    }

    fun notifyDataChanged(context: Context) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        synchronized(snapshotLock) {
            notifyDebounceJob?.cancel()
            notifyDebounceJob = scope.launch {
                delay(NOTIFY_DEBOUNCE_MS)
                notifyDataChangedNow(appContext)
            }
        }
    }

    suspend fun notifyDataChangedNow(context: Context) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        synchronized(snapshotLock) {
            notifyDebounceJob?.cancel()
            notifyDebounceJob = null
        }
        pipeline.enqueueRefresh {
            val activeIdsResult = runCatching { getAllActiveWidgetIds(appContext) }
            val activeWidgetIds = activeIdsResult.getOrNull() ?: return@enqueueRefresh null
            runSuspendCatching {
                UserPreferencesRepository(appContext)
                    .pruneOrphanWidgetPreferences(activeWidgetIds.toSet())
            }
            if (activeWidgetIds.isEmpty()) {
                synchronized(snapshotLock) {
                    _snapshotFlow.value = null
                }
                return@enqueueRefresh null
            }
            loadSnapshotFromStorage(
                appContext = appContext,
                preserveResetState = true,
                activeWidgetIds = activeWidgetIds,
            )
        }
    }

    fun onWidgetsDeleted(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        cachedAppContext = appContext
        clearInMemoryWidgetStates(appWidgetIds)
        scope.launch {
            runSuspendCatching {
                UserPreferencesRepository(appContext).clearWidgetPreferences(appWidgetIds)
            }
        }
    }

    suspend fun onWidgetsDeletedNow(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        cachedAppContext = appContext
        clearInMemoryWidgetStates(appWidgetIds)
        runSuspendCatching {
            UserPreferencesRepository(appContext).clearWidgetPreferences(appWidgetIds)
        }
    }

    fun revertResetConfirmIfMatching(
        appContext: Context,
        appWidgetId: Int,
        expectedGeneration: Long,
    ) {
        val nextSnapshot = synchronized(snapshotLock) {
            if (resetGenerationByWidget[appWidgetId] != expectedGeneration) return
            clearResetConfirmLocked(appWidgetId)
            val current = _snapshotFlow.value ?: return
            val state = current.stateForWidget(appWidgetId)
            if (!state.isResetConfirmActive) return
            val nextStatesMap = current.widgetStates.toMutableMap().apply {
                put(appWidgetId, state.copy(isResetConfirmActive = false))
            }
            current.copy(widgetStates = nextStatesMap).also {
                _snapshotFlow.value = it
            }
        }
        runCatching {
            DirectWidgetRenderer.renderSingleWidgetById(
                context = appContext,
                appWidgetId = appWidgetId,
                snapshot = nextSnapshot,
                isContentFlip = false,
                isFilterFlip = false,
            )
        }
    }

    fun clearResetConfirmLocked(appWidgetId: Int) {
        resetGenerationByWidget[appWidgetId] = (resetGenerationByWidget[appWidgetId] ?: 0L) + 1L
        resetConfirmChecklistByWidget.remove(appWidgetId)
        resetConfirmDeadlineByWidget.remove(appWidgetId)
        resetRevertJobByWidget.remove(appWidgetId)?.cancel()
    }

    suspend fun loadSnapshotFromStorage(
        appContext: Context,
        preserveResetState: Boolean,
        activeWidgetIds: IntArray = getAllActiveWidgetIds(appContext),
    ): WidgetUiSnapshot = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(appContext)
        val dao = db.checklistDao()
        val reminderDao = db.reminderDao()
        val prefsRepo = UserPreferencesRepository(appContext)
        val loadedChecklists = dao.getAllChecklists()
        val loadedPrefs = prefsRepo.readAllWidgetStates(activeWidgetIds)
        val loadedItems = dao.getAllItems().filter { !it.isArchived }
        val diskThemeConfig = prefsRepo.themeConfig.first()
        val loadedReminders = reminderDao.getEnabledReminders()
        val diskDisplayConfigs = prefsRepo.readAllChecklistDisplayConfigs()

        val pendingOverride = overrideThemeConfig
        val effectiveThemeConfig = if (pendingOverride != null) {
            if (diskThemeConfig == pendingOverride) {
                overrideThemeConfig = null
            }
            pendingOverride
        } else {
            diskThemeConfig
        }
        val itemsByChecklist = loadedItems.groupBy { it.checklistId }
        val remindersByChecklist = buildWidgetReminderSummaries(loadedReminders)
        val now = SystemClock.elapsedRealtime()
        val states = loadedPrefs.mapValues { (widgetId, prefs) ->
            val resolvedChecklist = loadedChecklists.firstOrNull { it.id == prefs.selectedChecklistId }
                ?: loadedChecklists.firstOrNull()
            val keepConfirm = preserveResetState &&
                resolvedChecklist != null &&
                resetConfirmChecklistByWidget[widgetId] == resolvedChecklist.id &&
                now < (resetConfirmDeadlineByWidget[widgetId] ?: 0L)
            WidgetInstanceState(
                selectedChecklistId = prefs.selectedChecklistId,
                showUncheckedOnly = prefs.showUncheckedOnly,
                isResetConfirmActive = keepConfirm,
            )
        }
        WidgetUiSnapshot(
            checklists = loadedChecklists,
            itemsByChecklist = itemsByChecklist,
            widgetStates = states,
            themeConfig = effectiveThemeConfig,
            remindersByChecklist = remindersByChecklist,
            displayConfigsByChecklist = diskDisplayConfigs,
        )
    }

    private fun mergeAndStoreRefreshedSnapshot(refreshed: WidgetUiSnapshot): WidgetUiSnapshot {
        return synchronized(snapshotLock) {
            val previous = _snapshotFlow.value
            val now = SystemClock.elapsedRealtime()
            val mergedStates = refreshed.widgetStates.mapValues { (widgetId, state) ->
                val prevState = previous?.stateForWidget(widgetId)
                val activeId = refreshed.resolveActiveChecklist(widgetId)?.id
                val stillConfirming = activeId != null &&
                    resetConfirmChecklistByWidget[widgetId] == activeId &&
                    now < (resetConfirmDeadlineByWidget[widgetId] ?: 0L) &&
                    (prevState?.isResetConfirmActive == true)
                if (!stillConfirming) {
                    clearResetConfirmLocked(widgetId)
                }
                state.copy(
                    isResetConfirmActive = stillConfirming,
                    checklistFlipSlot = prevState?.checklistFlipSlot ?: 0,
                )
            }
            refreshed.copy(widgetStates = mergedStates).also {
                _snapshotFlow.value = it
            }
        }
    }

    private fun clearInMemoryWidgetStates(appWidgetIds: IntArray) {
        synchronized(snapshotLock) {
            for (id in appWidgetIds) {
                clearResetConfirmLocked(id)
                toggleGenerationByWidget.remove(id)
            }
            val current = _snapshotFlow.value
            if (current != null) {
                val nextMap = current.widgetStates.toMutableMap().apply {
                    for (id in appWidgetIds) remove(id)
                }
                _snapshotFlow.value = current.copy(widgetStates = nextMap)
            }
        }
    }
}
