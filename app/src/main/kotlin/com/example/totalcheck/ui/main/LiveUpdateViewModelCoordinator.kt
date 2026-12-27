package com.example.totalcheck.ui.main

import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.liveupdate.LiveSessionCoordinator
import com.example.totalcheck.data.liveupdate.LiveSessionStartStatus
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.liveupdate.QuickAddSyncOutcome
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates Live Update state (Track A live sessions + Track B quick-add notification +
 * channel mode) for MainViewModel while keeping all logic pure-JVM testable via ports.
 */
internal class LiveUpdateViewModelCoordinator(
    private val scope: CoroutineScope,
    private val repository: MainRepositoryPort,
    private val preferences: MainPreferencesPort,
    private val liveUpdatePort: MainLiveUpdatePort,
    private val itemsByChecklistProvider: () -> Map<Long, List<CheckItemEntity>>,
) {
    val liveUpdateState: StateFlow<MainLiveUpdateState> = combine(
        preferences.activeLiveSessions,
        preferences.quickAddNotificationSettings,
        preferences.liveUpdateChannelMode,
        preferences.checklistLiveProgressStyles,
    ) { sessions, quickAddSettings, channelMode, progressStyles ->
        val visibleSessions = sessions.filterNot { it.dismissed }
        MainLiveUpdateState(
            activeSessionsByChecklistId = visibleSessions
                .asSequence()
                .filterNot { it.isItemSession }
                .associateBy { it.checklistId },
            activeSessions = visibleSessions,
            quickAddSettings = quickAddSettings,
            channelMode = channelMode,
            checklistLiveProgressStyles = progressStyles,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainLiveUpdateState(),
    )

    fun startManualLiveSession(
        checklistId: Long,
        durationMinutes: Long = LiveSessionCoordinator.DEFAULT_MANUAL_DURATION_MINUTES,
        onResult: (ManualLiveSessionStartOutcome) -> Unit = {},
    ) {
        if (checklistId <= 0L) {
            onResult(ManualLiveSessionStartOutcome.Failed)
            return
        }
        scope.launch {
            val cachedItems = itemsByChecklistProvider()[checklistId]
            val activeItems = cachedItems
                ?: runSuspendCatching {
                    repository.getItemsByChecklist(checklistId).filterNot { it.isArchived }
                }.getOrElse {
                    onResult(ManualLiveSessionStartOutcome.Failed)
                    return@launch
                }

            if (activeItems.isEmpty()) {
                onResult(ManualLiveSessionStartOutcome.EmptyChecklist)
                return@launch
            }
            if (activeItems.all { it.isChecked }) {
                onResult(ManualLiveSessionStartOutcome.AlreadyCompleted)
                return@launch
            }

            val status = runSuspendCatching {
                liveUpdatePort.startManualSession(
                    checklistId = checklistId,
                    durationMinutes = durationMinutes,
                )
            }.getOrNull()

            val outcome = when (status) {
                LiveSessionStartStatus.STARTED -> ManualLiveSessionStartOutcome.Started
                LiveSessionStartStatus.ALREADY_COMPLETED -> ManualLiveSessionStartOutcome.AlreadyCompleted
                LiveSessionStartStatus.CHECKLIST_NOT_FOUND,
                LiveSessionStartStatus.INVALID_WINDOW,
                null,
                -> ManualLiveSessionStartOutcome.Failed
            }
            onResult(outcome)
        }
    }

    fun stopLiveSession(
        checklistId: Long,
        onStopped: (Boolean) -> Unit = {},
    ) {
        if (checklistId <= 0L) {
            onStopped(false)
            return
        }
        scope.launch {
            val stopped = runSuspendCatching {
                liveUpdatePort.stopSession(checklistId)
            }.getOrDefault(false)
            onStopped(stopped)
        }
    }

    fun updateQuickAddNotification(
        enabled: Boolean,
        checklistId: Long,
        onSynced: (QuickAddSyncOutcome?) -> Unit = {},
    ) {
        val normalizedId = if (checklistId > 0L) checklistId else -1L
        scope.launch {
            val outcome = runSuspendCatching {
                preferences.setQuickAddNotificationSettings(
                    enabled = enabled,
                    checklistId = normalizedId,
                )
                liveUpdatePort.syncQuickAddNotificationNow()
            }.getOrNull()
            onSynced(outcome)
        }
    }

    fun setLiveUpdateChannelMode(
        mode: LiveUpdateChannelMode,
        onUpdated: () -> Unit = {},
    ) {
        scope.launch {
            runSuspendCatching {
                preferences.setLiveUpdateChannelMode(mode)
                liveUpdatePort.syncActiveSessionsNow()
            }
            onUpdated()
        }
    }

    fun setChecklistLiveProgressStyle(
        checklistId: Long,
        style: LiveProgressBarStyle,
        onUpdated: () -> Unit = {},
    ) {
        if (checklistId <= 0L) {
            onUpdated()
            return
        }
        scope.launch {
            runSuspendCatching {
                preferences.setChecklistLiveProgressStyle(checklistId, style)
                val sessions = preferences.activeLiveSessions.first()
                val hasActiveChecklistSession = sessions.any { record ->
                    !record.dismissed &&
                        !record.isItemSession &&
                        record.checklistId == checklistId
                }
                if (hasActiveChecklistSession) {
                    liveUpdatePort.syncActiveSessionsSilent()
                }
            }
            onUpdated()
        }
    }

    suspend fun syncScheduledLiveSessionAfterSave(saved: ReminderEntity) {
        val isLiveEligibleKind = saved.scheduleKind == ReminderEntity.KIND_REMINDER ||
            saved.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
        if (!isLiveEligibleKind) return
        if (LiveSessionWindowMath.isAlwaysOnLiveReminder(saved) ||
            (saved.isEnabled && saved.liveUpdateEnabled && saved.windowEndMinuteOfDay != null)
        ) {
            val status = runSuspendCatching {
                liveUpdatePort.evaluateAndStartIfInWindow(saved)
            }.getOrNull()
            if (status == LiveSessionStartStatus.INVALID_WINDOW) {
                stopScheduledLiveSessionIfActive(
                    checklistId = saved.checklistId,
                    itemId = saved.itemId,
                )
            }
        } else {
            stopScheduledLiveSessionIfActive(
                checklistId = saved.checklistId,
                itemId = saved.itemId,
            )
        }
    }

    suspend fun stopScheduledLiveSessionForReminder(reminder: ReminderEntity?) {
        if (reminder == null) return
        val isLiveEligibleKind = reminder.scheduleKind == ReminderEntity.KIND_REMINDER ||
            reminder.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
        if (!isLiveEligibleKind) return
        stopScheduledLiveSessionIfActive(
            checklistId = reminder.checklistId,
            itemId = reminder.itemId,
        )
    }

    private suspend fun stopScheduledLiveSessionIfActive(
        checklistId: Long,
        itemId: Long?,
    ) {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return
        val targetKey = ActiveLiveSessionRecord.sessionKeyFor(
            checklistId = checklistId,
            itemId = validItemId,
        )
        val sessions = runSuspendCatching {
            preferences.activeLiveSessions.first()
        }.getOrDefault(emptyList())
        val hasScheduledSession = sessions.any { record ->
            record.sessionKey == targetKey && record.source == LiveSessionSource.SCHEDULED
        }
        if (hasScheduledSession) {
            runSuspendCatching {
                liveUpdatePort.stopSession(
                    checklistId = checklistId,
                    itemId = validItemId,
                )
            }
        }
    }
}
