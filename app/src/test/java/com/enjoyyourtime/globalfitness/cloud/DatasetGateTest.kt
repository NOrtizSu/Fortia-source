package com.enjoyyourtime.globalfitness.cloud

import org.junit.Assert.assertEquals
import org.junit.Test

class DatasetGateTest {
    private val profile = ProfileRecord("Nico", "M", "1990-05-01", 180.0, null, editedAt = 0)
    private val measurement = MeasurementRecord(1_000, 80_000, null, "scale", null, 1_000)

    private fun local(
        datasetId: String = "mine",
        p: ProfileRecord? = profile,
        measurements: List<MeasurementRecord> = listOf(measurement),
        profileDeletedAt: Long? = null,
    ) = LocalSnapshot("profile:1:1", p, null, measurements, emptyList(), datasetId = datasetId, profileDeletedAt = profileDeletedAt)

    private fun remote(doc: RemoteProfileDoc, anyMeasurementDoc: Boolean? = null) =
        RemoteSnapshot(doc, null, emptyList(), emptyList(), emptyList(), emptyList(), true, null, anyMeasurementDoc)

    private fun base(datasetKey: String = "mine", profileSynced: Boolean = true) =
        SyncBase(datasetKey, null, 1L, emptyMap(), emptyMap(), profileSynced)

    private fun liveCloud(datasetId: String?) = RemoteProfileDoc.Live(profile, datasetId)

    @Test
    fun sameDatasetMerges() {
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(liveCloud("mine")), null, null))
    }

    @Test
    fun emptyCloudGetsThisPhonesData() {
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, false), null, null))
        // A cloud dataset that was deleted (profile tombstone of another dataset) counts as empty too.
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(RemoteProfileDoc.Deleted(5, "other")), null, null))
    }

    @Test
    fun differentDataOnBothSidesAsksTheUser() {
        assertEquals(
            SyncMode.NeedsChoice(ConflictKind.DIFFERENT_DATA),
            DatasetGate.decide(local(), remote(liveCloud("other")), base(), null),
        )
        // A cloud copy from before dataset ids existed is treated as different, never merged blindly.
        assertEquals(
            SyncMode.NeedsChoice(ConflictKind.DIFFERENT_DATA),
            DatasetGate.decide(local(), remote(liveCloud(null)), null, null),
        )
    }

    @Test
    fun theUsersChoiceDecides() {
        assertEquals(SyncMode.AdoptCloud, DatasetGate.decide(local(), remote(liveCloud("other")), null, ConflictChoice.RESTORE_CLOUD))
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(liveCloud("other")), null, ConflictChoice.REPLACE_CLOUD))
    }

    @Test
    fun freshProfileOnANewPhoneRestoresAutomatically() {
        assertEquals(SyncMode.AdoptCloud, DatasetGate.decide(local(measurements = emptyList()), remote(liveCloud("other")), null, null))
    }

    @Test
    fun cloudWipedAfterSyncingStopsInsteadOfReuploading() {
        assertEquals(SyncMode.RemoteWiped, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, anyMeasurementDoc = false), base(), null))
        // Measurements still there: not a wipe, the profile is simply uploaded again.
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, anyMeasurementDoc = true), base(), null))
        // Never synced this dataset: just an empty cloud.
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, false), base("other"), null))
    }

    @Test
    fun noLocalProfileNeverResurrectsTheCloudOne() {
        assertEquals(SyncMode.Idle, DatasetGate.decide(local(p = null, measurements = emptyList()), remote(liveCloud("mine")), base(), null))
        // ...but a profile deleted here is propagated by a merge of the same dataset.
        assertEquals(
            SyncMode.Merge,
            DatasetGate.decide(local(p = null, measurements = emptyList(), profileDeletedAt = 9), remote(liveCloud("mine")), base(), null),
        )
        assertEquals(
            SyncMode.Idle,
            DatasetGate.decide(local(p = null, measurements = emptyList(), profileDeletedAt = 9), remote(liveCloud("other")), base(), null),
        )
    }

    @Test
    fun profileDocWithOnlyThePremiumFlagHoldsNoDataset() {
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(RemoteProfileDoc.Live(null, null)), null, null))
    }

    @Test
    fun sameDatasetWithProfileTombstoneMerges() {
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(RemoteProfileDoc.Deleted(5, "mine")), base(), null))
    }

    // ---- B2: another account ------------------------------------------------------------------

    private val otherAccount = SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT)

    @Test
    fun anEmptyOtherAccountGetsNothingWithoutAsking() {
        assertEquals(otherAccount, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, false), null, null, accountSwitched = true))
        // An account whose own dataset was deleted counts as empty too.
        assertEquals(otherAccount, DatasetGate.decide(local(), remote(RemoteProfileDoc.Deleted(5, "other")), null, null, accountSwitched = true))
        // Only the premium flag: no dataset there either.
        assertEquals(otherAccount, DatasetGate.decide(local(), remote(RemoteProfileDoc.Live(null, null)), null, null, accountSwitched = true))
        // A food-only phone is asked the same way.
        val foodOnly = local(measurements = emptyList()).copy(hasLoggedData = true)
        assertEquals(otherAccount, DatasetGate.decide(foodOnly, remote(RemoteProfileDoc.Absent, false), null, null, accountSwitched = true))
    }

    @Test
    fun copyingToTheOtherAccountIsTheUsersChoice() {
        val mode = DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, false), null, ConflictChoice.COPY_TO_ACCOUNT, accountSwitched = true)
        assertEquals(SyncMode.ReplaceCloud, mode)
        // It never deletes training in the cloud: the non-destructive union, as for any empty cloud.
        assertEquals(TrainingMode.UNION, TrainingMerge.transitionFor(mode, ConflictChoice.COPY_TO_ACCOUNT))
    }

    @Test
    fun anOtherAccountWithDataAsksAsBefore() {
        assertEquals(
            SyncMode.NeedsChoice(ConflictKind.DIFFERENT_DATA),
            DatasetGate.decide(local(), remote(liveCloud("other")), null, null, accountSwitched = true),
        )
        // ...and an account that already holds this phone's dataset merges.
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(liveCloud("mine")), null, null, accountSwitched = true))
    }

    @Test
    fun theSameAccountNeverAsks() {
        // This account's own sync record holds the dataset (its cloud copy emptied by something else): merged.
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, true), base(), null, accountSwitched = true))
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, false), null, null, accountSwitched = false))
    }

    @Test
    fun whichAccountTheDataBelongsTo() {
        // Recorded at the last sync.
        assertEquals(false, DatasetGate.accountSwitched("uid-a", "uid-a", anotherAccountHoldsIt = true))
        assertEquals(true, DatasetGate.accountSwitched("uid-a", "uid-b", anotherAccountHoldsIt = false))
        // Installs from before it was recorded: the account they have always used is not a switch...
        assertEquals(false, DatasetGate.accountSwitched(null, "uid-a", anotherAccountHoldsIt = false))
        // ...nor a first sign-in; another account's sync record holding this dataset is.
        assertEquals(true, DatasetGate.accountSwitched(null, "uid-b", anotherAccountHoldsIt = true))
    }

    @Test
    fun aFirstSignInOnAnOldInstallUploadsAsBefore() {
        val switched = DatasetGate.accountSwitched(null, "uid-a", anotherAccountHoldsIt = false)
        assertEquals(SyncMode.ReplaceCloud, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, false), null, null, switched))
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(liveCloud("mine")), base(), null, switched))
    }

    @Test
    fun switchedRowsWithoutAChoiceToMake() {
        // Our own dataset tombstoned in the account: propagated by a merge, whatever account it is.
        assertEquals(SyncMode.Merge, DatasetGate.decide(local(), remote(RemoteProfileDoc.Deleted(5, "mine")), base(), null, accountSwitched = true))
        // No profile here: nothing to back up, nothing to ask.
        assertEquals(SyncMode.Idle, DatasetGate.decide(local(p = null, measurements = emptyList()), remote(RemoteProfileDoc.Absent, false), null, null, accountSwitched = true))
        assertEquals(SyncMode.Idle, DatasetGate.decide(local(p = null, measurements = emptyList()), remote(liveCloud("other")), null, null, accountSwitched = true))
        // This account's synced copy is gone: stop and sign out, never a prompt.
        assertEquals(SyncMode.RemoteWiped, DatasetGate.decide(local(), remote(RemoteProfileDoc.Absent, anyMeasurementDoc = false), base(), null, accountSwitched = true))
    }

    // ---- B3: no measurements on this phone, another dataset in the account -----------------------

    private val logged = local(measurements = emptyList()).copy(hasLoggedData = true)
    private val profileOnly = local(measurements = emptyList())
    private val otherAccountData = SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT_DATA)

    @Test
    fun ownAccountAdoptsAndKeepsWhatWasLoggedHere() {
        for (phone in listOf(profileOnly, logged)) {
            val mode = DatasetGate.decide(phone, remote(liveCloud("other")), null, null, accountSwitched = false)
            assertEquals(SyncMode.AdoptCloud, mode)
            // As 1.9.1: the phone's workouts and meals are merged in, never deleted.
            assertEquals(TrainingMode.ADOPT_MERGE, TrainingMerge.transitionFor(mode, null))
        }
    }

    @Test
    fun anotherAccountWithDataAsksBeforeMergingThisPhonesRecords() {
        assertEquals(otherAccountData, DatasetGate.decide(logged, remote(liveCloud("other")), null, null, accountSwitched = true))
        // Nothing logged here: nothing would be mixed, the account's data simply comes in.
        assertEquals(SyncMode.AdoptCloud, DatasetGate.decide(profileOnly, remote(liveCloud("other")), null, null, accountSwitched = true))
        // A cloud copy from before dataset ids is another dataset too.
        assertEquals(otherAccountData, DatasetGate.decide(logged, remote(liveCloud(null)), null, null, accountSwitched = true))
    }

    @Test
    fun adoptAndAddDeletesNothing() {
        val mode = DatasetGate.decide(logged, remote(liveCloud("other")), null, ConflictChoice.ADOPT_AND_ADD, accountSwitched = true)
        assertEquals(SyncMode.AdoptCloud, mode)
        assertEquals(TrainingMode.ADOPT_MERGE, TrainingMerge.transitionFor(mode, ConflictChoice.ADOPT_AND_ADD))
    }

    @Test
    fun measurementsOnThisPhoneAskAsIn191() {
        for (switched in listOf(false, true)) {
            assertEquals(
                SyncMode.NeedsChoice(ConflictKind.DIFFERENT_DATA),
                DatasetGate.decide(local().copy(hasLoggedData = true), remote(liveCloud("other")), null, null, switched),
            )
        }
    }
}
