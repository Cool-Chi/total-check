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

    @Test
    fun itemScheduleTab_mapsThreeTabsAndScheduleKindsDeterministically() {
        assertEquals(0, ItemScheduleTab.REMINDER.tabIndex)
        assertEquals(1, ItemScheduleTab.LIVE_UPDATE.tabIndex)
        assertEquals(2, ItemScheduleTab.AUTO_RESTORE.tabIndex)

        assertEquals("REMINDER", ItemScheduleTab.REMINDER.scheduleKind)
        assertEquals("LIVE_UPDATE", ItemScheduleTab.LIVE_UPDATE.scheduleKind)
        assertEquals("AUTO_RESTORE", ItemScheduleTab.AUTO_RESTORE.scheduleKind)

        assertEquals(ItemScheduleTab.REMINDER, ItemScheduleTab.fromTabIndex(0))
        assertEquals(ItemScheduleTab.LIVE_UPDATE, ItemScheduleTab.fromTabIndex(1))
        assertEquals(ItemScheduleTab.AUTO_RESTORE, ItemScheduleTab.fromTabIndex(2))
        assertEquals(ItemScheduleTab.REMINDER, ItemScheduleTab.fromTabIndex(99))

        assertEquals(ItemScheduleTab.REMINDER, ItemScheduleTab.fromScheduleKind("REMINDER"))
        assertEquals(ItemScheduleTab.LIVE_UPDATE, ItemScheduleTab.fromScheduleKind("LIVE_UPDATE"))
        assertEquals(ItemScheduleTab.AUTO_RESTORE, ItemScheduleTab.fromScheduleKind("AUTO_RESTORE"))
    }

    @Test
    fun resolveInitialItemLiveScheduleConfig_handlesAlwaysOnWindowedLegacyAndDefault() {
        val alwaysOnLive = ReminderEntity(
            id = 21L,
            checklistId = 10L,
            itemId = 42L,
            hour = 0,
            minute = 0,
            repeatDaysBitmask = 0,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "💊",
        )
        val resolvedAlwaysOn = resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = alwaysOnLive,
            existingReminder = null,
            fallbackStartHour = 9,
            fallbackStartMinute = 30,
            todayEpochDay = 20_500L,
        )
        assertTrue(resolvedAlwaysOn.hasExistingLiveUpdate)
        assertFalse(resolvedAlwaysOn.isFromLegacyReminder)
        assertTrue(resolvedAlwaysOn.isAlwaysOn)
        assertEquals(9, resolvedAlwaysOn.startHour)
        assertEquals(30, resolvedAlwaysOn.startMinute)
        assertEquals(630, resolvedAlwaysOn.windowEndMinuteOfDay)
        assertFalse(resolvedAlwaysOn.hasCustomizedWindowEnd)
        assertEquals("💊", resolvedAlwaysOn.liveIconEmoji)

        val windowedLive = ReminderEntity(
            id = 22L,
            checklistId = 10L,
            itemId = 42L,
            hour = 18,
            minute = 15,
            repeatDaysBitmask = 62,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 1230,
            liveIconEmoji = "🔑",
        )
        val pairedReminder = ReminderEntity(
            id = 20L,
            checklistId = 10L,
            itemId = 42L,
            hour = 9,
            minute = 45,
            repeatDaysBitmask = 127,
            isEnabled = true,
            scheduleKind = "REMINDER",
        )
        val resolvedWindowed = resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = windowedLive,
            existingReminder = pairedReminder,
            fallbackStartHour = 8,
            fallbackStartMinute = 0,
            todayEpochDay = 20_500L,
        )
        assertTrue(resolvedWindowed.hasExistingLiveUpdate)
        assertFalse(resolvedWindowed.isFromLegacyReminder)
        assertFalse(resolvedWindowed.isAlwaysOn)
        assertEquals(9, resolvedWindowed.startHour)
        assertEquals(45, resolvedWindowed.startMinute)
        assertEquals(127, resolvedWindowed.repeatDaysBitmask)
        assertEquals(1230, resolvedWindowed.windowEndMinuteOfDay)
        assertTrue(resolvedWindowed.hasCustomizedWindowEnd)
        assertEquals("🔑", resolvedWindowed.liveIconEmoji)

        val resolvedWindowedNoReminder = resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = windowedLive,
            existingReminder = null,
            fallbackStartHour = 8,
            fallbackStartMinute = 0,
            todayEpochDay = 20_500L,
        )
        assertTrue(resolvedWindowedNoReminder.hasExistingLiveUpdate)
        assertEquals(8, resolvedWindowedNoReminder.startHour)
        assertEquals(0, resolvedWindowedNoReminder.startMinute)
        assertEquals(0, resolvedWindowedNoReminder.repeatDaysBitmask)
        assertEquals(1230, resolvedWindowedNoReminder.windowEndMinuteOfDay)
        assertTrue(resolvedWindowedNoReminder.hasCustomizedWindowEnd)

        val legacyLiveReminder = ReminderEntity(
            id = 23L,
            checklistId = 10L,
            itemId = 42L,
            hour = 7,
            minute = 45,
            repeatDaysBitmask = 127,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
            liveIconEmoji = "☂️",
        )
        val resolvedLegacy = resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = null,
            existingReminder = legacyLiveReminder,
            fallbackStartHour = 8,
            fallbackStartMinute = 0,
            todayEpochDay = 20_500L,
        )
        assertTrue(resolvedLegacy.hasExistingLiveUpdate)
        assertTrue(resolvedLegacy.isFromLegacyReminder)
        assertFalse(resolvedLegacy.isAlwaysOn)
        assertEquals(7, resolvedLegacy.startHour)
        assertEquals(45, resolvedLegacy.startMinute)
        assertEquals(127, resolvedLegacy.repeatDaysBitmask)
        assertEquals(540, resolvedLegacy.windowEndMinuteOfDay)
        assertEquals("☂️", resolvedLegacy.liveIconEmoji)

        val resolvedDefault = resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = alwaysOnLive.copy(isEnabled = false),
            existingReminder = legacyLiveReminder.copy(isEnabled = false, liveUpdateEnabled = false),
            fallbackStartHour = 23,
            fallbackStartMinute = 30,
            todayEpochDay = 20_500L,
        )
        assertFalse(resolvedDefault.hasExistingLiveUpdate)
        assertFalse(resolvedDefault.isFromLegacyReminder)
        assertFalse(resolvedDefault.isAlwaysOn)
        assertEquals(23, resolvedDefault.startHour)
        assertEquals(30, resolvedDefault.startMinute)
        assertEquals(30, resolvedDefault.windowEndMinuteOfDay)
        assertNull(resolvedDefault.liveIconEmoji)
    }

    @Test
    fun resolveInitialItemLiveScheduleConfig_inheritsReminderTargetDateWhenOneShot() {
        val oneShotReminder = ReminderEntity(
            id = 24L,
            checklistId = 10L,
            itemId = 42L,
            hour = 14,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = 20_510L,
            isEnabled = true,
            scheduleKind = "REMINDER",
        )
        val resolved = resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = null,
            existingReminder = oneShotReminder,
            fallbackStartHour = 8,
            fallbackStartMinute = 0,
            todayEpochDay = 20_500L,
        )
        assertEquals(14, resolved.startHour)
        assertEquals(0, resolved.startMinute)
        assertEquals(0, resolved.repeatDaysBitmask)
        assertEquals(20_510L, resolved.targetDateEpochDay)
        assertEquals(900, resolved.windowEndMinuteOfDay)
    }

    @Test
    fun canSaveItemLiveSchedule_bypassesStartEndGuardOnlyWhenAlwaysOn() {
        assertTrue(
            canSaveItemLiveSchedule(
                isAlwaysOn = true,
                startHour = 8,
                startMinute = 0,
                windowEndHour = 8,
                windowEndMinute = 0,
            ),
        )
        assertFalse(
            canSaveItemLiveSchedule(
                isAlwaysOn = false,
                startHour = 8,
                startMinute = 0,
                windowEndHour = 8,
                windowEndMinute = 0,
            ),
        )
        assertTrue(
            canSaveItemLiveSchedule(
                isAlwaysOn = false,
                startHour = 22,
                startMinute = 30,
                windowEndHour = 1,
                windowEndMinute = 15,
            ),
        )
    }

    @Test
    fun reminderLiveWheelTimeRef_tracksThreeTabsAndMapsLiveTabToSingleEndWheel() {
        val ref = ReminderLiveWheelTimeRef(
            remHour = 8,
            remMinute = 10,
            arHour = 23,
            arMinute = 50,
            windowEndHour = 10,
            windowEndMinute = 15,
        )

        ref.updateStartHour(ItemScheduleTab.LIVE_UPDATE, 14)
        ref.updateStartMinute(ItemScheduleTab.LIVE_UPDATE, 45)

        assertEquals(8 to 10, ref.readStartTime(ItemScheduleTab.REMINDER))
        assertEquals(14 to 45, ref.readStartTime(ItemScheduleTab.LIVE_UPDATE))
        assertEquals(14 to 45, ref.readWindowEndTime())
        assertEquals(23 to 50, ref.readStartTime(ItemScheduleTab.AUTO_RESTORE))
    }
}
