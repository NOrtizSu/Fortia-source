package com.enjoyyourtime.globalfitness.ui.today

import org.junit.Assert.assertEquals
import org.junit.Test

/** How Hoy's three activity rings share the card ([ringLayout]); widths in dp (the function is unit-free). */
class RingLayoutTest {
    private val ring = 96
    private val allFit = listOf(true, true, true)

    @Test
    fun ringsAndShortLabelsKeepTheirNaturalWidths() {
        // 411 dp phone at 1.0: the card's inside is 339 dp.
        assertEquals(RingLayout.NATURAL, ringLayout(339, ring, listOf(96, 96, 96), allFit))
        // 360 dp phone at 1.0: three 96 dp rings fill the 288 dp exactly, as they always have.
        assertEquals(RingLayout.NATURAL, ringLayout(288, ring, listOf(96, 96, 96), allFit))
    }

    @Test
    fun aLongLabelAt360DpWrapsInsideItsThirdOnOneRow() {
        // "Пульс в покое" on one line is about 100 dp: wider than its ring, but its words fit 96 dp.
        assertEquals(RingLayout.THIRDS, ringLayout(288, ring, listOf(96, 96, 100), allFit))
        // Hindi "आराम की हृदय गति", about 110 dp on one line.
        assertEquals(RingLayout.THIRDS, ringLayout(288, ring, listOf(96, 96, 110), allFit))
    }

    @Test
    fun aCardAPixelOrTwoShortOfThreeRingsKeepsThemOnOneRow() {
        // 360 dp at 2.625 (945 px): the card comes out 755 px for three 252 px rings.
        assertEquals(RingLayout.NATURAL, ringLayout(755, 252, listOf(252, 252, 252), allFit))
        assertEquals(RingLayout.NATURAL, ringLayout(754, 252, listOf(252, 252, 252), allFit))
        // A label a little wider than its ring at that size: three columns, a third 1 px short of a ring.
        assertEquals(RingLayout.THIRDS, ringLayout(755, 252, listOf(252, 252, 270), allFit))
        // Clearly too narrow (320 dp at 2.625: 651 px): still wraps.
        assertEquals(RingLayout.WRAP, ringLayout(651, 252, listOf(252, 252, 252), allFit))
        assertEquals(RingLayout.WRAP, ringLayout(752, 252, listOf(252, 252, 252), allFit))
    }

    @Test
    fun aJapaneseLabelThatFitsTheRowTakesALineOfItsOwn() {
        // Font 2.0, 411 dp (339 dp inside, half 165 dp): "安静時心拍数" is about 168 dp on one line.
        assertEquals(168, wrappedRingColumnWidth(natural = 168, ring = 96, half = 165, max = 339, unspaced = true))
        // The same width in German is capped at half and wraps between its words.
        assertEquals(165, wrappedRingColumnWidth(natural = 168, ring = 96, half = 165, max = 339, unspaced = false))
        // A Chinese label wider than the whole row cannot take one line anyway: capped as before.
        assertEquals(165, wrappedRingColumnWidth(natural = 360, ring = 96, half = 165, max = 339, unspaced = true))
        // Never narrower than the ring.
        assertEquals(96, wrappedRingColumnWidth(natural = 96, ring = 96, half = 80, max = 170, unspaced = false))
    }

    @Test
    fun aNarrowPhoneWraps() {
        // 320 dp phone: 248 dp inside, a third (82 dp) is smaller than a ring.
        assertEquals(RingLayout.WRAP, ringLayout(248, ring, listOf(96, 96, 96), allFit))
    }

    @Test
    fun aTextThatDoesNotFitAThirdWraps() {
        // Font 2.0 at 411 dp: "Schritte" and "Ruhepuls" on one line, about 123 and 125 dp, do not fit
        // together; "Ruhepuls" (one word) does not fit a 113 dp third either.
        assertEquals(RingLayout.WRAP, ringLayout(339, ring, listOf(123, 96, 125), listOf(false, true, false)))
        // A caption with a number ("von 10.000") that would break inside the number.
        assertEquals(RingLayout.WRAP, ringLayout(288, ring, listOf(120, 96, 96), listOf(false, true, true)))
    }
}
