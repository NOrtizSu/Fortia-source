package com.enjoyyourtime.globalfitness.ui.charts

import com.enjoyyourtime.globalfitness.domain.TimePoint
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class TrendSummaryTest {
    private val value = { v: Double -> String.format(Locale.ROOT, "%.2f kg", v) }
    private val change = { v: Double -> String.format(Locale.ROOT, "%+.2f kg", v) }
    private val date = { t: Long -> "day ${t / 1000}" }

    @Test
    fun firstLastChangeSpanAndRange() {
        val points = listOf(TimePoint(1_000, 74.0), TimePoint(2_000, 75.5), TimePoint(3_000, 71.0), TimePoint(4_000, 72.8))
        val args = trendSummaryArgs("Weight", points, value, change, date)
        assertArrayEquals(
            arrayOf<Any>("Weight", 4, "day 1", "day 4", "74.00 kg", "72.80 kg", "-1.20 kg", "71.00 kg", "75.50 kg"),
            args,
        )
    }

    @Test
    fun aSinglePointTellsItsValueAndDateOnly() {
        val one = listOf(TimePoint(5_000, 70.0))
        // No "from 70 kg to 70 kg, a change of ±0": the one-point text instead.
        assertNull(trendSummaryArgs("Weight", one, value, change, date))
        assertArrayEquals(arrayOf<Any>("Weight", "70.00 kg", "day 5"), trendSingleArgs("Weight", one, value, date))
    }

    @Test
    fun noPointsNoSummary() {
        assertNull(trendSummaryArgs("Weight", emptyList(), value, change, date))
        assertNull(trendSingleArgs("Weight", emptyList(), value, date))
        assertNull(trendSingleArgs("Weight", listOf(TimePoint(1, 1.0), TimePoint(2, 2.0)), value, date))
    }
}
