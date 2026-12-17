package com.example.totalcheck.data.liveupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Pure JVM tests for [LiveUpdatePocTester] step cycling and isolated identifier invariants.
 */
class LiveUpdatePocTesterTest {

    @Test
    fun nextStep_cyclesThroughOneTwoThreeAndResetsOutOfRangeToOne() {
        assertEquals(1, LiveUpdatePocTester.nextStep(0))
        assertEquals(2, LiveUpdatePocTester.nextStep(1))
        assertEquals(3, LiveUpdatePocTester.nextStep(2))
        assertEquals(1, LiveUpdatePocTester.nextStep(3))
        assertEquals(1, LiveUpdatePocTester.nextStep(-5))
        assertEquals(1, LiveUpdatePocTester.nextStep(99))
    }

    @Test
    fun channelAndNotificationIds_areIsolatedFromProductionReminders() {
        assertEquals("totalcheck_live_poc_channel", LiveUpdatePocTester.CHANNEL_ID)
        assertEquals(0x200000F1, LiveUpdatePocTester.NOTIFICATION_ID_ANDROID_16)
        assertEquals(0x200000F2, LiveUpdatePocTester.NOTIFICATION_ID_HYPER_ISLAND)
        assertNotEquals(
            LiveUpdatePocTester.NOTIFICATION_ID_ANDROID_16,
            LiveUpdatePocTester.NOTIFICATION_ID_HYPER_ISLAND
        )
    }
}
