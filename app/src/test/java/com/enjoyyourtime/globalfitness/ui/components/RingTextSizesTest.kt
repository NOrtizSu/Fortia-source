package com.enjoyyourtime.globalfitness.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sizes in px at density 1 (px = dp): a 96 dp ring's text square is about 65 px. */
class RingTextSizesTest {
    private val box = 65f
    private val lineHeight = 1.15f

    /** titleMedium (16 sp) value and labelSmall (11 sp) unit, 9 sp unit minimum, at [scale]. */
    private fun sizes(valueChars: Int, unitChars: Int, scale: Float) = ringTextSizes(
        box = box,
        valueWidth = valueChars * 0.58f,
        valueMax = 16f * scale,
        valueMin = 16f,
        unitWidth = unitChars * 0.55f,
        unitMax = 11f * scale,
        unitMin = 9f * scale,
        lineHeight = lineHeight,
    )

    @Test
    fun atNormalSizeNothingShrinks() {
        assertEquals(RingTextSizes(16f, 11f), sizes(valueChars = 5, unitChars = 5, scale = 1f))
    }

    @Test
    fun aLongUnitNeverMakesTheValueSmallerThanAtFontScaleOne() {
        // "1 250" over "осталось" at font scale 2.0.
        val s = sizes(valueChars = 5, unitChars = 8, scale = 2f)
        assertTrue("value ${s.value}", s.value >= 16f)
        // The unit keeps its own minimum (and is cut with an ellipsis past it), not a third of the value.
        assertEquals(18f, s.unit, 1e-3f)
        assertTrue("two lines fit", (s.value + s.unit) * lineHeight <= box + 1e-3f)
    }

    @Test
    fun aLongValueIsNeverSmallerThanItsUnit() {
        // "12 345,6" over "kg" at font scale 2.0: the value is at its floor (16), the unit's floor is 18.
        val s = sizes(valueChars = 10, unitChars = 2, scale = 2f)
        assertEquals(16f, s.value, 1e-3f)
        assertTrue("unit ${s.unit} <= value ${s.value}", s.unit <= s.value)
        for (scale in listOf(0.85f, 1f, 1.3f, 1.5f, 2f)) for (v in 1..14) for (u in 1..12) {
            val t = sizes(valueChars = v, unitChars = u, scale = scale)
            assertTrue("$v/$u at $scale: unit ${t.unit} > value ${t.value}", t.unit <= t.value)
        }
    }

    @Test
    fun theValueGrowsWithTheFontScaleWhileItFits() {
        // "8:15" and "h" at font scale 1.5: both at their scaled sizes.
        val s = sizes(valueChars = 4, unitChars = 1, scale = 1.5f)
        assertEquals(24f, s.value, 1e-3f)
        assertEquals(16.5f, s.unit, 1e-3f)
    }

    @Test
    fun withoutAUnitTheValueAlone() {
        val s = ringTextSizes(box, valueWidth = 3 * 0.6f, valueMax = 44f, valueMin = 22f, unitWidth = 0f, unitMax = 22f, unitMin = 18f, lineHeight = lineHeight)
        assertEquals(0f, s.unit, 0f)
        assertEquals(65f / 1.8f, s.value, 1e-3f)
    }

    @Test
    fun aSmallFontScaleKeepsItsOwnSizes() {
        val s = sizes(valueChars = 3, unitChars = 3, scale = 0.85f)
        assertEquals(16f * 0.85f, s.value, 1e-3f)
        assertEquals(11f * 0.85f, s.unit, 1e-3f)
    }
}
