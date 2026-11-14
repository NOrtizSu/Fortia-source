package com.enjoyyourtime.globalfitness.ui

import com.enjoyyourtime.globalfitness.data.Measurement
import com.enjoyyourtime.globalfitness.data.Profile
import com.enjoyyourtime.globalfitness.training.domain.BodyReadings
import com.enjoyyourtime.globalfitness.training.domain.BodySample
import com.enjoyyourtime.globalfitness.training.domain.BodyShapeModel
import com.enjoyyourtime.globalfitness.training.domain.BodyweightTimeline
import com.enjoyyourtime.globalfitness.training.domain.LoadModel

/**
 * The selected profile's weighings read once for every screen (Hoy and Cuerpo, the achievements, the
 * muscle map): each one's body composition, the readings of the body figure and the weight sets move.
 * Built on a background thread by the app container when the profile or the weighings change.
 */
class BodyHistory private constructor(
    val loaded: Boolean,
    val profile: Profile?,
    /** The repository's list itself: readers compare it by identity with the current one. */
    val measurements: List<Measurement>,
    /** [measurements] with their composition (none without a profile). */
    val entries: List<Entry>,
    /** The weighings with body fat for the body figure ([BodyShapeModel.readings]). */
    val readings: BodyReadings,
    /** Body weight over time for the loads of bodyweight exercises (depends on the weighings only). */
    val load: LoadModel,
) {
    /** Same profile and the same list of weighings: nothing derived from them changed. */
    fun sameData(other: BodyHistory): Boolean = profile == other.profile && measurements === other.measurements

    /** The weighings as the achievements read them ([imported]: ids that came from a CSV file). */
    fun bodySamples(imported: Set<Long>): List<BodySample> = entries.map { (m, c) ->
        BodySample(m.timestamp, m.weightKg, c.fatPercent, c.muscleKg, imported = m.id in imported)
    }

    companion object {
        /**
         * The history of [measurements] read with [profile]; what [previous] already read from the same
         * data is reused (a change of [loaded] alone, or of the profile alone, reads nothing again).
         */
        fun of(loaded: Boolean, profile: Profile?, measurements: List<Measurement>, previous: BodyHistory? = null): BodyHistory {
            val sameList = previous != null && previous.measurements === measurements
            val load = if (sameList) previous!!.load else LoadModel(BodyweightTimeline.fromMeasurements(measurements))
            if (sameList && previous!!.profile == profile) return BodyHistory(loaded, profile, measurements, previous.entries, previous.readings, load)
            if (profile == null) return BodyHistory(loaded, null, measurements, emptyList(), BodyReadings.NONE, load)
            val compositions = measurements.map { profile.compositionOf(it) }
            return BodyHistory(
                loaded = loaded,
                profile = profile,
                measurements = measurements,
                entries = measurements.zip(compositions) { m, c -> Entry(m, c) },
                readings = BodyShapeModel.readings(measurements, compositions),
                load = load,
            )
        }
    }
}
