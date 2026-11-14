package com.enjoyyourtime.globalfitness

/**
 * How long the start's splash screen stays: until the first data is loaded (or could not be, then the
 * error shows), and never longer than [MAX_MS] after the start, so a slow load shows the app's own
 * loading indicator instead of a splash that seems to hang.
 */
object SplashHold {
    const val MAX_MS = 2_000L

    fun keep(loaded: Boolean, failed: Boolean, nowMs: Long, createdAtMs: Long): Boolean =
        !loaded && !failed && nowMs - createdAtMs < MAX_MS
}

/**
 * The splash cap's clock, started once per launch: it lives in the activity's view model, so an
 * activity recreated during the splash (a rotation) keeps the original start and the cap stays [SplashHold.MAX_MS].
 */
class SplashTimer(private val clock: () -> Long) {
    private val startedAt = clock()

    fun keep(loaded: Boolean, failed: Boolean): Boolean = SplashHold.keep(loaded, failed, clock(), startedAt)
}
