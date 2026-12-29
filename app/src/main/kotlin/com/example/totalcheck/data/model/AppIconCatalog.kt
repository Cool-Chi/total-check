package com.example.totalcheck.data.model

import java.util.Locale

enum class AppIconGroup {
    MARK,
    CARRY,
    LIFE,
    WORK,
}

data class AppIconEntry(
    val key: String,
    val group: AppIconGroup,
)

/**
 * 全 App 統一純白 2D 圖示清冊 (純 Kotlin, 零 android.* 與 Compose 依賴):
 * 定義 4 大語意分組 x 5 格共 20 組圖示鍵, 分場景常用優先清單與舊標籤鍵相容映射,
 * 供標籤池 (實心全域 / 空心清單) 與即時動態 (實心) 雙端共用.
 */
object AppIconCatalog {

    const val DEFAULT_FALLBACK_KEY: String = "offer"
    const val DEFAULT_STAR_KEY: String = "star"

    val ALL_ENTRIES: List<AppIconEntry> = listOf(
        // MARK (標記)
        AppIconEntry(key = "star", group = AppIconGroup.MARK),
        AppIconEntry(key = "favorite", group = AppIconGroup.MARK),
        AppIconEntry(key = "bookmark", group = AppIconGroup.MARK),
        AppIconEntry(key = "flag", group = AppIconGroup.MARK),
        AppIconEntry(key = "offer", group = AppIconGroup.MARK),
        // CARRY (隨身)
        AppIconEntry(key = "luggage", group = AppIconGroup.CARRY),
        AppIconEntry(key = "key", group = AppIconGroup.CARRY),
        AppIconEntry(key = "wallet", group = AppIconGroup.CARRY),
        AppIconEntry(key = "umbrella", group = AppIconGroup.CARRY),
        AppIconEntry(key = "commute", group = AppIconGroup.CARRY),
        // LIFE (生活)
        AppIconEntry(key = "home", group = AppIconGroup.LIFE),
        AppIconEntry(key = "cart", group = AppIconGroup.LIFE),
        AppIconEntry(key = "restaurant", group = AppIconGroup.LIFE),
        AppIconEntry(key = "medical", group = AppIconGroup.LIFE),
        AppIconEntry(key = "fitness", group = AppIconGroup.LIFE),
        // WORK (事務)
        AppIconEntry(key = "work", group = AppIconGroup.WORK),
        AppIconEntry(key = "folder", group = AppIconGroup.WORK),
        AppIconEntry(key = "lightbulb", group = AppIconGroup.WORK),
        AppIconEntry(key = "school", group = AppIconGroup.WORK),
        AppIconEntry(key = "alarm", group = AppIconGroup.WORK),
    )

    val ENTRIES_BY_GROUP: Map<AppIconGroup, List<AppIconEntry>> =
        AppIconGroup.entries.associateWith { group ->
            ALL_ENTRIES.filter { it.group == group }
        }

    // 標籤常用 5 項
    val TAG_FREQUENT_KEYS: List<String> = listOf(
        "star",
        "favorite",
        "bookmark",
        "flag",
        "offer",
    )

    // 清單即時通知常用 4 項
    val CHECKLIST_LIVE_FREQUENT_KEYS: List<String> = listOf(
        "luggage",
        "key",
        "wallet",
        "umbrella",
    )

    // 單項目即時動態常用 4 項
    val ITEM_LIVE_FREQUENT_KEYS: List<String> = listOf(
        "medical",
        "key",
        "cart",
        "alarm",
    )

    // 舊版已移除之標籤圖示鍵相容映射
    private val LEGACY_KEY_FALLBACK: Map<String, String> = mapOf(
        "bolt" to "star",
        "flight" to "luggage",
        "build" to "folder",
    )

    private val ENTRY_BY_KEY: Map<String, AppIconEntry> = ALL_ENTRIES.associateBy { it.key }

    /**
     * 依標準鍵精準查找主庫項目 (不套用舊鍵映射), 若不存在則回傳 null.
     */
    fun findByKey(key: String?): AppIconEntry? {
        if (key.isNullOrBlank()) return null
        return ENTRY_BY_KEY[key]
    }

    /**
     * 將輸入鍵值正規化 (去除前後空白, 轉小寫並套用舊鍵相容映射);
     * 若結果存在於主庫 20 鍵中則回傳標準鍵名, 否則回傳 null.
     */
    fun normalizeKey(rawKey: String?): String? {
        if (rawKey.isNullOrBlank()) return null
        val cleaned = rawKey.trim().lowercase(Locale.ROOT)
        val mapped = LEGACY_KEY_FALLBACK[cleaned] ?: cleaned
        return if (mapped in ENTRY_BY_KEY) mapped else null
    }

    /**
     * 先經舊鍵相容正規化再查找主庫項目, 未知鍵回傳 null.
     */
    fun resolveEntry(rawKey: String?): AppIconEntry? {
        val canonicalKey = normalizeKey(rawKey) ?: return null
        return ENTRY_BY_KEY[canonicalKey]
    }

    fun entriesInGroup(group: AppIconGroup): List<AppIconEntry> {
        return ENTRIES_BY_GROUP[group].orEmpty()
    }
}
