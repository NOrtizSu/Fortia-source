package com.enjoyyourtime.globalfitness.food.domain

import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

/** A day's water against its goal. */
data class WaterProgress(val totalMl: Int, val goalMl: Int) {
    /** How far along the bar is (0 to 1; a day past its goal shows a full bar). */
    val fraction: Float get() = if (goalMl <= 0) 0f else (totalMl.toFloat() / goalMl).coerceIn(0f, 1f)

    val reached: Boolean get() = goalMl in 1..totalMl

    /** Millilitres still to drink (0 once reached). */
    val leftMl: Int get() = (goalMl - totalMl).coerceAtLeast(0)
}

/** The water log's arithmetic (pure: unit-tested, no Android). */
object WaterMath {
    const val GLASS_ML = 250
    const val BOTTLE_ML = 500
    const val DEFAULT_GOAL_ML = 2_000

    /** A daily goal the user may set (half a litre to eight litres). */
    val GOAL_RANGE = 500..8_000

    /** One drink typed by hand ("Other amount"). */
    val DRINK_RANGE = 10..3_000

    fun clampGoal(ml: Int): Int = ml.coerceIn(GOAL_RANGE)

    /** The drinks of [date] (the local date where each was drunk), in the order they were drunk. */
    fun drinksOn(water: Iterable<WaterEntry>, date: LocalDate): List<WaterEntry> =
        water.filter { it.localDate == date }.sortedWith(compareBy({ it.drunkAt }, { it.createdAt }, { it.id }))

    fun totalOn(water: Iterable<WaterEntry>, date: LocalDate): Int = water.filter { it.localDate == date }.sumOf { it.ml }

    fun progress(water: Iterable<WaterEntry>, date: LocalDate, goalMl: Int): WaterProgress = WaterProgress(totalOn(water, date), goalMl)

    /**
     * A number the user typed (already parsed for the locale, e.g. by `Fmt.parseDecimal`) as whole
     * millilitres within [range]; null when it is missing, not finite or out of range.
     */
    fun validMl(value: Double?, range: IntRange): Int? {
        if (value == null || !value.isFinite()) return null
        val ml = value.roundToInt()
        return ml.takeIf { it in range }
    }

    /**
     * When a drink added for [day] was drunk: now for today (or a day after it), else the same time of
     * day on that day (as the meals of a past day), in [zone]. [followsToday]: the screen shows "today"
     * rather than a date the user chose; then the drink is drunk now, on the real today, even when the
     * screen has not rolled over to the new day yet (a tap just after midnight).
     */
    fun drunkAtFor(day: LocalDate, now: Long, zone: ZoneId, followsToday: Boolean): Long {
        if (followsToday) return now
        val nowLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        if (day >= nowLocal.toLocalDate()) return now
        return day.atTime(nowLocal.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
    }

    /** The time of day where the drink was drunk (its stored offset, not the phone's zone now). */
    fun localTime(w: WaterEntry): LocalTime = Instant.ofEpochMilli(w.drunkAt).atOffset(ZoneOffset.ofTotalSeconds(w.zoneOffsetSeconds)).toLocalTime()

    /**
     * Hoy shows the water card once water was logged on this phone, once the food log holds any drink
     * (one restored from the cloud or logged on another phone), or next to the food card.
     */
    fun showOnHoy(usedOnThisPhone: Boolean, hasAnyWater: Boolean, foodCardShown: Boolean): Boolean =
        usedOnThisPhone || hasAnyWater || foodCardShown

    /** The zone offset in [zone] at [at], as stored with the drink. */
    fun offsetSeconds(at: Long, zone: ZoneId): Int = zone.rules.getOffset(Instant.ofEpochMilli(at)).totalSeconds
}
