package com.enjoyyourtime.globalfitness.ui.training

import com.enjoyyourtime.globalfitness.training.data.SetEditBuffer
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import com.enjoyyourtime.globalfitness.training.live.RestTimers
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind
import com.enjoyyourtime.globalfitness.training.model.Workout
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Finishing a workout in progress, or leaving a past one, for [TrainingViewModel]: what it asks
 * about first ([check]) and the closing itself ([close]), both after what was just typed is stored
 * ([typed]). Without Android, so it is tested.
 */
internal class WorkoutClosing(
    private val repo: TrainingRepository,
    private val typed: SetEditBuffer,
    private val rest: RestTimers,
    private val kindOf: (String) -> ExerciseKind,
    /** The workout lasting at least the time its timed sets log (see TrainingViewModel.fitDuration). */
    private val fit: (Workout, Long) -> Workout,
    private val now: () -> Long,
) {
    /**
     * What finishing [workoutId] has to ask about, once the values just typed are stored (a value
     * typed a moment ago fills its set); null when the workout no longer exists.
     */
    suspend fun check(workoutId: String): FinishCheck? {
        typed.flush()
        val w = repo.workout(workoutId) ?: return null
        return FinishCheck(WorkoutUiEdits.unfinishedFilled(w, kindOf), w.doneSets, w.entries.isNotEmpty())
    }

    /**
     * Filled-in sets that were not ticked are completed or dropped as chosen, empty planned sets are
     * dropped, and a workout without any completed set is deleted (null). Finishing (or leaving a
     * past workout) also makes it last at least the time its timed sets log: their times may have
     * been typed after they were ticked. Not cancellable: a page that closes meanwhile never leaves
     * the workout half closed.
     */
    suspend fun close(workoutId: String, unfinished: UnfinishedSets?): Workout? = withContext(NonCancellable) {
        // The values just typed are part of what is finished.
        typed.flush()
        val current = repo.workout(workoutId) ?: return@withContext null
        rest.clear(workoutId)
        val tidy = { w: Workout ->
            val at = now()
            val completed = if (unfinished == UnfinishedSets.COMPLETE) WorkoutUiEdits.completeFilled(w, kindOf, at) else w
            val cleaned = WorkoutUiEdits.dropUnfinished(completed).copy(
                name = completed.name?.trim()?.ifEmpty { null },
                note = completed.note?.trim()?.ifEmpty { null },
            )
            if (cleaned.doneSets > 0) fit(cleaned, at) else cleaned
        }
        // In one write: never tidied but still in progress.
        if (current.inProgress) return@withContext repo.finishWorkout(workoutId, prepare = tidy)
        repo.updateWorkout(workoutId, tidy)
        val saved = repo.workout(workoutId) ?: return@withContext null
        if (saved.doneSets > 0) return@withContext saved
        repo.deleteWorkout(workoutId)
        null
    }
}
