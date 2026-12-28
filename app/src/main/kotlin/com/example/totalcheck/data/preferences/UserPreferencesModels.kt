package com.example.totalcheck.data.preferences

import com.example.totalcheck.data.model.TagDefinition

data class ThemeConfig(
    val isDarkMode: Boolean,
    val useDynamicColor: Boolean,
    val customPrimaryArgb: Int? = null,
    val customTertiaryArgb: Int? = null,
) {
    val hasCustomColors: Boolean
        get() = customPrimaryArgb != null || customTertiaryArgb != null
}

data class WidgetPreferences(
    val selectedChecklistId: Long? = null,
    val showUncheckedOnly: Boolean = false
)

data class HapticSettings(
    val masterEnabled: Boolean = true,
    val uiClicksEnabled: Boolean = true,
    val listAndDragEnabled: Boolean = true,
    val holdAndWheelEnabled: Boolean = true
) {
    val effectiveUiClicks: Boolean get() = masterEnabled && uiClicksEnabled
    val effectiveListAndDrag: Boolean get() = masterEnabled && listAndDragEnabled
    val effectiveHoldAndWheel: Boolean get() = masterEnabled && holdAndWheelEnabled
}

data class SoundSettings(
    val masterEnabled: Boolean = true,
    val uiClicksEnabled: Boolean = true,
    val listAndDragEnabled: Boolean = true,
    val holdAndWheelEnabled: Boolean = true
) {
    val effectiveUiClicks: Boolean get() = masterEnabled && uiClicksEnabled
    val effectiveListAndDrag: Boolean get() = masterEnabled && listAndDragEnabled
    val effectiveHoldAndWheel: Boolean get() = masterEnabled && holdAndWheelEnabled
}

enum class VoiceInputMode(val storageCode: String) {
    INLINE("inline"),
    SYSTEM_DIALOG("system_dialog");

    companion object {
        fun fromStorageCode(raw: String?): VoiceInputMode {
            val normalized = raw?.trim()?.lowercase()
            return entries.firstOrNull { it.storageCode == normalized } ?: INLINE
        }
    }
}

data class VoiceInputSettings(
    val mode: VoiceInputMode = VoiceInputMode.INLINE,
    val preferredServiceComponent: String? = null
)

data class QuickAddNotificationSettings(
    val enabled: Boolean = false,
    val checklistId: Long = -1L,
)

enum class LiveUpdateChannelMode(val storageCode: String) {
    AUTO("AUTO"),
    ANDROID_NATIVE("ANDROID_NATIVE"),
    LEGACY("LEGACY");

    companion object {
        fun fromStorageCode(raw: String?): LiveUpdateChannelMode {
            val normalized = raw?.trim()?.uppercase()
            return entries.firstOrNull { it.storageCode == normalized } ?: AUTO
        }
    }
}

enum class LiveSessionSource(val storageCode: String) {
    SCHEDULED("SCHEDULED"),
    MANUAL("MANUAL");

    companion object {
        fun fromStorageCodeOrNull(raw: String?): LiveSessionSource? {
            val normalized = raw?.trim()?.uppercase()
            return entries.firstOrNull { it.storageCode == normalized }
        }

        fun fromStorageCode(raw: String?): LiveSessionSource {
            return fromStorageCodeOrNull(raw) ?: SCHEDULED
        }
    }
}

enum class LiveProgressBarStyle(val storageCode: String) {
    CONTINUOUS("CONTINUOUS"),
    STEP_LOCATOR("STEP_LOCATOR");

    companion object {
        const val EMPTY_MAP_JSON = "{}"

        fun fromStorageCode(raw: String?): LiveProgressBarStyle {
            val normalized = raw?.trim()?.uppercase()
            return entries.firstOrNull { it.storageCode == normalized } ?: CONTINUOUS
        }

        fun serializeMap(styles: Map<Long, LiveProgressBarStyle>): String {
            val cleanEntries = styles.entries
                .asSequence()
                .filter { (checklistId, _) -> checklistId > 0L }
                .sortedBy { it.key }
                .toList()
            if (cleanEntries.isEmpty()) return EMPTY_MAP_JSON
            val sb = StringBuilder(cleanEntries.size * 28)
            sb.append('{')
            cleanEntries.forEachIndexed { index, (checklistId, style) ->
                if (index > 0) sb.append(',')
                sb.append('"')
                sb.append(checklistId)
                sb.append("\":\"")
                sb.append(style.storageCode)
                sb.append('"')
            }
            sb.append('}')
            return sb.toString()
        }

        fun deserializeMap(rawJson: String?): Map<Long, LiveProgressBarStyle> {
            val trimmed = rawJson?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed == EMPTY_MAP_JSON) return emptyMap()
            val parsedObject = runCatching {
                ActiveLiveSessionRecord.parseRootObject(trimmed)
            }.getOrNull() ?: return emptyMap()

            val result = LinkedHashMap<Long, LiveProgressBarStyle>(parsedObject.size)
            for ((rawKey, rawValue) in parsedObject) {
                val checklistId = rawKey.trim().toLongOrNull()?.takeIf { it > 0L } ?: continue
                val code = (rawValue as? String)?.trim()?.uppercase() ?: continue
                val style = entries.firstOrNull { it.storageCode == code } ?: continue
                if (style != CONTINUOUS) {
                    result[checklistId] = style
                }
            }
            return result
        }
    }
}

/**
 * 本機限定：各清單即時動態自訂圖示 Emoji 映射編解碼器（純 Kotlin，0 org.json、0 android.* 依賴）。
 * 預留單一字串欄位擴充彈性，後續可相容自訂圖示鍵值。
 */
object ChecklistLiveIconEmojiCodec {
    const val EMPTY_MAP_JSON = "{}"
    private const val MAX_RAW_LENGTH = 32

    fun normalizeStoredValue(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_RAW_LENGTH) return null
        if (trimmed.any { it.code < 0x20 }) return null
        return trimmed
    }

    fun serializeMap(emojis: Map<Long, String>): String {
        val cleanEntries = emojis.entries
            .asSequence()
            .mapNotNull { (checklistId, raw) ->
                val validId = checklistId.takeIf { it > 0L } ?: return@mapNotNull null
                val cleanEmoji = normalizeStoredValue(raw) ?: return@mapNotNull null
                validId to cleanEmoji
            }
            .sortedBy { it.first }
            .toList()
        if (cleanEntries.isEmpty()) return EMPTY_MAP_JSON
        val sb = StringBuilder(cleanEntries.size * 20)
        sb.append('{')
        cleanEntries.forEachIndexed { index, (checklistId, emoji) ->
            if (index > 0) sb.append(',')
            sb.append('"')
            sb.append(checklistId)
            sb.append("\":")
            ActiveLiveSessionRecord.appendJsonString(sb, emoji)
        }
        sb.append('}')
        return sb.toString()
    }

    fun deserializeMap(rawJson: String?): Map<Long, String> {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == EMPTY_MAP_JSON) return emptyMap()
        val parsedObject = runCatching {
            ActiveLiveSessionRecord.parseRootObject(trimmed)
        }.getOrNull() ?: return emptyMap()

        val result = LinkedHashMap<Long, String>(parsedObject.size)
        for ((rawKey, rawValue) in parsedObject) {
            val checklistId = rawKey.trim().toLongOrNull()?.takeIf { it > 0L } ?: continue
            val cleanEmoji = normalizeStoredValue(rawValue as? String) ?: continue
            result[checklistId] = cleanEmoji
        }
        return result
    }
}

/**
 * 本機活躍 Live Session 狀態紀錄（純 Kotlin 編解碼，0 org.json、0 android.* 依賴）。
 */
data class ActiveLiveSessionRecord(
    val checklistId: Long,
    val startAtMillis: Long,
    val endAtMillis: Long,
    val source: LiveSessionSource = LiveSessionSource.SCHEDULED,
    val dismissed: Boolean = false,
    val itemId: Long? = null,
    val iconEmoji: String? = null,
    val pendingCloseAtMillis: Long? = null,
    val previewItemId: Long? = null,
    val isAlwaysOn: Boolean = false,
    val dismissedUncheckedCount: Int? = null,
) {
    val isItemSession: Boolean
        get() = itemId != null && itemId > 0L

    val sessionKey: String
        get() = sessionKeyFor(checklistId = checklistId, itemId = itemId)

    companion object {
        const val EMPTY_JSON = "[]"
        private const val MAX_PARSE_DEPTH = 16

        fun sessionKeyFor(checklistId: Long, itemId: Long? = null): String =
            if (itemId != null && itemId > 0L) "item:$itemId" else "checklist:$checklistId"

        internal fun parseRootObject(rawJson: String): Map<String, Any?>? {
            return PureJsonReader(rawJson).parseRootObject()
        }

        fun serializeList(records: List<ActiveLiveSessionRecord>): String {
            if (records.isEmpty()) return EMPTY_JSON
            val deduped = LinkedHashMap<String, ActiveLiveSessionRecord>(records.size)
            for (record in records) {
                if (record.checklistId <= 0L || record.startAtMillis < 0L) {
                    continue
                }
                if (!record.isAlwaysOn && record.endAtMillis <= record.startAtMillis) {
                    continue
                }
                val validItemId = record.itemId
                if (validItemId != null && validItemId <= 0L) {
                    continue
                }
                val normalized = record.copy(
                    endAtMillis = if (record.isAlwaysOn) 0L else record.endAtMillis,
                    iconEmoji = record.iconEmoji?.trim()?.takeIf { it.isNotEmpty() },
                    pendingCloseAtMillis = if (validItemId != null) {
                        record.pendingCloseAtMillis?.takeIf { it > 0L }
                    } else {
                        null
                    },
                    previewItemId = if (validItemId == null) {
                        record.previewItemId?.takeIf { it > 0L }
                    } else {
                        null
                    },
                    dismissedUncheckedCount = if (record.isAlwaysOn && record.dismissed && validItemId == null) {
                        record.dismissedUncheckedCount?.takeIf { it >= 0 }
                    } else {
                        null
                    },
                )
                deduped[normalized.sessionKey] = normalized
            }
            if (deduped.isEmpty()) return EMPTY_JSON
            val sb = StringBuilder(deduped.size * 128)
            sb.append('[')
            var first = true
            for (record in deduped.values) {
                if (!first) sb.append(',')
                first = false
                sb.append("{\"checklistId\":")
                sb.append(record.checklistId)
                sb.append(",\"startAtMillis\":")
                sb.append(record.startAtMillis)
                sb.append(",\"endAtMillis\":")
                sb.append(record.endAtMillis)
                sb.append(",\"source\":\"")
                sb.append(record.source.storageCode)
                sb.append("\",\"dismissed\":")
                sb.append(record.dismissed)
                if (record.itemId != null) {
                    sb.append(",\"itemId\":")
                    sb.append(record.itemId)
                }
                if (record.iconEmoji != null) {
                    sb.append(",\"iconEmoji\":")
                    appendJsonString(sb, record.iconEmoji)
                }
                if (record.pendingCloseAtMillis != null) {
                    sb.append(",\"pendingCloseAtMillis\":")
                    sb.append(record.pendingCloseAtMillis)
                }
                if (record.previewItemId != null) {
                    sb.append(",\"previewItemId\":")
                    sb.append(record.previewItemId)
                }
                if (record.isAlwaysOn) {
                    sb.append(",\"isAlwaysOn\":true")
                }
                if (record.dismissedUncheckedCount != null) {
                    sb.append(",\"dismissedUncheckedCount\":")
                    sb.append(record.dismissedUncheckedCount)
                }
                sb.append('}')
            }
            sb.append(']')
            return sb.toString()
        }

        fun deserializeList(rawJson: String?): List<ActiveLiveSessionRecord> {
            val trimmed = rawJson?.trim().orEmpty()
            if (trimmed.isEmpty()) return emptyList()
            val parsedArray = runCatching {
                PureJsonReader(trimmed).parseRootArray()
            }.getOrNull() ?: return emptyList()

            val deduped = LinkedHashMap<String, ActiveLiveSessionRecord>(parsedArray.size)
            for (entry in parsedArray) {
                val map = entry as? Map<*, *> ?: continue
                val checklistId = (map["checklistId"] as? Long)?.takeIf { it > 0L } ?: continue
                val startAtMillis = (map["startAtMillis"] as? Long)?.takeIf { it >= 0L } ?: continue
                val isAlwaysOn = when (val rawAlwaysOn = map["isAlwaysOn"]) {
                    is Boolean -> rawAlwaysOn
                    null -> false
                    else -> continue
                }
                val endAtMillis = if (isAlwaysOn) {
                    when (val rawEnd = map["endAtMillis"]) {
                        null -> 0L
                        is Long -> if (rawEnd >= 0L) 0L else continue
                        else -> continue
                    }
                } else {
                    (map["endAtMillis"] as? Long)?.takeIf { it > startAtMillis } ?: continue
                }
                val source = LiveSessionSource.fromStorageCodeOrNull(map["source"] as? String) ?: continue
                val dismissed = when (val rawDismissed = map["dismissed"]) {
                    is Boolean -> rawDismissed
                    null -> false
                    else -> continue
                }
                val itemId = when (val rawItemId = map["itemId"]) {
                    null -> null
                    is Long -> rawItemId.takeIf { it > 0L } ?: continue
                    else -> continue
                }
                val iconEmoji = when (val rawEmoji = map["iconEmoji"]) {
                    null -> null
                    is String -> rawEmoji.trim().takeIf { it.isNotEmpty() }
                    else -> continue
                }
                val pendingCloseAtMillis = when (val rawPendingClose = map["pendingCloseAtMillis"]) {
                    null -> null
                    is Long -> if (itemId != null) rawPendingClose.takeIf { it > 0L } else null
                    else -> continue
                }
                val previewItemId = when (val rawPreviewItemId = map["previewItemId"]) {
                    null -> null
                    is Long -> if (itemId == null) rawPreviewItemId.takeIf { it > 0L } else null
                    else -> continue
                }
                val dismissedUncheckedCount = when (val rawCount = map["dismissedUncheckedCount"]) {
                    null -> null
                    is Long -> if (isAlwaysOn && dismissed && itemId == null && rawCount in 0L..Int.MAX_VALUE.toLong()) {
                        rawCount.toInt()
                    } else {
                        null
                    }
                    else -> continue
                }
                val record = ActiveLiveSessionRecord(
                    checklistId = checklistId,
                    startAtMillis = startAtMillis,
                    endAtMillis = endAtMillis,
                    source = source,
                    dismissed = dismissed,
                    itemId = itemId,
                    iconEmoji = iconEmoji,
                    pendingCloseAtMillis = pendingCloseAtMillis,
                    previewItemId = previewItemId,
                    isAlwaysOn = isAlwaysOn,
                    dismissedUncheckedCount = dismissedUncheckedCount,
                )
                deduped[record.sessionKey] = record
            }
            return deduped.values.toList()
        }

        internal fun appendJsonString(sb: StringBuilder, value: String) {
            sb.append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\b' -> sb.append("\\b")
                    '\u000C' -> sb.append("\\f")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> {
                        if (ch.code < 0x20) {
                            sb.append("\\u")
                            val hex = ch.code.toString(16).padStart(4, '0')
                            sb.append(hex)
                        } else {
                            sb.append(ch)
                        }
                    }
                }
            }
            sb.append('"')
        }

        private class PureJsonReader(private val input: String) {
            private var pos = 0

            fun parseRootArray(): List<Any?>? {
                skipWhitespace()
                if (pos >= input.length || input[pos] != '[') return null
                val array = parseArray(depth = 0) ?: return null
                skipWhitespace()
                return if (pos == input.length) array else null
            }

            fun parseRootObject(): Map<String, Any?>? {
                skipWhitespace()
                if (pos >= input.length || input[pos] != '{') return null
                val obj = parseObject(depth = 0)
                skipWhitespace()
                return if (pos == input.length) obj else null
            }

            private fun parseValue(depth: Int): Any? {
                if (depth > MAX_PARSE_DEPTH) throw IllegalArgumentException("Max JSON depth exceeded")
                skipWhitespace()
                if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
                return when (input[pos]) {
                    '{' -> parseObject(depth + 1)
                    '[' -> parseArray(depth + 1)
                    '"' -> parseString()
                    't', 'f' -> parseBoolean()
                    'n' -> parseNull()
                    '-', in '0'..'9' -> parseNumber()
                    else -> throw IllegalArgumentException("Unexpected token at $pos")
                }
            }

            private fun parseArray(depth: Int): List<Any?>? {
                if (depth > MAX_PARSE_DEPTH) throw IllegalArgumentException("Max JSON depth exceeded")
                expect('[')
                skipWhitespace()
                val result = ArrayList<Any?>()
                if (pos < input.length && input[pos] == ']') {
                    pos++
                    return result
                }
                while (true) {
                    result.add(parseValue(depth))
                    skipWhitespace()
                    if (pos >= input.length) throw IllegalArgumentException("Unterminated array")
                    when (input[pos]) {
                        ',' -> {
                            pos++
                            skipWhitespace()
                        }
                        ']' -> {
                            pos++
                            return result
                        }
                        else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                    }
                }
            }

            private fun parseObject(depth: Int): Map<String, Any?> {
                if (depth > MAX_PARSE_DEPTH) throw IllegalArgumentException("Max JSON depth exceeded")
                expect('{')
                skipWhitespace()
                val result = LinkedHashMap<String, Any?>()
                if (pos < input.length && input[pos] == '}') {
                    pos++
                    return result
                }
                while (true) {
                    skipWhitespace()
                    if (pos >= input.length || input[pos] != '"') {
                        throw IllegalArgumentException("Expected object key at $pos")
                    }
                    val key = parseString()
                    skipWhitespace()
                    expect(':')
                    val value = parseValue(depth)
                    result[key] = value
                    skipWhitespace()
                    if (pos >= input.length) throw IllegalArgumentException("Unterminated object")
                    when (input[pos]) {
                        ',' -> {
                            pos++
                            skipWhitespace()
                        }
                        '}' -> {
                            pos++
                            return result
                        }
                        else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                    }
                }
            }

            private fun parseString(): String {
                expect('"')
                val sb = StringBuilder()
                while (pos < input.length) {
                    val ch = input[pos++]
                    when (ch) {
                        '"' -> return sb.toString()
                        '\\' -> {
                            if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                            when (val esc = input[pos++]) {
                                '"', '\\', '/' -> sb.append(esc)
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> {
                                    if (pos + 4 > input.length) {
                                        throw IllegalArgumentException("Incomplete unicode escape")
                                    }
                                    val hex = input.substring(pos, pos + 4)
                                    val codePoint = hex.toIntOrNull(16)
                                        ?: throw IllegalArgumentException("Invalid unicode escape")
                                    sb.append(codePoint.toChar())
                                    pos += 4
                                }
                                else -> throw IllegalArgumentException("Invalid escape char: $esc")
                            }
                        }
                        else -> {
                            if (ch.code < 0x20) throw IllegalArgumentException("Unescaped control char")
                            sb.append(ch)
                        }
                    }
                }
                throw IllegalArgumentException("Unterminated string")
            }

            private fun parseBoolean(): Boolean {
                return when {
                    input.startsWith("true", pos) -> {
                        pos += 4
                        true
                    }
                    input.startsWith("false", pos) -> {
                        pos += 5
                        false
                    }
                    else -> throw IllegalArgumentException("Invalid boolean at $pos")
                }
            }

            private fun parseNull(): Any? {
                if (input.startsWith("null", pos)) {
                    pos += 4
                    return null
                }
                throw IllegalArgumentException("Invalid null at $pos")
            }

            private fun parseNumber(): Number {
                val start = pos
                if (pos < input.length && input[pos] == '-') pos++
                if (pos >= input.length || input[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid number at $start")
                }
                if (input[pos] == '0') {
                    pos++
                } else {
                    while (pos < input.length && input[pos] in '0'..'9') pos++
                }
                var isFloat = false
                if (pos < input.length && input[pos] == '.') {
                    isFloat = true
                    pos++
                    if (pos >= input.length || input[pos] !in '0'..'9') {
                        throw IllegalArgumentException("Invalid fraction at $pos")
                    }
                    while (pos < input.length && input[pos] in '0'..'9') pos++
                }
                if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                    isFloat = true
                    pos++
                    if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                    if (pos >= input.length || input[pos] !in '0'..'9') {
                        throw IllegalArgumentException("Invalid exponent at $pos")
                    }
                    while (pos < input.length && input[pos] in '0'..'9') pos++
                }
                val token = input.substring(start, pos)
                return if (isFloat) {
                    token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid double: $token")
                } else {
                    token.toLongOrNull() ?: token.toDoubleOrNull()
                        ?: throw IllegalArgumentException("Invalid number: $token")
                }
            }

            private fun expect(expected: Char) {
                if (pos >= input.length || input[pos] != expected) {
                    throw IllegalArgumentException("Expected '$expected' at $pos")
                }
                pos++
            }

            private fun skipWhitespace() {
                while (pos < input.length) {
                    when (input[pos]) {
                        ' ', '\t', '\r', '\n' -> pos++
                        else -> return
                    }
                }
            }
        }
    }
}

data class AppPreferencesSnapshot(
    val themeConfig: ThemeConfig,
    val appLanguage: AppLanguage,
    val hapticSettings: HapticSettings = HapticSettings(),
    val soundSettings: SoundSettings = SoundSettings(),
    val globalTags: List<TagDefinition>,
    val checklistTagPools: Map<Long, List<TagDefinition>>,
    val checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>
)
