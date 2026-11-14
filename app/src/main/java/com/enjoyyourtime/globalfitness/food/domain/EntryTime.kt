package com.enjoyyourtime.globalfitness.food.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Where an entry's time lives. A logged entry belongs to the local day and time where it was eaten
 * ([com.enjoyyourtime.globalfitness.food.model.FoodEntry.localDate], its stored offset), whatever the
 * phone's zone is now; a new entry takes the phone's zone.
 */
object EntryTime {
    /** A new entry for [day]: [now] for today (or later), else the same time of day on that day, in [zone]. */
    fun eatenAtFor(day: LocalDate, now: Long, zone: ZoneId): Long {
        val current = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        if (day >= current.toLocalDate()) return now
        return day.atTime(current.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * The zone a logged entry's day and time are shown and edited in: the phone's [phone] zone when
     * the entry was logged in it (its offset then is the stored one, so a change of date across a
     * daylight-saving change keeps the wall-clock time), else the entry's own stored offset (logged
     * while travelling: it stays on the day and at the time where it was eaten).
     *
     * Known limit, accepted: the stored offset is fixed, so an entry from another zone whose date is
     * moved across that place's own daylight-saving change keeps its old offset (its time there is one
     * hour off). The app stores an offset, not the place's zone, so it cannot know that change.
     */
    fun zoneOf(eatenAt: Long, offsetSeconds: Int, phone: ZoneId): ZoneId =
        if (phone.rules.getOffset(Instant.ofEpochMilli(eatenAt)).totalSeconds == offsetSeconds) phone else ZoneOffset.ofTotalSeconds(offsetSeconds)

    /** The UTC offset to store for an entry eaten at [eatenAt] in [zone]. */
    fun offsetAt(eatenAt: Long, zone: ZoneId): Int = zone.rules.getOffset(Instant.ofEpochMilli(eatenAt)).totalSeconds
}
