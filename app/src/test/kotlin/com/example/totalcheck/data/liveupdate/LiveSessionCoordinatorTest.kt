package com.example.totalcheck.data.liveupdate

import android.content.Context
import com.example.totalcheck.data.common.PendingIntentRequestCodes
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.reminder.AlarmGateway
import com.example.totalcheck.data.reminder.AlarmTarget
import com.example.totalcheck.data.reminder.ReminderScheduleEngine
import com.example.totalcheck.data.theme.CorePaletteArgb
import com.example.totalcheck.data.theme.ThemeColorMath
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [LiveSessionCoordinatorEngine], [QuickAddNotificationEngine],
 * [LiveSurfaceRendererRouter], [LiveAccentColorResolver], and Live Session end alarm scheduling.
 */
class LiveSessionCoordinatorTest {

    private class FakeDataSource : LiveSessionDataSource, QuickAddDataSource {
        val checklists = LinkedHashMap<Long, LiveChecklistProgress>()
        val items = LinkedHashMap<Long, LiveItemState>()
        val orderedChecklistItems = LinkedHashMap<Long, MutableList<CheckItemEntity>>()

        fun registerChecklistItems(
            checklistId: Long,
            title: String,
            entities: List<CheckItemEntity>,
        ) {
            orderedChecklistItems[checklistId] = entities.toMutableList()
            checklists[checklistId] = buildChecklistProgressFromItems(checklistId, title, entities)
            for (entity in entities) {
                items[entity.id] = LiveItemState(
                    itemId = entity.id,
                    checklistId = entity.checklistId,
                    itemLabel = entity.label,
                    checklistTitle = title,
                    isChecked = entity.isChecked,
                    isArchived = entity.isArchived,
                )
            }
        }

        override suspend fun getChecklistProgress(checklistId: Long): LiveChecklistProgress? {
            val base = checklists[checklistId] ?: return null
            val listItems = orderedChecklistItems[checklistId]
            return if (listItems != null) {
                buildChecklistProgressFromItems(checklistId, base.title, listItems)
            } else {
                base
            }
        }

        override suspend fun getItemState(itemId: Long): LiveItemState? =
            items[itemId]

        override suspend fun setItemChecked(itemId: Long, isChecked: Boolean): Boolean {
            val existing = items[itemId] ?: return false
            if (existing.isArchived) return false
            if (existing.isChecked != isChecked) {
                items[itemId] = existing.copy(isChecked = isChecked)
                val listItems = orderedChecklistItems[existing.checklistId]
                if (listItems != null) {
                    val idx = listItems.indexOfFirst { it.id == itemId }
                    if (idx >= 0) {
                        listItems[idx] = listItems[idx].copy(isChecked = isChecked)
                    }
                    val parentTitle = checklists[existing.checklistId]?.title ?: existing.checklistTitle
                    checklists[existing.checklistId] = buildChecklistProgressFromItems(
                        checklistId = existing.checklistId,
                        title = parentTitle,
                        items = listItems,
                    )
                } else {
                    val parent = checklists[existing.checklistId]
                    if (parent != null) {
                        val delta = if (isChecked) 1 else -1
                        checklists[existing.checklistId] = parent.copy(
                            checkedCount = (parent.checkedCount + delta).coerceIn(0, parent.totalCount),
                        )
                    }
                }
            }
            return true
        }

        val alwaysOnSchedules = ArrayList<ReminderEntity>()
        val disabledAlwaysOnTargets = ArrayList<Pair<Long, Long?>>()

        override suspend fun getAllChecklistsWithProgress(): List<LiveChecklistProgress> =
            checklists.values.toList()

        override suspend fun getEnabledAlwaysOnLiveSchedules(): List<ReminderEntity> =
            alwaysOnSchedules.filter {
                it.isEnabled &&
                    it.liveUpdateEnabled &&
                    it.scheduleKind == "LIVE_UPDATE" &&
                    it.windowEndMinuteOfDay == null
            }

        override suspend fun disableAlwaysOnLiveSchedule(checklistId: Long, itemId: Long?): Boolean {
            disabledAlwaysOnTargets.add(checklistId to itemId)
            return alwaysOnSchedules.removeAll {
                it.checklistId == checklistId &&
                    it.itemId == itemId &&
                    it.scheduleKind == "LIVE_UPDATE" &&
                    it.windowEndMinuteOfDay == null
            }
        }
    }

    private class FakeSessionStore(
        var channelMode: LiveUpdateChannelMode = LiveUpdateChannelMode.AUTO,
        var accentArgb: Int = CorePaletteArgb.DARK_PRIMARY,
    ) : LiveSessionStateStore {
        var sessions: List<ActiveLiveSessionRecord> = emptyList()
        val progressStyles = LinkedHashMap<Long, LiveProgressBarStyle>()

        override suspend fun readSessions(): List<ActiveLiveSessionRecord> = sessions

        override suspend fun writeSessions(records: List<ActiveLiveSessionRecord>) {
            sessions = records
        }

        override suspend fun readChannelMode(): LiveUpdateChannelMode = channelMode

        override suspend fun readAccentArgb(): Int = accentArgb

        override suspend fun readChecklistProgressBarStyle(checklistId: Long): LiveProgressBarStyle =
            progressStyles[checklistId] ?: LiveProgressBarStyle.CONTINUOUS
    }

    private class FakeAlarmPort : LiveSessionAlarmPort {
        val scheduled = ArrayList<Pair<Long, Long>>()
        val cancelled = ArrayList<Long>()
        val itemScheduled = ArrayList<Triple<Long, Long, Long>>()
        val itemCancelled = ArrayList<Long>()
        val warnScheduled = ArrayList<Triple<Long, Long, Long>>()
        val warnCancelled = ArrayList<Long>()
        val itemWarnScheduled = ArrayList<List<Long>>()
        val itemWarnCancelled = ArrayList<Long>()

        override fun scheduleEndAlarm(checklistId: Long, endAtMillis: Long) {
            scheduled.add(checklistId to endAtMillis)
        }

        override fun cancelEndAlarm(checklistId: Long) {
            cancelled.add(checklistId)
        }

        override fun scheduleItemEndAlarm(checklistId: Long, itemId: Long, endAtMillis: Long) {
            itemScheduled.add(Triple(checklistId, itemId, endAtMillis))
        }

        override fun cancelItemEndAlarm(itemId: Long) {
            itemCancelled.add(itemId)
        }

        override fun scheduleExpiringWarnAlarm(checklistId: Long, warnAtMillis: Long, endAtMillis: Long) {
            warnScheduled.add(Triple(checklistId, warnAtMillis, endAtMillis))
        }

        override fun cancelExpiringWarnAlarm(checklistId: Long) {
            warnCancelled.add(checklistId)
        }

        override fun scheduleItemExpiringWarnAlarm(
            checklistId: Long,
            itemId: Long,
            warnAtMillis: Long,
            endAtMillis: Long,
        ) {
            itemWarnScheduled.add(listOf(checklistId, itemId, warnAtMillis, endAtMillis))
        }

        override fun cancelItemExpiringWarnAlarm(itemId: Long) {
            itemWarnCancelled.add(itemId)
        }
    }

    private class FakeRenderPort : LiveSessionRenderPort {
        val rendered = ArrayList<Pair<LiveSessionRenderSnapshot, LiveUpdateChannelMode>>()
        val cancelled = ArrayList<Long>()
        val itemCancelled = ArrayList<Long>()

        override fun render(
            snapshot: LiveSessionRenderSnapshot,
            mode: LiveUpdateChannelMode,
        ): LiveSurfaceBackend {
            rendered.add(snapshot to mode)
            return LiveSurfaceBackend.HYPER_ISLAND
        }

        override fun cancel(checklistId: Long) {
            cancelled.add(checklistId)
        }

        override fun cancelItem(itemId: Long) {
            itemCancelled.add(itemId)
        }
    }

    private class FakeUndoTimerPort : LiveSessionUndoTimerPort {
        data class ScheduledTimer(
            val itemId: Long,
            val delayMillis: Long,
            val onTimeout: suspend () -> Unit,
        )

        val scheduled = ArrayList<ScheduledTimer>()
        val activeTimers = LinkedHashMap<Long, ScheduledTimer>()
        val cancelled = ArrayList<Long>()

        override fun scheduleUndoFinalize(
            itemId: Long,
            delayMillis: Long,
            onTimeout: suspend () -> Unit,
        ) {
            val entry = ScheduledTimer(itemId, delayMillis, onTimeout)
            scheduled.add(entry)
            activeTimers[itemId] = entry
        }

        override fun cancelUndoFinalize(itemId: Long) {
            cancelled.add(itemId)
            activeTimers.remove(itemId)
        }

        suspend fun fireTimeout(itemId: Long): Boolean {
            val entry = activeTimers.remove(itemId) ?: return false
            entry.onTimeout()
            return true
        }
    }

    private class FakeQuickAddStore(
        var settings: QuickAddNotificationSettings = QuickAddNotificationSettings(),
    ) : QuickAddSettingsStore {
        val writes = ArrayList<QuickAddNotificationSettings>()

        override suspend fun readSettings(): QuickAddNotificationSettings = settings

        override suspend fun writeSettings(settings: QuickAddNotificationSettings) {
            this.settings = settings
            writes.add(settings)
        }
    }

    private class FakeQuickAddPoster(
        var shouldSucceed: Boolean = true,
    ) : QuickAddNotificationPoster {
        val posted = ArrayList<LiveChecklistProgress>()
        var cancelCount: Int = 0

        override fun post(checklist: LiveChecklistProgress): Boolean {
            posted.add(checklist)
            return shouldSucceed
        }

        override fun cancel() {
            cancelCount++
        }
    }

    private class StubRenderer(
        override val backend: LiveSurfaceBackend,
    ) : LiveSurfaceRenderer {
        override fun render(context: Context, snapshot: LiveSessionRenderSnapshot): Boolean = true
    }

    @Test
    fun startScheduledAndManualSession_rendersSnapshotSchedulesAlarmAndSyncsProgress() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(
                checklistId = 10L,
                title = "Carry-On",
                checkedCount = 1,
                totalCount = 4,
            )
        }
        val customAccent = LiveAccentColorResolver.resolveDarkSurfaceAccentArgb(
            customPrimaryArgb = 0xFF10B981.toInt(),
        )
        val store = FakeSessionStore(accentArgb = customAccent)
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val endAt = now + 45 * 60_000L
        val status = engine.startScheduledSession(checklistId = 10L, endAtMillis = endAt)
        assertEquals(LiveSessionStartStatus.STARTED, status)
        assertEquals(1, store.sessions.size)
        assertEquals(LiveSessionSource.SCHEDULED, store.sessions.first().source)
        assertFalse(store.sessions.first().dismissed)
        assertEquals(listOf(10L to endAt), alarmPort.scheduled)
        assertEquals(1, renderPort.rendered.size)

        val initialSnapshot = renderPort.rendered.first().first
        assertEquals("1/4", initialSnapshot.progressRatioText)
        assertEquals(25, initialSnapshot.progressPercent)
        assertEquals(45L, initialSnapshot.remainingMinutes)
        assertEquals(customAccent, initialSnapshot.accentArgb)

        // Advance clock by 10 minutes and check off two more items
        now += 10 * 60_000L
        dataSource.checklists[10L] = LiveChecklistProgress(10L, "Carry-On", checkedCount = 3, totalCount = 4)
        engine.syncAllActiveSessionsNow()

        assertEquals(2, renderPort.rendered.size)
        val updatedSnapshot = renderPort.rendered.last().first
        assertEquals("3/4", updatedSnapshot.progressRatioText)
        assertEquals(75, updatedSnapshot.progressPercent)
        assertEquals(35L, updatedSnapshot.remainingMinutes)

        // Manual session replaces scheduled session with 60-minute window
        val manualStatus = engine.startManualSession(checklistId = 10L, durationMinutes = 60L)
        assertEquals(LiveSessionStartStatus.STARTED, manualStatus)
        assertEquals(1, store.sessions.size)
        assertEquals(LiveSessionSource.MANUAL, store.sessions.first().source)
        assertEquals(now + 60 * 60_000L, store.sessions.first().endAtMillis)
    }

    @Test
    fun syncAllActiveSessions_autoClosesWhenAllItemsChecked() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[7L] = LiveChecklistProgress(7L, "Morning Meds", checkedCount = 1, totalCount = 2)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startManualSession(checklistId = 7L, durationMinutes = 60L),
        )
        assertEquals(1, store.sessions.size)

        // Mark all items checked -> must auto-close island, cancel end alarm, and clear state
        dataSource.checklists[7L] = LiveChecklistProgress(7L, "Morning Meds", checkedCount = 2, totalCount = 2)
        engine.syncAllActiveSessionsNow()

        assertTrue(store.sessions.isEmpty())
        assertEquals(listOf(7L), alarmPort.cancelled)
        assertEquals(listOf(7L), renderPort.cancelled)
        assertEquals(1, renderPort.rendered.size)

        // Attempting to start manual session on already completed checklist returns ALREADY_COMPLETED
        assertEquals(
            LiveSessionStartStatus.ALREADY_COMPLETED,
            engine.startManualSession(checklistId = 7L, durationMinutes = 60L),
        )
        assertTrue(store.sessions.isEmpty())
    }

    @Test
    fun markSessionDismissed_suppressesRepushUntilWindowExpires() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[3L] = LiveChecklistProgress(3L, "Gym Bag", checkedCount = 0, totalCount = 3)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val endAt = now + 30 * 60_000L
        engine.startScheduledSession(checklistId = 3L, endAtMillis = endAt)
        assertEquals(1, renderPort.rendered.size)

        // Stale dismiss with mismatched endAtMillis is ignored
        assertFalse(engine.markSessionDismissed(checklistId = 3L, expectedEndAtMillis = endAt - 60_000L))
        assertFalse(store.sessions.first().dismissed)

        // Matching dismiss marks DISMISSED and cancels current notification
        assertTrue(engine.markSessionDismissed(checklistId = 3L, expectedEndAtMillis = endAt))
        assertTrue(store.sessions.first().dismissed)
        assertEquals(listOf(3L), renderPort.cancelled)

        // Subsequent progress mutation inside same window does NOT re-push notification
        now += 5 * 60_000L
        dataSource.checklists[3L] = LiveChecklistProgress(3L, "Gym Bag", checkedCount = 1, totalCount = 3)
        engine.syncAllActiveSessionsNow()
        assertEquals(1, renderPort.rendered.size)
        assertEquals(1, store.sessions.size)

        // Once window expires, sync cleans up the DISMISSED record and cancels end alarm
        now = endAt
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        assertEquals(listOf(3L), alarmPort.cancelled)
    }

    @Test
    fun expiredSessionAndDeletedChecklist_autoCloseAndProtectAgainstStaleEndAlarm() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[1L] = LiveChecklistProgress(1L, "Work", checkedCount = 0, totalCount = 2)
            checklists[2L] = LiveChecklistProgress(2L, "Trip", checkedCount = 1, totalCount = 3)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val firstEnd = now + 20 * 60_000L
        val secondEnd = now + 60 * 60_000L
        engine.startScheduledSession(1L, firstEnd)
        engine.startScheduledSession(2L, secondEnd)

        // Restart checklist 1 with a later window; stale alarm for firstEnd must NOT kill it
        val extendedEnd = now + 90 * 60_000L
        engine.startManualSession(1L, durationMinutes = 90L)
        assertFalse(engine.stopSession(checklistId = 1L, expectedEndAtMillis = firstEnd))
        assertEquals(2, store.sessions.size)

        // Delete checklist 2 -> sync removes checklist 2 and keeps checklist 1
        dataSource.checklists.remove(2L)
        engine.syncAllActiveSessionsNow()
        assertEquals(listOf(1L), store.sessions.map { it.checklistId })
        assertTrue(renderPort.cancelled.contains(2L))
        assertTrue(alarmPort.cancelled.contains(2L))

        // Advance past checklist 1 expiry -> auto-closes
        now = extendedEnd + 1_000L
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        assertTrue(renderPort.cancelled.contains(1L))
        assertTrue(alarmPort.cancelled.contains(1L))
    }

    @Test
    fun restoreAfterBoot_rebuildsUnexpiredActiveSessionsAndRespectsDismissed() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[11L] = LiveChecklistProgress(11L, "Active", checkedCount = 1, totalCount = 3)
            checklists[12L] = LiveChecklistProgress(12L, "Dismissed", checkedCount = 0, totalCount = 2)
            checklists[13L] = LiveChecklistProgress(13L, "Completed", checkedCount = 2, totalCount = 2)
            checklists[14L] = LiveChecklistProgress(14L, "Expired", checkedCount = 0, totalCount = 2)
        }
        val store = FakeSessionStore().apply {
            sessions = listOf(
                ActiveLiveSessionRecord(11L, now - 60_000L, now + 30 * 60_000L, LiveSessionSource.SCHEDULED, false),
                ActiveLiveSessionRecord(12L, now - 60_000L, now + 20 * 60_000L, LiveSessionSource.MANUAL, true),
                ActiveLiveSessionRecord(13L, now - 60_000L, now + 30 * 60_000L, LiveSessionSource.SCHEDULED, false),
                ActiveLiveSessionRecord(14L, now - 120_000L, now - 1_000L, LiveSessionSource.SCHEDULED, false),
            )
        }
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        engine.restoreAfterBoot()

        assertEquals(listOf(11L, 12L), store.sessions.map { it.checklistId })
        assertEquals(listOf(11L), renderPort.rendered.map { it.first.checklistId })
        assertEquals(listOf(11L, 12L), alarmPort.scheduled.map { it.first })
        assertTrue(alarmPort.cancelled.containsAll(listOf(13L, 14L)))
        assertTrue(renderPort.cancelled.containsAll(listOf(13L, 14L)))
    }

    @Test
    fun quickAddEngine_fallsBackToFirstChecklistOnDeletionAndAutoDisablesWhenEmpty() = runBlocking {
        val dataSource = FakeDataSource().apply {
            checklists[20L] = LiveChecklistProgress(20L, "Daily", checkedCount = 1, totalCount = 3)
            checklists[21L] = LiveChecklistProgress(21L, "Groceries", checkedCount = 0, totalCount = 5)
        }
        val settingsStore = FakeQuickAddStore(
            QuickAddNotificationSettings(enabled = true, checklistId = 99L)
        )
        val poster = FakeQuickAddPoster()
        val engine = QuickAddNotificationEngine(
            dataSource = dataSource,
            settingsStore = settingsStore,
            poster = poster,
        )

        // Bound checklist 99 does not exist -> fallback to first remaining checklist (20) and persist
        val fallbackOutcome = engine.syncNow()
        assertTrue(fallbackOutcome.isActive)
        assertEquals(20L, fallbackOutcome.boundChecklistId)
        assertTrue(fallbackOutcome.didFallbackChecklist)
        assertFalse(fallbackOutcome.didAutoDisable)
        assertEquals(QuickAddNotificationSettings(enabled = true, checklistId = 20L), settingsStore.settings)
        assertEquals(20L, poster.posted.last().checklistId)

        // Delete checklist 20 -> fallback to 21
        dataSource.checklists.remove(20L)
        val secondFallback = engine.syncNow()
        assertTrue(secondFallback.isActive)
        assertEquals(21L, secondFallback.boundChecklistId)
        assertTrue(secondFallback.didFallbackChecklist)
        assertEquals(21L, settingsStore.settings.checklistId)

        // Delete last remaining checklist -> auto-disable and cancel notification
        dataSource.checklists.remove(21L)
        val emptyOutcome = engine.syncNow()
        assertFalse(emptyOutcome.isActive)
        assertNull(emptyOutcome.boundChecklistId)
        assertTrue(emptyOutcome.didAutoDisable)
        assertEquals(QuickAddNotificationSettings(enabled = false, checklistId = -1L), settingsStore.settings)
        assertEquals(1, poster.cancelCount)
    }

    @Test
    fun rendererRouter_followsThreeTierPriorityAndGracefulFallbackChain() {
        val hyper = StubRenderer(LiveSurfaceBackend.HYPER_ISLAND)
        val native36 = StubRenderer(LiveSurfaceBackend.ANDROID_16_NATIVE)
        val legacy = StubRenderer(LiveSurfaceBackend.LEGACY_ONGOING)

        // Xiaomi + API 36 in AUTO: HyperIsland -> Android 16 -> Legacy
        val xiaomiApi36 = LiveSurfaceRendererRouter(
            hyperIslandRenderer = hyper,
            android16Renderer = native36,
            legacyRenderer = legacy,
            isXiaomiDevice = { true },
            sdkIntProvider = { 36 },
        )
        assertEquals(
            listOf(
                LiveSurfaceBackend.HYPER_ISLAND,
                LiveSurfaceBackend.ANDROID_16_NATIVE,
                LiveSurfaceBackend.LEGACY_ONGOING,
            ),
            xiaomiApi36.resolveCandidateChain(LiveUpdateChannelMode.AUTO).map { it.backend },
        )

        // HyperIsland throws -> falls back to Android 16 native
        val fallbackBackend = xiaomiApi36.renderWithChain(LiveUpdateChannelMode.AUTO) { renderer ->
            when (renderer.backend) {
                LiveSurfaceBackend.HYPER_ISLAND -> error("hyperisland_kit unavailable")
                LiveSurfaceBackend.ANDROID_16_NATIVE -> true
                LiveSurfaceBackend.LEGACY_ONGOING -> true
            }
        }
        assertEquals(LiveSurfaceBackend.ANDROID_16_NATIVE, fallbackBackend)

        // Non-Xiaomi + API 35 in AUTO: Legacy only; ANDROID_NATIVE also falls back to Legacy
        val genericApi35 = LiveSurfaceRendererRouter(
            hyperIslandRenderer = hyper,
            android16Renderer = native36,
            legacyRenderer = legacy,
            isXiaomiDevice = { false },
            sdkIntProvider = { 35 },
        )
        assertEquals(
            listOf(LiveSurfaceBackend.LEGACY_ONGOING),
            genericApi35.resolveCandidateChain(LiveUpdateChannelMode.AUTO).map { it.backend },
        )
        assertEquals(
            listOf(LiveSurfaceBackend.LEGACY_ONGOING),
            genericApi35.resolveCandidateChain(LiveUpdateChannelMode.ANDROID_NATIVE).map { it.backend },
        )

        // Explicit overrides on Xiaomi API 36
        assertEquals(
            listOf(LiveSurfaceBackend.ANDROID_16_NATIVE, LiveSurfaceBackend.LEGACY_ONGOING),
            xiaomiApi36.resolveCandidateChain(LiveUpdateChannelMode.ANDROID_NATIVE).map { it.backend },
        )
        assertEquals(
            listOf(LiveSurfaceBackend.LEGACY_ONGOING),
            xiaomiApi36.resolveCandidateChain(LiveUpdateChannelMode.LEGACY).map { it.backend },
        )
    }

    @Test
    fun notificationIdNamespaceAndScheduleEndAlarm_followContract() {
        assertEquals(0x20000001, liveSessionNotificationId(1L))
        assertEquals(0x2000002A, liveSessionNotificationId(42L))
        assertEquals(0x22000001, liveItemSessionNotificationId(1L))
        assertEquals(0x22000002, liveSessionNotificationId(checklistId = 1L, itemId = 2L))
        assertEquals(0x20000001, liveSessionNotificationId(checklistId = 1L, itemId = null))
        assertEquals(0x30000001, QuickAddNotificationManager.NOTIFICATION_ID)
        assertEquals(4000L, LiveSessionCoordinator.UNDO_CLOSE_DELAY_MS)
        assertEquals(5000L, LiveSessionCoordinator.UNDO_FALLBACK_ALARM_DELAY_MS)

        // Request code literal contract and collision-free encoding for item-level actions
        assertEquals(0x13, PendingIntentRequestCodes.KIND_LIVE_SESSION_END_ALARM)
        assertEquals(0x14, PendingIntentRequestCodes.KIND_LIVE_ITEM_SESSION_END_ALARM)
        assertEquals(0x27, PendingIntentRequestCodes.KIND_LIVE_SESSION_DISMISS)
        assertEquals(0x28, PendingIntentRequestCodes.KIND_LIVE_SESSION_OPEN)
        assertEquals(0x29, PendingIntentRequestCodes.KIND_LIVE_MARK_ITEM_DONE)
        assertEquals(0x2A, PendingIntentRequestCodes.KIND_LIVE_UNDO_ITEM_DONE)
        assertEquals(0x2B, PendingIntentRequestCodes.KIND_LIVE_ITEM_SESSION_DISMISS)
        assertEquals(0x2C, PendingIntentRequestCodes.KIND_LIVE_ITEM_SESSION_OPEN)
        assertEquals(0x2D, PendingIntentRequestCodes.KIND_LIVE_CHECKLIST_MARK_ITEM)
        val encodedCodes = setOf(
            PendingIntentRequestCodes.encodeLiveSessionEnd(checklistId = 1L, itemId = null),
            PendingIntentRequestCodes.encodeLiveSessionEnd(checklistId = 1L, itemId = 1L),
            PendingIntentRequestCodes.encodeLiveSessionDismiss(checklistId = 1L, itemId = null),
            PendingIntentRequestCodes.encodeLiveSessionDismiss(checklistId = 1L, itemId = 1L),
            PendingIntentRequestCodes.encodeLiveSessionOpen(checklistId = 1L, itemId = null),
            PendingIntentRequestCodes.encodeLiveSessionOpen(checklistId = 1L, itemId = 1L),
            PendingIntentRequestCodes.encode(0x29, 1L),
            PendingIntentRequestCodes.encode(0x2A, 1L),
            PendingIntentRequestCodes.encode(0x2D, 1L),
            PendingIntentRequestCodes.encode(0x2F, 1L),
        )
        assertEquals(10, encodedCodes.size)

        // Default accent color is curated dark primary (#38BDF8)
        assertEquals(
            CorePaletteArgb.DARK_PRIMARY,
            LiveAccentColorResolver.resolveDarkSurfaceAccentArgb(customPrimaryArgb = null),
        )
        assertEquals(
            "#38BDF8",
            LiveSessionRenderSnapshot(
                checklistId = 1L,
                title = "Test",
                checkedCount = 1,
                totalCount = 3,
                startAtMillis = 1_000L,
                endAtMillis = 61_000L,
                remainingMinutes = 1L,
            ).accentHex,
        )

        // ReminderScheduleEngine schedules both checklist and item LiveSessionEnd via exactIdle
        val events = ArrayList<String>()
        val gateway = object : AlarmGateway {
            override fun canScheduleExactAlarms(): Boolean = true
            override fun setAlarmClock(triggerAtMillis: Long, checklistId: Long, target: AlarmTarget) {
                events.add("alarmClock:$target")
            }

            override fun setExactAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
                events.add("exactIdle:$triggerAtMillis:$target")
            }

            override fun setAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
                events.add("inexactIdle:$triggerAtMillis:$target")
            }

            override fun cancelFireAlarm(reminderId: Long) = Unit
            override fun cancelSnoozeAlarm(reminderId: Long, stableKey: Long) = Unit
            override fun cancelLiveSessionEndAlarm(checklistId: Long) {
                events.add("cancelLiveEnd:$checklistId")
            }

            override fun cancelItemLiveSessionEndAlarm(itemId: Long) {
                events.add("cancelItemLiveEnd:$itemId")
            }
        }
        val scheduleEngine = ReminderScheduleEngine(alarmGateway = gateway, clock = { 10_000L })
        scheduleEngine.scheduleLiveSessionEnd(checklistId = 5L, endAtMillis = 70_000L)
        scheduleEngine.cancelLiveSessionEnd(checklistId = 5L)
        scheduleEngine.scheduleLiveSessionEnd(checklistId = 5L, endAtMillis = 75_000L, itemId = 99L)
        scheduleEngine.cancelLiveSessionEnd(checklistId = 5L, itemId = 99L)

        assertEquals(
            listOf(
                "exactIdle:70000:LiveSessionEnd(checklistId=5, endAtMillis=70000, itemId=null)",
                "cancelLiveEnd:5",
                "exactIdle:75000:LiveSessionEnd(checklistId=5, endAtMillis=75000, itemId=99)",
                "cancelItemLiveEnd:99",
            ),
            events,
        )
    }

    @Test
    fun pocTester_nextStepCyclesAndIdsStayIsolatedFromProductionReminders() {
        assertEquals(1, LiveUpdatePocTester.nextStep(0))
        assertEquals(2, LiveUpdatePocTester.nextStep(1))
        assertEquals(3, LiveUpdatePocTester.nextStep(2))
        assertEquals(1, LiveUpdatePocTester.nextStep(3))
        assertEquals(1, LiveUpdatePocTester.nextStep(-5))
        assertEquals(1, LiveUpdatePocTester.nextStep(99))

        assertEquals("totalcheck_live_poc_channel", LiveUpdatePocTester.CHANNEL_ID)
        assertEquals(0x200000F1, LiveUpdatePocTester.NOTIFICATION_ID_ANDROID_16)
        assertEquals(0x200000F2, LiveUpdatePocTester.NOTIFICATION_ID_HYPER_ISLAND)
        assertEquals(0x21000003, LiveUpdatePocTester.NOTIFICATION_ID_HINT_INFO_EXP)
        assertEquals(0x21000004, LiveUpdatePocTester.NOTIFICATION_ID_CUSTOM_EXPAND_EXP)
        assertEquals(0x21000005, LiveUpdatePocTester.NOTIFICATION_ID_TOP_LEVEL_ACTION_EXP)
        assertEquals(0x21000006, LiveUpdatePocTester.NOTIFICATION_ID_PROGRESS_BAR_3BTN_EXP)
        assertEquals(0x21000007, LiveUpdatePocTester.NOTIFICATION_ID_STEP_PROGRESS_TIMER_EXP)
        val pocAndProdIds = setOf(
            LiveUpdatePocTester.NOTIFICATION_ID_ANDROID_16,
            LiveUpdatePocTester.NOTIFICATION_ID_HYPER_ISLAND,
            LiveUpdatePocTester.NOTIFICATION_ID_HINT_INFO_EXP,
            LiveUpdatePocTester.NOTIFICATION_ID_CUSTOM_EXPAND_EXP,
            LiveUpdatePocTester.NOTIFICATION_ID_TOP_LEVEL_ACTION_EXP,
            LiveUpdatePocTester.NOTIFICATION_ID_PROGRESS_BAR_3BTN_EXP,
            LiveUpdatePocTester.NOTIFICATION_ID_STEP_PROGRESS_TIMER_EXP,
            liveSessionNotificationId(1L),
            liveItemSessionNotificationId(1L),
        )
        assertEquals(9, pocAndProdIds.size)
    }

    @Test
    fun singleItemSessions_coexistWithChecklistAndOtherItemsWithIsolatedIdsAndProgress() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "Daily", checkedCount = 0, totalCount = 2)
            items[1L] = LiveItemState(1L, 10L, "Take Meds", "Daily", isChecked = false)
            items[2L] = LiveItemState(2L, 10L, "Bring Keys", "Daily", isChecked = false)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val endAt = now + 30 * 60_000L
        assertEquals(LiveSessionStartStatus.STARTED, engine.startScheduledSession(10L, endAt))
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startScheduledSession(10L, endAt, itemId = 1L, iconEmoji = "icon:medical"),
        )
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startScheduledSession(10L, endAt, itemId = 2L, iconEmoji = "icon:key"),
        )

        assertEquals(3, store.sessions.size)
        assertEquals(setOf("checklist:10", "item:1", "item:2"), store.sessions.map { it.sessionKey }.toSet())

        val itemOneSnapshot = renderPort.rendered.first { it.first.itemId == 1L }.first
        assertTrue(itemOneSnapshot.isItemSession)
        assertEquals(0x22000001, itemOneSnapshot.notificationId)
        assertEquals("Take Meds", itemOneSnapshot.title)
        assertEquals("Daily", itemOneSnapshot.subtitle)
        assertEquals("icon:medical", itemOneSnapshot.iconEmoji)
        assertEquals(0, itemOneSnapshot.progressPercent)
        assertFalse(itemOneSnapshot.isPendingCloseUndo)

        val itemTwoSnapshot = renderPort.rendered.first { it.first.itemId == 2L }.first
        assertEquals(0x22000002, itemTwoSnapshot.notificationId)
        assertEquals("icon:key", itemTwoSnapshot.iconEmoji)
    }

    @Test
    fun markItemDoneAndUndo_follows4SecondGraceWindowAndRestoresOriginalAlarm() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "Daily", checkedCount = 0, totalCount = 2)
            items[1L] = LiveItemState(1L, 10L, "Take Meds", "Daily", isChecked = false)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val undoTimer = FakeUndoTimerPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
            undoTimerPort = undoTimer,
        )

        val originalEndAt = now + 60 * 60_000L
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startScheduledSession(10L, originalEndAt, itemId = 1L, iconEmoji = "icon:medical"),
        )

        // Tap Done from live surface -> DB checked=true, 4s undo timer + 5s fallback alarm, 100% undo state
        now += 10_000L
        assertTrue(engine.markItemDoneFromLiveSurface(itemId = 1L))
        assertTrue(dataSource.items[1L]!!.isChecked)
        val pendingRecord = store.sessions.single()
        assertEquals(now + 4000L, pendingRecord.pendingCloseAtMillis)
        assertEquals(4000L, undoTimer.scheduled.last().delayMillis)
        assertEquals(Triple(10L, 1L, now + 5000L), alarmPort.itemScheduled.last())
        val undoSnapshot = renderPort.rendered.last().first
        assertTrue(undoSnapshot.isPendingCloseUndo)
        assertEquals(100, undoSnapshot.progressPercent)

        // Tap Undo within 4s -> cancels timer, DB checked=false, restores original end alarm & 0% state
        val fallbackAlarmTime = now + 5000L
        now += 1500L
        assertTrue(engine.undoItemDoneFromLiveSurface(itemId = 1L))
        assertFalse(dataSource.items[1L]!!.isChecked)
        assertTrue(undoTimer.cancelled.contains(1L))
        assertNull(store.sessions.single().pendingCloseAtMillis)
        assertEquals(Triple(10L, 1L, originalEndAt), alarmPort.itemScheduled.last())
        val restoredSnapshot = renderPort.rendered.last().first
        assertFalse(restoredSnapshot.isPendingCloseUndo)
        assertEquals(0, restoredSnapshot.progressPercent)

        // Stale 5s fallback alarm firing after undo must NOT close the restored session
        now = fallbackAlarmTime
        assertFalse(engine.stopSession(checklistId = 10L, expectedEndAtMillis = fallbackAlarmTime, itemId = 1L))
        assertEquals(1, store.sessions.size)
    }

    @Test
    fun markItemDone_autoClosesOn4SecondTimeoutOr5SecondFallbackOrExternalDirectCheck() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "Daily", checkedCount = 0, totalCount = 3)
            items[1L] = LiveItemState(1L, 10L, "Meds", "Daily", isChecked = false)
            items[2L] = LiveItemState(2L, 10L, "Keys", "Daily", isChecked = false)
            items[3L] = LiveItemState(3L, 10L, "Card", "Daily", isChecked = false)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val undoTimer = FakeUndoTimerPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
            undoTimerPort = undoTimer,
        )

        val endAt = now + 30 * 60_000L
        engine.startScheduledSession(10L, endAt, itemId = 1L)
        engine.startScheduledSession(10L, endAt, itemId = 2L)
        engine.startScheduledSession(10L, endAt, itemId = 3L)

        // Item 1: 4s coroutine timer fires -> auto-closes
        assertTrue(engine.markItemDoneFromLiveSurface(1L))
        now += 4000L
        assertTrue(undoTimer.fireTimeout(1L))
        assertFalse(store.sessions.any { it.itemId == 1L })
        assertTrue(alarmPort.itemCancelled.contains(1L))
        assertTrue(renderPort.itemCancelled.contains(1L))

        // Item 2: coroutine timer did not fire (process killed), 5s fallback end alarm closes it
        assertTrue(engine.markItemDoneFromLiveSurface(2L))
        val fallbackTime = now + 5000L
        now = fallbackTime
        assertTrue(engine.stopSession(checklistId = 10L, expectedEndAtMillis = fallbackTime, itemId = 2L))
        assertFalse(store.sessions.any { it.itemId == 2L })
        assertTrue(alarmPort.itemCancelled.contains(2L))
        assertTrue(renderPort.itemCancelled.contains(2L))

        // Item 3: checked directly in App/Widget (pendingCloseAtMillis == null) -> closes immediately on sync
        dataSource.setItemChecked(3L, true)
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        assertTrue(alarmPort.itemCancelled.contains(3L))
        assertTrue(renderPort.itemCancelled.contains(3L))
    }

    @Test
    fun evaluateAndStartIfInWindow_startsActiveWindowClearsDismissedAndRejectsOutOfWindow() = runBlocking {
        val taipei = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 20, 8, 30).atZone(taipei).toInstant().toEpochMilli()
        val expectedEnd = LocalDateTime.of(2026, 11, 20, 10, 0).atZone(taipei).toInstant().toEpochMilli()

        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "Daily", checkedCount = 0, totalCount = 1)
            items[5L] = LiveItemState(5L, 10L, "Passport", "Daily", isChecked = false)
        }
        val store = FakeSessionStore().apply {
            // Simulate a previously dismissed session for item 5
            sessions = listOf(
                ActiveLiveSessionRecord(
                    checklistId = 10L,
                    startAtMillis = now - 60_000L,
                    endAtMillis = expectedEnd,
                    source = LiveSessionSource.SCHEDULED,
                    dismissed = true,
                    itemId = 5L,
                )
            )
        }
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val activeReminder = ReminderEntity(
            id = 50L,
            checklistId = 10L,
            itemId = 5L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0x1F,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 600,
            liveIconEmoji = "text:護照",
        )
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.evaluateAndStartIfInWindow(activeReminder, nowMillis = now, zone = taipei),
        )
        val restarted = store.sessions.single()
        assertFalse(restarted.dismissed)
        assertEquals(expectedEnd, restarted.endAtMillis)
        assertEquals("text:護照", restarted.iconEmoji)

        // Outside window returns INVALID_WINDOW
        val outOfWindow = activeReminder.copy(hour = 14, minute = 0, windowEndMinuteOfDay = 960)
        assertEquals(
            LiveSessionStartStatus.INVALID_WINDOW,
            engine.evaluateAndStartIfInWindow(outOfWindow, nowMillis = now, zone = taipei),
        )

        // Already checked item returns ALREADY_COMPLETED
        dataSource.setItemChecked(5L, true)
        assertEquals(
            LiveSessionStartStatus.ALREADY_COMPLETED,
            engine.evaluateAndStartIfInWindow(activeReminder, nowMillis = now, zone = taipei),
        )
    }

    @Test
    fun emojiIconRenderer_sanitizesEmojiSequencesAndRejectsInvalidInput() {
        assertNull(EmojiIconRenderer.sanitizeSingleEmoji(null))
        assertNull(EmojiIconRenderer.sanitizeSingleEmoji(""))
        assertNull(EmojiIconRenderer.sanitizeSingleEmoji("   "))
        assertNull(EmojiIconRenderer.sanitizeSingleEmoji("\u0007"))
        assertEquals("💊", EmojiIconRenderer.sanitizeSingleEmoji(" 💊 "))
        assertEquals("☀️", EmojiIconRenderer.sanitizeSingleEmoji("☀️"))
        assertEquals("🇹🇼", EmojiIconRenderer.sanitizeSingleEmoji("🇹🇼"))
        assertEquals("👨‍👩‍👧‍👦", EmojiIconRenderer.sanitizeSingleEmoji("👨‍👩‍👧‍👦"))
        assertEquals(96, EmojiIconRenderer.DEFAULT_SIZE_PX)
        assertEquals(48, EmojiIconRenderer.FORWARD_DOT_SIZE_PX)
    }

    @Test
    fun formatItemBodyText_omitsPendingPrefixWithoutSubtitleAndPreservesSubtitleAndUndo() {
        assertEquals(
            "進行至 09:30",
            LiveSessionSurfaceHelper.formatItemBodyText(
                isPendingCloseUndo = false,
                subtitle = null,
                checkedStatusLabel = "",
                untilShort = "進行至 09:30",
            ),
        )
        assertEquals(
            "進行至 09:30",
            LiveSessionSurfaceHelper.formatItemBodyText(
                isPendingCloseUndo = false,
                subtitle = "   ",
                checkedStatusLabel = "",
                untilShort = "進行至 09:30",
            ),
        )
        assertEquals(
            "隨身包 · 進行至 09:30",
            LiveSessionSurfaceHelper.formatItemBodyText(
                isPendingCloseUndo = false,
                subtitle = " 隨身包 ",
                checkedStatusLabel = "",
                untilShort = "進行至 09:30",
            ),
        )
        assertEquals(
            "已備 · 進行至 09:30",
            LiveSessionSurfaceHelper.formatItemBodyText(
                isPendingCloseUndo = true,
                subtitle = null,
                checkedStatusLabel = "已備",
                untilShort = "進行至 09:30",
            ),
        )
        assertEquals(
            "已備 · 進行至 09:30",
            LiveSessionSurfaceHelper.formatItemBodyText(
                isPendingCloseUndo = true,
                subtitle = "隨身包",
                checkedStatusLabel = "已備",
                untilShort = "進行至 09:30",
            ),
        )
    }

    @Test
    fun hyperIslandActionColors_normalizesDarkGlassPaletteAndPreservesOffWhiteStrokeContrast() {
        assertEquals("#FFFFFF", HyperIslandLiveRenderer.resolveContrastTextHex(0xFF000000.toInt()))
        assertEquals("#111111", HyperIslandLiveRenderer.resolveContrastTextHex(0xFFFFFFFF.toInt()))
        assertEquals("#111111", HyperIslandLiveRenderer.resolveContrastTextHex(0xFF38BDF8.toInt()))
        assertEquals("#FFFFFF", HyperIslandLiveRenderer.resolveContrastTextHex(0xFF2563EB.toInt()))
        assertEquals("#FFFFFF", HyperIslandLiveRenderer.resolveContrastTextHex(0xFF6366F1.toInt()))
        assertEquals("#111111", HyperIslandLiveRenderer.resolveContrastTextHex(0xFFF59E0B.toInt()))
        // Non-opaque alpha is normalized to opaque before luminance calculation
        assertEquals("#111111", HyperIslandLiveRenderer.resolveContrastTextHex(0x0038BDF8))

        val offWhiteStrokeArgb = 0xFFF2F4F7.toInt()
        val extremeAndPresetAccents = listOf(
            0xFFFFFFFF.toInt(), // pure white (extreme bright)
            0xFFFFFF00.toInt(), // neon yellow (extreme bright chromatic)
            0xFFFBCFE8.toInt(), // pastel pink (bright low-sat)
            0xFF38BDF8.toInt(), // default electric cyan
            0xFFF59E0B.toInt(), // amber
            0xFF2563EB.toInt(), // cobalt blue
            0xFF0000FF.toInt(), // pure blue (low perceived luminance)
            0xFF000033.toInt(), // deep navy (extreme dark chromatic)
            0xFF0A0A0A.toInt(), // near black
            0xFF000000.toInt(), // pure black (extreme dark)
        ) + ThemeColorMath.PRIMARY_PRESETS + ThemeColorMath.TERTIARY_PRESETS

        for (accent in extremeAndPresetAccents) {
            val normalizedBg = HyperIslandLiveRenderer.normalizeDarkGlassButtonBgArgb(accent)
            assertEquals(0xFF, (normalizedBg ushr 24) and 0xFF)
            val contrast = ThemeColorMath.contrastRatio(offWhiteStrokeArgb, normalizedBg)
            val luminance = ThemeColorMath.relativeLuminance(normalizedBg)
            assertTrue("Expected contrast >= 4.5 for ${ThemeColorMath.formatHex(accent)}, got $contrast", contrast >= 4.5)
            assertTrue("Expected luminance >= 0.055 for ${ThemeColorMath.formatHex(accent)}, got $luminance", luminance >= 0.055)

            val circleStyle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
                accentArgb = accent,
                isPendingCloseUndo = false,
            )
            assertEquals("#00000000", circleStyle.actionBgColorHex)
            assertEquals(0xFF3E3E40.toInt(), circleStyle.circleFillArgb)
            assertEquals("#3E3E40", circleStyle.circleFillHex)
            assertEquals(0x59FFFFFF, circleStyle.circleBorderArgb)
            assertEquals(0xFFF2F4F7.toInt(), circleStyle.iconStrokeArgb)

            val actionColors = HyperIslandLiveRenderer.resolveItemActionColors(
                accentArgb = accent,
                isPendingCloseUndo = false,
            )
            assertEquals(ThemeColorMath.formatHex(normalizedBg), actionColors.bgColor)
            assertEquals(ThemeColorMath.formatHex(normalizedBg), actionColors.bgColorDark)
            assertEquals("#F2F4F7", actionColors.titleColor)
            assertEquals("#F2F4F7", actionColors.titleColorDark)
        }

        // Non-opaque alpha accent produces identical normalized background as opaque accent
        assertEquals(
            HyperIslandLiveRenderer.normalizeDarkGlassButtonBgArgb(0xFF38BDF8.toInt()),
            HyperIslandLiveRenderer.normalizeDarkGlassButtonBgArgb(0x0038BDF8),
        )
        assertEquals(
            HyperIslandLiveRenderer.normalizeDarkGlassButtonBgArgb(0xFFFFFFFF.toInt()),
            HyperIslandLiveRenderer.normalizeDarkGlassButtonBgArgb(0x40FFFFFF),
        )

        // Undo state uses dark neutral gray #4B5563 paired with #F2F4F7 stroke
        val undoColors = HyperIslandLiveRenderer.resolveItemActionColors(
            accentArgb = 0xFF38BDF8.toInt(),
            isPendingCloseUndo = true,
        )
        assertEquals("#4B5563", undoColors.bgColor)
        assertEquals("#4B5563", undoColors.bgColorDark)
        assertEquals("#F2F4F7", undoColors.titleColor)
        assertEquals("#F2F4F7", undoColors.titleColorDark)

        val undoCircle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
            accentArgb = 0xFF38BDF8.toInt(),
            isPendingCloseUndo = true,
        )
        assertEquals("#00000000", undoCircle.actionBgColorHex)
        assertEquals(0xFF3E3E40.toInt(), undoCircle.circleFillArgb)
        assertEquals("#3E3E40", undoCircle.circleFillHex)
        assertEquals(0x59FFFFFF, undoCircle.circleBorderArgb)
        assertEquals(0xFFF2F4F7.toInt(), undoCircle.iconStrokeArgb)
        assertTrue(
            ThemeColorMath.contrastRatio(
                undoCircle.iconStrokeArgb,
                undoCircle.circleFillArgb,
            ) >= 4.5,
        )

        // Silent redraw float config suppresses floating pop-ups during undo grace state or update redraws
        val initialPost = HyperIslandLiveRenderer.resolveFloatConfig(
            isPendingCloseUndo = false,
            isUpdateRedraw = false,
        )
        assertTrue(initialPost.enableFloat)
        assertTrue(initialPost.islandFirstFloat)
        assertFalse(initialPost.reopen)

        val undoRedraw = HyperIslandLiveRenderer.resolveFloatConfig(
            isPendingCloseUndo = true,
            isUpdateRedraw = false,
        )
        assertFalse(undoRedraw.enableFloat)
        assertFalse(undoRedraw.islandFirstFloat)
        assertFalse(undoRedraw.reopen)

        val progressUpdateRedraw = HyperIslandLiveRenderer.resolveFloatConfig(
            isPendingCloseUndo = false,
            isUpdateRedraw = true,
        )
        assertFalse(progressUpdateRedraw.enableFloat)
        assertFalse(progressUpdateRedraw.islandFirstFloat)
        assertFalse(progressUpdateRedraw.reopen)
    }

    @Test
    fun buildChecklistProgressFromItems_followsInPlaceOrderAndSkipsCheckedOrArchived() {
        val rawItems = listOf(
            CheckItemEntity(id = 1L, checklistId = 10L, label = "ArchivedFirst", isChecked = false, sortOrder = 0, isArchived = true),
            CheckItemEntity(id = 2L, checklistId = 10L, label = "CheckedFirst", isChecked = true, sortOrder = 1, isArchived = false),
            CheckItemEntity(id = 10L, checklistId = 10L, label = "LowerIdTie", isChecked = false, sortOrder = 2, isArchived = false),
            CheckItemEntity(id = 25L, checklistId = 10L, label = "HigherIdTie", isChecked = false, sortOrder = 2, isArchived = false),
            CheckItemEntity(id = 30L, checklistId = 10L, label = "LaterItem", isChecked = false, sortOrder = 3, isArchived = false),
        )

        val progress = buildChecklistProgressFromItems(
            checklistId = 10L,
            title = "Carry-On",
            items = rawItems,
        )
        assertEquals(1, progress.checkedCount)
        assertEquals(4, progress.totalCount)
        assertFalse(progress.isAllChecked)
        assertEquals(25L, progress.nextUncheckedItemId)
        assertEquals("HigherIdTie", progress.nextUncheckedItemTitle)

        val allCheckedProgress = buildChecklistProgressFromItems(
            checklistId = 10L,
            title = "Carry-On",
            items = rawItems.map { it.copy(isChecked = true) },
        )
        assertEquals(4, allCheckedProgress.checkedCount)
        assertEquals(4, allCheckedProgress.totalCount)
        assertTrue(allCheckedProgress.isAllChecked)
        assertNull(allCheckedProgress.nextUncheckedItemId)
        assertNull(allCheckedProgress.nextUncheckedItemTitle)
    }

    @Test
    fun markChecklistItemDoneFromLiveSurface_advancesNextUncheckedItemAndAutoClosesOnFinalItem() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Wallet", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 102L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 103L, checklistId = 10L, label = "Umbrella", isChecked = false, sortOrder = 2),
                ),
            )
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val undoTimer = FakeUndoTimerPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
            undoTimerPort = undoTimer,
        )

        val endAt = now + 60 * 60_000L
        assertEquals(LiveSessionStartStatus.STARTED, engine.startScheduledSession(10L, endAt))
        val initialSnapshot = renderPort.rendered.last().first
        assertEquals("0/3", initialSnapshot.progressRatioText)
        assertEquals(102L, initialSnapshot.nextUncheckedItemId)
        assertEquals("Keys", initialSnapshot.nextUncheckedItemTitle)

        // Tap 1: marks item 102 checked -> immediately advances to item 101 without 4s undo state
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 102L))
        assertTrue(dataSource.items[102L]!!.isChecked)
        assertTrue(undoTimer.scheduled.isEmpty())
        assertNull(store.sessions.single().pendingCloseAtMillis)
        val afterFirst = renderPort.rendered.last().first
        assertEquals("1/3", afterFirst.progressRatioText)
        assertEquals(101L, afterFirst.nextUncheckedItemId)
        assertEquals("Wallet", afterFirst.nextUncheckedItemTitle)

        // Tap 2: marks item 101 checked -> advances to final item 103
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 101L))
        val afterSecond = renderPort.rendered.last().first
        assertEquals("2/3", afterSecond.progressRatioText)
        assertEquals(103L, afterSecond.nextUncheckedItemId)
        assertEquals("Umbrella", afterSecond.nextUncheckedItemTitle)

        // Tap 3: marks final item 103 checked -> auto-closes island & cancels end alarm
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 103L))
        assertTrue(store.sessions.isEmpty())
        assertTrue(alarmPort.cancelled.contains(10L))
        assertTrue(renderPort.cancelled.contains(10L))
        assertTrue(undoTimer.scheduled.isEmpty())
    }

    @Test
    fun markChecklistItemDoneFromLiveSurface_isIdempotentOnRepeatedTapAndRejectsInvalidTarget() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 0),
                    CheckItemEntity(id = 102L, checklistId = 10L, label = "Wallet", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 103L, checklistId = 10L, label = "Archived", isChecked = false, sortOrder = 2, isArchived = true),
                ),
            )
            registerChecklistItems(
                checklistId = 20L,
                title = "Other",
                entities = listOf(
                    CheckItemEntity(id = 201L, checklistId = 20L, label = "Badge", isChecked = false, sortOrder = 0),
                ),
            )
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val undoTimer = FakeUndoTimerPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
            undoTimerPort = undoTimer,
        )

        engine.startScheduledSession(10L, now + 30 * 60_000L)
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 101L))
        val renderCountAfterFirst = renderPort.rendered.size

        // Repeated tap on already-checked item 101 must be a no-op (idempotent, no undo state)
        assertFalse(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 101L))
        assertFalse(dataSource.items[102L]!!.isChecked)
        assertEquals(renderCountAfterFirst, renderPort.rendered.size)
        assertTrue(undoTimer.scheduled.isEmpty())
        assertNull(store.sessions.single().pendingCloseAtMillis)

        // Archived item, cross-checklist item, and invalid IDs are rejected
        assertFalse(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 103L))
        assertFalse(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 201L))
        assertFalse(dataSource.items[201L]!!.isChecked)
        assertFalse(engine.markChecklistItemDoneFromLiveSurface(checklistId = 0L, itemId = 102L))
        assertFalse(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 0L))
    }

    @Test
    fun formatStandardChecklistNextActionLabel_formatsAndEllipsizesLongTitles() {
        assertEquals(
            "已備 · 鑰匙",
            LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel("已備", " 鑰匙 "),
        )
        assertEquals(
            "Ready · Keys",
            LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel("Ready", "Keys"),
        )
        assertEquals(
            "已備 · 這是一個非常長的隨身清點項目名…",
            LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel(
                actionLabel = "已備",
                nextItemTitle = "這是一個非常長的隨身清點項目名稱範例",
            ),
        )
        assertNull(LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel("已備", "   "))
        assertNull(LiveSessionSurfaceHelper.formatStandardChecklistNextActionLabel("已備", null))
    }

    @Test
    fun phase4RequestCodesAndExpiringWarnScheduling_haveZeroCollisionsAndFollowContract() {
        assertEquals(0x15, PendingIntentRequestCodes.KIND_LIVE_EXPIRING_WARN)
        assertEquals(0x16, PendingIntentRequestCodes.KIND_LIVE_ITEM_EXPIRING_WARN)
        assertEquals(0x2E, PendingIntentRequestCodes.KIND_LIVE_PREVIEW_PREV)
        assertEquals(0x30, PendingIntentRequestCodes.KIND_LIVE_PREVIEW_NEXT)
        assertEquals(0x31, PendingIntentRequestCodes.KIND_LIVE_EXTEND_30M)
        assertEquals(0x32, PendingIntentRequestCodes.KIND_LIVE_ITEM_EXTEND_30M)
        assertEquals(1_800_000L, LiveSessionCoordinatorEngine.EXTEND_DURATION_MILLIS)
        assertEquals(1_800_000L, LiveSessionCoordinatorEngine.EXPIRING_WARN_LEAD_MILLIS)

        // ActiveLiveSessionRecord.sessionKeyFor contract
        assertEquals("checklist:10", ActiveLiveSessionRecord.sessionKeyFor(checklistId = 10L, itemId = null))
        assertEquals("checklist:10", ActiveLiveSessionRecord.sessionKeyFor(checklistId = 10L, itemId = 0L))
        assertEquals("item:5", ActiveLiveSessionRecord.sessionKeyFor(checklistId = 10L, itemId = 5L))

        val allLiveCodes = setOf(
            PendingIntentRequestCodes.encodeLiveSessionEnd(1L, null),
            PendingIntentRequestCodes.encodeLiveSessionEnd(1L, 1L),
            PendingIntentRequestCodes.encodeLiveSessionExpiringWarn(1L, null),
            PendingIntentRequestCodes.encodeLiveSessionExpiringWarn(1L, 1L),
            PendingIntentRequestCodes.encodeLiveSessionDismiss(1L, null),
            PendingIntentRequestCodes.encodeLiveSessionDismiss(1L, 1L),
            PendingIntentRequestCodes.encodeLiveSessionOpen(1L, null),
            PendingIntentRequestCodes.encodeLiveSessionOpen(1L, 1L),
            PendingIntentRequestCodes.encode(0x29, 1L),
            PendingIntentRequestCodes.encode(0x2A, 1L),
            PendingIntentRequestCodes.encode(0x2D, 1L),
            PendingIntentRequestCodes.encode(0x2E, 1L),
            PendingIntentRequestCodes.encode(0x2F, 1L),
            PendingIntentRequestCodes.encode(0x30, 1L),
            PendingIntentRequestCodes.encodeLiveSessionExtend30m(1L, null),
            PendingIntentRequestCodes.encodeLiveSessionExtend30m(1L, 1L),
        )
        assertEquals(16, allLiveCodes.size)

        // ReminderScheduleEngine schedules & cancels expiring-warn alarms for both checklist and item
        val events = ArrayList<String>()
        val gateway = object : AlarmGateway {
            override fun canScheduleExactAlarms(): Boolean = true
            override fun setAlarmClock(triggerAtMillis: Long, checklistId: Long, target: AlarmTarget) {
                events.add("alarmClock:$target")
            }

            override fun setExactAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
                events.add("exactIdle:$triggerAtMillis:$target")
            }

            override fun setAndAllowWhileIdle(triggerAtMillis: Long, target: AlarmTarget) {
                events.add("inexactIdle:$triggerAtMillis:$target")
            }

            override fun cancelFireAlarm(reminderId: Long) = Unit
            override fun cancelSnoozeAlarm(reminderId: Long, stableKey: Long) = Unit
            override fun cancelLiveSessionEndAlarm(checklistId: Long) = Unit
            override fun cancelItemLiveSessionEndAlarm(itemId: Long) = Unit
            override fun cancelLiveSessionExpiringWarnAlarm(checklistId: Long) {
                events.add("cancelWarn:$checklistId")
            }

            override fun cancelItemLiveSessionExpiringWarnAlarm(itemId: Long) {
                events.add("cancelItemWarn:$itemId")
            }
        }
        val scheduleEngine = ReminderScheduleEngine(alarmGateway = gateway, clock = { 10_000L })
        scheduleEngine.scheduleLiveSessionExpiringWarn(checklistId = 5L, warnAtMillis = 5_000L, endAtMillis = 70_000L)
        scheduleEngine.scheduleLiveSessionExpiringWarn(checklistId = 5L, warnAtMillis = 40_000L, endAtMillis = 70_000L)
        scheduleEngine.cancelLiveSessionExpiringWarn(checklistId = 5L)
        scheduleEngine.scheduleLiveSessionExpiringWarn(checklistId = 5L, warnAtMillis = 45_000L, endAtMillis = 75_000L, itemId = 99L)
        scheduleEngine.cancelLiveSessionExpiringWarn(checklistId = 5L, itemId = 99L)

        assertEquals(
            listOf(
                "cancelWarn:5",
                "exactIdle:40000:LiveSessionExpiringWarn(checklistId=5, endAtMillis=70000, itemId=null)",
                "cancelWarn:5",
                "exactIdle:45000:LiveSessionExpiringWarn(checklistId=5, endAtMillis=75000, itemId=99)",
                "cancelItemWarn:99",
            ),
            events,
        )
    }

    @Test
    fun cycleChecklistPreview_wrapsBothDirectionsHandlesSingleUncheckedAndFallsBackOnStaleCursor() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Wallet", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 102L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 103L, checklistId = 10L, label = "Umbrella", isChecked = false, sortOrder = 2),
                ),
            )
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        // Unchecked order by sortOrder ASC, id DESC: [102 (Keys), 101 (Wallet), 103 (Umbrella)]
        assertEquals(LiveSessionStartStatus.STARTED, engine.startScheduledSession(10L, now + 60 * 60_000L))
        val initial = renderPort.rendered.last().first
        assertEquals(102L, initial.currentPreviewItemId)
        assertEquals("Keys", initial.currentPreviewItemTitle)
        assertEquals(0, initial.previewIndex)
        assertEquals(3, initial.uncheckedCount)
        assertFalse(initial.isSilentUpdate)

        // Forward cycle: 0 -> 1 -> 2 -> wrap to 0
        assertTrue(engine.cycleChecklistPreview(10L, +1))
        assertEquals(101L, store.sessions.single().previewItemId)
        renderPort.rendered.last().first.let { snap ->
            assertEquals(101L, snap.currentPreviewItemId)
            assertEquals("Wallet", snap.currentPreviewItemTitle)
            assertEquals(1, snap.previewIndex)
            assertTrue(snap.isSilentUpdate)
        }

        assertTrue(engine.cycleChecklistPreview(10L, +1))
        assertEquals(103L, renderPort.rendered.last().first.currentPreviewItemId)
        assertEquals(2, renderPort.rendered.last().first.previewIndex)

        assertTrue(engine.cycleChecklistPreview(10L, +1))
        assertEquals(102L, renderPort.rendered.last().first.currentPreviewItemId)
        assertEquals(0, renderPort.rendered.last().first.previewIndex)

        // Backward cycle: 0 -> wrap to 2
        assertTrue(engine.cycleChecklistPreview(10L, -1))
        assertEquals(103L, renderPort.rendered.last().first.currentPreviewItemId)
        assertEquals(2, renderPort.rendered.last().first.previewIndex)
        assertTrue(renderPort.rendered.last().first.isSilentUpdate)

        // Stale previewItemId (externally checked) falls back to index 0 on sync
        dataSource.setItemChecked(103L, true)
        engine.syncAllActiveSessionsNow()
        renderPort.rendered.last().first.let { snap ->
            assertEquals(102L, snap.currentPreviewItemId)
            assertEquals(0, snap.previewIndex)
            assertEquals(2, snap.uncheckedCount)
        }

        // Only 1 unchecked item left -> cycle is a no-op
        dataSource.setItemChecked(101L, true)
        engine.syncAllActiveSessionsNow()
        val rendersBefore = renderPort.rendered.size
        assertFalse(engine.cycleChecklistPreview(10L, +1))
        assertFalse(engine.cycleChecklistPreview(10L, -1))
        assertEquals(rendersBefore, renderPort.rendered.size)
    }

    @Test
    fun markChecklistItemDoneFromLiveSurface_checksPreviewedItemAdvancesAndWrapsCursorSilently() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 0),
                    CheckItemEntity(id = 102L, checklistId = 10L, label = "Wallet", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 103L, checklistId = 10L, label = "Umbrella", isChecked = false, sortOrder = 2),
                ),
            )
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        engine.startScheduledSession(10L, now + 60 * 60_000L)
        // Move preview cursor to middle item (102: Wallet)
        assertTrue(engine.cycleChecklistPreview(10L, +1))
        assertEquals(102L, renderPort.rendered.last().first.currentPreviewItemId)

        // Check previewed item 102 -> advances cursor to item 103 (index 1 among remaining [101, 103])
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 102L))
        assertTrue(dataSource.items[102L]!!.isChecked)
        assertFalse(dataSource.items[101L]!!.isChecked)
        renderPort.rendered.last().first.let { snap ->
            assertEquals(103L, snap.currentPreviewItemId)
            assertEquals("Umbrella", snap.currentPreviewItemTitle)
            assertEquals(1, snap.previewIndex)
            assertEquals(2, snap.uncheckedCount)
            assertTrue(snap.isSilentUpdate)
        }
        assertEquals(103L, store.sessions.single().previewItemId)

        // Check last-index item 103 -> wraps cursor back to index 0 (101: Keys)
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 103L))
        renderPort.rendered.last().first.let { snap ->
            assertEquals(101L, snap.currentPreviewItemId)
            assertEquals("Keys", snap.currentPreviewItemTitle)
            assertEquals(0, snap.previewIndex)
            assertEquals(1, snap.uncheckedCount)
            assertTrue(snap.isSilentUpdate)
        }

        // Check final item 101 -> closes session and cancels both end alarm and expiring-warn alarm
        assertTrue(engine.markChecklistItemDoneFromLiveSurface(checklistId = 10L, itemId = 101L))
        assertTrue(store.sessions.isEmpty())
        assertTrue(alarmPort.cancelled.contains(10L))
        assertTrue(alarmPort.warnCancelled.contains(10L))
        assertTrue(renderPort.cancelled.contains(10L))
    }

    @Test
    fun extendSession30m_extendsChecklistAndItemReschedulesDualAlarmsAndClearsExpiringSoon() = runBlocking {
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 0),
                    CheckItemEntity(id = 102L, checklistId = 10L, label = "Wallet", isChecked = false, sortOrder = 1),
                ),
            )
            items[5L] = LiveItemState(5L, 10L, "Take Meds", "Carry-On", isChecked = false)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val undoTimer = FakeUndoTimerPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
            undoTimerPort = undoTimer,
        )

        // Checklist session starting with 20m remaining -> immediately expiring soon
        val checklistInitialEnd = now + 20 * 60_000L
        engine.startScheduledSession(10L, checklistInitialEnd)
        assertTrue(renderPort.rendered.last().first.isExpiringSoon)
        assertTrue(engine.cycleChecklistPreview(10L, +1))
        assertEquals(102L, store.sessions.first { !it.isItemSession }.previewItemId)

        // Extend checklist by 30m -> 50m remaining, clears isExpiringSoon, keeps previewItemId, silent redraw
        assertTrue(engine.extendSession30m(checklistId = 10L))
        val expectedChecklistEnd = checklistInitialEnd + 1_800_000L
        val checklistRecord = store.sessions.first { !it.isItemSession }
        assertEquals(expectedChecklistEnd, checklistRecord.endAtMillis)
        assertEquals(102L, checklistRecord.previewItemId)
        assertEquals(10L to expectedChecklistEnd, alarmPort.scheduled.last())
        assertEquals(
            Triple(10L, expectedChecklistEnd - 1_800_000L, expectedChecklistEnd),
            alarmPort.warnScheduled.last(),
        )
        renderPort.rendered.last().first.let { snap ->
            assertEquals(expectedChecklistEnd, snap.endAtMillis)
            assertEquals(50L, snap.remainingMinutes)
            assertFalse(snap.isExpiringSoon)
            assertTrue(snap.isSilentUpdate)
            assertEquals(102L, snap.currentPreviewItemId)
        }

        // Single-item session starting with 15m remaining -> immediately expiring soon
        val itemInitialEnd = now + 15 * 60_000L
        engine.startScheduledSession(10L, itemInitialEnd, itemId = 5L)
        assertTrue(renderPort.rendered.last().first.isExpiringSoon)

        // Extend single item by 30m -> 45m remaining, clears isExpiringSoon, reschedules item dual alarms
        assertTrue(engine.extendSession30m(checklistId = 10L, itemId = 5L))
        val expectedItemEnd = itemInitialEnd + 1_800_000L
        assertEquals(Triple(10L, 5L, expectedItemEnd), alarmPort.itemScheduled.last())
        assertEquals(
            listOf(10L, 5L, expectedItemEnd - 1_800_000L, expectedItemEnd),
            alarmPort.itemWarnScheduled.last(),
        )
        renderPort.rendered.last().first.let { snap ->
            assertEquals(5L, snap.itemId)
            assertEquals(45L, snap.remainingMinutes)
            assertFalse(snap.isExpiringSoon)
            assertTrue(snap.isSilentUpdate)
        }

        // Single-item in 4s pending-close undo state ignores extend
        assertTrue(engine.markItemDoneFromLiveSurface(5L))
        assertFalse(engine.extendSession30m(checklistId = 10L, itemId = 5L))
    }

    @Test
    fun expiringWarningAlarm_enforcesStrictFourConditionsAndSilentlyActivatesAmberState() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 0),
                ),
            )
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val endAt = now + 60 * 60_000L
        engine.startScheduledSession(10L, endAt)
        assertFalse(renderPort.rendered.last().first.isExpiringSoon)
        assertEquals(Triple(10L, endAt - 1_800_000L, endAt), alarmPort.warnScheduled.last())

        // Advance to T - 30m
        now = endAt - 1_800_000L

        // Condition 4 failure: mismatched expectedEndAtMillis -> no-op
        val rendersBefore = renderPort.rendered.size
        assertFalse(engine.handleExpiringWarningAlarm(checklistId = 10L, expectedEndAtMillis = endAt - 60_000L))
        assertEquals(rendersBefore, renderPort.rendered.size)

        // All 4 conditions met -> silent redraw with isExpiringSoon = true
        assertTrue(engine.handleExpiringWarningAlarm(checklistId = 10L, expectedEndAtMillis = endAt))
        renderPort.rendered.last().first.let { snap ->
            assertTrue(snap.isExpiringSoon)
            assertTrue(snap.isSilentUpdate)
            assertEquals(30L, snap.remainingMinutes)
        }

        // Condition 2 failure: dismissed session must NOT be revived
        assertTrue(engine.markSessionDismissed(checklistId = 10L, expectedEndAtMillis = endAt))
        assertTrue(alarmPort.warnCancelled.contains(10L))
        val rendersAfterDismiss = renderPort.rendered.size
        assertFalse(engine.handleExpiringWarningAlarm(checklistId = 10L, expectedEndAtMillis = endAt))
        assertEquals(rendersAfterDismiss, renderPort.rendered.size)

        // Condition 3 failure: completed checklist must NOT trigger warning redraw
        engine.startScheduledSession(10L, endAt)
        dataSource.setItemChecked(101L, true)
        val rendersBeforeCompleted = renderPort.rendered.size
        assertFalse(engine.handleExpiringWarningAlarm(checklistId = 10L, expectedEndAtMillis = endAt))
        assertEquals(rendersBeforeCompleted, renderPort.rendered.size)

        // Condition 1 failure: missing session -> no-op
        assertFalse(engine.handleExpiringWarningAlarm(checklistId = 999L, expectedEndAtMillis = endAt))
    }

    @Test
    fun checklistVisualFormatterAndHyperIslandPhase4Helpers_matchLayoutAndSilentGuardContract() = runBlocking {
        // CONTINUOUS progress line (ZH & EN)
        assertEquals(
            "▓▓▓░░ 3/5 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 3,
                totalCount = 5,
                previewIndex = 0,
                uncheckedCount = 2,
                stepIndicatorText = null,
                untilCompactText = "至 22:30",
            ),
        )
        assertEquals(
            "▓▓▓░░ 3/5 · Until 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 3,
                totalCount = 5,
                previewIndex = 0,
                uncheckedCount = 2,
                stepIndicatorText = null,
                untilCompactText = "Until 22:30",
            ),
        )

        // STEP_LOCATOR progress line (ZH & EN)
        assertEquals(
            "○●○○ 2/4 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.STEP_LOCATOR,
                checkedCount = 1,
                totalCount = 5,
                previewIndex = 1,
                uncheckedCount = 4,
                stepIndicatorText = "2/4",
                untilCompactText = "至 22:30",
            ),
        )
        assertEquals(
            "○●○○ 2/4 · Until 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.STEP_LOCATOR,
                checkedCount = 1,
                totalCount = 5,
                previewIndex = 1,
                uncheckedCount = 4,
                stepIndicatorText = "2/4",
                untilCompactText = "Until 22:30",
            ),
        )

        // Sliding window dots when uncheckedCount > 6
        assertEquals("●○○○○○›", LiveChecklistVisualFormatter.formatStepLocatorDots(previewIndex = 0, uncheckedCount = 8))
        assertEquals("‹○○○●○○›", LiveChecklistVisualFormatter.formatStepLocatorDots(previewIndex = 4, uncheckedCount = 8))
        assertEquals("‹○○○○○●", LiveChecklistVisualFormatter.formatStepLocatorDots(previewIndex = 7, uncheckedCount = 8))

        // Silent redraw float config suppresses float/islandFirstFloat/reopen
        val silentFloat = HyperIslandLiveRenderer.resolveFloatConfig(
            isPendingCloseUndo = false,
            isUpdateRedraw = false,
            isSilentUpdate = true,
        )
        assertFalse(silentFloat.enableFloat)
        assertFalse(silentFloat.islandFirstFloat)
        assertFalse(silentFloat.reopen)

        // Expiring amber accent overrides normal accent, except during undo grace state
        assertEquals(
            0xFFF59E0B.toInt(),
            HyperIslandLiveRenderer.resolveEffectiveAccentArgb(
                accentArgb = 0xFF38BDF8.toInt(),
                isExpiringSoon = true,
                isPendingCloseUndo = false,
            ),
        )
        assertEquals(
            0xFFD97706.toInt(),
            HyperIslandLiveRenderer.resolveEffectiveButtonSeedArgb(
                accentArgb = 0xFF38BDF8.toInt(),
                isExpiringSoon = true,
                isPendingCloseUndo = false,
            ),
        )
        assertEquals(
            0xFF38BDF8.toInt(),
            HyperIslandLiveRenderer.resolveEffectiveAccentArgb(
                accentArgb = 0xFF38BDF8.toInt(),
                isExpiringSoon = true,
                isPendingCloseUndo = true,
            ),
        )

        // Per-checklist LiveProgressBarStyle flows from store into snapshot
        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "Carry-On",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "Keys", isChecked = false, sortOrder = 0),
                ),
            )
        }
        val store = FakeSessionStore().apply {
            progressStyles[10L] = LiveProgressBarStyle.STEP_LOCATOR
        }
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = FakeAlarmPort(),
            renderPort = renderPort,
            clock = { now },
        )
        engine.startManualSession(10L)
        assertEquals(LiveProgressBarStyle.STEP_LOCATOR, renderPort.rendered.last().first.progressBarStyle)
    }

    @Test
    fun singleItemExpiringProgressAndActionStyle_followPhase45Contract() {
        // Expiring remaining progress clamps to [15, 100] over a 30-minute window
        assertEquals(15, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(-5L))
        assertEquals(15, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(0L))
        assertEquals(15, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(1L))
        assertEquals(15, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(4L))
        assertEquals(16, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(5L))
        assertEquals(50, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(15L))
        assertEquals(66, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(20L))
        assertEquals(100, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(30L))
        assertEquals(100, HyperIslandLiveRenderer.resolveItemExpiringProgressPercent(45L))

        val baseItemSnapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            title = "Take Meds",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_000L,
            endAtMillis = 3_601_000L,
            remainingMinutes = 45L,
            accentArgb = 0xFF38BDF8.toInt(),
            itemId = 5L,
            iconEmoji = "💊",
            isPendingCloseUndo = false,
            isExpiringSoon = false,
        )

        // Single-item normal state: pure Emoji small island, 0% big island progress
        assertEquals(0, baseItemSnapshot.progressPercent)
        assertEquals(0, HyperIslandLiveRenderer.resolveIslandProgressPercent(baseItemSnapshot))
        assertFalse(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(baseItemSnapshot))

        // Single-item expiring state: circular progress on both small and big islands, >= 15% floor
        val expiringZeroMin = baseItemSnapshot.copy(remainingMinutes = 0L, isExpiringSoon = true)
        assertEquals(0, expiringZeroMin.progressPercent)
        assertEquals(15, HyperIslandLiveRenderer.resolveIslandProgressPercent(expiringZeroMin))
        assertTrue(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(expiringZeroMin))

        val expiringHalfway = baseItemSnapshot.copy(remainingMinutes = 15L, isExpiringSoon = true)
        assertEquals(50, HyperIslandLiveRenderer.resolveIslandProgressPercent(expiringHalfway))
        assertTrue(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(expiringHalfway))

        val expiringFullWindow = baseItemSnapshot.copy(remainingMinutes = 30L, isExpiringSoon = true)
        assertEquals(100, HyperIslandLiveRenderer.resolveIslandProgressPercent(expiringFullWindow))
        assertTrue(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(expiringFullWindow))

        // Single-item 4s undo grace state: 100% progress ring even if isExpiringSoon was true
        val undoGrace = baseItemSnapshot.copy(
            remainingMinutes = 10L,
            isExpiringSoon = true,
            isPendingCloseUndo = true,
        )
        assertEquals(100, HyperIslandLiveRenderer.resolveIslandProgressPercent(undoGrace))
        assertTrue(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(undoGrace))

        // Checklist session keeps existing progress calculation and circular small island
        val checklistSnapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            title = "Carry-On",
            checkedCount = 2,
            totalCount = 5,
            startAtMillis = 1_000L,
            endAtMillis = 1_801_000L,
            remainingMinutes = 10L,
            accentArgb = 0xFF38BDF8.toInt(),
            itemId = null,
            isExpiringSoon = true,
        )
        assertEquals(40, HyperIslandLiveRenderer.resolveIslandProgressPercent(checklistSnapshot))
        assertTrue(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(checklistSnapshot))

        // Single-item normal and expiring primary done circle actions share unified neutral dark gray fill with WCAG >= 4.5
        val normalCircle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
            accentArgb = 0xFF38BDF8.toInt(),
            isPendingCloseUndo = false,
            isExpiringSoon = false,
        )
        val expiringCircle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
            accentArgb = 0xFF38BDF8.toInt(),
            isPendingCloseUndo = false,
            isExpiringSoon = true,
        )
        assertEquals("#00000000", normalCircle.actionBgColorHex)
        assertEquals(0xFF3E3E40.toInt(), normalCircle.circleFillArgb)
        assertEquals("#3E3E40", normalCircle.circleFillHex)
        assertEquals("#00000000", expiringCircle.actionBgColorHex)
        assertEquals(0xFF3E3E40.toInt(), expiringCircle.circleFillArgb)
        assertEquals("#3E3E40", expiringCircle.circleFillHex)
        assertEquals(normalCircle, expiringCircle)
        assertEquals(0x59FFFFFF, expiringCircle.circleBorderArgb)
        assertEquals(0xFFF2F4F7.toInt(), expiringCircle.iconStrokeArgb)
        assertTrue(
            ThemeColorMath.contrastRatio(
                0xFFF2F4F7.toInt(),
                expiringCircle.circleFillArgb,
            ) >= 4.5,
        )
    }

    @Test
    fun startManualSession_defaultsTo120Minutes() = runBlocking {
        val now = 1_760_000_000_000L
        assertEquals(120L, LiveSessionCoordinator.DEFAULT_MANUAL_DURATION_MINUTES)

        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "Carry-On", checkedCount = 0, totalCount = 3)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val status = engine.startManualSession(checklistId = 10L)
        assertEquals(LiveSessionStartStatus.STARTED, status)
        assertEquals(1, store.sessions.size)
        val record = store.sessions.single()
        assertEquals(now + 7_200_000L, record.endAtMillis)
        assertFalse(record.isAlwaysOn)
        assertEquals(listOf(10L to (now + 7_200_000L)), alarmPort.scheduled)
        assertEquals(120L, renderPort.rendered.last().first.remainingMinutes)
    }

    @Test
    fun alwaysOnSingleItemLifecycle_handles4sUndoAutoResurrectOnUncheckBootAndDisable() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "每日必帶", checkedCount = 0, totalCount = 2)
            items[1L] = LiveItemState(1L, 10L, "吃維他命", "每日必帶", isChecked = false)
        }
        val alwaysOnSchedule = ReminderEntity(
            id = 500L,
            checklistId = 10L,
            itemId = 1L,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "icon:medical",
        )
        dataSource.alwaysOnSchedules.add(alwaysOnSchedule)

        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val undoTimer = FakeUndoTimerPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
            undoTimerPort = undoTimer,
        )

        // 1. Enabling 24hr always-on single item starts session immediately with 0 end/warn alarms
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.evaluateAndStartIfInWindow(alwaysOnSchedule, nowMillis = now, zone = ZoneId.of("Asia/Taipei")),
        )
        val started = store.sessions.single()
        assertTrue(started.isAlwaysOn)
        assertEquals(0L, started.endAtMillis)
        assertEquals("icon:medical", started.iconEmoji)
        assertTrue(alarmPort.itemScheduled.isEmpty())
        assertTrue(alarmPort.itemWarnScheduled.isEmpty())
        val initialSnap = renderPort.rendered.last().first
        assertTrue(initialSnap.isAlwaysOn)
        assertFalse(initialSnap.isExpiringSoon)

        // 2. Always-on rejects +30m extend and expiring warning alarms
        assertFalse(engine.extendSession30m(checklistId = 10L, itemId = 1L))
        assertFalse(engine.handleExpiringWarningAlarm(checklistId = 10L, expectedEndAtMillis = 0L, itemId = 1L))

        // 3. Marking item done enters 4s undo grace + 5s fallback alarm; undoing restores always-on with 0 end alarms
        now += 10_000L
        assertTrue(engine.markItemDoneFromLiveSurface(1L))
        assertTrue(dataSource.items[1L]!!.isChecked)
        assertEquals(now + 4000L, store.sessions.single().pendingCloseAtMillis)
        assertEquals(Triple(10L, 1L, now + 5000L), alarmPort.itemScheduled.last())
        assertTrue(renderPort.rendered.last().first.isPendingCloseUndo)
        assertTrue(renderPort.rendered.last().first.isAlwaysOn)

        now += 1500L
        alarmPort.itemScheduled.clear()
        assertTrue(engine.undoItemDoneFromLiveSurface(1L))
        assertFalse(dataSource.items[1L]!!.isChecked)
        assertNull(store.sessions.single().pendingCloseAtMillis)
        assertTrue("Undoing always-on must not schedule finite end alarm", alarmPort.itemScheduled.isEmpty())
        assertTrue(alarmPort.itemCancelled.contains(1L))

        // 4. Mark done again and let 4s timeout close island (DB KIND_LIVE_UPDATE stays enabled)
        now += 2000L
        assertTrue(engine.markItemDoneFromLiveSurface(1L))
        now += 4000L
        assertTrue(undoTimer.fireTimeout(1L))
        assertTrue(store.sessions.isEmpty())
        assertTrue(renderPort.itemCancelled.contains(1L))
        assertEquals(1, dataSource.alwaysOnSchedules.size)

        // 5. Unchecking item (manual or via KIND_AUTO_RESTORE) + sync auto-recreates always-on island
        now += 60_000L
        dataSource.setItemChecked(1L, false)
        val renderedBeforeResurrect = renderPort.rendered.size
        engine.syncAllActiveSessionsNow()
        assertEquals(1, store.sessions.size)
        assertTrue(store.sessions.single().isAlwaysOn)
        assertEquals(0L, store.sessions.single().endAtMillis)
        assertEquals(renderedBeforeResurrect + 1, renderPort.rendered.size)

        // 6. Boot restore preserves/rebuilds unchecked 24hr always-on item without expiry or alarms
        now += 86_400_000L
        alarmPort.itemScheduled.clear()
        val renderedBeforeBoot = renderPort.rendered.size
        engine.restoreAfterBoot()
        assertEquals(1, store.sessions.size)
        assertTrue(store.sessions.single().isAlwaysOn)
        assertTrue(alarmPort.itemScheduled.isEmpty())
        assertEquals(renderedBeforeBoot + 1, renderPort.rendered.size)

        // 7. User disables DB KIND_LIVE_UPDATE -> sync closes immediately and never auto-resurrects
        dataSource.alwaysOnSchedules.clear()
        renderPort.itemCancelled.clear()
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        assertTrue(renderPort.itemCancelled.contains(1L))
    }

    @Test
    fun alwaysOnChecklistLifecycle_handlesAllCheckedCloseResetResurrectAndDismissMute() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            registerChecklistItems(
                checklistId = 10L,
                title = "隨身包",
                entities = listOf(
                    CheckItemEntity(id = 101L, checklistId = 10L, label = "鑰匙", isChecked = false, sortOrder = 0),
                    CheckItemEntity(id = 102L, checklistId = 10L, label = "錢包", isChecked = false, sortOrder = 1),
                    CheckItemEntity(id = 103L, checklistId = 10L, label = "耳機", isChecked = false, sortOrder = 2),
                ),
            )
        }
        val alwaysOnChecklist = ReminderEntity(
            id = 600L,
            checklistId = 10L,
            itemId = null,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "icon:luggage",
        )
        dataSource.alwaysOnSchedules.add(alwaysOnChecklist)

        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        // 1. Start 24hr always-on checklist with custom iconEmoji and 0 alarms
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.evaluateAndStartIfInWindow(alwaysOnChecklist, nowMillis = now, zone = ZoneId.of("Asia/Taipei")),
        )
        assertEquals(1, store.sessions.size)
        assertTrue(store.sessions.single().isAlwaysOn)
        assertEquals(0L, store.sessions.single().endAtMillis)
        assertEquals("icon:luggage", store.sessions.single().iconEmoji)
        assertTrue(alarmPort.scheduled.isEmpty())
        assertTrue(alarmPort.warnScheduled.isEmpty())
        assertFalse(engine.extendSession30m(checklistId = 10L))

        // 2. Checking all items temporarily closes island while DB schedule stays enabled
        dataSource.setItemChecked(101L, true)
        dataSource.setItemChecked(102L, true)
        dataSource.setItemChecked(103L, true)
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        assertTrue(renderPort.cancelled.contains(10L))

        // 3. Resetting / unchecking an item auto-resurrects always-on checklist island
        dataSource.setItemChecked(101L, false)
        dataSource.setItemChecked(102L, false)
        val rendersBeforeReset = renderPort.rendered.size
        engine.syncAllActiveSessionsNow()
        assertEquals(1, store.sessions.size)
        assertTrue(store.sessions.single().isAlwaysOn)
        assertFalse(store.sessions.single().dismissed)
        assertEquals(rendersBeforeReset + 1, renderPort.rendered.size)

        // 4. Dismissing always-on checklist notification temporarily mutes it with dismissedUncheckedCount=2
        assertTrue(engine.markSessionDismissed(checklistId = 10L, expectedEndAtMillis = 0L))
        assertTrue(store.sessions.single().dismissed)
        assertEquals(2, store.sessions.single().dismissedUncheckedCount)

        // Checking off one item (unchecked 2 -> 1) stays muted and ratchets dismissedUncheckedCount down to 1
        val rendersWhileMuted = renderPort.rendered.size
        dataSource.setItemChecked(101L, true)
        engine.syncAllActiveSessionsNow()
        assertEquals(rendersWhileMuted, renderPort.rendered.size)
        assertTrue(store.sessions.single().dismissed)
        assertEquals(1, store.sessions.single().dismissedUncheckedCount)

        // Unchecking an item (unchecked 1 -> 2) increases unchecked count -> auto-restores island
        dataSource.setItemChecked(101L, false)
        engine.syncAllActiveSessionsNow()
        assertEquals(rendersWhileMuted + 1, renderPort.rendered.size)
        assertFalse(store.sessions.single().dismissed)
        assertNull(store.sessions.single().dismissedUncheckedCount)

        // 5. Dismiss again, then restoreAfterBoot() clears mute and restores always-on checklist
        assertTrue(engine.markSessionDismissed(checklistId = 10L, expectedEndAtMillis = 0L))
        assertTrue(store.sessions.single().dismissed)
        val rendersBeforeBoot = renderPort.rendered.size
        now += 3_600_000L
        engine.restoreAfterBoot()
        assertEquals(rendersBeforeBoot + 1, renderPort.rendered.size)
        assertFalse(store.sessions.single().dismissed)

        // 6. Disabling DB KIND_LIVE_UPDATE permanently closes island
        dataSource.alwaysOnSchedules.clear()
        renderPort.cancelled.clear()
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        assertTrue(renderPort.cancelled.contains(10L))
    }

    @Test
    fun liveIconSpecNormalization_legacyRawEmojiFallsBackToNullAndValidSpecsPreserved() = runBlocking {
        val taipei = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 20, 8, 30).atZone(taipei).toInstant().toEpochMilli()
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "隨身包", checkedCount = 0, totalCount = 3)
            checklists[20L] = LiveChecklistProgress(20L, "出差包", checkedCount = 0, totalCount = 2)
            items[1L] = LiveItemState(1L, 10L, "吃維他命", "隨身包", isChecked = false)
            items[2L] = LiveItemState(2L, 10L, "護照", "隨身包", isChecked = false)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        val endAt = now + 3_600_000L

        // 1. Legacy bare emoji in manual/scheduled/evaluate/alwaysOn falls back to null (DefaultBell)
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startManualSession(checklistId = 10L, durationMinutes = 60L, iconEmoji = "🎒"),
        )
        assertNull(store.sessions.first { it.sessionKey == "checklist:10" }.iconEmoji)
        assertNull(renderPort.rendered.last().first.iconEmoji)
        assertEquals(LiveIconSpec.DefaultBell, renderPort.rendered.last().first.resolvedIconSpec)

        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startScheduledSession(10L, endAt, itemId = 1L, iconEmoji = "💊"),
        )
        assertNull(store.sessions.first { it.sessionKey == "item:1" }.iconEmoji)
        assertNull(renderPort.rendered.last().first.iconEmoji)
        assertEquals(LiveIconSpec.DefaultBell, renderPort.rendered.last().first.resolvedIconSpec)

        val legacyReminder = ReminderEntity(
            id = 700L,
            checklistId = 10L,
            itemId = 2L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0x1F,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 600,
            liveIconEmoji = "🛂",
        )
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.evaluateAndStartIfInWindow(legacyReminder, nowMillis = now, zone = taipei),
        )
        assertNull(store.sessions.first { it.sessionKey == "item:2" }.iconEmoji)
        assertNull(renderPort.rendered.last().first.iconEmoji)

        // 2. Valid icon:<key> and text:<1..2> specs are preserved across update and alwaysOn paths
        assertTrue(engine.updateChecklistLiveIconEmoji(checklistId = 10L, iconEmoji = "icon:luggage"))
        assertEquals("icon:luggage", store.sessions.first { it.sessionKey == "checklist:10" }.iconEmoji)
        assertEquals("icon:luggage", renderPort.rendered.last().first.iconEmoji)
        assertEquals(
            LiveIconSpec.LibraryIcon("luggage"),
            renderPort.rendered.last().first.resolvedIconSpec,
        )

        // Invalid icon key and raw emoji on updateChecklistLiveIconEmoji fall back to null
        assertTrue(engine.updateChecklistLiveIconEmoji(checklistId = 10L, iconEmoji = "icon:nonexistent"))
        assertNull(store.sessions.first { it.sessionKey == "checklist:10" }.iconEmoji)
        assertEquals(LiveIconSpec.DefaultBell, renderPort.rendered.last().first.resolvedIconSpec)

        assertTrue(engine.updateChecklistLiveIconEmoji(checklistId = 10L, iconEmoji = "text:開會"))
        assertEquals("text:開會", store.sessions.first { it.sessionKey == "checklist:10" }.iconEmoji)
        assertEquals(
            LiveIconSpec.CustomText("開會"),
            renderPort.rendered.last().first.resolvedIconSpec,
        )

        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startAlwaysOnSession(checklistId = 20L, itemId = null, iconEmoji = "text:藥"),
        )
        assertEquals("text:藥", store.sessions.first { it.sessionKey == "checklist:20" }.iconEmoji)
        assertEquals(
            LiveIconSpec.CustomText("藥"),
            renderPort.rendered.last().first.resolvedIconSpec,
        )

        // 3. Legacy persisted ActiveLiveSessionRecord with raw emoji is normalized during sync & boot restore
        store.sessions = listOf(
            ActiveLiveSessionRecord(
                checklistId = 10L,
                startAtMillis = now - 60_000L,
                endAtMillis = endAt,
                source = LiveSessionSource.MANUAL,
                iconEmoji = "🎒",
            ),
            ActiveLiveSessionRecord(
                checklistId = 10L,
                startAtMillis = now - 60_000L,
                endAtMillis = endAt,
                source = LiveSessionSource.SCHEDULED,
                itemId = 1L,
                iconEmoji = "💊",
            ),
        )
        renderPort.rendered.clear()
        engine.syncAllActiveSessionsNow()
        assertNull(store.sessions.first { it.sessionKey == "checklist:10" }.iconEmoji)
        assertNull(store.sessions.first { it.sessionKey == "item:1" }.iconEmoji)
        assertTrue(renderPort.rendered.all { it.first.iconEmoji == null })

        store.sessions = store.sessions.map { it.copy(iconEmoji = "🛂") }
        renderPort.rendered.clear()
        engine.restoreAfterBoot()
        assertTrue(store.sessions.all { it.iconEmoji == null })
        assertTrue(renderPort.rendered.all { it.first.iconEmoji == null })
    }

    @Test
    fun startManualSession_supports60And240MinuteDurationsAndRejectsNonPositive() = runBlocking {
        assertEquals(60L, LiveSessionCoordinator.DURATION_1_HOUR_MINUTES)
        assertEquals(120L, LiveSessionCoordinator.DEFAULT_MANUAL_DURATION_MINUTES)
        assertEquals(240L, LiveSessionCoordinator.DURATION_4_HOURS_MINUTES)

        val now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "隨身包", checkedCount = 0, totalCount = 3)
            checklists[20L] = LiveChecklistProgress(20L, "長途行李", checkedCount = 0, totalCount = 5)
            checklists[30L] = LiveChecklistProgress(30L, "無效時長", checkedCount = 0, totalCount = 2)
        }
        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        // 1hr (60 minutes): end = now + 3_600_000L, warn = now + 1_800_000L
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startManualSession(checklistId = 10L, durationMinutes = 60L, iconEmoji = "icon:luggage"),
        )
        val oneHourRecord = store.sessions.first { it.sessionKey == "checklist:10" }
        assertFalse(oneHourRecord.isAlwaysOn)
        assertEquals(now + 3_600_000L, oneHourRecord.endAtMillis)
        assertEquals("icon:luggage", oneHourRecord.iconEmoji)
        assertEquals(10L to (now + 3_600_000L), alarmPort.scheduled.last())
        assertEquals(Triple(10L, now + 1_800_000L, now + 3_600_000L), alarmPort.warnScheduled.last())
        val oneHourSnap = renderPort.rendered.last().first
        assertFalse(oneHourSnap.isAlwaysOn)
        assertEquals(60L, oneHourSnap.remainingMinutes)

        // 4hr (240 minutes): end = now + 14_400_000L, warn = now + 12_600_000L
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.startManualSession(checklistId = 20L, durationMinutes = 240L, iconEmoji = "text:出發"),
        )
        val fourHourRecord = store.sessions.first { it.sessionKey == "checklist:20" }
        assertFalse(fourHourRecord.isAlwaysOn)
        assertEquals(now + 14_400_000L, fourHourRecord.endAtMillis)
        assertEquals("text:出發", fourHourRecord.iconEmoji)
        assertEquals(20L to (now + 14_400_000L), alarmPort.scheduled.last())
        assertEquals(Triple(20L, now + 12_600_000L, now + 14_400_000L), alarmPort.warnScheduled.last())
        val fourHourSnap = renderPort.rendered.last().first
        assertFalse(fourHourSnap.isAlwaysOn)
        assertEquals(240L, fourHourSnap.remainingMinutes)

        // Non-positive durations (0L and -15L) are rejected with INVALID_WINDOW without side effects
        val alarmCountBefore = alarmPort.scheduled.size
        assertEquals(
            LiveSessionStartStatus.INVALID_WINDOW,
            engine.startManualSession(checklistId = 30L, durationMinutes = 0L),
        )
        assertEquals(
            LiveSessionStartStatus.INVALID_WINDOW,
            engine.startManualSession(checklistId = 30L, durationMinutes = -15L),
        )
        assertFalse(store.sessions.any { it.checklistId == 30L })
        assertEquals(alarmCountBefore, alarmPort.scheduled.size)
    }

    @Test
    fun stopSession_timedAndAlwaysOnDisable_cancelsAlarmsAndPreventsResurrection() = runBlocking {
        var now = 1_760_000_000_000L
        val dataSource = FakeDataSource().apply {
            checklists[10L] = LiveChecklistProgress(10L, "1hr清單", checkedCount = 0, totalCount = 3)
            checklists[20L] = LiveChecklistProgress(20L, "4hr清單", checkedCount = 0, totalCount = 3)
            checklists[30L] = LiveChecklistProgress(30L, "常駐清單", checkedCount = 0, totalCount = 3)
        }
        val alwaysOnChecklist = ReminderEntity(
            id = 800L,
            checklistId = 30L,
            itemId = null,
            hour = 0,
            minute = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "icon:star",
        )
        dataSource.alwaysOnSchedules.add(alwaysOnChecklist)

        val store = FakeSessionStore()
        val alarmPort = FakeAlarmPort()
        val renderPort = FakeRenderPort()
        val engine = LiveSessionCoordinatorEngine(
            dataSource = dataSource,
            stateStore = store,
            alarmPort = alarmPort,
            renderPort = renderPort,
            clock = { now },
        )

        // Start 1hr, 4hr, and 24hr always-on sessions
        assertEquals(LiveSessionStartStatus.STARTED, engine.startManualSession(10L, durationMinutes = 60L))
        assertEquals(LiveSessionStartStatus.STARTED, engine.startManualSession(20L, durationMinutes = 240L))
        assertEquals(
            LiveSessionStartStatus.STARTED,
            engine.evaluateAndStartIfInWindow(alwaysOnChecklist, nowMillis = now, zone = ZoneId.of("Asia/Taipei")),
        )
        assertEquals(3, store.sessions.size)

        // Stopping timed 1hr and 4hr sessions cancels end + warn alarms and notifications
        assertTrue(engine.stopSession(checklistId = 10L))
        assertTrue(alarmPort.cancelled.contains(10L))
        assertTrue(alarmPort.warnCancelled.contains(10L))
        assertTrue(renderPort.cancelled.contains(10L))
        assertFalse(store.sessions.any { it.checklistId == 10L })

        assertTrue(engine.stopSession(checklistId = 20L))
        assertTrue(alarmPort.cancelled.contains(20L))
        assertTrue(alarmPort.warnCancelled.contains(20L))
        assertTrue(renderPort.cancelled.contains(20L))
        assertFalse(store.sessions.any { it.checklistId == 20L })

        // Stale finite end-alarm firing must NOT kill active 24hr always-on session
        assertFalse(
            engine.stopSession(
                checklistId = 30L,
                expectedEndAtMillis = now + 3_600_000L,
                disableAlwaysOnSchedule = true,
            ),
        )
        assertEquals(1, store.sessions.size)
        assertEquals(1, dataSource.alwaysOnSchedules.size)
        assertTrue(dataSource.disabledAlwaysOnTargets.isEmpty())

        // Explicit single-call stop with disableAlwaysOnSchedule = true clears session AND DB always-on schedule
        assertTrue(engine.stopSession(checklistId = 30L, disableAlwaysOnSchedule = true))
        assertTrue(store.sessions.isEmpty())
        assertTrue(dataSource.alwaysOnSchedules.isEmpty())
        assertEquals(listOf(30L to null), dataSource.disabledAlwaysOnTargets)
        assertTrue(renderPort.cancelled.contains(30L))

        // Subsequent sync and boot restore must NOT resurrect the stopped always-on checklist
        now += 60_000L
        engine.syncAllActiveSessionsNow()
        assertTrue(store.sessions.isEmpty())
        now += 3_600_000L
        engine.restoreAfterBoot()
        assertTrue(store.sessions.isEmpty())
    }
}
