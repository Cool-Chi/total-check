package com.example.totalcheck.ui.main.reminder

import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering UI-42 single-item Live Update Emoji picker input normalization
 * and preset catalog invariants.
 */
class ReminderLiveEmojiInputTest {

    @Test
    fun normalizeLiveEmojiInput_returnsNullForBlankWhitespaceAndControlChars() {
        assertNull(normalizeLiveEmojiInput(previousEmoji = null, rawInput = ""))
        assertNull(normalizeLiveEmojiInput(previousEmoji = null, rawInput = "   \t\n  "))
        assertNull(normalizeLiveEmojiInput(previousEmoji = "💊", rawInput = ""))
        assertNull(normalizeLiveEmojiInput(previousEmoji = "💊", rawInput = "   "))
        assertNull(normalizeLiveEmojiInput(previousEmoji = null, rawInput = "\u0000\u0007\u001F"))
    }

    @Test
    fun normalizeLiveEmojiInput_preservesSingleComplexGraphemeClustersIntact() {
        assertEquals("💊", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "💊"))
        assertEquals("☂️", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "☂️"))
        assertEquals("👍🏽", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "👍🏽"))
        assertEquals("🇹🇼", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "🇹🇼"))
        assertEquals("👨‍👩‍👧", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "👨‍👩‍👧"))
        assertEquals("🔋", normalizeLiveEmojiInput(previousEmoji = null, rawInput = " \n\t 🔋 \r "))
    }

    @Test
    fun normalizeLiveEmojiInput_replacesPreviousEmojiOnAppendOrPrepend() {
        // Appending a new emoji to an already-populated input replaces with the newly typed emoji
        assertEquals("🔑", normalizeLiveEmojiInput(previousEmoji = "💊", rawInput = "💊🔑"))
        // Prepending a new emoji also replaces with the newly typed emoji
        assertEquals("🔑", normalizeLiveEmojiInput(previousEmoji = "💊", rawInput = "🔑💊"))
        // Variation-selector emoji replacement
        assertEquals("🕶️", normalizeLiveEmojiInput(previousEmoji = "☂️", rawInput = "☂️🕶️"))
        // Appending only whitespace keeps the existing emoji
        assertEquals("💊", normalizeLiveEmojiInput(previousEmoji = "💊", rawInput = "💊   "))
    }

    @Test
    fun normalizeLiveEmojiInput_takesFirstGraphemeClusterWhenPastingMultipleIntoEmptyField() {
        assertEquals("💊", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "💊🔑💳"))
        assertEquals("🇹🇼", normalizeLiveEmojiInput(previousEmoji = null, rawInput = "🇹🇼🇯🇵"))
    }

    @Test
    fun presetCatalog_hasSixteenUniqueValidSingleEmojiEntries() {
        assertEquals(16, LIVE_ICON_EMOJI_PRESETS.size)
        assertEquals(16, LIVE_ICON_EMOJI_PRESETS.distinct().size)
        assertTrue("💊" in LIVE_ICON_EMOJI_PRESETS)
        assertTrue("🔑" in LIVE_ICON_EMOJI_PRESETS)
        assertTrue("☂️" in LIVE_ICON_EMOJI_PRESETS)
        assertTrue("⏰" in LIVE_ICON_EMOJI_PRESETS)
        LIVE_ICON_EMOJI_PRESETS.forEach { preset ->
            assertEquals(preset, EmojiIconRenderer.sanitizeSingleEmoji(preset))
        }
    }
}
