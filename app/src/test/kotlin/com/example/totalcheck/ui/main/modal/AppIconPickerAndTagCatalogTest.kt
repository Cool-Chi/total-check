package com.example.totalcheck.ui.main.modal

import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.model.TagScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for unified TagIconCatalog (AppIconCatalog + AppIconDrawableRegistry)
 * and shared AppIconPickerRow 6-slot state resolution.
 */
class AppIconPickerAndTagCatalogTest {

    private val expectedTwentyKeys = listOf(
        "star",
        "favorite",
        "bookmark",
        "flag",
        "offer",
        "luggage",
        "key",
        "wallet",
        "umbrella",
        "commute",
        "home",
        "cart",
        "restaurant",
        "medical",
        "fitness",
        "work",
        "folder",
        "lightbulb",
        "school",
        "alarm",
    )

    @Test
    fun tagIconCatalog_supportsAllTwentyKeysWithDistinctSolidAndOutlinedResources() {
        assertEquals(20, TagIconCatalog.PRESET_ICON_KEYS.size)
        assertEquals(expectedTwentyKeys, TagIconCatalog.PRESET_ICON_KEYS)

        expectedTwentyKeys.forEach { key ->
            assertTrue("Expected known key: $key", TagIconCatalog.isKnownIconKey(key))
            val solidRes = TagIconCatalog.resolveTagIconRes(key, TagScope.GLOBAL)
            val outlinedRes = TagIconCatalog.resolveTagIconRes(key, TagScope.CHECKLIST)
            assertTrue("Solid res must be non-zero for $key", solidRes != 0)
            assertTrue("Outlined res must be non-zero for $key", outlinedRes != 0)
            assertNotEquals("Solid and outlined res must differ for $key", solidRes, outlinedRes)
            assertTrue("Label res must be non-zero for $key", TagIconCatalog.resolveIconLabelRes(key) != 0)
        }
    }

    @Test
    fun tagIconCatalog_preservesLegacyKeysAndFallbacksForUnknownKeys() {
        assertEquals("star", TagIconCatalog.normalizeIconKey("bolt"))
        assertEquals("luggage", TagIconCatalog.normalizeIconKey("flight"))
        assertEquals("folder", TagIconCatalog.normalizeIconKey("build"))
        assertEquals("star", TagIconCatalog.normalizeIconKey("  BOLT  "))

        assertEquals(
            TagIconCatalog.resolveTagIconRes("star", TagScope.GLOBAL),
            TagIconCatalog.resolveTagIconRes("bolt", TagScope.GLOBAL),
        )
        assertEquals(
            TagIconCatalog.resolveTagIconRes("luggage", TagScope.CHECKLIST),
            TagIconCatalog.resolveTagIconRes("flight", TagScope.CHECKLIST),
        )
        assertEquals(
            TagIconCatalog.resolveTagIconRes("folder", TagScope.GLOBAL),
            TagIconCatalog.resolveTagIconRes("build", TagScope.GLOBAL),
        )

        assertEquals("offer", TagIconCatalog.normalizeIconKey("nonexistent"))
        assertEquals("offer", TagIconCatalog.normalizeIconKey("   "))
        assertEquals("offer", TagIconCatalog.normalizeIconKey(null))
        assertFalse(TagIconCatalog.isKnownIconKey("nonexistent"))
        assertEquals(
            TagIconCatalog.resolveTagIconRes("offer", TagScope.CHECKLIST),
            TagIconCatalog.resolveTagIconRes("nonexistent", TagScope.CHECKLIST),
        )
    }

    @Test
    fun resolveAppIconPickerSlotState_pureIconsModeMapsFrequentLegacyAndLibrarySlots() {
        val tagFrequent = listOf("star", "favorite", "bookmark", "flag", "offer")

        val slot0 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.PURE_ICONS,
            frequentKeys = tagFrequent,
            selectedTagIconKey = "star",
        )
        assertEquals(0, slot0.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, slot0.slot6Preview)

        val legacySlot0 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.PURE_ICONS,
            frequentKeys = tagFrequent,
            selectedTagIconKey = "bolt",
        )
        assertEquals(0, legacySlot0.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, legacySlot0.slot6Preview)

        val slot4 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.PURE_ICONS,
            frequentKeys = tagFrequent,
            selectedTagIconKey = "offer",
        )
        assertEquals(4, slot4.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, slot4.slot6Preview)

        val librarySlot5 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.PURE_ICONS,
            frequentKeys = tagFrequent,
            selectedTagIconKey = "luggage",
        )
        assertEquals(5, librarySlot5.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.LibraryIcon("luggage"), librarySlot5.slot6Preview)

        val legacyLibrarySlot5 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.PURE_ICONS,
            frequentKeys = tagFrequent,
            selectedTagIconKey = "flight",
        )
        assertEquals(5, legacyLibrarySlot5.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.LibraryIcon("luggage"), legacyLibrarySlot5.slot6Preview)

        val unknownFallbackSlot4 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.PURE_ICONS,
            frequentKeys = tagFrequent,
            selectedTagIconKey = "unknown_icon",
        )
        assertEquals(4, unknownFallbackSlot4.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, unknownFallbackSlot4.slot6Preview)
    }

    @Test
    fun resolveAppIconPickerSlotState_defaultBellModeMapsBellFrequentLibraryAndCustomText() {
        val checklistFrequent = listOf("luggage", "key", "wallet", "umbrella")

        val bellDefault = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.DefaultBell,
        )
        assertEquals(0, bellDefault.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, bellDefault.slot6Preview)

        val nullDefault = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = null,
        )
        assertEquals(0, nullDefault.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, nullDefault.slot6Preview)

        val slot1 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.LibraryIcon("luggage"),
        )
        assertEquals(1, slot1.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, slot1.slot6Preview)

        val slot4 = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.LibraryIcon("umbrella"),
        )
        assertEquals(4, slot4.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.MoreDots, slot4.slot6Preview)

        val nonFrequentLibrary = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.LibraryIcon("medical"),
        )
        assertEquals(5, nonFrequentLibrary.selectedSlotIndex)
        assertEquals(AppIconSlot6Preview.LibraryIcon("medical"), nonFrequentLibrary.slot6Preview)

        val customChinese = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.CustomText("帶藥"),
        )
        assertEquals(5, customChinese.selectedSlotIndex)
        assertEquals(
            AppIconSlot6Preview.CustomText(text = "帶藥", isEmojiLike = false),
            customChinese.slot6Preview,
        )

        val customAscii = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.CustomText("OK"),
        )
        assertEquals(5, customAscii.selectedSlotIndex)
        assertEquals(
            AppIconSlot6Preview.CustomText(text = "OK", isEmojiLike = false),
            customAscii.slot6Preview,
        )

        val customEmoji = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.CustomText("💊"),
        )
        assertEquals(5, customEmoji.selectedSlotIndex)
        assertEquals(
            AppIconSlot6Preview.CustomText(text = "💊", isEmojiLike = true),
            customEmoji.slot6Preview,
        )

        val customTwoEmoji = resolveAppIconPickerSlotState(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = checklistFrequent,
            selectedSpec = LiveIconSpec.CustomText("🔑🎒"),
        )
        assertEquals(5, customTwoEmoji.selectedSlotIndex)
        assertEquals(
            AppIconSlot6Preview.CustomText(text = "🔑🎒", isEmojiLike = true),
            customTwoEmoji.slot6Preview,
        )
    }

    @Test
    fun isLikelyEmojiText_distinguishesPlainTextFromEmojiSymbols() {
        assertFalse(isLikelyEmojiText("藥"))
        assertFalse(isLikelyEmojiText("帶傘"))
        assertFalse(isLikelyEmojiText("OK"))
        assertFalse(isLikelyEmojiText("A1"))
        assertTrue(isLikelyEmojiText("💊"))
        assertTrue(isLikelyEmojiText("☂️"))
        assertTrue(isLikelyEmojiText("🇹🇼"))
        assertTrue(isLikelyEmojiText("👨‍👩‍👧‍👦"))
    }
}
