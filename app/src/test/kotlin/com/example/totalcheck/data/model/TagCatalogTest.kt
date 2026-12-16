package com.example.totalcheck.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [TagCatalog], [TagDefinition], and [TagScope] covering dual-layer
 * (global solid vs `#list:` checklist-scoped hollow) tag encoding, sanitization, dedup,
 * fallback resolution, and malformed JSON recovery.
 */
class TagCatalogTest {

    @Test
    fun tagCatalog_encodesAndIsolatesGlobalAndChecklistScopedTokens() {
        val globalToken = TagCatalog.encodeTagToken("重要", TagScope.GLOBAL)
        val checklistToken = TagCatalog.encodeTagToken("電池", TagScope.CHECKLIST)

        assertFalse(TagCatalog.isChecklistTagToken(globalToken))
        assertTrue(TagCatalog.isChecklistTagToken(checklistToken))
        assertEquals(TagScope.GLOBAL, TagCatalog.scopeFromToken(globalToken))
        assertEquals(TagScope.CHECKLIST, TagCatalog.scopeFromToken(checklistToken))
        assertEquals("電池", TagCatalog.displayNameFromToken(checklistToken))

        val serialized = TagCatalog.serializeItemTags(listOf(globalToken, checklistToken))
        assertEquals(listOf(globalToken, checklistToken), TagCatalog.parseItemTags(serialized))
    }

    @Test
    fun sanitizeTagName_stripsCommasNewlinesWhitespaceAndNestedPrefixes() {
        assertEquals("隨身 必帶", TagCatalog.sanitizeTagName("  隨身,必帶  "))
        assertEquals("露營 裝備", TagCatalog.sanitizeTagName("露營\n裝備"))
        assertEquals("電池", TagCatalog.sanitizeTagName("#list:電池"))
        assertEquals("電池", TagCatalog.sanitizeTagName("#list:#list:  電池  "))
        assertEquals("", TagCatalog.sanitizeTagName("#list:   "))
        assertEquals("", TagCatalog.sanitizeTagName(" , \n "))
    }

    @Test
    fun parseAndSerializeItemTags_deduplicatesSanitizesAndCapsAtMaxTwo() {
        val raw = " 重要 , #list:電池 , 重要 , #list:#list:電池 , 第三個標籤 "
        val parsed = TagCatalog.parseItemTags(raw)
        assertEquals(listOf("重要", "#list:電池"), parsed)

        val serialized = TagCatalog.serializeItemTags(
            listOf("  重要  ", "重要", "#list:電池", "#list:  電池", "多餘標籤")
        )
        assertEquals("重要,#list:電池", serialized)

        assertTrue(TagCatalog.parseItemTags("").isEmpty())
        assertTrue(TagCatalog.parseItemTags("   , , ").isEmpty())
        assertEquals("", TagCatalog.serializeItemTags(listOf("", "   ", "#list:")))
    }

    @Test
    fun resolveTagDefinitions_matchesPoolOrFallsBackByScopeAndDefaultName() {
        val pool = listOf(
            TagDefinition(name = "重要", iconKey = "bolt", scope = TagScope.GLOBAL),
            TagDefinition(name = "電池", iconKey = "battery", scope = TagScope.CHECKLIST),
        )

        val matchedGlobal = TagCatalog.resolveSingleTagDefinition("重要", pool)
        assertEquals(TagDefinition("重要", "bolt", TagScope.GLOBAL), matchedGlobal)

        val matchedChecklist = TagCatalog.resolveSingleTagDefinition("#list:電池", pool)
        assertEquals(TagDefinition("電池", "battery", TagScope.CHECKLIST), matchedChecklist)

        // Default global tag falls back to "star" when pool is empty
        val fallbackDefault = TagCatalog.resolveSingleTagDefinition("重要", emptyList())
        assertEquals(TagDefinition("重要", TagCatalog.DEFAULT_ICON_KEY, TagScope.GLOBAL), fallbackDefault)

        // Checklist tag with same name as DEFAULT_TAG_NAME uses "offer" (not global "star")
        val fallbackChecklistDefaultName = TagCatalog.resolveSingleTagDefinition("#list:重要", emptyList())
        assertEquals(TagDefinition("重要", "offer", TagScope.CHECKLIST), fallbackChecklistDefaultName)

        // Unknown global tag falls back to "offer"
        val fallbackUnknown = TagCatalog.resolveSingleTagDefinition("自訂", pool)
        assertEquals(TagDefinition("自訂", "offer", TagScope.GLOBAL), fallbackUnknown)

        // resolveItemTagDefinitions preserves order and resolves each token
        val resolvedList = TagCatalog.resolveItemTagDefinitions("重要,#list:未知", pool)
        assertEquals(
            listOf(
                TagDefinition("重要", "bolt", TagScope.GLOBAL),
                TagDefinition("未知", "offer", TagScope.CHECKLIST),
            ),
            resolvedList
        )
        assertTrue(TagCatalog.resolveItemTagDefinitions("   ", pool).isEmpty())
    }

    @Test
    fun tagPoolCodec_roundTripsDeduplicatesAndRecoversFromMalformedOrBlankJson() {
        val inputPool = listOf(
            TagDefinition("重要", "star", TagScope.GLOBAL),
            TagDefinition("  重要  ", "bolt", TagScope.GLOBAL), // duplicate after sanitize
            TagDefinition("", "home", TagScope.GLOBAL),         // blank skipped
            TagDefinition("出差", "", TagScope.GLOBAL),          // blank iconKey defaults to "star"
        )
        val encoded = TagCatalog.serializeTagPool(inputPool)
        val decoded = TagCatalog.deserializeTagPool(encoded, scope = TagScope.GLOBAL)
        assertEquals(
            listOf(
                TagDefinition("重要", "star", TagScope.GLOBAL),
                TagDefinition("出差", TagCatalog.DEFAULT_ICON_KEY, TagScope.GLOBAL),
            ),
            decoded
        )

        // Missing / blank / malformed JSON returns default seed when requested, or empty for checklist scope
        assertEquals(TagCatalog.DEFAULT_SEED_TAGS, TagCatalog.deserializeTagPool(null, TagScope.GLOBAL))
        assertEquals(TagCatalog.DEFAULT_SEED_TAGS, TagCatalog.deserializeTagPool("   ", TagScope.GLOBAL))
        assertEquals(TagCatalog.DEFAULT_SEED_TAGS, TagCatalog.deserializeTagPool("{not-an-array", TagScope.GLOBAL))
        assertTrue(TagCatalog.deserializeTagPool(null, TagScope.CHECKLIST).isEmpty())
        assertTrue(TagCatalog.deserializeTagPool("{bad}", TagScope.CHECKLIST).isEmpty())
        assertTrue(
            TagCatalog.deserializeTagPool(
                rawJson = null,
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = false
            ).isEmpty()
        )
        // Valid empty array stays empty (user deliberately cleared all tags)
        assertTrue(TagCatalog.deserializeTagPool("[]", TagScope.GLOBAL).isEmpty())
    }

    @Test
    fun checklistTagsMapCodec_isolatesListsFiltersInvalidKeysAndRecoversFromMalformedJson() {
        val map = linkedMapOf(
            1L to listOf(
                TagDefinition("電池", "battery", TagScope.CHECKLIST),
                TagDefinition("#list:電池", "bolt", TagScope.CHECKLIST), // duplicate
                TagDefinition("充電器", "", TagScope.CHECKLIST),
            ),
            2L to listOf(TagDefinition("雨具", "umbrella", TagScope.CHECKLIST)),
            0L to listOf(TagDefinition("無效ID", "star", TagScope.CHECKLIST)),
            -5L to listOf(TagDefinition("負數ID", "star", TagScope.CHECKLIST)),
            3L to emptyList(),
        )

        val encoded = TagCatalog.serializeChecklistTagsMap(map)
        val decoded = TagCatalog.deserializeChecklistTagsMap(encoded)

        assertEquals(setOf(1L, 2L), decoded.keys)
        assertEquals(
            listOf(
                TagDefinition("電池", "battery", TagScope.CHECKLIST),
                TagDefinition("充電器", TagCatalog.DEFAULT_ICON_KEY, TagScope.CHECKLIST),
            ),
            decoded[1L]
        )
        assertEquals(listOf(TagDefinition("雨具", "umbrella", TagScope.CHECKLIST)), decoded[2L])

        // Corrupted JSON and non-numeric / non-positive keys are ignored safely
        val mixedRaw = """
            {
              "abc": [{"name": "Skip", "iconKey": "star"}],
              "-2": [{"name": "Neg", "iconKey": "star"}],
              "0": [{"name": "Zero", "iconKey": "star"}],
              "7": ["not-an-object", {"name": "   "}, {"name": "帳篷", "iconKey": "tent"}],
              "8": []
            }
        """.trimIndent()
        val parsedMixed = TagCatalog.deserializeChecklistTagsMap(mixedRaw)
        assertEquals(mapOf(7L to listOf(TagDefinition("帳篷", "tent", TagScope.CHECKLIST))), parsedMixed)

        assertTrue(TagCatalog.deserializeChecklistTagsMap(null).isEmpty())
        assertTrue(TagCatalog.deserializeChecklistTagsMap("   ").isEmpty())
        assertTrue(TagCatalog.deserializeChecklistTagsMap("not-json").isEmpty())
    }

    @Test
    fun tagDefinitionStorageToken_encodesGlobalAndChecklistScopesConsistently() {
        val globalDef = TagDefinition(name = "隨身", iconKey = "star", scope = TagScope.GLOBAL)
        val checklistDef = TagDefinition(name = "隨身", iconKey = "star", scope = TagScope.CHECKLIST)

        assertEquals("隨身", globalDef.storageToken)
        assertEquals("#list:隨身", checklistDef.storageToken)
        assertFalse(globalDef.storageToken == checklistDef.storageToken)
    }

    @Test
    fun sanitizeTagToken_andEncodeTagToken_returnEmptyForBlankOrPrefixOnlyInput() {
        assertEquals("", TagCatalog.encodeTagToken("", TagScope.GLOBAL))
        assertEquals("", TagCatalog.encodeTagToken("   ", TagScope.CHECKLIST))
        assertEquals("", TagCatalog.encodeTagToken("#list:", TagScope.CHECKLIST))
        assertEquals("", TagCatalog.sanitizeTagToken(""))
        assertEquals("", TagCatalog.sanitizeTagToken("   "))
        assertEquals("", TagCatalog.sanitizeTagToken("#list:  "))
        assertEquals("#list:鑰匙", TagCatalog.sanitizeTagToken("  #list:#list:鑰匙  "))
        assertEquals("鑰匙", TagCatalog.sanitizeTagToken("  鑰匙  "))
    }
}
