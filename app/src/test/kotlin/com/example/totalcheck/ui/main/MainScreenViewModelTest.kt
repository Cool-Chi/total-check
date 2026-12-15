package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupCodec
import com.example.totalcheck.data.parser.AppBackupParseResult
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.ChecklistTextParser
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.widget.WidgetDisplayTextFormatter
import com.example.totalcheck.data.widget.buildWidgetReminderSummaries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

import com.example.totalcheck.data.parser.ChecklistTransferCodec
import com.example.totalcheck.data.parser.TransferReminderSpec
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull

class MainScreenViewModelTest {

    @Test
    fun textParser_parsesSingleLineAndMultiLineMarkdownFormats() {
        val singleLine = ChecklistTextParser.parse("隨身包：錢包、鑰匙、手機")
        assertEquals("隨身包", singleLine.title)
        assertEquals(listOf("錢包", "鑰匙", "手機"), singleLine.items.map { it.label })
        assertTrue(singleLine.items.none { it.isChecked })

        val markdown = """
            # 露營裝備
            - [ ] 帳篷
            - [x] 睡袋
            * 手電筒
        """.trimIndent()
        val parsedMd = ChecklistTextParser.parse(markdown)
        assertEquals("露營裝備", parsedMd.title)
        assertEquals(3, parsedMd.items.size)
        assertFalse(parsedMd.items[0].isChecked)
        assertTrue(parsedMd.items[1].isChecked)
        assertEquals("睡袋", parsedMd.items[1].label)
    }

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

        val filterForList1 = ChecklistFilterState(
            showUncheckedOnly = false,
            selectedTags = setOf(checklistToken),
            selectedTagChecklistId = 1L
        )
        val itemOnList1 = CheckItemEntity(id = 10L, checklistId = 1L, label = "AA 電池", tags = checklistToken)
        val itemOnList2 = CheckItemEntity(id = 20L, checklistId = 2L, label = "AA 電池", tags = checklistToken)

        assertTrue(filterForList1.isActiveForChecklist(1L))
        assertFalse(filterForList1.isActiveForChecklist(2L))
        assertTrue(filterForList1.matches(itemOnList1))
        // 跨清單時，屬於清單 1 的清單專屬標籤篩選自動不作用於清單 2
        assertTrue(filterForList1.matches(itemOnList2))
    }

    @Test
    fun displayConfigAndAppLanguage_normalizesAndResolvesFallbacks() {
        val rawConfig = ChecklistDisplayConfig(
            uncheckedLabel = "  待買  ",
            checkedLabel = "已買\n換行",
            remainingPrefix = "",
            allDoneLabel = "   ",
            quickInputPlaceholder = "新增採買品項..."
        ).normalized()

        assertFalse(rawConfig.isDefault)
        assertEquals("待買", rawConfig.resolveUncheckedLabel("待備"))
        assertEquals("已買 換", rawConfig.resolveCheckedLabel("已備"))
        assertEquals("尚缺", rawConfig.resolveRemainingPrefix("尚缺"))
        assertEquals("已備齊", rawConfig.resolveAllDoneLabel("已備齊"))
        assertEquals("新增採買品項...", rawConfig.resolveQuickInputPlaceholder("輸入項目"))

        assertEquals(AppLanguage.ZH_HANT, AppLanguage.fromStorageCode("zh-Hant"))
        assertEquals(AppLanguage.EN, AppLanguage.fromStorageCode("en"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorageCode("unknown"))
    }

    @Test
    fun reminderScheduler_computesNextTriggerAndDetectsSkippedOccurrence() {
        val baseNow = 1_760_000_000_000L
        val nextOneTime = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            nowMillis = baseNow
        )
        assertTrue(nextOneTime > baseNow)

        val dailyMask = ReminderFormatter.DAILY_MASK
        val standardNext = ReminderScheduler.computeNextTriggerEpochMillis(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = dailyMask,
            nowMillis = baseNow
        )
        val skippedNext = ReminderScheduler.computeNextOccurrenceAfterSkip(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = dailyMask,
            currentTriggerEpochMillis = standardNext,
            nowMillis = baseNow
        )
        assertTrue(skippedNext > standardNext)

        val skippedEntity = ReminderEntity(
            id = 1L,
            checklistId = 1L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = dailyMask,
            triggerEpochMillis = skippedNext,
            isEnabled = true
        )
        assertTrue(ReminderScheduler.isPeriodicReminderSkipped(skippedEntity, nowMillis = baseNow))
    }

    @Test
    fun reminderScheduler_specificDateFutureAndTodayPastTimeRollover() {
        val zone = ZoneId.of("Asia/Taipei")
        val now = LocalDateTime.of(2026, 11, 21, 14, 30).atZone(zone).toInstant().toEpochMilli()
        val today = LocalDate.of(2026, 11, 21)
        val tomorrow = LocalDate.of(2026, 11, 22)
        val futureDate = LocalDate.of(2026, 12, 5)

        // 1. Future specific date stays on exact requested date & time
        val futureResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 9,
            minute = 15,
            repeatDaysBitmask = 0,
            targetDateEpochDay = futureDate.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertEquals(futureDate.toEpochDay(), futureResolved.targetDateEpochDay)
        assertFalse(futureResolved.wasRolledOverToTomorrow)
        assertEquals(
            LocalDateTime.of(2026, 12, 5, 9, 15).atZone(zone).toInstant().toEpochMilli(),
            futureResolved.triggerEpochMillis
        )

        // 2. Today with future time stays on today
        val todayFutureResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 18,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = today.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertEquals(today.toEpochDay(), todayFutureResolved.targetDateEpochDay)
        assertFalse(todayFutureResolved.wasRolledOverToTomorrow)

        // 3. Today with past time auto-rolls over to tomorrow and updates targetDateEpochDay
        val todayPastResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = 0,
            targetDateEpochDay = today.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertEquals(tomorrow.toEpochDay(), todayPastResolved.targetDateEpochDay)
        assertTrue(todayPastResolved.wasRolledOverToTomorrow)
        assertEquals(
            LocalDateTime.of(2026, 11, 22, 8, 0).atZone(zone).toInstant().toEpochMilli(),
            todayPastResolved.triggerEpochMillis
        )

        // 4. Recurring mask is mutually exclusive with targetDateEpochDay
        val recurringResolved = ReminderScheduler.resolveScheduledDateAndTrigger(
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            targetDateEpochDay = futureDate.toEpochDay(),
            nowMillis = now,
            zone = zone
        )
        assertNull(recurringResolved.targetDateEpochDay)
        assertFalse(recurringResolved.wasRolledOverToTomorrow)

        // 5. UTC midnight <-> LocalDate round-trip without timezone drift
        val utcMillis = ReminderScheduler.localDateToUtcMillis(futureDate)
        assertEquals(futureDate, ReminderScheduler.utcMillisToLocalDate(utcMillis))
    }

    @Test
    fun reminderFormatter_formatsSameYearAndCrossYearDateLabels() {
        val refDate = LocalDate.of(2026, 11, 21)
        val sameYearDate = LocalDate.of(2026, 12, 5)
        val nextYearDate = LocalDate.of(2027, 1, 8)

        assertEquals("12/5", ReminderFormatter.formatDateTabLabel(sameYearDate.toEpochDay(), refDate))
        assertEquals("27/1/8", ReminderFormatter.formatDateTabLabel(nextYearDate.toEpochDay(), refDate))
    }

    @Test
    fun transferCodec_formatsAndParsesIsoTargetDateSafely() {
        val christmas = LocalDate.of(2026, 12, 25)
        val leapDay = LocalDate.of(2028, 2, 29)

        val christmasIso = ChecklistTransferCodec.formatTargetDateIso(christmas.toEpochDay())
        assertEquals("2026-12-25", christmasIso)
        assertEquals(christmas.toEpochDay(), ChecklistTransferCodec.parseTargetDateIso(christmasIso))
        assertEquals(christmas.toEpochDay(), ChecklistTransferCodec.parseTargetDateIso("  2026-12-25  "))

        val leapIso = ChecklistTransferCodec.formatTargetDateIso(leapDay.toEpochDay())
        assertEquals("2028-02-29", leapIso)
        assertEquals(leapDay.toEpochDay(), ChecklistTransferCodec.parseTargetDateIso(leapIso))

        // Invalid, blank, or missing targetDate values safely fall back to null
        assertNull(ChecklistTransferCodec.parseTargetDateIso(null))
        assertNull(ChecklistTransferCodec.parseTargetDateIso(""))
        assertNull(ChecklistTransferCodec.parseTargetDateIso("   "))
        assertNull(ChecklistTransferCodec.parseTargetDateIso("2026-02-30"))
        assertNull(ChecklistTransferCodec.parseTargetDateIso("not-a-date"))

        // Backward-compatible default on TransferReminderSpec
        val legacySpec = TransferReminderSpec(hour = 8, minute = 0)
        assertNull(legacySpec.targetDateEpochDay)
        val specificDateSpec = TransferReminderSpec(
            hour = 22,
            minute = 0,
            scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
            targetDateEpochDay = christmas.toEpochDay()
        )
        assertEquals(christmas.toEpochDay(), specificDateSpec.targetDateEpochDay)
        assertEquals(ReminderEntity.KIND_AUTO_RESTORE, specificDateSpec.scheduleKind)
    }

    @Test
    fun hapticSettings_gatesGroupsByMasterAndPreservesSubFlags() {
        val defaults = HapticSettings()
        assertTrue(defaults.masterEnabled)
        assertTrue(defaults.effectiveUiClicks)
        assertTrue(defaults.effectiveListAndDrag)
        assertTrue(defaults.effectiveHoldAndWheel)

        val partial = HapticSettings(
            masterEnabled = true,
            uiClicksEnabled = true,
            listAndDragEnabled = false,
            holdAndWheelEnabled = true
        )
        assertTrue(partial.effectiveUiClicks)
        assertFalse(partial.effectiveListAndDrag)
        assertTrue(partial.effectiveHoldAndWheel)

        // Turning master OFF disables all effective groups while preserving sub-flag selections
        val masterOff = partial.copy(masterEnabled = false)
        assertFalse(masterOff.effectiveUiClicks)
        assertFalse(masterOff.effectiveListAndDrag)
        assertFalse(masterOff.effectiveHoldAndWheel)
        assertTrue(masterOff.uiClicksEnabled)
        assertFalse(masterOff.listAndDragEnabled)
        assertTrue(masterOff.holdAndWheelEnabled)

        // Backward-compatible default haptics on AppBackupPreferences
        val legacyPrefs = AppBackupPreferences(
            isDarkMode = true,
            useDynamicColor = false,
            appLanguage = AppLanguage.SYSTEM
        )
        assertEquals(HapticSettings(), legacyPrefs.haptics)
    }

    @Test
    fun widgetDisplayTextFormatter_appliesCustomLabelsAndFallsBackToDefaults() {
        val shoppingConfig = ChecklistDisplayConfig(
            uncheckedLabel = "待買",
            checkedLabel = "已買",
            remainingPrefix = "尚需",
            allDoneLabel = "全買齊"
        ).normalized()
        val defaultConfig = ChecklistDisplayConfig()

        // Counter bar (UI-49): custom all-done & remaining prefix + default fallbacks
        assertEquals(
            "✓ 全買齊",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = true,
                uncheckedCount = 0,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "✓ 全部備齊",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = true,
                uncheckedCount = 0,
                displayConfig = defaultConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "尚需 3",
            WidgetDisplayTextFormatter.formatCounterCountText(
                isAllDone = false,
                uncheckedCount = 3,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 3"
            )
        )

        // Grid widget (UI-48): header filter pill, all-set badge, expanded progress ratio, single-col item status
        assertEquals(
            "✓ 全買齊",
            WidgetDisplayTextFormatter.formatHeaderFilterLabel(
                isAllDone = true,
                showUncheckedOnly = false,
                uncheckedCount = 0,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "尚需 0",
            WidgetDisplayTextFormatter.formatHeaderFilterLabel(
                isAllDone = true,
                showUncheckedOnly = true,
                uncheckedCount = 0,
                displayConfig = shoppingConfig,
                defaultAllSetShort = "✓ 全部備齊",
                defaultLeftCount = "尚缺 0"
            )
        )
        assertEquals(
            "✓ 全買齊 (5)",
            WidgetDisplayTextFormatter.formatAllSetBadgeText(
                totalCount = 5,
                displayConfig = shoppingConfig,
                defaultAllSetWithCount = "✓ 全部備齊 (共 5 項)"
            )
        )
        assertEquals(
            "已買 2/5",
            WidgetDisplayTextFormatter.formatProgressRatioText(
                checkedCount = 2,
                totalCount = 5,
                displayConfig = shoppingConfig,
                defaultProgressRatio = "已備 2/5"
            )
        )
        assertEquals(
            "待買",
            WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = false,
                displayConfig = shoppingConfig,
                defaultUncheckedLabel = "待備",
                defaultCheckedLabel = "已備"
            )
        )
        assertEquals(
            "已買",
            WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = true,
                displayConfig = shoppingConfig,
                defaultUncheckedLabel = "待備",
                defaultCheckedLabel = "已備"
            )
        )
        assertEquals(
            "待備",
            WidgetDisplayTextFormatter.formatSingleColumnItemStatus(
                isChecked = false,
                displayConfig = defaultConfig,
                defaultUncheckedLabel = "待備",
                defaultCheckedLabel = "已備"
            )
        )
    }

    @Test
    fun buildWidgetReminderSummaries_isolatesAutoRestoreFromNormalReminders() {
        val schedules = listOf(
            // Checklist 1: item 10 has BOTH normal reminder and auto-restore; item 11 has ONLY auto-restore
            ReminderEntity(
                id = 1L,
                checklistId = 1L,
                itemId = 10L,
                hour = 8,
                minute = 30,
                scheduleKind = ReminderEntity.KIND_REMINDER,
                isEnabled = true
            ),
            ReminderEntity(
                id = 2L,
                checklistId = 1L,
                itemId = 10L,
                hour = 23,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = true
            ),
            ReminderEntity(
                id = 3L,
                checklistId = 1L,
                itemId = 11L,
                hour = 6,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = true
            ),
            // Disabled auto-restore should be ignored
            ReminderEntity(
                id = 4L,
                checklistId = 1L,
                itemId = 12L,
                hour = 6,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = false
            ),
            // Checklist 2: ONLY auto-restore enabled (no normal reminders)
            ReminderEntity(
                id = 5L,
                checklistId = 2L,
                itemId = 20L,
                hour = 7,
                minute = 0,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
                isEnabled = true
            )
        )

        val summaries = buildWidgetReminderSummaries(schedules)

        val summary1 = summaries[1L]!!
        assertTrue(summary1.hasAnyActiveReminder)
        assertEquals("08:30", summary1.primaryTimeText)
        assertEquals(setOf(10L), summary1.activeItemRemindersByItemId.keys)
        assertEquals(setOf(10L, 11L), summary1.activeAutoRestoreItemIds)

        // Checklist 2 has auto-restore only -> must NOT light up the header reminder bell!
        val summary2 = summaries[2L]!!
        assertFalse(summary2.hasAnyActiveReminder)
        assertNull(summary2.primaryTimeText)
        assertTrue(summary2.activeItemRemindersByItemId.isEmpty())
        assertEquals(setOf(20L), summary2.activeAutoRestoreItemIds)
    }

    @Test
    fun soundSettingsAndCatalog_renderValidWavAndGateSubgroups() {
        val defaultSounds = SoundSettings()
        assertTrue(defaultSounds.effectiveUiClicks)
        assertTrue(defaultSounds.effectiveListAndDrag)
        assertTrue(defaultSounds.effectiveHoldAndWheel)

        val mutedMaster = defaultSounds.copy(masterEnabled = false)
        assertFalse(mutedMaster.effectiveUiClicks)
        assertFalse(mutedMaster.effectiveListAndDrag)
        assertFalse(mutedMaster.effectiveHoldAndWheel)

        val partial = defaultSounds.copy(holdAndWheelEnabled = false)
        assertTrue(partial.effectiveUiClicks)
        assertTrue(partial.effectiveListAndDrag)
        assertFalse(partial.effectiveHoldAndWheel)

        for (id in SoundEffectId.entries) {
            val spec = SoundEffectCatalog.specOf(id)
            val wav = SoundEffectCatalog.renderWavBytes(spec.synthRecipe)
            assertTrue("WAV header too short for $id", wav.size > 44)
            assertEquals('R'.code.toByte(), wav[0])
            assertEquals('I'.code.toByte(), wav[1])
            assertEquals('F'.code.toByte(), wav[2])
            assertEquals('F'.code.toByte(), wav[3])
            assertEquals('W'.code.toByte(), wav[8])
            assertEquals('A'.code.toByte(), wav[9])
            assertEquals('V'.code.toByte(), wav[10])
            assertEquals('E'.code.toByte(), wav[11])
        }
    }

    @Test
    fun appBackupCodec_roundTripsSoundsAndIgnoresLegacyHapticIntensity() {
        val checklist = ChecklistEntity(id = 1L, name = "出門清單", sortOrder = 0)
        val item = CheckItemEntity(id = 10L, checklistId = 1L, label = "鑰匙", isChecked = false, sortOrder = 0)
        val customSounds = SoundSettings(
            masterEnabled = true,
            uiClicksEnabled = false,
            listAndDragEnabled = true,
            holdAndWheelEnabled = false
        )
        val json = AppBackupCodec.buildAppBackupJson(
            preferences = AppBackupPreferences(
                isDarkMode = true,
                useDynamicColor = false,
                appLanguage = AppLanguage.ZH_HANT,
                haptics = HapticSettings(masterEnabled = true, uiClicksEnabled = true, listAndDragEnabled = false, holdAndWheelEnabled = true),
                sounds = customSounds
            ),
            globalTags = emptyList(),
            checklists = listOf(checklist),
            allItems = listOf(item),
            allReminders = emptyList(),
            checklistTagPools = emptyMap(),
            checklistDisplayConfigs = emptyMap()
        )
        assertFalse(json.contains("\"intensity\""))

        val parsed = AppBackupCodec.parseAppBackupJson(json)
        assertTrue(parsed is AppBackupParseResult.Success)
        val prefs = (parsed as AppBackupParseResult.Success).payload.preferences!!
        assertEquals(customSounds, prefs.sounds)
        assertFalse(prefs.haptics.listAndDragEnabled)

        // Legacy backup with haptics.intensity and without sounds section
        val legacyJson = """
            {
              "format": "totalcheck.app_backup.v1",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "preferences": {
                "isDarkMode": false,
                "useDynamicColor": true,
                "appLanguage": "en",
                "haptics": {
                  "masterEnabled": true,
                  "uiClicksEnabled": false,
                  "listAndDragEnabled": true,
                  "holdAndWheelEnabled": false,
                  "intensity": "firm"
                }
              },
              "globalTags": [],
              "checklists": [
                {
                  "name": "Legacy",
                  "sortOrder": 0,
                  "checklistTags": [],
                  "items": [{"localId": 1, "label": "Phone", "isChecked": false, "sortOrder": 0, "isArchived": false, "tags": []}],
                  "reminders": []
                }
              ]
            }
        """.trimIndent()
        val legacyParsed = AppBackupCodec.parseAppBackupJson(legacyJson)
        assertTrue(legacyParsed is AppBackupParseResult.Success)
        val legacyPrefs = (legacyParsed as AppBackupParseResult.Success).payload.preferences!!
        assertEquals(
            HapticSettings(
                masterEnabled = true,
                uiClicksEnabled = false,
                listAndDragEnabled = true,
                holdAndWheelEnabled = false
            ),
            legacyPrefs.haptics
        )
        assertEquals(SoundSettings(), legacyPrefs.sounds)
    }

    @Test
    fun soundEffectCatalog_providesUniqueR8SafeFileKeysForAllEffects() {
        val safeKeyRegex = Regex("^[a-z0-9_]+$")
        val seenKeys = HashSet<String>()
        for (id in SoundEffectId.entries) {
            val spec = SoundEffectCatalog.specOf(id)
            assertTrue("Empty or unsafe fileKey for $id: ${id.fileKey}", safeKeyRegex.matches(id.fileKey))
            assertEquals("Spec fileKey must match SoundEffectId.fileKey for $id", id.fileKey, spec.fileKey)
            assertTrue("Duplicate fileKey detected: ${id.fileKey}", seenKeys.add(id.fileKey))
        }
        assertEquals(SoundEffectId.entries.size, seenKeys.size)
    }

    @Test
    fun serialMutationQueue_executesFifoAndIsolatesTaskFailuresWithRollback() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val queue = SerialMutationQueue(scope)
            val trace = CopyOnWriteArrayList<String>()
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            var optimisticState = "initial"

            queue.enqueue {
                trace.add("task1_start")
                firstStarted.complete(Unit)
                releaseFirst.await()
                optimisticState = "task1_committed"
                trace.add("task1_done")
            }

            // Enqueue task 2 (fails and rolls back) and task 3 (must still run after task 2 fails)
            queue.enqueue {
                trace.add("task2_start")
                val before = optimisticState
                optimisticState = "task2_optimistic"
                val result = runCatching { throw IllegalStateException("Simulated persistence failure") }
                if (result.isFailure) {
                    optimisticState = before
                    trace.add("task2_rolled_back")
                    throw result.exceptionOrNull()!!
                }
            }

            queue.enqueue {
                trace.add("task3_start:$optimisticState")
                optimisticState = "task3_committed"
                trace.add("task3_done")
            }

            firstStarted.await()
            releaseFirst.complete(Unit)
            queue.closeAndJoin()

            assertEquals("task3_committed", optimisticState)
            assertEquals(
                listOf(
                    "task1_start",
                    "task1_done",
                    "task2_start",
                    "task2_rolled_back",
                    "task3_start:task1_committed",
                    "task3_done"
                ),
                trace.toList()
            )
        } finally {
            scope.cancel()
        }
    }
}
