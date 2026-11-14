package com.enjoyyourtime.globalfitness.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the app's baseline profile (both tests) and start-up profile (the cold start only):
 * `:app:generateBaselineProfile`, see docs/play-release.md.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /** The first run is not part of either profile: the start-up profile is the start a user has every day. */
    @Before
    fun firstRun() = completeFirstRun()

    /** Cold start to Hoy. Also the start-up profile. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE_NAME, includeInStartupProfile = true) {
        startToToday()
    }

    /** The five sections and their main pages, after the start. Not part of the start-up profile. */
    @Test
    // The test ads load different code each time, so the profile rarely settles: stop after a few walks.
    fun mainJourneys() = rule.collect(packageName = PACKAGE_NAME, maxIterations = 6) {
        startToToday()
        mainJourneys()
    }
}
