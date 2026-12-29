package com.example.totalcheck.data.liveupdate

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 單元與 Robolectric 測試: 驗證超級島 7 格滑動視窗純定位條之隱藏邊界, 完整顯示 (2..7),
 * 滑動視窗夾限與左右微點暗示旗標, 540 x 40 px 寬畫布幾何與無裁切繪製, 及深/淺配色常數
 * (全採規格字面值斷言, 遵守 ADR-016).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveLocatorBarRendererTest {

    @Test
    fun computeModel_remainingZeroOrOne_isHiddenWithEmptySlots() {
        val zero = LiveLocatorBarRenderer.computeModel(remainingCount = 0, currentIndex = 0)
        assertFalse(zero.visible)
        assertEquals(0, zero.remainingCount)
        assertEquals(0, zero.windowStart)
        assertEquals(0, zero.windowEndExclusive)
        assertEquals(-1, zero.activeLocalIndex)
        assertFalse(zero.hasLeadingMore)
        assertFalse(zero.hasTrailingMore)
        assertEquals(emptyList<LocatorSlotKind>(), zero.slots)

        val negative = LiveLocatorBarRenderer.computeModel(remainingCount = -3, currentIndex = 2)
        assertFalse(negative.visible)
        assertEquals(0, negative.remainingCount)
        assertEquals(emptyList<LocatorSlotKind>(), negative.slots)

        val one = LiveLocatorBarRenderer.computeModel(remainingCount = 1, currentIndex = 0)
        assertFalse(one.visible)
        assertEquals(1, one.remainingCount)
        assertEquals(0, one.windowStart)
        assertEquals(0, one.windowEndExclusive)
        assertEquals(-1, one.activeLocalIndex)
        assertFalse(one.hasLeadingMore)
        assertFalse(one.hasTrailingMore)
        assertEquals(emptyList<LocatorSlotKind>(), one.slots)
    }

    @Test
    fun computeModel_remainingTwoToSeven_rendersAllSlotsWithoutMicroDots() {
        val twoStart = LiveLocatorBarRenderer.computeModel(remainingCount = 2, currentIndex = 0)
        assertTrue(twoStart.visible)
        assertEquals(0, twoStart.windowStart)
        assertEquals(2, twoStart.windowEndExclusive)
        assertEquals(0, twoStart.activeLocalIndex)
        assertFalse(twoStart.hasLeadingMore)
        assertFalse(twoStart.hasTrailingMore)
        assertEquals(
            listOf(LocatorSlotKind.ACTIVE_CAPSULE, LocatorSlotKind.NORMAL_DOT),
            twoStart.slots,
        )

        val twoEnd = LiveLocatorBarRenderer.computeModel(remainingCount = 2, currentIndex = 1)
        assertEquals(1, twoEnd.activeLocalIndex)
        assertEquals(
            listOf(LocatorSlotKind.NORMAL_DOT, LocatorSlotKind.ACTIVE_CAPSULE),
            twoEnd.slots,
        )

        val fiveMid = LiveLocatorBarRenderer.computeModel(remainingCount = 5, currentIndex = 2)
        assertTrue(fiveMid.visible)
        assertEquals(0, fiveMid.windowStart)
        assertEquals(5, fiveMid.windowEndExclusive)
        assertEquals(2, fiveMid.activeLocalIndex)
        assertFalse(fiveMid.hasLeadingMore)
        assertFalse(fiveMid.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.ACTIVE_CAPSULE,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
            ),
            fiveMid.slots,
        )

        val sevenLast = LiveLocatorBarRenderer.computeModel(remainingCount = 7, currentIndex = 6)
        assertTrue(sevenLast.visible)
        assertEquals(0, sevenLast.windowStart)
        assertEquals(7, sevenLast.windowEndExclusive)
        assertEquals(6, sevenLast.activeLocalIndex)
        assertFalse(sevenLast.hasLeadingMore)
        assertFalse(sevenLast.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.ACTIVE_CAPSULE,
            ),
            sevenLast.slots,
        )
    }

    @Test
    fun computeModel_remainingEight_slidesSevenSlotWindowAndShrinksOuterMicroDot() {
        val atStart = LiveLocatorBarRenderer.computeModel(remainingCount = 8, currentIndex = 0)
        assertTrue(atStart.visible)
        assertEquals(0, atStart.windowStart)
        assertEquals(7, atStart.windowEndExclusive)
        assertEquals(0, atStart.activeLocalIndex)
        assertFalse(atStart.hasLeadingMore)
        assertTrue(atStart.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.ACTIVE_CAPSULE,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.MICRO_DOT,
            ),
            atStart.slots,
        )

        val atIndex3 = LiveLocatorBarRenderer.computeModel(remainingCount = 8, currentIndex = 3)
        assertEquals(0, atIndex3.windowStart)
        assertEquals(7, atIndex3.windowEndExclusive)
        assertEquals(3, atIndex3.activeLocalIndex)
        assertFalse(atIndex3.hasLeadingMore)
        assertTrue(atIndex3.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.ACTIVE_CAPSULE,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.MICRO_DOT,
            ),
            atIndex3.slots,
        )

        val atIndex4 = LiveLocatorBarRenderer.computeModel(remainingCount = 8, currentIndex = 4)
        assertEquals(1, atIndex4.windowStart)
        assertEquals(8, atIndex4.windowEndExclusive)
        assertEquals(3, atIndex4.activeLocalIndex)
        assertTrue(atIndex4.hasLeadingMore)
        assertFalse(atIndex4.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.MICRO_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.ACTIVE_CAPSULE,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
            ),
            atIndex4.slots,
        )

        val atEnd = LiveLocatorBarRenderer.computeModel(remainingCount = 8, currentIndex = 7)
        assertEquals(1, atEnd.windowStart)
        assertEquals(8, atEnd.windowEndExclusive)
        assertEquals(6, atEnd.activeLocalIndex)
        assertTrue(atEnd.hasLeadingMore)
        assertFalse(atEnd.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.MICRO_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.ACTIVE_CAPSULE,
            ),
            atEnd.slots,
        )
    }

    @Test
    fun computeModel_remainingFifteen_tracksStartMiddleEndAndClampsOutOfRangeIndex() {
        val start = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = 0)
        assertEquals(0, start.windowStart)
        assertEquals(7, start.windowEndExclusive)
        assertEquals(0, start.activeLocalIndex)
        assertFalse(start.hasLeadingMore)
        assertTrue(start.hasTrailingMore)
        assertEquals(LocatorSlotKind.ACTIVE_CAPSULE, start.slots[0])
        assertEquals(LocatorSlotKind.MICRO_DOT, start.slots[6])

        val middle = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = 7)
        assertEquals(4, middle.windowStart)
        assertEquals(11, middle.windowEndExclusive)
        assertEquals(3, middle.activeLocalIndex)
        assertTrue(middle.hasLeadingMore)
        assertTrue(middle.hasTrailingMore)
        assertEquals(
            listOf(
                LocatorSlotKind.MICRO_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.ACTIVE_CAPSULE,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.NORMAL_DOT,
                LocatorSlotKind.MICRO_DOT,
            ),
            middle.slots,
        )

        val nearEnd = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = 11)
        assertEquals(8, nearEnd.windowStart)
        assertEquals(15, nearEnd.windowEndExclusive)
        assertEquals(3, nearEnd.activeLocalIndex)
        assertTrue(nearEnd.hasLeadingMore)
        assertFalse(nearEnd.hasTrailingMore)
        assertEquals(LocatorSlotKind.MICRO_DOT, nearEnd.slots[0])
        assertEquals(LocatorSlotKind.NORMAL_DOT, nearEnd.slots[6])

        val end = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = 14)
        assertEquals(8, end.windowStart)
        assertEquals(15, end.windowEndExclusive)
        assertEquals(6, end.activeLocalIndex)
        assertTrue(end.hasLeadingMore)
        assertFalse(end.hasTrailingMore)
        assertEquals(LocatorSlotKind.MICRO_DOT, end.slots[0])
        assertEquals(LocatorSlotKind.ACTIVE_CAPSULE, end.slots[6])

        val clampedLow = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = -5)
        assertEquals(0, clampedLow.currentIndex)
        assertEquals(0, clampedLow.windowStart)
        assertEquals(0, clampedLow.activeLocalIndex)

        val clampedHigh = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = 99)
        assertEquals(14, clampedHigh.currentIndex)
        assertEquals(8, clampedHigh.windowStart)
        assertEquals(6, clampedHigh.activeLocalIndex)
    }

    @Test
    fun resolvePalette_usesUnifiedWhiteOnDarkAndHighContrastDarkOnLightWithoutAmberShift() {
        val dark = LiveLocatorBarRenderer.resolvePalette(isDarkSurface = true)
        assertEquals(0xFFFFFFFF.toInt(), dark.activeCapsuleArgb)
        assertEquals(0x4DFFFFFF, dark.inactiveDotArgb)

        val light = LiveLocatorBarRenderer.resolvePalette(isDarkSurface = false)
        assertEquals(0xFF1C1C1E.toInt(), light.activeCapsuleArgb)
        assertEquals(0x4D1C1C1E, light.inactiveDotArgb)

        assertEquals(0.6f, LiveLocatorBarRenderer.MICRO_DOT_RADIUS_RATIO, 0.0001f)
    }

    @Test
    fun computeLayout_default540By40Canvas_keepsSevenSlotWidthsWithin80To90PercentWithoutScaling() {
        assertEquals(540, LiveLocatorBarRenderer.DEFAULT_WIDTH_PX)
        assertEquals(40, LiveLocatorBarRenderer.DEFAULT_HEIGHT_PX)

        val sevenNoMicro = LiveLocatorBarRenderer.computeLayout(
            model = LiveLocatorBarRenderer.computeModel(remainingCount = 7, currentIndex = 3),
        )
        assertEquals(540, sevenNoMicro.canvasWidthPx)
        assertEquals(40, sevenNoMicro.canvasHeightPx)
        assertEquals(507.6f, sevenNoMicro.usableWidthPx, 0.01f)
        assertEquals(1.0f, sevenNoMicro.scale, 0.0001f)
        assertEquals(11.2f, sevenNoMicro.dotRadiusPx, 0.01f)
        assertEquals(6.72f, sevenNoMicro.microRadiusPx, 0.01f)
        assertEquals(80.64f, sevenNoMicro.capsuleWidthPx, 0.01f)
        assertEquals(22.4f, sevenNoMicro.capsuleHeightPx, 0.01f)
        assertEquals(40.32f, sevenNoMicro.gapPx, 0.01f)
        assertEquals(456.96f, sevenNoMicro.totalWidthPx, 0.02f)
        assertEquals(41.52f, sevenNoMicro.startXPx, 0.02f)
        assertEquals(498.48f, sevenNoMicro.endXPx, 0.02f)
        assertEquals(20.0f, sevenNoMicro.centerYPx, 0.01f)
        assertTrue(sevenNoMicro.totalWidthPx < sevenNoMicro.usableWidthPx)
        assertTrue(sevenNoMicro.centerYPx - sevenNoMicro.dotRadiusPx >= 8.7f)
        assertTrue(sevenNoMicro.centerYPx + sevenNoMicro.dotRadiusPx <= 31.3f)

        val eightSingleMicro = LiveLocatorBarRenderer.computeLayout(
            model = LiveLocatorBarRenderer.computeModel(remainingCount = 8, currentIndex = 0),
        )
        assertEquals(1.0f, eightSingleMicro.scale, 0.0001f)
        assertEquals(448.0f, eightSingleMicro.totalWidthPx, 0.02f)
        assertTrue(eightSingleMicro.startXPx >= 16.2f)
        assertTrue(eightSingleMicro.endXPx <= 523.8f)

        val fifteenBothMicro = LiveLocatorBarRenderer.computeLayout(
            model = LiveLocatorBarRenderer.computeModel(remainingCount = 15, currentIndex = 7),
        )
        assertEquals(1.0f, fifteenBothMicro.scale, 0.0001f)
        assertEquals(439.04f, fifteenBothMicro.totalWidthPx, 0.02f)
        assertTrue(fifteenBothMicro.startXPx >= 16.2f)
        assertTrue(fifteenBothMicro.endXPx <= 523.8f)
    }

    @Test
    fun renderToBitmap_wide540By40Canvas_rendersTwoToFifteenSlotsUnclippedWithMicroDots() {
        assertNull(LiveLocatorBarRenderer.renderToBitmap(remainingCount = 0, currentIndex = 0, isDarkSurface = true))
        assertNull(LiveLocatorBarRenderer.renderToBitmap(remainingCount = 1, currentIndex = 0, isDarkSurface = false))

        val cases = listOf(
            2 to 0,
            2 to 1,
            5 to 2,
            7 to 6,
            8 to 0,
            8 to 4,
            15 to 0,
            15 to 7,
            15 to 14,
        )
        for ((remainingCount, currentIndex) in cases) {
            val expectedSlotCount = remainingCount.coerceAtMost(7)
            for (isDarkSurface in listOf(true, false)) {
                val bitmap = LiveLocatorBarRenderer.renderToBitmap(
                    remainingCount = remainingCount,
                    currentIndex = currentIndex,
                    isDarkSurface = isDarkSurface,
                )
                assertNotNull("Expected bitmap for count=$remainingCount index=$currentIndex dark=$isDarkSurface", bitmap)
                assertEquals(540, bitmap!!.width)
                assertEquals(40, bitmap.height)
                assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
                assertOuterBorderTransparent(bitmap, "count=$remainingCount index=$currentIndex dark=$isDarkSurface")

                val runs = findVisibleRunsOnRow(bitmap, y = 20)
                assertEquals(
                    "Visible slot count mismatch for count=$remainingCount index=$currentIndex",
                    expectedSlotCount,
                    runs.size,
                )
                assertTrue("Leftmost slot out of safe inset", runs.first().first >= 16)
                assertTrue("Rightmost slot out of safe inset", runs.last().last <= 523)

                val expectedActiveRgb = if (isDarkSurface) 0xFFFFFF else 0x1C1C1E
                val activeRun = runs.maxBy { it.last - it.first + 1 }
                val activeCenterX = (activeRun.first + activeRun.last) / 2
                val activePixel = bitmap.getPixel(activeCenterX, 20)
                assertEquals(255, Color.alpha(activePixel))
                assertEquals(expectedActiveRgb, activePixel and 0x00FFFFFF)
            }
        }

        // Verify >7 sliding window middle state draws smaller leading and trailing micro dots
        val middleDark = requireNotNull(
            LiveLocatorBarRenderer.renderToBitmap(
                remainingCount = 15,
                currentIndex = 7,
                isDarkSurface = true,
            ),
        )
        val middleRuns = findVisibleRunsOnRow(middleDark, y = 20)
        assertEquals(7, middleRuns.size)
        val leadingMicroWidth = middleRuns[0].last - middleRuns[0].first + 1
        val normalDotWidth = middleRuns[1].last - middleRuns[1].first + 1
        val activeCapsuleWidth = middleRuns[3].last - middleRuns[3].first + 1
        val trailingMicroWidth = middleRuns[6].last - middleRuns[6].first + 1
        assertTrue("Leading micro dot ($leadingMicroWidth) must be smaller than normal dot ($normalDotWidth)", leadingMicroWidth < normalDotWidth)
        assertTrue("Trailing micro dot ($trailingMicroWidth) must be smaller than normal dot ($normalDotWidth)", trailingMicroWidth < normalDotWidth)
        assertTrue("Active capsule ($activeCapsuleWidth) must be wider than 3x normal dot ($normalDotWidth)", activeCapsuleWidth > normalDotWidth * 3)

        val leadingMicroHeight = measureVisibleHeightAtColumn(middleDark, (middleRuns[0].first + middleRuns[0].last) / 2)
        val normalDotHeight = measureVisibleHeightAtColumn(middleDark, (middleRuns[1].first + middleRuns[1].last) / 2)
        assertTrue("Leading micro height ($leadingMicroHeight) must be smaller than normal height ($normalDotHeight)", leadingMicroHeight < normalDotHeight)
    }

    private fun assertOuterBorderTransparent(bitmap: Bitmap, label: String) {
        for (x in 0 until bitmap.width) {
            assertEquals("Top edge clipped for $label at x=$x", Color.TRANSPARENT, bitmap.getPixel(x, 0))
            assertEquals(
                "Bottom edge clipped for $label at x=$x",
                Color.TRANSPARENT,
                bitmap.getPixel(x, bitmap.height - 1),
            )
        }
        for (y in 0 until bitmap.height) {
            assertEquals("Left edge clipped for $label at y=$y", Color.TRANSPARENT, bitmap.getPixel(0, y))
            assertEquals(
                "Right edge clipped for $label at y=$y",
                Color.TRANSPARENT,
                bitmap.getPixel(bitmap.width - 1, y),
            )
        }
    }

    private fun findVisibleRunsOnRow(bitmap: Bitmap, y: Int): List<IntRange> {
        val runs = ArrayList<IntRange>()
        var runStart = -1
        for (x in 0 until bitmap.width) {
            val isVisible = Color.alpha(bitmap.getPixel(x, y)) > 0
            if (isVisible && runStart < 0) {
                runStart = x
            } else if (!isVisible && runStart >= 0) {
                runs.add(runStart until x)
                runStart = -1
            }
        }
        if (runStart >= 0) {
            runs.add(runStart until bitmap.width)
        }
        return runs
    }

    private fun measureVisibleHeightAtColumn(bitmap: Bitmap, x: Int): Int {
        var minY = bitmap.height
        var maxY = -1
        for (y in 0 until bitmap.height) {
            if (Color.alpha(bitmap.getPixel(x, y)) > 0) {
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        return if (maxY >= minY) maxY - minY + 1 else 0
    }
}
