package com.enjoyyourtime.globalfitness.ui.training.notification

import android.media.AudioManager
import com.enjoyyourtime.globalfitness.training.live.RestTimer
import com.enjoyyourtime.globalfitness.training.live.RestTimers
import com.enjoyyourtime.globalfitness.ui.training.notification.RestCues.Cue
import com.enjoyyourtime.globalfitness.ui.training.notification.RestCues.Kind
import com.enjoyyourtime.globalfitness.ui.training.notification.RestCues.Options
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RestCuesTest {
    private val end = 1_000_000L
    private val timer = RestTimer(1, "w", end, 90)
    private val all = Options.of(alert = true, tone = true, countdown = true)
    private val toneOnly = Options.of(alert = true, tone = true, countdown = false)

    // ---- settings ----

    @Test
    fun theToneNeedsTheAlertAndTheCountdownTheTone() {
        assertEquals(Options(alert = true, tone = true, countdown = true), all)
        assertEquals(Options(alert = true, tone = false, countdown = false), Options.of(alert = true, tone = false, countdown = true))
        assertEquals(Options(alert = false, tone = false, countdown = false), Options.of(alert = false, tone = true, countdown = true))
    }

    // ---- which cue when ----

    @Test
    fun theCountdownBeepsAt321AndOtherAudioIsLoweredHalfASecondBefore() {
        assertEquals(
            listOf(
                Cue(end - 3_500, Kind.PREPARE),
                Cue(end - 3_000, Kind.BEEP),
                Cue(end - 2_000, Kind.BEEP),
                Cue(end - 1_000, Kind.BEEP),
                Cue(end, Kind.END),
            ),
            RestCues.cues(timer, all, now = end - 60_000, playedUpTo = null),
        )
    }

    @Test
    fun withoutTheCountdownOnlyTheEndAndWithoutTheToneNothingToLower() {
        assertEquals(listOf(Cue(end - 500, Kind.PREPARE), Cue(end, Kind.END)), RestCues.cues(timer, toneOnly, end - 60_000, null))
        assertEquals(listOf(Cue(end, Kind.END)), RestCues.cues(timer, Options.of(alert = true, tone = false, countdown = true), end - 60_000, null))
        // The alert off: the end still comes (the rest is cleared), silently.
        assertEquals(listOf(Cue(end, Kind.END)), RestCues.cues(timer, Options.of(alert = false, tone = true, countdown = true), end - 60_000, null))
    }

    @Test
    fun aBeepPlayedOrTooLateIsNotPlayedAgain() {
        // Back on screen (or the settings changed) right after the "3".
        assertEquals(
            listOf(Cue(end - 2_500, Kind.PREPARE), Cue(end - 2_000, Kind.BEEP), Cue(end - 1_000, Kind.BEEP), Cue(end, Kind.END)),
            RestCues.cues(timer, all, now = end - 2_900, playedUpTo = end - 3_000),
        )
        // Not played, but 300 ms late: the count goes on from the "2".
        assertEquals(listOf(end - 2_000, end - 1_000), RestCues.cues(timer, all, now = end - 2_700, playedUpTo = null).beeps())
        // A beep a moment late still plays.
        assertEquals(listOf(end - 3_000, end - 2_000, end - 1_000), RestCues.cues(timer, all, now = end - 2_800, playedUpTo = null).beeps())
    }

    @Test
    fun anEndLongPastLowersNothing() {
        assertEquals(listOf(Cue(end, Kind.END)), RestCues.cues(timer, all, now = end + RestCues.END_LATE_MS + 1, playedUpTo = null))
        assertTrue(RestCues.endOnTime(end, end + RestCues.END_LATE_MS))
        assertFalse(RestCues.endOnTime(end, end + RestCues.END_LATE_MS + 1))
    }

    @Test
    fun noSoundDuringACallOrWithTheMediaVolumeAt0AndNoVibrationInSilentMode() {
        assertTrue(RestCues.soundAllowed(AudioManager.MODE_NORMAL, mediaVolume = 7))
        assertFalse(RestCues.soundAllowed(AudioManager.MODE_NORMAL, mediaVolume = 0))
        assertFalse(RestCues.soundAllowed(AudioManager.MODE_IN_CALL, mediaVolume = 7))
        assertFalse(RestCues.soundAllowed(AudioManager.MODE_IN_COMMUNICATION, mediaVolume = 7))
        assertFalse(RestCues.soundAllowed(AudioManager.MODE_RINGTONE, mediaVolume = 7))
        assertTrue(RestCues.vibrationAllowed(AudioManager.RINGER_MODE_NORMAL))
        assertTrue(RestCues.vibrationAllowed(AudioManager.RINGER_MODE_VIBRATE))
        assertFalse(RestCues.vibrationAllowed(AudioManager.RINGER_MODE_SILENT))
    }

    private fun List<Cue>.beeps() = filter { it.kind == Kind.BEEP }.map { it.at }

    // ---- following the rest timer ----

    private class Following(val clock: () -> Long, onScreen: Boolean, options: Options) {
        val timers = RestTimers(clock)
        val onScreen = MutableStateFlow(onScreen)
        val options = MutableStateFlow(options)

        /** (wall-clock time, what played). */
        val played = mutableListOf<Pair<Long, String>>()

        /** The ends signalled, here or by the notification. */
        val signalled = mutableSetOf<Long>()

        /** What played, without the releases. */
        fun sounds() = played.filter { it.second != "stop" }
    }

    /** How far the wall clock is ahead of the coroutines' time (a process Android kept frozen). */
    private var frozenMs = 0L

    private fun TestScope.following(options: Options = all, onScreen: Boolean = true): Following {
        val now = { testScheduler.currentTime + frozenMs }
        val f = Following(now, onScreen, options)
        val player = object : RestCues.Player {
            override fun prepare() {
                f.played += now() to "prepare"
            }

            override fun beep() {
                f.played += now() to "beep"
            }

            // The alert's vibration, with or without the tone.
            override fun end(tone: Boolean) {
                f.played += now() to "end" + (if (tone) " tone" else "")
            }

            override fun pulses() {
                f.played += now() to "pulses"
            }

            override fun stop() {
                f.played += now() to "stop"
            }
        }
        backgroundScope.launch {
            RestCues.follow(
                combine(f.timers.state, f.onScreen, f.options, RestCues::Watch),
                now,
                f.timers::consumeEnd,
                { it in f.signalled },
                { f.signalled.add(it) },
                player,
            )
        }
        runCurrent()
        return f
    }

    /** Runs everything up to and at [time]. */
    private fun TestScope.at(time: Long) {
        if (time > testScheduler.currentTime) advanceTimeBy(time - testScheduler.currentTime)
        runCurrent()
    }

    @Test
    fun onScreenTheCountdownAndTheEndOfARest() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(60_000)
        assertEquals(
            listOf(6_500L to "prepare", 7_000L to "beep", 8_000L to "beep", 9_000L to "beep", 10_000L to "end tone"),
            f.sounds(),
        )
        assertNull("cleared at its end", f.timers.state.value)
        assertEquals(setOf(10_000L), f.signalled)
    }

    @Test
    fun withoutTheCountdownTheToneAndTheVibrationAtTheEnd() = runTest {
        val f = following(toneOnly)
        f.timers.start("w", 30)
        at(60_000)
        assertEquals(listOf(29_500L to "prepare", 30_000L to "end tone"), f.sounds())
    }

    @Test
    fun withTheToneOffOnlyTheVibration() = runTest {
        val f = following(Options.of(alert = true, tone = false, countdown = true))
        f.timers.start("w", 30)
        at(60_000)
        assertEquals("no countdown, nothing lowered", listOf(30_000L to "end"), f.sounds())
    }

    @Test
    fun withTheAlertOffTheTwoHapticPulsesOfBeforeAndNoSound() = runTest {
        val f = following(Options.of(alert = false, tone = true, countdown = true))
        f.timers.start("w", 30)
        at(120_000)
        assertEquals(listOf(30_000L to "pulses"), f.played)
        assertNull("cleared at its end", f.timers.state.value)
    }

    @Test
    fun withTheAlertOffNothingOffScreenEither() = runTest {
        // Off screen it is the notification's call (RestOverAlert: off with the alert).
        val f = following(Options.of(alert = false, tone = false, countdown = false), onScreen = false)
        f.timers.start("w", 30)
        at(120_000)
        assertEquals(emptyList<Pair<Long, String>>(), f.played)
        assertNull(f.timers.state.value)
    }

    @Test
    fun noBeepsWhilePausedTheyResumeWithTheRest() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(7_500) // after the "3"
        f.timers.pause("w")
        at(60_000)
        assertEquals("paused: released, nothing more", 7_500L to "stop", f.played.last())
        f.timers.resume("w") // 2.5 s left: ends at 62 500
        at(120_000)
        assertEquals(
            listOf(6_500L to "prepare", 7_000L to "beep", 60_000L to "prepare", 60_500L to "beep", 61_500L to "beep", 62_500L to "end tone"),
            f.sounds(),
        )
    }

    @Test
    fun plus15TheBeepsFollowTheNewEnd() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(7_500) // after the "3"
        f.timers.adjust(+15) // ends at 25 000
        at(60_000)
        assertEquals(
            listOf(
                6_500L to "prepare", 7_000L to "beep",
                21_500L to "prepare", 22_000L to "beep", 23_000L to "beep", 24_000L to "beep", 25_000L to "end tone",
            ),
            f.sounds(),
        )
    }

    @Test
    fun minus15TheBeepsComeEarlier() = runTest {
        val f = following()
        f.timers.start("w", 30)
        at(10_000)
        f.timers.adjust(-15) // ends at 15 000
        at(60_000)
        assertEquals(
            listOf(11_500L to "prepare", 12_000L to "beep", 13_000L to "beep", 14_000L to "beep", 15_000L to "end tone"),
            f.sounds(),
        )
        assertEquals(setOf(15_000L), f.signalled)
    }

    @Test
    fun minus15PastTheEndEndsTheRestWithoutASignal() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(7_500) // after the "3": 2.5 s left
        f.timers.adjust(-15)
        at(60_000)
        assertNull(f.timers.state.value)
        assertEquals(listOf(6_500L to "prepare", 7_000L to "beep"), f.sounds())
        assertEquals("released at once", 7_500L to "stop", f.played.last())
        assertEquals(emptySet<Long>(), f.signalled)
    }

    @Test
    fun skippedNothingMore() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(8_200) // after the "3" and the "2"
        f.timers.skip()
        at(60_000)
        assertEquals(listOf(6_500L to "prepare", 7_000L to "beep", 8_000L to "beep"), f.sounds())
        assertEquals(8_200L to "stop", f.played.last())
        assertEquals(emptySet<Long>(), f.signalled)
    }

    @Test
    fun replacedByANewSetOnlyTheNewRest() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(5_000)
        f.timers.start("w", 30) // the next set ticked: ends at 35 000
        at(120_000)
        assertEquals(
            listOf(31_500L to "prepare", 32_000L to "beep", 33_000L to "beep", 34_000L to "beep", 35_000L to "end tone"),
            f.sounds(),
        )
        assertEquals(setOf(35_000L), f.signalled)
    }

    @Test
    fun leavingTheScreenStopsTheBeepsAndLeavesTheEndToTheNotification() = runTest {
        val f = following()
        f.timers.start("w", 10)
        at(7_500)
        f.onScreen.value = false
        at(60_000)
        assertEquals(listOf(6_500L to "prepare", 7_000L to "beep"), f.sounds())
        assertEquals(7_500L to "stop", f.played.last())
        assertNull("cleared at its end", f.timers.state.value)
        assertEquals("the notification announces it", emptySet<Long>(), f.signalled)
    }

    @Test
    fun backOnScreenDuringTheCountdownTheBeepsGoOn() = runTest {
        val f = following(onScreen = false)
        f.timers.start("w", 10)
        at(7_600)
        f.onScreen.value = true
        at(60_000)
        assertEquals(listOf(7_600L to "prepare", 8_000L to "beep", 9_000L to "beep", 10_000L to "end tone"), f.sounds())
    }

    @Test
    fun oneSignalPerRest() = runTest {
        // The notification announced this end a moment before Fortia came on screen.
        val f = following(onScreen = false)
        f.timers.start("w", 10)
        f.signalled += 10_000L
        at(9_900)
        f.onScreen.value = true
        at(60_000)
        assertEquals("other audio not lowered for it", emptyList<Pair<Long, String>>(), f.sounds())
        assertEquals("not signalled again", 10_000L to "stop", f.played.last())
        assertNull(f.timers.state.value)
    }

    @Test
    fun noCountdownForAnEndTheNotificationAnnouncedAlready() = runTest {
        // Android's timeout may fire up to 2 s early: the notification announced it, then Fortia came on screen.
        val f = following(onScreen = false)
        f.timers.start("w", 10)
        f.signalled += 10_000L
        at(8_500)
        f.onScreen.value = true
        at(60_000)
        assertEquals(emptyList<Pair<Long, String>>(), f.sounds())
    }

    @Test
    fun anEndThatCameLongAgoIsClearedSilently() = runTest {
        // Android froze the process in the background; it wakes up with Fortia on screen a minute after the end.
        val f = following(onScreen = false)
        f.timers.start("w", 10)
        at(1_000)
        frozenMs = 69_000
        f.onScreen.value = true
        at(2_000)
        assertEquals(emptyList<Pair<Long, String>>(), f.sounds())
        assertEquals(70_000L to "stop", f.played.single())
        assertNull(f.timers.state.value)
        assertEquals(emptySet<Long>(), f.signalled)
    }
}
