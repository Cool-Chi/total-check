package com.example.totalcheck.data.repository

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistDao
import com.example.totalcheck.data.local.ChecklistEntity

/**
 * Seeds initial localized sample checklists and items when the database is empty.
 */
internal class DefaultChecklistSeeder(
    private val dao: ChecklistDao,
    private val seedContentProvider: SeedContentProvider,
) {
    suspend fun seedInitialDataInTx(): Boolean {
        if (dao.getChecklistCount() > 0) return false
        val seedLists = seedContentProvider.loadSeedChecklists()
        if (seedLists.isEmpty()) return false

        val allItems = ArrayList<CheckItemEntity>()
        seedLists.forEachIndexed { listIndex, seed ->
            val checklistId = dao.insertChecklist(
                ChecklistEntity(name = seed.name, sortOrder = listIndex)
            )
            seed.itemLabels.forEachIndexed { idx, label ->
                allItems.add(
                    CheckItemEntity(
                        checklistId = checklistId,
                        label = label,
                        isChecked = idx >= 4,
                        sortOrder = idx,
                    )
                )
            }
        }
        if (allItems.isNotEmpty()) {
            dao.insertItems(allItems)
        }
        return true
    }
}
