package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.cloud.FirestoreCodec.Decoded
import com.enjoyyourtime.globalfitness.cloud.FoodCodec
import com.enjoyyourtime.globalfitness.cloud.FoodKind
import com.enjoyyourtime.globalfitness.cloud.FoodMerge
import com.enjoyyourtime.globalfitness.food.data.ExportLedgerEntry
import com.enjoyyourtime.globalfitness.food.data.FoodBatch
import com.enjoyyourtime.globalfitness.food.data.FoodRepository
import com.enjoyyourtime.globalfitness.food.data.FoodRows
import com.enjoyyourtime.globalfitness.food.data.FoodSchema
import com.enjoyyourtime.globalfitness.food.data.FoodVersions
import com.enjoyyourtime.globalfitness.food.domain.WaterMath
import com.enjoyyourtime.globalfitness.food.domain.WaterProgress
import com.enjoyyourtime.globalfitness.food.model.FoodTombstones
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import com.enjoyyourtime.globalfitness.health.WaterExportPlanner
import com.enjoyyourtime.globalfitness.ui.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** The water log: food.db version 5, the repository, the day's arithmetic, Health Connect and the backup documents. */
@OptIn(ExperimentalCoroutinesApi::class)
class WaterTest {
    // ---- food.db on a real SQLite --------------------------------------------------------------

    private fun columns(db: Connection, table: String): List<String> =
        db.createStatement().executeQuery("PRAGMA table_info($table)").use { rs ->
            buildList { while (rs.next()) add(rs.getString("name")) }
        }

    private fun tables(db: Connection): Set<String> =
        db.createStatement().executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { rs ->
            buildSet { while (rs.next()) add(rs.getString(1)) }
        }

    private fun sql(db: Connection) = object : FoodSchema.Sql {
        val statements = mutableListOf<String>()

        override fun exec(sql: String) {
            statements += sql
            db.createStatement().execute(sql)
        }

        override fun columns(table: String): Set<String> = columns(db, table).toSet()
    }

    private fun insert(db: Connection, table: String, row: Map<String, Any?>) {
        val names = row.keys.toList()
        db.prepareStatement("INSERT OR REPLACE INTO $table (${names.joinToString()}) VALUES (${names.joinToString { "?" }})").use { st ->
            names.forEachIndexed { i, c -> st.setObject(i + 1, row[c]) }
            st.executeUpdate()
        }
    }

    private fun readWater(db: Connection): List<WaterEntry> =
        db.createStatement().executeQuery("SELECT ${FoodSchema.WATER_COLUMNS.joinToString()} FROM water_entries ORDER BY drunk_at, id").use { rs ->
            buildList { while (rs.next()) add(FoodRows.waterOf { name -> rs.getObject(name) }) }
        }

    /** food.db as 1.8.0 / 1.9.1 created it (version 4): this version's tables without the water ones (nor later ones). */
    private fun v4Schema(db: Connection) {
        FoodSchema.CREATE.filterNot { "water" in it || "saved_meals" in it }.forEach { db.createStatement().execute(it) }
    }

    @Test
    fun versionHasWater() {
        // Water came with version 5; saved meals (version 6) keep its tables as they are.
        assertTrue(FoodSchema.VERSION >= 5)
    }

    @Test
    fun aFileOf191UpgradesToWaterKeepingItsMeals() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            v4Schema(db)
            assertFalse("water_entries" in tables(db))
            insert(db, "food_entries", FoodRows.entryRow(testEntry(id = "e1", updatedAt = 3)))
            insert(db, "tombstones", mapOf("kind" to FoodTombstones.ENTRY, "id" to "gone", "deleted_at" to 9L))
            val sql = sql(db)
            FoodSchema.upgrade(sql, 4)
            assertTrue(sql.statements.none { it.startsWith("ALTER") })
            assertEquals(FoodSchema.WATER_COLUMNS, columns(db, "water_entries"))
            assertEquals(listOf("entry_id", "version", "record_id", "exported_at", "device"), columns(db, "hc_water_export"))
            // The meals and their tombstones are untouched.
            db.createStatement().executeQuery("SELECT COUNT(*) FROM food_entries").use { rs ->
                rs.next()
                assertEquals(1, rs.getInt(1))
            }
            db.createStatement().executeQuery("SELECT COUNT(*) FROM tombstones").use { rs ->
                rs.next()
                assertEquals(1, rs.getInt(1))
            }
            // A drink can be stored and read back at once.
            val drink = WaterEntry("w1", 1_700_000_000_000L, 3600, 250, 1, 2)
            insert(db, "water_entries", FoodRows.waterRow(drink))
            assertEquals(listOf(drink), readWater(db))
        }
    }

    @Test
    fun aFileOfThisVersionOpenedBy191AndBackAgainKeepsItsDrinks() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            FoodSchema.CREATE.forEach { db.createStatement().execute(it) }
            val drink = WaterEntry("w1", 1_700_000_000_000L, -18_000, 500, 1, 2)
            insert(db, "water_entries", FoodRows.waterRow(drink))
            insert(db, "hc_water_export", mapOf("entry_id" to "w1", "version" to 2L, "record_id" to "r1", "exported_at" to 3L, "device" to "d"))
            // 1.9.1 opens it as it is (onDowngrade does nothing); Android marks it version 4; this version upgrades it again.
            val sql = sql(db)
            FoodSchema.upgrade(sql, 4)
            assertTrue(sql.statements.none { it.startsWith("ALTER") })
            assertEquals(listOf(drink), readWater(db))
            db.createStatement().executeQuery("SELECT record_id FROM hc_water_export").use { rs ->
                assertTrue(rs.next())
                assertEquals("r1", rs.getString(1))
            }
        }
    }

    @Test
    fun aFileOf150UpgradesAllTheWayToWater() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            v4Schema(db)
            FoodSchema.upgrade(sql(db), 1)
            assertEquals(FoodSchema.WATER_COLUMNS, columns(db, "water_entries"))
            assertEquals(FoodSchema.ENTRY_COLUMNS, columns(db, "food_entries"))
        }
    }

    @Test
    fun waterRowsRoundTrip() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            FoodSchema.CREATE.forEach { db.createStatement().execute(it) }
            val a = WaterEntry("a", 1_700_000_000_000L, 3600, 250, 10, 11)
            val b = WaterEntry("b", 1_700_000_100_000L, 19_800, 3_000, 12, 13)
            insert(db, "water_entries", FoodRows.waterRow(b))
            insert(db, "water_entries", FoodRows.waterRow(a))
            assertEquals(listOf(a, b), readWater(db))
        }
    }

    // ---- repository ------------------------------------------------------------------------------

    private var now = 1_000_000L
    private var ids = 0
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    private fun TestScope.repository(store: FakeFoodStore = FakeFoodStore()): FoodRepository {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher).also { scopes += it }
        return FoodRepository(store, scope, io = dispatcher, clock = { now }, newId = { "w${ids++}" })
    }

    @Test
    fun addDeleteAndUndo() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val glass = repo.addWater(250, at = 5_000L, zoneOffsetSeconds = 3600)
        assertEquals(WaterEntry("w0", 5_000L, 3600, 250, now, now), glass)
        assertEquals(listOf(glass), repo.water.value)
        assertEquals(glass, store.water["w0"])

        now += 1_000
        val gone = repo.deleteWater(glass.id)
        assertEquals(glass, gone)
        assertTrue(repo.water.value.isEmpty())
        val tomb = store.tombstones.getValue(FoodTombstones.WATER to glass.id)
        assertTrue("the tombstone is newer than the drink", tomb.deletedAt > glass.updatedAt)
        assertNull("already gone", repo.deleteWater(glass.id))

        // "Undo": the same drink comes back, newer than its tombstone (the backup keeps it).
        val back = repo.restoreWater(glass)
        assertEquals(glass.id, back.id)
        assertTrue(back.updatedAt > tomb.deletedAt)
        assertFalse(FoodTombstones.WATER to glass.id in store.tombstones)
        assertEquals(listOf(back), repo.water.value)
    }

    @Test
    fun drinksLoadAtStartOldestFirst() = runTest {
        val store = FakeFoodStore()
        store.water["late"] = WaterEntry("late", 9_000, 0, 500, 1, 1)
        store.water["early"] = WaterEntry("early", 1_000, 0, 250, 1, 1)
        val repo = repository(store)
        advanceUntilIdle()
        assertEquals(listOf("early", "late"), repo.water.value.map { it.id })
    }

    @Test
    fun aCloudBatchNeverOverwritesADrinkChangedDuringTheSync() = runTest {
        val repo = repository()
        advanceUntilIdle()
        val mine = repo.addWater(250, 1_000, 0)
        val seen = FoodVersions(water = mapOf(mine.id to mine.updatedAt))
        // Deleted here while the sync ran: the cloud's older copy is not applied.
        repo.deleteWater(mine.id)
        val (applied, _) = repo.applyRemoteIfUnchanged(FoodBatch(upsertWater = listOf(mine.copy(ml = 330))), seen)
        assertTrue(applied.upsertWater.isEmpty())
        assertTrue(repo.water.value.isEmpty())
        // A new drink from the other phone (unknown here, unknown when read) is applied.
        val other = WaterEntry("other", 2_000, 0, 500, 5, 5)
        val (applied2, _) = repo.applyRemoteIfUnchanged(FoodBatch(upsertWater = listOf(other)), FoodVersions())
        assertEquals(listOf(other), applied2.upsertWater)
        assertEquals(listOf(other), repo.water.value)
        // Removed on the other phone.
        repo.applyRemoteIfUnchanged(FoodBatch(removeWater = listOf("other")), FoodVersions(water = mapOf("other" to 5L)))
        assertTrue(repo.water.value.isEmpty())
    }

    @Test
    fun theSnapshotHasTheDrinksAndTheirTombstones() = runTest {
        val repo = repository()
        advanceUntilIdle()
        val a = repo.addWater(250, 1_000, 0)
        val b = repo.addWater(500, 2_000, 0)
        repo.deleteWater(a.id)
        val snapshot = repo.snapshot()
        assertEquals(listOf(b), snapshot.water)
        assertEquals(listOf(a.id), snapshot.tombstones.filter { it.kind == FoodTombstones.WATER }.map { it.id })
        assertEquals(FoodKind.WATER, FoodKind.ofTombstone(FoodTombstones.WATER))
    }

    // ---- the day's arithmetic ----------------------------------------------------------------------

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun drink(id: String, local: LocalDateTime, zone: ZoneId, ml: Int): WaterEntry {
        val at = local.atZone(zone).toInstant().toEpochMilli()
        return WaterEntry(id, at, WaterMath.offsetSeconds(at, zone), ml, at, at)
    }

    @Test
    fun aDrinkCountsForTheDayWhereItWasDrunk() {
        val day = LocalDate.of(2026, 11, 13)
        val late = drink("late", day.atTime(23, 59), madrid, 250)
        val early = drink("early", day.plusDays(1).atTime(0, 1), madrid, 500)
        val water = listOf(early, late)
        assertEquals(250, WaterMath.totalOn(water, day))
        assertEquals(500, WaterMath.totalOn(water, day.plusDays(1)))
        assertEquals(listOf(late), WaterMath.drinksOn(water, day))
        assertEquals(0, WaterMath.totalOn(water, day.minusDays(1)))
    }

    @Test
    fun aTimeZoneChangeKeepsEachDrinkOnItsLocalDay() {
        val day = LocalDate.of(2026, 11, 13)
        // 23:30 in Madrid is already the next day in Tokyo: the drink stays on the 13th, where it was drunk.
        val madridNight = drink("m", day.atTime(23, 30), madrid, 300)
        val tokyo = ZoneId.of("Asia/Tokyo")
        val tokyoMorning = drink("t", day.plusDays(1).atTime(7, 0), tokyo, 200)
        assertTrue("the Tokyo drink comes first in time", tokyoMorning.drunkAt < madridNight.drunkAt)
        val water = listOf(madridNight, tokyoMorning)
        assertEquals(300, WaterMath.totalOn(water, day))
        assertEquals(200, WaterMath.totalOn(water, day.plusDays(1)))
        // Across a daylight saving change (Madrid 25 Oct 2026, 03:00 -> 02:00): still that local day.
        val dst = drink("d", LocalDate.of(2026, 10, 25).atTime(23, 59), madrid, 100)
        assertEquals(ZoneOffset.ofHours(1).totalSeconds, dst.zoneOffsetSeconds)
        assertEquals(LocalDate.of(2026, 10, 25), dst.localDate)
    }

    @Test
    fun progressTowardsTheGoal() {
        val p = WaterProgress(750, 2_000)
        assertEquals(0.375f, p.fraction, 0.0001f)
        assertEquals(1_250, p.leftMl)
        assertFalse(p.reached)
        val done = WaterProgress(2_250, 2_000)
        assertEquals(1f, done.fraction, 0f)
        assertEquals(0, done.leftMl)
        assertTrue(done.reached)
        assertTrue(WaterProgress(2_000, 2_000).reached)
        assertFalse(WaterProgress(0, 2_000).reached)
        assertEquals(0f, WaterProgress(0, 2_000).fraction, 0f)
    }

    @Test
    fun goalIsKeptWithinItsBounds() {
        assertEquals(2_000, WaterMath.DEFAULT_GOAL_ML)
        assertEquals(500, WaterMath.clampGoal(10))
        assertEquals(8_000, WaterMath.clampGoal(50_000))
        assertEquals(2_500, WaterMath.clampGoal(2_500))
    }

    @Test
    fun typedAmountsAreReadInTheUsersLocale() {
        fun ml(text: String, range: IntRange = WaterMath.DRINK_RANGE) = WaterMath.validMl(Fmt.parseDecimal(text), range)
        assertEquals(330, ml("330"))
        assertEquals(330, ml(" 330 "))
        assertEquals("a decimal comma", 750, ml("750,4"))
        assertEquals(751, ml("750.6"))
        assertEquals("Arabic-Indic digits", 750, ml("٧٥٠"))
        assertEquals("Devanagari digits", 250, ml("२५०"))
        assertEquals(2_000, ml("2000", WaterMath.GOAL_RANGE))
        // "1.500" (Spanish thousands) reads as 1.5 ml: refused, never 1.5 litres by surprise.
        assertNull(ml("1.500"))
        assertNull(ml(""))
        assertNull(ml("abc"))
        assertNull(ml("-250"))
        assertNull("below 10 ml", ml("5"))
        assertNull("above 3 litres at once", ml("3001"))
        assertNull("a goal below half a litre", ml("400", WaterMath.GOAL_RANGE))
        assertNull(WaterMath.validMl(Double.NaN, WaterMath.DRINK_RANGE))
    }

    @Test
    fun aDrinkForAPastDayKeepsTheTimeOfDay() {
        val now = LocalDateTime.of(2026, 11, 13, 9, 30).atZone(madrid).toInstant().toEpochMilli()
        assertEquals(now, WaterMath.drunkAtFor(LocalDate.of(2026, 11, 13), now, madrid, followsToday = true))
        assertEquals(now, WaterMath.drunkAtFor(LocalDate.of(2026, 11, 13), now, madrid, followsToday = false))
        val past = WaterMath.drunkAtFor(LocalDate.of(2026, 11, 10), now, madrid, followsToday = false)
        assertEquals(LocalDateTime.of(2026, 11, 10, 9, 30), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(past), madrid))
    }

    @Test
    fun aTapJustAfterMidnightOnAScreenStillShowingYesterdayIsLoggedNow() {
        // 00:00:30 on the 14th; the screen followed "today" and has not rolled over from the 13th yet.
        val now = LocalDateTime.of(2026, 11, 14, 0, 0, 30).atZone(madrid).toInstant().toEpochMilli()
        val at = WaterMath.drunkAtFor(LocalDate.of(2026, 11, 13), now, madrid, followsToday = true)
        assertEquals("drunk now, not 24 hours ago", now, at)
        val drink = WaterEntry("w", at, WaterMath.offsetSeconds(at, madrid), 250, at, at)
        assertEquals("it counts for the real today", LocalDate.of(2026, 11, 14), drink.localDate)
        // The 13th chosen on purpose (not following today) keeps the time of day on that day.
        val chosen = WaterMath.drunkAtFor(LocalDate.of(2026, 11, 13), now, madrid, followsToday = false)
        assertEquals(LocalDateTime.of(2026, 11, 13, 0, 0, 30), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(chosen), madrid))
    }

    @Test
    fun theListShowsTheTimeWhereTheDrinkWasDrunk() {
        // 22:00 in New York on the 12th is 04:00 on the 13th in Madrid: the list says 22:00, on the 12th.
        val ny = ZoneId.of("America/New_York")
        val d = drink("ny", LocalDate.of(2026, 11, 12).atTime(22, 0), ny, 250)
        assertEquals(java.time.LocalTime.of(22, 0), WaterMath.localTime(d))
        assertEquals(LocalDate.of(2026, 11, 12), d.localDate)
        assertEquals(java.time.LocalTime.of(4, 0), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(d.drunkAt), madrid).toLocalTime())
    }

    @Test
    fun hoyShowsTheWaterCardOnceThereIsWaterAnywhere() {
        assertFalse("a new user of neither", WaterMath.showOnHoy(usedOnThisPhone = false, hasAnyWater = false, foodCardShown = false))
        assertTrue("drinks restored from the cloud or logged on another phone", WaterMath.showOnHoy(usedOnThisPhone = false, hasAnyWater = true, foodCardShown = false))
        assertTrue("logged here once, all deleted since", WaterMath.showOnHoy(usedOnThisPhone = true, hasAnyWater = false, foodCardShown = false))
        assertTrue("a user of the food log", WaterMath.showOnHoy(usedOnThisPhone = false, hasAnyWater = false, foodCardShown = true))
    }

    // ---- writes that outlive their caller --------------------------------------------------------------

    /** The caller is cancelled right after food.db committed: memory, the change event and the snapshot still follow. */
    private fun TestScope.cancelledRightAfterCommit(write: suspend (FoodRepository) -> Unit, check: (FakeFoodStore, FoodRepository) -> Unit) {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val changes = mutableListOf<com.enjoyyourtime.globalfitness.training.data.ChangeOrigin>()
        val watcher = side().launch { repo.changes.collect { changes += it } }
        advanceUntilIdle()
        val caller = side().launch { write(repo) }
        store.afterWrite = { caller.cancel() }
        advanceUntilIdle()
        store.afterWrite = null
        assertTrue(caller.isCancelled)
        assertEquals("the change was announced", 1, changes.size)
        check(store, repo)
        watcher.cancel()
    }

    /** A scope of its own on the test scheduler (backgroundScope is not run by advanceUntilIdle). */
    private fun TestScope.side(): CoroutineScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also { scopes += it }

    @Test
    fun aDrinkAddedByACancelledCallerIsKeptEverywhere() = runTest {
        cancelledRightAfterCommit({ it.addWater(250, 1_000, 0) }) { store, repo ->
            assertEquals(store.water.values.toList(), repo.water.value)
            assertEquals(1, repo.water.value.size)
        }
    }

    @Test
    fun aDrinkDeletedByACancelledCallerIsGoneEverywhere() = runTest {
        val store = FakeFoodStore()
        store.water["w"] = WaterEntry("w", 1_000, 0, 250, 1, 1)
        val repo = repository(store)
        advanceUntilIdle()
        val changes = mutableListOf<com.enjoyyourtime.globalfitness.training.data.ChangeOrigin>()
        side().launch { repo.changes.collect { changes += it } }
        advanceUntilIdle()
        val caller = side().launch { repo.deleteWater("w") }
        store.afterWrite = { caller.cancel() }
        advanceUntilIdle()
        store.afterWrite = null
        assertTrue(caller.isCancelled)
        assertEquals("the change was announced (the backup and Health Connect follow it)", 1, changes.size)
        assertTrue(store.water.isEmpty())
        assertTrue("not shown next to its tombstone", repo.water.value.isEmpty())
        val snapshot = repo.snapshot()
        assertTrue(snapshot.water.isEmpty())
        assertEquals(listOf("w"), snapshot.tombstones.map { it.id })
    }

    @Test
    fun aMealAddedByACancelledCallerIsKeptEverywhere() = runTest {
        cancelledRightAfterCommit({ it.addEntry(testEntry()) }) { store, repo ->
            assertEquals(store.entries.values.toList(), repo.entries.value)
            assertEquals(1, repo.entries.value.size)
        }
    }

    @Test
    fun aMealDeletedByACancelledCallerIsGoneEverywhere() = runTest {
        val store = FakeFoodStore()
        store.entries["e"] = testEntry(id = "e", updatedAt = 1)
        val repo = repository(store)
        advanceUntilIdle()
        val changes = mutableListOf<com.enjoyyourtime.globalfitness.training.data.ChangeOrigin>()
        side().launch { repo.changes.collect { changes += it } }
        advanceUntilIdle()
        val caller = side().launch { repo.deleteEntry("e") }
        store.afterWrite = { caller.cancel() }
        advanceUntilIdle()
        store.afterWrite = null
        assertTrue(caller.isCancelled)
        assertEquals(1, changes.size)
        assertTrue(store.entries.isEmpty())
        assertTrue(repo.entries.value.isEmpty())
        val snapshot = repo.snapshot()
        assertTrue(snapshot.entries.isEmpty())
        assertEquals(listOf("e"), snapshot.tombstones.map { it.id })
    }

    @Test
    fun aCallerCancelledWhileWaitingForTheLockWritesNothing() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val changes = mutableListOf<com.enjoyyourtime.globalfitness.training.data.ChangeOrigin>()
        side().launch { repo.changes.collect { changes += it } }
        advanceUntilIdle()
        val first = side().launch { repo.addWater(250, 1_000, 0) }
        val waiting = side().launch { repo.addWater(500, 2_000, 0) }
        // While the first write holds the lock (inside food.db), the second caller gives up waiting.
        store.afterWrite = {
            store.afterWrite = null
            assertFalse(waiting.isCompleted)
            waiting.cancel()
        }
        advanceUntilIdle()
        assertTrue(first.isCompleted && !first.isCancelled)
        assertTrue(waiting.isCancelled)
        assertEquals(listOf(250), store.water.values.map { it.ml })
        assertEquals(store.water.values.toList(), repo.water.value)
        assertEquals("only the first write was announced", 1, changes.size)
        // The lock was given back: the next write goes through.
        repo.addWater(330, 3_000, 0)
        assertEquals(listOf(250, 330), repo.water.value.map { it.ml })
    }

    @Test
    fun aCallerCancelledBeforeTheWriteWritesNothing() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val caller = side().launch { repo.addWater(250, 1_000, 0) }
        caller.cancel()
        advanceUntilIdle()
        assertTrue(store.water.isEmpty())
        assertTrue(repo.water.value.isEmpty())
    }

    // ---- Health Connect -------------------------------------------------------------------------------

    private fun ledger(id: String, version: Long) = ExportLedgerEntry(id, version, "r-$id", 1, "device")

    @Test
    fun exportWritesNewDrinksAndDeletesTheGoneOnes() {
        val a = WaterEntry("a", 1_000, 3600, 250, 1, 1)
        val b = WaterEntry("b", 2_000, 3600, 500, 2, 2)
        val plan = WaterExportPlanner.plan(listOf(a, b), mapOf("a" to ledger("a", 1), "old" to ledger("old", 1)), writeEnabled = true)
        assertEquals(listOf("b"), plan.writes.map { it.entryId })
        assertEquals(listOf("old"), plan.deletes)
        assertEquals(2, plan.savedCount)
        // A restored drink has a new version: written again over the old record.
        val restored = WaterExportPlanner.plan(listOf(a.copy(updatedAt = 5)), mapOf("a" to ledger("a", 1)), writeEnabled = true)
        assertEquals(listOf("a"), restored.writes.map { it.entryId })
        assertEquals(5L, restored.writes.single().version)
        // Nothing to do when everything is written.
        assertTrue(WaterExportPlanner.plan(listOf(a), mapOf("a" to ledger("a", 1)), writeEnabled = true).isEmpty)
    }

    @Test
    fun exportSwitchedOffWritesNothingButStillDeletes() {
        val a = WaterEntry("a", 1_000, 0, 250, 1, 1)
        val plan = WaterExportPlanner.plan(listOf(a), mapOf("gone" to ledger("gone", 1)), writeEnabled = false)
        assertTrue(plan.writes.isEmpty())
        assertEquals(listOf("gone"), plan.deletes)
        assertEquals(0, plan.savedCount)
        // A fresh food.db (no ledger) never deletes anything.
        assertTrue(WaterExportPlanner.plan(emptyList(), emptyMap(), writeEnabled = true).isEmpty)
    }

    @Test
    fun aDrinkBecomesAHydrationRecord() {
        val a = WaterEntry("a", 1_700_000_000_000L, 7_200, 330, 1, 42)
        val record = WaterExportPlanner.buildRecord(WaterExportPlanner.planned(a))
        assertEquals(330.0, record.volume.inMilliliters, 0.0)
        assertEquals(1_700_000_000_000L, record.startTime.toEpochMilli())
        assertTrue(record.endTime.isAfter(record.startTime))
        assertEquals(ZoneOffset.ofHours(2), record.startZoneOffset)
        assertEquals("fortia-water-a", record.metadata.clientRecordId)
        assertEquals(42L, record.metadata.clientRecordVersion)
        assertNotEquals("its own ids, never a meal's", com.enjoyyourtime.globalfitness.health.FoodExportPlanner.clientRecordId("a"), record.metadata.clientRecordId)
    }

    // ---- backup documents -------------------------------------------------------------------------------

    @Test
    fun waterDocumentsRoundTrip() {
        val a = WaterEntry("a", 1_700_000_000_000L, -10_800, 250, 10, 20)
        val decoded = FoodCodec.waterFromMap("a", FoodCodec.waterToMap(a), 99) as Decoded.Live
        assertEquals(a, decoded.record)
        assertEquals(FoodCodec.BASE_SCHEMA_VERSION, FoodCodec.waterToMap(a)["schemaVersion"])
        // Same content, same version string: nothing is uploaded again.
        assertEquals(FoodMerge.versionOf(a), FoodMerge.versionOf(decoded.record))
        assertNotEquals(FoodMerge.versionOf(a), FoodMerge.versionOf(a.copy(ml = 500)))
        // Broken documents are ignored; tombstones read as deletions.
        assertNull(FoodCodec.waterFromMap("a", mapOf("drunkAt" to 1L, "ml" to 0L), null))
        assertNull(FoodCodec.waterFromMap("a", mapOf("ml" to 250L), null))
        assertNull(FoodCodec.waterFromMap("a", mapOf("drunkAt" to 1L, "ml" to 200_000L), null))
        assertTrue(FoodCodec.waterFromMap("a", FoodCodec.tombstoneToMap(5), null) is Decoded.Dead)
    }

    @Test
    fun accountDeletionCoversTheWaterCollection() {
        // FirestoreFoodRemote.deleteAll deletes every FoodKind's collection.
        assertTrue("waterEntries" in FoodKind.entries.map { it.collection })
    }
}
