package com.enjoyyourtime.globalfitness.reminders

import com.enjoyyourtime.globalfitness.food.domain.FoodMath
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** One reminder on one local day, at [at] (epoch ms). */
data class ReminderSlot(val kind: ReminderKind, val date: LocalDate, val at: Long)

/** What to do at a moment: slots to show now (if still useful), and slots too late to show (marked as handled). */
data class ReminderDecision(val fire: List<ReminderSlot>, val missed: List<ReminderSlot>)

/**
 * When the reminders go off. Pure Kotlin: the clock and the time zone are parameters.
 *
 * A reminder's moment is its time on a local day in the current zone. A time that a daylight-saving
 * change skips (02:30 on the night the clock jumps from 02:00 to 03:00) is moved forward by the gap
 * (03:30); a time that happens twice (the clock goes back) is the first of the two. Each day reminds
 * once at most ([ReminderMark.handledEpochDay]).
 *
 * ## The alarms, and how late Android may deliver them
 *
 * The app has no exact-alarm permission, so every alarm is `setAndAllowWhileIdle` (inexact, goes off
 * in Doze, never before its time). What the Android documentation says about how late it can be:
 *
 * - Android 12+ (API 31+), developer.android.com/develop/background-work/services/alarms: an inexact
 *   alarm is invoked "within one hour of the supplied trigger time, unless any battery-saving
 *   restrictions are in effect such as battery saver or Doze".
 * - Android 8 to 11 (API 26 to 30): only "never before the trigger time"; no upper bound is
 *   documented (the platform's heuristic lets an alarm slide by up to 3/4 of the time between
 *   setting it and its moment, so a far alarm can slide far).
 * - App Standby Buckets (Android 9+, developer.android.com/topic/performance/power/power-details):
 *   alarms per hour, on battery only: ACTIVE no limit, WORKING_SET 10, FREQUENT 2, RARE 1,
 *   RESTRICTED (Android 12+) 1 per day. An alarm over the quota waits until the rolling hour frees
 *   one: up to an hour more.
 * - Doze (developer.android.com/training/monitoring-device-state/doze-standby): allow-while-idle
 *   alarms "no more than once per nine minutes, per app" (power-details: 7 per hour); the AlarmManager
 *   reference says about 15 minutes in deep idle.
 *
 * So the plan per reminder is at most two alarms, at least [FINAL_LEAD_MS] apart: a checkpoint at
 * [FINAL_LEAD_MS] before the moment (set when the moment is further away), then the reminder itself
 * (set at most [FINAL_LEAD_MS] ahead, so the platform's 3/4 heuristic keeps it within about 11 minutes
 * when nothing else holds it). A checkpoint that comes late, after the moment, shows the reminder at
 * once (no second alarm). Reminders at the same minute share their alarms.
 *
 * Worst cases on Android 12+. The documentation bounds each alarm by an hour and leaves the bucket
 * quotas open-ended (an alarm over the quota "waits"), so on paper FREQUENT and RARE could add up to
 * an hour more. ReminderDeliveryTest's model of those rules (every bucket but RESTRICTED, Doze's
 * nine minutes, deliveries anywhere within the hour) shows at most an hour in every bucket: each
 * alarm is set when the previous one is delivered, so the deliveries a quota counts are all before
 * its trigger and free their slot within that same hour; the test asserts it. Usually it is minutes.
 * RESTRICTED (one alarm a day), battery saver and Android 8 to 11 have no documented bound: a reminder
 * arriving later than [GRACE_MS] is dropped there. [GRACE_MS] is two hours (the hour above with the
 * same again as margin for what the documentation leaves open), and a meal reminder also ends when
 * the next meal's time comes ([expiresAt]).
 */
object ReminderSchedule {
    /** Shown at most this long after its time (twice the worst delay of the non-restricted buckets); later it is dropped. */
    const val GRACE_MS = 2 * 60 * 60_000L

    /** The checkpoint comes this long before a reminder, and the last alarm is set at most this far ahead. */
    const val FINAL_LEAD_MS = 15 * 60_000L

    /** How many days ahead the next reminder is looked for (a week covers every enabled day). */
    private const val LOOKAHEAD_DAYS = 8L

    /** The moment of [kind]'s reminder on [date] in [zone], or null when it does not remind that day. */
    fun slotOn(kind: ReminderKind, config: ReminderConfig, date: LocalDate, zone: ZoneId): ReminderSlot? {
        if (!config.remindsOn(kind, date.dayOfWeek)) return null
        // ZonedDateTime.of moves a time in a gap forward by the gap and picks the earlier offset in an overlap.
        val at = ZonedDateTime.of(date, config.time, zone).toInstant().toEpochMilli()
        return ReminderSlot(kind, date, at)
    }

    /**
     * Until when [slot] is still worth showing: [GRACE_MS] after its time and, for a meal, no later
     * than the start of the next meal of the day ([FoodMath.mealFor]: a lunch reminder ends when the
     * snack's time comes, a dinner reminder at midnight).
     */
    fun expiresAt(slot: ReminderSlot, config: ReminderConfig, zone: ZoneId): Long {
        val grace = slot.at + GRACE_MS
        val meal = slot.kind.meal ?: return grace
        val time = config.time
        // The meal at the reminder's own time may already be a later one (lunch reminded at 17:00).
        val threshold = maxOf(meal.ordinal, FoodMath.mealFor(time).ordinal)
        val start = time.toSecondOfDay() / 60 + 1
        val next = (start until 24 * 60).firstOrNull { m -> FoodMath.mealFor(LocalTime.of(m / 60, m % 60)).ordinal > threshold }
        val end = if (next != null) {
            ZonedDateTime.of(slot.date, LocalTime.of(next / 60, next % 60), zone)
        } else {
            slot.date.plusDays(1).atStartOfDay(zone)
        }
        return minOf(grace, end.toInstant().toEpochMilli())
    }

    /**
     * [marks] as they can be trusted at [now]: a day handled or a moment armed in the future (the
     * clock was set ahead, then corrected) is brought back to the present, so it blocks nothing beyond today.
     */
    fun clamp(marks: Map<ReminderKind, ReminderMark>, now: Long, zone: ZoneId): Map<ReminderKind, ReminderMark> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        return marks.mapValues { (_, m) ->
            ReminderMark(
                handledEpochDay = m.handledEpochDay?.let { minOf(it, today) },
                armedAt = minOf(m.armedAt, now),
            )
        }
    }

    private fun open(slot: ReminderSlot, mark: ReminderMark): Boolean =
        (mark.handledEpochDay == null || slot.date.toEpochDay() > mark.handledEpochDay) && slot.at > mark.armedAt

    /**
     * The reminders whose moment has come by [now] and that were not handled yet (yesterday's and
     * today's, in [zone]): until [expiresAt] they fire, later they are missed. Pass [clamp]ed marks.
     */
    fun decide(settings: ReminderSettings, marks: Map<ReminderKind, ReminderMark>, now: Long, zone: ZoneId): ReminderDecision {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val fire = mutableListOf<ReminderSlot>()
        val missed = mutableListOf<ReminderSlot>()
        for (kind in ReminderKind.entries) {
            val config = settings[kind]
            val mark = marks[kind] ?: ReminderMark()
            // Oldest first: only the latest slot of a kind may fire, an earlier one is missed.
            val slots = listOf(today.minusDays(1), today)
                .mapNotNull { slotOn(kind, config, it, zone) }
                .filter { it.at <= now && open(it, mark) }
            slots.forEachIndexed { i, slot ->
                if (i == slots.lastIndex && now <= expiresAt(slot, config, zone)) fire += slot else missed += slot
            }
        }
        return ReminderDecision(fire, missed)
    }

    /** The next reminder still to come after [now] (the earliest of all kinds), or null when none is on. Pass [clamp]ed marks. */
    fun next(settings: ReminderSettings, marks: Map<ReminderKind, ReminderMark>, now: Long, zone: ZoneId): ReminderSlot? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return ReminderKind.entries.mapNotNull { kind ->
            val config = settings[kind]
            if (!config.isOn(kind)) return@mapNotNull null
            val mark = marks[kind] ?: ReminderMark()
            (-1L..LOOKAHEAD_DAYS).asSequence()
                .mapNotNull { slotOn(kind, config, today.plusDays(it), zone) }
                .firstOrNull { it.at > now && open(it, mark) }
        }.minWithOrNull(compareBy({ it.at }, { it.kind.ordinal }))
    }

    /**
     * When to set the alarm for a reminder at [slotAt]: the reminder itself when it is at most
     * [FINAL_LEAD_MS] away, otherwise the checkpoint [FINAL_LEAD_MS] before it. Never more than two
     * alarms per reminder: the checkpoint comes no earlier than its time, so from it the reminder is
     * at most [FINAL_LEAD_MS] away (or already due).
     */
    fun alarmAt(now: Long, slotAt: Long): Long =
        if (slotAt - now <= FINAL_LEAD_MS) slotAt else slotAt - FINAL_LEAD_MS
}
