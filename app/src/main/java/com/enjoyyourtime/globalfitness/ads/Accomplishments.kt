package com.enjoyyourtime.globalfitness.ads

import com.enjoyyourtime.globalfitness.training.data.ChangeOrigin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The moments after which no interstitial shows for a while ([InterstitialPolicy.afterAccomplishmentMs]):
 * a measurement saved, a workout finished by the user on this phone, a meal logged by the user on this
 * phone (every add path, once per action). Background writes (product photos, cached products, the cloud
 * sync) are not accomplishments.
 *
 * One holder, built with the app before the ads: the signals [record] into it from the start of the
 * process (recording never builds the ads), and the ads read [lastAt] when they are built, so an
 * accomplishment before they exist still holds the interstitial off. Times are on [clock], the
 * interstitial policy's monotonic clock.
 */
class Accomplishments(private val clock: () -> Long) {
    private val _lastAt = MutableStateFlow<Long?>(null)

    /** The latest accomplishment time, null before the first one in this process. */
    val lastAt: StateFlow<Long?> = _lastAt.asStateFlow()

    /** Something was accomplished now (a screen noting a meal it saved, a signal below). Any thread. */
    fun record() {
        val now = clock()
        _lastAt.update { last -> if (last == null || now > last) now else last }
    }

    /** Records every emission of [signals] while [scope] lives (collected from the app's start). */
    fun recordFrom(scope: CoroutineScope, vararg signals: Flow<Unit>) {
        for (signal in signals) scope.launch { signal.collect { record() } }
    }

    companion object {
        /**
         * Emits when a change made on this phone ([ChangeOrigin.LOCAL]) finished the workout that was in
         * progress before it ([active]: the one in progress now, read after each change; [finished]: that
         * workout exists and has ended). A workout finished on another phone arrives as a cloud change and
         * does not count; nor does one discarded (it is gone). The starting state is read once [loaded]
         * returns (the repository has read its file; no write is applied before that), so a workout in
         * progress before a process restart counts when its first change here finishes it.
         */
        fun workoutsFinishedHere(
            changes: Flow<ChangeOrigin>,
            loaded: suspend () -> Unit,
            active: () -> String?,
            finished: (String) -> Boolean,
        ): Flow<Unit> = flow {
            loaded()
            var watched: String? = active()
            changes.collect { origin ->
                val previous = watched
                watched = active()
                if (origin == ChangeOrigin.LOCAL && previous != null && previous != watched && finished(previous)) emit(Unit)
            }
        }
    }
}
