package com.example.totalcheck.ui.main.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for UI-43 [TactileDrumWheel] modular shortest-delta math and
 * modular-equivalent haptic suppression (ADR-019).
 */
class TactileDrumWheelMathTest {

    @Test
    fun computeShortestModularDelta_handlesHourWrapAroundBoundaries() {
        assertEquals(1, computeShortestModularDelta(fromValue = 23, toValue = 0, rangeSize = 24))
        assertEquals(-1, computeShortestModularDelta(fromValue = 0, toValue = 23, rangeSize = 24))
        assertEquals(4, computeShortestModularDelta(fromValue = 22, toValue = 2, rangeSize = 24))
        assertEquals(-4, computeShortestModularDelta(fromValue = 2, toValue = 22, rangeSize = 24))
        assertEquals(0, computeShortestModularDelta(fromValue = 9, toValue = 9, rangeSize = 24))
        assertEquals(12, computeShortestModularDelta(fromValue = 0, toValue = 12, rangeSize = 24))
    }

    @Test
    fun computeShortestModularDelta_handlesMinuteWrapAroundNegativeAndInvalidRange() {
        assertEquals(4, computeShortestModularDelta(fromValue = 58, toValue = 2, rangeSize = 60))
        assertEquals(-4, computeShortestModularDelta(fromValue = 2, toValue = 58, rangeSize = 60))
        assertEquals(15, computeShortestModularDelta(fromValue = 15, toValue = 30, rangeSize = 60))
        assertEquals(-15, computeShortestModularDelta(fromValue = 30, toValue = 15, rangeSize = 60))
        // Unnormalized negative or >rangeSize inputs still resolve to shortest delta
        assertEquals(1, computeShortestModularDelta(fromValue = -1, toValue = 60, rangeSize = 60))
        assertEquals(-2, computeShortestModularDelta(fromValue = 61, toValue = 59, rangeSize = 60))
        // Invalid rangeSize returns 0 safely
        assertEquals(0, computeShortestModularDelta(fromValue = 1, toValue = 5, rangeSize = 0))
        assertEquals(0, computeShortestModularDelta(fromValue = 1, toValue = 5, rangeSize = -24))
    }

    @Test
    fun shouldEmitWheelTickHaptic_suppressesModularEquivalentJumpsAndSameTick() {
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 60, currentTickInt = 0, rangeSize = 60, requiredStep = 1))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = -1, currentTickInt = 59, rangeSize = 60, requiredStep = 1))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 73, currentTickInt = 13, rangeSize = 60, requiredStep = 1))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = -60, currentTickInt = 60, rangeSize = 60, requiredStep = 5))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 24, currentTickInt = 0, rangeSize = 24, requiredStep = 1))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 7, currentTickInt = 7, rangeSize = 24, requiredStep = 1))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 1, currentTickInt = 2, rangeSize = 0, requiredStep = 1))
    }

    @Test
    fun shouldEmitWheelTickHaptic_enforces1xAnd5xDualSpeedStepThresholds() {
        // 1x mode: single adjacent step emits haptic in both directions
        assertTrue(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 11, rangeSize = 60, requiredStep = 1))
        assertTrue(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 9, rangeSize = 60, requiredStep = 1))
        // 5x fast-step mode: suppresses deltas 1..4 and emits at >= 5
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 11, rangeSize = 60, requiredStep = 5))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 14, rangeSize = 60, requiredStep = 5))
        assertFalse(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 6, rangeSize = 60, requiredStep = 5))
        assertTrue(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 15, rangeSize = 60, requiredStep = 5))
        assertTrue(shouldEmitWheelTickHaptic(lastVibratedTick = 10, currentTickInt = 5, rangeSize = 60, requiredStep = 5))
    }
}
