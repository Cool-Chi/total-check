package com.example.totalcheck.data.model

import java.text.BreakIterator
import java.util.Locale

/**
 * 即時動態圖示免遷移儲存協定 (純 Kotlin, 零 android.* 與 Compose 依賴):
 * 重用既有 Room v7 `ReminderEntity.liveIconEmoji: String?` 欄位, 透過前綴區分三種模式:
 * - `null` 或空白 -> [DefaultBell]
 * - `"icon:<key>"` -> 驗證 `<key>` 存在於 [AppIconCatalog] 後解析為 [LibraryIcon], 無效鍵回退 [DefaultBell]
 * - `"text:<content>"` -> 擷取 1..2 個完整字素簇解析為 [CustomText], 清洗後為空回退 [DefaultBell]
 * - 舊版不具前綴之裸 Emoji 字串 (如 `"💊"`, `"🎒"`) -> 一律自動回退 [DefaultBell]
 */
sealed interface LiveIconSpec {

    data object DefaultBell : LiveIconSpec

    data class LibraryIcon(val key: String) : LiveIconSpec

    data class CustomText(val text: String) : LiveIconSpec

    fun encode(): String? = when (this) {
        DefaultBell -> null
        is LibraryIcon -> {
            if (AppIconCatalog.findByKey(key) != null) {
                "$ICON_PREFIX$key"
            } else {
                null
            }
        }
        is CustomText -> {
            sanitizeCustomText(text)?.let { "$TEXT_PREFIX$it" }
        }
    }

    companion object {
        const val ICON_PREFIX: String = "icon:"
        const val TEXT_PREFIX: String = "text:"
        const val MAX_CUSTOM_TEXT_GRAPHEMES: Int = 2

        private const val CODEPOINT_ZWJ: Int = 0x200D
        private const val CODEPOINT_VS_TEXT: Int = 0xFE0E
        private const val CODEPOINT_VS_EMOJI: Int = 0xFE0F
        private const val CODEPOINT_KEYCAP: Int = 0x20E3

        fun decode(raw: String?): LiveIconSpec {
            if (raw.isNullOrBlank()) return DefaultBell
            val trimmed = raw.trim()
            return when {
                trimmed.startsWith(ICON_PREFIX) -> {
                    val candidateKey = trimmed.removePrefix(ICON_PREFIX).trim()
                    if (AppIconCatalog.findByKey(candidateKey) != null) {
                        LibraryIcon(candidateKey)
                    } else {
                        DefaultBell
                    }
                }
                trimmed.startsWith(TEXT_PREFIX) -> {
                    val content = trimmed.removePrefix(TEXT_PREFIX)
                    val sanitized = sanitizeCustomText(content)
                    if (sanitized != null) {
                        CustomText(sanitized)
                    } else {
                        DefaultBell
                    }
                }
                else -> DefaultBell
            }
        }

        /**
         * 清洗並擷取最多 2 個完整字素簇 (去除前後空白與控制字元, 支援中英數符號與複合 Emoji):
         * 若清洗後無有效字元則回傳 null.
         */
        fun sanitizeCustomText(raw: String): String? {
            if (raw.isEmpty()) return null
            val stripped = stripControlCharacters(raw).trim()
            if (stripped.isEmpty()) return null

            val clusters = splitGraphemeClusters(stripped)
            if (clusters.isEmpty()) return null

            val limited = clusters.take(MAX_CUSTOM_TEXT_GRAPHEMES)
                .joinToString(separator = "")
                .trim()
            return limited.takeIf { it.isNotEmpty() }
        }

        /**
         * 以 [BreakIterator.getCharacterInstance] 切分字素簇, 並補齊 UAX #29 擴充 Emoji
         * 連字合併 (ZWJ, 區域旗幟配對, 變體選擇器, 膚色修飾符, 鍵帽與標籤字元),
         * 確保桌面 JVM 17 與實機 Android ICU 切分行為一致.
         */
        fun splitGraphemeClusters(input: String): List<String> {
            if (input.isEmpty()) return emptyList()
            val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
            iterator.setText(input)

            val rawSegments = ArrayList<String>()
            var start = iterator.first()
            var end = iterator.next()
            while (end != BreakIterator.DONE) {
                if (end > start) {
                    rawSegments.add(input.substring(start, end))
                }
                start = end
                end = iterator.next()
            }
            if (rawSegments.isEmpty()) return emptyList()

            val merged = ArrayList<String>(rawSegments.size)
            for (segment in rawSegments) {
                if (merged.isEmpty()) {
                    merged.add(segment)
                    continue
                }
                val previous = merged[merged.lastIndex]
                val firstCp = segment.codePointAt(0)
                val shouldMerge = when {
                    firstCp == CODEPOINT_ZWJ -> true
                    endsWithCodePoint(previous, CODEPOINT_ZWJ) &&
                        !Character.isWhitespace(firstCp) &&
                        !Character.isISOControl(firstCp) -> true
                    isEmojiExtensionCodePoint(firstCp) -> true
                    isSingleRegionalIndicator(previous) && isRegionalIndicator(firstCp) -> true
                    else -> false
                }
                if (shouldMerge) {
                    merged[merged.lastIndex] = previous + segment
                } else {
                    merged.add(segment)
                }
            }
            return merged
        }

        private fun stripControlCharacters(input: String): String {
            val sb = StringBuilder(input.length)
            var index = 0
            while (index < input.length) {
                val cp = input.codePointAt(index)
                if (!Character.isISOControl(cp)) {
                    sb.appendCodePoint(cp)
                }
                index += Character.charCount(cp)
            }
            return sb.toString()
        }

        private fun endsWithCodePoint(text: String, targetCp: Int): Boolean {
            if (text.isEmpty()) return false
            return text.codePointBefore(text.length) == targetCp
        }

        private fun isSingleRegionalIndicator(text: String): Boolean {
            if (text.isEmpty()) return false
            val firstCp = text.codePointAt(0)
            return isRegionalIndicator(firstCp) && Character.charCount(firstCp) == text.length
        }

        private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

        private fun isEmojiExtensionCodePoint(cp: Int): Boolean {
            return cp == CODEPOINT_VS_EMOJI ||
                cp == CODEPOINT_VS_TEXT ||
                cp == CODEPOINT_KEYCAP ||
                cp in 0x1F3FB..0x1F3FF ||
                cp in 0xE0020..0xE007F
        }
    }
}
