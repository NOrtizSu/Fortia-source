package com.enjoyyourtime.globalfitness.training.data

import com.enjoyyourtime.globalfitness.training.model.Workout
import com.enjoyyourtime.globalfitness.training.model.WorkoutEntry
import com.enjoyyourtime.globalfitness.training.model.WorkoutSet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SetEditBufferTest {
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    private fun workout(id: String) = Workout(
        id = id,
        startedAt = 0,
        endedAt = null,
        name = null,
        note = null,
        updatedAt = 0,
        entries = listOf(WorkoutEntry("e", "barbell_bench_press", listOf(WorkoutSet("s"), WorkoutSet("t")))),
    )

    /** A store of workouts by id, counting its writes. */
    private class Store(vararg workouts: Workout) {
        val workouts = workouts.associateBy { it.id }.toMutableMap()
        val writes = mutableListOf<String>()

        /** While set, a write waits for it (a slow disk). */
        var gate: CompletableDeferred<Unit>? = null

        /** Workouts whose next write fails (a full disk). */
        val failing = mutableSetOf<String>()

        /** While set, every write fails (a disk that stays full). */
        var alwaysFailing = false

        /** Every write tried, stored or not. */
        var attempts = 0

        suspend fun write(id: String, transform: (Workout) -> Workout) {
            gate?.await()
            attempts++
            if (alwaysFailing || failing.remove(id)) throw java.io.IOException("disk full")
            writes += id
            workouts[id] = transform(workouts.getValue(id))
        }

        fun set(id: String, setId: String): WorkoutSet = workouts.getValue(id).entries.single().sets.first { it.id == setId }
    }

    private fun TestScope.buffer(store: Store): SetEditBuffer {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also { scopes += it }
        return SetEditBuffer(scope, store = store::write)
    }

    @Test
    fun valuesAreStoredOnceTypingPauses() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        // "8", "80", "85" typed 100 ms apart: nothing is stored while typing goes on.
        buffer.type("w", "e", "s") { it.copy(weightKg = 8.0) }
        advanceTimeBy(100)
        buffer.type("w", "e", "s") { it.copy(weightKg = 80.0) }
        advanceTimeBy(100)
        buffer.type("w", "e", "s") { it.copy(weightKg = 85.0) }
        advanceTimeBy(SetEditBuffer.PAUSE_MS - 1)
        runCurrent()
        assertEquals(emptyList<String>(), store.writes)
        assertFalse(buffer.isEmpty)
        // The pause is over: one write, with the last value.
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("w"), store.writes)
        assertEquals(85.0, store.set("w", "s").weightKg!!, 0.0)
        assertTrue(buffer.isEmpty)
        advanceUntilIdle()
        assertEquals(listOf("w"), store.writes)
    }

    @Test
    fun aFlushStoresEverythingAtOnceInTheOrderTyped() = runTest {
        val store = Store(workout("w"), workout("x"))
        val buffer = buffer(store)
        buffer.type("w", "e", "s") { it.copy(reps = 5) }
        buffer.type("w", "e", "t") { it.copy(reps = 6) }
        buffer.type("x", "e", "s") { it.copy(weightKg = 40.0) }
        buffer.type("w", "e", "s") { it.copy(reps = 8) }
        buffer.flush()
        assertEquals("one write per workout", listOf("w", "x"), store.writes)
        assertEquals(8, store.set("w", "s").reps)
        assertEquals(6, store.set("w", "t").reps)
        assertEquals(40.0, store.set("x", "s").weightKg!!, 0.0)
        // The timer finds nothing left to store.
        advanceUntilIdle()
        assertEquals(listOf("w", "x"), store.writes)
    }

    @Test
    fun aFlushWithNothingTypedStoresNothing() = runTest {
        val store = Store(workout("w"))
        buffer(store).flush()
        assertEquals(emptyList<String>(), store.writes)
    }

    @Test
    fun flushSoonStoresWithoutWaitingForThePause() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        buffer.type("w", "e", "s") { it.copy(durationSec = 90) }
        // The field lost the focus, or the screen stopped.
        buffer.flushSoon()
        runCurrent()
        assertEquals(listOf("w"), store.writes)
        assertEquals(90, store.set("w", "s").durationSec)
    }

    @Test
    fun aCancelledCallerStillStoresWhatItTook() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        val gate = CompletableDeferred<Unit>().also { store.gate = it }
        buffer.type("w", "e", "s") { it.copy(reps = 12) }
        // Its screen closes while the flush waits for the disk: the values it took are stored.
        val caller = launch { buffer.flush() }
        runCurrent()
        assertTrue("taken from the buffer", buffer.isEmpty)
        caller.cancel()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("w"), store.writes)
        assertEquals(12, store.set("w", "s").reps)
    }

    @Test
    fun valuesTypedDuringAFlushWaitForTheirOwn() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        buffer.type("w", "e", "s") { it.copy(reps = 1) }
        val first = launch { buffer.flush() }
        buffer.type("w", "e", "s") { it.copy(reps = 10) }
        val second = launch { buffer.flush() }
        advanceUntilIdle()
        first.join()
        second.join()
        assertEquals("the later value lands last", 10, store.set("w", "s").reps)
    }

    @Test
    fun whatAFailedStoreDidNotStoreWaitsForTheNextFlush() = runTest {
        val store = Store(workout("w"), workout("x"), workout("y"))
        val buffer = buffer(store)
        buffer.type("w", "e", "s") { it.copy(reps = 5) }
        buffer.type("x", "e", "s") { it.copy(reps = 6) }
        buffer.type("y", "e", "s") { it.copy(reps = 7) }
        store.failing += "x"
        val failure = runCatching { buffer.flush() }.exceptionOrNull()
        assertTrue(failure is java.io.IOException)
        assertEquals("stored before the failure", 5, store.set("w", "s").reps)
        assertFalse("x and y wait", buffer.isEmpty)
        // Typed after the failure: lands after what was waiting.
        buffer.type("x", "e", "s") { it.copy(reps = 60) }
        buffer.flush()
        assertEquals(60, store.set("x", "s").reps)
        assertEquals(7, store.set("y", "s").reps)
        assertTrue(buffer.isEmpty)
    }

    @Test
    fun aFailedTimedFlushIsRetriedWithoutAnotherKeystroke() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        store.failing += "w"
        buffer.type("w", "e", "s") { it.copy(reps = 9) }
        advanceTimeBy(SetEditBuffer.PAUSE_MS + 1)
        runCurrent()
        assertEquals("the first write failed", emptyList<String>(), store.writes)
        assertFalse(buffer.isEmpty)
        // The user rests: nothing is typed, and the value is stored by the retry.
        advanceTimeBy(SetEditBuffer.retryDelayMs(1) - 2)
        runCurrent()
        assertEquals(emptyList<String>(), store.writes)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("w"), store.writes)
        assertEquals(9, store.set("w", "s").reps)
        assertTrue(buffer.isEmpty)
    }

    @Test
    fun retriesWaitLongerAfterEachFailureInARow() = runTest {
        assertEquals(2_000L, SetEditBuffer.retryDelayMs(1))
        assertEquals(4_000L, SetEditBuffer.retryDelayMs(2))
        assertEquals(8_000L, SetEditBuffer.retryDelayMs(3))
        assertEquals(60_000L, SetEditBuffer.retryDelayMs(6))
        assertEquals(60_000L, SetEditBuffer.retryDelayMs(40))

        val store = Store(workout("w"))
        val buffer = buffer(store)
        store.failing += "w"
        buffer.type("w", "e", "s") { it.copy(reps = 3) }
        advanceTimeBy(SetEditBuffer.PAUSE_MS + 1)
        runCurrent()
        // The first retry fails too: the next one waits twice as long.
        store.failing += "w"
        advanceTimeBy(SetEditBuffer.retryDelayMs(1))
        runCurrent()
        assertEquals(emptyList<String>(), store.writes)
        advanceTimeBy(SetEditBuffer.retryDelayMs(2) - 2)
        runCurrent()
        assertEquals(emptyList<String>(), store.writes)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("w"), store.writes)
        assertEquals(3, store.set("w", "s").reps)
        // Stored: a later failure starts from the shortest wait again.
        store.failing += "w"
        buffer.type("w", "e", "s") { it.copy(reps = 4) }
        advanceTimeBy(SetEditBuffer.PAUSE_MS + 1)
        runCurrent()
        advanceTimeBy(SetEditBuffer.retryDelayMs(1))
        runCurrent()
        assertEquals(4, store.set("w", "s").reps)
    }

    @Test
    fun aFailureThatKeepsComingBackStopsTheTimedRetriesUntilTheNextKeystroke() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        store.alwaysFailing = true
        buffer.type("w", "e", "s") { it.copy(reps = 7) }
        // The timed store and its retries, then nothing for as long as the process lives.
        advanceTimeBy(60 * 60_000L)
        runCurrent()
        assertEquals("the timed store and its retries", 1 + SetEditBuffer.MAX_TIMED_RETRIES, store.attempts)
        assertFalse(buffer.isEmpty)
        // The disk has room again: still nothing until the user types.
        store.alwaysFailing = false
        advanceTimeBy(60 * 60_000L)
        runCurrent()
        assertEquals(1 + SetEditBuffer.MAX_TIMED_RETRIES, store.attempts)
        // The next keystroke arms the timer again: everything waiting is stored.
        buffer.type("w", "e", "t") { it.copy(reps = 8) }
        advanceTimeBy(SetEditBuffer.PAUSE_MS + 1)
        runCurrent()
        assertEquals(listOf("w"), store.writes)
        assertEquals(7, store.set("w", "s").reps)
        assertEquals(8, store.set("w", "t").reps)
    }

    @Test
    fun aLifecycleFlushArmsTheStoppedRetriesAgainAndStillReportsItsFailure() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        store.alwaysFailing = true
        buffer.type("w", "e", "s") { it.copy(reps = 7) }
        advanceTimeBy(60 * 60_000L)
        runCurrent()
        val stopped = store.attempts
        // The screen stops (or Finish): the flush fails and says so, and the retries start over.
        assertTrue(runCatching { buffer.flush() }.exceptionOrNull() is java.io.IOException)
        store.alwaysFailing = false
        advanceTimeBy(SetEditBuffer.retryDelayMs(1) + 1)
        runCurrent()
        assertEquals(stopped + 2, store.attempts)
        assertEquals(listOf("w"), store.writes)
        assertTrue(buffer.isEmpty)
    }

    @Test
    fun theWorkoutsOwnTextIsHeldLikeASetsValues() = runTest {
        val store = Store(workout("w"))
        val buffer = buffer(store)
        buffer.type("w") { it.copy(name = "P") }
        buffer.type("w") { it.copy(name = "Push") }
        buffer.type("w", "e", "s") { it.copy(reps = 8) }
        advanceUntilIdle()
        assertEquals(listOf("w"), store.writes)
        assertEquals("Push", store.workouts.getValue("w").name)
        assertEquals(8, store.set("w", "s").reps)
    }
}
