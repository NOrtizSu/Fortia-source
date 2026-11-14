package com.enjoyyourtime.globalfitness.ui.progress

import com.enjoyyourtime.globalfitness.data.Measurement
import com.enjoyyourtime.globalfitness.data.MeasurementSource
import com.enjoyyourtime.globalfitness.data.Profile
import com.enjoyyourtime.globalfitness.data.Sex
import com.enjoyyourtime.globalfitness.scale.DeviceComposition
import com.enjoyyourtime.globalfitness.training.catalog.ExerciseCatalog
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import com.enjoyyourtime.globalfitness.training.domain.BodyReadings
import com.enjoyyourtime.globalfitness.training.domain.BodySample
import com.enjoyyourtime.globalfitness.training.domain.BodyShapeModel
import com.enjoyyourtime.globalfitness.training.domain.BodyweightTimeline
import com.enjoyyourtime.globalfitness.training.domain.ExerciseHistory
import com.enjoyyourtime.globalfitness.training.domain.LoadModel
import com.enjoyyourtime.globalfitness.training.domain.MuscleStats
import com.enjoyyourtime.globalfitness.training.model.Exercise
import com.enjoyyourtime.globalfitness.training.model.Muscle
import com.enjoyyourtime.globalfitness.training.model.Workout
import com.enjoyyourtime.globalfitness.training.model.WorkoutEntry
import com.enjoyyourtime.globalfitness.training.model.WorkoutSet
import com.enjoyyourtime.globalfitness.ui.BodyHistory
import com.enjoyyourtime.globalfitness.ui.Entry
import com.enjoyyourtime.globalfitness.ui.compositionOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import kotlin.random.Random

/**
 * The calculations shared at start (one body composition per weighing for every screen, the muscle map's
 * history part computed once per change of the data) give exactly what each screen computed before, on
 * generated histories. The "legacy" functions below are the code as it was.
 */
class SharedCalculationsTest {
    private val day = Duration.ofDays(1).toMillis()
    private val hour = Duration.ofHours(1).toMillis()
    private val exercises = TrainingRepository.buildExercises(ExerciseCatalog.all, emptyList(), emptyMap())
    private val exerciseIds = listOf(
        "barbell_bench_press", "lat_pulldown_machine", "barbell_back_squat", "barbell_curl", "pull_up", "push_up",
        "chin_up", "assisted_pull_up_machine", "leg_press_machine", "no_longer_in_the_catalog",
    )

    private fun profile(sex: Sex, heightCm: Double) = Profile(1, "Test", sex, LocalDate.of(1988, 5, 17), heightCm, 72.0, 0, 0)

    private fun measurements(random: Random, start: Long, count: Int): List<Measurement> {
        var t = start
        return List(count) { i ->
            t += (random.nextInt(1, 72) * hour)
            // Some on the same moment (stable order matters), some without the scale's composition or impedance.
            if (random.nextInt(10) == 0) t -= random.nextInt(0, 2) * hour
            val withComposition = random.nextInt(3) != 0
            Measurement(
                id = i.toLong(),
                profileId = 1,
                timestamp = t,
                weightKg = 60.0 + random.nextDouble() * 40.0,
                impedance = if (random.nextBoolean()) random.nextInt(350, 650) else null,
                scaleKey = "k$i",
                source = if (random.nextInt(5) == 0) MeasurementSource.MANUAL else MeasurementSource.SCALE,
                composition = if (!withComposition) {
                    null
                } else {
                    DeviceComposition(
                        fatPercent = if (random.nextInt(4) == 0) null else 8.0 + random.nextDouble() * 30.0,
                        muscleKg = if (random.nextBoolean()) 40.0 + random.nextDouble() * 25.0 else null,
                    )
                },
            )
        }
    }

    private fun workouts(random: Random, start: Long, end: Long): List<Workout> {
        val result = ArrayList<Workout>()
        var t = start
        var ids = 0
        while (t < end) {
            val entries = List(random.nextInt(1, 5)) {
                val id = exerciseIds[random.nextInt(exerciseIds.size)]
                WorkoutEntry(
                    "e${ids++}",
                    id,
                    List(random.nextInt(1, 5)) {
                        WorkoutSet(
                            "s${ids++}",
                            weightKg = if (random.nextInt(4) == 0) null else 5.0 + random.nextInt(0, 30) * 2.5,
                            reps = random.nextInt(3, 15),
                            done = random.nextInt(8) != 0,
                            doneAt = t + random.nextInt(0, 60) * 60_000L,
                        )
                    },
                )
            }
            // The last one may still be in progress.
            val ended = if (t + 3 * day >= end && random.nextBoolean()) null else t + hour
            result += Workout("w${ids++}", t, ended, null, null, t, entries)
            t += random.nextInt(1, 4) * day + random.nextInt(0, 12) * hour
        }
        return result
    }

    // ---- The code as it was --------------------------------------------------------------------

    private fun legacyEntries(profile: Profile?, list: List<Measurement>): List<Entry> =
        if (profile == null) emptyList() else list.map { Entry(it, profile.compositionOf(it)) }

    private fun legacySamples(profile: Profile, list: List<Measurement>, imported: Set<Long>): List<BodySample> = list.map { m ->
        profile.compositionOf(m).let { c -> BodySample(m.timestamp, m.weightKg, c.fatPercent, c.muscleKg, imported = m.id in imported) }
    }

    private fun legacyCompute(input: MusclesViewModel.Inputs, period: StrengthPeriod, now: Long): MusclesUiState {
        if (!input.loaded) return MusclesUiState(loadError = input.error, period = period, now = now)
        val workouts = input.workouts
        val lookup: (String) -> Exercise = { id -> input.exercises[id] ?: TrainingRepository.unknownExercise(id) }
        val weekly = MuscleStats.weekly(workouts, lookup, now)
        val strength = MuscleStats.strength(workouts, lookup, from = now - period.days * day, to = now + 1, load = input.load)
        val recovery = MuscleStats.recovery(workouts, lookup, now)
        val sessions = ExerciseHistory.allSessions(workouts, exercises = lookup, load = input.load)
        val snapshots = Muscle.entries.associateWith { m ->
            MuscleSnapshot(
                muscle = m,
                volume = weekly.getValue(m),
                strength = strength.getValue(m),
                recovery = recovery.getValue(m),
                exercises = MuscleMapLogic.recentExercises(m, sessions, lookup),
            )
        }
        val readings = input.body.readings
        val shape = BodyShapeModel.at(now, readings, workouts, lookup, input.load)
        val pastAt = MusclesViewModel.pastAt(BodyShapeModel.firstDataAt(readings, workouts), now)
        return MusclesUiState(
            loaded = true,
            hasWorkouts = workouts.isNotEmpty(),
            now = now,
            period = period,
            snapshots = snapshots,
            shape = shape,
            pastShape = pastAt?.let { BodyShapeModel.at(it, readings, workouts, lookup, input.load) },
            pastAt = pastAt,
        )
    }

    private fun assertSameReadings(expected: BodyReadings, actual: BodyReadings, times: List<Long>) {
        assertEquals(expected.firstAt, actual.firstAt)
        for (t in times) {
            assertEquals(
                expected.recent(t, BodyShapeModel.SMOOTHING_READINGS, BodyShapeModel.SMOOTHING_WINDOW_MS, BodyShapeModel.MAX_READING_AGE_MS),
                actual.recent(t, BodyShapeModel.SMOOTHING_READINGS, BodyShapeModel.SMOOTHING_WINDOW_MS, BodyShapeModel.MAX_READING_AGE_MS),
            )
        }
    }

    // ---- Tests -----------------------------------------------------------------------------------

    @Test
    fun theSharedBodyHistoryReadsEveryWeighingAsEachScreenDid() {
        val start = 900 * day
        for (seed in 1..40) {
            val random = Random(seed)
            val list = measurements(random, start, random.nextInt(0, 120))
            val profile = if (seed % 7 == 0) null else profile(if (seed % 2 == 0) Sex.FEMALE else Sex.MALE, 150.0 + random.nextInt(0, 50))
            val history = BodyHistory.of(loaded = true, profile = profile, measurements = list)

            // Hoy / Cuerpo (MainViewModel).
            assertEquals(legacyEntries(profile, list), history.entries)
            // The muscle map's figure and the loads of bodyweight exercises (MusclesViewModel, TrainingViewModel).
            val times = (0..40).map { start + it * 4 * day } + list.map { it.timestamp }
            assertSameReadings(BodyShapeModel.readings(list, profile), history.readings, times)
            val legacyLoad = LoadModel(BodyweightTimeline.fromMeasurements(list))
            val bodyweight = exercises.getValue("pull_up")
            val assisted = exercises.getValue("assisted_pull_up_machine")
            for (t in times) {
                val set = WorkoutSet("s", weightKg = 10.0, reps = 8, done = true, doneAt = t)
                assertEquals(legacyLoad.loadKg(bodyweight, set, t), history.load.loadKg(bodyweight, set, t))
                assertEquals(legacyLoad.loadKg(assisted, set, t), history.load.loadKg(assisted, set, t))
            }
            // The achievements' body samples (TrainingViewModel).
            if (profile != null) {
                val imported = list.filter { it.id % 3 == 0L }.mapTo(HashSet()) { it.id }
                assertEquals(legacySamples(profile, list, imported), history.bodySamples(imported))
            }
        }
    }

    @Test
    fun aChangeOfTheLoadedFlagOrTheProfileAloneReadsOnlyWhatItMust() {
        val random = Random(3)
        val list = measurements(random, 100 * day, 30)
        val profile = profile(Sex.MALE, 180.0)
        val first = BodyHistory.of(loaded = false, profile = profile, measurements = list)
        val loaded = BodyHistory.of(loaded = true, profile = profile, measurements = list, previous = first)
        assertTrue(loaded.loaded)
        assertSame(first.entries, loaded.entries)
        assertSame(first.load, loaded.load)
        assertTrue(first.sameData(loaded))

        val taller = profile.copy(heightCm = 190.0)
        val changed = BodyHistory.of(loaded = true, profile = taller, measurements = list, previous = loaded)
        assertSame(loaded.load, changed.load)
        assertNotSame(loaded.entries, changed.entries)
        assertEquals(legacyEntries(taller, list), changed.entries)

        val more = list + measurements(random, list.last().timestamp, 2)
        val added = BodyHistory.of(loaded = true, profile = taller, measurements = more, previous = changed)
        assertNotSame(changed.load, added.load)
        assertEquals(legacyEntries(taller, more), added.entries)
    }

    @Test
    fun theMuscleMapComputedInTwoPartsIsTheSameAtEveryTick() {
        for (seed in 1..12) {
            val random = Random(100 + seed)
            val start = 1_000 * day
            val end = start + random.nextInt(10, 300) * day
            val list = measurements(random, start - 30 * day, random.nextInt(0, 80))
            val profile = if (seed % 5 == 0) null else profile(if (seed % 2 == 0) Sex.FEMALE else Sex.MALE, 172.0)
            val history = BodyHistory.of(loaded = true, profile = profile, measurements = list)
            val input = MusclesViewModel.Inputs(
                loaded = true,
                error = null,
                workouts = workouts(random, start, end),
                exercises = exercises,
                body = MusclesViewModel.Body(history.readings, history.load),
            )
            val part = MusclesViewModel.History.of(input)
            // A tick a minute over a few hours, then across days (the past figure's moment moves at midnight).
            val ticks = (0..180).map { end + it * 60_000L } + (1..20).map { end + it * 7 * hour }
            for (period in StrengthPeriod.entries) {
                for (now in ticks) {
                    assertEquals("seed $seed at $now", legacyCompute(input, period, now), MusclesViewModel.compute(input, part, period, now))
                }
            }
        }
    }

    @Test
    fun whileLoadingTheMuscleMapIsEmptyAsBefore() {
        val input = MusclesViewModel.Inputs(false, "error", emptyList(), exercises, MusclesViewModel.Body(BodyReadings.NONE, LoadModel.WITHOUT_BODYWEIGHT))
        val part = MusclesViewModel.History.of(input)
        assertEquals(legacyCompute(input, StrengthPeriod.M3, 5L), MusclesViewModel.compute(input, part, StrengthPeriod.M3, 5L))
    }
}
