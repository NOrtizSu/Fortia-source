package com.enjoyyourtime.globalfitness.reminders

import com.enjoyyourtime.globalfitness.food.model.Meal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderSkipTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val day = LocalDate.of(2026, 11, 16)

    private fun ms(date: LocalDate, h: Int, m: Int) = ZonedDateTime.of(date, LocalTime.of(h, m), zone).toInstant().toEpochMilli()

    private fun done(kind: ReminderKind, activity: DayActivity) = ReminderSkip.alreadyDone(kind, day, zone, activity)

    @Test
    fun weighInIsSkippedOnceAWeightIsRecordedThatDay() {
        assertFalse(done(ReminderKind.WEIGHT, DayActivity()))
        assertFalse(done(ReminderKind.WEIGHT, DayActivity(weighings = listOf(ms(day.minusDays(1), 23, 59)))))
        assertTrue(done(ReminderKind.WEIGHT, DayActivity(weighings = listOf(ms(day, 0, 1)))))
        assertTrue(done(ReminderKind.WEIGHT, DayActivity(weighings = listOf(ms(day.minusDays(3), 8, 0), ms(day, 7, 30)))))
    }

    @Test
    fun aMealIsSkippedOnlyWhenThatMealHasAnEntryThatDay() {
        val lunchToday = DayActivity(meals = listOf(day to Meal.LUNCH))
        assertTrue(done(ReminderKind.LUNCH, lunchToday))
        assertFalse(done(ReminderKind.DINNER, lunchToday))
        assertFalse(done(ReminderKind.BREAKFAST, lunchToday))
        assertFalse(done(ReminderKind.LUNCH, DayActivity(meals = listOf(day.minusDays(1) to Meal.LUNCH))))
        // A snack does not count as dinner.
        assertFalse(done(ReminderKind.DINNER, DayActivity(meals = listOf(day to Meal.SNACK))))
    }

    @Test
    fun aWorkoutStartedOrFinishedThatDaySkipsTheWorkoutReminder() {
        assertFalse(done(ReminderKind.WORKOUT, DayActivity()))
        // In progress, started today.
        assertTrue(done(ReminderKind.WORKOUT, DayActivity(workouts = listOf(ms(day, 7, 0) to null))))
        // Started last night, finished after midnight.
        assertTrue(done(ReminderKind.WORKOUT, DayActivity(workouts = listOf(ms(day.minusDays(1), 23, 30) to ms(day, 0, 40)))))
        // Yesterday's, finished yesterday.
        assertFalse(done(ReminderKind.WORKOUT, DayActivity(workouts = listOf(ms(day.minusDays(1), 18, 0) to ms(day.minusDays(1), 19, 0)))))
    }

    @Test
    fun otherActivityDoesNotSkipAReminder() {
        val busy = DayActivity(weighings = listOf(ms(day, 8, 0)), workouts = listOf(ms(day, 9, 0) to ms(day, 10, 0)))
        assertFalse(done(ReminderKind.BREAKFAST, busy))
        assertFalse(done(ReminderKind.WEIGHT, DayActivity(workouts = busy.workouts, meals = listOf(day to Meal.BREAKFAST))))
        assertFalse(done(ReminderKind.WORKOUT, DayActivity(weighings = busy.weighings)))
    }
}
