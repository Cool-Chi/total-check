package com.example.totalcheck.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.totalcheck.R
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.widget.WidgetSyncManager

/**
 * Pure JVM abstraction over Room's `withTransaction` boundary.
 */
interface TransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

class RoomTransactionRunner(
    private val database: AppDatabase,
) : TransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)
}

/**
 * Pure JVM abstraction over system alarm scheduling and notification dismissal.
 */
interface ReminderPort {
    fun scheduleReminder(reminder: ReminderEntity)
    fun cancelReminder(reminderId: Long)
    fun cancelReminders(reminders: List<ReminderEntity>)
    fun cancelNotificationForReminder(reminderId: Long)
}

class AndroidReminderPort(
    context: Context,
) : ReminderPort {
    private val appContext = context.applicationContext

    override fun scheduleReminder(reminder: ReminderEntity) {
        ReminderScheduler.scheduleReminder(appContext, reminder)
    }

    override fun cancelReminder(reminderId: Long) {
        ReminderScheduler.cancelReminder(appContext, reminderId)
    }

    override fun cancelReminders(reminders: List<ReminderEntity>) {
        ReminderScheduler.cancelReminders(appContext, reminders)
    }

    override fun cancelNotificationForReminder(reminderId: Long) {
        NotificationHelper.cancelNotificationForReminder(appContext, reminderId)
    }
}

/**
 * Pure JVM abstraction over desktop widget synchronization triggers.
 */
interface WidgetSyncPort {
    fun notifyDataChanged()
    suspend fun notifyDataChangedNow()
}

class AndroidWidgetSyncPort(
    context: Context,
) : WidgetSyncPort {
    private val appContext = context.applicationContext

    override fun notifyDataChanged() {
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    override suspend fun notifyDataChangedNow() {
        WidgetSyncManager.notifyDataChangedNow(appContext)
    }
}

/**
 * Pure JVM abstraction over Live Session and Quick-Add notification synchronization triggers.
 */
interface LiveUpdateSyncPort {
    fun notifyDataChanged()
    suspend fun notifyDataChangedNow()
}

object NoOpLiveUpdateSyncPort : LiveUpdateSyncPort {
    override fun notifyDataChanged() = Unit
    override suspend fun notifyDataChangedNow() = Unit
}

data class SeedChecklistData(
    val name: String,
    val itemLabels: List<String>,
)

interface SeedContentProvider {
    fun loadSeedChecklists(): List<SeedChecklistData>
}

object EmptySeedContentProvider : SeedContentProvider {
    override fun loadSeedChecklists(): List<SeedChecklistData> = emptyList()
}

class AndroidSeedContentProvider(
    context: Context,
) : SeedContentProvider {
    private val appContext = context.applicationContext

    override fun loadSeedChecklists(): List<SeedChecklistData> {
        val localizedContext = AppLanguageManager.wrapContext(appContext)
        val res = localizedContext.resources
        return listOf(
            SeedChecklistData(
                name = localizedContext.getString(R.string.seed_checklist_carry_on),
                itemLabels = res.getStringArray(R.array.seed_items_carry_on).toList(),
            ),
            SeedChecklistData(
                name = localizedContext.getString(R.string.seed_checklist_lab),
                itemLabels = res.getStringArray(R.array.seed_items_lab).toList(),
            ),
            SeedChecklistData(
                name = localizedContext.getString(R.string.seed_checklist_travel),
                itemLabels = res.getStringArray(R.array.seed_items_travel).toList(),
            ),
        )
    }
}

internal fun ReminderPort.cancelAlarmsAndNotifications(reminders: List<ReminderEntity>) {
    if (reminders.isEmpty()) return
    cancelReminders(reminders)
    reminders.forEach { reminder ->
        cancelNotificationForReminder(reminder.id)
    }
}
