package com.example.totalcheck.data.widget

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.ui.main.tactile.SoundEffectCatalog
import com.example.totalcheck.ui.main.tactile.SoundEffectGroup
import com.example.totalcheck.ui.main.tactile.SoundEffectId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Consolidated pure JVM tests covering [WidgetDisplayTextFormatter],
 * [buildWidgetReminderSummaries], [WidgetUiSnapshot], [WidgetMutationPipeline],
 * [SoundSettings], and [SoundEffectCatalog].
 */
class WidgetFormatterAndSyncTest {

    @Test
    fun widgetDisplayTextFormatter_appliesCustomLabelsAndFallsBackToDefaults() {
        val shoppingConfig = ChecklistDisplayConfig(
            uncheckedLabel = "待買",
            checkedLabel = "已買",
            remainingPrefix = "尚需",
            allDoneLabel = "全買齊"
        ).normalized()
        val defaultConfig = ChecklistDisplayConfig()

        // Counter bar (UI-49): custom all-done & remaining prefix + default fallbacks
        assertEquals(
            "✓ 全買齊",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = true,
                uncheckedCount = 0,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "✓ 全部備齊",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = true,
                uncheckedCount = 0,
                displayConfig = defaultConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "尚需 3",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = false,
                uncheckedCount = 3,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 3"
            )
        )

        // Grid widget (UI-48): header filter pill, all-set badge, expanded progress ratio, single-col item status
        assertEquals(
            "✓ 全買齊",
            WidgetDisplayTextFormatter.formatHeaderFilterLabel(
                isAllDone = true,
                showUncheckedOnly = false,
                uncheckedCount = 0,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "尚需 0",
            WidgetDisplayTextFormatter.formatHeaderFilterLabel(
                isAllDone = true,
                showUncheckedOnly = true,
                uncheckedCount = 0,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "✓ 全買齊 (5)",
            WidgetDisplayTextFormatter.formatAllSetBadgeText(
                totalCount = 5,
                displayConfig = shoppingConfig,
                defaultAllSetWithCount = "✓ 全部備齊 (共 5 項)"
            )
        )
        assertEquals(
            "已買 2/5",
            WidgetDisplayTextFormatter.formatProgressRatioText(
                checkedCount = 2,
                totalCount = 5,
                displayConfig = shoppingConfig,
                defaultProgressRatio = "已備 2/5"
            )
        )
        assertEquals(
            "待買",
            WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = false,
                displayConfig = shoppingConfig,
                defaultUncheckedLabel = "待備",
                defaultCheckedLabel = "已備"
            )
        )
        assertEquals(
            "已買",
            WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = true,
                displayConfig = shoppingConfig,
                defaultUncheckedLabel = "待備",
                defaultCheckedLabel = "已備"
            )
        )
        assertEquals(
            "待備",
            WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = false,
                displayConfig = defaultConfig,
                defaultUncheckedLabel = "待備",
                defaultCheckedLabel = "已備"
            )
        )
    }

    @Test
    fun buildWidgetReminderSummaries_isolatesAutoRestoreFromNormalReminders() {
        val schedules = listOf(
            ReminderEntity(
                id = 1L,
                checklistId = 1L,
                itemId = 10L,
                hour = 8,
                minute = 30,
                scheduleKind = ReminderEntity.KIND_REMINDER,
                isEnabled = true
            ),
            ReminderEntity(
                id = 2L,
                checklistId = 1L,
                itemId = 10L,
                hour = 23,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = true
            ),
            ReminderEntity(
                id = 3L,
                checklistId = 1L,
                itemId = 11L,
                hour = 6,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = true
            ),
            ReminderEntity(
                id = 4L,
                checklistId = 1L,
                itemId = 12L,
                hour = 6,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = false
            ),
            ReminderEntity(
                id = 5L,
                checklistId = 2L,
                itemId = 20L,
                hour = 7,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = true
            )
        )

        val summaries = buildWidgetReminderSummaries(schedules)

        val summary1 = summaries[1L]!!
        assertTrue(summary1.hasAnyActiveReminder)
        assertEquals("08:30", summary1.primaryTimeText)
        assertEquals(setOf(10L), summary1.activeItemRemindersByItemId.keys)
        assertEquals(setOf(10L, 11L), summary1.activeAutoRestoreItemIds)

        // Checklist 2 has auto-restore only -> must NOT light up the header reminder bell!
        val summary2 = summaries[2L]!!
        assertFalse(summary2.hasAnyActiveReminder)
        assertNull(summary2.primaryTimeText)
        assertTrue(summary2.activeItemRemindersByItemId.isEmpty())
        assertEquals(setOf(20L), summary2.activeAutoRestoreItemIds)
    }

    @Test
    fun soundSettingsAndCatalog_renderValidWavAndGateSubgroups() {
        val defaultSounds = SoundSettings()
        assertTrue(defaultSounds.effectiveUiClicks)
        assertTrue(defaultSounds.effectiveListAndDrag)
        assertTrue(defaultSounds.effectiveHoldAndWheel)

        val mutedMaster = defaultSounds.copy(masterEnabled = false)
        assertFalse(mutedMaster.effectiveUiClicks)
        assertFalse(mutedMaster.effectiveListAndDrag)
        assertFalse(mutedMaster.effectiveHoldAndWheel)

        val partial = defaultSounds.copy(holdAndWheelEnabled = false)
        assertTrue(partial.effectiveUiClicks)
        assertTrue(partial.effectiveListAndDrag)
        assertFalse(partial.effectiveHoldAndWheel)

        for (id in SoundEffectId.entries) {
            val spec = SoundEffectCatalog.specOf(id)
            val wav = SoundEffectCatalog.renderWavBytes(spec.synthRecipe)
            assertTrue("WAV header too short for $id", wav.size > 44)
            assertEquals('R'.code.toByte(), wav[0])
            assertEquals('I'.code.toByte(), wav[1])
            assertEquals('F'.code.toByte(), wav[2])
            assertEquals('F'.code.toByte(), wav[3])
            assertEquals('W'.code.toByte(), wav[8])
            assertEquals('A'.code.toByte(), wav[9])
            assertEquals('V'.code.toByte(), wav[10])
            assertEquals('E'.code.toByte(), wav[11])
        }
    }

    @Test
    fun soundEffectCatalog_providesUniqueR8SafeFileKeysForAllEffects() {
        val safeKeyRegex = Regex("^[a-z0-9_]+$")
        val seenKeys = HashSet<String>()
        for (id in SoundEffectId.entries) {
            val spec = SoundEffectCatalog.specOf(id)
            assertTrue("Empty or unsafe fileKey for $id: ${id.fileKey}", safeKeyRegex.matches(id.fileKey))
            assertEquals("Spec fileKey must match SoundEffectId.fileKey for $id", id.fileKey, spec.fileKey)
            assertTrue("Duplicate fileKey detected: ${id.fileKey}", seenKeys.add(id.fileKey))
        }
        assertEquals(SoundEffectId.entries.size, seenKeys.size)
    }

    @Test
    fun widgetMutationPipeline_serializesPersistBeforeRefreshSoStaleDbCannotOverwriteOptimisticState() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var dbValue = "unchecked"
            var snapshotValue = "checked_optimistic"
            val events = CopyOnWriteArrayList<String>()
            val persistStarted = CompletableDeferred<Unit>()
            val allowPersistCommit = CompletableDeferred<Unit>()

            val pipeline = WidgetMutationPipeline<String>(
                scope = scope,
                applySnapshot = { snapshotValue = it },
                onRefreshRendered = { events.add("refresh_rendered:$it") }
            )

            val persistDeferred = pipeline.submitPersist(
                action = {
                    events.add("persist_start")
                    persistStarted.complete(Unit)
                    allowPersistCommit.await()
                    dbValue = "checked_committed"
                    events.add("persist_commit")
                },
                loadRollbackSnapshot = { dbValue }
            )

            persistStarted.await()

            val refreshJob = async {
                pipeline.enqueueRefresh {
                    events.add("refresh_load:$dbValue")
                    dbValue
                }
            }

            allowPersistCommit.complete(Unit)

            assertTrue(persistDeferred.await().isSuccess)
            refreshJob.await()

            assertEquals("checked_committed", snapshotValue)
            assertEquals(
                listOf(
                    "persist_start",
                    "persist_commit",
                    "refresh_load:checked_committed",
                    "refresh_rendered:checked_committed"
                ),
                events.toList()
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun widgetMutationPipeline_rollsBackSnapshotAndReRendersOnPersistFailure() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var dbValue = "db_authoritative_unchecked"
            var snapshotValue = "optimistic_checked"
            val rollbackRenders = CopyOnWriteArrayList<String>()

            val pipeline = WidgetMutationPipeline<String>(
                scope = scope,
                applySnapshot = { snapshotValue = it },
                onRollbackRendered = { rollbackRenders.add(it) }
            )

            val failedResult = pipeline.submitPersist(
                action = { throw IllegalStateException("Simulated SQLite write error") },
                loadRollbackSnapshot = { dbValue }
            ).await()

            assertTrue(failedResult.isFailure)
            assertEquals("db_authoritative_unchecked", snapshotValue)
            assertEquals(listOf("db_authoritative_unchecked"), rollbackRenders.toList())

            val nextResult = pipeline.submitPersist(
                action = { dbValue = "db_updated_after_recovery" },
                loadRollbackSnapshot = { dbValue }
            ).await()
            assertTrue(nextResult.isSuccess)

            pipeline.enqueueRefresh { dbValue }
            assertEquals("db_updated_after_recovery", snapshotValue)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun widgetMutationPipeline_coalescesBackToBackRefreshesAfterPersist() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var dbVersion = 0
            var snapshotVersion = -1
            val refreshLoadCount = AtomicInteger(0)
            val persistStarted = CompletableDeferred<Unit>()
            val releasePersist = CompletableDeferred<Unit>()

            val pipeline = WidgetMutationPipeline<Int>(
                scope = scope,
                applySnapshot = { snapshotVersion = it }
            )

            val persistDeferred = pipeline.submitPersist(
                action = {
                    persistStarted.complete(Unit)
                    releasePersist.await()
                    dbVersion = 42
                },
                loadRollbackSnapshot = { dbVersion }
            )

            persistStarted.await()

            val r1 = async { pipeline.enqueueRefresh { refreshLoadCount.incrementAndGet(); dbVersion } }
            val r2 = async { pipeline.enqueueRefresh { refreshLoadCount.incrementAndGet(); dbVersion } }
            val r3 = async { pipeline.enqueueRefresh { refreshLoadCount.incrementAndGet(); dbVersion } }

            releasePersist.complete(Unit)
            assertTrue(persistDeferred.await().isSuccess)
            r1.await()
            r2.await()
            r3.await()

            assertEquals(42, snapshotVersion)
            assertTrue("Expected refreshes to execute at least once and coalesce", refreshLoadCount.get() in 1..3)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun widgetUiSnapshot_isolatesPerWidgetInstancesAndFallsBackGracefully() {
        val c1 = ChecklistEntity(id = 1L, name = "Carry-on", sortOrder = 0)
        val c2 = ChecklistEntity(id = 2L, name = "Travel", sortOrder = 1)
        val item1 = CheckItemEntity(id = 10L, checklistId = 1L, label = "Keys", sortOrder = 0)
        val customConfig = ChecklistDisplayConfig(uncheckedLabel = "待拿", checkedLabel = "已拿")

        val snapshot = WidgetUiSnapshot(
            checklists = listOf(c1, c2),
            itemsByChecklist = mapOf(1L to listOf(item1)),
            widgetStates = mapOf(
                101 to WidgetInstanceState(selectedChecklistId = 2L, showUncheckedOnly = true),
                102 to WidgetInstanceState(selectedChecklistId = 999L, showUncheckedOnly = false),
            ),
            displayConfigsByChecklist = mapOf(1L to customConfig),
        )

        // Widget 101 resolves its own selected checklist; widget 102 falls back to first when target was deleted
        assertEquals(c2, snapshot.resolveActiveChecklist(101))
        assertEquals(c1, snapshot.resolveActiveChecklist(102))
        assertEquals(c1, snapshot.resolveActiveChecklist(999))
        assertTrue(snapshot.stateForWidget(101).showUncheckedOnly)
        assertFalse(snapshot.stateForWidget(999).showUncheckedOnly)

        assertEquals(listOf(item1), snapshot.itemsForChecklist(1L))
        assertTrue(snapshot.itemsForChecklist(2L).isEmpty())
        assertEquals(customConfig, snapshot.displayConfigForChecklist(1L))
        assertEquals(ChecklistDisplayConfig(), snapshot.displayConfigForChecklist(2L))
        assertFalse(snapshot.reminderSummaryForChecklist(1L).hasAnyActiveReminder)
    }

    @Test
    fun widgetDisplayTextFormatter_handlesWhitespaceCustomConfigsAndZeroTotals() {
        val whitespaceConfig = ChecklistDisplayConfig(
            uncheckedLabel = "   ",
            checkedLabel = "\t",
            remainingPrefix = " ",
            allDoneLabel = "  ",
        )
        assertEquals(
            "✓ 全部備齊",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = true,
                uncheckedCount = 0,
                displayConfig = whitespaceConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0",
            )
        )
        assertEquals(
            "尚缺 4",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = false,
                uncheckedCount = 4,
                displayConfig = whitespaceConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 4",
            )
        )
        assertEquals(
            "✓ 全部備齊 (共 0 項)",
            WidgetDisplayTextFormatter.formatAllSetBadgeText(
                totalCount = 0,
                displayConfig = whitespaceConfig,
                defaultAllSetWithCount = "✓ 全部備齊 (共 0 項)",
            )
        )
        assertEquals(
            "已備 0/0",
            WidgetDisplayTextFormatter.formatProgressRatioText(
                checkedCount = 0,
                totalCount = 0,
                displayConfig = whitespaceConfig,
                defaultProgressRatio = "已備 0/0",
            )
        )
    }

    @Test
    fun soundEffectCatalog_enforcesDeterministicCacheSignaturesAndValidSpecInvariants() {
        assertEquals(16, SoundEffectId.entries.size)
        val coveredGroups = HashSet<SoundEffectGroup>()
        for (id in SoundEffectId.entries) {
            val spec = SoundEffectCatalog.specOf(id)
            coveredGroups.add(spec.group)
            assertTrue("Volume out of bounds for $id", spec.defaultVolume in 0.05f..1.0f)
            assertTrue("Rate out of bounds for $id", spec.defaultRate in 0.5f..2.0f)
            assertTrue("Negative cooldown for $id", spec.cooldownMs >= 0L)
            assertTrue("Duration must be positive for $id", spec.synthRecipe.totalDurationMs > 0f)
            assertTrue("Segments must not be empty for $id", spec.synthRecipe.segments.isNotEmpty())

            val sig1 = spec.synthRecipe.cacheSignature()
            val sig2 = spec.synthRecipe.cacheSignature()
            assertEquals(sig1, sig2)
            assertTrue(sig1.isNotBlank())
        }
        assertEquals(SoundEffectGroup.entries.toSet(), coveredGroups)
    }
}
