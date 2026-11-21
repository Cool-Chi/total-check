package com.example.totalcheck.data.preferences

import androidx.compose.runtime.Immutable
import org.json.JSONObject

/**
 * 單一清單的自訂顯示與狀態語意設定。
 * 所有欄位留空（`""`）即代表沿用 App 預設字串資源（例如「待備」、「已備」、「尚缺」、「已備齊」與預設輸入提示）。
 */
@Immutable
data class ChecklistDisplayConfig(
    val uncheckedLabel: String = "",
    val checkedLabel: String = "",
    val remainingPrefix: String = "",
    val allDoneLabel: String = "",
    val quickInputPlaceholder: String = ""
) {
    val isDefault: Boolean
        get() = uncheckedLabel.isBlank() &&
            checkedLabel.isBlank() &&
            remainingPrefix.isBlank() &&
            allDoneLabel.isBlank() &&
            quickInputPlaceholder.isBlank()

    fun normalized(): ChecklistDisplayConfig = ChecklistDisplayConfig(
        uncheckedLabel = sanitizeField(uncheckedLabel, MAX_SHORT_STATUS_LEN),
        checkedLabel = sanitizeField(checkedLabel, MAX_SHORT_STATUS_LEN),
        remainingPrefix = sanitizeField(remainingPrefix, MAX_SHORT_STATUS_LEN),
        allDoneLabel = sanitizeField(allDoneLabel, MAX_ALL_DONE_LEN),
        quickInputPlaceholder = sanitizeField(quickInputPlaceholder, MAX_PLACEHOLDER_LEN)
    )

    fun resolveUncheckedLabel(defaultValue: String): String =
        uncheckedLabel.trim().ifEmpty { defaultValue }

    fun resolveCheckedLabel(defaultValue: String): String =
        checkedLabel.trim().ifEmpty { defaultValue }

    fun resolveRemainingPrefix(defaultValue: String): String =
        remainingPrefix.trim().ifEmpty { defaultValue }

    fun resolveAllDoneLabel(defaultValue: String): String =
        allDoneLabel.trim().ifEmpty { defaultValue }

    fun resolveQuickInputPlaceholder(defaultValue: String): String =
        quickInputPlaceholder.trim().ifEmpty { defaultValue }

    fun toJsonObject(): JSONObject {
        val clean = normalized()
        return JSONObject().apply {
            if (clean.uncheckedLabel.isNotEmpty()) put(KEY_UNCHECKED, clean.uncheckedLabel)
            if (clean.checkedLabel.isNotEmpty()) put(KEY_CHECKED, clean.checkedLabel)
            if (clean.remainingPrefix.isNotEmpty()) put(KEY_REMAINING_PREFIX, clean.remainingPrefix)
            if (clean.allDoneLabel.isNotEmpty()) put(KEY_ALL_DONE, clean.allDoneLabel)
            if (clean.quickInputPlaceholder.isNotEmpty()) put(KEY_QUICK_INPUT_PLACEHOLDER, clean.quickInputPlaceholder)
        }
    }

    companion object {
        const val MAX_SHORT_STATUS_LEN = 4
        const val MAX_ALL_DONE_LEN = 6
        const val MAX_PLACEHOLDER_LEN = 24

        private const val KEY_UNCHECKED = "uncheckedLabel"
        private const val KEY_CHECKED = "checkedLabel"
        private const val KEY_REMAINING_PREFIX = "remainingPrefix"
        private const val KEY_ALL_DONE = "allDoneLabel"
        private const val KEY_QUICK_INPUT_PLACEHOLDER = "quickInputPlaceholder"

        private val LINE_BREAK_OR_SPACE_REGEX = Regex("""[\r\n\t]+""")
        private val MULTI_SPACE_REGEX = Regex(""" {2,}""")

        fun sanitizeField(raw: String, maxLength: Int): String {
            if (raw.isEmpty()) return ""
            return raw
                .replace(LINE_BREAK_OR_SPACE_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
                .take(maxLength)
        }

        fun sanitizeSingleLineInput(raw: String, maxLength: Int): String {
            if (raw.isEmpty()) return ""
            return raw
                .replace(LINE_BREAK_OR_SPACE_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .take(maxLength)
        }

        fun fromJsonObject(obj: JSONObject?): ChecklistDisplayConfig {
            if (obj == null) return ChecklistDisplayConfig()
            return ChecklistDisplayConfig(
                uncheckedLabel = sanitizeField(obj.optString(KEY_UNCHECKED, ""), MAX_SHORT_STATUS_LEN),
                checkedLabel = sanitizeField(obj.optString(KEY_CHECKED, ""), MAX_SHORT_STATUS_LEN),
                remainingPrefix = sanitizeField(obj.optString(KEY_REMAINING_PREFIX, ""), MAX_SHORT_STATUS_LEN),
                allDoneLabel = sanitizeField(obj.optString(KEY_ALL_DONE, ""), MAX_ALL_DONE_LEN),
                quickInputPlaceholder = sanitizeField(obj.optString(KEY_QUICK_INPUT_PLACEHOLDER, ""), MAX_PLACEHOLDER_LEN)
            )
        }

        fun serializeMap(map: Map<Long, ChecklistDisplayConfig>): String {
            val root = JSONObject()
            for ((checklistId, rawConfig) in map) {
                if (checklistId <= 0L) continue
                val clean = rawConfig.normalized()
                if (clean.isDefault) continue
                root.put(checklistId.toString(), clean.toJsonObject())
            }
            return root.toString()
        }

        fun deserializeMap(rawJson: String?): Map<Long, ChecklistDisplayConfig> {
            if (rawJson.isNullOrBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(rawJson)
                val result = LinkedHashMap<Long, ChecklistDisplayConfig>(root.length())
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val checklistId = key.toLongOrNull() ?: continue
                    if (checklistId <= 0L) continue
                    val config = fromJsonObject(root.optJSONObject(key))
                    if (!config.isDefault) {
                        result[checklistId] = config
                    }
                }
                result
            }.getOrDefault(emptyMap())
        }
    }
}
