package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 純 JVM 單元測試: 驗證超級島原生 RemoteViews 展開態卡片狀態契約,
 * 單項目與清單副標格式 100% 對齊且不含字元進度條, 臨期 +30 分顯示條件,
 * 剩餘 <= 1 項收合下半部, 以及既有降級格式化與圖示幾何數學 (全採規格字面值斷言, 遵守 ADR-016 / ADR-017).
 */
class HyperIslandLayoutAndIconMathTest {

    @Test
    fun formatHyperIslandCardSubtitleParts_alignsSingleItemAndChecklistWithoutCharProgressBars() {
        val singleItem = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = false,
            checklistTitle = "帶護照",
            previewItemTitle = null,
            itemSubtitle = "隨身包",
            checkedStatusLabel = "",
            untilCompactText = "至 22:30",
        )
        val checklist = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = false,
            isPendingCloseUndo = false,
            checklistTitle = "隨身包",
            previewItemTitle = "帶護照",
            itemSubtitle = null,
            checkedStatusLabel = "",
            untilCompactText = "至 22:30",
        )

        assertEquals("隨身包", singleItem.prefix)
        assertEquals(" · 至 22:30", singleItem.timeTail)
        assertEquals("隨身包 · 至 22:30", singleItem.combinedText)

        assertEquals("隨身包", checklist.prefix)
        assertEquals(" · 至 22:30", checklist.timeTail)
        assertEquals("隨身包 · 至 22:30", checklist.combinedText)
        assertEquals(singleItem, checklist)
        assertFalse(checklist.combinedText.contains('▓'))
        assertFalse(checklist.combinedText.contains('░'))
        assertFalse(checklist.combinedText.contains('●'))
        assertFalse(checklist.combinedText.contains('○'))

        val singleItemUndo = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = true,
            checklistTitle = "帶護照",
            previewItemTitle = null,
            itemSubtitle = "隨身包",
            checkedStatusLabel = "已備",
            untilCompactText = "至 22:30",
        )
        assertEquals("已備", singleItemUndo.prefix)
        assertEquals(" · 至 22:30", singleItemUndo.timeTail)
        assertEquals("已備 · 至 22:30", singleItemUndo.combinedText)

        val longTitle = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = false,
            isPendingCloseUndo = false,
            checklistTitle = "每週出差行李打包清單",
            previewItemTitle = "快充頭",
            itemSubtitle = null,
            checkedStatusLabel = "",
            untilCompactText = "至 22:30",
        )
        assertEquals("每週出差行李打…", longTitle.prefix)
        assertEquals(" · 至 22:30", longTitle.timeTail)
        assertEquals("每週出差行李打… · 至 22:30", longTitle.combinedText)

        val noPrefixSingle = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = false,
            checklistTitle = "帶護照",
            previewItemTitle = null,
            itemSubtitle = "   ",
            checkedStatusLabel = "",
            untilCompactText = "Until 22:30",
        )
        assertNull(noPrefixSingle.prefix)
        assertEquals("Until 22:30", noPrefixSingle.timeTail)
        assertEquals("Until 22:30", noPrefixSingle.combinedText)

        val checklistSameTitle = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = false,
            isPendingCloseUndo = false,
            checklistTitle = "隨身包",
            previewItemTitle = "隨身包",
            itemSubtitle = null,
            checkedStatusLabel = "",
            untilCompactText = "至 22:30",
        )
        assertNull(checklistSameTitle.prefix)
        assertEquals("至 22:30", checklistSameTitle.timeTail)
        assertEquals("至 22:30", checklistSameTitle.combinedText)
    }

    @Test
    fun resolveCardUiState_singleItemNormalExpiringAndUndo_collapsesNavRowAndTogglesExtend() {
        val subtitle = LiveSessionSurfaceHelper.HyperIslandCardSubtitleParts(
            prefix = "隨身包",
            timeTail = " · 至 22:30",
        )
        val normalSnapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = 42L,
            title = "攜帶護照與登機證",
            subtitle = "隨身包",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_000_000L,
            endAtMillis = 5_000_000L,
            remainingMinutes = 45L,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
        )
        val normal = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = normalSnapshot,
            subtitleParts = subtitle,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = false,
            hasNextAction = false,
        )
        assertEquals("攜帶護照與登機證", normal.title)
        assertEquals("隨身包 · 至 22:30", normal.subtitleCombined)
        assertTrue(normal.showPrimaryButton)
        assertEquals("已備", normal.primaryButtonLabel)
        assertFalse(normal.showExtendButton)
        assertNull(normal.extendButtonLabel)
        assertFalse(normal.showNavigationRow)
        assertEquals(0, normal.locatorRemainingCount)

        val expiring = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = normalSnapshot.copy(remainingMinutes = 18L, isExpiringSoon = true),
            subtitleParts = subtitle,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = false,
            hasNextAction = false,
        )
        assertTrue(expiring.showPrimaryButton)
        assertEquals("已備", expiring.primaryButtonLabel)
        assertTrue(expiring.showExtendButton)
        assertEquals("+30 分", expiring.extendButtonLabel)
        assertFalse(expiring.showNavigationRow)

        val undoSubtitle = LiveSessionSurfaceHelper.HyperIslandCardSubtitleParts(
            prefix = "已備",
            timeTail = " · 至 22:30",
        )
        val undoExpiring = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = normalSnapshot.copy(
                remainingMinutes = 10L,
                isExpiringSoon = true,
                isPendingCloseUndo = true,
            ),
            subtitleParts = undoSubtitle,
            primaryLabel = "復原",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = false,
            hasNextAction = false,
        )
        assertTrue(undoExpiring.showPrimaryButton)
        assertEquals("復原", undoExpiring.primaryButtonLabel)
        assertFalse(undoExpiring.showExtendButton)
        assertNull(undoExpiring.extendButtonLabel)
        assertFalse(undoExpiring.showNavigationRow)
    }

    @Test
    fun resolveCardUiState_checklistMultiOneAndZeroRemaining_controlsNavRowAndPrimaryVisibility() {
        val subtitle = LiveSessionSurfaceHelper.HyperIslandCardSubtitleParts(
            prefix = "隨身包",
            timeTail = " · 至 22:30",
        )
        val multiRemaining = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "隨身包",
            checkedCount = 2,
            totalCount = 10,
            startAtMillis = 1_000_000L,
            endAtMillis = 5_000_000L,
            remainingMinutes = 50L,
            currentPreviewItemId = 105L,
            currentPreviewItemTitle = "行動電源",
            previewIndex = 4,
            uncheckedCount = 8,
            isExpiringSoon = false,
        )
        val normalMulti = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = multiRemaining,
            subtitleParts = subtitle,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = true,
            hasNextAction = true,
        )
        assertEquals("行動電源", normalMulti.title)
        assertEquals("隨身包 · 至 22:30", normalMulti.subtitleCombined)
        assertTrue(normalMulti.showPrimaryButton)
        assertEquals("已備", normalMulti.primaryButtonLabel)
        assertFalse(normalMulti.showExtendButton)
        assertTrue(normalMulti.showNavigationRow)
        assertEquals(8, normalMulti.locatorRemainingCount)
        assertEquals(4, normalMulti.locatorCurrentIndex)

        val expiringMulti = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = multiRemaining.copy(remainingMinutes = 20L, isExpiringSoon = true),
            subtitleParts = subtitle,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = true,
            hasNextAction = true,
        )
        assertTrue(expiringMulti.showPrimaryButton)
        assertTrue(expiringMulti.showExtendButton)
        assertEquals("+30 分", expiringMulti.extendButtonLabel)
        assertTrue(expiringMulti.showNavigationRow)

        val singleRemaining = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = multiRemaining.copy(
                checkedCount = 9,
                uncheckedCount = 1,
                previewIndex = 0,
            ),
            subtitleParts = subtitle,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = false,
            hasNextAction = false,
        )
        assertTrue(singleRemaining.showPrimaryButton)
        assertFalse(singleRemaining.showNavigationRow)
        assertEquals(0, singleRemaining.locatorRemainingCount)

        val allCompleted = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = multiRemaining.copy(
                checkedCount = 10,
                uncheckedCount = 0,
                currentPreviewItemId = null,
                currentPreviewItemTitle = null,
                nextUncheckedItemId = null,
                nextUncheckedItemTitle = null,
            ),
            subtitleParts = subtitle,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = false,
            hasNextAction = false,
        )
        assertEquals("隨身包", allCompleted.title)
        assertFalse(allCompleted.showPrimaryButton)
        assertNull(allCompleted.primaryButtonLabel)
        assertFalse(allCompleted.showNavigationRow)
    }

    @Test
    fun formatChecklistProgressLine_retainsLegacyFormatterContractForDowngradePaths() {
        assertEquals(
            "隨身包 · ▓▓▓░░ 3/5 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 3,
                totalCount = 5,
                previewIndex = 0,
                uncheckedCount = 2,
                stepIndicatorText = null,
                untilCompactText = "至 22:30",
                checklistTitle = "隨身包",
            ),
        )
        assertEquals(
            "隨身包 · ○●○○ 2/4 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.STEP_LOCATOR,
                checkedCount = 1,
                totalCount = 5,
                previewIndex = 1,
                uncheckedCount = 4,
                stepIndicatorText = "2/4",
                untilCompactText = "至 22:30",
                checklistTitle = "隨身包",
            ),
        )
        assertEquals(
            "每週出差行李打… · ▓▓▓░░ 3/5 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 3,
                totalCount = 5,
                previewIndex = 0,
                uncheckedCount = 2,
                stepIndicatorText = null,
                untilCompactText = "至 22:30",
                checklistTitle = "每週出差行李打包清單",
            ),
        )
        assertEquals(
            "隨身包 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 0,
                totalCount = 0,
                previewIndex = 0,
                uncheckedCount = 0,
                stepIndicatorText = null,
                untilCompactText = "至 22:30",
                checklistTitle = "隨身包",
            ),
        )
    }

    @Test
    fun computeVerticalCenteredBaselineY_nonEmptyAndEmptyBounds_followOpticalCenterFormula() {
        val baselineNonEmpty = EmojiIconRenderer.computeVerticalCenteredBaselineY(
            canvasHeightPx = 96f,
            boundsTop = -60,
            boundsBottom = 10,
            hasNonEmptyBounds = true,
            fontAscent = -72f,
            fontDescent = 20f,
        )
        assertEquals(73.0f, baselineNonEmpty, 0.001f)

        val baselineEmpty = EmojiIconRenderer.computeVerticalCenteredBaselineY(
            canvasHeightPx = 96f,
            boundsTop = 0,
            boundsBottom = 0,
            hasNonEmptyBounds = false,
            fontAscent = -68f,
            fontDescent = 16f,
        )
        assertEquals(74.0f, baselineEmpty, 0.001f)
    }

    @Test
    fun resolveItemCircleActionStyle_normalExpiringAndUndo_unifyToNeutralDarkGrayForPocCompatibility() {
        val accents = listOf(
            0xFF2563EB.toInt(),
            0xFFF59E0B.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF000000.toInt(),
        )
        val states = listOf(
            false to false,
            false to true,
            true to false,
            true to true,
        )

        for (accent in accents) {
            for ((isUndo, isExpiring) in states) {
                val style = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
                    accentArgb = accent,
                    isPendingCloseUndo = isUndo,
                    isExpiringSoon = isExpiring,
                )
                assertEquals("#00000000", style.actionBgColorHex)
                assertEquals(0xFF3E3E40.toInt(), style.circleFillArgb)
                assertEquals("#3E3E40", style.circleFillHex)
                assertEquals(0x59FFFFFF, style.circleBorderArgb)
                assertEquals(0xFFF2F4F7.toInt(), style.iconStrokeArgb)
            }
        }
    }

    @Test
    fun computeCircleBadgeGeometry_preservesNinePercentInsetAndCenteredUnclippedGlyphs() {
        val g96 = EmojiIconRenderer.computeCircleBadgeGeometry(96)

        assertEquals(48.0f, g96.centerPx, 0.001f)
        assertEquals(8.64f, g96.edgeInsetPx, 0.001f)
        assertEquals(39.36f, g96.outerRadiusPx, 0.001f)
        assertEquals(39.36f, g96.fillRadiusPx, 0.001f)
        assertEquals(3.36f, g96.borderStrokeWidthPx, 0.001f)
        assertEquals(37.68f, g96.borderStrokeRadiusPx, 0.001f)
        assertEquals(36.0f, g96.innerContentRadiusPx, 0.001f)
        assertEquals(8.64f, g96.glyphOriginPx, 0.001f)
        assertEquals(78.72f, g96.glyphSpanPx, 0.001f)
        assertEquals(8.6592f, g96.checkStrokeWidthPx, 0.001f)
        assertEquals(8.2656f, g96.undoStrokeWidthPx, 0.001f)
        assertEquals(39.36f, g96.borderStrokeRadiusPx + g96.borderStrokeWidthPx / 2f, 0.001f)
        assertTrue(g96.centerPx - g96.outerRadiusPx >= 8.63f)
        assertTrue(g96.centerPx + g96.outerRadiusPx <= 87.37f)

        val checkPoints = listOf(
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.25f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.53f),
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.43f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.71f),
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.76f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.33f),
        )
        for ((px, py) in checkPoints) {
            val radialExtent = hypot((px - 48.0f).toDouble(), (py - 48.0f).toDouble()).toFloat() +
                g96.checkStrokeWidthPx / 2f
            assertTrue(radialExtent < 36.0f)
        }
        val checkCenterX = (checkPoints.minOf { it.first } + checkPoints.maxOf { it.first }) / 2f
        val checkCenterY = (checkPoints.minOf { it.second } + checkPoints.maxOf { it.second }) / 2f
        assertTrue(abs(checkCenterX - 48.0f) <= 2.0f)
        assertTrue(abs(checkCenterY - 48.0f) <= 2.0f)

        val clampedSmall = EmojiIconRenderer.computeCircleBadgeGeometry(12)
        assertEquals(12.0f, clampedSmall.centerPx, 0.001f)
        assertEquals(2.16f, clampedSmall.edgeInsetPx, 0.001f)
        assertEquals(9.84f, clampedSmall.outerRadiusPx, 0.001f)
        assertEquals(1.0f, clampedSmall.borderStrokeWidthPx, 0.001f)

        val clampedLarge = EmojiIconRenderer.computeCircleBadgeGeometry(512)
        assertEquals(128.0f, clampedLarge.centerPx, 0.001f)
        assertEquals(23.04f, clampedLarge.edgeInsetPx, 0.001f)
        assertEquals(104.96f, clampedLarge.outerRadiusPx, 0.001f)
        assertEquals(8.96f, clampedLarge.borderStrokeWidthPx, 0.001f)
    }

    @Test
    fun alwaysOnLiveSession_formatsAlwaysOnSubtitleLocksColorAndHidesExtendButton() {
        // 1. Subtitle formatting with zh-Hant "常駐中" and en "Always on"
        val zhItemPending = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = false,
            checklistTitle = "帶護照",
            previewItemTitle = null,
            itemSubtitle = "隨身包",
            checkedStatusLabel = "",
            untilCompactText = "常駐中",
        )
        assertEquals("隨身包", zhItemPending.prefix)
        assertEquals(" · 常駐中", zhItemPending.timeTail)
        assertEquals("隨身包 · 常駐中", zhItemPending.combinedText)

        val enItemPending = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = false,
            checklistTitle = "Passport",
            previewItemTitle = null,
            itemSubtitle = "Carry-On",
            checkedStatusLabel = "",
            untilCompactText = "Always on",
        )
        assertEquals("Carry-On · Always on", enItemPending.combinedText)

        val zhItemUndo = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = true,
            checklistTitle = "帶護照",
            previewItemTitle = null,
            itemSubtitle = "隨身包",
            checkedStatusLabel = "已備",
            untilCompactText = "常駐中",
        )
        assertEquals("已備 · 常駐中", zhItemUndo.combinedText)

        val zhChecklist = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = false,
            isPendingCloseUndo = false,
            checklistTitle = "出門清單",
            previewItemTitle = "鑰匙",
            itemSubtitle = null,
            checkedStatusLabel = "",
            untilCompactText = "常駐中",
        )
        assertEquals("出門清單 · 常駐中", zhChecklist.combinedText)

        val noPrefixAlwaysOn = LiveSessionSurfaceHelper.formatHyperIslandCardSubtitleParts(
            isItemSession = true,
            isPendingCloseUndo = false,
            checklistTitle = "帶護照",
            previewItemTitle = null,
            itemSubtitle = "   ",
            checkedStatusLabel = "",
            untilCompactText = "常駐中",
        )
        assertNull(noPrefixAlwaysOn.prefix)
        assertEquals("常駐中", noPrefixAlwaysOn.combinedText)

        // 2. Always-on card UI state hides +30m even if isExpiringSoon was defensively true
        val alwaysOnItemSnapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = 42L,
            title = "吃維他命",
            subtitle = "每日清單",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_000_000L,
            endAtMillis = 0L,
            remainingMinutes = 0L,
            accentArgb = 0xFF38BDF8.toInt(),
            isExpiringSoon = true,
            isPendingCloseUndo = false,
            isAlwaysOn = true,
        )
        val alwaysOnUi = HyperIslandLiveRenderer.resolveCardUiState(
            snapshot = alwaysOnItemSnapshot,
            subtitleParts = zhItemPending,
            primaryLabel = "已備",
            hasPrimaryAction = true,
            extendLabel = "+30 分",
            hasExtendAction = true,
            hasPrevAction = false,
            hasNextAction = false,
        )
        assertTrue(alwaysOnUi.showPrimaryButton)
        assertFalse(alwaysOnUi.showExtendButton)
        assertNull(alwaysOnUi.extendButtonLabel)

        // 3. Always-on locks original accent color (never shifts to expiring amber) and skips expiring progress ring
        assertEquals(
            0xFF38BDF8.toInt(),
            HyperIslandLiveRenderer.resolveEffectiveAccentArgb(
                accentArgb = 0xFF38BDF8.toInt(),
                isExpiringSoon = true,
                isPendingCloseUndo = false,
                isAlwaysOn = true,
            ),
        )
        assertEquals(
            0xFF38BDF8.toInt(),
            HyperIslandLiveRenderer.resolveEffectiveButtonSeedArgb(
                accentArgb = 0xFF38BDF8.toInt(),
                isExpiringSoon = true,
                isPendingCloseUndo = false,
                isAlwaysOn = true,
            ),
        )
        assertEquals(0, HyperIslandLiveRenderer.resolveIslandProgressPercent(alwaysOnItemSnapshot))
        assertFalse(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(alwaysOnItemSnapshot))

        // Undo grace on always-on item still displays 100% completion ring
        val alwaysOnUndo = alwaysOnItemSnapshot.copy(isPendingCloseUndo = true)
        assertEquals(100, HyperIslandLiveRenderer.resolveIslandProgressPercent(alwaysOnUndo))
        assertTrue(HyperIslandLiveRenderer.shouldUseSmallIslandCircularProgress(alwaysOnUndo))
    }
}