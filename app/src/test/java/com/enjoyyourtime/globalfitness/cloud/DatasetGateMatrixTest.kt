package com.enjoyyourtime.globalfitness.cloud

import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.CustomFoodSource
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import com.enjoyyourtime.globalfitness.food.testEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every combination of cloud state × phone state × account ownership, with no choice made yet,
 * against the table below: a change to one branch of [DatasetGate.decide] fails a named cell.
 */
class DatasetGateMatrixTest {
    private enum class Cloud {
        /** Nothing in the account. */
        EMPTY,

        /** Only the premium flag (a profile doc without fields or dataset id). */
        PREMIUM_ONLY,

        /** Another dataset, deleted (profile tombstone). */
        OTHER_TOMBSTONED,

        /** Another dataset, live. */
        OTHER_LIVE,

        /** This phone's dataset, live. */
        OURS_LIVE,

        /** This phone's dataset, deleted elsewhere (profile tombstone). */
        OURS_TOMBSTONED,

        /** The copy this phone synced is gone (no profile doc, no measurements, our base says it was synced). */
        WIPED,
    }

    private enum class Phone { NO_PROFILE, PROFILE_ONLY, LOGGED, MEASUREMENTS }

    private enum class Owner(val syncedUid: String?, val anotherBaseHoldsIt: Boolean) {
        /** First sign-in: nothing recorded, no other account's base. */
        FIRST(null, false),

        /** The account recorded at the last sync. */
        SAME("uid-me", false),

        /** An install from before the record, whose data another account's base holds. */
        OLD_INSTALL_OTHER(null, true),

        /** Another account than the one recorded. */
        OTHER("uid-other", false),
    }

    private val merge = "Merge"
    private val adopt = "AdoptCloud"
    private val replace = "ReplaceCloud"
    private val idle = "Idle"
    private val wiped = "RemoteWiped"
    private val askAccount = "ask OTHER_ACCOUNT"
    private val askAccountData = "ask OTHER_ACCOUNT_DATA"
    private val askDifferent = "ask DIFFERENT_DATA"

    /** Expected outcome per (cloud, phone), for the owners FIRST, SAME, OLD_INSTALL_OTHER, OTHER. */
    private val table: Map<Pair<Cloud, Phone>, List<String>> = mapOf(
        (Cloud.EMPTY to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.EMPTY to Phone.PROFILE_ONLY) to listOf(replace, replace, askAccount, askAccount),
        (Cloud.EMPTY to Phone.LOGGED) to listOf(replace, replace, askAccount, askAccount),
        (Cloud.EMPTY to Phone.MEASUREMENTS) to listOf(replace, replace, askAccount, askAccount),

        (Cloud.PREMIUM_ONLY to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.PREMIUM_ONLY to Phone.PROFILE_ONLY) to listOf(replace, replace, askAccount, askAccount),
        (Cloud.PREMIUM_ONLY to Phone.LOGGED) to listOf(replace, replace, askAccount, askAccount),
        (Cloud.PREMIUM_ONLY to Phone.MEASUREMENTS) to listOf(replace, replace, askAccount, askAccount),

        (Cloud.OTHER_TOMBSTONED to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.OTHER_TOMBSTONED to Phone.PROFILE_ONLY) to listOf(replace, replace, askAccount, askAccount),
        (Cloud.OTHER_TOMBSTONED to Phone.LOGGED) to listOf(replace, replace, askAccount, askAccount),
        (Cloud.OTHER_TOMBSTONED to Phone.MEASUREMENTS) to listOf(replace, replace, askAccount, askAccount),

        (Cloud.OTHER_LIVE to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.OTHER_LIVE to Phone.PROFILE_ONLY) to listOf(adopt, adopt, adopt, adopt),
        (Cloud.OTHER_LIVE to Phone.LOGGED) to listOf(adopt, adopt, askAccountData, askAccountData),
        (Cloud.OTHER_LIVE to Phone.MEASUREMENTS) to listOf(askDifferent, askDifferent, askDifferent, askDifferent),

        (Cloud.OURS_LIVE to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.OURS_LIVE to Phone.PROFILE_ONLY) to listOf(merge, merge, merge, merge),
        (Cloud.OURS_LIVE to Phone.LOGGED) to listOf(merge, merge, merge, merge),
        (Cloud.OURS_LIVE to Phone.MEASUREMENTS) to listOf(merge, merge, merge, merge),

        (Cloud.OURS_TOMBSTONED to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.OURS_TOMBSTONED to Phone.PROFILE_ONLY) to listOf(merge, merge, merge, merge),
        (Cloud.OURS_TOMBSTONED to Phone.LOGGED) to listOf(merge, merge, merge, merge),
        (Cloud.OURS_TOMBSTONED to Phone.MEASUREMENTS) to listOf(merge, merge, merge, merge),

        (Cloud.WIPED to Phone.NO_PROFILE) to listOf(idle, idle, idle, idle),
        (Cloud.WIPED to Phone.PROFILE_ONLY) to listOf(wiped, wiped, wiped, wiped),
        (Cloud.WIPED to Phone.LOGGED) to listOf(wiped, wiped, wiped, wiped),
        (Cloud.WIPED to Phone.MEASUREMENTS) to listOf(wiped, wiped, wiped, wiped),
    )

    private val profile = ProfileRecord("Nico", "M", "1990-05-01", 180.0, null, editedAt = 0)
    private val measurement = MeasurementRecord(1_000, 80_000, null, "scale", null, 1_000)

    private fun local(phone: Phone) = LocalSnapshot(
        ownerKey = if (phone == Phone.NO_PROFILE) null else "profile:1:1",
        profile = profile.takeIf { phone != Phone.NO_PROFILE },
        settings = null,
        measurements = if (phone == Phone.MEASUREMENTS) listOf(measurement) else emptyList(),
        devices = emptyList(),
        datasetId = "mine",
        hasLoggedData = phone == Phone.LOGGED || phone == Phone.MEASUREMENTS,
    )

    private fun remote(cloud: Cloud): RemoteSnapshot {
        val doc = when (cloud) {
            Cloud.EMPTY, Cloud.WIPED -> RemoteProfileDoc.Absent
            Cloud.PREMIUM_ONLY -> RemoteProfileDoc.Live(null, null)
            Cloud.OTHER_TOMBSTONED -> RemoteProfileDoc.Deleted(5, "other")
            Cloud.OTHER_LIVE -> RemoteProfileDoc.Live(profile, "other")
            Cloud.OURS_LIVE -> RemoteProfileDoc.Live(profile, "mine")
            Cloud.OURS_TOMBSTONED -> RemoteProfileDoc.Deleted(5, "mine")
        }
        return RemoteSnapshot(doc, null, emptyList(), emptyList(), emptyList(), emptyList(), true, null, false)
    }

    /** This account's base names our dataset only where the account holds (or held) it. */
    private fun base(cloud: Cloud): SyncBase? = when (cloud) {
        Cloud.OURS_LIVE, Cloud.OURS_TOMBSTONED, Cloud.WIPED -> SyncBase("mine", null, 1L, emptyMap(), emptyMap(), profileSynced = true)
        else -> null
    }

    private fun name(mode: SyncMode): String = when (mode) {
        SyncMode.Merge -> merge
        SyncMode.AdoptCloud -> adopt
        SyncMode.ReplaceCloud -> replace
        SyncMode.Idle -> idle
        SyncMode.RemoteWiped -> wiped
        is SyncMode.NeedsChoice -> "ask ${mode.kind}"
    }

    @Test
    fun everyCellMatchesTheTable() {
        assertEquals(Cloud.entries.size * Phone.entries.size, table.size)
        val wrong = ArrayList<String>()
        for (cloud in Cloud.entries) for (phone in Phone.entries) for (owner in Owner.entries) {
            val switched = DatasetGate.accountSwitched(owner.syncedUid, "uid-me", owner.anotherBaseHoldsIt)
            val got = name(DatasetGate.decide(local(phone), remote(cloud), base(cloud), null, switched))
            val expected = table.getValue(cloud to phone)[owner.ordinal]
            if (got != expected) wrong += "$cloud × $phone × $owner: expected $expected, got $got"
        }
        assertEquals(wrong.joinToString("\n"), emptyList<String>(), wrong)
    }

    @Test
    fun waterOrSavedMealsAloneAreLoggedDataLikeMeals() {
        val meal = testEntry(id = "e1")
        val water = WaterEntry("w1", 1_000, 0, 250, 1_000, 1_000)
        val item = SavedMealItem(null, null, "Pan", 50.0, FoodUnit.G, null, null, Nutrients(kcal = 130.0))
        val saved = SavedMeal("s1", "Desayuno", listOf(item), 1_000, 1_000)
        val own = CustomFood("c1", "Galletas", null, null, FoodUnit.G, Nutrients(kcal = 400.0), null, CustomFoodSource.USER, 1, 1)
        val cached = own.copy(id = "c2", source = CustomFoodSource.OFF)
        val phones = mapOf(
            "meals" to SyncOwnership.foodLogged(listOf(meal), emptyList(), emptyList(), emptyList()),
            "water" to SyncOwnership.foodLogged(emptyList(), emptyList(), listOf(water), emptyList()),
            "saved meals" to SyncOwnership.foodLogged(emptyList(), emptyList(), emptyList(), listOf(saved)),
            "own food" to SyncOwnership.foodLogged(emptyList(), listOf(own), emptyList(), emptyList()),
        )
        for ((what, logged) in phones) {
            assertEquals(what, true, logged)
            // Previously synced with another account, signing into one with data of its own: asked first.
            val mode = DatasetGate.decide(local(Phone.PROFILE_ONLY).copy(hasLoggedData = logged), remote(Cloud.OTHER_LIVE), null, null, true)
            assertEquals(what, askAccountData, name(mode))
        }
        // A product cached by a barcode scan is not logged data: nothing to ask.
        val onlyCached = SyncOwnership.foodLogged(emptyList(), listOf(cached), emptyList(), emptyList())
        assertEquals(false, onlyCached)
        assertEquals(adopt, name(DatasetGate.decide(local(Phone.PROFILE_ONLY).copy(hasLoggedData = onlyCached), remote(Cloud.OTHER_LIVE), null, null, true)))
    }

    @Test
    fun noCellOfAnOtherAccountUploadsOrMergesLogsWithoutAsking() {
        // The guarantee behind the table: for a switched account, the only automatic outcomes keep this
        // phone's data out of the account (Idle), restore with nothing logged here, or merge our own dataset.
        for (cloud in Cloud.entries) for (phone in Phone.entries) for (owner in listOf(Owner.OLD_INSTALL_OTHER, Owner.OTHER)) {
            val mode = DatasetGate.decide(local(phone), remote(cloud), base(cloud), null, true)
            val ours = cloud == Cloud.OURS_LIVE || cloud == Cloud.OURS_TOMBSTONED || cloud == Cloud.WIPED
            if (mode == SyncMode.ReplaceCloud) throw AssertionError("$cloud × $phone × $owner uploads without asking")
            if (mode == SyncMode.AdoptCloud && phone != Phone.PROFILE_ONLY) throw AssertionError("$cloud × $phone × $owner merges logs without asking")
            if (mode == SyncMode.Merge && !ours) throw AssertionError("$cloud × $phone × $owner merges another dataset")
        }
    }
}
