package com.enjoyyourtime.globalfitness

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashHoldTest {
    private val created = 10_000L

    @Test
    fun staysWhileTheDataLoads() {
        assertTrue(SplashHold.keep(loaded = false, failed = false, nowMs = created, createdAtMs = created))
        assertTrue(SplashHold.keep(loaded = false, failed = false, nowMs = created + SplashHold.MAX_MS - 1, createdAtMs = created))
    }

    @Test
    fun goesOnceLoadedOrFailed() {
        assertFalse(SplashHold.keep(loaded = true, failed = false, nowMs = created + 10, createdAtMs = created))
        assertFalse(SplashHold.keep(loaded = false, failed = true, nowMs = created + 10, createdAtMs = created))
    }

    @Test
    fun aRecreatedActivityKeepsTheCapOfTheLaunch() {
        var now = created
        // The view model's timer, shared by the first activity and the one recreated by a rotation.
        val timer = SplashTimer { now }
        now = created + 1_500
        assertTrue(timer.keep(loaded = false, failed = false))
        // Rotated here: the new activity reads the same timer, so the cap still ends 2 s after the launch.
        now = created + SplashHold.MAX_MS
        assertFalse(timer.keep(loaded = false, failed = false))
    }

    @Test
    fun aSlowLoadNeverHoldsItLongerThanTheCap() {
        assertFalse(SplashHold.keep(loaded = false, failed = false, nowMs = created + SplashHold.MAX_MS, createdAtMs = created))
        assertFalse(SplashHold.keep(loaded = false, failed = false, nowMs = created + 60_000, createdAtMs = created))
    }
}
