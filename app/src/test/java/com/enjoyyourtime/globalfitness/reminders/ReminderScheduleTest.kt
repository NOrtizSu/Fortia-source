package com.enjoyyourtime.globalfitness.reminders

import com.enjoyyourtime.globalfitness.food.domain.FoodMath
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderScheduleTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val newYork = ZoneId.of("America/New_York")
    private val minute = 60_000L

    private fun ms(date: LocalDate, h: Int, m: Int, zone: ZoneId = madrid) = ZonedDateTime.of(date, LocalTime.of(h, m), zone).toInstant().toEpochMilli()

    private fun on(kind: ReminderKind, h: Int, m: Int, days: Weekdays = Weekdays.ALL) =
        ReminderSettings().with(kind, ReminderConfig(enabled = true, time = LocalTime.of(h, m), days = days))

    /** Every kind turned on at [at]. */
    private fun armedSince(at: Long) = ReminderKind.entries.associateWith { ReminderMark(armedAt = at) }

    // ---- days and moments --------------------------------------------------------------------

    @Test
    fun weekdaysKeepTheChosenDays() {
        val days = Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
        assertTrue(DayOfWeek.MONDAY in days)
        assertFalse(DayOfWeek.TUESDAY in days)
        assertTrue(DayOfWeek.SUNDAY in days.with(DayOfWeek.SUNDAY, true))
        assertFalse(DayOfWeek.MONDAY in days.with(DayOfWeek.MONDAY, false))
        assertTrue(Weekdays.ALL.isAll)
        assertTrue(Weekdays.NONE.isEmpty)
        assertTrue(Weekdays.of(*DayOfWeek.entries.toTypedArray()).isAll)
    }

    @Test
    fun aDayOffHasNoReminderButMealsRemindEveryDay() {
        val monday = LocalDate.of(2026, 11, 16)
        val workout = ReminderConfig(true, LocalTime.of(18, 0), Weekdays.of(DayOfWeek.TUESDAY))
        assertNull(ReminderSchedule.slotOn(ReminderKind.WORKOUT, workout, monday, madrid))
        assertEquals(ms(monday.plusDays(1), 18, 0), ReminderSchedule.slotOn(ReminderKind.WORKOUT, workout, monday.plusDays(1), madrid)?.at)
        val lunch = ReminderConfig(true, LocalTime.of(13, 30), Weekdays.NONE)
        assertEquals(ms(monday, 13, 30), ReminderSchedule.slotOn(ReminderKind.LUNCH, lunch, monday, madrid)?.at)
    }

    @Test
    fun nextSkipsDaysOffAndWrapsTheWeek() {
        // Friday 2026-11-20 at 19:00, workout on Mondays and Wednesdays at 18:00: next is Monday.
        val friday = LocalDate.of(2026, 11, 20)
        val settings = on(ReminderKind.WORKOUT, 18, 0, Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        val next = ReminderSchedule.next(settings, emptyMap(), ms(friday, 19, 0), madrid)
        assertEquals(LocalDate.of(2026, 11, 23), next?.date)
        assertEquals(ms(LocalDate.of(2026, 11, 23), 18, 0), next?.at)
    }

    @Test
    fun noDayChosenOrAllOffMeansNoReminder() {
        val day = LocalDate.of(2026, 11, 16)
        assertNull(ReminderSchedule.next(ReminderSettings(), emptyMap(), ms(day, 7, 0), madrid))
        assertNull(ReminderSchedule.next(on(ReminderKind.WEIGHT, 8, 0, Weekdays.NONE), emptyMap(), ms(day, 7, 0), madrid))
    }

    @Test
    fun theEarliestKindComesFirst() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.DINNER, 21, 0)
            .with(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(8, 0), Weekdays.ALL))
            .with(ReminderKind.LUNCH, ReminderConfig(true, LocalTime.of(14, 0), Weekdays.ALL))
        val next = ReminderSchedule.next(settings, emptyMap(), ms(day, 9, 0), madrid)
        assertEquals(ReminderKind.LUNCH, next?.kind)
    }

    // ---- daylight saving ---------------------------------------------------------------------

    @Test
    fun aTimeSkippedBySpringForwardMovesForwardByTheGap() {
        // 2026-03-29 in Madrid: 02:00 jumps to 03:00, so 02:30 does not exist.
        val day = LocalDate.of(2026, 3, 29)
        val slot = ReminderSchedule.slotOn(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(2, 30), Weekdays.ALL), day, madrid)
        assertEquals(LocalDateTime.of(2026, 3, 29, 1, 30).toInstant(ZoneOffset.UTC).toEpochMilli(), slot?.at)
        // Never before the time on the clock: 03:30 local.
        assertEquals(LocalTime.of(3, 30), java.time.Instant.ofEpochMilli(slot!!.at).atZone(madrid).toLocalTime())
    }

    @Test
    fun aTimeRepeatedByFallBackIsTheFirstOfTheTwo() {
        // 2026-10-25 in Madrid: 03:00 goes back to 02:00, so 02:30 happens twice.
        val day = LocalDate.of(2026, 10, 25)
        val settings = on(ReminderKind.WEIGHT, 2, 30)
        val first = LocalDateTime.of(2026, 10, 25, 0, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(first, ReminderSchedule.slotOn(ReminderKind.WEIGHT, settings[ReminderKind.WEIGHT], day, madrid)?.at)
        val marks = mapOf(ReminderKind.WEIGHT to ReminderMark(handledEpochDay = day.toEpochDay()))
        // The second 02:30 (an hour later) is the same day: nothing more.
        assertTrue(ReminderSchedule.decide(settings, marks, first + 3_600_000L + minute, madrid).fire.isEmpty())
    }

    // ---- time zones, clock changes, no double fire ------------------------------------------

    @Test
    fun movingWestDoesNotRemindTheSameDayAgain() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.WEIGHT, 8, 0)
        val firedAt = ms(day, 8, 5)
        val decision = ReminderSchedule.decide(settings, emptyMap(), firedAt, madrid)
        assertEquals(listOf(day), decision.fire.map { it.date })
        val marks = mapOf(ReminderKind.WEIGHT to ReminderMark(handledEpochDay = day.toEpochDay()))
        // 08:05 in Madrid is 02:05 in New York, same date: 08:00 there is still to come but already reminded.
        assertTrue(ReminderSchedule.decide(settings, marks, firedAt + 6 * 3_600_000L, newYork).fire.isEmpty())
        val next = ReminderSchedule.next(settings, marks, firedAt, newYork)
        assertEquals(day.plusDays(1), next?.date)
        assertEquals(ms(day.plusDays(1), 8, 0, newYork), next?.at)
    }

    @Test
    fun movingEastRemindsAtTheNewLocalTime() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.WEIGHT, 8, 0)
        // 07:00 in New York is 13:00 in Madrid: today's 08:00 in Madrid is gone (more than an hour ago).
        val now = ms(day, 13, 0)
        val decision = ReminderSchedule.decide(settings, armedSince(ms(day, 0, 0)), now, madrid)
        assertTrue(decision.fire.isEmpty())
        assertEquals(listOf(day), decision.missed.map { it.date })
    }

    @Test
    fun aClockSetBackDoesNotRemindAgain() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.WEIGHT, 8, 0)
        val marks = mapOf(ReminderKind.WEIGHT to ReminderMark(handledEpochDay = day.toEpochDay()))
        // Shown at 08:00, then the clock goes back to 07:30 and later reaches 08:00 again.
        assertEquals(day.plusDays(1), ReminderSchedule.next(settings, marks, ms(day, 7, 30), madrid)?.date)
        assertTrue(ReminderSchedule.decide(settings, marks, ms(day, 8, 1), madrid).fire.isEmpty())
    }

    @Test
    fun aClockSetForwardRemindsOnceWithinTheGrace() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.WEIGHT, 8, 0)
        // The alarm was for 08:00; the clock jumps from 07:50 to 08:20.
        val decision = ReminderSchedule.decide(settings, emptyMap(), ms(day, 8, 20), madrid)
        assertEquals(1, decision.fire.size)
    }

    @Test
    fun turnedOnAfterTheTimeWaitsForTheNextDay() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.WEIGHT, 8, 0)
        val marks = mapOf(ReminderKind.WEIGHT to ReminderMark(armedAt = ms(day, 8, 10)))
        assertTrue(ReminderSchedule.decide(settings, marks, ms(day, 8, 10), madrid).fire.isEmpty())
        assertEquals(day.plusDays(1), ReminderSchedule.next(settings, marks, ms(day, 8, 10), madrid)?.date)
    }

    @Test
    fun aReminderTooLateIsDroppedNotShown() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.LUNCH, 13, 30)
        val late = ReminderSchedule.decide(settings, armedSince(ms(day, 0, 0)), ms(day, 13, 30) + ReminderSchedule.GRACE_MS + minute, madrid)
        assertTrue(late.fire.isEmpty())
        assertEquals(1, late.missed.size)
        val inTime = ReminderSchedule.decide(settings, emptyMap(), ms(day, 13, 30) + ReminderSchedule.GRACE_MS, madrid)
        assertEquals(1, inTime.fire.size)
    }

    @Test
    fun aMealReminderEndsWhenTheNextMealsTimeComes() {
        val day = LocalDate.of(2026, 11, 16)
        fun expires(kind: ReminderKind, h: Int, m: Int): Long {
            val config = ReminderConfig(true, LocalTime.of(h, m), Weekdays.ALL)
            return ReminderSchedule.expiresAt(checkNotNull(ReminderSchedule.slotOn(kind, config, day, madrid)), config, madrid)
        }
        // Breakfast at 10:30 ends at 11:00 (lunch), lunch at 15:00 at 16:00 (snack), dinner at 23:00 at midnight.
        assertEquals(ms(day, 11, 0), expires(ReminderKind.BREAKFAST, 10, 30))
        assertEquals(ms(day, 16, 0), expires(ReminderKind.LUNCH, 15, 0))
        assertEquals(ms(day.plusDays(1), 0, 0), expires(ReminderKind.DINNER, 23, 0))
        // Far from the next meal: the grace ends first.
        assertEquals(ms(day, 8, 0) + ReminderSchedule.GRACE_MS, expires(ReminderKind.BREAKFAST, 8, 0))
        // A lunch reminder set early (10:00) lasts until the snack's time, not until lunch starts.
        assertEquals(ms(day, 12, 0), expires(ReminderKind.LUNCH, 10, 0))
        // One set inside a later meal's time (lunch at 17:00, snack time) lasts until dinner's.
        assertEquals(ms(day, 19, 0), expires(ReminderKind.LUNCH, 17, 0))
        assertEquals(ms(day, 19, 30), expires(ReminderKind.LUNCH, 18, 0))
        // The weigh-in and the workout only have the grace.
        assertEquals(ms(day, 23, 0) + ReminderSchedule.GRACE_MS, expires(ReminderKind.WEIGHT, 23, 0))
    }

    @Test
    fun aDinnerReminderIsNotShownAfterMidnight() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.DINNER, 23, 50)
        assertEquals(listOf(day), ReminderSchedule.decide(settings, emptyMap(), ms(day, 23, 58), madrid).fire.map { it.date })
        val after = ReminderSchedule.decide(settings, emptyMap(), ms(day.plusDays(1), 0, 5), madrid)
        assertTrue(after.fire.isEmpty())
        assertEquals(listOf(day), after.missed.map { it.date })
    }

    @Test
    fun aWeighInOrWorkoutWithNoDayIsOff() {
        val none = ReminderSettings().with(ReminderKind.WORKOUT, ReminderConfig(true, LocalTime.of(18, 0), Weekdays.NONE))
        assertFalse(none.anyOn)
        assertTrue(none.onKinds.isEmpty())
        // A meal ignores the days.
        val lunch = ReminderSettings().with(ReminderKind.LUNCH, ReminderConfig(true, LocalTime.of(13, 0), Weekdays.NONE))
        assertEquals(listOf(ReminderKind.LUNCH), lunch.onKinds)
    }

    @Test
    fun marksInTheFutureAreBroughtBackToThePresent() {
        val day = LocalDate.of(2026, 11, 16)
        val now = ms(day, 9, 0)
        val future = mapOf(ReminderKind.WEIGHT to ReminderMark(handledEpochDay = day.plusDays(3).toEpochDay(), armedAt = now + 3 * 86_400_000L))
        val clamped = ReminderSchedule.clamp(future, now, madrid).getValue(ReminderKind.WEIGHT)
        assertEquals(day.toEpochDay(), clamped.handledEpochDay)
        assertEquals(now, clamped.armedAt)
        // Tomorrow reminds again (unclamped, it would wait three days).
        val settings = on(ReminderKind.WEIGHT, 8, 0)
        assertEquals(day.plusDays(1), ReminderSchedule.next(settings, ReminderSchedule.clamp(future, now, madrid), now, madrid)?.date)
        assertEquals(day.plusDays(4), ReminderSchedule.next(settings, future, now, madrid)?.date)
        // Marks in the past stay as they are.
        val past = mapOf(ReminderKind.WEIGHT to ReminderMark(handledEpochDay = day.minusDays(1).toEpochDay(), armedAt = now - 1))
        assertEquals(past, ReminderSchedule.clamp(past, now, madrid))
    }

    @Test
    fun yesterdayIsMissedWhenTodayIsDue() {
        val day = LocalDate.of(2026, 11, 16)
        val settings = on(ReminderKind.WEIGHT, 0, 10)
        val decision = ReminderSchedule.decide(settings, emptyMap(), ms(day, 0, 20), madrid)
        assertEquals(listOf(day), decision.fire.map { it.date })
        assertEquals(listOf(day.minusDays(1)), decision.missed.map { it.date })
    }

    // ---- alarms: at most a checkpoint and the reminder ---------------------------------------

    @Test
    fun theAlarmIsTheReminderWhenNearElseOneCheckpointBeforeIt() {
        val now = 1_000_000_000L
        val lead = ReminderSchedule.FINAL_LEAD_MS
        assertEquals(now + 10 * minute, ReminderSchedule.alarmAt(now, now + 10 * minute))
        assertEquals(now + lead, ReminderSchedule.alarmAt(now, now + lead))
        for (far in listOf(lead + minute, 2 * 60 * minute, 23 * 60 * minute, 7 * 24 * 60 * minute)) {
            val checkpoint = ReminderSchedule.alarmAt(now, now + far)
            assertEquals(now + far - lead, checkpoint)
            // From the checkpoint (never early), the reminder itself is next.
            assertEquals(now + far, ReminderSchedule.alarmAt(checkpoint, now + far))
        }
    }

    @Test
    fun defaultMealTimesBelongToTheirMeal() {
        for (kind in ReminderKind.MEALS) {
            assertEquals(kind.meal, FoodMath.mealFor(kind.defaultTime))
        }
    }

    @Test
    fun everythingIsOffByDefault() {
        assertFalse(ReminderSettings().anyOn)
        ReminderKind.entries.forEach { assertFalse(ReminderSettings()[it].enabled) }
    }
}
