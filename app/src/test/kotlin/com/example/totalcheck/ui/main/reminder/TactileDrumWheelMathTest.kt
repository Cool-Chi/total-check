package com.example.totalcheck.ui.main.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for UI-43 [TactileDrumWheel] modular shortest-delta math,
 * modular-equivalent haptic suppression, and live integer-tick sync (ADR-019).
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

    @Test
    fun resolveLiveSyncedWheelValue_syncsCrossedModularTicksDuringDragAndFling() {
        // Adjacent integer crossings on 24h and 60m wheels
        assertEquals(
            11,
            resolveLiveSyncedWheelValue(
                currentTickInt = 11,
                rangeSize = 24,
                lastSyncedValue = 10,
                isDraggingOrFlinging = true,
            ),
        )
        assertEquals(
            9,
            resolveLiveSyncedWheelValue(
                currentTickInt = 9,
                rangeSize = 60,
                lastSyncedValue = 10,
                isDraggingOrFlinging = true,
            ),
        )
        // Positive and negative wrap-around boundaries
        assertEquals(
            0,
            resolveLiveSyncedWheelValue(
                currentTickInt = 24,
                rangeSize = 24,
                lastSyncedValue = 23,
                isDraggingOrFlinging = true,
            ),
        )
        assertEquals(
            23,
            resolveLiveSyncedWheelValue(
                currentTickInt = -1,
                rangeSize = 24,
                lastSyncedValue = 0,
                isDraggingOrFlinging = true,
            ),
        )
        assertEquals(
            59,
            resolveLiveSyncedWheelValue(
                currentTickInt = -1,
                rangeSize = 60,
                lastSyncedValue = 0,
                isDraggingOrFlinging = true,
            ),
        )
        assertEquals(
            1,
            resolveLiveSyncedWheelValue(
                currentTickInt = 61,
                rangeSize = 60,
                lastSyncedValue = 0,
                isDraggingOrFlinging = true,
            ),
        )
        // Same value and modular-equivalent normalization jumps emit null
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = 10,
                rangeSize = 60,
                lastSyncedValue = 10,
                isDraggingOrFlinging = true,
            ),
        )
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = 60,
                rangeSize = 60,
                lastSyncedValue = 0,
                isDraggingOrFlinging = true,
            ),
        )
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = -1,
                rangeSize = 60,
                lastSyncedValue = 59,
                isDraggingOrFlinging = true,
            ),
        )
    }

    @Test
    fun resolveLiveSyncedWheelValue_ignoresProgrammaticUpdatesAndInvalidRange() {
        // External quick-add / direct-input animation must not emit intermediate values
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = 14,
                rangeSize = 24,
                lastSyncedValue = 10,
                isDraggingOrFlinging = false,
            ),
        )
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = 35,
                rangeSize = 60,
                lastSyncedValue = 20,
                isDraggingOrFlinging = false,
            ),
        )
        // Non-positive rangeSize safely returns null
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = 5,
                rangeSize = 0,
                lastSyncedValue = 0,
                isDraggingOrFlinging = true,
            ),
        )
        assertNull(
            resolveLiveSyncedWheelValue(
                currentTickInt = 5,
                rangeSize = -60,
                lastSyncedValue = 0,
                isDraggingOrFlinging = true,
            ),
        )
    }

    @Test
    fun reminderLiveWheelTimeRef_initializesAndNormalizesAllTimeSlots() {
        val ref = ReminderLiveWheelTimeRef(
            remHour = 8,
            remMinute = 30,
            arHour = 24,
            arMinute = -1,
            windowEndHour = 25,
            windowEndMinute = 65,
        )

        assertEquals(8 to 30, ref.readStartTime(isAutoRestoreMode = false))
        assertEquals(0 to 59, ref.readStartTime(isAutoRestoreMode = true))
        assertEquals(1 to 5, ref.readWindowEndTime())
    }

    @Test
    fun reminderLiveWheelTimeRef_liveTicksUpdateActiveTabAndWindowEndIndependently() {
        val ref = ReminderLiveWheelTimeRef(
            remHour = 9,
            remMinute = 15,
            arHour = 7,
            arMinute = 0,
            windowEndHour = 10,
            windowEndMinute = 15,
        )

        // Mid-fling live ticks on reminder start wheels update immediately for confirm readout
        ref.updateStartHour(isAutoRestoreMode = false, hour = 14)
        ref.updateStartMinute(isAutoRestoreMode = false, minute = 42)
        assertEquals(14 to 42, ref.readStartTime(isAutoRestoreMode = false))
        assertEquals(7 to 0, ref.readStartTime(isAutoRestoreMode = true))
        assertEquals(10 to 15, ref.readWindowEndTime())

        // Auto-restore tab wheels update independently without mutating reminder start time
        ref.updateStartHour(isAutoRestoreMode = true, hour = 23)
        ref.updateStartMinute(isAutoRestoreMode = true, minute = 55)
        assertEquals(23 to 55, ref.readStartTime(isAutoRestoreMode = true))
        assertEquals(14 to 42, ref.readStartTime(isAutoRestoreMode = false))

        // Live window end wheels update independently with modular wrap safety
        ref.updateWindowEndHour(hour = -1)
        ref.updateWindowEndMinute(minute = 60)
        assertEquals(23 to 0, ref.readWindowEndTime())
        assertEquals(14 to 42, ref.readStartTime(isAutoRestoreMode = false))
    }

    @Test
    fun reminderLiveWheelTimeRef_externalSyncOverridesPreviousLiveTicksForSaveReadout() {
        val ref = ReminderLiveWheelTimeRef(
            remHour = 8,
            remMinute = 0,
            arHour = 6,
            arMinute = 30,
            windowEndHour = 9,
            windowEndMinute = 0,
        )

        // Simulate user flinging wheels before tapping quick-add / direct-input commit
        ref.updateStartHour(isAutoRestoreMode = false, hour = 11)
        ref.updateStartMinute(isAutoRestoreMode = false, minute = 27)
        assertEquals(11 to 27, ref.readStartTime(isAutoRestoreMode = false))

        // External sync (e.g. +15m chip, Now, or 4-digit direct input) overwrites Ref cleanly
        ref.syncStartTime(isAutoRestoreMode = false, hour = 12, minute = 0)
        ref.syncWindowEndTime(hour = 13, minute = 30)
        assertEquals(12 to 0, ref.readStartTime(isAutoRestoreMode = false))
        assertEquals(13 to 30, ref.readWindowEndTime())

        // Auto-restore external sync does not alter reminder tab or end window
        ref.syncStartTime(isAutoRestoreMode = true, hour = 5, minute = 15)
        assertEquals(5 to 15, ref.readStartTime(isAutoRestoreMode = true))
        assertEquals(12 to 0, ref.readStartTime(isAutoRestoreMode = false))
        assertEquals(13 to 30, ref.readWindowEndTime())
    }

    @Test
    fun wheelFlingPhysicsConstants_matchTunedZeroLockSpecLiterals() {
        assertEquals(0.9f, WHEEL_FLING_MIN_VELOCITY_TICKS, 0.0001f)
        assertEquals(1.2f, WHEEL_DECAY_FRICTION_NORMAL, 0.0001f)
        assertEquals(0.9f, WHEEL_DECAY_FRICTION_FAST, 0.0001f)
        assertEquals(0.8f, WHEEL_DECAY_ABS_VELOCITY_THRESHOLD, 0.0001f)
        assertEquals(18L, HAPTIC_DEBOUNCE_MS)
        assertTrue(WHEEL_DECAY_ABS_VELOCITY_THRESHOLD < WHEEL_FLING_MIN_VELOCITY_TICKS)
    }

    @Test
    fun resolveWheelDecayFrictionMultiplier_returnsTunedNormalAndFastValues() {
        assertEquals(1.2f, resolveWheelDecayFrictionMultiplier(isFastFling = false), 0.0001f)
        assertEquals(0.9f, resolveWheelDecayFrictionMultiplier(isFastFling = true), 0.0001f)
    }

    @Test
    fun shouldRunWheelFlingDecay_enforcesLoweredThresholdSymmetrically() {
        assertFalse(shouldRunWheelFlingDecay(0f))
        assertFalse(shouldRunWheelFlingDecay(0.5f))
        assertFalse(shouldRunWheelFlingDecay(0.9f))
        assertFalse(shouldRunWheelFlingDecay(-0.9f))

        assertTrue(shouldRunWheelFlingDecay(0.91f))
        assertTrue(shouldRunWheelFlingDecay(-0.91f))
        assertTrue(shouldRunWheelFlingDecay(2.78f))
        assertTrue(shouldRunWheelFlingDecay(-15.0f))
    }

    @Test
    fun estimateWheelDecayTravelTicks_producesNaturalMultiTickCoastWithoutOverdamping() {
        // Below minimum threshold produces zero decay coast
        assertEquals(0f, estimateWheelDecayTravelTicks(0.85f, isFastFling = false), 0.0001f)
        assertEquals(0f, estimateWheelDecayTravelTicks(-0.9f, isFastFling = true), 0.0001f)

        // Light flick (~300 px/s @ 3x -> 2.78 ticks/s) coasts > 0.5 ticks to advance 1 tick smoothly
        val lightTravel = estimateWheelDecayTravelTicks(2.78f, isFastFling = false)
        assertEquals(0.5516f, lightTravel, 0.001f)
        assertTrue(lightTravel > 0.5f)

        // Typical one-hand flick (~600 px/s @ 3x -> 5.56 ticks/s) coasts > 1.0 ticks symmetrically
        val mediumTravel = estimateWheelDecayTravelTicks(5.56f, isFastFling = false)
        assertEquals(1.1032f, mediumTravel, 0.001f)
        assertEquals(mediumTravel, estimateWheelDecayTravelTicks(-5.56f, isFastFling = false), 0.0001f)

        // Brisk flick (~1500 px/s @ 3x -> 13.89 ticks/s) coasts ~2.76 ticks
        assertEquals(2.7560f, estimateWheelDecayTravelTicks(13.89f, isFastFling = false), 0.001f)

        // Fast 5x fling (30.0 ticks/s) uses lower 0.9f friction multiplier (~7.94 ticks)
        assertEquals(7.9365f, estimateWheelDecayTravelTicks(30.0f, isFastFling = true), 0.001f)
    }
}
