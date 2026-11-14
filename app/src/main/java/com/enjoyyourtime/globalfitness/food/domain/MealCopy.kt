package com.enjoyyourtime.globalfitness.food.domain

import com.enjoyyourtime.globalfitness.food.model.EntrySource
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Repeating meals (pure: unit-tested, no Android): copies of logged entries on another day or meal, the
 * foods of a saved meal as new entries, and a saved meal's foods taken from entries. A new entry is a
 * draft for [com.enjoyyourtime.globalfitness.food.data.FoodRepository.addEntries] (which gives it its id
 * and times): the same food and amount and any values typed by hand, never a photo (a photo file
 * belongs to its entry and goes with it), never the recognizer's guess (it was not asked again).
 *
 * The time of day of each new entry keeps it in its meal: a copy into the same meal keeps the time it
 * was eaten at; into another meal (or from a saved meal) it takes now when now falls in that meal on
 * today (as a new entry does), else a usual time of that meal. No new entry is ever later than now: on
 * today a time still to come becomes now (the entry keeps its meal, which is stored with it), while a
 * past day keeps the time of day. Times are made in [ZoneId] with its offset at that moment (as every
 * other entry is logged), so each entry's day is the date asked for.
 */
object MealCopy {
    /** The time a food of [meal] is placed at when no time of its own fits. */
    fun usualTime(meal: Meal): LocalTime = when (meal) {
        Meal.BREAKFAST -> LocalTime.of(8, 30)
        Meal.LUNCH -> LocalTime.of(14, 0)
        Meal.SNACK -> LocalTime.of(17, 30)
        Meal.DINNER -> LocalTime.of(21, 0)
        Meal.OTHER -> LocalTime.of(12, 0)
    }

    /** The entries of [meal] on [date], in the order the day shows them. */
    fun mealOn(entries: Iterable<FoodEntry>, date: LocalDate, meal: Meal): List<FoodEntry> = FoodMath.dayLog(entries, date).meals[meal].orEmpty()

    /** Every entry of [date], meal after meal. */
    fun dayOn(entries: Iterable<FoodEntry>, date: LocalDate): List<FoodEntry> = FoodMath.dayLog(entries, date).meals.values.flatten()

    /**
     * Copies of [sources] for [date]: into [meal], or each into its own meal when null (a whole day).
     * The order of each meal is kept (times strictly increase within a meal).
     */
    fun copies(sources: List<FoodEntry>, date: LocalDate, meal: Meal?, zone: ZoneId, now: Long): List<FoodEntry> {
        val last = HashMap<Meal, Long>()
        val ordered = sources.sortedWith(compareBy({ it.eatenAt }, { it.createdAt }, { it.id }))
        val meals = ordered.map { meal ?: it.meal }
        val mapped = ordered.mapIndexed { i, e ->
            val time = if (meals[i] == e.meal) localTime(e) else timeIn(meals[i], date, zone, now)
            next(last, meals[i], at(date, time, zone))
        }
        val times = notAfterNow(mapped, meals, date, zone, now)
        return ordered.mapIndexed { i, e ->
            val at = times[i]
            val target = meals[i]
            e.copy(
                id = "",
                eatenAt = at,
                zoneOffsetSeconds = offsetSeconds(at, zone),
                meal = target,
                photo = null,
                source = EntrySource.RECENT,
                modelLabel = null,
                modelConfidence = null,
                estimatedAmount = null,
                createdAt = 0,
                updatedAt = 0,
            )
        }
    }

    /** The foods of a saved meal as new entries of [meal] on [date], in the meal's order. */
    fun entriesOf(saved: SavedMeal, date: LocalDate, meal: Meal, zone: ZoneId, now: Long): List<FoodEntry> {
        val last = HashMap<Meal, Long>()
        val start = at(date, timeIn(meal, date, zone, now), zone)
        val mapped = saved.items.map { next(last, meal, start) }
        val times = notAfterNow(mapped, saved.items.map { meal }, date, zone, now)
        return saved.items.mapIndexed { index, i ->
            val at = times[index]
            FoodEntry(
                id = "",
                eatenAt = at,
                zoneOffsetSeconds = offsetSeconds(at, zone),
                meal = meal,
                foodId = i.foodId,
                customFoodId = i.customFoodId,
                name = i.name,
                amount = i.amount,
                unit = i.unit,
                portionKey = i.portionKey,
                portionCount = i.portionCount,
                nutrients = i.nutrients,
                source = EntrySource.RECENT,
                photo = null,
                modelLabel = null,
                modelConfidence = null,
                createdAt = 0,
                updatedAt = 0,
                adjustments = i.adjustments,
                valuesEdited = i.valuesEdited,
            )
        }
    }

    /** What a saved meal keeps of a logged entry. */
    fun itemOf(e: FoodEntry): SavedMealItem = SavedMealItem(
        foodId = e.foodId,
        customFoodId = e.customFoodId,
        name = e.name,
        amount = e.amount,
        unit = e.unit,
        portionKey = e.portionKey,
        portionCount = e.portionCount,
        nutrients = e.nutrients,
        adjustments = e.adjustments,
        valuesEdited = e.valuesEdited,
    )

    /**
     * A food chosen in the search as a saved meal's food at [start] (its usual portion): the amount rounded
     * to 0.1 g (ml) as it is stored, the values computed from that rounded amount. Null when it rounds to nothing.
     */
    fun itemOfFood(item: FoodItem, start: DraftAmount): SavedMealItem? {
        val amount = validAmount(start.amount) ?: return null
        return SavedMealItem(
            foodId = item.foodId,
            customFoodId = item.customFoodId,
            name = item.name,
            amount = amount,
            unit = item.unit,
            portionKey = start.portion?.key,
            portionCount = start.portionCount,
            nutrients = FoodMath.nutrientsFor(item.per100, amount),
        )
    }

    /**
     * [item] with a new amount, rounded to 0.1 g (ml) as it is stored: its values, its portion count and its
     * changed ingredients follow in proportion to the rounded amount (the same food, more or less of it).
     * Null for an amount [validAmount] refuses.
     */
    fun scaled(item: SavedMealItem, amount: Double): SavedMealItem? {
        val rounded = validAmount(amount) ?: return null
        if (item.amount <= 0) return null
        if (rounded == item.amount) return item
        val f = rounded / item.amount
        return item.copy(
            amount = rounded,
            portionCount = item.portionCount?.let { it * f },
            nutrients = item.nutrients.scaled(f),
            adjustments = item.adjustments.map { it.copy(baseGrams = it.baseGrams * f, grams = it.grams * f) },
        )
    }

    /** A name typed for a saved meal: trimmed, 1 to [SavedMeal.MAX_NAME] characters (code points); null otherwise. */
    fun validName(text: String): String? = text.trim().takeIf { it.isNotEmpty() && SavedMeal.nameLength(it) <= SavedMeal.MAX_NAME }

    /**
     * An amount typed (already parsed for the locale) as it is stored, rounded to 0.1 g (ml): above 0 and
     * below [MAX_AMOUNT]; null otherwise (0.04 rounds to 0 and is refused).
     */
    fun validAmount(value: Double?): Double? = value?.takeIf { it.isFinite() }?.let(FoodMath::round1)?.takeIf { it > 0 && it < MAX_AMOUNT }

    /** The largest amount of one food (as the confirm screen accepts). */
    const val MAX_AMOUNT = 10_000.0

    /** The time a food of [meal] gets on [date]: now on today when now is in that meal, else its usual time. */
    private fun timeIn(meal: Meal, date: LocalDate, zone: ZoneId, now: Long): LocalTime {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        return if (date == local.toLocalDate() && FoodMath.mealFor(local.toLocalTime()) == meal) local.toLocalTime() else usualTime(meal)
    }

    /**
     * [times] (strictly increasing within each meal of [meals]) with none after [now]: those still to come
     * become now, the ones before them just before it, so each meal keeps its order (never before the
     * start of [date], so the day stays the one asked for).
     */
    private fun notAfterNow(times: List<Long>, meals: List<Meal>, date: LocalDate, zone: ZoneId, now: Long): List<Long> {
        val out = times.toMutableList()
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val limit = HashMap<Meal, Long>()
        for (i in times.indices.reversed()) {
            val cap = limit[meals[i]] ?: now
            if (out[i] > cap) out[i] = maxOf(cap, dayStart)
            limit[meals[i]] = out[i] - 1
        }
        return out
    }

    /** [at], or just after the last time given to [meal] (the order of the foods is kept). */
    private fun next(last: MutableMap<Meal, Long>, meal: Meal, at: Long): Long {
        val t = last[meal]?.let { maxOf(at, it + 1) } ?: at
        last[meal] = t
        return t
    }

    private fun localTime(e: FoodEntry): LocalTime =
        Instant.ofEpochMilli(e.eatenAt).atOffset(ZoneOffset.ofTotalSeconds(e.zoneOffsetSeconds)).toLocalTime()

    private fun at(date: LocalDate, time: LocalTime, zone: ZoneId): Long = date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    /** The offset of [zone] at [at], as every entry stores it (the same rule as the water log's). */
    private fun offsetSeconds(at: Long, zone: ZoneId): Int = WaterMath.offsetSeconds(at, zone)
}
