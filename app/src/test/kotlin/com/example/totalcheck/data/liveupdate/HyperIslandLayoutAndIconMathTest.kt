package com.example.totalcheck.data.liveupdate

import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 純 JVM 單元測試：驗證超級島清單展開態排版契約 (#1) 與單項目臨期縮小型加時小圓鈕契約 (#3)，
 * 所有預期值皆以規格字面值斷言（遵守 ADR-016 / ADR-017 與靜態分層守門）。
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
    fun resolveItemExtendCircleActionStyle_usesTransparentSystemBackgroundAndLightStroke() {
        val style = HyperIslandLiveRenderer.resolveItemExtendCircleActionStyle()

        assertEquals("#00000000", style.actionBgColorHex)
        assertEquals(0xFFF2F4F7.toInt(), style.iconStrokeArgb)
    }

    @Test
    fun resolveItemCircleActionStyle_primaryExpiringCheckButton_keepsNonTransparentAmberBackground() {
        val primaryStyle = HyperIslandLiveRenderer.resolveItemCircleActionStyle(
            accentArgb = 0xFF2563EB.toInt(),
            isPendingCloseUndo = false,
            isExpiringSoon = true,
        )

        assertNotEquals("#00000000", primaryStyle.actionBgColorHex)
        assertEquals(7, primaryStyle.actionBgColorHex.length)
        assertTrue(primaryStyle.actionBgColorHex.startsWith("#"))
        assertEquals(0xFFF2F4F7.toInt(), primaryStyle.iconStrokeArgb)
    }

    @Test
    fun computeExtend30mButtonGeometry_keepsCompactCircleRadiusAndInnerIconStrictlyInsideCircle() {
        val geometry = EmojiIconRenderer.computeExtend30mButtonGeometry(sizePx = 96)

        assertEquals(96.0f, geometry.canvasSizePx, 0.001f)
        assertEquals(48.0f, geometry.centerPx, 0.001f)
        assertEquals(32.64f, geometry.bgRadiusPx, 0.01f)

        val outerTransparentRatio =
            (geometry.canvasSizePx - geometry.bgRadiusPx * 2f) / geometry.canvasSizePx
        assertTrue(outerTransparentRatio >= 0.30f)

        val halfStroke = geometry.strokeWidthPx / 2f
        val clockCenterOffset = hypot(
            (geometry.clockCenterPx - geometry.centerPx).toDouble(),
            (geometry.clockCenterPx - geometry.centerPx).toDouble(),
        ).toFloat()
        val clockOuterReach = clockCenterOffset + geometry.clockRadiusPx + halfStroke
        assertTrue(clockOuterReach < geometry.bgRadiusPx)

        val plusRightTipDist = hypot(
            ((geometry.plusCenterPx + geometry.plusArmLengthPx) - geometry.centerPx).toDouble(),
            (geometry.plusCenterPx - geometry.centerPx).toDouble(),
        ).toFloat() + halfStroke
        val plusBottomTipDist = hypot(
            (geometry.plusCenterPx - geometry.centerPx).toDouble(),
            ((geometry.plusCenterPx + geometry.plusArmLengthPx) - geometry.centerPx).toDouble(),
        ).toFloat() + halfStroke
        assertTrue(plusRightTipDist < geometry.bgRadiusPx)
        assertTrue(plusBottomTipDist < geometry.bgRadiusPx)

        assertEquals(24.0f, EmojiIconRenderer.computeExtend30mButtonGeometry(sizePx = 8).canvasSizePx, 0.001f)
        assertEquals(256.0f, EmojiIconRenderer.computeExtend30mButtonGeometry(sizePx = 512).canvasSizePx, 0.001f)
    }
}
