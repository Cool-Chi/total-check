package com.example.totalcheck.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    @Query("SELECT * FROM reminders ORDER BY id ASC")
    fun observeAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY id ASC")
    suspend fun getAllReminders(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE isEnabled = 1 ORDER BY id ASC")
    suspend fun getEnabledReminders(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: Long): ReminderEntity?

    @Query(
        "SELECT * FROM reminders WHERE checklistId = :checklistId AND itemId IS NULL AND scheduleKind = 'REMINDER' LIMIT 1"
    )
    suspend fun getChecklistLevelReminder(checklistId: Long): ReminderEntity?

    @Query(
        "SELECT * FROM reminders WHERE checklistId = :checklistId AND itemId IS NULL AND scheduleKind = :scheduleKind LIMIT 1"
    )
    suspend fun getChecklistLevelSchedule(
        checklistId: Long,
        scheduleKind: String,
    ): ReminderEntity?

    @Query(
        "SELECT * FROM reminders WHERE itemId = :itemId AND scheduleKind = :scheduleKind LIMIT 1"
    )
    suspend fun getItemLevelReminder(
        itemId: Long,
        scheduleKind: String = ReminderEntity.KIND_REMINDER
    ): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE itemId = :itemId ORDER BY id ASC")
    suspend fun getItemSchedules(itemId: Long): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE itemId IN (:itemIds) ORDER BY id ASC")
    suspend fun getSchedulesForItems(itemIds: List<Long>): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE checklistId = :checklistId")
    suspend fun getRemindersByChecklist(checklistId: Long): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminders(reminders: List<ReminderEntity>)

    @Update
    suspend fun updateReminder(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminderById(id: Long)

    @Query(
        "UPDATE reminders SET isEnabled = :isEnabled, triggerEpochMillis = :triggerEpochMillis WHERE id = :id"
    )
    suspend fun setReminderEnabled(id: Long, isEnabled: Boolean, triggerEpochMillis: Long)

    @Query(
        "UPDATE reminders SET isEnabled = 0, triggerEpochMillis = 0, targetDateEpochDay = NULL WHERE id = :id"
    )
    suspend fun disableAndClearTargetDate(id: Long)

    @Query("UPDATE reminders SET checklistId = :checklistId WHERE itemId = :itemId")
    suspend fun updateChecklistIdForItem(itemId: Long, checklistId: Long)

    @Query("DELETE FROM reminders")
    suspend fun deleteAllReminders()
}
