package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.testutil.FakeMainRepositoryPort
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM coroutine tests covering [SerialMutationQueue] and [OptimisticOverlayStore]
 * optimistic application, sequence-guarded rollback, and DB catch-up pruning.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OptimisticOverlayStoreTest {

    @Test
    fun serialMutationQueue_executesFifoAndIsolatesTaskFailuresWithRollback() = runTest {
        val queue = SerialMutationQueue(this)
        val trace = CopyOnWriteArrayList<String>()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var optimisticState = "initial"

        queue.enqueue {
            trace.add("task1_start")
            firstStarted.complete(Unit)
            releaseFirst.await()
            optimisticState = "task1_committed"
            trace.add("task1_done")
        }

        queue.enqueue {
            trace.add("task2_start")
            val before = optimisticState
            optimisticState = "task2_optimistic"
            val result = runCatching { throw IllegalStateException("Simulated persistence failure") }
            if (result.isFailure) {
                optimisticState = before
                trace.add("task2_rolled_back")
                throw result.exceptionOrNull()!!
            }
        }

        queue.enqueue {
            trace.add("task3_start:$optimisticState")
            optimisticState = "task3_committed"
            trace.add("task3_done")
        }

        firstStarted.await()
        releaseFirst.complete(Unit)
        queue.closeAndJoin()

        assertEquals("task3_committed", optimisticState)
        assertEquals(
            listOf(
                "task1_start",
                "task1_done",
                "task2_start",
                "task2_rolled_back",
                "task3_start:task1_committed",
                "task3_done"
            ),
            trace.toList()
        )
    }

    @Test
    fun toggleItemChecked_rollsBackToDbStateWhenPersistenceFails() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val item = CheckItemEntity(id = 10L, checklistId = 1L, label = "Wallet", isChecked = false, sortOrder = 0)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
            initialItems = listOf(item),
        )
        val gate = CompletableDeferred<Unit>()
        repo.onSetItemChecked = { _, _ ->
            gate.await()
            throw IllegalStateException("disk full")
        }

        val store = OptimisticOverlayStore(
            scope = backgroundScope,
            repository = repo,
            defaultDispatcher = dispatcher,
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()
        assertEquals(10L, store.itemsByChecklist.value[1L]?.firstOrNull()?.id)

        store.toggleItemChecked(item)
        runCurrent()
        assertTrue(store.itemsByChecklist.value[1L]!!.first().isChecked)

        gate.complete(Unit)
        store.closeAndJoin()
        advanceUntilIdle()
        assertFalse(store.itemsByChecklist.value[1L]!!.first().isChecked)
    }

    @Test
    fun rapidMutations_olderFailureDoesNotClobberNewerInFlightMutation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val item = CheckItemEntity(id = 20L, checklistId = 1L, label = "Old", isChecked = false, sortOrder = 0)
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 1L, name = "Daily", sortOrder = 0)),
            initialItems = listOf(item),
        )
        val firstGate = CompletableDeferred<Unit>()
        repo.onUpdateItemLabel = { itemId, newLabel ->
            if (newLabel == "FirstFail") {
                firstGate.await()
                throw IllegalStateException("transient IO error")
            }
            repo.itemsFlow.value = repo.itemsFlow.value.map {
                if (it.id == itemId) it.copy(label = newLabel) else it
            }
        }

        val store = OptimisticOverlayStore(
            scope = backgroundScope,
            repository = repo,
            defaultDispatcher = dispatcher,
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()

        store.renameItem(20L, "FirstFail")
        store.renameItem(20L, "SecondWin")
        runCurrent()
        assertEquals("SecondWin", store.itemsByChecklist.value[1L]!!.first().label)

        firstGate.complete(Unit)
        store.closeAndJoin()
        advanceUntilIdle()

        assertEquals(listOf("label:20:FirstFail", "label:20:SecondWin"), repo.recordedCalls)
        assertEquals("SecondWin", store.itemsByChecklist.value[1L]!!.first().label)
    }

    @Test
    fun reorderChecklistItems_appliesOptimisticallyAndPrunesWhenDbCatchesUp() = runTest(UnconfinedTestDispatcher()) {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val items = listOf(
            CheckItemEntity(id = 1L, checklistId = 5L, label = "A", sortOrder = 0),
            CheckItemEntity(id = 2L, checklistId = 5L, label = "B", sortOrder = 1),
            CheckItemEntity(id = 3L, checklistId = 5L, label = "C", sortOrder = 2),
        )
        val repo = FakeMainRepositoryPort(
            initialChecklists = listOf(ChecklistEntity(id = 5L, name = "Pack", sortOrder = 0)),
            initialItems = items,
        )

        val store = OptimisticOverlayStore(
            scope = backgroundScope,
            repository = repo,
            defaultDispatcher = dispatcher,
            sharingStarted = SharingStarted.Eagerly,
        )
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L, 3L), store.itemsByChecklist.value[5L]?.map { it.id })

        store.reorderChecklistItems(
            checklistId = 5L,
            reorderedVisibleIds = listOf(3L, 1L, 2L),
            isFiltered = false,
        )
        runCurrent()
        assertEquals(listOf(3L, 1L, 2L), store.itemsByChecklist.value[5L]?.map { it.id })

        store.closeAndJoin()
        advanceUntilIdle()

        assertEquals(listOf("reorder:3,1,2"), repo.recordedCalls)
        assertEquals(listOf(3L, 1L, 2L), repo.itemsFlow.value.map { it.id })
    }
}
