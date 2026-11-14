package com.enjoyyourtime.globalfitness.training

import com.enjoyyourtime.globalfitness.training.live.RestTimer
import com.enjoyyourtime.globalfitness.training.live.RestTimerCodec
import com.enjoyyourtime.globalfitness.training.live.RestTimers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The rest timer of a process that died mid-rest comes back in the next one. */
class RestTimerRestoreTest {
    private var now = 1_000_000L

    @Test
    fun aRestSurvivesAsText() {
        val running = RestTimer(7, "w1", now + 60_000, 90)
        val paused = RestTimer(8, "w1", now + 60_000, 90, pausedLeftMs = 42_000)
        assertEquals(running, RestTimerCodec.decode(RestTimerCodec.encode(running)))
        assertEquals(paused, RestTimerCodec.decode(RestTimerCodec.encode(paused)))
    }

    @Test
    fun unreadableTextIsNoRest() {
        for (text in listOf(null, "", "garbage", "1;w1;5", "x;w1;5;90;", "1;;5;90;", "1;w1;5;0;", "1;w1;5;90;soon", "1;w1;5;90;;extra")) {
            assertNull(text, RestTimerCodec.decode(text))
        }
    }

    @Test
    fun aRunningRestComesBackAndNewOnesFollowItsNumber() {
        val timers = RestTimers { now }
        val saved = RestTimer(41, "w1", now + 30_000, 90)
        timers.restore(saved)
        assertEquals(saved, timers.state.value)
        assertEquals(30_000L, timers.state.value!!.leftMs(now))
        // The next rest gets another id: the end of the restored one is never mistaken for it.
        timers.start("w1", 60)
        assertEquals(42L, timers.state.value!!.id)
    }

    @Test
    fun aRestThatEndedMeanwhileIsNotRestored() {
        val timers = RestTimers { now }
        timers.restore(RestTimer(1, "w1", now - 1, 90))
        assertNull(timers.state.value)
    }

    @Test
    fun aPausedRestWaitsHoweverLongItStoodStill() {
        val timers = RestTimers { now }
        val paused = RestTimer(1, "w1", now - 3_600_000, 90, pausedLeftMs = 20_000)
        timers.restore(paused)
        assertEquals(paused, timers.state.value)
        timers.resume("w1", now)
        assertEquals(now + 20_000, timers.state.value!!.endsAt)
    }

    @Test
    fun aRestRunningAlreadyIsKept() {
        val timers = RestTimers { now }
        timers.start("w2", 60)
        val current = timers.state.value
        timers.restore(RestTimer(99, "w1", now + 30_000, 90))
        assertEquals(current, timers.state.value)
    }

    @Test
    fun aRestoredRestGoesWhenItsWorkoutIsNoLongerInProgress() {
        val timers = RestTimers { now }
        timers.restore(RestTimer(1, "w1", now + 30_000, 90))
        // Finished from another phone, or discarded, while the process was gone.
        timers.keepOnlyFor(setOf("w2"))
        assertNull(timers.state.value)
        timers.restore(RestTimer(2, "w2", now + 30_000, 90))
        timers.keepOnlyFor(setOf("w2"))
        assertEquals("w2", timers.state.value?.workoutId)
        timers.keepOnlyFor(emptySet())
        assertNull(timers.state.value)
    }
}
