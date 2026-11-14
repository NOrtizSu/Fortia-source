package com.enjoyyourtime.globalfitness.cloud

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The account bookkeeping the sync engine does around [DatasetIdentity.syncedUid], with fake stores. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncOwnershipTest {
    private class FakeRecord(var uid: String? = null) : SyncOwnership.Record {
        var writes = 0

        override fun syncedUid(): String? = uid

        override fun setSyncedUid(uid: String?) {
            writes++
            this.uid = uid
        }
    }

    /** The cloud_sync folder: file name to text (null: the file cannot be read). */
    private class FakeFiles(val files: MutableMap<String, String?> = linkedMapOf()) : SyncOwnership.BaseFiles {
        override fun nameOf(uid: String): String = "base_$uid.txt"

        override fun list(): List<Pair<String, () -> String>> =
            files.map { (name, text) -> name to { text ?: throw java.io.IOException("unreadable") } }
    }

    private fun base(dataset: String) = SyncStateCodec.encodeBase(SyncBase(dataset, null, 1L, emptyMap(), emptyMap()))

    @Test
    fun recordedOnlyWhenASyncWroteOrAgreedTheData() {
        for (mode in listOf(SyncMode.Merge, SyncMode.AdoptCloud, SyncMode.ReplaceCloud)) {
            val record = FakeRecord()
            SyncOwnership(record, FakeFiles()).synced("uid-a", mode)
            assertEquals(mode.toString(), "uid-a", record.uid)
        }
        val paused = listOf(
            SyncMode.Idle,
            SyncMode.RemoteWiped,
            SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT),
            SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT_DATA),
            SyncMode.NeedsChoice(ConflictKind.DIFFERENT_DATA),
            SyncMode.NeedsChoice(ConflictKind.MASS_DELETE),
        )
        for (mode in paused) {
            val record = FakeRecord("uid-a")
            SyncOwnership(record, FakeFiles()).synced("uid-b", mode)
            assertEquals(mode.toString(), "uid-a", record.uid)
            assertEquals(0, record.writes)
        }
    }

    @Test
    fun theSameAccountIsNotWrittenAgain() {
        val record = FakeRecord("uid-a")
        SyncOwnership(record, FakeFiles()).synced("uid-a", SyncMode.Merge)
        assertEquals(0, record.writes)
    }

    @Test
    fun aDeletedOrWipedAccountIsForgotten() {
        val record = FakeRecord("uid-a")
        val ownership = SyncOwnership(record, FakeFiles())
        // Another account's deletion leaves the record alone.
        ownership.accountGone("uid-b")
        assertEquals("uid-a", record.uid)
        // Deleted here (deleteCloudDataAndAccount) or elsewhere (onRemoteWiped): the same call.
        ownership.accountGone("uid-a")
        assertNull(record.uid)
        // The next account is then a first sign-in, not a switch.
        assertFalse(ownership.accountSwitched("uid-b", "ds"))
    }

    @Test
    fun signingOutAtThePromptLeavesItAsItWasSoTheNextSignInAsksAgain() {
        val record = FakeRecord("uid-a")
        val ownership = SyncOwnership(record, FakeFiles())
        assertTrue(ownership.accountSwitched("uid-b", "ds"))
        // NeedsChoice(OTHER_ACCOUNT), then SIGN_OUT: the engine never reaches synced(); nothing is recorded.
        ownership.synced("uid-b", SyncMode.NeedsChoice(ConflictKind.OTHER_ACCOUNT))
        assertEquals("uid-a", record.uid)
        assertTrue(ownership.accountSwitched("uid-b", "ds"))
        assertFalse(ownership.accountSwitched("uid-a", "ds"))
    }

    @Test
    fun oldInstallsTellTheirAccountFromTheBaseFiles() {
        val files = FakeFiles(linkedMapOf("base_uid-a.txt" to base("ds")))
        val ownership = SyncOwnership(FakeRecord(null), files)
        // The account it has always used: its own base, not "another".
        assertFalse(ownership.accountSwitched("uid-a", "ds"))
        // Another account signing in: uid-a's base holds this dataset.
        assertTrue(ownership.accountSwitched("uid-b", "ds"))
        // A base of another dataset says nothing about this one.
        assertFalse(ownership.accountSwitched("uid-b", "other-ds"))
        // Once something is recorded, the files are not consulted.
        assertFalse(SyncOwnership(FakeRecord("uid-b"), files).accountSwitched("uid-b", "ds"))
    }

    @Test
    fun onlyBaseFilesThatDecodeCount() {
        val files = FakeFiles(
            linkedMapOf(
                // Other bookkeeping of uid-a holding the same text: not a base.
                "training_uid-a.txt" to base("ds"),
                "food_uid-a.txt" to base("ds"),
                "base_uid-a.txt.tmp" to base("ds"),
                "edit_stamps.txt" to base("ds"),
                // Bases that cannot be used.
                "base_uid-c.txt" to "garbage\nv\t1",
                "base_uid-d.txt" to null,
            ),
        )
        val ownership = SyncOwnership(FakeRecord(null), files)
        assertFalse(ownership.otherBaseHolds("uid-b", "ds"))
        files.files["base_uid-e.txt"] = base("ds")
        assertTrue(ownership.otherBaseHolds("uid-b", "ds"))
        // The account's own base never counts.
        assertFalse(ownership.otherBaseHolds("uid-e", "ds"))
    }

    // ---- logged data -----------------------------------------------------------------------------

    @Test
    fun dataThatDoesNotLoadInTimeCountsAsPresent() = runTest {
        val loaded = MutableStateFlow(false)
        val error = MutableStateFlow<String?>(null)
        val answer = async { SyncOwnership.presentOnceLoaded(loaded, error, 30_000L) { false } }
        advanceTimeBy(29_999L)
        runCurrent()
        assertFalse(answer.isCompleted)
        advanceTimeBy(2L)
        runCurrent()
        assertTrue(answer.await())
    }

    @Test
    fun loadedDataIsReadAndAFailedLoadCountsAsPresent() = runTest {
        assertFalse(SyncOwnership.presentOnceLoaded(MutableStateFlow(true), MutableStateFlow(null), 30_000L) { false })
        assertTrue(SyncOwnership.presentOnceLoaded(MutableStateFlow(true), MutableStateFlow(null), 30_000L) { true })
        assertTrue(SyncOwnership.presentOnceLoaded(MutableStateFlow(false), MutableStateFlow("disk I/O error"), 30_000L) { false })
    }
}
