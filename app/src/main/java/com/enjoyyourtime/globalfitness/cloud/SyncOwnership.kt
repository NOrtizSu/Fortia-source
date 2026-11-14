package com.enjoyyourtime.globalfitness.cloud

import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.CustomFoodSource
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Which account this phone's dataset belongs to ([DatasetIdentity.syncedUid]): the bookkeeping the
 * [CloudSyncEngine] does around [DatasetGate.accountSwitched]. Blocking; the engine calls it on IO.
 */
class SyncOwnership(private val record: Record, private val bases: BaseFiles) {
    /** Where the account of the last sync is kept (the `cloud_dataset` preferences on the phone). */
    interface Record {
        fun syncedUid(): String?

        fun setSyncedUid(uid: String?)
    }

    /** The sync bases kept on this phone, one file per account ([SyncStateStore]). */
    interface BaseFiles {
        /** File name of [uid]'s base. */
        fun nameOf(uid: String): String

        /** Every file of the folder: name and a reader of its text (which may fail). */
        fun list(): List<Pair<String, () -> String>>
    }

    /** See [DatasetGate.accountSwitched]; the old-install inference only runs when nothing is recorded. */
    fun accountSwitched(uid: String, datasetId: String): Boolean {
        val synced = record.syncedUid()
        return DatasetGate.accountSwitched(synced, uid, synced == null && otherBaseHolds(uid, datasetId))
    }

    /**
     * Another account than [uid] synced the dataset [datasetId] on this phone (its base names it): how
     * installs from before [DatasetIdentity.syncedUid] tell which account their data belongs to. Only
     * base files count; one that cannot be read or decoded holds nothing.
     */
    fun otherBaseHolds(uid: String, datasetId: String): Boolean {
        val own = bases.nameOf(uid)
        return bases.list().any { (name, text) ->
            name != own && name.startsWith(BASE_PREFIX) && name.endsWith(BASE_SUFFIX) &&
                runCatching { SyncStateCodec.decodeBase(text())?.datasetKey == datasetId }.getOrDefault(false)
        }
    }

    /**
     * A sync of [uid] ended with [mode], its base saved: the dataset is now this account's. Only a sync
     * that wrote or agreed the data records it; a paused, idle or wiped one never does.
     */
    fun synced(uid: String, mode: SyncMode) {
        val wroteData = mode == SyncMode.Merge || mode == SyncMode.AdoptCloud || mode == SyncMode.ReplaceCloud
        if (wroteData && record.syncedUid() != uid) record.setSyncedUid(uid)
    }

    /** [uid]'s cloud copy is gone (deleted here or elsewhere): the next account signed in is not "another" one. */
    fun accountGone(uid: String) {
        if (record.syncedUid() == uid) record.setSyncedUid(null)
    }

    companion object {
        const val BASE_PREFIX = "base_"
        const val BASE_SUFFIX = ".txt"

        /**
         * The food data the user logged ([LocalSnapshot.hasLoggedData]): meals, water, saved meals and own
         * foods created by the user; products cached by a barcode scan do not count.
         */
        fun foodLogged(entries: List<FoodEntry>, customFoods: List<CustomFood>, water: List<WaterEntry>, savedMeals: List<SavedMeal>): Boolean =
            entries.isNotEmpty() || water.isNotEmpty() || savedMeals.isNotEmpty() || customFoods.any { it.source == CustomFoodSource.USER }

        /**
         * [present] once the repository finished loading; true when it did not within [timeoutMs] or
         * failed to load: data that cannot be read is never taken for an empty phone.
         */
        suspend fun presentOnceLoaded(loaded: StateFlow<Boolean>, error: StateFlow<String?>, timeoutMs: Long, present: () -> Boolean): Boolean {
            val ready = withTimeoutOrNull(timeoutMs) { combine(loaded, error) { l, e -> l || e != null }.first { it } }
            return ready == null || error.value != null || present()
        }
    }
}
