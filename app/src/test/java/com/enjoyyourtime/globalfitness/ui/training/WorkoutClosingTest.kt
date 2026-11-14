package com.enjoyyourtime.globalfitness.ui.training

import com.enjoyyourtime.globalfitness.training.FakeTrainingStore
import com.enjoyyourtime.globalfitness.training.data.SetEditBuffer
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import com.enjoyyourtime.globalfitness.training.data.WorkoutEdits
import com.enjoyyourtime.globalfitness.training.live.RestTimers
import com.enjoyyourtime.globalfitness.training.model.ExerciseKind
import com.enjoyyourtime.globalfitness.training.model.Workout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the workout page does within the 400 ms a typed value waits ([SetEditBuffer]): ticking,
 * removing, finishing. The view model needs Android; these are its steps, with the same buffer
 * and a real repository (TrainingViewModel flushes the buffer before each of them the same way).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutClosingTest {
    private var now = 1_000_000L
    private var nextId = 0
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    private class Setup(val repo: TrainingRepository, val typed: SetEditBuffer, val rest: RestTimers, val closing: WorkoutClosing)

    private fun TestScope.setup(): Setup {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }
        val repo = TrainingRepository(FakeTrainingStore(), scope, io = dispatcher, compute = dispatcher, clock = { now }, newId = { "id${nextId++}" })
        val typed = SetEditBuffer(scope) { id, transform -> repo.updateWorkout(id, transform) }
        val rest = RestTimers { now }
        val closing = WorkoutClosing(repo, typed, rest, { ExerciseKind.WEIGHT_REPS }, { w, _ -> w }, { now })
        return Setup(repo, typed, rest, closing)
    }

    /** A workout in progress with one exercise and two planned, empty sets. */
    private suspend fun Setup.started(): Workout {
        val w = repo.startWorkout()
        return repo.updateWorkout(w.id) { WorkoutEdits.addExercise(it, "barbell_bench_press", emptyList()) { "id${nextId++}" } }!!
            .let { repo.updateWorkout(it.id) { x -> WorkoutEdits.addSet(x, x.entries.single().id) { "id${nextId++}" } }!! }
    }

    @Test
    fun finishingRightAfterTypingAsksAboutTheSetJustFilled() = runTest {
        val s = setup()
        advanceUntilIdle()
        val w = s.started()
        val entry = w.entries.single()
        val (first, second) = entry.sets
        s.repo.updateWorkout(w.id) { WorkoutEdits.setDone(it, entry.id, first.id, true, now) }
        // Reps typed into the second set; Finish tapped 100 ms later, before the values are stored.
        s.typed.type(w.id, entry.id, second.id) { it.copy(weightKg = 60.0, reps = 10) }
        assertFalse(s.typed.isEmpty)
        val check = s.closing.check(w.id)!!
        assertEquals("the set just filled is asked about", 1, check.unfinishedFilled)
        assertEquals(0, WorkoutUiEdits.unfinishedFilled(w, { ExerciseKind.WEIGHT_REPS }))
        assertTrue(s.typed.isEmpty)
    }

    @Test
    fun aFinishWithinThePauseKeepsWhatWasTyped() = runTest {
        val s = setup()
        advanceUntilIdle()
        val w = s.started()
        val entry = w.entries.single()
        val (first, second) = entry.sets
        s.rest.start(w.id, 90)
        s.repo.updateWorkout(w.id) { WorkoutEdits.setDone(it, entry.id, first.id, true, now) }
        s.typed.type(w.id, entry.id, first.id) { it.copy(weightKg = 80.0, reps = 8) }
        s.typed.type(w.id, entry.id, second.id) { it.copy(weightKg = 82.5, reps = 6) }
        now += 60_000
        val finished = s.closing.close(w.id, UnfinishedSets.COMPLETE)!!
        assertNotNull(finished.endedAt)
        assertEquals(listOf(80.0, 82.5), finished.entries.single().sets.map { it.weightKg })
        assertTrue("completed as chosen", finished.entries.single().sets.all { it.done })
        assertNull("its rest goes with it", s.rest.state.value)
        assertEquals(finished, s.repo.workout(w.id))
        // Nothing waits to land on the finished workout later.
        advanceUntilIdle()
        assertEquals(finished, s.repo.workout(w.id))
    }

    @Test
    fun aFinishWithoutCompletedSetsDeletesItTypedValuesIncluded() = runTest {
        val s = setup()
        advanceUntilIdle()
        val w = s.started()
        val entry = w.entries.single()
        s.typed.type(w.id, entry.id, entry.sets.first().id) { it.copy(reps = 5) }
        assertNull(s.closing.close(w.id, UnfinishedSets.DISCARD))
        assertNull(s.repo.workout(w.id))
        advanceUntilIdle()
        assertNull("the typed value does not bring it back", s.repo.workout(w.id))
    }

    @Test
    fun aTickOrARemovalRightAfterTypingKeepsTheValue() = runTest {
        val s = setup()
        advanceUntilIdle()
        val w = s.started()
        val entry = w.entries.single()
        val (first, second) = entry.sets
        // Reps typed, then the set ticked at once: the view model flushes, then ticks.
        s.typed.type(w.id, entry.id, first.id) { it.copy(reps = 12) }
        s.typed.flush()
        val ticked = s.repo.updateWorkout(w.id) { WorkoutEdits.setDone(it, entry.id, first.id, true, now) }!!
        assertEquals(12, ticked.entries.single().sets.first().reps)
        assertTrue(ticked.entries.single().sets.first().done)
        // A value typed into a set that is then deleted: "Undo" brings it back with that value.
        s.typed.type(w.id, entry.id, second.id) { it.copy(reps = 7) }
        s.typed.flush()
        val removed = s.repo.workout(w.id)!!.entries.single().sets.first { it.id == second.id }
        assertEquals(7, removed.reps)
    }

    @Test
    fun theAchievementsFollowAFinishButNotTheTypingBeforeIt() = runTest {
        val s = setup()
        advanceUntilIdle()
        val w = s.started()
        val entry = w.entries.single()
        val before = AchievementTrigger.of(s.repo.workouts.value)
        s.repo.updateWorkout(w.id) { WorkoutEdits.updateSet(it, entry.id, entry.sets.first().id) { x -> x.copy(reps = 9, done = true, doneAt = now) } }
        assertEquals("an edit of the workout in progress: not evaluated again", before, AchievementTrigger.of(s.repo.workouts.value))
        now += 60_000
        val finished = s.closing.close(w.id, null)!!
        val after = AchievementTrigger.of(s.repo.workouts.value)
        assertNotEquals(before, after)
        assertEquals("evaluated with the final data", listOf(finished), after.settled)
        assertNull(after.inProgressId)
    }
}
