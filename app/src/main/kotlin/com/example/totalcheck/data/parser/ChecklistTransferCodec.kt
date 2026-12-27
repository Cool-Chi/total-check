package com.example.totalcheck.data.parser

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class TransferTagSpec(
    val name: String,
    val iconKey: String = TagCatalog.DEFAULT_ICON_KEY
)

data class TransferItemSpec(
    val localId: Int,
    val label: String,
    val isChecked: Boolean = false,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val tags: List<String> = emptyList(),
    val category: String = "",
    val iconKey: String = "default",
    val note: String = "",
    val quantity: Int = 1,
    val priority: Int = 0
)

data class TransferReminderSpec(
    val itemLocalId: Int? = null,
    val scheduleKind: String = ReminderEntity.KIND_REMINDER,
    val hour: Int,
    val minute: Int,
    val repeatDaysBitmask: Int = 0,
    val onlyIfUnchecked: Boolean = true,
    val isEnabled: Boolean = true,
    val targetDateEpochDay: Long? = null,
    val liveUpdateEnabled: Boolean = false,
    val windowEndMinuteOfDay: Int? = null,
    val liveIconEmoji: String? = null
)

data class FullChecklistTransferPayload(
    val checklistName: String,
    val items: List<TransferItemSpec>,
    val checklistTags: List<TransferTagSpec>,
    val referencedGlobalTags: List<TransferTagSpec>,
    val reminders: List<TransferReminderSpec>,
    val displayConfig: ChecklistDisplayConfig = ChecklistDisplayConfig()
)

sealed interface ClipboardImportPayload {
    data object Empty : ClipboardImportPayload
    data class InvalidJson(val reason: String) : ClipboardImportPayload
    data class FullChecklistJson(val payload: FullChecklistTransferPayload) : ClipboardImportPayload
    data class PlainTextItems(
        val items: List<ParsedItemDraft>,
        val detectedTitle: String
    ) : ClipboardImportPayload
}

/**
 * 單清單匯入／匯出序列化與辨識引擎：
 * - 支援輸出精簡 Markdown 項目純文字（剪貼簿快速分享）
 * - 支援輸出完整結構化 JSON（`totalcheck.checklist.v1`：含項目、封存、清單標籤、引用全域標籤與提醒／自動復原排程）
 * - 剪貼簿貼上時自動辨識 TotalCheck 完整 JSON 或一般純文字／Markdown 清單
 */
object ChecklistTransferCodec {

    const val SCHEMA_FORMAT = "totalcheck.checklist.v1"
    const val SCHEMA_VERSION = 1
    private const val SCOPE_CHECKLIST = "CHECKLIST"
    private const val SCOPE_ITEM = "ITEM"

    private val UNSAFE_FILENAME_CHARS = Regex("""[\\/:*?"<>|\r\n\t]+""")
    private val FORMAT_HINT_REGEX = Regex(""""format"\s*:\s*"totalcheck\.checklist""")

    fun suggestExportFileName(checklistName: String): String {
        val cleaned = checklistName
            .trim()
            .replace(UNSAFE_FILENAME_CHARS, "_")
            .trim('_', '.', ' ')
            .take(48)
        val base = cleaned.ifBlank { "totalcheck_checklist" }
        return "$base.json"
    }

    /**
     * 僅匯出當前清單未封存項目為人類易讀之 Markdown 檢查清單文本。
     */
    fun buildItemsMarkdownText(
        checklistName: String,
        activeItems: List<CheckItemEntity>
    ): String {
        val ordered = activeItems.sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
        val sb = StringBuilder()
        val cleanTitle = checklistName.trim()
        if (cleanTitle.isNotEmpty()) {
            sb.append("# ").append(cleanTitle)
            if (ordered.isNotEmpty()) {
                sb.append('\n')
            }
        }
        ordered.forEachIndexed { index, item ->
            val mark = if (item.isChecked) "x" else " "
            sb.append("- [").append(mark).append("] ").append(item.label.trim())
            if (index < ordered.lastIndex) {
                sb.append('\n')
            }
        }
        return sb.toString()
    }

    /**
     * 完整匯出單一清單 JSON（含未封存與封存項目、清單標籤、項目引用之全域標籤、提醒與自動復原排程）。
     */
    fun buildFullChecklistJson(
        checklist: ChecklistEntity,
        allItems: List<CheckItemEntity>,
        checklistTags: List<TagDefinition>,
        globalTagPool: List<TagDefinition>,
        reminders: List<ReminderEntity>,
        displayConfig: ChecklistDisplayConfig = ChecklistDisplayConfig(),
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val activeOrdered = allItems
            .filter { !it.isArchived }
            .sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
        val archivedOrdered = allItems
            .filter { it.isArchived }
            .sortedWith(compareBy<CheckItemEntity> { it.sortOrder }.thenByDescending { it.id })
        val combinedItems = activeOrdered + archivedOrdered

        val itemIdToLocalId = HashMap<Long, Int>(combinedItems.size)
        val referencedGlobalTokens = LinkedHashSet<String>()
        val itemsArray = JSONArray()

        combinedItems.forEachIndexed { idx, item ->
            val localId = idx + 1
            itemIdToLocalId[item.id] = localId
            val parsedTags = TagCatalog.parseItemTags(item.tags)
            for (token in parsedTags) {
                if (!TagCatalog.isChecklistTagToken(token)) {
                    referencedGlobalTokens.add(token)
                }
            }

            val itemObj = JSONObject().apply {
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
            itemsArray.put(itemObj)
        }

        val checklistTagsArray = JSONArray()
        val seenChecklistTagNames = HashSet<String>()
        for (tag in checklistTags) {
            val cleanName = TagCatalog.sanitizeTagName(tag.name)
            if (cleanName.isEmpty() || !seenChecklistTagNames.add(cleanName)) continue
            checklistTagsArray.put(
                JSONObject().apply {
                    put("name", cleanName)
                    put("iconKey", tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY })
                }
            )
        }

        val globalByToken = globalTagPool.associateBy { it.storageToken }
        val referencedGlobalTagsArray = JSONArray()
        val seenGlobalTagNames = HashSet<String>()
        for (token in referencedGlobalTokens) {
            val def = globalByToken[token] ?: TagCatalog.resolveSingleTagDefinition(token, globalTagPool)
            val cleanName = TagCatalog.sanitizeTagName(def.name)
            if (cleanName.isEmpty() || !seenGlobalTagNames.add(cleanName)) continue
            referencedGlobalTagsArray.put(
                JSONObject().apply {
                    put("name", cleanName)
                    put("iconKey", def.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY })
                }
            )
        }

        val remindersArray = JSONArray()
        val checklistReminders = reminders
            .filter { it.checklistId == checklist.id }
            .sortedBy { it.id }
        for (rem in checklistReminders) {
            val mappedLocalId = if (rem.itemId == null) {
                null
            } else {
                itemIdToLocalId[rem.itemId] ?: continue
            }
            val normalizedKind = normalizeScheduleKind(rem.scheduleKind)
            val isLiveEligibleKind = isLiveEligibleScheduleKind(normalizedKind)
            val sanitizedWindowEnd = if (isLiveEligibleKind) {
                rem.windowEndMinuteOfDay?.takeIf { it in 0..1439 }
            } else {
                null
            }
            val sanitizedLiveEnabled = isLiveEligibleKind && rem.liveUpdateEnabled
            val sanitizedLiveEmoji = if (isLiveEligibleKind) {
                sanitizeLiveIconEmoji(rem.liveIconEmoji)
            } else {
                null
            }
            val remObj = JSONObject().apply {
                put("scope", if (mappedLocalId == null) SCOPE_CHECKLIST else SCOPE_ITEM)
                if (mappedLocalId != null) {
                    put("itemLocalId", mappedLocalId)
                }
                put("scheduleKind", normalizedKind)
                put("hour", rem.hour.coerceIn(0, 23))
                put("minute", rem.minute.coerceIn(0, 59))
                val cleanMask = rem.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
                put("repeatDaysBitmask", cleanMask)
                if (cleanMask == 0 && rem.targetDateEpochDay != null) {
                    put("targetDate", formatTargetDateIso(rem.targetDateEpochDay))
                }
                put("onlyIfUnchecked", rem.onlyIfUnchecked)
                put("isEnabled", rem.isEnabled)
                put("liveUpdateEnabled", sanitizedLiveEnabled)
                put("windowEndMinuteOfDay", sanitizedWindowEnd ?: JSONObject.NULL)
                put("liveIconEmoji", sanitizedLiveEmoji ?: JSONObject.NULL)
            }
            remindersArray.put(remObj)
        }

        val root = JSONObject().apply {
            put("format", SCHEMA_FORMAT)
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAt", exportedAtMillis)
            put(
                "checklist",
                JSONObject().apply {
                    put("name", checklist.name)
                    val cleanDisplayConfig = displayConfig.normalized()
                    if (!cleanDisplayConfig.isDefault) {
                        put("displayConfig", cleanDisplayConfig.toJsonObject())
                    }
                }
            )
            put("checklistTags", checklistTagsArray)
            put("referencedGlobalTags", referencedGlobalTagsArray)
            put("items", itemsArray)
            put("reminders", remindersArray)
        }
        return root.toString(2)
    }

    /**
     * 自動辨識剪貼簿文字：
     * - 符合 `totalcheck.checklist.v1` JSON 結構 -> `FullChecklistJson`（由呼叫端獨立新建清單）
     * - 具 TotalCheck 格式標頭但 JSON 語法受損 -> `InvalidJson`（避免誤當純文字匯入雜訊）
     * - 其餘皆交由高容錯 `ChecklistTextParser` 解析 -> `PlainTextItems`（由呼叫端批量附加至當前清單）
     */
    fun parseClipboardPayload(rawText: String): ClipboardImportPayload {
        val trimmed = rawText.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return ClipboardImportPayload.Empty

        if (trimmed.startsWith("{")) {
            val parsedObj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (parsedObj == null) {
                if (FORMAT_HINT_REGEX.containsMatchIn(trimmed)) {
                    return ClipboardImportPayload.InvalidJson("Malformed TotalCheck JSON syntax")
                }
            } else {
                val format = parsedObj.optString("format").trim()
                val looksLikeTotalCheckJson = format.startsWith("totalcheck.checklist") ||
                    (parsedObj.has("checklist") && parsedObj.optJSONArray("items") != null)
                if (looksLikeTotalCheckJson) {
                    return parseFullChecklistJsonObject(parsedObj)
                }
            }
        }

        val textDraft = ChecklistTextParser.parse(trimmed)
        return if (textDraft.items.isEmpty()) {
            ClipboardImportPayload.Empty
        } else {
            ClipboardImportPayload.PlainTextItems(
                items = textDraft.items,
                detectedTitle = textDraft.title
            )
        }
    }

    private fun parseFullChecklistJsonObject(root: JSONObject): ClipboardImportPayload {
        val checklistObj = root.optJSONObject("checklist")
        val checklistName = checklistObj?.optString("name")?.trim()
            ?: root.optString("name").trim()
        val displayConfig = ChecklistDisplayConfig.fromJsonObject(
            checklistObj?.optJSONObject("displayConfig")
                ?: root.optJSONObject("displayConfig")
        )

        val checklistTags = parseTagSpecArray(root.optJSONArray("checklistTags"))
        val referencedGlobalTags = parseTagSpecArray(root.optJSONArray("referencedGlobalTags"))

        val rawItems = root.optJSONArray("items")
            ?: return ClipboardImportPayload.InvalidJson("Missing items array")

        val parsedItems = parseTransferItemsArray(rawItems)

        if (checklistName.isEmpty() && parsedItems.isEmpty()) {
            return ClipboardImportPayload.InvalidJson("Empty checklist payload")
        }

        val parsedReminders = parseTransferRemindersArray(root.optJSONArray("reminders"))

        return ClipboardImportPayload.FullChecklistJson(
            FullChecklistTransferPayload(
                checklistName = checklistName,
                items = parsedItems,
                checklistTags = checklistTags,
                referencedGlobalTags = referencedGlobalTags,
                reminders = parsedReminders,
                displayConfig = displayConfig
            )
        )
    }

    internal fun parseTransferItemsArray(rawItems: JSONArray?): List<TransferItemSpec> {
        if (rawItems == null || rawItems.length() == 0) return emptyList()
        val parsedItems = ArrayList<TransferItemSpec>(rawItems.length())
        val usedLocalIds = HashSet<Int>(rawItems.length())
        var nextAutoLocalId = 1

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
                    val rawToken = rawTagsArr.optString(t)
                    val clean = TagCatalog.sanitizeTagToken(rawToken)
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
        return parsedItems
    }

    internal fun parseTransferRemindersArray(rawReminders: JSONArray?): List<TransferReminderSpec> {
        if (rawReminders == null || rawReminders.length() == 0) return emptyList()
        val parsedReminders = ArrayList<TransferReminderSpec>(rawReminders.length())
        for (i in 0 until rawReminders.length()) {
            val obj = rawReminders.optJSONObject(i) ?: continue
            val hour = obj.optInt("hour", -1)
            val minute = obj.optInt("minute", -1)
            if (hour !in 0..23 || minute !in 0..59) continue

            val scope = obj.optString("scope", SCOPE_CHECKLIST).uppercase()
            val itemLocalId = if (scope == SCOPE_ITEM || obj.has("itemLocalId")) {
                val id = obj.optInt("itemLocalId", -1)
                if (id > 0) id else null
            } else {
                null
            }
            if (scope == SCOPE_ITEM && itemLocalId == null) continue

            val scheduleKind = normalizeScheduleKind(obj.optString("scheduleKind"))
            val repeatMask = obj.optInt("repeatDaysBitmask", 0) and ReminderFormatter.DAILY_MASK
            val targetDateEpochDay = if (repeatMask == 0) {
                parseTargetDateIso(obj.optString("targetDate", ""))
            } else {
                null
            }
            val onlyIfUnchecked = obj.optBoolean("onlyIfUnchecked", true)
            val isEnabled = obj.optBoolean("isEnabled", true)
            val isLiveEligibleKind = isLiveEligibleScheduleKind(scheduleKind)
            val liveUpdateEnabled = if (isLiveEligibleKind) {
                obj.optBoolean("liveUpdateEnabled", false)
            } else {
                false
            }
            val windowEndMinuteOfDay = if (isLiveEligibleKind) {
                parseWindowEndMinuteOfDay(obj)
            } else {
                null
            }
            val liveIconEmoji = if (isLiveEligibleKind) {
                parseLiveIconEmoji(obj)
            } else {
                null
            }

            parsedReminders.add(
                TransferReminderSpec(
                    itemLocalId = itemLocalId,
                    scheduleKind = scheduleKind,
                    hour = hour,
                    minute = minute,
                    repeatDaysBitmask = repeatMask,
                    onlyIfUnchecked = onlyIfUnchecked,
                    isEnabled = isEnabled,
                    targetDateEpochDay = targetDateEpochDay,
                    liveUpdateEnabled = liveUpdateEnabled,
                    windowEndMinuteOfDay = windowEndMinuteOfDay,
                    liveIconEmoji = liveIconEmoji
                )
            )
        }
        return parsedReminders
    }

    internal fun parseTagSpecArray(arr: JSONArray?): List<TransferTagSpec> {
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

    internal fun isLiveEligibleScheduleKind(scheduleKind: String): Boolean {
        return scheduleKind == ReminderEntity.KIND_REMINDER ||
            scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
    }

    internal fun normalizeScheduleKind(raw: String?): String {
        return when {
            raw.equals(ReminderEntity.KIND_AUTO_RESTORE, ignoreCase = true) -> ReminderEntity.KIND_AUTO_RESTORE
            raw.equals(ReminderEntity.KIND_LIVE_UPDATE, ignoreCase = true) -> ReminderEntity.KIND_LIVE_UPDATE
            else -> ReminderEntity.KIND_REMINDER
        }
    }

    internal fun formatTargetDateIso(epochDay: Long): String {
        return LocalDate.ofEpochDay(epochDay).toString()
    }

    internal fun parseTargetDateIso(raw: String?): Long? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching { LocalDate.parse(trimmed).toEpochDay() }.getOrNull()
    }

    internal fun parseWindowEndMinuteOfDay(obj: JSONObject): Int? {
        if (!obj.has("windowEndMinuteOfDay") || obj.isNull("windowEndMinuteOfDay")) return null
        val raw = obj.opt("windowEndMinuteOfDay") ?: return null
        val value = when (raw) {
            is Int -> raw
            is Long -> if (raw in 0L..1439L) raw.toInt() else return null
            is Number -> {
                val asDouble = raw.toDouble()
                if (asDouble.isFinite() && asDouble == asDouble.toInt().toDouble()) {
                    asDouble.toInt()
                } else {
                    return null
                }
            }
            else -> return null
        }
        return value.takeIf { it in 0..1439 }
    }

    internal fun parseLiveIconEmoji(obj: JSONObject): String? {
        if (!obj.has("liveIconEmoji") || obj.isNull("liveIconEmoji")) return null
        val raw = obj.opt("liveIconEmoji") as? String ?: return null
        return sanitizeLiveIconEmoji(raw)
    }

    /**
     * 純 Kotlin 單一字素簇清洗工具 (0 android.* 依賴):
     * 去除前後空白與控制字元, 保留單一 Emoji 字素簇 (含 ZWJ 連字, 膚色修飾符, 區域旗幟, 鍵帽與變體選擇器).
     * 若輸入為空或不含有效字元則回傳 null.
     */
    fun sanitizeLiveIconEmoji(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) return null

        var start = 0
        while (start < trimmed.length) {
            val cp = trimmed.codePointAt(start)
            if (cp >= 0x20 && cp != 0x7F && !Character.isWhitespace(cp)) break
            start += Character.charCount(cp)
        }
        if (start >= trimmed.length) return null

        val firstCp = trimmed.codePointAt(start)
        var end = start + Character.charCount(firstCp)

        // Regional indicator flag pair (e.g. two U+1F1E6..U+1F1FF code points)
        if (isRegionalIndicator(firstCp) && end < trimmed.length) {
            val nextCp = trimmed.codePointAt(end)
            if (isRegionalIndicator(nextCp)) {
                end += Character.charCount(nextCp)
            }
        }

        while (end < trimmed.length) {
            val cp = trimmed.codePointAt(end)
            when {
                isEmojiExtensionCodePoint(cp) -> {
                    end += Character.charCount(cp)
                }
                cp == CODEPOINT_ZWJ -> {
                    val afterZwj = end + Character.charCount(cp)
                    if (afterZwj >= trimmed.length) break
                    val joinedCp = trimmed.codePointAt(afterZwj)
                    if (joinedCp < 0x20 || joinedCp == 0x7F || Character.isWhitespace(joinedCp)) break
                    end = afterZwj + Character.charCount(joinedCp)
                }
                else -> break
            }
            if (end - start >= MAX_LIVE_ICON_EMOJI_UTF16_LEN) break
        }

        val cluster = trimmed.substring(start, end)
            .take(MAX_LIVE_ICON_EMOJI_UTF16_LEN)
            .trim()
        return cluster.takeIf { it.isNotEmpty() }
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isEmojiExtensionCodePoint(cp: Int): Boolean {
        return cp == 0xFE0F ||
            cp == 0xFE0E ||
            cp == 0x20E3 ||
            cp in 0x1F3FB..0x1F3FF ||
            cp in 0xE0020..0xE007F
    }

    private const val CODEPOINT_ZWJ = 0x200D
    private const val MAX_LIVE_ICON_EMOJI_UTF16_LEN = 24
}
