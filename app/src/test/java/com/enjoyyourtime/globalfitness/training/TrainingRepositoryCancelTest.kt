package com.enjoyyourtime.globalfitness.training

import com.enjoyyourtime.globalfitness.training.data.ChangeOrigin
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import com.enjoyyourtime.globalfitness.training.data.TrainingStore
import com.enjoyyourtime.globalfitness.training.data.WorkoutEdits
import com.enjoyyourtime.globalfitness.training.model.Workout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A caller cancelled right after the store committed (its screen closed) leaves nothing half done. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrainingRepositoryCancelTest {
    private var now = 1_000_000L
    private var nextId = 0
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    /** The store's thread, run only when the test says so. */
    private class ManualDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
            queue.addLast(block)
        }

        fun runAll() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    /** [FakeTrainingStore] that cancels [caller] as soon as a workout is committed. */
    private class CancellingStore(val fake: FakeTrainingStore = FakeTrainingStore()) : TrainingStore by fake {
        var caller: Job? = null

        override fun upsertWorkout(workout: Workout) {
            fake.upsertWorkout(workout)
            caller?.cancel()
        }
    }

    private fun TestScope.repo(store: TrainingStore): TrainingRepository {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }
        return TrainingRepository(store, scope, io = dispatcher, compute = dispatcher, clock = { now }, newId = { "id${nextId++}" })
    }

    @Test
    fun anEditCommittedWhileItsCallerIsCancelledIsInMemoryAndAnnounced() = runTest {
        val store = CancellingStore()
        val repo = repo(store)
        advanceUntilIdle()
        val w = repo.startWorkout()
        val changes = mutableListOf<ChangeOrigin>()
        val listener = launch { repo.changes.collect { changes += it } }
        advanceUntilIdle()

        val caller = launch { repo.updateWorkout(w.id) { it.copy(name = "Push") } }
        store.caller = caller
        advanceUntilIdle()

        assertTrue(caller.isCancelled)
        assertEquals("Push", store.fake.workouts.getValue(w.id).name)
        assertEquals("the in-memory copy matches the file", store.fake.workouts.getValue(w.id), repo.workout(w.id))
        assertEquals("the backup hears of it", listOf(ChangeOrigin.LOCAL), changes)
        listener.cancel()
    }

    @Test
    fun aCallerCancelledWhileWaitingForTheLockWritesNothing() = runTest {
        // The store's thread runs only when this test lets it: the first write holds the lock meanwhile.
        val disk = ManualDispatcher()
        val store = FakeTrainingStore()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }
        val repo = TrainingRepository(store, scope, io = disk, compute = dispatcher, clock = { now }, newId = { "id${nextId++}" })
        fun settle() = repeat(5) {
            advanceUntilIdle()
            disk.runAll()
        }
        settle()
        val w = launch { repo.startWorkout() }
        settle()
        val id = store.workouts.keys.single()
        assertTrue(w.isCompleted)
        val changes = mutableListOf<ChangeOrigin>()
        val listener = launch { repo.changes.collect { changes += it } }
        runCurrent()

        val holder = launch { repo.updateWorkout(id) { it.copy(name = "First") } }
        runCurrent()
        // A broadcast's time limit cancels the second write while it waits for the lock.
        val waiting = launch { repo.updateWorkout(id) { it.copy(note = "never") } }
        runCurrent()
        waiting.cancel()
        runCurrent()
        assertTrue(waiting.isCancelled)
        settle()

        assertTrue(holder.isCompleted)
        assertEquals("First", store.workouts.getValue(id).name)
        assertEquals("nothing written for the cancelled caller", null, store.workouts.getValue(id).note)
        assertEquals(store.workouts.getValue(id), repo.workout(id))
        assertEquals(listOf(ChangeOrigin.LOCAL), changes)
        listener.cancel()
    }

    @Test
    fun aFinishWhoseCallerIsCancelledIsNeverHalfDone() = runTest {
        val store = CancellingStore()
        val repo = repo(store)
        advanceUntilIdle()
        val started = repo.startWorkout()
        val withExercise = repo.updateWorkout(started.id) { WorkoutEdits.addExercise(it, "barbell_bench_press", emptyList()) { "id${nextId++}" } }!!
        val entry = withExercise.entries.single()
        repo.updateWorkout(started.id) { WorkoutEdits.updateSet(it, entry.id, entry.sets.single().id) { s -> s.copy(reps = 8, done = true, doneAt = now) } }
        advanceUntilIdle()
        now += 60_000

        // The tidy-up and the end in one write: the cancelled caller cannot stop between them.
        val caller = launch { repo.finishWorkout(started.id) { it.copy(name = "Tidied") } }
        store.caller = caller
        advanceUntilIdle()

        val stored = store.fake.workouts.getValue(started.id)
        assertEquals("Tidied", stored.name)
        assertNotNull(stored.endedAt)
        assertEquals(stored, repo.workout(started.id))
        assertFalse(repo.workout(started.id)!!.inProgress)
        assertEquals(null, repo.activeWorkout.value)
    }
}
