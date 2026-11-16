package com.enjoyyourtime.globalfitness.ui.training.notification

import android.media.AudioManager
import com.enjoyyourtime.globalfitness.training.live.RestTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * How the end of a rest is signalled while Fortia is on screen (any of its screens). With the
 * "rest over" alert on: a vibration and, with its tone on, Fortia's tone at media volume, after a
 * 3-2-1 countdown of beeps when that is on too. With the alert off: the two light haptic pulses of
 * before, no sound. While Fortia is not on screen the "rest over" notification announces the end
 * instead, with Android's notification sound and volume ([RestOverAlert]); the tone and the
 * countdown are on-screen only. Pure: the sounds and the vibration are a [Player].
 */
object RestCues {
    /** What the settings ask for: the tone needs the alert, the countdown the tone. */
    data class Options(val alert: Boolean, val tone: Boolean, val countdown: Boolean) {
        companion object {
            fun of(alert: Boolean, tone: Boolean, countdown: Boolean): Options = Options(alert, alert && tone, alert && tone && countdown)
        }
    }

    /** What is followed: the rest timer, whether Fortia is on screen, the settings. */
    data class Watch(val rest: RestTimer?, val onScreen: Boolean, val options: Options)

    enum class Kind {
        /** Other audio is lowered ahead of the first sound (ducking takes a moment). */
        PREPARE,
        BEEP,
        END,
    }

    data class Cue(val at: Long, val kind: Kind)

    /** Plays the cues (Android's audio and vibrator; a fake in tests). */
    interface Player {
        fun prepare()

        fun beep()

        /** The rest is over, with the alert on: the vibration and, with [tone], the end tone; what was prepared is released after it. */
        fun end(tone: Boolean)

        /** The rest is over, with the alert off: two light haptic pulses, no sound. */
        fun pulses()

        /** Nothing more comes (Fortia left the screen, the rest was paused, skipped, replaced or ended unsignalled): released at once. */
        fun stop()
    }

    /**
     * The cues still to come at [now] for the running [timer]: the countdown's beeps at 3, 2 and 1
     * seconds left (each skipped once it is more than [BEEP_LATE_MS] late, or played already:
     * [playedUpTo], the time of the last beep played), then the end, with a [Kind.PREPARE]
     * [FOCUS_LEAD_MS] before the first sound when there is a tone.
     */
    fun cues(timer: RestTimer, options: Options, now: Long, playedUpTo: Long?): List<Cue> {
        val end = timer.endsAt
        val beeps = if (!options.countdown) {
            emptyList()
        } else {
            (COUNTDOWN_BEEPS downTo 1).map { end - it * 1000L }
                .filter { at -> (playedUpTo == null || at > playedUpTo) && beepOnTime(at, now) }
                .map { Cue(it, Kind.BEEP) }
        }
        val sounds = beeps + Cue(end, Kind.END)
        // Nothing to lower other audio for: no tone, or an end too late to be signalled.
        if (!options.tone || !endOnTime(end, now)) return sounds
        return listOf(Cue(sounds.first().at - FOCUS_LEAD_MS, Kind.PREPARE)) + sounds
    }

    /** A beep due at [at] still makes sense at [now] (a late one would break the count). */
    fun beepOnTime(at: Long, now: Long): Boolean = now - at <= BEEP_LATE_MS

    /** The end of the rest at [endsAt] is still signalled at [now] (not, say, when Fortia comes back long after it). */
    fun endOnTime(endsAt: Long, now: Long): Boolean = now - endsAt <= END_LATE_MS

    /**
     * Plays the cues of each rest of [watch] when they come. A rest paused, skipped, replaced or
     * adjusted gets the cues of what it is now; with Fortia off screen nothing plays and the end
     * is left to the notification. At its end a rest is cleared ([consumeEnd]: true only for the
     * first caller) and signalled when that is still on time and [claimEnd] says nobody signalled
     * that end yet (the notification, if Fortia was off screen a moment before): one signal per
     * rest. An end signalled already ([signalled]) gets no countdown either, and other audio is
     * not lowered for it.
     */
    suspend fun follow(
        watch: Flow<Watch>,
        clock: () -> Long,
        consumeEnd: (id: Long) -> Boolean,
        signalled: (endsAt: Long) -> Boolean,
        claimEnd: (endsAt: Long) -> Boolean,
        player: Player,
    ) {
        var playedUpTo: Long? = null
        watch.collectLatest { w ->
            val timer = w.rest?.takeIf { !it.paused } ?: return@collectLatest
            if (!w.onScreen) {
                // Off screen the notification announces the end; the rest is only cleared.
                delay((timer.endsAt - clock()).coerceAtLeast(0))
                consumeEnd(timer.id)
                return@collectLatest
            }
            var ended = false
            try {
                for (cue in cues(timer, w.options, clock(), playedUpTo)) {
                    delay((cue.at - clock()).coerceAtLeast(0))
                    when (cue.kind) {
                        Kind.PREPARE -> if (!signalled(timer.endsAt)) player.prepare()
                        Kind.BEEP -> {
                            if (beepOnTime(cue.at, clock()) && !signalled(timer.endsAt)) player.beep()
                            playedUpTo = cue.at
                        }
                        Kind.END -> {
                            ended = true
                            val signal = consumeEnd(timer.id) && endOnTime(timer.endsAt, clock()) && claimEnd(timer.endsAt)
                            when {
                                !signal -> player.stop()
                                w.options.alert -> player.end(w.options.tone)
                                else -> player.pulses()
                            }
                        }
                    }
                }
            } finally {
                // Left the screen, paused, skipped, adjusted or replaced before the end.
                if (!ended) player.stop()
            }
        }
    }

    /** Beeps before the end, one a second. */
    const val COUNTDOWN_BEEPS = 3

    /** How long before its first sound other audio starts to be lowered (Android lowers it over half a second). */
    const val FOCUS_LEAD_MS = 500L

    /** A beep that comes later than this is skipped. */
    const val BEEP_LATE_MS = 250L

    /** An end that comes later than this is cleared without a signal. */
    const val END_LATE_MS = 3_000L

    /** Sounds play not during a call (or while one rings), and not with the media volume at 0 (nothing would be heard). */
    fun soundAllowed(audioMode: Int, mediaVolume: Int): Boolean = audioMode == AudioManager.MODE_NORMAL && mediaVolume > 0

    /** Android's silent mode silences the vibration too, as it does a notification's (vibrate mode does not). */
    fun vibrationAllowed(ringerMode: Int): Boolean = ringerMode != AudioManager.RINGER_MODE_SILENT
}
