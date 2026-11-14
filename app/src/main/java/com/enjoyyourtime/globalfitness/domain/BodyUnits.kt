package com.enjoyyourtime.globalfitness.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How body weights and heights are shown and typed. Only the display changes: every value is stored
 * in kilograms and centimetres whatever the choice (database, backups, Health Connect, CSV, scales).
 */
enum class BodyUnits(val code: String) {
    /** Kilograms and centimetres. */
    METRIC("metric"),

    /** Pounds, and feet with inches. */
    IMPERIAL("imperial"),
    ;

    companion object {
        fun fromCode(code: String?): BodyUnits? = entries.firstOrNull { it.code == code }

        /**
         * What a fresh install suggests for [locale]: Android's explicit "measurement system" preference
         * when one is set (`-u-ms-ussystem` imperial; `-u-ms-metric` and `-u-ms-uksystem` metric), else
         * imperial only where the locale's measurement system is the US one ([usMeasurementSystem], ICU's
         * LocaleData on the phone). The UK system is not imperial here: people there weigh themselves in
         * stone, which the app does not offer, and gyms load kilogram plates. Anyone can still choose imperial.
         */
        fun suggestion(locale: Locale, usMeasurementSystem: (Locale) -> Boolean): BodyUnits =
            when (locale.getUnicodeLocaleType("ms")) {
                "ussystem" -> IMPERIAL
                "metric", "uksystem" -> METRIC
                else -> if (usMeasurementSystem(locale)) IMPERIAL else METRIC
            }
    }
}

/** A height in feet and inches; [inches] is below 12 (12 inches roll over into a foot). */
data class FeetInches(val feet: Int, val inches: Double)

/** The form of a spoken unit word ("pounds", "inches") for a number. */
sealed interface SpokenForm {
    /** The `<plurals>` text for [quantity], an integer of the same plural category as the number shown. */
    data class Plural(val quantity: Int) : SpokenForm

    /** The text written for numbers with decimals: no integer has their category in this language. */
    data object Decimal : SpokenForm
}

/**
 * Conversions between what is stored (kg, cm) and what the user sees and types (lb, ft + in).
 *
 * Rounding rule: a weight typed in pounds is stored as kilograms rounded to [KG_STORED_DECIMALS]
 * decimals and a height typed in feet and inches as centimetres rounded to [CM_STORED_DECIMALS]
 * decimal (the precision of the app's CSV, so an export and import changes nothing either). Pounds
 * and inches are typed and shown with at most one decimal, so the stored error (at most 0.0011 lb and
 * 0.02 in) always reads back as exactly what was typed.
 */
object BodyUnitMath {
    const val KG_PER_LB = 0.45359237
    const val CM_PER_INCH = 2.54
    const val INCHES_PER_FOOT = 12
    const val KG_STORED_DECIMALS = 3
    const val CM_STORED_DECIMALS = 1
    const val LB_DECIMALS = 1
    const val INCH_DECIMALS = 1

    /** Integers tried for a plural category (Arabic's "other" starts at 100). */
    private const val PLURAL_SEARCH = 200

    fun lb(kg: Double): Double = kg / KG_PER_LB

    fun inches(cm: Double): Double = cm / CM_PER_INCH

    /** The kilograms stored for a weight typed in pounds. */
    fun kgFromLb(lb: Double): Double = round(lb * KG_PER_LB, KG_STORED_DECIMALS)

    /** The centimetres stored for a height typed in inches. */
    fun cmFromInches(inches: Double): Double = round(inches * CM_PER_INCH, CM_STORED_DECIMALS)

    /** A body mass stored in kg as the number shown in [units]. */
    fun massAmount(kg: Double, units: BodyUnits): Double = if (units == BodyUnits.IMPERIAL) lb(kg) else kg

    /** The decimals shown in [units] for a mass shown with [kgDecimals] in kilograms (pounds: at most one). */
    fun massDecimals(kgDecimals: Int, units: BodyUnits): Int = if (units == BodyUnits.IMPERIAL) min(kgDecimals, LB_DECIMALS) else kgDecimals

    /**
     * A round amount such as an achievement level (1, 2, 3 kg): none when it is whole in [units], else
     * one, chosen from the number shown (1 kg is 2.2 lb, not "2 lb").
     */
    fun roundAmountDecimals(kg: Double, units: BodyUnits): Int = wholeOrOneDecimal(massAmount(kg, units))

    /** The kilograms to store for [amount] typed in [units] (kilograms are stored as typed). */
    fun kgFromInput(amount: Double, units: BodyUnits): Double = if (units == BodyUnits.IMPERIAL) kgFromLb(amount) else amount

    /** The text a weight field starts with for [kg] (kilograms with [kgDecimals], pounds with one decimal). */
    fun massInput(kg: Double, units: BodyUnits, kgDecimals: Int, format: (Double, Int) -> String): String =
        format(massAmount(kg, units), massDecimals(kgDecimals, units))

    /** The kilograms that [text], typed in [units], stands for; null when it is not a number. */
    fun parseMass(text: String, units: BodyUnits, parse: (String) -> Double?): Double? =
        parse(text)?.takeIf { it.isFinite() }?.let { kgFromInput(it, units) }

    /**
     * [text] with at most [max] digits after its first decimal separator ("159.85" → "159.8"): what an
     * imperial field accepts, so that what is typed is what is shown again.
     */
    fun limitDecimals(text: String, max: Int): String {
        val separator = text.indexOfFirst { it == ',' || it == '.' || it == '٫' }
        if (separator < 0) return text
        val decimals = text.substring(separator + 1).filter { it.isDigit() }.take(max)
        return text.substring(0, separator + 1) + decimals
    }

    /**
     * The bounds of [rangeKg] in [units] for a message, rounded inwards to whole units so that both are
     * inside the range ("45 to 661 lb" for 20 to 300 kg). Kilograms stay as they are.
     */
    fun massBounds(rangeKg: ClosedFloatingPointRange<Double>, units: BodyUnits): ClosedFloatingPointRange<Double> =
        if (units == BodyUnits.IMPERIAL) ceil(lb(rangeKg.start))..floor(lb(rangeKg.endInclusive)) else rangeKg

    /** [cm] in feet and inches, the inches rounded to [decimals]: 71.96 in reads 6 ft 0 in, never 5 ft 12 in. */
    fun feetInches(cm: Double, decimals: Int = INCH_DECIMALS): FeetInches {
        val total = BigDecimal(inches(cm)).setScale(decimals, RoundingMode.HALF_UP)
        val feet = total.divide(BigDecimal(INCHES_PER_FOOT), 0, RoundingMode.FLOOR)
        val rest = total.subtract(feet.multiply(BigDecimal(INCHES_PER_FOOT)))
        return FeetInches(feet.toInt(), rest.toDouble())
    }

    /**
     * The centimetres to store for a height typed as [feetText] and [inchesText] (either may be empty;
     * inches past 12 roll over into feet, so "5" and "14" is 6 ft 2 in); null when nothing is typed,
     * a field is not a number or the feet are not whole.
     */
    fun cmFromFeetInches(feetText: String, inchesText: String, parse: (String) -> Double?): Double? {
        if (feetText.isBlank() && inchesText.isBlank()) return null
        val feet = if (feetText.isBlank()) 0.0 else parse(feetText) ?: return null
        val inches = if (inchesText.isBlank()) 0.0 else parse(inchesText) ?: return null
        if (!feet.isFinite() || !inches.isFinite() || feet < 0 || inches < 0 || feet % 1.0 != 0.0) return null
        return cmFromInches(feet * INCHES_PER_FOOT + inches)
    }

    /** The bounds of [rangeCm] in whole inches, rounded inwards ("2 ft 8 in to 8 ft 2 in" for 80 to 250 cm). */
    fun heightBoundsInches(rangeCm: ClosedFloatingPointRange<Double>): IntRange =
        ceil(inches(rangeCm.start)).toInt()..floor(inches(rangeCm.endInclusive)).toInt()

    /** The decimals a height or inches value shows: none when whole, else one ("180 cm", "179,5 cm", "10.5 in"). */
    fun wholeOrOneDecimal(v: Double): Int = if (abs(v - v.roundToInt()) < 1e-9) 0 else 1

    /**
     * The form of a unit word spoken after [amount] shown with [decimals]. Whole numbers use the plurals
     * as usual. A number with decimals takes the plural category of the number as shown
     * ([categoryOfShown], CLDR: "1,5" is "one" in French, "other" in Russian, Polish and Arabic); Android's
     * plurals only take integers, so an integer of that category is used ([categoryOfInteger]); when no
     * integer has it (Russian and Polish "other"), the text written for decimals is used.
     */
    fun spokenForm(
        amount: Double,
        decimals: Int,
        categoryOfShown: (Double, Int) -> String,
        categoryOfInteger: (Int) -> String,
    ): SpokenForm {
        if (decimals == 0) return SpokenForm.Plural(abs(amount).roundToInt())
        val category = categoryOfShown(abs(amount), decimals)
        val quantity = (0..PLURAL_SEARCH).firstOrNull { categoryOfInteger(it) == category } ?: return SpokenForm.Decimal
        return SpokenForm.Plural(quantity)
    }

    private fun round(v: Double, decimals: Int): Double = BigDecimal(v).setScale(decimals, RoundingMode.HALF_UP).toDouble()
}
