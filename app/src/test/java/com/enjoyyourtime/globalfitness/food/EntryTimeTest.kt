package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.food.domain.EntryTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class EntryTimeTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val newYork = ZoneId.of("America/New_York")

    private fun at(text: String, zone: ZoneId): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun local(at: Long, zone: ZoneId): LocalDateTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), zone)

    @Test
    fun anEntryLoggedWhileTravellingKeepsItsDayAndTime() {
        // Eaten at 00:30 on 11 January in Madrid (+01:00); the phone is now in New York, where it was still the 10th.
        val eatenAt = at("2026-01-11T00:30", madrid)
        val zone = EntryTime.zoneOf(eatenAt, 3600, newYork)
        assertEquals(ZoneOffset.ofHours(1), zone)
        assertEquals(LocalDateTime.parse("2026-01-11T00:30"), local(eatenAt, zone))
        // The same day FoodEntry.localDate and the Health Connect export use (the stored offset).
        assertEquals(LocalDate.of(2026, 1, 11), local(eatenAt, ZoneOffset.ofTotalSeconds(3600)).toLocalDate())
        // A time picked for it stays in that zone, so the stored offset does not change.
        val moved = LocalDate.of(2026, 1, 11).atTime(LocalTime.of(13, 0)).atZone(zone).toInstant().toEpochMilli()
        assertEquals(3600, EntryTime.offsetAt(moved, zone))
    }

    @Test
    fun anEntryLoggedHereFollowsThePhonesZoneAcrossDaylightSaving() {
        // Logged on 24 October at 23:30 in summer time (+02:00); summer time ends on the 25th.
        val eatenAt = at("2026-10-24T23:30", madrid)
        assertEquals(7200, EntryTime.offsetAt(eatenAt, madrid))
        val zone = EntryTime.zoneOf(eatenAt, 7200, madrid)
        assertEquals(madrid, zone)
        // Moved to the 26th (winter time): still 23:30 on the wall clock, with the winter offset.
        val moved = LocalDate.of(2026, 10, 26).atTime(LocalTime.of(23, 30)).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.parse("2026-10-26T23:30"), local(moved, madrid))
        assertEquals(3600, EntryTime.offsetAt(moved, zone))
    }

    @Test
    fun anOffsetEqualToThePhonesUsesThePhonesZone() {
        val eatenAt = at("2026-03-01T08:00", ZoneOffset.ofHours(-5))
        assertEquals(newYork, EntryTime.zoneOf(eatenAt, -5 * 3600, newYork))
        // In summer time New York is -04:00: an entry stored at -05:00 then is from elsewhere.
        val july = at("2026-07-01T08:00", ZoneOffset.ofHours(-5))
        assertEquals(ZoneOffset.ofHours(-5), EntryTime.zoneOf(july, -5 * 3600, newYork))
    }

    @Test
    fun aNewEntryForAPastDayTakesTheSameTimeOfDay() {
        val now = at("2026-10-26T10:15", madrid)
        // Today or later: now.
        assertEquals(now, EntryTime.eatenAtFor(LocalDate.of(2026, 10, 26), now, madrid))
        assertEquals(now, EntryTime.eatenAtFor(LocalDate.of(2026, 10, 27), now, madrid))
        // Before the daylight-saving change: 10:15 on that day's wall clock.
        val past = EntryTime.eatenAtFor(LocalDate.of(2026, 10, 24), now, madrid)
        assertEquals(LocalDateTime.parse("2026-10-24T10:15"), local(past, madrid))
        assertEquals(7200, EntryTime.offsetAt(past, madrid))
    }
}
