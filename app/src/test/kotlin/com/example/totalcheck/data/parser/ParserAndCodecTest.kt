package com.example.totalcheck.data.parser

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.reminder.ReminderFormatter
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering [ChecklistTextParser], [ChecklistTransferCodec], [AppBackupCodec],
 * and associated preference/display config codecs with zero wall-clock or Android dependencies.
 */
class ParserAndCodecTest {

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
            checklistDisplayConfigs = emptyMap(),
            exportedAtMillis = 1_760_000_000_000L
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
    fun textParser_handlesEmptyRulesTwoLineHeaderAndBracketedArray() {
        val emptyDraft = ChecklistTextParser.parse("\uFEFF   \n---\n***\n[\n]")
        assertEquals(ImportFormatMode.EMPTY, emptyDraft.detectedMode)
        assertTrue(emptyDraft.items.isEmpty())

        val twoLine = ChecklistTextParser.parse("【出國文件】：\n護照, 機票, 簽證")
        assertEquals(ImportFormatMode.SINGLE_LINE, twoLine.detectedMode)
        assertEquals("出國文件", twoLine.title)
        assertEquals(listOf("護照", "機票", "簽證"), twoLine.items.map { it.label })

        val bracketed = ChecklistTextParser.parse("""["耳機", "行動電源", "充電線"]""")
        assertEquals(ImportFormatMode.SINGLE_LINE, bracketed.detectedMode)
        assertEquals(listOf("耳機", "行動電源", "充電線"), bracketed.items.map { it.label })
    }

    @Test
    fun textParser_parsesCsvTsvAndMarkdownTablesWithCheckedStates() {
        val csv = """
            label,status
            "護照",true
            雨傘,false
            行動電源,已備
            耳機,0
        """.trimIndent()
        val parsedCsv = ChecklistTextParser.parse(csv)
        assertEquals(ImportFormatMode.MULTILINE_MARKDOWN, parsedCsv.detectedMode)
        assertEquals(
            listOf(
                ParsedItemDraft("護照", true),
                ParsedItemDraft("雨傘", false),
                ParsedItemDraft("行動電源", true),
                ParsedItemDraft("耳機", false),
            ),
            parsedCsv.items
        )

        val table = """
            | 項目 | 狀態 |
            | --- | --- |
            | 帳篷 | 已備 |
            | 睡墊 | 待備 |
        """.trimIndent()
        val parsedTable = ChecklistTextParser.parse(table)
        assertEquals(
            listOf(
                ParsedItemDraft("帳篷", true),
                ParsedItemDraft("睡墊", false),
            ),
            parsedTable.items
        )
    }

    @Test
    fun textParser_preservesUrlColonsAndCleansStrikethroughAndBoldFormatting() {
        val urlLine = ChecklistTextParser.parse("https://example.com/checklist")
        assertEquals("", urlLine.title)
        assertEquals(listOf("https://example.com/checklist"), urlLine.items.map { it.label })

        val styled = """
            # 行前檢查
            - [x] ~~**機票**~~
            - [ ] **護照**
            1. AA Battery
        """.trimIndent()
        val parsed = ChecklistTextParser.parse(styled)
        assertEquals("行前檢查", parsed.title)
        assertEquals(
            listOf(
                ParsedItemDraft("機票", true),
                ParsedItemDraft("護照", false),
                ParsedItemDraft("AA Battery", false),
            ),
            parsed.items
        )
    }

    @Test
    fun transferCodec_roundTripsFullChecklistJsonWithTagsRemindersAndDisplayConfig() {
        val targetDay = LocalDate.of(2026, 12, 25).toEpochDay()
        val checklist = ChecklistEntity(id = 7L, name = "露營裝備", sortOrder = 0)
        val items = listOf(
            CheckItemEntity(
                id = 101L,
                checklistId = 7L,
                label = "帳篷",
                isChecked = true,
                sortOrder = 0,
                isArchived = false,
                tags = TagCatalog.serializeItemTags(listOf("重要", "#list:營地")),
                note = "四人帳",
                quantity = 2,
                priority = 1,
            ),
            CheckItemEntity(
                id = 102L,
                checklistId = 7L,
                label = "舊冰桶",
                isChecked = false,
                sortOrder = 1,
                isArchived = true,
                tags = "",
            ),
        )
        val reminders = listOf(
            ReminderEntity(
                id = 1L,
                checklistId = 7L,
                itemId = null,
                hour = 7,
                minute = 30,
                repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
                onlyIfUnchecked = true,
                isEnabled = true,
                scheduleKind = ReminderEntity.KIND_REMINDER,
            ),
            ReminderEntity(
                id = 2L,
                checklistId = 7L,
                itemId = 101L,
                hour = 22,
                minute = 0,
                repeatDaysBitmask = 0,
                targetDateEpochDay = targetDay,
                onlyIfUnchecked = false,
                isEnabled = true,
                scheduleKind = ReminderEntity.KIND_AUTO_RESTORE,
            ),
            // Foreign checklist reminder must be excluded
            ReminderEntity(
                id = 3L,
                checklistId = 99L,
                itemId = null,
                hour = 8,
                minute = 0,
                isEnabled = true,
            ),
        )
        val displayConfig = ChecklistDisplayConfig(
            uncheckedLabel = "待裝",
            checkedLabel = "已裝",
            remainingPrefix = "還差",
            allDoneLabel = "全裝好",
        )

        val json = ChecklistTransferCodec.buildFullChecklistJson(
            checklist = checklist,
            allItems = items,
            checklistTags = listOf(TagDefinition("營地", "tent", TagScope.CHECKLIST)),
            globalTagPool = listOf(
                TagDefinition("重要", "bolt", TagScope.GLOBAL),
                TagDefinition("未引用", "home", TagScope.GLOBAL),
            ),
            reminders = reminders,
            displayConfig = displayConfig,
            exportedAtMillis = 1_760_000_000_000L,
        )

        val parsed = ChecklistTransferCodec.parseClipboardPayload(json)
        assertTrue(parsed is ClipboardImportPayload.FullChecklistJson)
        val payload = (parsed as ClipboardImportPayload.FullChecklistJson).payload

        assertEquals("露營裝備", payload.checklistName)
        assertEquals(2, payload.items.size)
        assertEquals("帳篷", payload.items[0].label)
        assertTrue(payload.items[0].isChecked)
        assertEquals(listOf("重要", "#list:營地"), payload.items[0].tags)
        assertEquals("四人帳", payload.items[0].note)
        assertEquals(2, payload.items[0].quantity)
        assertEquals(1, payload.items[0].priority)
        assertTrue(payload.items[1].isArchived)

        assertEquals(listOf(TransferTagSpec("營地", "tent")), payload.checklistTags)
        // Only referenced global tags are included
        assertEquals(listOf(TransferTagSpec("重要", "bolt")), payload.referencedGlobalTags)
        assertEquals(displayConfig.normalized(), payload.displayConfig)

        assertEquals(2, payload.reminders.size)
        assertNull(payload.reminders[0].itemLocalId)
        assertEquals(ReminderFormatter.WEEKDAYS_MASK, payload.reminders[0].repeatDaysBitmask)
        assertEquals(1, payload.reminders[1].itemLocalId)
        assertEquals(ReminderEntity.KIND_AUTO_RESTORE, payload.reminders[1].scheduleKind)
        assertEquals(targetDay, payload.reminders[1].targetDateEpochDay)
    }

    @Test
    fun transferCodec_rejectsCorruptedTotalCheckJsonAndSanitizesMarkdownAndFileName() {
        assertEquals(ClipboardImportPayload.Empty, ChecklistTransferCodec.parseClipboardPayload("  \uFEFF  "))

        val malformed = """{ "format": "totalcheck.checklist.v1", "items": [broken """
        assertTrue(ChecklistTransferCodec.parseClipboardPayload(malformed) is ClipboardImportPayload.InvalidJson)

        val missingItems = """{ "format": "totalcheck.checklist.v1", "checklist": { "name": "Test" } }"""
        assertTrue(ChecklistTransferCodec.parseClipboardPayload(missingItems) is ClipboardImportPayload.InvalidJson)

        val plainFallback = ChecklistTransferCodec.parseClipboardPayload("錢包、鑰匙")
        assertTrue(plainFallback is ClipboardImportPayload.PlainTextItems)
        assertEquals(listOf("錢包", "鑰匙"), (plainFallback as ClipboardImportPayload.PlainTextItems).items.map { it.label })

        val markdown = ChecklistTransferCodec.buildItemsMarkdownText(
            checklistName = "日常",
            activeItems = listOf(
                CheckItemEntity(id = 1L, checklistId = 1L, label = "鑰匙", isChecked = true, sortOrder = 1),
                CheckItemEntity(id = 2L, checklistId = 1L, label = "錢包", isChecked = false, sortOrder = 0),
            )
        )
        assertEquals("# 日常\n- [ ] 錢包\n- [x] 鑰匙", markdown)

        assertEquals("旅行_清單.json", ChecklistTransferCodec.suggestExportFileName("  旅行/清單:*?  "))
        assertEquals("totalcheck_checklist.json", ChecklistTransferCodec.suggestExportFileName("///...   "))
    }

    @Test
    fun appBackupCodec_roundTripsCustomColorsTagsDisplayConfigsAndExcludesVoiceSettings() {
        val targetDay = LocalDate.of(2026, 11, 30).toEpochDay()
        val checklists = listOf(
            ChecklistEntity(id = 2L, name = "第二清單", sortOrder = 1),
            ChecklistEntity(id = 1L, name = "第一清單", sortOrder = 0),
        )
        val items = listOf(
            CheckItemEntity(id = 10L, checklistId = 1L, label = "證件", isChecked = true, sortOrder = 0, tags = "重要,#list:專屬"),
            CheckItemEntity(id = 11L, checklistId = 1L, label = "舊票根", isChecked = false, sortOrder = 1, isArchived = true),
            CheckItemEntity(id = 20L, checklistId = 2L, label = "水壺", isChecked = false, sortOrder = 0),
        )
        val reminders = listOf(
            ReminderEntity(
                id = 5L,
                checklistId = 1L,
                itemId = 10L,
                hour = 9,
                minute = 15,
                repeatDaysBitmask = 0,
                targetDateEpochDay = targetDay,
                isEnabled = true,
            )
        )
        val displayConfig = ChecklistDisplayConfig(uncheckedLabel = "缺", checkedLabel = "有")
        val json = AppBackupCodec.buildAppBackupJson(
            preferences = AppBackupPreferences(
                isDarkMode = false,
                useDynamicColor = false,
                appLanguage = AppLanguage.EN,
                customPrimaryArgb = 0xFF10B981.toInt(),
                customTertiaryArgb = 0xFFEF4444.toInt(),
            ),
            globalTags = listOf(TagDefinition("重要", "star", TagScope.GLOBAL)),
            checklists = checklists,
            allItems = items,
            allReminders = reminders,
            checklistTagPools = mapOf(1L to listOf(TagDefinition("專屬", "key", TagScope.CHECKLIST))),
            checklistDisplayConfigs = mapOf(1L to displayConfig),
            exportedAtMillis = 1_765_000_000_000L,
        )

        // ADR-004: Offline voice settings are device-bound and MUST NOT be persisted in backup JSON
        assertFalse(json.contains("voice", ignoreCase = true))
        assertFalse(json.contains("speech", ignoreCase = true))

        val parsed = AppBackupCodec.parseAppBackupJson(json)
        assertTrue(parsed is AppBackupParseResult.Success)
        val payload = (parsed as AppBackupParseResult.Success).payload

        assertEquals(1_765_000_000_000L, payload.exportedAtMillis)
        assertEquals(2, payload.checklistCount)
        assertEquals(2, payload.activeItemCount)
        assertEquals(1, payload.archivedItemCount)
        assertEquals(1, payload.reminderCount)
        assertEquals(1, payload.globalTagCount)
        assertEquals("第一清單", payload.checklists[0].name)
        assertEquals("第二清單", payload.checklists[1].name)
        assertEquals(displayConfig.normalized(), payload.checklists[0].displayConfig)

        val prefs = payload.preferences!!
        assertFalse(prefs.isDarkMode)
        assertEquals(AppLanguage.EN, prefs.appLanguage)
        assertEquals(0xFF10B981.toInt(), prefs.customPrimaryArgb)
        assertEquals(0xFFEF4444.toInt(), prefs.customTertiaryArgb)
    }

    @Test
    fun appBackupCodec_detectsSingleChecklistFormatAndRejectsEmptyOrMalformedJson() {
        assertEquals(AppBackupParseResult.Empty, AppBackupCodec.parseAppBackupJson("   "))
        assertTrue(AppBackupCodec.parseAppBackupJson("{invalid") is AppBackupParseResult.Invalid)
        assertTrue(AppBackupCodec.parseAppBackupJson("""{"unrelated": true}""") is AppBackupParseResult.Invalid)
        assertTrue(
            AppBackupCodec.parseAppBackupJson(
                """{"format": "totalcheck.app_backup.v1", "globalTags": []}"""
            ) is AppBackupParseResult.Invalid
        )

        val singleChecklistJson = """
            {
              "format": "totalcheck.checklist.v1",
              "schemaVersion": 1,
              "checklist": {"name": "單清單"},
              "items": []
            }
        """.trimIndent()
        assertEquals(
            AppBackupParseResult.SingleChecklistFormatDetected,
            AppBackupCodec.parseAppBackupJson(singleChecklistJson)
        )
    }

    @Test
    fun displayConfigJsonCodec_roundTripsAndHandlesNullOrCorruptInput() {
        val custom = ChecklistDisplayConfig(
            uncheckedLabel = "待做",
            checkedLabel = "完成",
            remainingPrefix = "剩餘",
            allDoneLabel = "全部完成",
            quickInputPlaceholder = "新增待辦..."
        ).normalized()

        val encoded = ChecklistDisplayConfig.serializeMap(mapOf(1L to custom, 2L to ChecklistDisplayConfig(), -1L to custom))
        val decoded = ChecklistDisplayConfig.deserializeMap(encoded)
        assertEquals(mapOf(1L to custom), decoded)

        assertEquals(ChecklistDisplayConfig(), ChecklistDisplayConfig.fromJsonObject(null))
        assertTrue(ChecklistDisplayConfig.deserializeMap(null).isEmpty())
        assertTrue(ChecklistDisplayConfig.deserializeMap("not-json").isEmpty())
    }

    @Test
    fun appBackupAndTransferCodec_roundTripsLiveUpdateWindowAndHandlesLegacyV110Fallback() {
        val checklist = ChecklistEntity(id = 1L, name = "上班出門", sortOrder = 0)
        val item = CheckItemEntity(id = 10L, checklistId = 1L, label = "鑰匙", isChecked = false, sortOrder = 0)
        val checklistWindowReminder = ReminderEntity(
            id = 100L,
            checklistId = 1L,
            itemId = null,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            onlyIfUnchecked = true,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 570,
            liveIconEmoji = "icon:luggage",
        )
        val itemWindowReminder = ReminderEntity(
            id = 101L,
            checklistId = 1L,
            itemId = 10L,
            hour = 8,
            minute = 15,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            onlyIfUnchecked = true,
            isEnabled = true,
            scheduleKind = "REMINDER",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 540,
            liveIconEmoji = "icon:key",
        )
        // AUTO_RESTORE reminders must be sanitized to liveUpdateEnabled=false, windowEnd=null, liveIconEmoji=null
        val itemAutoRestore = ReminderEntity(
            id = 102L,
            checklistId = 1L,
            itemId = 10L,
            hour = 22,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.DAILY_MASK,
            onlyIfUnchecked = false,
            isEnabled = true,
            scheduleKind = "AUTO_RESTORE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 1380,
            liveIconEmoji = "🔄",
        )

        // 1. Full app backup round-trip + exclusion of local-only v1.2.0 preference keys
        val backupJson = AppBackupCodec.buildAppBackupJson(
            preferences = AppBackupPreferences(
                isDarkMode = true,
                useDynamicColor = false,
                appLanguage = AppLanguage.ZH_HANT,
            ),
            globalTags = emptyList(),
            checklists = listOf(checklist),
            allItems = listOf(item),
            allReminders = listOf(checklistWindowReminder, itemWindowReminder, itemAutoRestore),
            checklistTagPools = emptyMap(),
            checklistDisplayConfigs = emptyMap(),
            exportedAtMillis = 1_765_000_000_000L,
        )
        assertFalse(backupJson.contains("quick_add_notif_enabled"))
        assertFalse(backupJson.contains("quick_add_checklist_id"))
        assertFalse(backupJson.contains("live_update_channel_mode"))
        assertFalse(backupJson.contains("active_live_sessions_json"))

        val parsedBackup = AppBackupCodec.parseAppBackupJson(backupJson)
        assertTrue(parsedBackup is AppBackupParseResult.Success)
        val backupReminders = (parsedBackup as AppBackupParseResult.Success).payload.checklists.single().reminders
        assertEquals(3, backupReminders.size)
        assertTrue(backupReminders[0].liveUpdateEnabled)
        assertEquals(570, backupReminders[0].windowEndMinuteOfDay)
        assertEquals("icon:luggage", backupReminders[0].liveIconEmoji)
        assertTrue(backupReminders[1].liveUpdateEnabled)
        assertEquals(540, backupReminders[1].windowEndMinuteOfDay)
        assertEquals("icon:key", backupReminders[1].liveIconEmoji)
        assertFalse(backupReminders[2].liveUpdateEnabled)
        assertNull(backupReminders[2].windowEndMinuteOfDay)
        assertNull(backupReminders[2].liveIconEmoji)

        // 2. Single-checklist transfer JSON round-trip
        val transferJson = ChecklistTransferCodec.buildFullChecklistJson(
            checklist = checklist,
            allItems = listOf(item),
            checklistTags = emptyList(),
            globalTagPool = emptyList(),
            reminders = listOf(checklistWindowReminder, itemWindowReminder, itemAutoRestore),
            exportedAtMillis = 1_765_000_000_000L,
        )
        val parsedTransfer = ChecklistTransferCodec.parseClipboardPayload(transferJson)
        assertTrue(parsedTransfer is ClipboardImportPayload.FullChecklistJson)
        val transferReminders = (parsedTransfer as ClipboardImportPayload.FullChecklistJson).payload.reminders
        assertEquals(3, transferReminders.size)
        assertTrue(transferReminders[0].liveUpdateEnabled)
        assertEquals(570, transferReminders[0].windowEndMinuteOfDay)
        assertEquals("icon:luggage", transferReminders[0].liveIconEmoji)
        assertTrue(transferReminders[1].liveUpdateEnabled)
        assertEquals(540, transferReminders[1].windowEndMinuteOfDay)
        assertEquals("icon:key", transferReminders[1].liveIconEmoji)
        assertFalse(transferReminders[2].liveUpdateEnabled)
        assertNull(transferReminders[2].windowEndMinuteOfDay)
        assertNull(transferReminders[2].liveIconEmoji)

        // 3. Legacy v1.1.0 / v1.2.0 backup missing liveUpdateEnabled, windowEndMinuteOfDay, liveIconEmoji + invalid range
        val legacyV110Json = """
            {
              "format": "totalcheck.app_backup.v1",
              "schemaVersion": 1,
              "exportedAt": 1760000000000,
              "preferences": { "isDarkMode": true, "useDynamicColor": false, "appLanguage": "system" },
              "globalTags": [],
              "checklists": [
                {
                  "name": "舊版清單",
                  "sortOrder": 0,
                  "checklistTags": [],
                  "items": [{"localId": 1, "label": "水壺", "isChecked": false, "sortOrder": 0, "isArchived": false, "tags": []}],
                  "reminders": [
                    {
                      "scope": "CHECKLIST",
                      "scheduleKind": "REMINDER",
                      "hour": 7,
                      "minute": 30,
                      "repeatDaysBitmask": 127,
                      "onlyIfUnchecked": true,
                      "isEnabled": true
                    },
                    {
                      "scope": "CHECKLIST",
                      "scheduleKind": "REMINDER",
                      "hour": 8,
                      "minute": 0,
                      "repeatDaysBitmask": 0,
                      "onlyIfUnchecked": true,
                      "isEnabled": true,
                      "liveUpdateEnabled": true,
                      "windowEndMinuteOfDay": 1500
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsedLegacy = AppBackupCodec.parseAppBackupJson(legacyV110Json)
        assertTrue(parsedLegacy is AppBackupParseResult.Success)
        val legacyReminders = (parsedLegacy as AppBackupParseResult.Success).payload.checklists.single().reminders
        assertEquals(2, legacyReminders.size)
        assertFalse(legacyReminders[0].liveUpdateEnabled)
        assertNull(legacyReminders[0].windowEndMinuteOfDay)
        assertNull(legacyReminders[0].liveIconEmoji)
        assertTrue(legacyReminders[1].liveUpdateEnabled)
        assertNull(legacyReminders[1].windowEndMinuteOfDay)
        assertNull(legacyReminders[1].liveIconEmoji)
    }

    @Test
    fun liveUpdatePreferencesModels_parseChannelModeAndActiveSessionsResiliently() {
        val defaultQuickAdd = QuickAddNotificationSettings()
        assertFalse(defaultQuickAdd.enabled)
        assertEquals(-1L, defaultQuickAdd.checklistId)

        assertEquals(LiveUpdateChannelMode.AUTO, LiveUpdateChannelMode.fromStorageCode(null))
        assertEquals(LiveUpdateChannelMode.AUTO, LiveUpdateChannelMode.fromStorageCode(""))
        assertEquals(LiveUpdateChannelMode.AUTO, LiveUpdateChannelMode.fromStorageCode("unknown"))
        assertEquals(LiveUpdateChannelMode.AUTO, LiveUpdateChannelMode.fromStorageCode("  auto "))
        assertEquals(LiveUpdateChannelMode.ANDROID_NATIVE, LiveUpdateChannelMode.fromStorageCode("android_native"))
        assertEquals(LiveUpdateChannelMode.LEGACY, LiveUpdateChannelMode.fromStorageCode("LEGACY"))

        val records = listOf(
            ActiveLiveSessionRecord(
                checklistId = 1L,
                startAtMillis = 1_770_000_000_000L,
                endAtMillis = 1_770_003_600_000L,
                source = LiveSessionSource.SCHEDULED,
                dismissed = false,
            ),
            ActiveLiveSessionRecord(
                checklistId = 2L,
                startAtMillis = 1_770_001_000_000L,
                endAtMillis = 1_770_004_600_000L,
                source = LiveSessionSource.MANUAL,
                dismissed = true,
            ),
        )
        val serialized = ActiveLiveSessionRecord.serializeList(records)
        assertEquals(records, ActiveLiveSessionRecord.deserializeList(serialized))
        assertEquals("[]", ActiveLiveSessionRecord.serializeList(emptyList()))

        // Malformed, empty, non-array, and trailing-garbage inputs recover safely to emptyList
        assertTrue(ActiveLiveSessionRecord.deserializeList(null).isEmpty())
        assertTrue(ActiveLiveSessionRecord.deserializeList("   ").isEmpty())
        assertTrue(ActiveLiveSessionRecord.deserializeList("[]").isEmpty())
        assertTrue(ActiveLiveSessionRecord.deserializeList("{}").isEmpty())
        assertTrue(ActiveLiveSessionRecord.deserializeList("[broken").isEmpty())
        assertTrue(ActiveLiveSessionRecord.deserializeList("[] trailing").isEmpty())

        // Mixed valid/invalid entries + extra unknown nested fields + duplicate checklistId deduplication
        val mixedJson = """
            [
              {"checklistId": 0, "startAtMillis": 100, "endAtMillis": 200, "source": "MANUAL", "dismissed": false},
              {"checklistId": 5, "startAtMillis": 500, "endAtMillis": 500, "source": "MANUAL", "dismissed": false},
              {"checklistId": 6, "startAtMillis": 100, "endAtMillis": 200, "source": "INVALID_SRC", "dismissed": false},
              {
                "checklistId": 7,
                "startAtMillis": 1000,
                "endAtMillis": 2000,
                "source": "scheduled",
                "dismissed": false,
                "extraMeta": {"note": "escaped \"quote\" and \\ slash", "nums": [1, 2.5, true, null]}
              },
              {
                "checklistId": 7,
                "startAtMillis": 1000,
                "endAtMillis": 3000,
                "source": "MANUAL",
                "dismissed": true
              }
            ]
        """.trimIndent()
        val decodedMixed = ActiveLiveSessionRecord.deserializeList(mixedJson)
        assertEquals(
            listOf(
                ActiveLiveSessionRecord(
                    checklistId = 7L,
                    startAtMillis = 1000L,
                    endAtMillis = 3000L,
                    source = LiveSessionSource.MANUAL,
                    dismissed = true,
                )
            ),
            decodedMixed,
        )
    }

    @Test
    fun liveIconEmojiAndItemSessions_roundTripWithV120BackwardCompatibility() {
        assertNull(ChecklistTransferCodec.sanitizeLiveIconEmoji(null))
        assertNull(ChecklistTransferCodec.sanitizeLiveIconEmoji("   "))
        assertNull(ChecklistTransferCodec.sanitizeLiveIconEmoji("a\nb"))
        assertNull(ChecklistTransferCodec.sanitizeLiveIconEmoji("🔑"))
        assertNull(ChecklistTransferCodec.sanitizeLiveIconEmoji("icon:unknown_key"))
        assertEquals("icon:luggage", ChecklistTransferCodec.sanitizeLiveIconEmoji("  icon:luggage  "))
        assertEquals("icon:key", ChecklistTransferCodec.sanitizeLiveIconEmoji("icon:key"))
        assertEquals("text:帶藥", ChecklistTransferCodec.sanitizeLiveIconEmoji("text:帶藥出門"))
        assertEquals("text:👨‍👩‍👧‍👦🇹🇼", ChecklistTransferCodec.sanitizeLiveIconEmoji("text:👨‍👩‍👧‍👦🇹🇼"))

        // Checklist session and multiple item sessions under the same checklistId coexist via sessionKey
        val checklistRecord = ActiveLiveSessionRecord(
            checklistId = 1L,
            startAtMillis = 1_770_000_000_000L,
            endAtMillis = 1_770_003_600_000L,
            source = LiveSessionSource.SCHEDULED,
            dismissed = false,
            itemId = null,
            iconEmoji = "🎒",
            pendingCloseAtMillis = null,
        )
        val itemOne = ActiveLiveSessionRecord(
            checklistId = 1L,
            startAtMillis = 1_770_000_100_000L,
            endAtMillis = 1_770_003_700_000L,
            source = LiveSessionSource.SCHEDULED,
            dismissed = false,
            itemId = 1L,
            iconEmoji = "💊",
            pendingCloseAtMillis = 1_770_000_104_000L,
        )
        val itemTwo = ActiveLiveSessionRecord(
            checklistId = 1L,
            startAtMillis = 1_770_000_200_000L,
            endAtMillis = 1_770_003_800_000L,
            source = LiveSessionSource.MANUAL,
            dismissed = false,
            itemId = 2L,
            iconEmoji = "👨‍👩‍👧‍👦",
            pendingCloseAtMillis = null,
        )
        assertEquals("checklist:1", checklistRecord.sessionKey)
        assertEquals("item:1", itemOne.sessionKey)
        assertEquals("item:2", itemTwo.sessionKey)
        assertFalse(checklistRecord.isItemSession)
        assertTrue(itemOne.isItemSession)

        val encoded = ActiveLiveSessionRecord.serializeList(listOf(checklistRecord, itemOne, itemTwo))
        val decoded = ActiveLiveSessionRecord.deserializeList(encoded)
        assertEquals(listOf(checklistRecord, itemOne, itemTwo), decoded)

        // Legacy v1.2.0 5-field JSON without itemId / iconEmoji / pendingCloseAtMillis
        val v120Json = """
            [
              {
                "checklistId": 9,
                "startAtMillis": 1000,
                "endAtMillis": 5000,
                "source": "SCHEDULED",
                "dismissed": false
              }
            ]
        """.trimIndent()
        val decodedLegacy = ActiveLiveSessionRecord.deserializeList(v120Json)
        assertEquals(1, decodedLegacy.size)
        val legacyItem = decodedLegacy.single()
        assertEquals("checklist:9", legacyItem.sessionKey)
        assertFalse(legacyItem.isItemSession)
        assertNull(legacyItem.itemId)
        assertNull(legacyItem.iconEmoji)
        assertNull(legacyItem.pendingCloseAtMillis)
        assertFalse(legacyItem.isAlwaysOn)
        assertNull(legacyItem.dismissedUncheckedCount)
    }

    @Test
    fun liveUpdateKindAndAlwaysOnSessionRecord_roundTripWithoutDowngradingToReminder() {
        // 1. ActiveLiveSessionRecord 24hr always-on serialization and deserialization
        val alwaysOnChecklist = ActiveLiveSessionRecord(
            checklistId = 3L,
            startAtMillis = 1_770_000_000_000L,
            endAtMillis = 0L,
            source = LiveSessionSource.SCHEDULED,
            dismissed = true,
            itemId = null,
            iconEmoji = "🎒",
            isAlwaysOn = true,
            dismissedUncheckedCount = 4,
        )
        val alwaysOnItem = ActiveLiveSessionRecord(
            checklistId = 3L,
            startAtMillis = 1_770_000_005_000L,
            endAtMillis = 0L,
            source = LiveSessionSource.SCHEDULED,
            dismissed = false,
            itemId = 42L,
            iconEmoji = "💊",
            pendingCloseAtMillis = 1_770_000_009_000L,
            isAlwaysOn = true,
        )
        val encodedSessions = ActiveLiveSessionRecord.serializeList(listOf(alwaysOnChecklist, alwaysOnItem))
        val decodedSessions = ActiveLiveSessionRecord.deserializeList(encodedSessions)
        assertEquals(listOf(alwaysOnChecklist, alwaysOnItem), decodedSessions)
        assertTrue(decodedSessions[0].isAlwaysOn)
        assertEquals(0L, decodedSessions[0].endAtMillis)
        assertEquals(4, decodedSessions[0].dismissedUncheckedCount)
        assertTrue(decodedSessions[1].isAlwaysOn)
        assertEquals(0L, decodedSessions[1].endAtMillis)

        // 2. ChecklistTransferCodec and AppBackupCodec preserve KIND_LIVE_UPDATE (always-on + finite)
        val checklist = ChecklistEntity(id = 1L, name = "每日檢查", sortOrder = 0)
        val item = CheckItemEntity(id = 10L, checklistId = 1L, label = "鑰匙", isChecked = false, sortOrder = 0)
        val alwaysOnChecklistSchedule = ReminderEntity(
            id = 200L,
            checklistId = 1L,
            itemId = null,
            hour = 0,
            minute = 0,
            repeatDaysBitmask = 0,
            onlyIfUnchecked = true,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = null,
            liveIconEmoji = "icon:luggage",
        )
        val finiteItemSchedule = ReminderEntity(
            id = 201L,
            checklistId = 1L,
            itemId = 10L,
            hour = 8,
            minute = 0,
            repeatDaysBitmask = ReminderFormatter.WEEKDAYS_MASK,
            onlyIfUnchecked = true,
            isEnabled = true,
            scheduleKind = "LIVE_UPDATE",
            liveUpdateEnabled = true,
            windowEndMinuteOfDay = 600,
            liveIconEmoji = "text:帶藥",
        )

        val backupJson = AppBackupCodec.buildAppBackupJson(
            preferences = AppBackupPreferences(
                isDarkMode = true,
                useDynamicColor = false,
                appLanguage = AppLanguage.ZH_HANT,
            ),
            globalTags = emptyList(),
            checklists = listOf(checklist),
            allItems = listOf(item),
            allReminders = listOf(alwaysOnChecklistSchedule, finiteItemSchedule),
            checklistTagPools = emptyMap(),
            checklistDisplayConfigs = emptyMap(),
            exportedAtMillis = 1_765_000_000_000L,
        )
        val parsedBackup = AppBackupCodec.parseAppBackupJson(backupJson) as AppBackupParseResult.Success
        val backupRems = parsedBackup.payload.checklists.single().reminders
        assertEquals(2, backupRems.size)
        assertEquals("LIVE_UPDATE", backupRems[0].scheduleKind)
        assertTrue(backupRems[0].liveUpdateEnabled)
        assertNull(backupRems[0].windowEndMinuteOfDay)
        assertEquals("icon:luggage", backupRems[0].liveIconEmoji)
        assertEquals("LIVE_UPDATE", backupRems[1].scheduleKind)
        assertTrue(backupRems[1].liveUpdateEnabled)
        assertEquals(600, backupRems[1].windowEndMinuteOfDay)
        assertEquals("text:帶藥", backupRems[1].liveIconEmoji)

        val transferJson = ChecklistTransferCodec.buildFullChecklistJson(
            checklist = checklist,
            allItems = listOf(item),
            checklistTags = emptyList(),
            globalTagPool = emptyList(),
            reminders = listOf(alwaysOnChecklistSchedule, finiteItemSchedule),
            exportedAtMillis = 1_765_000_000_000L,
        )
        val parsedTransfer = ChecklistTransferCodec.parseClipboardPayload(transferJson) as ClipboardImportPayload.FullChecklistJson
        val transferRems = parsedTransfer.payload.reminders
        assertEquals(2, transferRems.size)
        assertEquals("LIVE_UPDATE", transferRems[0].scheduleKind)
        assertTrue(transferRems[0].liveUpdateEnabled)
        assertNull(transferRems[0].windowEndMinuteOfDay)
        assertEquals("icon:luggage", transferRems[0].liveIconEmoji)
        assertEquals("LIVE_UPDATE", transferRems[1].scheduleKind)
        assertTrue(transferRems[1].liveUpdateEnabled)
        assertEquals(600, transferRems[1].windowEndMinuteOfDay)
        assertEquals("text:帶藥", transferRems[1].liveIconEmoji)
    }
}
