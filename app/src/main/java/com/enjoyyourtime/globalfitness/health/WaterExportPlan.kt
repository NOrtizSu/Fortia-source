package com.enjoyyourtime.globalfitness.health

import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Volume
import com.enjoyyourtime.globalfitness.food.data.ExportLedgerEntry
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import java.time.Instant
import java.time.ZoneOffset

/** A drink as a Health Connect hydration record (pure values; [WaterExportPlanner.buildRecord] makes the record). */
data class PlannedHydration(
    val entryId: String,
    val clientRecordId: String,
    /** The drink's updatedAt: a newer version is stored over the old one. */
    val version: Long,
    val start: Long,
    val end: Long,
    val zoneOffsetSeconds: Int,
    val ml: Int,
)

data class WaterExportPlan(
    /** Records to write (new drinks, and drinks restored with a new version). */
    val writes: List<PlannedHydration>,
    /** Drinks whose record goes (deleted in the app or through the cloud backup), by entry id. */
    val deletes: List<String>,
    /** Records of this install in Health Connect after the run. */
    val savedCount: Int,
) {
    val isEmpty: Boolean get() = writes.isEmpty() && deletes.isEmpty()
}

/**
 * What to write to and delete from Health Connect for the drinks of water (pure, unit-tested), with the
 * meals' rules ([FoodExportPlanner]) and a ledger of its own (`hc_water_export` in food.db):
 * - a drink is written when the ledger does not have its current version and the switch is on;
 * - a ledger row whose drink is gone is deleted from Health Connect;
 * - turning the switch off stops writing and deletes nothing.
 * Hydration is only ever written: the app never reads other apps' drinks (they would count twice).
 */
object WaterExportPlanner {
    const val CLIENT_ID_PREFIX = "fortia-water-"

    /** Short span of a drink (Health Connect needs the end after the start). */
    const val RECORD_SPAN_MS = 60_000L

    /** connect-client's limit of a hydration record's volume. */
    const val MAX_ML = 100_000

    fun clientRecordId(entryId: String): String = CLIENT_ID_PREFIX + entryId

    fun plan(water: List<WaterEntry>, ledger: Map<String, ExportLedgerEntry>, writeEnabled: Boolean): WaterExportPlan {
        val live = water.associateBy { it.id }
        val writes = if (writeEnabled) {
            water.filter { ledger[it.id]?.version != it.updatedAt && it.ml in 1..MAX_ML }.map(::planned)
        } else {
            emptyList()
        }
        val deletes = ledger.keys.filter { it !in live }
        val saved = ledger.keys.count { it in live } + writes.count { it.entryId !in ledger }
        return WaterExportPlan(writes, deletes, saved)
    }

    fun planned(w: WaterEntry) = PlannedHydration(
        entryId = w.id,
        clientRecordId = clientRecordId(w.id),
        version = w.updatedAt,
        start = w.drunkAt,
        end = w.drunkAt + RECORD_SPAN_MS,
        zoneOffsetSeconds = w.zoneOffsetSeconds,
        ml = w.ml,
    )

    /** The record of [p], entered by hand in the app (like the meals). */
    fun buildRecord(p: PlannedHydration): HydrationRecord {
        val offset = ZoneOffset.ofTotalSeconds(p.zoneOffsetSeconds)
        return HydrationRecord(
            startTime = Instant.ofEpochMilli(p.start),
            startZoneOffset = offset,
            endTime = Instant.ofEpochMilli(p.end),
            endZoneOffset = offset,
            volume = Volume.milliliters(p.ml.toDouble()),
            metadata = Metadata.manualEntry(p.clientRecordId, p.version),
        )
    }
}
