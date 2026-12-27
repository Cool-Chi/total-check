package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 純 JVM 單元測試: 驗證超級島清單展開態排版契約, 單項目臨期雙頂層動作順序契約
 * (actions[0] = PRIMARY_TOGGLE, actions[1] = EXTEND_30M) 與圓形動作鈕中性深灰底／邊框幾何色碼契約,
 * 所有預期值皆以規格字面值斷言 (遵守 ADR-016 / ADR-017 與靜態分層守門).
 */
class HyperIslandLayoutAndIconMathTest {

    @Test
    fun resolveChecklistBaseInfo_omitsSpecialTitleAndPreservesFullTitleAndContent() {
        val baseInfo = HyperIslandLiveRenderer.resolveChecklistBaseInfo(
            displayTitle = "行動電源與快充線",
            displayContent = "隨身包 · ▓▓▓░░ 3/5 · 至 22:30",
        )

        assertEquals("行動電源與快充線", baseInfo.title)
        assertNull(baseInfo.specialTitle)
        assertEquals("隨身包 · ▓▓▓░░ 3/5 · 至 22:30", baseInfo.content)
    }

    @Test
    fun formatChecklistProgressLine_withChecklistTitle_prependsCompactTitleInContinuousAndStepModes() {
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
    }

    @Test
    fun formatChecklistProgressLine_longChecklistTitle_truncatesToEightCharsWithEllipsis() {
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
            "出差必備物品清單 · ▓▓▓░░ 3/5 · 至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 3,
                totalCount = 5,
                previewIndex = 0,
                uncheckedCount = 2,
                stepIndicatorText = null,
                untilCompactText = "至 22:30",
                checklistTitle = "出差必備物品清單",
            ),
        )
    }

    @Test
    fun formatChecklistProgressLine_emptyChecklistWithTitle_preservesTitleAndUntilText() {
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
        assertEquals(
            "至 22:30",
            LiveChecklistVisualFormatter.formatChecklistProgressLine(
                style = LiveProgressBarStyle.CONTINUOUS,
                checkedCount = 0,
                totalCount = 0,
                previewIndex = 0,
                uncheckedCount = 0,
                stepIndicatorText = null,
                untilCompactText = "至 22:30",
                checklistTitle = "   ",
            ),
        )
    }

    @Test
    fun computeVerticalCenteredBaselineY_nonEmptyBounds_usesBoundsExactCenter() {
        val baseline = EmojiIconRenderer.computeVerticalCenteredBaselineY(
            canvasHeightPx = 96f,
            boundsTop = -60,
            boundsBottom = 10,
            hasNonEmptyBounds = true,
            fontAscent = -72f,
            fontDescent = 20f,
        )

        assertEquals(73.0f, baseline, 0.001f)
    }

    @Test
    fun computeVerticalCenteredBaselineY_emptyBounds_fallsBackToFontMetrics() {
        val baseline = EmojiIconRenderer.computeVerticalCenteredBaselineY(
            canvasHeightPx = 96f,
            boundsTop = 0,
            boundsBottom = 0,
            hasNonEmptyBounds = false,
            fontAscent = -68f,
            fontDescent = 16f,
        )

        assertEquals(74.0f, baseline, 0.001f)
    }

    @Test
    fun resolveItemExpiringExtendCapsuleColors_usesOpaqueNeutralSystemGrayAndPureWhiteText() {
        val colors = HyperIslandLiveRenderer.resolveItemExpiringExtendCapsuleColors()

        assertEquals("#3E3E40", colors.bgColor)
        assertEquals("#3E3E40", colors.bgColorDark)
        assertEquals("#FFFFFF", colors.titleColor)
        assertEquals("#FFFFFF", colors.titleColorDark)
        assertNotEquals("#4B5563", colors.bgColor)
        assertNotEquals("#4B5563", colors.bgColorDark)
        assertNotEquals("#2EFFFFFF", colors.bgColorDark)
    }

    @Test
    fun resolveSingleItemActionLayout_expiringItemUsesTwoTopLevelActionsAndZeroTextButtons() {
        val snapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = 42L,
            title = "攜帶護照與登機證",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_000_000L,
            endAtMillis = 2_800_000L,
            remainingMinutes = 18L,
            isExpiringSoon = true,
            isPendingCloseUndo = false,
        )

        val layout = HyperIslandLiveRenderer.resolveSingleItemActionLayout(
            snapshot = snapshot,
            hasPrimaryAction = true,
            hasExtendAction = true,
        )

        assertEquals(2, layout.topLevelActionCount)
        assertEquals(0, layout.textButtonCount)
        assertTrue(layout.showExtendCapsule)
        assertEquals(
            listOf(
                HyperIslandSingleItemActionSlot.PRIMARY_TOGGLE,
                HyperIslandSingleItemActionSlot.EXTEND_30M,
            ),
            layout.topLevelActionOrder,
        )
        val capsuleColors = layout.extendCapsuleColors
        assertNotNull(capsuleColors)
        assertEquals("#3E3E40", capsuleColors!!.bgColor)
        assertEquals("#3E3E40", capsuleColors.bgColorDark)
        assertEquals("#FFFFFF", capsuleColors.titleColor)
        assertEquals("#FFFFFF", capsuleColors.titleColorDark)

        val extendOnlyLayout = HyperIslandLiveRenderer.resolveSingleItemActionLayout(
            snapshot = snapshot,
            hasPrimaryAction = false,
            hasExtendAction = true,
        )
        assertEquals(1, extendOnlyLayout.topLevelActionCount)
        assertEquals(0, extendOnlyLayout.textButtonCount)
        assertTrue(extendOnlyLayout.showExtendCapsule)
        assertEquals(
            listOf(HyperIslandSingleItemActionSlot.EXTEND_30M),
            extendOnlyLayout.topLevelActionOrder,
        )
    }

    @Test
    fun resolveSingleItemActionLayout_nonExpiringUndoOrMissingExtend_usesSingleTopActionAndZeroTextButtons() {
        val nonExpiring = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = 42L,
            title = "攜帶護照與登機證",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_000_000L,
            endAtMillis = 5_000_000L,
            remainingMinutes = 45L,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
        )
        val nonExpiringLayout = HyperIslandLiveRenderer.resolveSingleItemActionLayout(
            snapshot = nonExpiring,
            hasPrimaryAction = true,
            hasExtendAction = true,
        )
        assertEquals(1, nonExpiringLayout.topLevelActionCount)
        assertEquals(0, nonExpiringLayout.textButtonCount)
        assertFalse(nonExpiringLayout.showExtendCapsule)
        assertNull(nonExpiringLayout.extendCapsuleColors)
        assertEquals(
            listOf(HyperIslandSingleItemActionSlot.PRIMARY_TOGGLE),
            nonExpiringLayout.topLevelActionOrder,
        )

        val undoExpiring = nonExpiring.copy(
            remainingMinutes = 10L,
            isExpiringSoon = true,
            isPendingCloseUndo = true,
        )
        val undoLayout = HyperIslandLiveRenderer.resolveSingleItemActionLayout(
            snapshot = undoExpiring,
            hasPrimaryAction = true,
            hasExtendAction = true,
        )
        assertEquals(1, undoLayout.topLevelActionCount)
        assertEquals(0, undoLayout.textButtonCount)
        assertFalse(undoLayout.showExtendCapsule)
        assertNull(undoLayout.extendCapsuleColors)
        assertEquals(
            listOf(HyperIslandSingleItemActionSlot.PRIMARY_TOGGLE),
            undoLayout.topLevelActionOrder,
        )

        val missingExtend = nonExpiring.copy(
            remainingMinutes = 10L,
            isExpiringSoon = true,
            isPendingCloseUndo = false,
        )
        val missingExtendLayout = HyperIslandLiveRenderer.resolveSingleItemActionLayout(
            snapshot = missingExtend,
            hasPrimaryAction = true,
            hasExtendAction = false,
        )
        assertEquals(1, missingExtendLayout.topLevelActionCount)
        assertEquals(0, missingExtendLayout.textButtonCount)
        assertFalse(missingExtendLayout.showExtendCapsule)
        assertNull(missingExtendLayout.extendCapsuleColors)
        assertEquals(
            listOf(HyperIslandSingleItemActionSlot.PRIMARY_TOGGLE),
            missingExtendLayout.topLevelActionOrder,
        )

        val noActionsLayout = HyperIslandLiveRenderer.resolveSingleItemActionLayout(
            snapshot = missingExtend,
            hasPrimaryAction = false,
            hasExtendAction = false,
        )
        assertEquals(0, noActionsLayout.topLevelActionCount)
        assertEquals(0, noActionsLayout.textButtonCount)
        assertFalse(noActionsLayout.showExtendCapsule)
        assertNull(noActionsLayout.extendCapsuleColors)
        assertEquals(emptyList<HyperIslandSingleItemActionSlot>(), noActionsLayout.topLevelActionOrder)
    }

    @Test
    fun resolveItemCircleActionStyle_normalExpiringAndUndo_unifyToNeutralDarkGrayRegardlessOfAccent() {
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

        val undoPoints = listOf(
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.293f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.285f),
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.293f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.453f),
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.461f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.453f),
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.47f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.38f),
            (g96.glyphOriginPx + g96.glyphSpanPx * 0.7115f) to (g96.glyphOriginPx + g96.glyphSpanPx * 0.6947f),
        )
        for ((px, py) in undoPoints) {
            val radialExtent = hypot((px - 48.0f).toDouble(), (py - 48.0f).toDouble()).toFloat() +
                g96.undoStrokeWidthPx / 2f
            assertTrue(radialExtent < 36.0f)
        }
        val undoCenterX = (undoPoints.minOf { it.first } + undoPoints.maxOf { it.first }) / 2f
        val undoCenterY = (undoPoints.minOf { it.second } + undoPoints.maxOf { it.second }) / 2f
        assertTrue(abs(undoCenterX - 48.0f) <= 2.0f)
        assertTrue(abs(undoCenterY - 48.0f) <= 2.0f)

        val clampedSmall = EmojiIconRenderer.computeCircleBadgeGeometry(12)
        assertEquals(12.0f, clampedSmall.centerPx, 0.001f)
        assertEquals(2.16f, clampedSmall.edgeInsetPx, 0.001f)
        assertEquals(9.84f, clampedSmall.outerRadiusPx, 0.001f)
        assertEquals(1.0f, clampedSmall.borderStrokeWidthPx, 0.001f)
        assertEquals(9.34f, clampedSmall.borderStrokeRadiusPx, 0.001f)
        assertEquals(8.84f, clampedSmall.innerContentRadiusPx, 0.001f)
        assertEquals(19.68f, clampedSmall.glyphSpanPx, 0.001f)
        assertTrue(clampedSmall.outerRadiusPx < clampedSmall.centerPx)

        val clampedLarge = EmojiIconRenderer.computeCircleBadgeGeometry(512)
        assertEquals(128.0f, clampedLarge.centerPx, 0.001f)
        assertEquals(23.04f, clampedLarge.edgeInsetPx, 0.001f)
        assertEquals(104.96f, clampedLarge.outerRadiusPx, 0.001f)
        assertEquals(8.96f, clampedLarge.borderStrokeWidthPx, 0.001f)
        assertEquals(100.48f, clampedLarge.borderStrokeRadiusPx, 0.001f)
        assertEquals(96.0f, clampedLarge.innerContentRadiusPx, 0.001f)
        assertEquals(209.92f, clampedLarge.glyphSpanPx, 0.001f)
    }
}