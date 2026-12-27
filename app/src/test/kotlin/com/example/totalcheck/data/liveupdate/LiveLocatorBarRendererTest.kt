package com.example.totalcheck.data.liveupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 純 JVM 單元測試: 驗證超級島 7 格滑動視窗純定位條之隱藏邊界, 完整顯示 (2..7),
 * 滑動視窗夾限與左右微點暗示旗標, 及深/淺配色常數 (全採規格字面值斷言, 遵守 ADR-016).
 */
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
}
