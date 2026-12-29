package com.example.totalcheck.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 純 JVM 單元測試: 驗證 [AppIconCatalog] 4 組 x 5 格 = 20 鍵完整無重複,
 * 舊標籤鍵相容映射與三大場景常用優先清單皆存在於主庫 (全採規格字面值斷言).
 */
class AppIconCatalogTest {

    @Test
    fun catalog_hasFourGroupsWithFiveUniqueIconsEachTotalingTwenty() {
        assertEquals(20, AppIconCatalog.ALL_ENTRIES.size)
        val keys = AppIconCatalog.ALL_ENTRIES.map { it.key }
        assertEquals(20, keys.toSet().size)

        assertEquals(
            listOf(AppIconGroup.MARK, AppIconGroup.CARRY, AppIconGroup.LIFE, AppIconGroup.WORK),
            AppIconGroup.entries,
        )
        assertEquals(
            listOf("star", "favorite", "bookmark", "flag", "offer"),
            AppIconCatalog.entriesInGroup(AppIconGroup.MARK).map { it.key },
        )
        assertEquals(
            listOf("luggage", "key", "wallet", "umbrella", "commute"),
            AppIconCatalog.entriesInGroup(AppIconGroup.CARRY).map { it.key },
        )
        assertEquals(
            listOf("home", "cart", "restaurant", "medical", "fitness"),
            AppIconCatalog.entriesInGroup(AppIconGroup.LIFE).map { it.key },
        )
        assertEquals(
            listOf("work", "folder", "lightbulb", "school", "alarm"),
            AppIconCatalog.entriesInGroup(AppIconGroup.WORK).map { it.key },
        )
    }

    @Test
    fun legacyKeyFallbackAndLookup_normalizesLegacyKeysAndRejectsUnknownKeys() {
        assertEquals("star", AppIconCatalog.normalizeKey("bolt"))
        assertEquals("luggage", AppIconCatalog.normalizeKey("flight"))
        assertEquals("folder", AppIconCatalog.normalizeKey("build"))
        assertEquals("star", AppIconCatalog.normalizeKey("  BOLT  "))
        assertEquals("medical", AppIconCatalog.normalizeKey(" Medical "))

        assertNull(AppIconCatalog.normalizeKey(null))
        assertNull(AppIconCatalog.normalizeKey(""))
        assertNull(AppIconCatalog.normalizeKey("   "))
        assertNull(AppIconCatalog.normalizeKey("unknown_icon"))

        // findByKey matches only canonical keys (not legacy aliases)
        val starEntry = AppIconCatalog.findByKey("star")
        assertNotNull(starEntry)
        assertEquals(AppIconGroup.MARK, starEntry!!.group)
        assertNull(AppIconCatalog.findByKey("bolt"))
        assertNull(AppIconCatalog.findByKey("flight"))
        assertNull(AppIconCatalog.findByKey("build"))
        assertNull(AppIconCatalog.findByKey("unknown"))

        // resolveEntry supports legacy aliases
        assertEquals(AppIconEntry("star", AppIconGroup.MARK), AppIconCatalog.resolveEntry("bolt"))
        assertEquals(AppIconEntry("luggage", AppIconGroup.CARRY), AppIconCatalog.resolveEntry("flight"))
        assertEquals(AppIconEntry("folder", AppIconGroup.WORK), AppIconCatalog.resolveEntry("build"))
        assertNull(AppIconCatalog.resolveEntry("invalid"))
    }

    @Test
    fun scenarioFrequentLists_matchSpecAndExistInMasterCatalog() {
        val masterKeys = AppIconCatalog.ALL_ENTRIES.map { it.key }.toSet()

        assertEquals(
            listOf("star", "favorite", "bookmark", "flag", "offer"),
            AppIconCatalog.TAG_FREQUENT_KEYS,
        )
        assertEquals(
            listOf("luggage", "key", "wallet", "umbrella"),
            AppIconCatalog.CHECKLIST_LIVE_FREQUENT_KEYS,
        )
        assertEquals(
            listOf("medical", "key", "cart", "alarm"),
            AppIconCatalog.ITEM_LIVE_FREQUENT_KEYS,
        )

        assertTrue(AppIconCatalog.TAG_FREQUENT_KEYS.all { it in masterKeys })
        assertTrue(AppIconCatalog.CHECKLIST_LIVE_FREQUENT_KEYS.all { it in masterKeys })
        assertTrue(AppIconCatalog.ITEM_LIVE_FREQUENT_KEYS.all { it in masterKeys })
    }
}
