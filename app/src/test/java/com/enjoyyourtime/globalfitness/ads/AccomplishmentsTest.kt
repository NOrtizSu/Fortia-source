package com.enjoyyourtime.globalfitness.ads

import com.enjoyyourtime.globalfitness.training.data.ChangeOrigin
import com.enjoyyourtime.globalfitness.training.data.ChangeOrigin.CLOUD
import com.enjoyyourtime.globalfitness.training.data.ChangeOrigin.LOCAL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccomplishmentsTest {
    private val policy = InterstitialPolicy()

    /** A fake training repository: each change applies one state (the workout in progress, the finished ones) and then emits its origin. */
    private class Workouts {
        var active: String? = null
        val finished = HashSet<String>()

        fun changes(vararg steps: Pair<ChangeOrigin, () -> Unit>) = flow {
            for ((origin, apply) in steps) {
                apply()
                emit(origin)
            }
        }

        /** What the repository reads from its file when it loads (applied by [signal]'s `loaded`). */
        var onLoad: () -> Unit = {}

        fun signal(vararg steps: Pair<ChangeOrigin, () -> Unit>) =
            Accomplishments.workoutsFinishedHere(changes(*steps), loaded = { onLoad() }, active = { active }, finished = { it in finished })
    }

    @Test
    fun aWorkoutInProgressBeforeARestartAndFinishedByTheFirstWriteCounts() = runBlocking {
        // After a process restart the repository is still loading when collection starts: nothing is in
        // progress yet. The load then finds w0 in progress, and the first write here finishes it.
        val w = Workouts().apply { onLoad = { active = "w0" } }
        val emitted = w.signal(LOCAL to { w.active = null; w.finished += "w0" }).toList()
        assertEquals(1, emitted.size)
    }

    @Test
    fun aWorkoutFinishedOnThisPhoneCounts() = runBlocking {
        val w = Workouts()
        val emitted = w.signal(
            LOCAL to { w.active = "w1" },
            LOCAL to { }, // a set logged
            LOCAL to { w.active = null; w.finished += "w1" },
        ).toList()
        assertEquals(1, emitted.size)
    }

    @Test
    fun aWorkoutFinishedOnAnotherPhoneOrAppliedByTheSyncDoesNot() = runBlocking {
        val w = Workouts()
        val emitted = w.signal(
            LOCAL to { w.active = "w1" },
            CLOUD to { w.active = null; w.finished += "w1" },
            // A later local edit (another workout's note) does not count it either.
            LOCAL to { },
        ).toList()
        assertEquals(0, emitted.size)
    }

    @Test
    fun aDiscardedOrMerelyStartedWorkoutDoesNot() = runBlocking {
        val w = Workouts()
        val emitted = w.signal(
            LOCAL to { w.active = "w1" },
            LOCAL to { w.active = null }, // discarded: gone, not finished
            LOCAL to { w.active = "w2" },
        ).toList()
        assertEquals(0, emitted.size)
    }

    @Test
    fun aWorkoutInProgressAtStartAndFinishedHereCounts() = runBlocking {
        val w = Workouts().apply { active = "w0" }
        val emitted = w.signal(LOCAL to { w.active = null; w.finished += "w0" }).toList()
        assertEquals(1, emitted.size)
    }

    @Test
    fun everySignalSourceRecordsIntoTheHolder() = runBlocking {
        var now = 1_000L
        val holder = Accomplishments { now }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            // The container's sources: a measurement saved (replay 0, as the scale monitor's outcomes) and a workout finished here.
            val measurements = MutableSharedFlow<Unit>()
            val w = Workouts().apply { active = "w1" }
            val workoutChanges = MutableSharedFlow<ChangeOrigin>()
            holder.recordFrom(
                scope,
                measurements,
                Accomplishments.workoutsFinishedHere(workoutChanges, loaded = {}, active ={ w.active }, finished = { it in w.finished }),
            )
            withTimeout(5_000) { measurements.subscriptionCount.first { it == 1 } }
            withTimeout(5_000) { workoutChanges.subscriptionCount.first { it == 1 } }

            measurements.emit(Unit)
            withTimeout(5_000) { holder.lastAt.first { it == 1_000L } }

            now = 2_000L
            w.active = null
            w.finished += "w1"
            workoutChanges.emit(LOCAL)
            withTimeout(5_000) { holder.lastAt.first { it == 2_000L } }

            // A meal: the food screens call record() once per action.
            now = 3_000L
            holder.record()
            assertEquals(3_000L, holder.lastAt.value)

            // A change applied by the sync records nothing.
            now = 4_000L
            w.active = "w2"
            workoutChanges.emit(LOCAL)
            w.active = null
            w.finished += "w2"
            workoutChanges.emit(CLOUD)
            assertEquals(3_000L, holder.lastAt.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun anAccomplishmentBeforeTheAdsExistHoldsTheFirstInterstitialOff() {
        var now = 10 * 60_000L
        val holder = Accomplishments { now }
        // A weighing saved, or a meal logged, while the ads are not built yet (the first frame is not even drawn).
        holder.record()
        // The ads are built a moment later and evaluate a section change right away: they read the holder.
        now += 2_000
        val state = InterstitialState(now, 0, null, holder.lastAt.value, false, false, true, true)
        assertEquals(InterstitialVerdict.AFTER_ACCOMPLISHMENT, policy.evaluate(state))
        now += policy.afterAccomplishmentMs
        assertEquals(InterstitialVerdict.SHOW, policy.evaluate(state.copy(now = now)))
    }

    @Test
    fun noInterstitialRightAfterAFinishedWorkoutOrASavedMeal() {
        val now = 10 * 60_000L
        fun state(lastAccomplishmentAt: Long?) = InterstitialState(now, 0, null, lastAccomplishmentAt, false, false, true, true)
        assertEquals(InterstitialVerdict.AFTER_ACCOMPLISHMENT, policy.evaluate(state(now - 5_000)))
        assertEquals(InterstitialVerdict.SHOW, policy.evaluate(state(now - policy.afterAccomplishmentMs)))
        assertEquals(InterstitialVerdict.SHOW, policy.evaluate(state(null)))
    }

    @Test
    fun aReaderBuiltLaterStillSeesTheLatestAccomplishment() = runBlocking {
        var now = 1_000L
        val accomplishments = Accomplishments { now }
        assertNull(accomplishments.lastAt.value)
        accomplishments.record()
        now = 5_000L
        accomplishments.record()
        assertEquals(5_000L, accomplishments.lastAt.first())
    }

    @Test
    fun aClockGoingBackNeverMovesItBack() {
        var now = 9_000L
        val accomplishments = Accomplishments { now }
        accomplishments.record()
        now = 3_000L
        accomplishments.record()
        assertEquals(9_000L, accomplishments.lastAt.value)
    }
}
