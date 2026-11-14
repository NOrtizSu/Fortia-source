package com.enjoyyourtime.globalfitness.reminders

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The schedule against a model of Android's delivery that does not share the scheduler's
 * assumptions: what the documentation states for inexact `setAndAllowWhileIdle` alarms on Android
 * 12+ (never early, within an hour), the App Standby Buckets' alarms per rolling hour (WORKING_SET
 * 10, FREQUENT 2, RARE 1) and Doze's once per nine minutes. Within those bounds the model delivers
 * on time, as late as allowed, or anywhere in between (seeded).
 */
class ReminderDeliveryTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val minute = 60_000L
    private val hour = 60 * minute

    private fun ms(date: LocalDate, h: Int, m: Int) = ZonedDateTime.of(date, LocalTime.of(h, m), madrid).toInstant().toEpochMilli()

    private enum class Bucket(val perHour: Int?) { ACTIVE(null), WORKING_SET(10), FREQUENT(2), RARE(1) }

    private enum class Timing { ON_TIME, LATEST, RANDOM }

    /** Android's side: when an alarm set at [setAt] for [trigger] is delivered, given the earlier deliveries. */
    private class AndroidModel(val bucket: Bucket, val timing: Timing, val doze: Boolean, seed: Int = 7) {
        private val random = Random(seed)
        val delivered = mutableListOf<Long>()

        fun deliveryOf(trigger: Long): Long {
            // Android 12+: never before the trigger, within an hour of it (alarms page).
            var t = when (timing) {
                Timing.ON_TIME -> trigger
                Timing.LATEST -> trigger + 60 * 60_000L
                Timing.RANDOM -> trigger + random.nextLong(0, 60 * 60_000L + 1)
            }
            // Doze: allow-while-idle alarms at most once per nine minutes.
            if (doze) delivered.lastOrNull()?.let { t = maxOf(t, it + 9 * 60_000L) }
            // The bucket's quota per rolling hour: wait until the oldest delivery of the hour leaves it.
            val quota = bucket.perHour
            if (quota != null) {
                while (true) {
                    val inHour = delivered.filter { it > t - 60 * 60_000L && it <= t }
                    if (inHour.size < quota) break
                    t = inHour.first() + 60 * 60_000L
                }
            }
            return t
        }
    }

    private data class Shown(val slot: ReminderSlot, val at: Long)

    /** What the app does ([Reminders.run]) and what it set, with the wall clock that Android follows. */
    private inner class Phone(var settings: ReminderSettings, start: Long, val android: AndroidModel) {
        var marks: Map<ReminderKind, ReminderMark> = ReminderKind.entries.associateWith { ReminderMark(armedAt = start - 1) }
        val shown = mutableListOf<Shown>()
        val missed = mutableListOf<ReminderSlot>()

        /** The pending alarm: its trigger and the reminder it was set for. */
        var pending: Pair<Long, ReminderSlot>? = null

        /** Alarms delivered per reminder (kind and day). */
        val alarmsPerSlot = mutableMapOf<Pair<ReminderKind, LocalDate>, Int>()

        fun run(now: Long) {
            val clamped = ReminderSchedule.clamp(marks, now, madrid)
            val decision = ReminderSchedule.decide(settings, clamped, now, madrid)
            decision.fire.forEach { shown += Shown(it, now) }
            missed += decision.missed
            marks = clamped.toMutableMap().apply {
                for ((kind, slots) in (decision.fire + decision.missed).groupBy { it.kind }) {
                    put(kind, getValue(kind).copy(handledEpochDay = slots.maxOf { it.date.toEpochDay() }))
                }
            }
            val next = ReminderSchedule.next(settings, marks, now, madrid)
            pending = next?.let { ReminderSchedule.alarmAt(now, it.at) to it }
        }

        fun edit(now: Long, kind: ReminderKind, config: ReminderConfig) {
            settings = settings.with(kind, config)
            marks = marks + (kind to marks.getValue(kind).copy(armedAt = now))
            run(now)
        }

        /** Runs until [end]; [events] are app-side moments (an edit, a clock change: TIME_SET runs the app). */
        fun simulate(start: Long, end: Long, events: Map<Long, (Long) -> Long> = emptyMap()): Phone {
            var now = start
            run(now)
            val queue = events.toSortedMap()
            var guard = 0
            while (true) {
                check(guard++ < 5_000) { "too many alarms" }
                val alarm = pending?.let { (trigger, slot) -> android.deliveryOf(trigger) to slot }
                val event = queue.entries.firstOrNull()
                if (event != null && (alarm == null || event.key <= alarm.first)) {
                    queue.remove(event.key)
                    now = event.value(event.key)
                    run(now)
                    continue
                }
                if (alarm == null || alarm.first > end) break
                now = alarm.first
                android.delivered += now
                alarmsPerSlot.merge(alarm.second.kind to alarm.second.date, 1, Int::plus)
                run(now)
            }
            return this
        }
    }

    private val everyKind = ReminderSettings()
        .with(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(7, 30), Weekdays.ALL))
        .with(ReminderKind.BREAKFAST, ReminderConfig(true, LocalTime.of(8, 30), Weekdays.ALL))
        .with(ReminderKind.LUNCH, ReminderConfig(true, LocalTime.of(13, 30), Weekdays.ALL))
        .with(ReminderKind.WORKOUT, ReminderConfig(true, LocalTime.of(18, 0), Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)))
        .with(ReminderKind.DINNER, ReminderConfig(true, LocalTime.of(21, 0), Weekdays.ALL))

    /** Every reminder of the week shown once, never early, within [maxLate], none dropped; at most two alarms each. */
    private fun assertWeek(phone: Phone, expected: Int, maxLate: Long) {
        assertTrue("dropped: ${phone.missed}", phone.missed.isEmpty())
        assertEquals(expected, phone.shown.size)
        assertEquals(phone.shown.size, phone.shown.map { it.slot.kind to it.slot.date }.toSet().size)
        phone.shown.forEach { s ->
            assertTrue("early ${s.slot}", s.at >= s.slot.at)
            assertTrue("${s.slot} late by ${(s.at - s.slot.at) / minute} min", s.at - s.slot.at <= maxLate)
        }
        phone.alarmsPerSlot.forEach { (slot, n) -> assertTrue("$slot: $n alarms", n <= 2) }
    }

    @Test
    fun everyBucketShowsEveryReminderOfTheWeekWithinTheGrace() {
        val start = ms(LocalDate.of(2026, 11, 16), 0, 0)
        val end = ms(LocalDate.of(2026, 11, 22), 23, 59)
        for (bucket in Bucket.entries) {
            for (timing in Timing.entries) {
                for (doze in listOf(false, true)) {
                    val phone = Phone(everyKind, start, AndroidModel(bucket, timing, doze)).simulate(start, end)
                    // 4 daily kinds x 7 days + 2 workouts, each within the hour of Android 12+'s bound.
                    assertWeek(phone, 30, hour)
                }
            }
        }
    }

    @Test
    fun onTimeDeliveryShowsEachReminderAtItsMinute() {
        val start = ms(LocalDate.of(2026, 11, 16), 0, 0)
        val phone = Phone(everyKind, start, AndroidModel(Bucket.ACTIVE, Timing.ON_TIME, doze = false)).simulate(start, ms(LocalDate.of(2026, 11, 22), 23, 59))
        assertWeek(phone, 30, 0)
        // A checkpoint and the reminder: two alarms each.
        assertTrue(phone.alarmsPerSlot.values.all { it == 2 })
    }

    @Test
    fun aWeekWithTheSpringDaylightSavingChange() {
        // 2026-03-29 in Madrid: 02:00 jumps to 03:00. A weigh-in at 02:30 that night comes at 03:30.
        val settings = everyKind.with(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(2, 30), Weekdays.ALL))
        val start = ms(LocalDate.of(2026, 3, 26), 0, 0)
        val end = ms(LocalDate.of(2026, 4, 1), 23, 59)
        for (timing in Timing.entries) {
            val phone = Phone(settings, start, AndroidModel(Bucket.FREQUENT, timing, doze = true)).simulate(start, end)
            assertWeek(phone, 4 * 7 + 2, ReminderSchedule.GRACE_MS)
            val gapDay = phone.shown.single { it.slot.kind == ReminderKind.WEIGHT && it.slot.date == LocalDate.of(2026, 3, 29) }
            assertEquals(LocalTime.of(3, 30), Instant.ofEpochMilli(gapDay.slot.at).atZone(madrid).toLocalTime())
            // Every other day keeps its local times.
            phone.shown.filter { it.slot.kind == ReminderKind.LUNCH }.forEach {
                assertEquals(LocalTime.of(13, 30), Instant.ofEpochMilli(it.slot.at).atZone(madrid).toLocalTime())
            }
        }
    }

    @Test
    fun aWeekWithTheAutumnChangeRemindsTheRepeatedHourOnce() {
        // 2026-10-25 in Madrid: 03:00 goes back to 02:00, 02:30 happens twice.
        val settings = everyKind.with(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(2, 30), Weekdays.ALL))
        val start = ms(LocalDate.of(2026, 10, 22), 0, 0)
        val end = ms(LocalDate.of(2026, 10, 28), 23, 59)
        for (timing in Timing.entries) {
            val phone = Phone(settings, start, AndroidModel(Bucket.WORKING_SET, timing, doze = true)).simulate(start, end)
            assertWeek(phone, 4 * 7 + 2, ReminderSchedule.GRACE_MS)
            assertEquals(1, phone.shown.count { it.slot.kind == ReminderKind.WEIGHT && it.slot.date == LocalDate.of(2026, 10, 25) })
        }
    }

    @Test
    fun aClockSetAheadThenBackDoesNotStopTheNextDays() {
        val settings = ReminderSettings().with(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(8, 0), Weekdays.ALL))
        val day = LocalDate.of(2026, 11, 16)
        val start = ms(day, 0, 0)
        val threeDays = 3 * 24 * hour
        // At 08:30 the clock is set three days ahead (that day's 08:00 shows), at 08:40 (wall: +3 days) back again.
        val events = mapOf<Long, (Long) -> Long>(
            ms(day, 8, 30) to { t -> t + threeDays },
            ms(day, 8, 40) + threeDays to { t -> t - threeDays },
        )
        val phone = Phone(settings, start, AndroidModel(Bucket.ACTIVE, Timing.ON_TIME, doze = false))
            .simulate(start, ms(day.plusDays(2), 23, 59), events)
        val days = phone.shown.map { it.slot.date }
        assertEquals(listOf(day, day.plusDays(3), day.plusDays(1), day.plusDays(2)), days)
    }

    @Test
    fun editingAReminderWhileItsAlarmIsPendingRemindsAtTheNewTimeOnly() {
        val settings = ReminderSettings().with(ReminderKind.WORKOUT, ReminderConfig(true, LocalTime.of(18, 0), Weekdays.ALL))
        val day = LocalDate.of(2026, 11, 16)
        val start = ms(day, 12, 0)
        lateinit var phone: Phone
        // At 17:50 (the 17:45 checkpoint went off, the 18:00 alarm is pending) it is moved to 19:00.
        val events = mapOf<Long, (Long) -> Long>(
            ms(day, 17, 50) to { t -> t.also { phone.edit(it, ReminderKind.WORKOUT, ReminderConfig(true, LocalTime.of(19, 0), Weekdays.ALL)) } },
        )
        phone = Phone(settings, start, AndroidModel(Bucket.FREQUENT, Timing.ON_TIME, doze = false))
        phone.simulate(start, ms(day, 23, 0), events)
        assertEquals(listOf(ms(day, 19, 0)), phone.shown.map { it.at })
        assertTrue(phone.missed.isEmpty())
    }

    @Test
    fun twoKindsAtTheSameMinuteShareTheirAlarms() {
        val settings = ReminderSettings()
            .with(ReminderKind.WEIGHT, ReminderConfig(true, LocalTime.of(8, 0), Weekdays.ALL))
            .with(ReminderKind.BREAKFAST, ReminderConfig(true, LocalTime.of(8, 0), Weekdays.ALL))
        val day = LocalDate.of(2026, 11, 16)
        val start = ms(day, 0, 0)
        for (timing in Timing.entries) {
            val android = AndroidModel(Bucket.RARE, timing, doze = true)
            val phone = Phone(settings, start, android).simulate(start, ms(day, 23, 0))
            assertEquals(setOf(ReminderKind.WEIGHT, ReminderKind.BREAKFAST), phone.shown.map { it.slot.kind }.toSet())
            // Both at the same delivery, from at most two alarms in all.
            assertEquals(1, phone.shown.map { it.at }.toSet().size)
            assertTrue(android.delivered.size <= 2)
        }
    }

    @Test
    fun aLateMealReminderIsDroppedOnceTheNextMealsTimeHasCome() {
        // Breakfast at 10:30 ends at 11:00: an hour late it is not shown.
        val settings = ReminderSettings().with(ReminderKind.BREAKFAST, ReminderConfig(true, LocalTime.of(10, 30), Weekdays.ALL))
        val day = LocalDate.of(2026, 11, 16)
        val start = ms(day, 0, 0)
        val phone = Phone(settings, start, AndroidModel(Bucket.ACTIVE, Timing.LATEST, doze = false)).simulate(start, ms(day, 23, 0))
        assertTrue(phone.shown.isEmpty())
        assertEquals(listOf(day), phone.missed.map { it.date })
    }
}
