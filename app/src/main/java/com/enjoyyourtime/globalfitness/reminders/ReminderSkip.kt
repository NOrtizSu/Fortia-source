package com.enjoyyourtime.globalfitness.reminders

import com.enjoyyourtime.globalfitness.food.model.Meal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the user already did on a day, read from the repositories when a reminder goes off:
 * [weighings], when each weight was recorded (scale or manual, epoch ms); [meals], the local day and
 * meal of each food entry; [workouts], the start and the end (null while in progress) of each workout.
 */
data class DayActivity(
    val weighings: List<Long> = emptyList(),
    val meals: List<Pair<LocalDate, Meal>> = emptyList(),
    val workouts: List<Pair<Long, Long?>> = emptyList(),
)

/** Whether a reminder is still useful when it goes off. Pure Kotlin. */
object ReminderSkip {
    /**
     * True when the reminder of [kind] on [date] is no longer needed: a weight was recorded that day,
     * that meal already has an entry that day, or a workout was started or finished that day.
     */
    fun alreadyDone(kind: ReminderKind, date: LocalDate, zone: ZoneId, activity: DayActivity): Boolean {
        fun onDate(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate() == date
        val meal = kind.meal
        return when {
            meal != null -> activity.meals.any { (day, m) -> day == date && m == meal }
            kind == ReminderKind.WEIGHT -> activity.weighings.any(::onDate)
            kind == ReminderKind.WORKOUT -> activity.workouts.any { (start, end) -> onDate(start) || (end != null && onDate(end)) }
            else -> false
        }
    }
}
