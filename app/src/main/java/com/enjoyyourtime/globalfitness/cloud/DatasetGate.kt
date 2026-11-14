package com.enjoyyourtime.globalfitness.cloud

/** Why the sync is paused waiting for the user. */
enum class ConflictKind {
    /** The phone and the cloud hold different datasets, and the phone has scale measurements of its own. */
    DIFFERENT_DATA,

    /** The phone deleted many measurements at once since the last sync. */
    MASS_DELETE,

    /**
     * Signed into an account that holds no data, while this phone's data was last synced under
     * another account: nothing is uploaded until the user says so.
     */
    OTHER_ACCOUNT,

    /**
     * Signed into an account with data of its own, while this phone (no measurements, but workouts or
     * meals) was last synced under another account: its records are not merged in without asking.
     */
    OTHER_ACCOUNT_DATA,
}

/** The user's answer to a [ConflictKind]. */
enum class ConflictChoice {
    /** DIFFERENT_DATA: replace this phone's data with the cloud copy. */
    RESTORE_CLOUD,

    /** DIFFERENT_DATA: replace the cloud copy with this phone's data. */
    REPLACE_CLOUD,

    /** MASS_DELETE: delete them from the cloud too. */
    CONFIRM_DELETIONS,

    /** MASS_DELETE: bring the deleted measurements back from the cloud. */
    UNDO_DELETIONS,

    /** OTHER_ACCOUNT: copy this phone's data to the account signed in (replaces what is left in that account). */
    COPY_TO_ACCOUNT,

    /**
     * OTHER_ACCOUNT_DATA: take the account's data and add this phone's workouts and meals to it
     * (AdoptCloud with [TrainingMode.ADOPT_MERGE]: nothing is deleted).
     */
    ADOPT_AND_ADD,

    /** OTHER_ACCOUNT, OTHER_ACCOUNT_DATA: sign out; the data stays on this phone and nothing is uploaded. */
    SIGN_OUT,
}

sealed interface SyncMode {
    /** Same dataset on both sides: three-way merge. */
    data object Merge : SyncMode

    /** Replace the phone's data with the cloud copy and take over its dataset id. */
    data object AdoptCloud : SyncMode

    /** Replace the cloud copy with the phone's data. */
    data object ReplaceCloud : SyncMode

    /** Nothing to back up yet (no local profile). */
    data object Idle : SyncMode

    /** The cloud copy this phone synced was deleted (e.g. account deleted elsewhere): stop and sign out. */
    data object RemoteWiped : SyncMode

    /** Pause and ask the user. */
    data class NeedsChoice(val kind: ConflictKind) : SyncMode
}

/** Pure decision of how to sync, from the dataset ids on both sides (never merges two different people). */
object DatasetGate {
    /**
     * [accountSwitched]: this phone's dataset was last synced under another account (see
     * [accountSwitched] below); an account that holds none of our data then gets nothing without
     * asking, and this phone's workouts and meals are not merged into an account with data without asking.
     */
    fun decide(
        local: LocalSnapshot,
        remote: RemoteSnapshot,
        base: SyncBase?,
        choice: ConflictChoice?,
        accountSwitched: Boolean = false,
    ): SyncMode {
        val sameBase = base != null && base.datasetKey == local.datasetId
        // A doc with neither profile fields nor dataset id (e.g. only the premium flag) holds no dataset.
        val doc = remote.profileDoc.let {
            if (it is RemoteProfileDoc.Live && it.record == null && it.datasetId == null) RemoteProfileDoc.Absent else it
        }
        if (local.profile == null) {
            // Only a profile deleted on this phone has something to propagate; never resurrect it.
            val ourDatasetLive = doc is RemoteProfileDoc.Live && doc.datasetId == local.datasetId
            return if (local.profileDeletedAt != null && ourDatasetLive) SyncMode.Merge else SyncMode.Idle
        }
        // An empty account (none of our dataset in it): this phone's data goes there, unless it belongs to another account.
        val toEmptyAccount = if (accountSwitched && choice != ConflictChoice.COPY_TO_ACCOUNT) {
            SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT)
        } else {
            SyncMode.ReplaceCloud
        }
        return when (doc) {
            RemoteProfileDoc.Absent -> when {
                sameBase && base!!.profileSynced && remote.anyMeasurementDoc == false -> SyncMode.RemoteWiped
                sameBase -> SyncMode.Merge
                else -> toEmptyAccount // nothing of ours in the cloud yet
            }
            is RemoteProfileDoc.Deleted ->
                if (doc.datasetId == local.datasetId) SyncMode.Merge else toEmptyAccount
            is RemoteProfileDoc.Live -> when {
                doc.datasetId == local.datasetId -> SyncMode.Merge
                choice == ConflictChoice.RESTORE_CLOUD -> SyncMode.AdoptCloud
                choice == ConflictChoice.REPLACE_CLOUD -> SyncMode.ReplaceCloud
                choice == ConflictChoice.ADOPT_AND_ADD -> SyncMode.AdoptCloud
                local.measurements.isNotEmpty() -> SyncMode.NeedsChoice(ConflictKind.DIFFERENT_DATA)
                // Another account's workouts and meals are not merged into this one without asking.
                accountSwitched && local.hasLoggedData -> SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT_DATA)
                // A new phone (or one with only workouts and meals) signing into its account: the
                // account's data comes in and what was logged here is kept (TrainingMode.ADOPT_MERGE).
                else -> SyncMode.AdoptCloud
            }
        }
    }

    /**
     * Whether the phone's dataset was last synced under an account other than [uid]: the account
     * recorded at the last sync ([syncedUid]), or for installs from before it was recorded (null),
     * whether another account's sync record on this phone holds the dataset ([anotherAccountHoldsIt]).
     * A first sign-in, or the account an old install has always used, is never a switch.
     */
    fun accountSwitched(syncedUid: String?, uid: String, anotherAccountHoldsIt: Boolean): Boolean =
        if (syncedUid != null) syncedUid != uid else anotherAccountHoldsIt
}
