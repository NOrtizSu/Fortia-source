package com.enjoyyourtime.globalfitness.ui.body

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ManualWeightTest {
    /** A comma-decimal locale, as Fmt.num formats in Spanish. */
    private val format = { v: Double, decimals: Int -> String.format(Locale.forLanguageTag("es"), "%.${decimals}f", v) }

    @Test
    fun startsFromTheLastWeight() {
        assertEquals("72,5", ManualWeight.prefill(72.5, format))
        assertEquals("72,0", ManualWeight.prefill(72.0, format))
        // A scale's 0.05 kg steps keep their hundredths.
        assertEquals("72,55", ManualWeight.prefill(72.55, format))
    }

    @Test
    fun startsEmptyWithoutAUsableLastWeight() {
        assertEquals("", ManualWeight.prefill(null, format))
        assertEquals("", ManualWeight.prefill(0.5, format))
        assertEquals("", ManualWeight.prefill(450.0, format))
    }

    @Test
    fun acceptsDigitsAndOneKindOfSeparator() {
        assertEquals("72,5", ManualWeight.filter("72,5 kg"))
        assertEquals("72.5", ManualWeight.filter("72.5"))
        assertEquals("٧٢٫٥", ManualWeight.filter("٧٢٫٥"))
        assertEquals("123456", ManualWeight.filter("1234567"))
        assertEquals("", ManualWeight.filter("-"))
    }

    @Test
    fun savesOnlyWeightsInRange() {
        assertEquals(72.5, ManualWeight.parse("72,5")!!, 1e-9)
        assertEquals(72.5, ManualWeight.parse("٧٢٫٥")!!, 1e-9)
        assertEquals(2.0, ManualWeight.parse("2")!!, 1e-9)
        assertEquals(300.0, ManualWeight.parse("300")!!, 1e-9)
        assertNull(ManualWeight.parse(""))
        assertNull(ManualWeight.parse("1,9"))
        assertNull(ManualWeight.parse("300,1"))
        assertNull(ManualWeight.parse("7,2,5"))
    }

    @Test
    fun doneDoesNotSaveTheUntouchedPrefill() {
        val prefill = ManualWeight.prefill(72.5, format)
        assertEquals(ManualWeight.Decision.IGNORE, ManualWeight.decide(prefill, prefill, 72.5, viaIme = true))
        // The Save button can: the same weight as last time is a real weighing.
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide(prefill, prefill, 72.5, viaIme = false))
        // Edited, Done saves.
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide("72,8", prefill, 72.5, viaIme = true))
    }

    @Test
    fun aBigChangeIsConfirmedFirst() {
        val prefill = ManualWeight.prefill(72.5, format)
        // "7" typed over the selected "72,5".
        assertEquals(ManualWeight.Decision.CONFIRM, ManualWeight.decide("7", prefill, 72.5, viaIme = true))
        assertEquals(ManualWeight.Decision.CONFIRM, ManualWeight.decide("7", prefill, 72.5, viaIme = false))
        assertEquals(ManualWeight.Decision.CONFIRM, ManualWeight.decide("84", prefill, 72.5, viaIme = false))
        // Up to 15 % away saves at once.
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide("83", prefill, 72.5, viaIme = false))
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide("62", prefill, 72.5, viaIme = false))
    }

    @Test
    fun theFirstWeightAndInvalidTextNeverAsk() {
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide("72,5", "", null, viaIme = true))
        assertEquals(ManualWeight.Decision.IGNORE, ManualWeight.decide("", "", null, viaIme = true))
        assertEquals(ManualWeight.Decision.IGNORE, ManualWeight.decide("1", "72,5", 72.5, viaIme = false))
    }

    @Test
    fun theRoundTripOfThePrefillSaves() {
        assertEquals(72.55, ManualWeight.parse(ManualWeight.prefill(72.55, format))!!, 1e-9)
    }
}
