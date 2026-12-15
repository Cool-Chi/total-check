package com.example.totalcheck.data.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.room.withTransaction
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.ReminderFormatter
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

data class WidgetReminderSummary(
    val checklistReminder: ReminderEntity? = null,
    val activeItemRemindersByItemId: Map<Long, ReminderEntity> = emptyMap(),
    val activeAutoRestoreItemIds: Set<Long> = emptySet(),
) {
    val hasAnyActiveReminder: Boolean
        get() = (checklistReminder != null && checklistReminder.isEnabled) ||
            activeItemRemindersByItemId.isNotEmpty()

    val primaryTimeText: String?
        get() = checklistReminder?.takeIf { it.isEnabled }?.let {
            ReminderFormatter.formatTime(it.hour, it.minute)
        } ?: activeItemRemindersByItemId.values.firstOrNull()?.let {
            ReminderFormatter.formatTime(it.hour, it.minute)
        }
}

internal fun buildWidgetReminderSummaries(
    enabledReminders: List<ReminderEntity>,
): Map<Long, WidgetReminderSummary> {
    return enabledReminders
        .filter { it.isEnabled }
        .groupBy { it.checklistId }
        .mapValues { (_, list) ->
            val normalReminders = list.filter { it.scheduleKind == ReminderEntity.KIND_REMINDER }
            val checklistReminder = normalReminders.firstOrNull { it.itemId == null }
            val itemReminders = normalReminders.mapNotNull { r ->
                r.itemId?.let { itemId -> itemId to r }
            }.toMap()
            val autoRestoreItemIds = list
                .asSequence()
                .filter { it.scheduleKind == ReminderEntity.KIND_AUTO_RESTORE }
                .mapNotNull { it.itemId }
                .toSet()
            WidgetReminderSummary(
                checklistReminder = checklistReminder,
                activeItemRemindersByItemId = itemReminders,
                activeAutoRestoreItemIds = autoRestoreItemIds,
            )
        }
}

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

object WidgetSyncManager {

    private const val RESET_CONFIRM_WINDOW_MS = 5_000L
    private const val RESET_CONFIRM_REVERT_DELAY_MS = 5_050L
    private const val TOGGLE_RIPPLE_DELAY_MS = 260L
    private const val NOTIFY_DEBOUNCE_MS = 45L

    private val coroutineExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + coroutineExceptionHandler)
    private val snapshotLock = Any()
    private var notifyDebounceJob: Job? = null

    private val _snapshotFlow = MutableStateFlow<WidgetUiSnapshot?>(null)
    val snapshotFlow: StateFlow<WidgetUiSnapshot?> = _snapshotFlow.asStateFlow()

    @Volatile
    private var overrideThemeConfig: ThemeConfig? = null

    @Volatile
    private var cachedAppContext: Context? = null

    private val resetConfirmChecklistByWidget = mutableMapOf<Int, Long>()
    private val resetConfirmDeadlineByWidget = mutableMapOf<Int, Long>()
    private val resetGenerationByWidget = mutableMapOf<Int, Long>()
    private val resetRevertJobByWidget = mutableMapOf<Int, Job>()
    private val toggleGenerationByWidget = mutableMapOf<Int, Long>()

    private val pipeline = WidgetMutationPipeline<WidgetUiSnapshot>(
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
        runCatching {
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
            runCatching {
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
            runCatching {
                UserPreferencesRepository(appContext).clearWidgetPreferences(appWidgetIds)
            }
        }
    }

    suspend fun onWidgetsDeletedNow(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        cachedAppContext = appContext
        clearInMemoryWidgetStates(appWidgetIds)
        runCatching {
            UserPreferencesRepository(appContext).clearWidgetPreferences(appWidgetIds)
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

    /**
     * Synchronous < 3ms hot path called directly inside BroadcastReceiver.onReceive().
     * Returns true if snapshot was already warm in memory and handled; false if a cold DB load is required.
     */
    fun tryHandleFastCommand(
        context: Context,
        appWidgetId: Int,
        command: String,
        itemId: Long,
        checklistId: Long,
        direction: Int,
        onScheduleAsync: (suspend (Context) -> Unit) -> Unit,
    ): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return true
        val appContext = context.applicationContext
        cachedAppContext = appContext
        val stepAndPersist: Pair<FastCommandStep, Deferred<Result<Unit>>?> = synchronized(snapshotLock) {
            val current = _snapshotFlow.value ?: return false
            val computed = computeCommandStepLocked(
                current = current,
                appWidgetId = appWidgetId,
                command = command,
                itemId = itemId,
                checklistId = checklistId,
                direction = direction,
            ) ?: return true // Command is a valid no-op on warm snapshot.
            // Enqueue persistence synchronously inside snapshotLock so any subsequent
            // notifyDataChangedNow() is strictly ordered AFTER this persist in the FIFO channel.
            val deferred = computed.persistAction?.let { persist ->
                pipeline.submitPersist(
                    action = { persist(appContext) },
                    loadRollbackSnapshot = {
                        val activeIds = runCatching { getAllActiveWidgetIds(appContext) }
                            .getOrDefault(IntArray(0))
                        if (activeIds.isEmpty()) {
                            null
                        } else {
                            loadSnapshotFromStorage(
                                appContext = appContext,
                                preserveResetState = true,
                                activeWidgetIds = activeIds,
                            )
                        }
                    },
                )
            }
            computed to deferred
        }
        val (step, persistDeferred) = stepAndPersist

        if (step.delayForRippleMs > 0L) {
            // Allow Launcher's local <ripple> feedback to bloom before replacing RemoteViews.
            val expectedToggleGen = step.toggleGeneration
            onScheduleAsync { ctx ->
                delay(step.delayForRippleMs)
                val latestSnapshot = synchronized(snapshotLock) {
                    if (toggleGenerationByWidget[appWidgetId] == expectedToggleGen) {
                        _snapshotFlow.value
                    } else {
                        null
                    }
                }
                if (latestSnapshot != null) {
                    runCatching {
                        DirectWidgetRenderer.renderAll(
                            context = ctx,
                            snapshot = latestSnapshot,
                            isContentFlip = false,
                            isFilterFlip = false,
                        )
                    }
                }
                persistDeferred?.await()
            }
        } else {
            val targetId = step.targetAppWidgetId
            if (targetId != null) {
                // Pure panel control event: update ONLY the interacted widget instance.
                DirectWidgetRenderer.renderSingleWidgetById(
                    context = appContext,
                    appWidgetId = targetId,
                    snapshot = step.nextSnapshot,
                    isContentFlip = step.isContentFlip,
                    isFilterFlip = step.isFilterFlip,
                )
            } else {
                // Underlying data mutation event: sync all widgets on the home screen.
                DirectWidgetRenderer.renderAll(
                    context = appContext,
                    snapshot = step.nextSnapshot,
                    isContentFlip = false,
                    isFilterFlip = false,
                )
            }
            if (persistDeferred != null) {
                onScheduleAsync {
                    persistDeferred.await()
                }
            }
        }

        if (step.stage1Generation != 0L) {
            synchronized(snapshotLock) {
                if (resetGenerationByWidget[appWidgetId] == step.stage1Generation &&
                    resetConfirmChecklistByWidget[appWidgetId] == step.stage1ChecklistId
                ) {
                    resetConfirmDeadlineByWidget[appWidgetId] =
                        SystemClock.elapsedRealtime() + RESET_CONFIRM_WINDOW_MS
                    resetRevertJobByWidget[appWidgetId]?.cancel()
                    val expectedGen = step.stage1Generation
                    resetRevertJobByWidget[appWidgetId] = scope.launch {
                        delay(RESET_CONFIRM_REVERT_DELAY_MS)
                        revertResetConfirmIfMatching(appContext, appWidgetId, expectedGen)
                    }
                }
            }
        }

        return true
    }

    suspend fun handleColdCommand(
        context: Context,
        appWidgetId: Int,
        command: String,
        itemId: Long,
        checklistId: Long,
        direction: Int,
    ) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        ensureInitialized(appContext)
        var pendingAsync: (suspend (Context) -> Unit)? = null
        val didRunFast = tryHandleFastCommand(
            context = appContext,
            appWidgetId = appWidgetId,
            command = command,
            itemId = itemId,
            checklistId = checklistId,
            direction = direction,
            onScheduleAsync = { work -> pendingAsync = work },
        )
        if (didRunFast) {
            pendingAsync?.invoke(appContext)
        }
    }

    fun launchAsyncWithPendingResult(
        context: Context,
        pendingResult: BroadcastReceiver.PendingResult,
        work: suspend (Context) -> Unit,
    ) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        scope.launch {
            try {
                runCatching { work(appContext) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun computeCommandStepLocked(
        current: WidgetUiSnapshot,
        appWidgetId: Int,
        command: String,
        itemId: Long,
        checklistId: Long,
        direction: Int,
    ): FastCommandStep? {
        val widgetState = current.stateForWidget(appWidgetId)
        val activeChecklist = current.resolveActiveChecklist(appWidgetId)

        return when (command) {
            TotalCheckWidgetReceiver.CMD_TOGGLE_ITEM -> {
                if (itemId <= 0L) return null
                val activeId = activeChecklist?.id ?: return null
                val listItems = current.itemsByChecklist[activeId].orEmpty()
                var resolvedChecked: Boolean? = null
                val updatedList = listItems.map { item ->
                    if (item.id == itemId) {
                        val next = !item.isChecked
                        resolvedChecked = next
                        item.copy(isChecked = next)
                    } else {
                        item
                    }
                }
                val finalChecked = resolvedChecked ?: return null
                clearResetConfirmLocked(appWidgetId)
                val nextToggleGen = (toggleGenerationByWidget[appWidgetId] ?: 0L) + 1L
                toggleGenerationByWidget[appWidgetId] = nextToggleGen
                val nextItemsMap = current.itemsByChecklist.toMutableMap().apply {
                    put(activeId, updatedList)
                }
                val nextStatesMap = current.widgetStates.toMutableMap().apply {
                    put(
                        appWidgetId,
                        widgetState.copy(
                            isResetConfirmActive = false,
                        )
                    )
                }
                val nextSnapshot = current.copy(
                    itemsByChecklist = nextItemsMap,
                    widgetStates = nextStatesMap,
                )
                _snapshotFlow.value = nextSnapshot
                FastCommandStep(
                    nextSnapshot = nextSnapshot,
                    delayForRippleMs = TOGGLE_RIPPLE_DELAY_MS,
                    toggleGeneration = nextToggleGen,
                    persistAction = { ctx ->
                        val now = System.currentTimeMillis()
                        val db = AppDatabase.getInstance(ctx)
                        db.withTransaction {
                            db.checklistDao().updateItemChecked(
                                itemId = itemId,
                                isChecked = finalChecked,
                                updatedAt = now
                            )
                            db.itemStatusLogDao().insertLog(
                                ItemStatusLogEntity(
                                    itemId = itemId,
                                    checklistId = activeId,
                                    actionType = if (finalChecked) {
                                        ItemStatusLogEntity.ActionType.CHECKED
                                    } else {
                                        ItemStatusLogEntity.ActionType.UNCHECKED
                                    },
                                    previousValue = (!finalChecked).toString(),
                                    newValue = finalChecked.toString(),
                                    occurredAt = now
                                )
                            )
                        }
                    },
                )
            }

            TotalCheckWidgetReceiver.CMD_TOGGLE_FILTER -> {
                val nextFilter = !widgetState.showUncheckedOnly
                clearResetConfirmLocked(appWidgetId)
                val nextFlipSlot = 1 - (widgetState.checklistFlipSlot and 1)
                val nextStatesMap = current.widgetStates.toMutableMap().apply {
                    put(
                        appWidgetId,
                        widgetState.copy(
                            showUncheckedOnly = nextFilter,
                            isResetConfirmActive = false,
                            checklistFlipSlot = nextFlipSlot,
                        )
                    )
                }
                val nextSnapshot = current.copy(widgetStates = nextStatesMap)
                _snapshotFlow.value = nextSnapshot
                FastCommandStep(
                    nextSnapshot = nextSnapshot,
                    targetAppWidgetId = appWidgetId,
                    isContentFlip = true,
                    isFilterFlip = true,
                    persistAction = { ctx ->
                        UserPreferencesRepository(ctx)
                            .setWidgetShowUncheckedOnly(appWidgetId, nextFilter)
                    },
                )
            }

            TotalCheckWidgetReceiver.CMD_SHOW_ALL -> {
                clearResetConfirmLocked(appWidgetId)
                val didChangeFilter = widgetState.showUncheckedOnly
                val nextFlipSlot = if (didChangeFilter) {
                    1 - (widgetState.checklistFlipSlot and 1)
                } else {
                    widgetState.checklistFlipSlot and 1
                }
                val nextStatesMap = current.widgetStates.toMutableMap().apply {
                    put(
                        appWidgetId,
                        widgetState.copy(
                            showUncheckedOnly = false,
                            isResetConfirmActive = false,
                            checklistFlipSlot = nextFlipSlot,
                        )
                    )
                }
                val nextSnapshot = current.copy(widgetStates = nextStatesMap)
                _snapshotFlow.value = nextSnapshot
                FastCommandStep(
                    nextSnapshot = nextSnapshot,
                    targetAppWidgetId = appWidgetId,
                    isContentFlip = didChangeFilter,
                    isFilterFlip = didChangeFilter,
                    persistAction = { ctx ->
                        UserPreferencesRepository(ctx)
                            .setWidgetShowUncheckedOnly(appWidgetId, false)
                    },
                )
            }

            TotalCheckWidgetReceiver.CMD_SWITCH_CHECKLIST -> {
                val checklists = current.checklists
                if (checklists.size <= 1) return null
                val referenceId = checklistId.takeIf { it > 0L } ?: activeChecklist?.id
                val currentIdx = checklists.indexOfFirst { it.id == referenceId }.let {
                    if (it < 0) 0 else it
                }
                val nextIdx = Math.floorMod(currentIdx + direction, checklists.size)
                val targetChecklist = checklists[nextIdx]
                val didSwitch = targetChecklist.id != activeChecklist?.id
                clearResetConfirmLocked(appWidgetId)
                val nextFlipSlot = if (didSwitch) {
                    1 - (widgetState.checklistFlipSlot and 1)
                } else {
                    widgetState.checklistFlipSlot and 1
                }
                val nextStatesMap = current.widgetStates.toMutableMap().apply {
                    put(
                        appWidgetId,
                        widgetState.copy(
                            selectedChecklistId = targetChecklist.id,
                            isResetConfirmActive = false,
                            checklistFlipSlot = nextFlipSlot,
                        )
                    )
                }
                val nextSnapshot = current.copy(widgetStates = nextStatesMap)
                _snapshotFlow.value = nextSnapshot
                FastCommandStep(
                    nextSnapshot = nextSnapshot,
                    targetAppWidgetId = appWidgetId,
                    isContentFlip = didSwitch,
                    persistAction = { ctx ->
                        UserPreferencesRepository(ctx)
                            .setWidgetSelectedChecklistId(appWidgetId, targetChecklist.id)
                    },
                )
            }

            TotalCheckWidgetReceiver.CMD_RESET_STAGE -> {
                val targetId = checklistId.takeIf { it > 0L } ?: activeChecklist?.id ?: return null
                val nowElapsed = SystemClock.elapsedRealtime()
                val isConfirming = resetConfirmChecklistByWidget[appWidgetId] == targetId &&
                    nowElapsed < (resetConfirmDeadlineByWidget[appWidgetId] ?: 0L) &&
                    widgetState.isResetConfirmActive

                if (isConfirming) {
                    clearResetConfirmLocked(appWidgetId)
                    val nextSnapshot = withResetChecklist(current, appWidgetId, targetId)
                    _snapshotFlow.value = nextSnapshot
                    FastCommandStep(
                        nextSnapshot = nextSnapshot,
                        persistAction = { ctx ->
                            val now = System.currentTimeMillis()
                            val db = AppDatabase.getInstance(ctx)
                            db.withTransaction {
                                val dao = db.checklistDao()
                                val checkedIds = dao.getCheckedItemIds(targetId)
                                dao.resetChecklistItems(targetId, updatedAt = now)
                                if (checkedIds.isNotEmpty()) {
                                    val logs = checkedIds.map { id ->
                                        ItemStatusLogEntity(
                                            itemId = id,
                                            checklistId = targetId,
                                            actionType = ItemStatusLogEntity.ActionType.RESET,
                                            previousValue = "true",
                                            newValue = "false",
                                            occurredAt = now
                                        )
                                    }
                                    db.itemStatusLogDao().insertLogs(logs)
                                }
                            }
                        },
                    )
                } else {
                    clearResetConfirmLocked(appWidgetId)
                    val gen = resetGenerationByWidget[appWidgetId] ?: 1L
                    resetConfirmChecklistByWidget[appWidgetId] = targetId
                    resetConfirmDeadlineByWidget[appWidgetId] = nowElapsed + RESET_CONFIRM_WINDOW_MS
                    val nextStatesMap = current.widgetStates.toMutableMap().apply {
                        put(appWidgetId, widgetState.copy(isResetConfirmActive = true))
                    }
                    val nextSnapshot = current.copy(widgetStates = nextStatesMap)
                    _snapshotFlow.value = nextSnapshot
                    FastCommandStep(
                        nextSnapshot = nextSnapshot,
                        targetAppWidgetId = appWidgetId,
                        stage1Generation = gen,
                        stage1ChecklistId = targetId,
                    )
                }
            }

            TotalCheckWidgetReceiver.CMD_FORCE_RESET -> {
                val targetId = checklistId.takeIf { it > 0L } ?: activeChecklist?.id ?: return null
                clearResetConfirmLocked(appWidgetId)
                val nextSnapshot = withResetChecklist(current, appWidgetId, targetId)
                _snapshotFlow.value = nextSnapshot
                FastCommandStep(
                    nextSnapshot = nextSnapshot,
                    persistAction = { ctx ->
                        val now = System.currentTimeMillis()
                        val db = AppDatabase.getInstance(ctx)
                        db.withTransaction {
                            val dao = db.checklistDao()
                            val checkedIds = dao.getCheckedItemIds(targetId)
                            dao.resetChecklistItems(targetId, updatedAt = now)
                            if (checkedIds.isNotEmpty()) {
                                val logs = checkedIds.map { id ->
                                    ItemStatusLogEntity(
                                        itemId = id,
                                        checklistId = targetId,
                                        actionType = ItemStatusLogEntity.ActionType.RESET,
                                        previousValue = "true",
                                        newValue = "false",
                                        occurredAt = now
                                    )
                                }
                                db.itemStatusLogDao().insertLogs(logs)
                            }
                        }
                    },
                )
            }

            else -> null
        }
    }

    private fun withResetChecklist(
        snapshot: WidgetUiSnapshot,
        sourceWidgetId: Int,
        checklistId: Long,
    ): WidgetUiSnapshot {
        val listItems = snapshot.itemsByChecklist[checklistId].orEmpty()
        val resetItems = listItems.map { item ->
            if (item.isChecked) item.copy(isChecked = false) else item
        }
        val nextItemsMap = snapshot.itemsByChecklist.toMutableMap().apply {
            put(checklistId, resetItems)
        }
        val sourceState = snapshot.stateForWidget(sourceWidgetId)
        val nextStatesMap = snapshot.widgetStates.toMutableMap().apply {
            put(
                sourceWidgetId,
                sourceState.copy(isResetConfirmActive = false)
            )
        }
        return snapshot.copy(
            itemsByChecklist = nextItemsMap,
            widgetStates = nextStatesMap,
        )
    }

    private fun revertResetConfirmIfMatching(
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

    private fun clearResetConfirmLocked(appWidgetId: Int) {
        resetGenerationByWidget[appWidgetId] = (resetGenerationByWidget[appWidgetId] ?: 0L) + 1L
        resetConfirmChecklistByWidget.remove(appWidgetId)
        resetConfirmDeadlineByWidget.remove(appWidgetId)
        resetRevertJobByWidget.remove(appWidgetId)?.cancel()
    }

    private suspend fun loadSnapshotFromStorage(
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

    private data class FastCommandStep(
        val nextSnapshot: WidgetUiSnapshot,
        val targetAppWidgetId: Int? = null,
        val isContentFlip: Boolean = false,
        val isFilterFlip: Boolean = false,
        val delayForRippleMs: Long = 0L,
        val toggleGeneration: Long = 0L,
        val persistAction: (suspend (Context) -> Unit)? = null,
        val stage1Generation: Long = 0L,
        val stage1ChecklistId: Long = 0L,
    )
}
