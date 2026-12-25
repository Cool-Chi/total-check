package com.example.totalcheck.data.liveupdate

import android.content.Context
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.reminder.AlarmGateway
import com.example.totalcheck.data.reminder.AlarmTarget
import com.example.totalcheck.data.reminder.ReminderScheduleEngine
import com.example.totalcheck.data.theme.CorePaletteArgb
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

        override suspend fun getChecklistProgress(checklistId: Long): LiveChecklistProgress? =
            checklists[checklistId]

        override suspend fun getAllChecklistsWithProgress(): List<LiveChecklistProgress> =
            checklists.values.toList()
    }

    private class FakeSessionStore(
        var channelMode: LiveUpdateChannelMode = LiveUpdateChannelMode.AUTO,
        var accentArgb: Int = CorePaletteArgb.DARK_PRIMARY,
    ) : LiveSessionStateStore {
        var sessions: List<ActiveLiveSessionRecord> = emptyList()

        override suspend fun readSessions(): List<ActiveLiveSessionRecord> = sessions

        override suspend fun writeSessions(records: List<ActiveLiveSessionRecord>) {
            sessions = records
        }

        override suspend fun readChannelMode(): LiveUpdateChannelMode = channelMode

        override suspend fun readAccentArgb(): Int = accentArgb
    }

    private class FakeAlarmPort : LiveSessionAlarmPort {
        val scheduled = ArrayList<Pair<Long, Long>>()
        val cancelled = ArrayList<Long>()

        override fun scheduleEndAlarm(checklistId: Long, endAtMillis: Long) {
            scheduled.add(checklistId to endAtMillis)
        }

        override fun cancelEndAlarm(checklistId: Long) {
            cancelled.add(checklistId)
        }
    }

    private class FakeRenderPort : LiveSessionRenderPort {
        val rendered = ArrayList<Pair<LiveSessionRenderSnapshot, LiveUpdateChannelMode>>()
        val cancelled = ArrayList<Long>()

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
        assertEquals(0x30000001, QuickAddNotificationManager.NOTIFICATION_ID)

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

        // ReminderScheduleEngine schedules LiveSessionEnd via exactIdle (not alarmClock)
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
        }
        val scheduleEngine = ReminderScheduleEngine(alarmGateway = gateway, clock = { 10_000L })
        scheduleEngine.scheduleLiveSessionEnd(checklistId = 5L, endAtMillis = 70_000L)
        scheduleEngine.cancelLiveSessionEnd(checklistId = 5L)

        assertEquals(
            listOf(
                "exactIdle:70000:LiveSessionEnd(checklistId=5, endAtMillis=70000)",
                "cancelLiveEnd:5",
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
        assertNotEquals(
            LiveUpdatePocTester.NOTIFICATION_ID_ANDROID_16,
            LiveUpdatePocTester.NOTIFICATION_ID_HYPER_ISLAND,
        )
    }
}
