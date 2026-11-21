package com.example.totalcheck.data.parser

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.main.TagCatalog
import com.example.totalcheck.ui.main.TagDefinition
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AppBackupPreferences(
    val isDarkMode: Boolean,
    val useDynamicColor: Boolean,
    val appLanguage: AppLanguage
)

data class AppBackupChecklistEntry(
    val name: String,
    val sortOrder: Int,
    val displayConfig: ChecklistDisplayConfig,
    val checklistTags: List<TransferTagSpec>,
    val items: List<TransferItemSpec>,
    val reminders: List<TransferReminderSpec>
) {
    fun toFullChecklistTransferPayload(): FullChecklistTransferPayload {
        return FullChecklistTransferPayload(
            checklistName = name,
            items = items,
            checklistTags = checklistTags,
            referencedGlobalTags = emptyList(),
            reminders = reminders,
            displayConfig = displayConfig
        )
    }
}

data class AppBackupPayload(
    val exportedAtMillis: Long,
    val schemaVersion: Int,
    val preferences: AppBackupPreferences?,
    val globalTags: List<TransferTagSpec>,
    val checklists: List<AppBackupChecklistEntry>
) {
    val checklistCount: Int get() = checklists.size
    val activeItemCount: Int get() = checklists.sumOf { entry -> entry.items.count { !it.isArchived } }
    val archivedItemCount: Int get() = checklists.sumOf { entry -> entry.items.count { it.isArchived } }
    val reminderCount: Int get() = checklists.sumOf { it.reminders.size }
    val globalTagCount: Int get() = globalTags.size
}

sealed interface AppBackupParseResult {
    data object Empty : AppBackupParseResult
    data object SingleChecklistFormatDetected : AppBackupParseResult
    data class Invalid(val reason: String) : AppBackupParseResult
    data class Success(val payload: AppBackupPayload) : AppBackupParseResult
}

/**
 * 全應用程式設定與資料備份編解碼器（`totalcheck.app_backup.v1`）：
 * 完整封裝深淺色主題、動態取色、APP 語言、全域標籤池，以及全部清單（含排序、自訂顯示文字、清單標籤、活動與封存項目、提醒與自動復原排程）。
 */
object AppBackupCodec {

    const val SCHEMA_FORMAT = "totalcheck.app_backup.v1"
    const val SCHEMA_VERSION = 1
    private const val SCOPE_CHECKLIST = "CHECKLIST"
    private const val SCOPE_ITEM = "ITEM"

    private val FILE_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")

    fun suggestBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val formatted = Instant.ofEpochMilli(nowMillis)
            .atZone(ZoneId.systemDefault())
            .format(FILE_TIMESTAMP_FORMATTER)
        return "TotalCheck_Backup_$formatted.json"
    }

    fun buildAppBackupJson(
        preferences: AppBackupPreferences,
        globalTags: List<TagDefinition>,
        checklists: List<ChecklistEntity>,
        allItems: List<CheckItemEntity>,
        allReminders: List<ReminderEntity>,
        checklistTagPools: Map<Long, List<TagDefinition>>,
        checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val itemsByChecklistId = allItems.groupBy { it.checklistId }
        val remindersByChecklistId = allReminders.groupBy { it.checklistId }

        val globalTagsArray = JSONArray()
        val seenGlobalNames = HashSet<String>()
        for (tag in globalTags) {
            val cleanName = TagCatalog.sanitizeTagName(tag.name)
            if (cleanName.isEmpty() || !seenGlobalNames.add(cleanName)) continue
            globalTagsArray.put(
                JSONObject().apply {
                    put("name", cleanName)
                    put("iconKey", tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY })
                }
            )
        }

        val orderedChecklists = checklists.sortedWith(
            compareBy<ChecklistEntity> { it.sortOrder }.thenBy { it.id }
        )
        val checklistsArray = JSONArray()
        orderedChecklists.forEachIndexed { checklistIndex, checklist ->
            val rawItems = itemsByChecklistId[checklist.id].orEmpty()
            val activeOrdered = rawItems
                .filter { !it.isArchived }
                .sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
            val archivedOrdered = rawItems
                .filter { it.isArchived }
                .sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
            val combinedItems = activeOrdered + archivedOrdered

            val itemIdToLocalId = HashMap<Long, Int>(combinedItems.size)
            val itemsArray = JSONArray()
            combinedItems.forEachIndexed { idx, item ->
                val localId = idx + 1
                itemIdToLocalId[item.id] = localId
                val parsedTags = TagCatalog.parseItemTags(item.tags)
                itemsArray.put(
                    JSONObject().apply {
                        put("localId", localId)
                        put("label", item.label)
                        put("isChecked", item.isChecked)
                        put("sortOrder", item.sortOrder)
                        put("isArchived", item.isArchived)
                        put("tags", JSONArray(parsedTags))
                        if (item.category.isNotEmpty()) put("category", item.category)
                        if (item.iconKey.isNotEmpty() && item.iconKey != "default") put("iconKey", item.iconKey)
                        if (item.note.isNotEmpty()) put("note", item.note)
                        if (item.quantity != 1) put("quantity", item.quantity)
                        if (item.priority != 0) put("priority", item.priority)
                    }
                )
            }

            val checklistTagsArray = JSONArray()
            val seenLocalNames = HashSet<String>()
            for (tag in checklistTagPools[checklist.id].orEmpty()) {
                val cleanName = TagCatalog.sanitizeTagName(tag.name)
                if (cleanName.isEmpty() || !seenLocalNames.add(cleanName)) continue
                checklistTagsArray.put(
                    JSONObject().apply {
                        put("name", cleanName)
                        put("iconKey", tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY })
                    }
                )
            }

            val remindersArray = JSONArray()
            for (rem in remindersByChecklistId[checklist.id].orEmpty().sortedBy { it.id }) {
                val mappedLocalId = if (rem.itemId == null) {
                    null
                } else {
                    itemIdToLocalId[rem.itemId] ?: continue
                }
                remindersArray.put(
                    JSONObject().apply {
                        put("scope", if (mappedLocalId == null) SCOPE_CHECKLIST else SCOPE_ITEM)
                        if (mappedLocalId != null) {
                            put("itemLocalId", mappedLocalId)
                        }
                        put("scheduleKind", normalizeScheduleKind(rem.scheduleKind))
                        put("hour", rem.hour.coerceIn(0, 23))
                        put("minute", rem.minute.coerceIn(0, 59))
                        put("repeatDaysBitmask", rem.repeatDaysBitmask and ReminderFormatter.DAILY_MASK)
                        put("onlyIfUnchecked", rem.onlyIfUnchecked)
                        put("isEnabled", rem.isEnabled)
                    }
                )
            }

            val cleanDisplayConfig = (checklistDisplayConfigs[checklist.id] ?: ChecklistDisplayConfig()).normalized()
            checklistsArray.put(
                JSONObject().apply {
                    put("name", checklist.name)
                    put("sortOrder", checklistIndex)
                    if (!cleanDisplayConfig.isDefault) {
                        put("displayConfig", cleanDisplayConfig.toJsonObject())
                    }
                    put("checklistTags", checklistTagsArray)
                    put("items", itemsArray)
                    put("reminders", remindersArray)
                }
            )
        }

        val root = JSONObject().apply {
            put("format", SCHEMA_FORMAT)
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAt", exportedAtMillis)
            put(
                "preferences",
                JSONObject().apply {
                    put("isDarkMode", preferences.isDarkMode)
                    put("useDynamicColor", preferences.useDynamicColor)
                    put("appLanguage", preferences.appLanguage.storageCode)
                }
            )
            put("globalTags", globalTagsArray)
            put("checklists", checklistsArray)
        }
        return root.toString(2)
    }

    fun parseAppBackupJson(rawText: String): AppBackupParseResult {
        val trimmed = rawText.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return AppBackupParseResult.Empty

        val root = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return AppBackupParseResult.Invalid("Invalid JSON syntax")

        val format = root.optString("format").trim()
        if (format.startsWith("totalcheck.checklist")) {
            return AppBackupParseResult.SingleChecklistFormatDetected
        }
        val isAppBackup = format.startsWith("totalcheck.app_backup") ||
            (root.optJSONArray("checklists") != null && (root.has("preferences") || root.has("globalTags")))
        if (!isAppBackup) {
            return AppBackupParseResult.Invalid("Unrecognized backup format")
        }

        val exportedAt = root.optLong("exportedAt", 0L).coerceAtLeast(0L)
        val schemaVersion = root.optInt("schemaVersion", SCHEMA_VERSION).coerceAtLeast(1)

        val prefsObj = root.optJSONObject("preferences")
        val preferences = prefsObj?.let { obj ->
            AppBackupPreferences(
                isDarkMode = obj.optBoolean("isDarkMode", true),
                useDynamicColor = obj.optBoolean("useDynamicColor", false),
                appLanguage = AppLanguage.fromStorageCode(obj.optString("appLanguage", AppLanguage.SYSTEM.storageCode))
            )
        }

        val globalTags = parseTagArray(root.optJSONArray("globalTags"))
        val rawChecklists = root.optJSONArray("checklists")
            ?: return AppBackupParseResult.Invalid("Missing checklists array")

        val entries = ArrayList<AppBackupChecklistEntry>(rawChecklists.length())
        for (cIdx in 0 until rawChecklists.length()) {
            val cObj = rawChecklists.optJSONObject(cIdx) ?: continue
            val name = cObj.optString("name").trim()
            val sortOrder = cObj.optInt("sortOrder", cIdx)
            val displayConfig = ChecklistDisplayConfig.fromJsonObject(cObj.optJSONObject("displayConfig"))
            val checklistTags = parseTagArray(cObj.optJSONArray("checklistTags"))

            val rawItems = cObj.optJSONArray("items")
            val parsedItems = ArrayList<TransferItemSpec>(rawItems?.length() ?: 0)
            val usedLocalIds = HashSet<Int>(rawItems?.length() ?: 0)
            var nextAutoLocalId = 1
            if (rawItems != null) {
                for (i in 0 until rawItems.length()) {
                    val obj = rawItems.optJSONObject(i) ?: continue
                    val label = obj.optString("label").trim()
                    if (label.isEmpty()) continue
                    val candidateLocalId = obj.optInt("localId", -1)
                    val localId = if (candidateLocalId > 0 && usedLocalIds.add(candidateLocalId)) {
                        candidateLocalId
                    } else {
                        while (!usedLocalIds.add(nextAutoLocalId)) {
                            nextAutoLocalId += 1
                        }
                        nextAutoLocalId++
                    }

                    val rawTagsArr = obj.optJSONArray("tags")
                    val tagTokens = ArrayList<String>(TagCatalog.MAX_TAGS_PER_ITEM)
                    if (rawTagsArr != null) {
                        for (t in 0 until rawTagsArr.length()) {
                            val clean = TagCatalog.sanitizeTagToken(rawTagsArr.optString(t))
                            if (clean.isNotEmpty() && clean !in tagTokens && tagTokens.size < TagCatalog.MAX_TAGS_PER_ITEM) {
                                tagTokens.add(clean)
                            }
                        }
                    } else {
                        val serializedTags = obj.optString("tags")
                        if (serializedTags.isNotBlank()) {
                            tagTokens.addAll(TagCatalog.parseItemTags(serializedTags))
                        }
                    }

                    parsedItems.add(
                        TransferItemSpec(
                            localId = localId,
                            label = label,
                            isChecked = obj.optBoolean("isChecked", false),
                            sortOrder = obj.optInt("sortOrder", i),
                            isArchived = obj.optBoolean("isArchived", false),
                            tags = tagTokens,
                            category = obj.optString("category", "").trim(),
                            iconKey = obj.optString("iconKey", "default").ifBlank { "default" },
                            note = obj.optString("note", "").trim(),
                            quantity = obj.optInt("quantity", 1).coerceAtLeast(1),
                            priority = obj.optInt("priority", 0)
                        )
                    )
                }
            }

            if (name.isEmpty() && parsedItems.isEmpty()) continue

            val rawReminders = cObj.optJSONArray("reminders")
            val parsedReminders = ArrayList<TransferReminderSpec>(rawReminders?.length() ?: 0)
            if (rawReminders != null) {
                for (rIdx in 0 until rawReminders.length()) {
                    val rObj = rawReminders.optJSONObject(rIdx) ?: continue
                    val hour = rObj.optInt("hour", -1)
                    val minute = rObj.optInt("minute", -1)
                    if (hour !in 0..23 || minute !in 0..59) continue
                    val scope = rObj.optString("scope", SCOPE_CHECKLIST).uppercase()
                    val itemLocalId = if (scope == SCOPE_ITEM || rObj.has("itemLocalId")) {
                        val id = rObj.optInt("itemLocalId", -1)
                        if (id > 0) id else null
                    } else {
                        null
                    }
                    if (scope == SCOPE_ITEM && itemLocalId == null) continue
                    parsedReminders.add(
                        TransferReminderSpec(
                            itemLocalId = itemLocalId,
                            scheduleKind = normalizeScheduleKind(rObj.optString("scheduleKind")),
                            hour = hour,
                            minute = minute,
                            repeatDaysBitmask = rObj.optInt("repeatDaysBitmask", 0) and ReminderFormatter.DAILY_MASK,
                            onlyIfUnchecked = rObj.optBoolean("onlyIfUnchecked", true),
                            isEnabled = rObj.optBoolean("isEnabled", true)
                        )
                    )
                }
            }

            entries.add(
                AppBackupChecklistEntry(
                    name = name,
                    sortOrder = sortOrder,
                    displayConfig = displayConfig,
                    checklistTags = checklistTags,
                    items = parsedItems,
                    reminders = parsedReminders
                )
            )
        }

        if (entries.isEmpty() && globalTags.isEmpty() && preferences == null) {
            return AppBackupParseResult.Invalid("Backup contains no restorable data")
        }

        return AppBackupParseResult.Success(
            AppBackupPayload(
                exportedAtMillis = exportedAt,
                schemaVersion = schemaVersion,
                preferences = preferences,
                globalTags = globalTags,
                checklists = entries.sortedBy { it.sortOrder }
            )
        )
    }

    private fun parseTagArray(arr: JSONArray?): List<TransferTagSpec> {
        if (arr == null || arr.length() == 0) return emptyList()
        val result = ArrayList<TransferTagSpec>(arr.length())
        val seen = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val cleanName = TagCatalog.sanitizeTagName(obj.optString("name"))
            if (cleanName.isEmpty() || !seen.add(cleanName)) continue
            val iconKey = obj.optString("iconKey").ifBlank { TagCatalog.DEFAULT_ICON_KEY }
            result.add(TransferTagSpec(name = cleanName, iconKey = iconKey))
        }
        return result
    }

    private fun normalizeScheduleKind(raw: String?): String {
        return if (raw.equals(ReminderEntity.KIND_AUTO_RESTORE, ignoreCase = true)) {
            ReminderEntity.KIND_AUTO_RESTORE
        } else {
            ReminderEntity.KIND_REMINDER
        }
    }
}
