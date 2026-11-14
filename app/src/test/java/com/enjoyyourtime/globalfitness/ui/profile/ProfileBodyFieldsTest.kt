package com.enjoyyourtime.globalfitness.ui.profile

import com.enjoyyourtime.globalfitness.domain.BodyUnitMath
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.body.ManualWeight
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** The profile form's and the manual weight's fields in pounds and feet, with Fmt's own number formatting. */
class ProfileBodyFieldsTest {
    private lateinit var saved: Locale

    @Before
    fun keepLocale() {
        saved = Locale.getDefault()
    }

    @After
    fun restore() {
        Locale.setDefault(saved)
        Fmt.bodyUnits = BodyUnits.METRIC
    }

    private fun inLocale(tag: String, block: () -> Unit) {
        Locale.setDefault(Locale.forLanguageTag(tag))
        block()
    }

    @Test
    fun theFieldsStartFromTheStoredValuesInEachUnit() = inLocale("es-ES") {
        assertEquals("180", ProfileBodyFields.heightText(180.0))
        assertEquals("179,5", ProfileBodyFields.heightText(179.5))
        assertEquals("5" to "10,5", ProfileBodyFields.feetInchesText(179.1))
        assertEquals("6" to "0", ProfileBodyFields.feetInchesText(182.88))
        assertEquals("" to "", ProfileBodyFields.feetInchesText(null))
        assertEquals("72,5", ProfileBodyFields.targetText(72.5, BodyUnits.METRIC))
        assertEquals("159,8", ProfileBodyFields.targetText(72.5, BodyUnits.IMPERIAL))
        assertEquals("", ProfileBodyFields.targetText(null, BodyUnits.IMPERIAL))
    }

    @Test
    fun aHeightTypedInFeetAndInchesIsShownAgainAsTypedInSeveralLocales() {
        for (tag in listOf("en-US", "es-US", "de-DE", "ar-EG")) inLocale(tag) {
            for (feet in 2..8) {
                for (tenths in 0 until 120) {
                    val inches = tenths / 10.0
                    val cm = BodyUnitMath.cmFromFeetInches(Fmt.num(feet.toDouble(), 0), Fmt.num(inches, 1), Fmt::parseDecimal) ?: error(tag)
                    if (!ProfileBodyFields.heightOk(cm)) continue
                    val (ft, inch) = ProfileBodyFields.feetInchesText(cm)
                    assertEquals(tag, Fmt.num(feet.toDouble(), 0), ft)
                    assertEquals(tag, Fmt.num(inches, BodyUnitMath.wholeOrOneDecimal(inches)), inch)
                    // Saved again from the same fields, the same centimetres.
                    assertEquals(tag, cm, BodyUnitMath.cmFromFeetInches(ft, inch, Fmt::parseDecimal)!!, 0.0)
                }
            }
        }
    }

    @Test
    fun aTargetTypedInPoundsIsShownAgainAsTypedInSeveralLocales() {
        for (tag in listOf("en-US", "es-ES", "ar-EG")) inLocale(tag) {
            var tenth = 450
            while (tenth <= 6610) {
                val typed = Fmt.num(tenth / 10.0, 1)
                val kg = BodyUnitMath.parseMass(typed, BodyUnits.IMPERIAL, Fmt::parseDecimal)!!
                assertTrue(ProfileBodyFields.targetOk(typed, kg))
                assertEquals(tag, typed, ProfileBodyFields.targetText(kg, BodyUnits.IMPERIAL))
                tenth++
            }
        }
    }

    @Test
    fun theRangesAreTodaysInEitherUnit() = inLocale("en-US") {
        assertTrue(ProfileBodyFields.heightOk(80.0))
        assertTrue(ProfileBodyFields.heightOk(250.0))
        assertFalse(ProfileBodyFields.heightOk(79.9))
        assertFalse(ProfileBodyFields.heightOk(null))
        // 2 ft 7 in (78.7 cm) is too short, 2 ft 8 in fits; 8 ft 3 in (251.5 cm) is too tall.
        assertFalse(ProfileBodyFields.heightOk(BodyUnitMath.cmFromFeetInches("2", "7", Fmt::parseDecimal)))
        assertTrue(ProfileBodyFields.heightOk(BodyUnitMath.cmFromFeetInches("2", "8", Fmt::parseDecimal)))
        assertFalse(ProfileBodyFields.heightOk(BodyUnitMath.cmFromFeetInches("8", "3", Fmt::parseDecimal)))
        assertTrue(ProfileBodyFields.targetOk("", null))
        assertFalse(ProfileBodyFields.targetOk("44", BodyUnitMath.parseMass("44", BodyUnits.IMPERIAL, Fmt::parseDecimal)))
        assertTrue(ProfileBodyFields.targetOk("45", BodyUnitMath.parseMass("45", BodyUnits.IMPERIAL, Fmt::parseDecimal)))
        assertFalse(ProfileBodyFields.targetOk("662", BodyUnitMath.parseMass("662", BodyUnits.IMPERIAL, Fmt::parseDecimal)))
    }

    @Test
    fun theFieldsAcceptDigitsAndOneDecimalSeparator() {
        assertEquals("5", ProfileBodyFields.feet("5 ft"))
        assertEquals("5", ProfileBodyFields.feet("56"))
        assertEquals("10,5", ProfileBodyFields.decimal("10,5 in", 4))
        assertEquals("١٠٫٥", ProfileBodyFields.decimal("١٠٫٥", 4))
    }

    @Test
    fun theManualWeightInPounds() = inLocale("en-US") {
        assertEquals("160.0", ManualWeight.prefill(72.575, units = BodyUnits.IMPERIAL))
        // A scale's hundredths of a kilogram show as one decimal of a pound.
        assertEquals("159.9", ManualWeight.prefill(72.55, units = BodyUnits.IMPERIAL))
        assertEquals(72.711, ManualWeight.parse("160.3", units = BodyUnits.IMPERIAL)!!, 0.0)
        assertEquals("160.3", ManualWeight.prefill(ManualWeight.parse("160.3", units = BodyUnits.IMPERIAL), units = BodyUnits.IMPERIAL))
        // 2 to 300 kg is 4.4 to 661.3 lb.
        assertNull(ManualWeight.parse("4.3", units = BodyUnits.IMPERIAL))
        assertEquals(2.041, ManualWeight.parse("4.5", units = BodyUnits.IMPERIAL)!!, 0.0)
        assertNull(ManualWeight.parse("661.4", units = BodyUnits.IMPERIAL))
        assertEquals("72.55", ManualWeight.prefill(72.55, units = BodyUnits.METRIC))
        // Pounds are typed with one decimal at most; kilograms keep a scale's hundredths.
        assertEquals("159.8", ManualWeight.filter("159.85", units = BodyUnits.IMPERIAL))
        assertEquals("4.4", ManualWeight.filter("4.41", units = BodyUnits.IMPERIAL))
        assertEquals("72.55", ManualWeight.filter("72.55", units = BodyUnits.METRIC))
    }

    @Test
    fun imperialProfileFieldsTakeOneDecimal() {
        assertEquals("11.9", ProfileBodyFields.inches("11.95"))
        assertEquals("159.8", ProfileBodyFields.target("159.85", BodyUnits.IMPERIAL))
        assertEquals("72.55", ProfileBodyFields.target("72.55", BodyUnits.METRIC))
    }

    @Test
    fun aFieldLeftAsItStartedKeepsTheStoredValueExactly() = inLocale("en-US") {
        // 180.0 cm opens as 5 ft 10.9 in; retyping the same text keeps 180.0 (10.9 in alone would be 180.1).
        assertEquals("5" to "10.9", ProfileBodyFields.feetInchesText(180.0))
        assertEquals(180.0, ProfileBodyFields.heightFromImperial("5", "10.9", 180.0)!!, 0.0)
        assertEquals(180.1, ProfileBodyFields.heightFromImperial("5", "10.9", null)!!, 0.0)
        assertEquals(182.9, ProfileBodyFields.heightFromImperial("6", "0", 180.0)!!, 0.0)
        assertEquals(179.07, ProfileBodyFields.heightFromMetric("179.1", 179.07)!!, 0.0)
        assertEquals(179.2, ProfileBodyFields.heightFromMetric("179.2", 179.07)!!, 0.0)
        // The target: 72.55 kg shows as 159.9 lb and stays 72.55 kg unless retyped differently.
        assertEquals(72.55, ProfileBodyFields.targetFrom("159.9", BodyUnits.IMPERIAL, 72.55)!!, 0.0)
        assertEquals(72.575, ProfileBodyFields.targetFrom("160", BodyUnits.IMPERIAL, 72.55)!!, 0.0)
        // In kilograms too: 72.55 opens as "72.5" (half-up on the stored double) and is kept while unchanged.
        assertEquals(72.55, ProfileBodyFields.targetFrom("72.5", BodyUnits.METRIC, 72.55)!!, 0.0)
        assertEquals(72.6, ProfileBodyFields.targetFrom("72.6", BodyUnits.METRIC, 72.55)!!, 0.0)
        assertNull(ProfileBodyFields.targetFrom("", BodyUnits.IMPERIAL, 72.55))
    }

    @Test
    fun switchingUnitsKeepsATargetThatIsNotANumber() = inLocale("en-US") {
        assertEquals("7.,5", ProfileBodyFields.targetAfterSwitch("7.,5", null, BodyUnits.IMPERIAL))
        assertEquals("159.9", ProfileBodyFields.targetAfterSwitch("72.55", 72.55, BodyUnits.IMPERIAL))
        assertEquals("", ProfileBodyFields.targetAfterSwitch("", null, BodyUnits.METRIC))
    }

    @Test
    fun heightsAreShownInTheChosenUnit() = inLocale("es-ES") {
        assertEquals(listOf("180"), Fmt.heightNumbers(180.0, BodyUnits.METRIC))
        assertEquals(listOf("179,5"), Fmt.heightNumbers(179.5, BodyUnits.METRIC))
        assertEquals(listOf("5", "10,5"), Fmt.heightNumbers(179.1, BodyUnits.IMPERIAL))
        assertEquals(listOf("6", "0"), Fmt.heightNumbers(182.8, BodyUnits.IMPERIAL))
        assertEquals(listOf("2", "8"), Fmt.heightNumbers(32 * 2.54, BodyUnits.IMPERIAL))
    }

    @Test
    fun achievementLevelsInPoundsShowTheirDecimals() = inLocale("en-US") {
        Fmt.bodyUnits = BodyUnits.IMPERIAL
        // Goal progress 1, 3, 5, 10 kg and muscle 1, 2, 3 kg.
        assertEquals(listOf("2.2", "4.4", "6.6", "11.0", "22.0"), listOf(1.0, 2.0, 3.0, 5.0, 10.0).map(Fmt::bodyWeightRoundNumber))
        // A level still locked never reads as its goal: 1.95 kg of 2 kg is 4.3 of 4.4 lb.
        assertEquals("4.3", Fmt.bodyWeightRoundNumber(1.95))
        Fmt.bodyUnits = BodyUnits.METRIC
        assertEquals(listOf("1", "3", "10"), listOf(1.0, 3.0, 10.0).map(Fmt::bodyWeightRoundNumber))
        assertEquals("1.5", Fmt.bodyWeightRoundNumber(1.5))
    }

    @Test
    fun theManualWeightsChecksUseStoredKilogramsInPounds() = inLocale("en-US") {
        val imperial = BodyUnits.IMPERIAL
        val prefill = ManualWeight.prefill(72.55, units = imperial)
        assertEquals(ManualWeight.Decision.IGNORE, ManualWeight.decide(prefill, prefill, 72.55, viaIme = true, units = imperial))
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide(prefill, prefill, 72.55, viaIme = false, units = imperial))
        // 180 lb is 81.647 kg, 12.5 % over 72.55 kg; 190 lb (86.183 kg) is 18.8 %.
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide("180", prefill, 72.55, viaIme = true, units = imperial))
        assertEquals(ManualWeight.Decision.CONFIRM, ManualWeight.decide("190", prefill, 72.55, viaIme = true, units = imperial))
        // Right at the edge: 253.5 lb is 114.986 kg, under 15 % over 100 kg; 253.6 lb (115.031 kg) is over.
        assertEquals(ManualWeight.Decision.SAVE, ManualWeight.decide("253.5", "", 100.0, viaIme = true, units = imperial))
        assertEquals(ManualWeight.Decision.CONFIRM, ManualWeight.decide("253.6", "", 100.0, viaIme = true, units = imperial))
        assertEquals(ManualWeight.Decision.IGNORE, ManualWeight.decide("700", "", 100.0, viaIme = false, units = imperial))
    }

    @Test
    fun fmtShowsBodyNumbersInTheChosenUnit() = inLocale("es-ES") {
        Fmt.bodyUnits = BodyUnits.METRIC
        assertEquals("72,55", Fmt.bodyWeightNumber(72.55))
        assertEquals("72,8", Fmt.bodyWeightInput(72.75))
        Fmt.bodyUnits = BodyUnits.IMPERIAL
        assertEquals("159,9", Fmt.bodyWeightNumber(72.55))
        assertEquals("159,9", Fmt.bodyWeightInput(72.55))
        assertEquals(72.529, Fmt.parseBodyWeight("159,9")!!, 0.0)
        assertEquals("", Fmt.bodyWeightInput(null))
    }
}
