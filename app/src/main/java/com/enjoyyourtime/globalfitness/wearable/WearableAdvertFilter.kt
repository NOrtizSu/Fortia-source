package com.enjoyyourtime.globalfitness.wearable

import java.util.Locale

/**
 * Drops, before they reach the main thread, the advertisements [WearableDetector] would ignore anyway,
 * at no more cost than the detector's own matching:
 *
 * - a device some driver recognised once always passes from then on, so the detector sees everything
 *   of it exactly as before;
 * - a device no driver recognised is matched again at most once per [rematchIntervalMs] (the detector's
 *   own re-match interval, measured the same way from the last attempt), and its advertisements in
 *   between are dropped, as the detector ignored them. One whose name arrives later (in a scan
 *   response) is recognised at the next attempt, as before.
 *
 * Times are on the detector's clock (elapsed realtime). Not thread safe: one caller at a time.
 */
class WearableAdvertFilter(
    private val registry: WearableRegistry,
    private val rematchIntervalMs: Long = 2_000L,
    private val maxTracked: Int = 1_024,
) {
    /** Addresses some driver recognised, oldest first. */
    private val recognised = LinkedHashSet<String>()

    /** Addresses no driver recognised, with the time of that attempt. */
    private val unrecognisedAt = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > maxTracked
    }

    fun mayMatter(sighting: WearableSighting, now: Long): Boolean {
        val key = sighting.address.uppercase(Locale.ROOT)
        if (key in recognised) return true
        val triedAt = unrecognisedAt[key]
        if (triedAt != null && now - triedAt < rematchIntervalMs) return false
        if (registry.detect(sighting).isEmpty()) {
            unrecognisedAt[key] = now
            return false
        }
        unrecognisedAt.remove(key)
        recognised += key
        while (recognised.size > maxTracked) recognised.remove(recognised.first())
        return true
    }
}
