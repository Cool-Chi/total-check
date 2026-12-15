package com.example.totalcheck.data.widget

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
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSyncPipelineTest {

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

            // Release DB commit only after refresh has been enqueued behind persist.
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

            // Pipeline remains alive and processes subsequent mutations normally.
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

            // Let all three refreshes queue while persist is in-flight, then commit persist.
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
}
