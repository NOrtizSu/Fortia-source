package com.enjoyyourtime.globalfitness.ui.training.notification

import com.enjoyyourtime.globalfitness.training.live.RestTimer
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * When the "rest over" notification (vibration and sound, [WorkoutNotifications]) announces the
 * end of a rest. Pure, so every case is tested.
 */
object RestOverAlert {
    /**
     * Whether the rest that ends at [endsAt] is announced at [now]: the setting is on ([enabled]), the
     * app is not on screen ([appVisible]: the workout's page signals it with a vibration itself), a
     * workout is in progress, the rest is over (from a moment before its end, as Android's timeout
     * may fire just before it) and not long ago (a late signal would only confuse), and it was not
     * announced already ([announced]: the end of the rest last announced; the in-process timer and
     * Android's timeout both report the same end).
     */
    fun shouldAnnounce(endsAt: Long, now: Long, enabled: Boolean, appVisible: Boolean, workoutInProgress: Boolean, announced: Long?): Boolean =
        enabled &&
            !appVisible &&
            workoutInProgress &&
            endsAt != announced &&
            now >= endsAt - WorkoutNotice.TIMEOUT_SLACK_MS &&
            now - endsAt <= MAX_LATE_MS

    /**
     * Calls [onEnd] with each rest's end when it comes, following [rests] (the rest timer) for as
     * long as it is collected. A rest skipped, paused or replaced is not reported; one cleared at
     * its end (the workout's page took its end first) still is.
     */
    suspend fun follow(rests: Flow<RestTimer?>, clock: () -> Long, onEnd: (endsAt: Long) -> Unit): Unit = coroutineScope {
        var waiting: Job? = null
        var waitingFor: RestTimer? = null
        rests.collect { r ->
            val previous = waitingFor
            if (r == null && previous != null && clock() >= previous.endsAt - WorkoutNotice.TIMEOUT_SLACK_MS) return@collect
            waiting?.cancel()
            waitingFor = r?.takeIf { !it.paused }
            waiting = waitingFor?.let { timer ->
                launch {
                    delay((timer.endsAt - clock()).coerceAtLeast(0))
                    onEnd(timer.endsAt)
                }
            }
        }
    }

    /** A rest that ended longer ago than this is not announced any more. */
    const val MAX_LATE_MS = 2 * 60_000L

    /** How long the notification stays when nobody looks at it (it is gone once the app is opened anyway). */
    const val SHOWN_MS = 5 * 60_000L
}
