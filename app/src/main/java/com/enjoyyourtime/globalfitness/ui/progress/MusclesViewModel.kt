package com.enjoyyourtime.globalfitness.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import com.enjoyyourtime.globalfitness.training.data.MuscleMapMode
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import com.enjoyyourtime.globalfitness.training.data.TrainingSettings
import com.enjoyyourtime.globalfitness.training.domain.BodyReadings
import com.enjoyyourtime.globalfitness.training.domain.BodyShapeEstimate
import com.enjoyyourtime.globalfitness.training.domain.BodyShapeModel
import com.enjoyyourtime.globalfitness.training.domain.ExerciseHistory
import com.enjoyyourtime.globalfitness.training.domain.LoadModel
import com.enjoyyourtime.globalfitness.training.domain.MuscleStats
import com.enjoyyourtime.globalfitness.training.model.Exercise
import com.enjoyyourtime.globalfitness.training.model.LoadUnit
import com.enjoyyourtime.globalfitness.training.model.Muscle
import com.enjoyyourtime.globalfitness.training.model.Workout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import com.enjoyyourtime.globalfitness.ui.BodyHistory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

data class MusclesUiState(
    val loaded: Boolean = false,
    val loadError: String? = null,
    /** Any workout at all (in progress included): without one the page shows how to start. */
    val hasWorkouts: Boolean = false,
    val now: Long = 0L,
    val period: StrengthPeriod = StrengthPeriod.M3,
    val snapshots: Map<Muscle, MuscleSnapshot> = emptyMap(),
    /** The body figure's shape now (see [BodyShapeModel]). */
    val shape: BodyShapeEstimate = BodyShapeEstimate.NONE,
    /** The shape at [pastAt] to compare with; null when the data does not go back far enough. */
    val pastShape: BodyShapeEstimate? = null,
    val pastAt: Long? = null,
)

/**
 * Body map statistics for Progreso → Músculos and Hoy's weekly card (activity scoped, shared by
 * both). What depends on the data alone ([History]) is computed when the workouts or the weighings
 * change; weekly sets, strength, recovery and the figure every minute while observed, since they move
 * with the clock. The weighings ([BodyHistory]) give the body weight that bodyweight exercises and
 * assisted machines really move (see [LoadModel]) and the body composition that shapes the figure
 * (see [BodyShapeModel]).
 */
class MusclesViewModel(
    private val repository: TrainingRepository,
    private val settings: TrainingSettings,
    /** The weighings read once for every screen (null until first read). */
    bodyHistory: Flow<BodyHistory?>,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    /** Last mode chosen on the body map (persisted). */
    val mode: StateFlow<MuscleMapMode> = settings.mapMode

    /** Unit the loads of the recent exercises are shown in. */
    val loadUnit: StateFlow<LoadUnit> = settings.loadUnit

    private val period = MutableStateFlow(StrengthPeriod.M3)

    private val ticks = flow {
        while (true) {
            emit(clock())
            delay(TICK_MS)
        }
    }

    private val body = bodyHistory.filterNotNull()
        .distinctUntilChanged { a, b -> a.sameData(b) }
        .map { Body(it.readings, it.load) }

    private val inputs = combine(
        repository.loaded,
        repository.loadError,
        repository.workouts,
        repository.exercises,
        body,
    ) { loaded, error, workouts, exercises, b -> Inputs(loaded, error, workouts, exercises, b) }

    /** What only the data gives is computed once per change of it; the clock's part every tick. */
    val state: StateFlow<MusclesUiState> =
        combine(inputs.map { input -> input to History.of(input) }, period, ticks) { (input, history), p, now -> compute(input, history, p, now) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MusclesUiState())

    fun setMode(mode: MuscleMapMode) = settings.setMapMode(mode)

    fun setPeriod(p: StrengthPeriod) {
        period.value = p
    }

    /**
     * What the weighings give: their body composition (read with the profile once per change, not
     * every tick) and the loads of bodyweight exercises.
     */
    internal class Body(val readings: BodyReadings, val load: LoadModel)

    internal data class Inputs(
        val loaded: Boolean,
        val error: String?,
        val workouts: List<Workout>,
        val exercises: Map<String, Exercise>,
        val body: Body,
    ) {
        val load: LoadModel get() = body.load
        val lookup: (String) -> Exercise = { id -> exercises[id] ?: TrainingRepository.unknownExercise(id) }
    }

    /**
     * What the statistics take from the data alone, not from the clock: each muscle's recent exercises,
     * when the data starts, and the past figure, kept while its moment stays (it moves once a day).
     * Null while the data loads. Used by one flow at a time (not thread safe).
     */
    internal class History private constructor(
        private val input: Inputs,
        val exercises: Map<Muscle, List<MuscleExercise>>,
        val firstDataAt: Long?,
    ) {
        private var pastShapeAt: Long? = null
        private var pastShape: BodyShapeEstimate? = null

        fun pastShape(at: Long): BodyShapeEstimate {
            val cached = pastShape
            if (cached != null && pastShapeAt == at) return cached
            return BodyShapeModel.at(at, input.body.readings, input.workouts, input.lookup, input.load).also {
                pastShape = it
                pastShapeAt = at
            }
        }

        companion object {
            fun of(input: Inputs): History? {
                if (!input.loaded) return null
                val lookup = input.lookup
                val sessions = ExerciseHistory.allSessions(input.workouts, exercises = lookup, load = input.load)
                return History(
                    input = input,
                    exercises = Muscle.entries.associateWith { m -> MuscleMapLogic.recentExercises(m, sessions, lookup) },
                    firstDataAt = BodyShapeModel.firstDataAt(input.body.readings, input.workouts),
                )
            }
        }
    }

    companion object {
        private val TICK_MS = Duration.ofMinutes(1).toMillis()
        private val DAY_MS = Duration.ofDays(1).toMillis()

        /** How far back the figure is compared: three months, or since the data starts if it is newer. */
        const val COMPARE_MONTHS = 3
        private const val COMPARE_DAYS = 30L * COMPARE_MONTHS

        /** Less history than this is no evolution worth showing. */
        private val MIN_COMPARE_MS = Duration.ofDays(14).toMillis()

        /**
         * Where the full comparison starts: the local midnight [COMPARE_DAYS] days before [now]'s
         * day. Anchored to the day, the past figure stays put while the page is open instead of
         * moving with the clock (and crossing a shape step, cross-fading by itself).
         */
        fun compareFrom(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(COMPARE_DAYS).atStartOfDay(zone).toInstant().toEpochMilli()

        /**
         * The moment the figure is compared with: [compareFrom], or [firstDataAt] when the data starts
         * later; null without data or with less than [MIN_COMPARE_MS] of it.
         */
        internal fun pastAt(firstDataAt: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? =
            firstDataAt?.let { first -> maxOf(compareFrom(now, zone), first) }?.takeIf { it <= now - MIN_COMPARE_MS }

        /** The page at [now]: [history] is [History.of] of [input] (only the clock's part is computed here). */
        internal fun compute(input: Inputs, history: History?, period: StrengthPeriod, now: Long): MusclesUiState {
            if (!input.loaded || history == null) return MusclesUiState(loadError = input.error, period = period, now = now)
            val workouts = input.workouts
            val lookup = input.lookup
            val weekly = MuscleStats.weekly(workouts, lookup, now)
            val strength = MuscleStats.strength(workouts, lookup, from = now - period.days * DAY_MS, to = now + 1, load = input.load)
            val recovery = MuscleStats.recovery(workouts, lookup, now)
            val snapshots = Muscle.entries.associateWith { m ->
                MuscleSnapshot(
                    muscle = m,
                    volume = weekly.getValue(m),
                    strength = strength.getValue(m),
                    recovery = recovery.getValue(m),
                    exercises = history.exercises.getValue(m),
                )
            }
            val shape = BodyShapeModel.at(now, input.body.readings, workouts, lookup, input.load)
            val pastAt = pastAt(history.firstDataAt, now)
            return MusclesUiState(
                loaded = true,
                hasWorkouts = workouts.isNotEmpty(),
                now = now,
                period = period,
                snapshots = snapshots,
                shape = shape,
                pastShape = pastAt?.let(history::pastShape),
                pastAt = pastAt,
            )
        }

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as GlobalFitnessApp
                MusclesViewModel(
                    app.container.training.repository,
                    app.container.training.settings,
                    app.container.bodyHistory,
                )
            }
        }
    }
}
