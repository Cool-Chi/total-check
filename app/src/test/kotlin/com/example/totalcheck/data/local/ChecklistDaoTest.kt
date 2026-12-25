package com.example.totalcheck.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real in-memory SQLite Room DAO tests verifying ADR-001 in-place ordering
 * (`ORDER BY sortOrder ASC, id DESC`, checked items never sink) and batch state transitions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChecklistDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: ChecklistDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.checklistDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun itemsQueries_orderBySortOrderAscIdDesc_andCheckedItemsNeverSink() = runBlocking {
        val checklistId = dao.insertChecklist(ChecklistEntity(name = "Carry-On", sortOrder = 0))

        // Insert out of sortOrder sequence, including a tie on sortOrder = 1 to verify id DESC tie-breaker
        val idSort2 = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Sort2", sortOrder = 2, isChecked = false))
        val idSort1Older = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Sort1Older", sortOrder = 1, isChecked = false))
        val idSort1Newer = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Sort1Newer", sortOrder = 1, isChecked = false))
        val idSort0 = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Sort0", sortOrder = 0, isChecked = false))

        val expectedOrder = listOf(idSort0, idSort1Newer, idSort1Older, idSort2)
        assertEquals(expectedOrder, dao.getItemsByChecklist(checklistId).map { it.id })
        assertEquals(expectedOrder, dao.observeItemsByChecklist(checklistId).first().map { it.id })
        assertEquals(expectedOrder, dao.getAllItems().map { it.id })
        assertEquals(expectedOrder, dao.observeAllItems().first().map { it.id })

        // Checking the top items must NOT move them to the bottom (ADR-001)
        dao.updateItemChecked(idSort0, isChecked = true, updatedAt = 1000L)
        dao.toggleItemChecked(idSort1Newer, updatedAt = 2000L)

        val afterToggle = dao.getItemsByChecklist(checklistId)
        assertEquals(expectedOrder, afterToggle.map { it.id })
        assertTrue(afterToggle[0].isChecked)
        assertTrue(afterToggle[1].isChecked)
        assertFalse(afterToggle[2].isChecked)
        assertFalse(afterToggle[3].isChecked)
        assertEquals(expectedOrder, dao.observeItemsByChecklist(checklistId).first().map { it.id })
        assertEquals(expectedOrder, dao.getAllItems().map { it.id })
        assertEquals(expectedOrder, dao.observeAllItems().first().map { it.id })
    }

    @Test
    fun checkAllResetAndRestore_respectArchivedFlagAndKeepOrder() = runBlocking {
        val checklistId = dao.insertChecklist(ChecklistEntity(name = "Lab", sortOrder = 0))
        val active1 = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Goggles", sortOrder = 0, isChecked = false))
        val active2 = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Badge", sortOrder = 1, isChecked = false))
        val archived = dao.insertItem(CheckItemEntity(checklistId = checklistId, label = "Old Item", sortOrder = 2, isChecked = false, isArchived = true))

        dao.checkAllChecklistItems(checklistId, updatedAt = 5000L)
        assertEquals(setOf(active1, active2), dao.getCheckedItemIds(checklistId).toSet())
        assertFalse(dao.getItemById(archived)!!.isChecked)

        dao.resetChecklistItems(checklistId, updatedAt = 6000L)
        assertTrue(dao.getCheckedItemIds(checklistId).isEmpty())

        dao.restoreCheckedStates(listOf(active1), updatedAt = 7000L)
        assertEquals(listOf(active1), dao.getCheckedItemIds(checklistId))
        assertEquals(listOf(active1, active2, archived), dao.getItemsByChecklist(checklistId).map { it.id })
    }

    @Test
    fun checklistsOrderBySortOrderAscIdAsc_andDeleteCascadesToItems() = runBlocking {
        val cB = dao.insertChecklist(ChecklistEntity(name = "Second", sortOrder = 1))
        val cA1 = dao.insertChecklist(ChecklistEntity(name = "First-A", sortOrder = 0))
        val cA2 = dao.insertChecklist(ChecklistEntity(name = "First-B", sortOrder = 0))

        assertEquals(listOf(cA1, cA2, cB), dao.getAllChecklists().map { it.id })
        assertEquals(listOf(cA1, cA2, cB), dao.observeAllChecklists().first().map { it.id })

        dao.insertItem(CheckItemEntity(checklistId = cB, label = "Temp", sortOrder = 0))
        assertEquals(1, dao.getItemsByChecklist(cB).size)

        dao.deleteChecklist(cB)
        assertTrue(dao.getItemsByChecklist(cB).isEmpty())
        assertEquals(listOf(cA1, cA2), dao.getAllChecklists().map { it.id })
    }
}
