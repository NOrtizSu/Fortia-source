package com.enjoyyourtime.globalfitness.ui.training.notification

import com.enjoyyourtime.globalfitness.training.live.RestTimer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RestOverAlertTest {
    private val end = 1_000_000L

    private fun announce(
        now: Long = end,
        enabled: Boolean = true,
        appVisible: Boolean = false,
        workoutInProgress: Boolean = true,
        announced: Long? = null,
    ) = RestOverAlert.shouldAnnounce(end, now, enabled, appVisible, workoutInProgress, announced)

    @Test
    fun theEndOfARestIsAnnouncedWithThePhoneLockedOrTheAppInTheBackground() {
        assertTrue(announce())
        // Android's timeout may fire a moment early, or the alarm a little late.
        assertTrue(announce(now = end - WorkoutNotice.TIMEOUT_SLACK_MS))
        assertTrue(announce(now = end + 30_000))
        assertTrue(announce(now = end + RestOverAlert.MAX_LATE_MS))
    }

    @Test
    fun notBeforeTheEndNorLongAfter() {
        // The countdown swiped away mid-rest reports a rest that has not ended.
        assertFalse(announce(now = end - 10_000))
        assertFalse(announce(now = end + RestOverAlert.MAX_LATE_MS + 1))
    }

    @Test
    fun onceForEachRest() {
        // The coroutine and Android's timeout both report the same end.
        assertFalse(announce(announced = end))
        assertTrue("another rest", announce(announced = end - 90_000))
    }

    @Test
    fun notWhenTheAppIsOnScreenTheSettingIsOffOrNoWorkoutIsInProgress() {
        // On screen, the workout's page signals it with a vibration.
        assertFalse(announce(appVisible = true))
        assertFalse(announce(enabled = false))
        assertFalse(announce(workoutInProgress = false))
    }

    // ---- following the rest timer ----

    private class Following(val rests: MutableStateFlow<RestTimer?>, val ends: MutableList<Long>)

    private fun TestScope.following(): Following {
        val f = Following(MutableStateFlow(null), mutableListOf())
        backgroundScope.launch { RestOverAlert.follow(f.rests, { testScheduler.currentTime }) { f.ends += it } }
        runCurrent()
        return f
    }

    private fun TestScope.rest(id: Long, sec: Int) = RestTimer(id, "w", testScheduler.currentTime + sec * 1000L, sec)

    @Test
    fun aRestIsReportedAtItsEnd() = runTest {
        val f = following()
        val r = rest(1, 90)
        f.rests.value = r
        advanceTimeBy(89_999)
        runCurrent()
        assertEquals(emptyList<Long>(), f.ends)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf(r.endsAt), f.ends)
    }

    @Test
    fun aRestSkippedPausedOrReplacedIsNotReported() = runTest {
        val f = following()
        f.rests.value = rest(1, 60)
        advanceTimeBy(10_000)
        f.rests.value = null // skipped
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(emptyList<Long>(), f.ends)

        val paused = rest(2, 60)
        f.rests.value = paused
        advanceTimeBy(10_000)
        f.rests.value = paused.copy(pausedLeftMs = 50_000)
        advanceTimeBy(120_000)
        runCurrent()
        assertEquals("standing still: no end", emptyList<Long>(), f.ends)

        f.rests.value = rest(3, 60)
        advanceTimeBy(10_000)
        val replaced = rest(4, 90) // a new set ticked: a new rest
        f.rests.value = replaced
        advanceTimeBy(200_000)
        runCurrent()
        assertEquals(listOf(replaced.endsAt), f.ends)
    }

    @Test
    fun aRestClearedAtItsEndIsStillReported() = runTest {
        val f = following()
        val r = rest(1, 30)
        f.rests.value = r
        advanceTimeBy(30_000)
        // The workout page's own signal took the end at the same moment.
        f.rests.value = null
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf(r.endsAt), f.ends)
    }
}
