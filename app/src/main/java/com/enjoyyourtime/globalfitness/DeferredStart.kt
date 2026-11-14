package com.enjoyyourtime.globalfitness

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Builds the app container's modules that the first screen does not need, after the first frame, one
 * per [post]ed main-thread message (frames can be drawn in between), each once. Steps run in [ORDER]:
 * the purchase before the ads (the ads wait for its "remove ads" entitlement, whose short timeout
 * starts when it is built) and the account before its cloud sync, as in the start before they were
 * deferred. A process without a screen builds only [WITHOUT_UI]. Main thread only.
 */
class DeferredStart(private val post: (() -> Unit) -> Unit, private val modules: Modules) {
    enum class Step { BILLING, ACCOUNT, CLOUD_SYNC, ADS, REVIEWS, WEARABLES }

    /** What each step builds (the container's lazy modules). */
    interface Modules {
        fun billing()
        fun account()
        fun cloudSync()
        fun ads()
        fun reviews()
        fun wearables()
    }

    private val requested = HashSet<Step>()
    private var readyPosted = false
    private val _ready = MutableStateFlow(false)

    /** Every module was built: the screens may read them (they show neutral values before). */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Builds [steps] not built or requested yet, in [ORDER]. */
    fun start(steps: Collection<Step>) {
        for (step in ORDER) {
            if (step in steps && requested.add(step)) post { build(step) }
        }
        if (!readyPosted && requested.containsAll(ORDER)) {
            readyPosted = true
            post { _ready.value = true }
        }
    }

    private fun build(step: Step) = when (step) {
        Step.BILLING -> modules.billing()
        Step.ACCOUNT -> modules.account()
        Step.CLOUD_SYNC -> modules.cloudSync()
        Step.ADS -> modules.ads()
        Step.REVIEWS -> modules.reviews()
        Step.WEARABLES -> modules.wearables()
    }

    companion object {
        val ORDER: List<Step> = listOf(Step.BILLING, Step.ACCOUNT, Step.CLOUD_SYNC, Step.ADS, Step.REVIEWS, Step.WEARABLES)

        /**
         * A process started without a screen (a notification action, an alarm, boot) builds only what
         * 1.9.1 relied on there: the purchase (acknowledged and restored) and the account with its cloud
         * sync (local changes made there are backed up). Ads, the rating card and the wearables wait for
         * a screen or their first use.
         */
        val WITHOUT_UI: List<Step> = listOf(Step.BILLING, Step.ACCOUNT, Step.CLOUD_SYNC)
    }
}
