package com.enjoyyourtime.globalfitness.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

class BodyUnitMathTest {
    /** Formats like Fmt.num in [locale] (half up, no grouping). */
    private fun formatter(locale: Locale): (Double, Int) -> String = { v, decimals ->
        java.text.NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
            roundingMode = RoundingMode.HALF_UP
        }.format(v)
    }

    private val english = formatter(Locale.US)

    /** Parses "72,5", "72.5" and "٧٢٫٥" like Fmt.parseDecimal. */
    private val parse: (String) -> Double? = { s ->
        buildString {
            for (ch in s.trim()) {
                when {
                    ch in '0'..'9' -> append(ch)
                    Character.isDigit(ch) -> append('0' + Character.getNumericValue(ch))
                    ch == ',' || ch == '٫' || ch == '.' -> append('.')
                    else -> append(ch)
                }
            }
        }.toDoubleOrNull()
    }

    /** Every tenth from [from] to [to] (exact decimal steps, no accumulated error). */
    private fun tenths(from: String, to: String): List<Double> {
        val out = ArrayList<Double>()
        var v = BigDecimal(from)
        val end = BigDecimal(to)
        while (v <= end) {
            out += v.toDouble()
            v = v.add(BigDecimal("0.1"))
        }
        return out
    }

    @Test
    fun everyWeightTypedInPoundsReadsBackAsTyped() {
        // The manual weight's whole range (2 to 300 kg) in pounds, every tenth.
        val all = tenths("4.4", "661.3")
        for (lb in all) {
            val kg = BodyUnitMath.kgFromLb(lb)
            val typed = english(lb, 1)
            // Shown as the Hoy card (2 kg decimals), the body pages (1) and the fields.
            assertEquals(typed, english(BodyUnitMath.massAmount(kg, BodyUnits.IMPERIAL), BodyUnitMath.massDecimals(2, BodyUnits.IMPERIAL)))
            assertEquals(typed, BodyUnitMath.massInput(kg, BodyUnits.IMPERIAL, 1, english))
            // Typed again unchanged, it stores exactly the same kilograms.
            assertEquals(kg, BodyUnitMath.parseMass(typed, BodyUnits.IMPERIAL, parse)!!, 0.0)
        }
        assertEquals(6570, all.size)
    }

    @Test
    fun poundsAreStoredWithTheCsvsThreeDecimals() {
        assertEquals(72.711, BodyUnitMath.kgFromLb(160.3), 0.0)
        assertEquals(0.454, BodyUnitMath.kgFromLb(1.0), 0.0)
        for (lb in tenths("4.4", "661.3")) {
            val kg = BodyUnitMath.kgFromLb(lb)
            assertEquals(kg, BigDecimal(kg).setScale(3, RoundingMode.HALF_UP).toDouble(), 0.0)
        }
    }

    @Test
    fun everyHeightTypedInFeetAndInchesReadsBackAsTyped() {
        // 80 to 250 cm, every tenth of an inch, typed as feet and inches with the inches below 12.
        val all = tenths("31.5", "98.4")
        for (total in all) {
            val feet = (total / 12).toInt()
            val inches = BigDecimal(total.toString()).subtract(BigDecimal(feet * 12)).toDouble()
            val feetText = english(feet.toDouble(), 0)
            val inchesText = english(inches, if (inches % 1.0 == 0.0) 0 else 1)
            val cm = BodyUnitMath.cmFromFeetInches(feetText, inchesText, parse)!!
            val shown = BodyUnitMath.feetInches(cm)
            assertEquals("$total in", feet, shown.feet)
            assertEquals("$total in", inches, shown.inches, 1e-9)
            // The stored centimetres have the CSV's one decimal, and typing the same again changes nothing.
            assertEquals(cm, BigDecimal(cm).setScale(1, RoundingMode.HALF_UP).toDouble(), 0.0)
            assertEquals(cm, BodyUnitMath.cmFromFeetInches(english(shown.feet.toDouble(), 0), english(shown.inches, 1), parse)!!, 0.0)
        }
        assertEquals(670, all.size)
    }

    @Test
    fun twelveInchesRollOverIntoAFoot() {
        // 182.88 cm is 72.0 in: 6 ft 0 in, and 182.8 cm (71.97 in) rounds to it too, never 5 ft 12 in.
        assertEquals(FeetInches(6, 0.0), BodyUnitMath.feetInches(182.88))
        assertEquals(FeetInches(6, 0.0), BodyUnitMath.feetInches(182.8))
        assertEquals(FeetInches(5, 11.9), BodyUnitMath.feetInches(182.6))
        // Typed past 12 inches, the extra inches are feet.
        val rolled = BodyUnitMath.cmFromFeetInches("5", "14", parse)!!
        assertEquals(FeetInches(6, 2.0), BodyUnitMath.feetInches(rolled))
        assertEquals(BodyUnitMath.cmFromFeetInches("6", "2", parse), rolled)
        assertEquals(BodyUnitMath.cmFromFeetInches("6", "0", parse), BodyUnitMath.cmFromFeetInches("5", "12", parse))
    }

    @Test
    fun feetAndInchesFieldsAcceptEmptyAndRejectWhatIsNotANumber() {
        assertNull(BodyUnitMath.cmFromFeetInches("", "", parse))
        assertEquals(182.9, BodyUnitMath.cmFromFeetInches("6", "", parse)!!, 0.0)
        assertEquals(177.8, BodyUnitMath.cmFromFeetInches("", "70", parse)!!, 0.0)
        assertEquals(179.1, BodyUnitMath.cmFromFeetInches("5", "10,5", parse)!!, 0.0)
        assertEquals(179.1, BodyUnitMath.cmFromFeetInches("٥", "١٠٫٥", parse)!!, 0.0)
        assertNull(BodyUnitMath.cmFromFeetInches("5", "1.2.3", parse))
        assertNull(BodyUnitMath.cmFromFeetInches("5.5", "2", parse))
    }

    @Test
    fun boundsKeepTodaysRangesInsideWholeUnits() {
        assertEquals(45.0..661.0, BodyUnitMath.massBounds(20.0..300.0, BodyUnits.IMPERIAL))
        assertEquals(5.0..661.0, BodyUnitMath.massBounds(2.0..300.0, BodyUnits.IMPERIAL))
        assertEquals(20.0..300.0, BodyUnitMath.massBounds(20.0..300.0, BodyUnits.METRIC))
        // 80 to 250 cm: 2 ft 8 in to 8 ft 2 in.
        assertEquals(32..98, BodyUnitMath.heightBoundsInches(80.0..250.0))
        // Both bounds, typed, are inside the metric ranges the app checks.
        assertEquals(true, BodyUnitMath.kgFromLb(45.0) in 20.0..300.0 && BodyUnitMath.kgFromLb(661.0) in 20.0..300.0)
        assertEquals(true, BodyUnitMath.cmFromInches(32.0) in 80.0..250.0 && BodyUnitMath.cmFromInches(98.0) in 80.0..250.0)
    }

    @Test
    fun kilogramsStayAsTheyAre() {
        assertEquals(72.55, BodyUnitMath.massAmount(72.55, BodyUnits.METRIC), 0.0)
        assertEquals(2, BodyUnitMath.massDecimals(2, BodyUnits.METRIC))
        assertEquals(72.55, BodyUnitMath.kgFromInput(72.55, BodyUnits.METRIC), 0.0)
        assertEquals("72.55", BodyUnitMath.massInput(72.55, BodyUnits.METRIC, 2, english))
        assertEquals(1, BodyUnitMath.massDecimals(2, BodyUnits.IMPERIAL))
        assertEquals(0, BodyUnitMath.massDecimals(0, BodyUnits.IMPERIAL))
    }

    @Test
    fun formatsAndParsesInSeveralLocales() {
        val kg = BodyUnitMath.kgFromLb(159.8)
        val spanish = formatter(Locale.forLanguageTag("es-ES"))
        val arabic = formatter(Locale.forLanguageTag("ar-EG"))
        assertEquals("159,8", BodyUnitMath.massInput(kg, BodyUnits.IMPERIAL, 1, spanish))
        val arabicText = BodyUnitMath.massInput(kg, BodyUnits.IMPERIAL, 1, arabic)
        assertEquals("١٥٩٫٨", arabicText)
        for (text in listOf("159,8", "159.8", arabicText)) {
            assertEquals(kg, BodyUnitMath.parseMass(text, BodyUnits.IMPERIAL, parse)!!, 0.0)
        }
        assertNull(BodyUnitMath.parseMass("abc", BodyUnits.IMPERIAL, parse))
    }

    @Test
    fun aFreshInstallSuggestsImperialOnlyForTheUsSystem() {
        val usSystem = { l: Locale -> l.country in setOf("US", "LR", "MM") }
        assertEquals(BodyUnits.IMPERIAL, BodyUnits.suggestion(Locale.US, usSystem))
        assertEquals(BodyUnits.IMPERIAL, BodyUnits.suggestion(Locale.forLanguageTag("es-US"), usSystem))
        assertEquals(BodyUnits.IMPERIAL, BodyUnits.suggestion(Locale.forLanguageTag("en-LR"), usSystem))
        // The UK system (stone, pounds) is not offered: metric, like everywhere else.
        assertEquals(BodyUnits.METRIC, BodyUnits.suggestion(Locale.UK, usSystem))
        assertEquals(BodyUnits.METRIC, BodyUnits.suggestion(Locale.forLanguageTag("es-ES"), usSystem))
        assertEquals(BodyUnits.METRIC, BodyUnits.suggestion(Locale.forLanguageTag("en"), usSystem))
        // Android's explicit "measurement system" preference wins over the locale.
        assertEquals(BodyUnits.METRIC, BodyUnits.suggestion(Locale.forLanguageTag("en-US-u-ms-metric"), usSystem))
        assertEquals(BodyUnits.IMPERIAL, BodyUnits.suggestion(Locale.forLanguageTag("de-DE-u-ms-ussystem"), usSystem))
        assertEquals(BodyUnits.METRIC, BodyUnits.suggestion(Locale.forLanguageTag("en-US-u-ms-uksystem"), usSystem))
    }

    /** CLDR plural rules of a few languages, for a number [n] shown with [v] decimals. */
    private val englishRules = { n: Double, v: Int -> if (n == 1.0 && v == 0) "one" else "other" }
    private val frenchRules = { n: Double, _: Int -> if (n.toLong() in 0..1) "one" else "other" }
    private val russianRules = { n: Double, v: Int ->
        val i = n.toLong()
        when {
            v != 0 -> "other"
            i % 10 == 1L && i % 100 != 11L -> "one"
            i % 10 in 2..4 && i % 100 !in 12..14 -> "few"
            else -> "many"
        }
    }
    private val polishRules = { n: Double, v: Int ->
        val i = n.toLong()
        when {
            v != 0 -> "other"
            i == 1L -> "one"
            i % 10 in 2..4 && i % 100 !in 12..14 -> "few"
            else -> "many"
        }
    }
    private val arabicRules = { n: Double, _: Int ->
        val whole = n % 1.0 == 0.0
        val mod = n.toLong() % 100
        when {
            whole && n == 0.0 -> "zero"
            whole && n == 1.0 -> "one"
            whole && n == 2.0 -> "two"
            whole && mod in 3..10 -> "few"
            whole && mod in 11..99 -> "many"
            else -> "other"
        }
    }

    private fun form(amount: Double, decimals: Int, rules: (Double, Int) -> String): SpokenForm =
        BodyUnitMath.spokenForm(amount, decimals, rules) { n -> rules(n.toDouble(), 0) }

    /** The category Android's plurals pick for the integer [form] chose. */
    private fun category(form: SpokenForm, rules: (Double, Int) -> String): String = rules((form as SpokenForm.Plural).quantity.toDouble(), 0)

    @Test
    fun spokenUnitWordsTakeTheFormOfTheNumberShown() {
        // Whole numbers: the plurals as usual.
        assertEquals(SpokenForm.Plural(1), form(1.0, 0, russianRules))
        assertEquals(SpokenForm.Plural(5), form(5.0, 0, polishRules))
        // English decimals ("159.8 pounds", "1.0 pounds"): "other", through an integer of that category.
        assertEquals("other", category(form(159.8, 1, englishRules), englishRules))
        assertEquals("other", category(form(1.0, 1, englishRules), englishRules))
        // French "1,5 livre" is "one", "10,5 livres" "other": forms integers have.
        assertEquals("one", category(form(1.5, 1, frenchRules), frenchRules))
        assertEquals("other", category(form(10.5, 1, frenchRules), frenchRules))
        // Russian and Polish decimals take "other", which no integer has: the text written for decimals.
        assertEquals(SpokenForm.Decimal, form(159.8, 1, russianRules))
        assertEquals(SpokenForm.Decimal, form(1.5, 1, russianRules))
        assertEquals(SpokenForm.Decimal, form(10.5, 1, polishRules))
        // Arabic decimals are "other", which 100 has; "2,0" is "two".
        assertEquals("other", category(form(10.5, 1, arabicRules), arabicRules))
        assertEquals("two", category(form(2.0, 1, arabicRules), arabicRules))
    }

    @Test
    fun imperialFieldsKeepOneDecimal() {
        assertEquals("159.8", BodyUnitMath.limitDecimals("159.85", 1))
        assertEquals("11,9", BodyUnitMath.limitDecimals("11,95", 1))
        assertEquals("٧٢٫٥", BodyUnitMath.limitDecimals("٧٢٫٥٥", 1))
        assertEquals("160.", BodyUnitMath.limitDecimals("160.", 1))
        assertEquals("160", BodyUnitMath.limitDecimals("160", 1))
        assertEquals(0, BodyUnitMath.wholeOrOneDecimal(180.0))
        assertEquals(1, BodyUnitMath.wholeOrOneDecimal(179.5))
    }

    @Test
    fun achievementLevelsChooseTheirDecimalsInTheUnitShown() {
        // Goal progress 1, 3, 5, 10 kg and muscle 1, 2, 3 kg: whole in kilograms, one decimal in pounds.
        for (kg in listOf(1.0, 2.0, 3.0, 5.0, 10.0)) {
            assertEquals(0, BodyUnitMath.roundAmountDecimals(kg, BodyUnits.METRIC))
            assertEquals(1, BodyUnitMath.roundAmountDecimals(kg, BodyUnits.IMPERIAL))
        }
        assertEquals(1, BodyUnitMath.roundAmountDecimals(1.5, BodyUnits.METRIC))
        // A weight that is whole in pounds shows no decimals.
        assertEquals(0, BodyUnitMath.roundAmountDecimals(BodyUnitMath.KG_PER_LB * 10, BodyUnits.IMPERIAL))
    }

    @Test
    fun codesRoundTrip() {
        for (u in BodyUnits.entries) assertEquals(u, BodyUnits.fromCode(u.code))
        assertNull(BodyUnits.fromCode(null))
        assertNull(BodyUnits.fromCode("stone"))
    }
}
