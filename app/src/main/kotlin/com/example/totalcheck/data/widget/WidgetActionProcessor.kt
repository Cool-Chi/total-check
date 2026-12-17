package com.example.totalcheck.data.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.os.SystemClock
import androidx.room.withTransaction
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.AndroidLiveUpdateSyncPort
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.ItemStatusLogEntity
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Handles synchronous hot-path (< 3ms) and cold-start widget commands, ripple delay
 * scheduling, two-stage reset confirmation, and FIFO transactional persistence via
 * [WidgetSnapshotStore.pipeline].
 */
internal object WidgetActionProcessor {

    private const val RESET_CONFIRM_WINDOW_MS = 5_000L
    private const val RESET_CONFIRM_REVERT_DELAY_MS = 5_050L
    private const val TOGGLE_RIPPLE_DELAY_MS = 260L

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
        WidgetSnapshotStore.cachedAppContext = appContext
        val stepAndPersist: Pair<FastCommandStep, Deferred<Result<Unit>>?> =
            synchronized(WidgetSnapshotStore.snapshotLock) {
                val current = WidgetSnapshotStore.currentSnapshotLocked() ?: return false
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
                    WidgetSnapshotStore.pipeline.submitPersist(
                        action = { persist(appContext) },
                        loadRollbackSnapshot = {
                            val activeIds = runCatching { WidgetSnapshotStore.getAllActiveWidgetIds(appContext) }
                                .getOrDefault(IntArray(0))
                            if (activeIds.isEmpty()) {
                                null
                            } else {
                                WidgetSnapshotStore.loadSnapshotFromStorage(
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
            val expectedToggleGen = step.toggleGeneration
            onScheduleAsync { ctx ->
                delay(step.delayForRippleMs)
                val latestSnapshot = synchronized(WidgetSnapshotStore.snapshotLock) {
                    if (WidgetSnapshotStore.toggleGenerationByWidget[appWidgetId] == expectedToggleGen) {
                        WidgetSnapshotStore.currentSnapshotLocked()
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
                DirectWidgetRenderer.renderSingleWidgetById(
                    context = appContext,
                    appWidgetId = targetId,
                    snapshot = step.nextSnapshot,
                    isContentFlip = step.isContentFlip,
                    isFilterFlip = step.isFilterFlip,
                )
            } else {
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
            synchronized(WidgetSnapshotStore.snapshotLock) {
                if (WidgetSnapshotStore.resetGenerationByWidget[appWidgetId] == step.stage1Generation &&
                    WidgetSnapshotStore.resetConfirmChecklistByWidget[appWidgetId] == step.stage1ChecklistId
                ) {
                    WidgetSnapshotStore.resetConfirmDeadlineByWidget[appWidgetId] =
                        SystemClock.elapsedRealtime() + RESET_CONFIRM_WINDOW_MS
                    WidgetSnapshotStore.resetRevertJobByWidget[appWidgetId]?.cancel()
                    val expectedGen = step.stage1Generation
                    WidgetSnapshotStore.resetRevertJobByWidget[appWidgetId] =
                        WidgetSnapshotStore.scope.launch {
                            delay(RESET_CONFIRM_REVERT_DELAY_MS)
                            WidgetSnapshotStore.revertResetConfirmIfMatching(
                                appContext = appContext,
                                appWidgetId = appWidgetId,
                                expectedGeneration = expectedGen,
                            )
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
        WidgetSnapshotStore.cachedAppContext = appContext
        WidgetSnapshotStore.ensureInitialized(appContext)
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
        WidgetSnapshotStore.cachedAppContext = appContext
        WidgetSnapshotStore.scope.launch {
            try {
                runSuspendCatching { work(appContext) }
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
                WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
                val nextToggleGen = (WidgetSnapshotStore.toggleGenerationByWidget[appWidgetId] ?: 0L) + 1L
                WidgetSnapshotStore.toggleGenerationByWidget[appWidgetId] = nextToggleGen
                val nextItemsMap = current.itemsByChecklist.toMutableMap().apply {
                    put(activeId, updatedList)
                }
                val nextStatesMap = current.widgetStates.toMutableMap().apply {
                    put(appWidgetId, widgetState.copy(isResetConfirmActive = false))
                }
                val nextSnapshot = current.copy(
                    itemsByChecklist = nextItemsMap,
                    widgetStates = nextStatesMap,
                )
                WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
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
                                updatedAt = now,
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
                                    occurredAt = now,
                                )
                            )
                        }
                        AndroidLiveUpdateSyncPort(ctx).notifyDataChanged()
                    },
                )
            }

            TotalCheckWidgetReceiver.CMD_TOGGLE_FILTER -> {
                val nextFilter = !widgetState.showUncheckedOnly
                WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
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
                WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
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
                WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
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
                WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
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
                WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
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
                WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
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
                val isConfirming = WidgetSnapshotStore.resetConfirmChecklistByWidget[appWidgetId] == targetId &&
                    nowElapsed < (WidgetSnapshotStore.resetConfirmDeadlineByWidget[appWidgetId] ?: 0L) &&
                    widgetState.isResetConfirmActive

                if (isConfirming) {
                    WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
                    val nextSnapshot = withResetChecklist(current, appWidgetId, targetId)
                    WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
                    FastCommandStep(
                        nextSnapshot = nextSnapshot,
                        persistAction = { ctx -> persistResetChecklistInTx(ctx, targetId) },
                    )
                } else {
                    WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
                    val gen = WidgetSnapshotStore.resetGenerationByWidget[appWidgetId] ?: 1L
                    WidgetSnapshotStore.resetConfirmChecklistByWidget[appWidgetId] = targetId
                    WidgetSnapshotStore.resetConfirmDeadlineByWidget[appWidgetId] =
                        nowElapsed + RESET_CONFIRM_WINDOW_MS
                    val nextStatesMap = current.widgetStates.toMutableMap().apply {
                        put(appWidgetId, widgetState.copy(isResetConfirmActive = true))
                    }
                    val nextSnapshot = current.copy(widgetStates = nextStatesMap)
                    WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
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
                WidgetSnapshotStore.clearResetConfirmLocked(appWidgetId)
                val nextSnapshot = withResetChecklist(current, appWidgetId, targetId)
                WidgetSnapshotStore.setSnapshotLocked(nextSnapshot)
                FastCommandStep(
                    nextSnapshot = nextSnapshot,
                    persistAction = { ctx -> persistResetChecklistInTx(ctx, targetId) },
                )
            }

            else -> null
        }
    }

    private suspend fun persistResetChecklistInTx(ctx: Context, targetId: Long) {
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
                        occurredAt = now,
                    )
                }
                db.itemStatusLogDao().insertLogs(logs)
            }
        }
        AndroidLiveUpdateSyncPort(ctx).notifyDataChanged()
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
            put(sourceWidgetId, sourceState.copy(isResetConfirmActive = false))
        }
        return snapshot.copy(
            itemsByChecklist = nextItemsMap,
            widgetStates = nextStatesMap,
        )
    }
}
