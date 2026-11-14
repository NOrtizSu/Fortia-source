package com.enjoyyourtime.globalfitness.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.icu.text.DateTimePatternGenerator
import android.icu.number.NumberFormatter
import android.icu.number.Precision
import android.icu.text.ListFormatter
import android.icu.text.PluralRules
import android.icu.text.SimpleDateFormat
import android.view.View
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.text.layoutDirection
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.domain.BodyUnitMath
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import com.enjoyyourtime.globalfitness.domain.Metric
import com.enjoyyourtime.globalfitness.domain.SpokenForm
import com.enjoyyourtime.globalfitness.domain.MetricUnit
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Formatting for the UI in the current locale: decimal separator and digits, month and weekday
 * names, date order, 12/24-hour clock. Unit words ("kg", "years") come from the string resources.
 */
object Fmt {
    private const val MINUS = "−"

    /** The resources of the last [init] and their language (null: the process default); replaced as a whole. */
    private class Language(val resources: Resources, val locale: Locale?)

    @Volatile
    private var language: Language? = null

    /** The system 24-hour setting (refreshed on every activity start); null: the locale's default. */
    @Volatile
    var hour24: Boolean? = null

    private val patterns = ConcurrentHashMap<String, String>()

    /**
     * Called by the application (at start and on every configuration change) and by each activity start
     * (the 24-hour setting, and the language the activity shows). Strings, plurals, numbers and dates then
     * follow the language of [context]'s configuration, even when the app language changed while the app
     * was in the background and the application's own resources or the process default locale have not
     * caught up yet: what Fmt formats always matches the screen's own texts.
     */
    fun init(context: Context) {
        val app = context.applicationContext
        val locales = context.resources.configuration.locales
        val resources = if (app.resources.configuration.locales == locales) {
            app.resources
        } else {
            // Only the language overridden: everything else stays the application's own configuration.
            app.createConfigurationContext(Configuration().apply { setLocales(locales) }).resources
        }
        // The date patterns are kept by language: nothing to forget when it changes.
        language = Language(resources, locales[0])
        hour24 = android.text.format.DateFormat.is24HourFormat(context)
    }

    val locale: Locale get() = language?.locale ?: Locale.getDefault()

    /** The resources of the last [init], in the screen's language (null before it). */
    val resources: Resources? get() = language?.resources

    /**
     * A string resource outside composition (chart drawing, formatting helpers), in the language of the
     * last [init] (the screen's).
     */
    fun string(@StringRes id: Int, vararg args: Any): String = checkNotNull(language).resources.getString(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        checkNotNull(language).resources.getQuantityString(id, count, *args)

    // ---- numbers ---------------------------------------------------------------------------

    private fun format(v: Double, decimals: Int, grouping: Boolean = false): String =
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = grouping
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
            roundingMode = RoundingMode.HALF_UP
        }.format(v)

    private fun roundsToZero(v: Double, decimals: Int): Boolean =
        !v.isFinite() || BigDecimal(abs(v)).setScale(decimals, RoundingMode.HALF_UP).signum() == 0

    /**
     * A sign before a number. In right-to-left languages a left-to-right mark keeps it on the left of
     * the digits (otherwise Arabic shows "2.85−"), as ICU does for its own Arabic minus sign.
     */
    private fun sign(s: String): String =
        if (locale.layoutDirection == View.LAYOUT_DIRECTION_RTL) "‎$s" else s

    /** [v] with [decimals] decimals; a typographic minus, never "-0". */
    fun num(v: Double, decimals: Int): String {
        val magnitude = format(abs(v), decimals)
        return if (v < 0 && !roundsToZero(v, decimals)) sign(MINUS) + magnitude else magnitude
    }

    /** "+0,5", "−1,2" or "±0,0". */
    fun signed(v: Double, decimals: Int): String {
        val magnitude = format(abs(v), decimals)
        return when {
            roundsToZero(v, decimals) -> sign("±") + magnitude
            v > 0 -> sign("+") + magnitude
            else -> sign(MINUS) + magnitude
        }
    }

    /** Whole number with the locale's thousands separator ("10,234"). */
    fun count(v: Long): String = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = true }.format(v)

    /**
     * Always kilograms, whatever [bodyUnits]: only for what a scale itself reports (diagnostics). Body
     * values on screen go through [bodyWeight].
     */
    fun kg(v: Double, decimals: Int = 2): String = string(R.string.value_kg, num(v, decimals))

    fun percent(v: Double, decimals: Int = 0): String = string(R.string.value_percent, num(v, decimals))

    // ---- body weights and heights ----------------------------------------------------------
    // Stored in kg and cm; shown and typed in [bodyUnits]. Screens never convert themselves.

    /**
     * The units chosen in Perfil (set by the application from the stored setting). Snapshot state:
     * what is composed or drawn with it follows a change at once.
     */
    var bodyUnits: BodyUnits by mutableStateOf(BodyUnits.METRIC)

    private val imperial: Boolean get() = bodyUnits == BodyUnits.IMPERIAL

    /** A body mass stored in [kg], as a number in the user's unit ("72,50" / "159.8"); [decimals] as in kilograms. */
    fun bodyWeightNumber(kg: Double, decimals: Int = 2): String =
        num(BodyUnitMath.massAmount(kg, bodyUnits), BodyUnitMath.massDecimals(decimals, bodyUnits))

    /** A body mass stored in [kg] with its unit: "72,50 kg", "159.8 lb". [decimals]: the kilograms' (pounds show at most one). */
    fun bodyWeight(kg: Double, decimals: Int = 2): String = bodyWeightWithUnit(bodyWeightNumber(kg, decimals))

    /** A change of body mass with its sign: "−0,50 kg", "+1.1 lb". */
    fun bodyWeightChange(kg: Double, decimals: Int = 2): String =
        bodyWeightWithUnit(signed(BodyUnitMath.massAmount(kg, bodyUnits), BodyUnitMath.massDecimals(decimals, bodyUnits)))

    /** What TalkBack reads for [bodyWeight]: "159.8 pounds" (kilograms read well as "kg"). */
    fun bodyWeightSpoken(kg: Double, decimals: Int = 2): String {
        if (!imperial) return bodyWeight(kg, decimals)
        val shown = BodyUnitMath.massDecimals(decimals, bodyUnits)
        return spokenCount(R.plurals.value_lb_spoken, R.string.value_lb_spoken_decimal, BodyUnitMath.massAmount(kg, bodyUnits), shown)
    }

    /** A round body mass such as an achievement level, whole or with one decimal as shown: "3 kg", "6.6 lb". */
    fun bodyWeightRound(kg: Double): String = bodyWeightWithUnit(bodyWeightRoundNumber(kg))

    /** The number of [bodyWeightRound]: decimals chosen from the number shown, not from the kilograms. */
    fun bodyWeightRoundNumber(kg: Double): String =
        num(BodyUnitMath.massAmount(kg, bodyUnits), BodyUnitMath.roundAmountDecimals(kg, bodyUnits))

    /** [text] as a weight field in [units] accepts it: pounds take one decimal at most ("159.85" → "159.8"). */
    fun bodyWeightField(text: String, units: BodyUnits = bodyUnits): String =
        if (units == BodyUnits.IMPERIAL) BodyUnitMath.limitDecimals(text, BodyUnitMath.LB_DECIMALS) else text

    /** The unit alone, for a field's suffix or next to a large number ("kg", "lb"). */
    fun bodyWeightUnit(units: BodyUnits = bodyUnits): String =
        string(if (units == BodyUnits.IMPERIAL) R.string.unit_body_lb else R.string.unit_kg)

    private fun bodyWeightWithUnit(number: String, units: BodyUnits = bodyUnits): String =
        string(if (units == BodyUnits.IMPERIAL) R.string.value_body_lb else R.string.value_kg, number)

    /** The text a weight field starts with ("72,5" / "159.8"); empty for none. */
    fun bodyWeightInput(kg: Double?, decimals: Int = 1): String = kg?.let { BodyUnitMath.massInput(it, bodyUnits, decimals, ::num) }.orEmpty()

    /** The kilograms to store for [text] typed in a weight field, or null when it is not a number. */
    fun parseBodyWeight(text: String): Double? = BodyUnitMath.parseMass(text, bodyUnits, ::parseDecimal)

    /** The bounds of [rangeKg] for an error message ("2 kg" and "300 kg", "5 lb" and "661 lb"). */
    fun bodyWeightBounds(rangeKg: ClosedFloatingPointRange<Double>, units: BodyUnits = bodyUnits): Pair<String, String> {
        val bounds = BodyUnitMath.massBounds(rangeKg, units)
        return bodyWeightWithUnit(num(bounds.start, 0), units) to bodyWeightWithUnit(num(bounds.endInclusive, 0), units)
    }

    /** A height stored in [cm]: "180 cm", "179,5 cm", "5 ft 10.5 in". */
    fun height(cm: Double, units: BodyUnits = bodyUnits): String {
        val parts = heightNumbers(cm, units)
        return if (parts.size == 1) string(R.string.value_cm, parts[0]) else string(R.string.value_ft_in, parts[0], parts[1])
    }

    /** The numbers of [height]: the centimetres, or the feet and the inches ("5", "10.5"). */
    fun heightNumbers(cm: Double, units: BodyUnits = bodyUnits): List<String> {
        if (units != BodyUnits.IMPERIAL) return listOf(num(cm, BodyUnitMath.wholeOrOneDecimal(cm)))
        val h = BodyUnitMath.feetInches(cm)
        return listOf(num(h.feet.toDouble(), 0), num(h.inches, BodyUnitMath.wholeOrOneDecimal(h.inches)))
    }

    /** What TalkBack reads for [height]: "5 feet 10.5 inches" (feet are always whole: plain plurals). */
    fun heightSpoken(cm: Double): String {
        if (!imperial) return height(cm)
        val h = BodyUnitMath.feetInches(cm)
        return string(
            R.string.value_ft_in_spoken,
            plural(R.plurals.value_ft_spoken, h.feet, num(h.feet.toDouble(), 0)),
            spokenCount(R.plurals.value_in_spoken, R.string.value_in_spoken_decimal, h.inches, BodyUnitMath.wholeOrOneDecimal(h.inches)),
        )
    }

    /**
     * [amount] with a counted unit word: the plural form of the number as shown, chosen with the
     * language's CLDR rules ([BodyUnitMath.spokenForm]); [decimalText] when no integer has that form.
     */
    private fun spokenCount(@PluralsRes pluralId: Int, @StringRes decimalText: Int, amount: Double, decimals: Int): String {
        val number = num(amount, decimals)
        val rules = PluralRules.forLocale(locale)
        val form = BodyUnitMath.spokenForm(
            amount,
            decimals,
            categoryOfShown = { v, d ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    rules.select(NumberFormatter.withLocale(locale).precision(Precision.fixedFraction(d)).format(v))
                } else {
                    rules.select(v)
                }
            },
            categoryOfInteger = { n -> rules.select(n.toDouble()) },
        )
        return when (form) {
            is SpokenForm.Plural -> plural(pluralId, form.quantity, number)
            SpokenForm.Decimal -> string(decimalText, number)
        }
    }

    /** Whole inches as a height in feet and inches, for an error message ("2 ft 8 in"). */
    fun feetInchesOf(inches: Int): String = height(inches * BodyUnitMath.CM_PER_INCH, BodyUnits.IMPERIAL)

    // ---- metrics ---------------------------------------------------------------------------

    /** A stored value of [metric] as the number shown: body masses in the user's unit, everything else as is. */
    fun metricAmount(metric: Metric, v: Double): Double = if (metric.unit == MetricUnit.KG) BodyUnitMath.massAmount(v, bodyUnits) else v

    /** The decimals [metric] is shown with in the user's unit. */
    fun metricDecimals(metric: Metric): Int =
        if (metric.unit == MetricUnit.KG) BodyUnitMath.massDecimals(metric.decimals, bodyUnits) else metric.decimals

    /** An already formatted number with the unit of [metric] ("72,50 kg", "159.8 lb", "+0,5 %", "32 años"). */
    fun withUnit(metric: Metric, value: String, amount: Double): String = when (metric.unit) {
        MetricUnit.KG -> bodyWeightWithUnit(value)
        MetricUnit.PERCENT -> string(R.string.value_percent, value)
        MetricUnit.KCAL -> string(R.string.value_kcal, value)
        MetricUnit.YEARS -> plural(R.plurals.value_years, abs(amount).roundToInt(), value)
        MetricUnit.NONE -> value
    }

    /** A stored value of [metric] with its unit. */
    fun metric(metric: Metric, v: Double): String = metricShown(metric, metricAmount(metric, v))

    /** A change of [metric] (stored units) with its sign and unit. */
    fun metricChange(metric: Metric, v: Double): String = metricChangeShown(metric, metricAmount(metric, v))

    /** A value already converted by [metricAmount] (chart points), with its unit. */
    fun metricShown(metric: Metric, amount: Double): String = withUnit(metric, num(amount, metricDecimals(metric)), amount)

    /** A change already converted by [metricAmount], with its sign and unit. */
    fun metricChangeShown(metric: Metric, amount: Double): String = withUnit(metric, signed(amount, metricDecimals(metric)), amount)

    /** The unit alone, for axis titles ("kg", "lb", "%"), or null for unitless metrics. */
    fun unit(metric: Metric): String? = when (metric.unit) {
        MetricUnit.KG -> bodyWeightUnit()
        MetricUnit.PERCENT -> string(R.string.unit_percent)
        MetricUnit.KCAL -> string(R.string.unit_kcal)
        MetricUnit.YEARS -> string(R.string.unit_years)
        MetricUnit.NONE -> null
    }

    /** "a, b and c" in the current language. */
    fun list(items: List<String>): String = ListFormatter.getInstance(locale).format(items)

    /** Parses "72,5", "72.5" or the same typed with the locale's own digits ("٧٢٫٥"). */
    fun parseDecimal(s: String): Double? {
        val ascii = buildString {
            for (ch in s.trim()) {
                when {
                    ch in '0'..'9' -> append(ch)
                    Character.isDigit(ch) -> append('0' + Character.getNumericValue(ch))
                    ch == ',' || ch == '٫' || ch == '.' -> append('.')
                    ch == '-' || ch == MINUS[0] -> append('-')
                    Character.getType(ch) == Character.FORMAT.toInt() -> Unit // bidi marks such as U+200E
                    else -> append(ch)
                }
            }
        }
        return ascii.toDoubleOrNull()
    }

    // ---- dates -----------------------------------------------------------------------------

    private fun timeSkeleton(): String = when (hour24) {
        true -> "Hm"
        false -> "hm"
        null -> "jm"
    }

    /** Formats [ms] with the locale's best pattern for an ICU [skeleton] ("dMMM", "yMMMd"...). */
    private fun skeleton(ms: Long, skeleton: String): String {
        val l = locale
        val pattern = patterns.getOrPut("${l.toLanguageTag()}|$skeleton") {
            DateTimePatternGenerator.getInstance(l).getBestPattern(skeleton)
        }
        return SimpleDateFormat(pattern, l).format(Date(ms))
    }

    private fun noon(d: LocalDate): Long = d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun capitalized(s: String): String = s.replaceFirstChar { it.titlecase(locale) }

    /** "15 oct" / "Oct 15". */
    fun dayMonth(ms: Long): String = skeleton(ms, "dMMM")

    fun dayMonth(d: LocalDate): String = dayMonth(noon(d))

    /** "15 oct 2025". */
    fun dayMonthYear(ms: Long): String = skeleton(ms, "yMMMd")

    fun date(d: LocalDate): String = dayMonthYear(noon(d))

    /** "oct 2025" (chart axes over long spans). */
    fun monthShortYear(ms: Long): String = skeleton(ms, "yMMM")

    /** "Octubre de 2025" (month headers). */
    fun monthYear(ms: Long): String = capitalized(skeleton(ms, "yMMMM"))

    /** "Miércoles, 15 de octubre". */
    fun longDate(d: LocalDate): String = capitalized(skeleton(noon(d), "MMMMEEEEd"))

    fun time(ms: Long): String = skeleton(ms, timeSkeleton())

    /**
     * A time on a chart axis. On a 12-hour clock a time on the hour shows the hour alone ("6 AM",
     * "오전 6시"), which "오전 6:00" is too wide for; otherwise the same as [time] ("06:00", "5:45 AM").
     */
    fun axisTime(ms: Long): String {
        val onTheHour = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { it.minute == 0 && it.second == 0 }
        return if (hour24 == false && onTheHour) skeleton(ms, "h") else time(ms)
    }

    /** A time of day ("07:30" / "7:30 AM"). */
    fun time(t: LocalTime): String = time(t.atDate(LocalDate.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

    /** Time with seconds (diagnostics). */
    fun timeWithSeconds(ms: Long): String = skeleton(ms, if (hour24 == false) "hms" else if (hour24 == true) "Hms" else "jms")

    /** "15 oct 2025, 08:30". */
    fun dateTime(ms: Long): String = skeleton(ms, "yMMMd" + timeSkeleton())

    /** "mié 15 oct". */
    fun weekdayDayMonth(ms: Long): String = skeleton(ms, "MMMEd")

    fun weekdayDayMonth(d: LocalDate): String = weekdayDayMonth(noon(d))

    /** "Hoy, 08:30", "Ayer, 21:10", "mié 15 oct, 08:30" or with the year when it is not this year's. */
    fun relative(ms: Long, now: Long = System.currentTimeMillis()): String {
        val zone = ZoneId.systemDefault()
        val d = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (d) {
            today -> string(R.string.time_today_at, time(ms))
            today.minusDays(1) -> string(R.string.time_yesterday_at, time(ms))
            else -> skeleton(ms, (if (d.year == today.year) "MMMEd" else "yMMMEd") + timeSkeleton())
        }
    }

    /** "Hoy", "Ayer" or "mié 15 oct". */
    fun relativeDay(d: LocalDate, today: LocalDate): String = when (d) {
        today -> string(R.string.time_today)
        today.minusDays(1) -> string(R.string.time_yesterday)
        else -> weekdayDayMonth(d)
    }

    /** Row label inside a month group: "mié 15, 08:30". */
    fun dayTime(ms: Long): String = skeleton(ms, "Ed" + timeSkeleton())
}
