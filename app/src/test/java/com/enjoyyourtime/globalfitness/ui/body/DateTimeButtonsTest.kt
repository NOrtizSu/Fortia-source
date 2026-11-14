package com.enjoyyourtime.globalfitness.ui.body

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DateTimeButtonsTest {
    @Test
    fun bothFitSideBySide() {
        // Normal font: date about 150 dp, time about 90 dp, 8 dp apart in a 272 dp wide dialog.
        assertTrue(fitsSideBySide(first = 150, second = 90, gap = 8, max = 272))
        assertTrue(fitsSideBySide(first = 174, second = 90, gap = 8, max = 272))
    }

    @Test
    fun tooWideStacks() {
        // Font scale 2.0: the date alone is about 232 dp, the time 114 dp.
        assertFalse(fitsSideBySide(first = 232, second = 114, gap = 8, max = 272))
        assertFalse(fitsSideBySide(first = 175, second = 90, gap = 8, max = 272))
    }

    @Test
    fun bothFittingOnlyWhenShrunkStack() {
        // Full size: 200 + 8 + 110 > 272. Shrunk labels would give 140 + 8 + 80, but only the full
        // widths decide.
        assertTrue(fitsSideBySide(first = 140, second = 80, gap = 8, max = 272))
        assertFalse(fitsSideBySide(first = 200, second = 110, gap = 8, max = 272))
    }
}
