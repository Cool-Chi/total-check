package com.example.totalcheck.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real SQLite migration tests covering [AppDatabase.MIGRATION_1_2] through [AppDatabase.MIGRATION_6_7].
 * Builds authentic legacy SQLite tables at historical versions (v1..v6) and lets Room execute the full
 * migration chain + compiled v7 schema validation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppDatabaseMigrationTest {

    private lateinit var context: Context
    private val createdDbNames = ArrayList<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        for (name in createdDbNames) {
            context.deleteDatabase(name)
        }
        createdDbNames.clear()
    }

    private fun newDbName(tag: String): String {
        val name = "migration_test_${tag}_${System.nanoTime()}.db"
        createdDbNames.add(name)
        return name
    }

    private fun createLegacyDatabase(
        dbName: String,
        version: Int,
        onCreateSql: (SQLiteDatabase) -> Unit,
    ) {
        val helper = object : SQLiteOpenHelper(context, dbName, null, version) {
            override fun onCreate(db: SQLiteDatabase) {
                onCreateSql(db)
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun openMigratedRoomDb(dbName: String): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()

    @Test
    fun migrate_v1ToV6_preservesChecklistsAndItemsAndPassesRoomV6SchemaValidation() = runBlocking {
        val dbName = newDbName("v1_to_v6")
        createLegacyDatabase(dbName, version = 1) { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `checklists` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `check_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `label` TEXT NOT NULL,
                    `isChecked` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `iconKey` TEXT NOT NULL,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_check_items_checklistId` ON `check_items` (`checklistId`)"
            )
            db.execSQL(
                "INSERT INTO `checklists` (`id`, `name`, `sortOrder`, `createdAt`) VALUES (1, 'Carry-On', 0, 1700000000000)"
            )
            db.execSQL(
                "INSERT INTO `check_items` (`id`, `checklistId`, `label`, `isChecked`, `sortOrder`, `category`, `iconKey`) " +
                    "VALUES (10, 1, 'Keys', 1, 0, '', 'default')"
            )
            db.execSQL(
                "INSERT INTO `check_items` (`id`, `checklistId`, `label`, `isChecked`, `sortOrder`, `category`, `iconKey`) " +
                    "VALUES (11, 1, 'Wallet', 0, 1, '', 'default')"
            )
        }

        val roomDb = openMigratedRoomDb(dbName)
        try {
            val checklists = roomDb.checklistDao().getAllChecklists()
            assertEquals(1, checklists.size)
            assertEquals("Carry-On", checklists.first().name)

            val items = roomDb.checklistDao().getItemsByChecklist(1L)
            assertEquals(listOf("Keys", "Wallet"), items.map { it.label })
            assertTrue(items[0].isChecked)
            assertFalse(items[0].isArchived)
            assertEquals(1, items[0].quantity)
            assertEquals(0, items[0].priority)
            assertTrue(items[0].createdAt > 0L)

            // Verify newly migrated v7 reminders and item_status_logs tables work end-to-end
            val reminderId = roomDb.reminderDao().insertReminder(
                ReminderEntity(
                    checklistId = 1L,
                    hour = 8,
                    minute = 30,
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 600,
                    liveIconEmoji = "🔑",
                )
            )
            val savedReminder = roomDb.reminderDao().getReminderById(reminderId)
            assertEquals(true, savedReminder?.liveUpdateEnabled)
            assertEquals(600, savedReminder?.windowEndMinuteOfDay)
            assertEquals("🔑", savedReminder?.liveIconEmoji)

            roomDb.itemStatusLogDao().insertLog(
                ItemStatusLogEntity(
                    itemId = 10L,
                    checklistId = 1L,
                    actionType = ItemStatusLogEntity.ActionType.MIGRATED,
                    previousValue = "v1",
                    newValue = "v6",
                    occurredAt = 1700000001000L,
                )
            )
            assertEquals(1, roomDb.itemStatusLogDao().getRecentLogs().size)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate_v2ToV6_preservesLegacyRemindersWithExpectedDefaults() = runBlocking {
        val dbName = newDbName("v2_to_v6")
        createLegacyDatabase(dbName, version = 2) { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `checklists` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `check_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `label` TEXT NOT NULL,
                    `isChecked` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `iconKey` TEXT NOT NULL,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_check_items_checklistId` ON `check_items` (`checklistId`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `reminders` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `itemId` INTEGER,
                    `hour` INTEGER NOT NULL,
                    `minute` INTEGER NOT NULL,
                    `repeatDaysBitmask` INTEGER NOT NULL,
                    `triggerEpochMillis` INTEGER NOT NULL,
                    `onlyIfUnchecked` INTEGER NOT NULL,
                    `isEnabled` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`itemId`) REFERENCES `check_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_checklistId` ON `reminders` (`checklistId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_itemId` ON `reminders` (`itemId`)")

            db.execSQL("INSERT INTO `checklists` (`id`, `name`, `sortOrder`, `createdAt`) VALUES (2, 'Lab', 0, 1700000000000)")
            db.execSQL(
                "INSERT INTO `reminders` (`id`, `checklistId`, `itemId`, `hour`, `minute`, `repeatDaysBitmask`, `triggerEpochMillis`, `onlyIfUnchecked`, `isEnabled`, `createdAt`) " +
                    "VALUES (5, 2, NULL, 9, 15, 31, 1700005000000, 1, 1, 1700000000000)"
            )
        }

        val roomDb = openMigratedRoomDb(dbName)
        try {
            val reminder = roomDb.reminderDao().getReminderById(5L)
            assertEquals(2L, reminder?.checklistId)
            assertEquals(9, reminder?.hour)
            assertEquals(15, reminder?.minute)
            assertEquals(ReminderEntity.KIND_REMINDER, reminder?.scheduleKind)
            assertNull(reminder?.targetDateEpochDay)
            assertEquals(false, reminder?.liveUpdateEnabled)
            assertNull(reminder?.windowEndMinuteOfDay)
            assertNull(reminder?.liveIconEmoji)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate_v5ToV6_preservesTargetDateAndAddsLiveUpdateColumns() = runBlocking {
        val dbName = newDbName("v5_to_v6")
        createLegacyDatabase(dbName, version = 5) { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `checklists` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `check_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `label` TEXT NOT NULL,
                    `isChecked` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `iconKey` TEXT NOT NULL,
                    `isArchived` INTEGER NOT NULL DEFAULT 0,
                    `createdAt` INTEGER NOT NULL DEFAULT 0,
                    `updatedAt` INTEGER NOT NULL DEFAULT 0,
                    `lastCheckedAt` INTEGER,
                    `archivedAt` INTEGER,
                    `tags` TEXT NOT NULL DEFAULT '',
                    `note` TEXT NOT NULL DEFAULT '',
                    `quantity` INTEGER NOT NULL DEFAULT 1,
                    `priority` INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_check_items_checklistId` ON `check_items` (`checklistId`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `reminders` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `itemId` INTEGER,
                    `hour` INTEGER NOT NULL,
                    `minute` INTEGER NOT NULL,
                    `repeatDaysBitmask` INTEGER NOT NULL,
                    `triggerEpochMillis` INTEGER NOT NULL,
                    `onlyIfUnchecked` INTEGER NOT NULL,
                    `isEnabled` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `scheduleKind` TEXT NOT NULL DEFAULT 'REMINDER',
                    `targetDateEpochDay` INTEGER DEFAULT NULL,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`itemId`) REFERENCES `check_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_checklistId` ON `reminders` (`checklistId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_itemId` ON `reminders` (`itemId`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `item_status_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `itemId` INTEGER NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `actionType` TEXT NOT NULL,
                    `previousValue` TEXT NOT NULL,
                    `newValue` TEXT NOT NULL,
                    `occurredAt` INTEGER NOT NULL,
                    FOREIGN KEY(`itemId`) REFERENCES `check_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_status_logs_itemId` ON `item_status_logs` (`itemId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_status_logs_checklistId` ON `item_status_logs` (`checklistId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_status_logs_occurredAt` ON `item_status_logs` (`occurredAt`)")

            db.execSQL("INSERT INTO `checklists` (`id`, `name`, `sortOrder`, `createdAt`) VALUES (3, 'Trip', 0, 1700000000000)")
            db.execSQL(
                "INSERT INTO `reminders` (`id`, `checklistId`, `itemId`, `hour`, `minute`, `repeatDaysBitmask`, `triggerEpochMillis`, `onlyIfUnchecked`, `isEnabled`, `createdAt`, `scheduleKind`, `targetDateEpochDay`) " +
                    "VALUES (8, 3, NULL, 7, 0, 0, 1740000000000, 1, 1, 1700000000000, 'REMINDER', 20150)"
            )
        }

        val roomDb = openMigratedRoomDb(dbName)
        try {
            val reminder = roomDb.reminderDao().getReminderById(8L)
            assertEquals(20150L, reminder?.targetDateEpochDay)
            assertEquals(false, reminder?.liveUpdateEnabled)
            assertNull(reminder?.windowEndMinuteOfDay)
            assertNull(reminder?.liveIconEmoji)
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate_v6ToV7_preservesExistingRemindersAndSupportsLiveIconEmoji() = runBlocking {
        val dbName = newDbName("v6_to_v7")
        createLegacyDatabase(dbName, version = 6) { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `checklists` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `check_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `label` TEXT NOT NULL,
                    `isChecked` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `iconKey` TEXT NOT NULL,
                    `isArchived` INTEGER NOT NULL DEFAULT 0,
                    `createdAt` INTEGER NOT NULL DEFAULT 0,
                    `updatedAt` INTEGER NOT NULL DEFAULT 0,
                    `lastCheckedAt` INTEGER,
                    `archivedAt` INTEGER,
                    `tags` TEXT NOT NULL DEFAULT '',
                    `note` TEXT NOT NULL DEFAULT '',
                    `quantity` INTEGER NOT NULL DEFAULT 1,
                    `priority` INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_check_items_checklistId` ON `check_items` (`checklistId`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `reminders` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `itemId` INTEGER,
                    `hour` INTEGER NOT NULL,
                    `minute` INTEGER NOT NULL,
                    `repeatDaysBitmask` INTEGER NOT NULL,
                    `triggerEpochMillis` INTEGER NOT NULL,
                    `onlyIfUnchecked` INTEGER NOT NULL,
                    `isEnabled` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `scheduleKind` TEXT NOT NULL DEFAULT 'REMINDER',
                    `targetDateEpochDay` INTEGER DEFAULT NULL,
                    `liveUpdateEnabled` INTEGER NOT NULL DEFAULT 0,
                    `windowEndMinuteOfDay` INTEGER DEFAULT NULL,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`itemId`) REFERENCES `check_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_checklistId` ON `reminders` (`checklistId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_itemId` ON `reminders` (`itemId`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `item_status_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `itemId` INTEGER NOT NULL,
                    `checklistId` INTEGER NOT NULL,
                    `actionType` TEXT NOT NULL,
                    `previousValue` TEXT NOT NULL,
                    `newValue` TEXT NOT NULL,
                    `occurredAt` INTEGER NOT NULL,
                    FOREIGN KEY(`itemId`) REFERENCES `check_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`checklistId`) REFERENCES `checklists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_status_logs_itemId` ON `item_status_logs` (`itemId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_status_logs_checklistId` ON `item_status_logs` (`checklistId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_item_status_logs_occurredAt` ON `item_status_logs` (`occurredAt`)")

            db.execSQL("INSERT INTO `checklists` (`id`, `name`, `sortOrder`, `createdAt`) VALUES (4, 'Daily', 0, 1700000000000)")
            db.execSQL(
                "INSERT INTO `check_items` (`id`, `checklistId`, `label`, `isChecked`, `sortOrder`, `category`, `iconKey`) " +
                    "VALUES (40, 4, 'Meds', 0, 0, '', 'default')"
            )
            db.execSQL(
                "INSERT INTO `reminders` (`id`, `checklistId`, `itemId`, `hour`, `minute`, `repeatDaysBitmask`, `triggerEpochMillis`, `onlyIfUnchecked`, `isEnabled`, `createdAt`, `scheduleKind`, `targetDateEpochDay`, `liveUpdateEnabled`, `windowEndMinuteOfDay`) " +
                    "VALUES (9, 4, NULL, 8, 0, 31, 1740000000000, 1, 1, 1700000000000, 'REMINDER', NULL, 1, 570)"
            )
        }

        val roomDb = openMigratedRoomDb(dbName)
        try {
            val migrated = roomDb.reminderDao().getReminderById(9L)
            assertEquals(4L, migrated?.checklistId)
            assertEquals(true, migrated?.liveUpdateEnabled)
            assertEquals(570, migrated?.windowEndMinuteOfDay)
            assertNull(migrated?.liveIconEmoji)

            val insertedItemReminderId = roomDb.reminderDao().insertReminder(
                ReminderEntity(
                    checklistId = 4L,
                    itemId = 40L,
                    hour = 20,
                    minute = 0,
                    repeatDaysBitmask = 127,
                    scheduleKind = "REMINDER",
                    liveUpdateEnabled = true,
                    windowEndMinuteOfDay = 1320,
                    liveIconEmoji = "💊",
                )
            )
            val savedItemReminder = roomDb.reminderDao().getReminderById(insertedItemReminderId)
            assertEquals(40L, savedItemReminder?.itemId)
            assertEquals(true, savedItemReminder?.liveUpdateEnabled)
            assertEquals(1320, savedItemReminder?.windowEndMinuteOfDay)
            assertEquals("💊", savedItemReminder?.liveIconEmoji)
        } finally {
            roomDb.close()
        }
    }
}
