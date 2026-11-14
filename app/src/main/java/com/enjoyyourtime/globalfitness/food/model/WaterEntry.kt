package com.enjoyyourtime.globalfitness.food.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * One drink of water: when, in which time zone (the day it counts for is the local date there, like
 * a meal's) and how many millilitres. Kept in food.db next to the meals, backed up and written to
 * Health Connect the same way. Drinks logged as foods are not water.
 */
data class WaterEntry(
    val id: String,
    val drunkAt: Long,
    val zoneOffsetSeconds: Int,
    val ml: Int,
    val createdAt: Long,
    val updatedAt: Long,
) {
    /** The calendar day it belongs to: the local date where it was drunk. */
    val localDate: LocalDate
        get() = Instant.ofEpochMilli(drunkAt).atOffset(ZoneOffset.ofTotalSeconds(zoneOffsetSeconds)).toLocalDate()
}
