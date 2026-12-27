package com.example.totalcheck.ui.main.reminder

import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.data.local.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun resolveInitialReminderLiveConfig_disabledLegacyReminderDoesNotInheritStaleLiveFields() {
        val disabledLegacy = ReminderEntity(
            id = 7L,
            checklistId = 10L,
            itemId = 42L,
            hour = 8,
            minute = 30,
            isEnabled = false,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 900,
            liveIconEmoji = "💊",
        )

        val resolved = resolveInitialReminderLiveConfig(
            existingReminder = disabledLegacy,
            initialStartHour = 8,
            initialStartMinute = 30,
            isItemScoped = true,
        )

        assertFalse(resolved.liveUpdateEnabled)
        assertEquals(570, resolved.windowEndMinuteOfDay)
        assertFalse(resolved.hasCustomizedWindowEnd)
        assertNull(resolved.liveIconEmoji)
    }

    @Test
    fun resolveInitialReminderLiveConfig_enabledReminderPreservesLiveConfigAndRespectsItemScope() {
        val enabledLive = ReminderEntity(
            id = 8L,
            checklistId = 10L,
            itemId = 42L,
            hour = 9,
            minute = 15,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 645,
            liveIconEmoji = "💊",
        )

        val itemResolved = resolveInitialReminderLiveConfig(
            existingReminder = enabledLive,
            initialStartHour = 9,
            initialStartMinute = 15,
            isItemScoped = true,
        )
        assertTrue(itemResolved.liveUpdateEnabled)
        assertEquals(645, itemResolved.windowEndMinuteOfDay)
        assertTrue(itemResolved.hasCustomizedWindowEnd)
        assertEquals("💊", itemResolved.liveIconEmoji)

        val checklistResolved = resolveInitialReminderLiveConfig(
            existingReminder = enabledLive.copy(itemId = null),
            initialStartHour = 9,
            initialStartMinute = 15,
            isItemScoped = false,
        )
        assertTrue(checklistResolved.liveUpdateEnabled)
        assertEquals(645, checklistResolved.windowEndMinuteOfDay)
        assertTrue(checklistResolved.hasCustomizedWindowEnd)
        assertNull(checklistResolved.liveIconEmoji)
    }
}
