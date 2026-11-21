package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.parser.ChecklistTextParser
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
