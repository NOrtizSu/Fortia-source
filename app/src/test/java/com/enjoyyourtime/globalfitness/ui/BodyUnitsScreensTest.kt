package com.enjoyyourtime.globalfitness.ui

import com.enjoyyourtime.globalfitness.data.Profile
import com.enjoyyourtime.globalfitness.data.ProfileDraft
import com.enjoyyourtime.globalfitness.data.Sex
import com.enjoyyourtime.globalfitness.domain.BodyUnitMath
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import com.enjoyyourtime.globalfitness.domain.Metric
import com.enjoyyourtime.globalfitness.domain.TimePoint
import com.enjoyyourtime.globalfitness.ui.body.shownPoints
import com.enjoyyourtime.globalfitness.ui.body.shownRange
import com.enjoyyourtime.globalfitness.ui.food.goalWeight
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The body chart's conversion, the food goal's weight and the profile's "nothing changed" check. */
class BodyUnitsScreensTest {
    @After
    fun metricAgain() {
        Fmt.bodyUnits = BodyUnits.METRIC
    }

    private val points = listOf(TimePoint(1L, 72.55), TimePoint(2L, 72.0))

    @Test
    fun theChartDrawsBodyMassesInPoundsAndTheRestAsStored() {
        Fmt.bodyUnits = BodyUnits.IMPERIAL
        val weight = shownPoints(points, Metric.WEIGHT)
        assertEquals(listOf(1L, 2L), weight.map { it.t })
        assertEquals(BodyUnitMath.lb(72.55), weight[0].v, 1e-12)
        assertEquals(158.733, weight[1].v, 1e-3)
        assertEquals(points, shownPoints(points, Metric.FAT_PERCENT))
        assertEquals(points, shownPoints(points, Metric.BMI))
        val band = shownRange(60.0..75.0, Metric.MUSCLE)
        assertEquals(132.277, band.start, 1e-3)
        assertEquals(165.347, band.endInclusive, 1e-3)
        assertEquals(1, Fmt.metricDecimals(Metric.WEIGHT))

        Fmt.bodyUnits = BodyUnits.METRIC
        assertEquals(points, shownPoints(points, Metric.WEIGHT))
        assertEquals(60.0..75.0, shownRange(60.0..75.0, Metric.MUSCLE))
        assertEquals(2, Fmt.metricDecimals(Metric.WEIGHT))
    }

    @Test
    fun theFoodGoalKeepsTheSavedWeightWhileItsFieldIsUnchanged() {
        val parsePounds = { s: String -> BodyUnitMath.parseMass(s, BodyUnits.IMPERIAL, Fmt::parseDecimal) }
        // 72.55 kg shows as "159.9" lb: unchanged, 72.55 exactly; retyped, what it says.
        assertEquals(72.55, goalWeight("159.9", "159.9", 72.55, parsePounds)!!, 0.0)
        assertEquals(72.575, goalWeight("160", "159.9", 72.55, parsePounds)!!, 0.0)
        assertNull(goalWeight("30", "159.9", 72.55, parsePounds))
        assertNull(goalWeight("", "", null, parsePounds))
    }

    @Test
    fun aProfileIsSavedOnlyWhenSomethingChanged() {
        val profile = Profile(1, "Ana", Sex.FEMALE, LocalDate.of(1990, 1, 1), 180.0, 72.55, 0, 0)
        val same = ProfileDraft("Ana", Sex.FEMALE, LocalDate.of(1990, 1, 1), 180.0, 72.55)
        assertTrue(profile.matches(same))
        assertFalse(profile.matches(same.copy(heightCm = 180.1)))
        assertFalse(profile.matches(same.copy(targetWeightKg = null)))
        assertFalse(profile.matches(same.copy(name = "Ana M")))
    }
}
