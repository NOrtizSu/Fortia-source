package com.enjoyyourtime.globalfitness.training.data

import android.util.Log
import com.enjoyyourtime.globalfitness.training.model.Workout
import com.enjoyyourtime.globalfitness.training.model.WorkoutSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What is typed into a workout (its sets' values, its name and note), held for a moment before it
 * is stored, so a keystroke no longer rewrites the whole workout (and recomputes its history) each
 * time: stored [pauseMs] after the last keystroke, or at once by [flush] / [flushSoon] (the field
 * loses focus, the set is ticked, the workout is changed in another way or finished, the screen
 * stops). Stored in the order typed, one write per workout. App-wide ([scope] is the app's): a
 * screen that closes meanwhile loses nothing.
 */
class SetEditBuffer(
    private val scope: CoroutineScope,
    private val pauseMs: Long = PAUSE_MS,
    private val store: suspend (workoutId: String, transform: (Workout) -> Workout) -> Unit,
) {
    /** Edits waiting, by workout, in the order typed. Guarded by [lock]. */
    private val pending = LinkedHashMap<String, MutableList<(Workout) -> Workout>>()
    private val lock = Any()
    private var timer: Job? = null

    /** One flush at a time, in the order asked: a later value never lands before an earlier one. */
    private val order = Mutex()

    /** Whether typed values are waiting to be stored. */
    val isEmpty: Boolean get() = synchronized(lock) { pending.isEmpty() }

    /** A value typed into a set: stored once typing pauses for [pauseMs] (or sooner by a flush). */
    fun type(workoutId: String, entryId: String, setId: String, transform: (WorkoutSet) -> WorkoutSet) =
        type(workoutId) { WorkoutEdits.updateSet(it, entryId, setId, transform) }

    /** Text typed into the workout itself (its name, its note): stored like a set's values. */
    fun type(workoutId: String, transform: (Workout) -> Workout) {
        synchronized(lock) {
            pending.getOrPut(workoutId) { ArrayList() } += transform
            // A keystroke starts the retries over (they may have stopped, see MAX_TIMED_RETRIES).
            failures = 0
            arm(pauseMs)
        }
    }

    /** Failed flushes in a row (guarded by [lock]): how long the next retry waits ([retryDelayMs]). */
    private var failures = 0

    /** A timed flush in [delayMs], replacing the one armed. Call under [lock]. */
    private fun arm(delayMs: Long) {
        timer?.cancel()
        timer = scope.launch {
            delay(delayMs)
            try {
                store()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val n = synchronized(lock) { failures }
                val next = if (n > MAX_TIMED_RETRIES) "retries stop until the next edit or flush" else "retried in ${retryDelayMs(n)} ms"
                Log.w(TAG, "Typed workout values not stored ($n failed in a row); $next", e)
            }
        }
    }

    /**
     * Stores every value waiting, and returns once they are stored. Not cancellable once started:
     * values taken from the buffer always reach the store. When the store fails (disk full) what
     * it did not store goes back in front of anything typed meanwhile, the timer is armed again to
     * retry it ([retryDelayMs], longer after each failure in a row, at most [MAX_TIMED_RETRIES] times
     * in a row; a keystroke or another flush starts them over), and the failure is rethrown.
     */
    suspend fun flush() {
        synchronized(lock) { failures = 0 }
        store()
    }

    private suspend fun store() = withContext(NonCancellable) {
        order.withLock {
            val taken = synchronized(lock) { pending.toList().also { pending.clear() } }
            taken.forEachIndexed { i, (workoutId, edits) ->
                try {
                    store(workoutId) { w -> edits.fold(w) { acc, edit -> edit(acc) } }
                } catch (e: Throwable) {
                    putBack(taken.drop(i))
                    throw e
                }
            }
            if (taken.isNotEmpty()) synchronized(lock) { failures = 0 }
        }
    }

    private fun putBack(unstored: List<Pair<String, List<(Workout) -> Workout>>>) {
        synchronized(lock) {
            val later = pending.toList()
            pending.clear()
            for ((id, edits) in unstored) pending.getOrPut(id) { ArrayList() } += edits
            for ((id, edits) in later) pending.getOrPut(id) { ArrayList() } += edits
            failures++
            // A failure that keeps coming back (a full disk) is not retried for the life of the process.
            if (failures <= MAX_TIMED_RETRIES) arm(retryDelayMs(failures))
        }
    }

    /** [flush] without waiting for it (from a click, a lost focus, the screen stopping). */
    fun flushSoon(): Job = scope.launch { flush() }

    companion object {
        /** How long typing must pause before the values are stored. */
        const val PAUSE_MS = 400L

        /** The wait before retrying after [failures] failed flushes in a row: 2 s, doubled each time, at most a minute. */
        fun retryDelayMs(failures: Int): Long = (RETRY_FIRST_MS shl (failures - 1).coerceIn(0, 5)).coerceAtMost(RETRY_MAX_MS)

        /** Timed retries in a row after a failure; then they stop until the next keystroke or flush. */
        const val MAX_TIMED_RETRIES = 5

        private const val TAG = "SetEditBuffer"
        private const val RETRY_FIRST_MS = 2_000L
        private const val RETRY_MAX_MS = 60_000L
    }
}
