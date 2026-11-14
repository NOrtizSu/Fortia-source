package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.cloud.FirestoreCodec.Decoded
import com.enjoyyourtime.globalfitness.cloud.FoodBase
import com.enjoyyourtime.globalfitness.cloud.FoodBaseCodec
import com.enjoyyourtime.globalfitness.cloud.FoodCloudSnapshot
import com.enjoyyourtime.globalfitness.cloud.FoodCodec
import com.enjoyyourtime.globalfitness.cloud.FoodKind
import com.enjoyyourtime.globalfitness.cloud.FoodLocal
import com.enjoyyourtime.globalfitness.cloud.FoodMerge
import com.enjoyyourtime.globalfitness.cloud.FoodWrite
import com.enjoyyourtime.globalfitness.cloud.RemoteDocs
import com.enjoyyourtime.globalfitness.cloud.TrainingMode
import com.enjoyyourtime.globalfitness.food.data.FoodBatch
import com.enjoyyourtime.globalfitness.food.data.FoodRepository
import com.enjoyyourtime.globalfitness.food.data.FoodRows
import com.enjoyyourtime.globalfitness.food.data.FoodSchema
import com.enjoyyourtime.globalfitness.food.data.FoodVersions
import com.enjoyyourtime.globalfitness.food.data.FoodWrites
import com.enjoyyourtime.globalfitness.food.data.SavedMealColumn
import com.enjoyyourtime.globalfitness.food.domain.MealCopy
import com.enjoyyourtime.globalfitness.food.model.EntrySource
import com.enjoyyourtime.globalfitness.food.model.FoodTombstones
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.IngredientAdjustment
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.model.PortionKey
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import com.enjoyyourtime.globalfitness.training.model.Tombstone as LocalTombstone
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
import org.junit.Assert.fail
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Repeating meals: food.db version 6, copies, saved meals in the repository and in the backup. */
@OptIn(ExperimentalCoroutinesApi::class)
class RepeatMealsTest {
    // ---- food.db on a real SQLite --------------------------------------------------------------

    private fun columns(db: Connection, table: String): List<String> =
        db.createStatement().executeQuery("PRAGMA table_info($table)").use { rs -> buildList { while (rs.next()) add(rs.getString("name")) } }

    private fun tables(db: Connection): Set<String> =
        db.createStatement().executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { rs -> buildSet { while (rs.next()) add(rs.getString(1)) } }

    private fun sql(db: Connection) = object : FoodSchema.Sql {
        override fun exec(sql: String) {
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

    private fun count(db: Connection, table: String): Int =
        db.createStatement().executeQuery("SELECT COUNT(*) FROM $table").use { rs ->
            rs.next()
            rs.getInt(1)
        }

    private fun readSaved(db: Connection): List<SavedMeal> =
        db.createStatement().executeQuery("SELECT ${FoodSchema.SAVED_MEAL_COLUMNS.joinToString()} FROM saved_meals ORDER BY created_at, id").use { rs ->
            buildList { while (rs.next()) FoodRows.savedMealOf { name -> rs.getObject(name) }?.let(::add) }
        }

    private fun v4Schema(db: Connection) = FoodSchema.CREATE.filterNot { "water" in it || "saved_meals" in it }.forEach { db.createStatement().execute(it) }

    private fun v5Schema(db: Connection) = FoodSchema.CREATE.filterNot { "saved_meals" in it }.forEach { db.createStatement().execute(it) }

    private val item = SavedMealItem(
        foodId = "paella",
        customFoodId = null,
        name = "Paella",
        amount = 367.5,
        unit = FoodUnit.G,
        portionKey = PortionKey.PLATE,
        portionCount = 1.0,
        nutrients = Nutrients(kcal = 520.0, protein = 18.0, salt = 1.2, vitC = 4.0),
        adjustments = listOf(IngredientAdjustment("olive_oil", 10.0, 20.0, 2.0)),
        valuesEdited = true,
    )

    private val milk = SavedMealItem(null, "c1", "Leche\tde \"avena\"\nfresca \\ 1L", 250.0, FoodUnit.ML, null, null, Nutrients(kcal = 110.0))

    private fun saved(id: String = "m1", name: String = "Desayuno", updatedAt: Long = 5) = SavedMeal(id, name, listOf(item, milk), createdAt = 1, updatedAt = updatedAt)

    @Test
    fun versionIsSix() {
        assertEquals(6, FoodSchema.VERSION)
        assertEquals(FoodSchema.SAVED_MEAL_COLUMNS, listOf("id", "name", "items", "created_at", "updated_at"))
    }

    @Test
    fun aFileOfVersion4UpgradesToSixKeepingItsMeals() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            v4Schema(db)
            insert(db, "food_entries", FoodRows.entryRow(testEntry(id = "e1", updatedAt = 3)))
            FoodSchema.upgrade(sql(db), 4)
            assertTrue("water_entries" in tables(db))
            assertEquals(FoodSchema.SAVED_MEAL_COLUMNS, columns(db, "saved_meals"))
            assertEquals(1, count(db, "food_entries"))
            insert(db, "saved_meals", FoodRows.savedMealRow(saved()))
            assertEquals(listOf(saved()), readSaved(db))
        }
    }

    @Test
    fun aFileOfVersion5UpgradesToSixKeepingItsDrinks() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            v5Schema(db)
            assertFalse("saved_meals" in tables(db))
            insert(db, "water_entries", FoodRows.waterRow(WaterEntry("w1", 1_700_000_000_000L, 3600, 250, 1, 2)))
            FoodSchema.upgrade(sql(db), 5)
            assertEquals(FoodSchema.SAVED_MEAL_COLUMNS, columns(db, "saved_meals"))
            assertEquals(1, count(db, "water_entries"))
        }
    }

    @Test
    fun aFileOfVersion6OpenedByAnOlderVersionAndUpgradedAgainKeepsItsSavedMeals() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            FoodSchema.CREATE.forEach { db.createStatement().execute(it) }
            insert(db, "saved_meals", FoodRows.savedMealRow(saved()))
            insert(db, "tombstones", mapOf("kind" to FoodTombstones.SAVED_MEAL, "id" to "gone", "deleted_at" to 9L))
            // The water version (5) opens it as it is (onDowngrade does nothing) and Android marks it 5; then
            // this version upgrades it again, as do 1.9.1 (4) and older ones.
            for (older in listOf(5, 4, 1)) {
                FoodSchema.upgrade(sql(db), older)
                assertEquals(listOf(saved()), readSaved(db))
                assertEquals(1, count(db, "tombstones"))
            }
            FoodSchema.upgrade(sql(db), FoodSchema.VERSION)
            assertEquals(listOf(saved()), readSaved(db))
        }
    }

    // ---- the items column -------------------------------------------------------------------------

    @Test
    fun itemsColumnRoundTripsEveryValueAndOddNames() {
        val items = listOf(item, milk)
        val text = SavedMealColumn.encode(items)
        assertEquals(items, SavedMealColumn.decode(text))
        assertTrue("one line per food after the version", text.lines().size == 3)
        // Unknown fields of a v1 line are ignored (a later version may add some).
        val decoded = SavedMealColumn.decode(text + "\nname=Pan\tamount=30\tunit=g\tfuture=1")!!
        assertEquals(3, decoded.size)
        assertEquals(30.0, decoded.last().amount, 0.0)
        // A value not readable whole is null (never a meal with fewer foods): another format, a broken line, no food.
        assertNull(SavedMealColumn.decode(text + "\nname=\tamount=5"))
        assertNull(SavedMealColumn.decode(text + "\nname=Pan\tamount=-1"))
        assertNull(SavedMealColumn.decode("v9\nname=Pan\tamount=30"))
        assertNull(SavedMealColumn.decode("v1"))
        assertNull(SavedMealColumn.decode(null))
    }

    // ---- copies --------------------------------------------------------------------------------

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun at(date: LocalDate, h: Int, m: Int) = date.atTime(h, m).atZone(madrid).toInstant().toEpochMilli()

    private fun eaten(id: String, date: LocalDate, h: Int, m: Int, meal: Meal) = testEntry(id = id, eatenAt = at(date, h, m), meal = meal, photo = "p_$id.jpg", updatedAt = 7)
        .copy(modelLabel = "paella", modelConfidence = 0.8, estimatedAmount = 140.0, source = EntrySource.PHOTO, valuesEdited = true, adjustments = item.adjustments)
        .let { it.copy(zoneOffsetSeconds = madrid.rules.getOffset(java.time.Instant.ofEpochMilli(it.eatenAt)).totalSeconds) }

    private val monday = LocalDate.of(2026, 11, 9)
    private val friday = LocalDate.of(2026, 11, 13)
    private val fridayEvening = at(friday, 19, 0)

    @Test
    fun aCopyIsANewEntryOfTheTargetDayAndMealWithTheSameValuesAndNoPhoto() {
        val toast = eaten("a", monday, 8, 10, Meal.BREAKFAST)
        val coffee = eaten("b", monday, 8, 5, Meal.BREAKFAST)
        val copies = MealCopy.copies(listOf(toast, coffee), friday, Meal.BREAKFAST, madrid, fridayEvening)
        assertEquals(2, copies.size)
        for ((copy, from) in copies.zip(listOf(coffee, toast))) {
            assertEquals("ids come from the repository", "", copy.id)
            assertEquals(friday, copy.localDate)
            assertEquals(Meal.BREAKFAST, copy.meal)
            assertEquals(from.amount, copy.amount, 0.0)
            assertEquals(from.nutrients, copy.nutrients)
            assertEquals(from.adjustments, copy.adjustments)
            assertEquals(from.foodId, copy.foodId)
            assertTrue(copy.valuesEdited)
            assertNull("a photo belongs to its entry", copy.photo)
            assertNull(copy.modelLabel)
            assertNull(copy.estimatedAmount)
            assertEquals(EntrySource.RECENT, copy.source)
        }
        // Same meal: the time it was eaten at, in order.
        assertEquals(at(friday, 8, 5), copies[0].eatenAt)
        assertEquals(at(friday, 8, 10), copies[1].eatenAt)
    }

    @Test
    fun aCopyIntoAnotherMealTakesATimeOfThatMealAndKeepsTheOrder() {
        val a = eaten("a", monday, 8, 10, Meal.BREAKFAST)
        val b = eaten("b", monday, 8, 10, Meal.BREAKFAST).copy(createdAt = 9)
        val copies = MealCopy.copies(listOf(b, a), monday.plusDays(1), Meal.DINNER, madrid, fridayEvening)
        assertEquals(listOf(Meal.DINNER, Meal.DINNER), copies.map { it.meal })
        assertEquals(LocalTime.of(21, 0), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(copies[0].eatenAt), madrid).toLocalTime())
        assertTrue("strictly after the previous one", copies[1].eatenAt > copies[0].eatenAt)
        assertEquals(listOf(a.name, b.name), copies.map { it.name })
        // Now is in the snack on Friday: a copy to Friday's snack is placed now, as a new entry is.
        val snack = MealCopy.copies(listOf(a), friday, Meal.SNACK, madrid, at(friday, 17, 0)).single()
        assertEquals(at(friday, 17, 0), snack.eatenAt)
    }

    @Test
    fun aDayCopyKeepsEachFoodInItsMealAcrossADaylightSavingChange() {
        val sunday = LocalDate.of(2026, 10, 25)
        val day = listOf(eaten("a", LocalDate.of(2026, 10, 24), 8, 0, Meal.BREAKFAST), eaten("b", LocalDate.of(2026, 10, 24), 21, 30, Meal.DINNER))
        val copies = MealCopy.copies(MealCopy.dayOn(day, LocalDate.of(2026, 10, 24)), sunday, null, madrid, fridayEvening)
        assertEquals(listOf(Meal.BREAKFAST, Meal.DINNER), copies.map { it.meal })
        assertTrue(copies.all { it.localDate == sunday })
        assertEquals(3600, copies[0].zoneOffsetSeconds)
        assertEquals("21:30 local after the change", LocalTime.of(21, 30), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(copies[1].eatenAt), madrid).toLocalTime())
    }

    @Test
    fun theFoodsOfASavedMealBecomeEntriesOfTheMealAskedFor() {
        val entries = MealCopy.entriesOf(saved(), friday, Meal.LUNCH, madrid, fridayEvening)
        assertEquals(2, entries.size)
        assertTrue(entries.all { it.meal == Meal.LUNCH && it.localDate == friday && it.photo == null && it.id.isEmpty() })
        assertEquals(LocalTime.of(14, 0), LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(entries[0].eatenAt), madrid).toLocalTime())
        assertTrue(entries[1].eatenAt > entries[0].eatenAt)
        assertEquals(item.nutrients, entries[0].nutrients)
        assertEquals(item.adjustments, entries[0].adjustments)
        assertTrue(entries[0].valuesEdited)
        assertEquals("c1", entries[1].customFoodId)
        assertEquals(FoodUnit.ML, entries[1].unit)
        // An item taken back from an entry is the same snapshot.
        assertEquals(item, MealCopy.itemOf(entries[0]))
    }

    @Test
    fun anAmountChangedScalesTheValuesAndNamesAreValidated() {
        val half = MealCopy.scaled(item, 183.7)!!
        assertEquals(183.7, half.amount, 0.0)
        assertEquals(520.0 * 183.7 / 367.5, half.nutrients.kcal!!, 1e-9)
        assertEquals(183.7 / 367.5, half.portionCount!!, 1e-9)
        assertEquals(20.0 * 183.7 / 367.5, half.adjustments.single().grams, 1e-9)
        assertNull(MealCopy.scaled(item, 0.0))
        assertNull(MealCopy.scaled(item, MealCopy.MAX_AMOUNT))
        assertNull(MealCopy.scaled(item, Double.NaN))
        assertEquals("Desayuno", MealCopy.validName("  Desayuno "))
        assertNull(MealCopy.validName("   "))
        assertNull(MealCopy.validName("x".repeat(SavedMeal.MAX_NAME + 1)))
        assertEquals(SavedMeal.MAX_NAME, MealCopy.validName("x".repeat(SavedMeal.MAX_NAME))!!.length)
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
        return FoodRepository(store, scope, io = dispatcher, clock = { now }, newId = { "n${ids++}" })
    }

    @Test
    fun aCopyIsOneWriteAndItsUndoIsOneWrite() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val first = repo.addEntry(eaten("", monday, 8, 0, Meal.BREAKFAST))
        val second = repo.addEntry(eaten("", monday, 8, 5, Meal.BREAKFAST))
        val writes = store.writes
        val added = repo.addEntries(MealCopy.copies(MealCopy.mealOn(repo.entries.value, monday, Meal.BREAKFAST), friday, Meal.BREAKFAST, madrid, fridayEvening))
        assertEquals(writes + 1, store.writes)
        assertEquals(2, added.size)
        assertTrue("new ids", added.none { it.id == first.id || it.id == second.id })
        assertEquals(added.map { it.id }.toSet().size, 2)
        assertTrue(added.all { it.createdAt == now && it.updatedAt == now })
        assertEquals(4, repo.entries.value.size)
        assertEquals(added, MealCopy.mealOn(repo.entries.value, friday, Meal.BREAKFAST))

        now += 1_000
        val undone = repo.deleteEntries(added.map { it.id })
        assertEquals(writes + 2, store.writes)
        assertEquals(added.toSet(), undone.toSet())
        assertEquals(listOf(first.id, second.id), repo.entries.value.map { it.id })
        assertTrue(added.all { store.tombstones.getValue(FoodTombstones.ENTRY to it.id).deletedAt > it.updatedAt })
        assertTrue("already gone", repo.deleteEntries(added.map { it.id }).isEmpty())
        assertTrue(repo.addEntries(emptyList()).isEmpty())
    }

    @Test
    fun aSavedMealRoundTripsThroughTheRepository() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val m = repo.addSavedMeal("  Desayuno de siempre ", listOf(item, milk))
        assertEquals("Desayuno de siempre", m.name)
        assertEquals(listOf(m), repo.savedMeals.value)
        assertEquals(m, store.savedMeals[m.id])

        now += 1_000
        val renamed = repo.updateSavedMeal(m.id) { it.copy(name = "Desayuno", items = it.items.drop(1)) }!!
        assertEquals(listOf(milk), renamed.items)
        assertTrue(renamed.updatedAt > m.updatedAt)
        assertEquals(m.createdAt, renamed.createdAt)
        assertEquals("unchanged: no new version", renamed, repo.updateSavedMeal(m.id) { it })

        // Its foods keep working after the food it came from is gone (a snapshot).
        repo.deleteCustomFood("c1")
        assertEquals(milk, repo.savedMeal(m.id)!!.items.single())

        now += 1_000
        assertEquals(renamed, repo.deleteSavedMeal(m.id))
        assertTrue(repo.savedMeals.value.isEmpty())
        assertTrue(store.tombstones.getValue(FoodTombstones.SAVED_MEAL to m.id).deletedAt > renamed.updatedAt)
        assertNull(repo.deleteSavedMeal(m.id))
        assertNull(repo.updateSavedMeal(m.id) { it.copy(name = "x") })

        // A new phone (the same food.db) loads it at start.
        val restored = repository(FakeFoodStore().also { it.savedMeals["k"] = saved("k") })
        advanceUntilIdle()
        assertEquals(listOf(saved("k")), restored.savedMeals.value)
    }

    @Test
    fun aSavedMealOutsideItsLimitsIsRefused() = runTest {
        val repo = repository()
        advanceUntilIdle()
        for (bad in listOf<suspend () -> Unit>(
            { repo.addSavedMeal(" ", listOf(item)) },
            { repo.addSavedMeal("x".repeat(SavedMeal.MAX_NAME + 1), listOf(item)) },
            { repo.addSavedMeal("Nada", emptyList()) },
            { repo.addSavedMeal("Demasiado", List(SavedMeal.MAX_ITEMS + 1) { item }) },
            { repo.addSavedMeal("Cero", listOf(item.copy(amount = 0.0))) },
        )) {
            try {
                bad()
                fail("accepted")
            } catch (e: IllegalArgumentException) {
                assertTrue(repo.savedMeals.value.isEmpty())
            }
        }
        val ok = repo.addSavedMeal("Ok", List(SavedMeal.MAX_ITEMS) { item })
        try {
            repo.updateSavedMeal(ok.id) { it.copy(items = emptyList()) }
            fail("accepted")
        } catch (e: IllegalArgumentException) {
            assertEquals(SavedMeal.MAX_ITEMS, repo.savedMeal(ok.id)!!.items.size)
        }
    }

    @Test
    fun aCloudBatchNeverOverwritesASavedMealChangedDuringTheSync() = runTest {
        val repo = repository()
        advanceUntilIdle()
        val mine = repo.addSavedMeal("Cena", listOf(item))
        val seen = FoodVersions(savedMeals = mapOf(mine.id to mine.updatedAt))
        now += 1_000
        repo.updateSavedMeal(mine.id) { it.copy(name = "Cena ligera") }
        val (applied, _) = repo.applyRemoteIfUnchanged(FoodBatch(upsertSavedMeals = listOf(mine.copy(name = "Otra"))), seen)
        assertTrue(applied.upsertSavedMeals.isEmpty())
        assertEquals("Cena ligera", repo.savedMeal(mine.id)!!.name)
        val other = saved("other")
        repo.applyRemoteIfUnchanged(FoodBatch(upsertSavedMeals = listOf(other)), FoodVersions())
        assertEquals(other, repo.savedMeal("other"))
        repo.applyRemoteIfUnchanged(FoodBatch(removeSavedMeals = listOf("other")), FoodVersions(savedMeals = mapOf("other" to other.updatedAt)))
        assertNull(repo.savedMeal("other"))
        val snapshot = repo.snapshot()
        assertEquals(listOf(mine.id), snapshot.savedMeals.map { it.id })
    }

    // ---- backup documents and merge ------------------------------------------------------------------

    @Test
    fun savedMealDocumentsRoundTrip() {
        val m = saved(updatedAt = 42)
        val map = FoodCodec.savedMealToMap(m)
        assertEquals(FoodCodec.BASE_SCHEMA_VERSION, map["schemaVersion"])
        val decoded = FoodCodec.savedMealFromMap("m1", map, 99) as Decoded.Live
        assertEquals(m, decoded.record)
        assertEquals(FoodMerge.versionOf(m), FoodMerge.versionOf(decoded.record))
        assertNotEquals(FoodMerge.versionOf(m), FoodMerge.versionOf(m.copy(items = listOf(item.copy(amount = 200.0), milk))))
        assertNotEquals(FoodMerge.versionOf(m), FoodMerge.versionOf(m.copy(name = "Otro")))
        // Broken documents are ignored, too long ones cut; tombstones read as deletions.
        assertNull(FoodCodec.savedMealFromMap("m1", map - "name", 1))
        assertNull(FoodCodec.savedMealFromMap("m1", map + ("items" to listOf(mapOf("name" to "Pan", "amount" to 0.0))), 1))
        val long = FoodCodec.savedMealFromMap("m1", map + ("name" to "x".repeat(500)) + ("items" to List(50) { FoodCodec.savedMealToMap(m)["items"].let { (it as List<*>).first() } }), 1) as Decoded.Live
        assertEquals(SavedMeal.MAX_NAME, long.record.name.length)
        assertEquals(SavedMeal.MAX_ITEMS, long.record.items.size)
        assertTrue(FoodCodec.savedMealFromMap("m1", FoodCodec.tombstoneToMap(5), null) is Decoded.Dead)
    }

    @Test
    fun accountDeletionAndTheBookkeepingCoverTheSavedMeals() {
        // FirestoreFoodRemote.deleteAll deletes every FoodKind's collection.
        assertTrue("savedMeals" in FoodKind.entries.map { it.collection })
        assertEquals(FoodKind.SAVED_MEAL, FoodKind.ofTombstone(FoodTombstones.SAVED_MEAL))
        // A base of the water version has no cursor for it: the first sync of this version reads it whole.
        val old = FoodBase(datasetKey = "ds", cursors = mapOf(FoodKind.ENTRY to 10L, FoodKind.WATER to 12L))
        assertNull(old.cursorsOrFull(trusted = true).savedMeals)
        val now = old.copy(cursors = old.cursors + (FoodKind.SAVED_MEAL to 13L))
        assertEquals(now, FoodBaseCodec.decode(FoodBaseCodec.encode(now)))
        assertEquals(13L, now.cursorsOrFull(trusted = true).savedMeals)
    }

    // ---- never later than now (review round 2) ---------------------------------------------------

    @Test
    fun aRepeatOnTodayIsNeverDatedLaterThanNow() {
        val yesterday = friday.minusDays(1)
        val dinner = listOf(eaten("a", yesterday, 21, 0, Meal.DINNER), eaten("b", yesterday, 21, 10, Meal.DINNER))
        val breakfast = eaten("c", yesterday, 7, 30, Meal.BREAKFAST)
        val eight = at(friday, 8, 0)
        // At 08:00 "Same as yesterday" on dinner: dated now, still in dinner, in their order.
        val copies = MealCopy.copies(dinner, friday, Meal.DINNER, madrid, eight)
        assertEquals(listOf(eight - 1, eight), copies.map { it.eatenAt })
        assertTrue(copies.all { it.meal == Meal.DINNER && it.localDate == friday })
        // A time already past keeps its time of day; only those still to come move to now.
        val day = MealCopy.copies(dinner + breakfast, friday, null, madrid, eight)
        assertEquals(at(friday, 7, 30), day.single { it.meal == Meal.BREAKFAST }.eatenAt)
        assertTrue(day.all { it.eatenAt <= eight })
        // A saved meal added to today's dinner at 08:00 too.
        val fromSaved = MealCopy.entriesOf(saved(), friday, Meal.DINNER, madrid, eight)
        assertEquals(listOf(eight - 1, eight), fromSaved.map { it.eatenAt })
        // A past day keeps the mapped times, whatever the hour now.
        val past = MealCopy.copies(dinner, friday.minusDays(3), Meal.DINNER, madrid, eight)
        assertEquals(at(friday.minusDays(3), 21, 0), past.first().eatenAt)
    }

    @Test
    fun aRepeatAt2359AndOnADaylightSavingDayStaysOnItsDayAndBeforeNow() {
        val late = at(friday, 23, 59) + 30_000
        val yesterday = eaten("a", friday.minusDays(1), 23, 59, Meal.OTHER).copy(eatenAt = at(friday.minusDays(1), 23, 59) + 45_000)
        val copy = MealCopy.copies(listOf(yesterday), friday, Meal.OTHER, madrid, late).single()
        assertEquals("23:59:45 is still to come at 23:59:30", late, copy.eatenAt)
        assertEquals(friday, copy.localDate)
        // 25 Oct 2026 in Madrid (03:00 -> 02:00): at 09:00 dinner is now, breakfast keeps 08:30 at +01:00.
        val sunday = LocalDate.of(2026, 10, 25)
        val nine = at(sunday, 9, 0)
        val saturday = sunday.minusDays(1)
        val day = MealCopy.copies(listOf(eaten("b", saturday, 8, 30, Meal.BREAKFAST), eaten("d", saturday, 21, 0, Meal.DINNER)), sunday, null, madrid, nine)
        assertEquals(at(sunday, 8, 30), day[0].eatenAt)
        assertEquals(3600, day[0].zoneOffsetSeconds)
        assertEquals(nine, day[1].eatenAt)
        assertTrue(day.all { it.localDate == sunday })
    }

    // ---- amounts, rounding and names (review round 2) ---------------------------------------------

    @Test
    fun aTinyAmountIsRefusedAndValuesFollowTheRoundedAmount() {
        assertNull("0.04 is stored as 0", MealCopy.validAmount(0.04))
        assertNull(MealCopy.scaled(item, 0.04))
        assertEquals(0.1, MealCopy.validAmount(0.06)!!, 0.0)
        val s = MealCopy.scaled(item, 183.75)!!
        assertEquals(183.8, s.amount, 0.0)
        assertEquals(520.0 * 183.8 / 367.5, s.nutrients.kcal!!, 1e-9)
        val food = com.enjoyyourtime.globalfitness.food.model.FoodItem(null, "Arroz", null, FoodUnit.G, Nutrients(kcal = 130.0), 123.456, emptyList(), null)
        val picked = MealCopy.itemOfFood(food, com.enjoyyourtime.globalfitness.food.domain.DraftAmount(123.456, null, null))!!
        assertEquals(123.5, picked.amount, 0.0)
        assertEquals("from the rounded amount", 130.0 * 1.235, picked.nutrients.kcal!!, 1e-9)
        assertNull(MealCopy.itemOfFood(food, com.enjoyyourtime.globalfitness.food.domain.DraftAmount(0.01, null, null)))
    }

    @Test
    fun namesAreCountedAndCutByCharactersNeverSplittingAnEmoji() {
        val egg = "\uD83C\uDF73"
        assertEquals(1, SavedMeal.nameLength(egg))
        assertEquals("60 emoji are 60 characters", SavedMeal.MAX_NAME, SavedMeal.nameLength(MealCopy.validName(egg.repeat(SavedMeal.MAX_NAME))!!))
        assertNull(MealCopy.validName(egg.repeat(SavedMeal.MAX_NAME + 1)))
        val cut = SavedMeal.cut("a" + egg.repeat(70), SavedMeal.MAX_NAME)
        assertEquals(SavedMeal.MAX_NAME, SavedMeal.nameLength(cut))
        assertFalse("no lone surrogate", Character.isHighSurrogate(cut.last()))
        val doc = FoodCodec.savedMealToMap(saved()) + ("name" to egg.repeat(80))
        assertEquals(egg.repeat(SavedMeal.MAX_NAME), (FoodCodec.savedMealFromMap("m1", doc, 1) as Decoded.Live).record.name)
    }

    // ---- rows this version cannot read (review round 2) -------------------------------------------

    @Test
    fun aRowWhoseFoodsCannotBeReadIsNotLoadedAndIsLeftAsItIs() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            FoodSchema.CREATE.forEach { db.createStatement().execute(it) }
            insert(db, "saved_meals", FoodRows.savedMealRow(saved("good")))
            val future = "v2\nsomething=new"
            insert(db, "saved_meals", mapOf("id" to "future", "name" to "Cena", "items" to future, "created_at" to 2L, "updated_at" to 3L))
            insert(db, "saved_meals", mapOf("id" to "broken", "name" to "Rota", "items" to "v1\nname=Pan", "created_at" to 4L, "updated_at" to 5L))
            assertEquals(listOf("good"), readSaved(db).map { it.id })
            val ids = db.createStatement().executeQuery("SELECT id FROM saved_meals ORDER BY created_at").use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
            assertEquals(listOf("good", "future", "broken"), ids)
            assertNull(SavedMealColumn.decode("v1"))
            assertNull(SavedMealColumn.decode(""))
        }
        try {
            FoodRows.savedMealRow(saved().copy(items = emptyList()))
            fail("a meal without foods was written")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }

    @Test
    fun aMealWithoutFoodsIsNeverUploadedAndAnUnreadableOneIsLeftOutOfTheMerge() {
        val empty = saved("empty").copy(items = emptyList())
        val plan = FoodMerge.plan(
            TrainingMode.MERGE,
            FoodLocal(emptyList(), emptyList(), emptyList(), savedMeals = listOf(empty), unreadableSavedMeals = setOf("future")),
            cloud(listOf(saved("future", name = "Cena"))),
            FoodBase(datasetKey = "ds", entries = mapOf(com.enjoyyourtime.globalfitness.cloud.FoodDocKey(FoodKind.SAVED_MEAL, "future") to "1.x")),
            1_000_000L,
        )
        assertTrue(plan.writes.isEmpty())
        assertTrue("the readable cloud copy does not replace the row", plan.apply.upsertSavedMeals.isEmpty())
        assertTrue(plan.apply.removeSavedMeals.isEmpty())
    }

    // ---- one transaction on a real SQLite (review round 2) -----------------------------------------

    /** [FoodWrites] on JDBC, as FoodDatabase runs it: one call, one transaction; [failAt] makes the n-th row write fail. */
    private fun transaction(db: Connection, failAt: Int? = null, block: (FoodWrites.Writer) -> Unit) {
        var n = 0
        val writer = object : FoodWrites.Writer {
            override fun replace(table: String, row: Map<String, Any?>) {
                if (++n == failAt) throw java.sql.SQLException("disk full")
                insert(db, table, row)
            }

            override fun delete(table: String, where: String, args: Array<String>) {
                db.prepareStatement("DELETE FROM $table WHERE $where").use { st ->
                    args.forEachIndexed { i, a -> st.setString(i + 1, a) }
                    st.executeUpdate()
                }
            }
        }
        db.autoCommit = false
        try {
            block(writer)
            db.commit()
        } catch (e: java.sql.SQLException) {
            db.rollback()
        } finally {
            db.autoCommit = true
        }
    }

    @Test
    fun aCopyAndItsUndoAreEachOneTransactionOnSqlite() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            FoodSchema.CREATE.forEach { db.createStatement().execute(it) }
            val copies = listOf("a", "b", "c").map { testEntry(id = it, updatedAt = 5) }
            // The third row fails: nothing of the copy stays.
            transaction(db, failAt = 3) { FoodWrites.batch(it, FoodBatch(upsertEntries = copies)) }
            assertEquals(0, count(db, "food_entries"))
            transaction(db) { FoodWrites.batch(it, FoodBatch(upsertEntries = copies)) }
            assertEquals(3, count(db, "food_entries"))
            // The "Undo": all three go with their tombstones, or (a failure half way) none.
            transaction(db, failAt = 2) { FoodWrites.deleteEntries(it, copies.map { e -> e.id }, 9L) }
            assertEquals(3, count(db, "food_entries"))
            assertEquals(0, count(db, "tombstones"))
            transaction(db) { FoodWrites.deleteEntries(it, copies.map { e -> e.id }, 9L) }
            assertEquals(0, count(db, "food_entries"))
            assertEquals(3, count(db, "tombstones"))
            // A saved meal and its tombstone the same way.
            transaction(db) { FoodWrites.savedMeal(it, saved()) }
            assertEquals(listOf(saved()), readSaved(db))
        }
    }

    // ---- double taps and cancelled callers (review round 2) ----------------------------------------

    @Test
    fun aSecondTapWhileTheFirstIsSavedAddsNothing() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val flights = com.enjoyyourtime.globalfitness.ui.food.SingleFlight(
            CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler) + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }).also { scopes += it },
        )
        val drafts = MealCopy.entriesOf(saved(), friday, Meal.LUNCH, madrid, fridayEvening)
        val added = mutableListOf<List<com.enjoyyourtime.globalfitness.food.model.FoodEntry>>()
        assertTrue(flights.launch("saved:m1") { added += repo.addEntries(drafts) })
        assertFalse("the second tap is ignored", flights.launch("saved:m1") { added += repo.addEntries(drafts) })
        assertTrue(flights.isRunning("saved:m1"))
        advanceUntilIdle()
        assertEquals(1, added.size)
        assertEquals(2, repo.entries.value.size)
        // Once saved, the same action works again (a real second repeat).
        assertTrue(flights.launch("saved:m1") { added += repo.addEntries(drafts) })
        advanceUntilIdle()
        assertEquals(4, repo.entries.value.size)
        // A failed write frees the action too.
        assertTrue(flights.launch("x") { throw IllegalStateException("disk full") })
        advanceUntilIdle()
        assertFalse(flights.isRunning("x"))
    }

    @Test
    fun aCopyByACancelledCallerIsKeptEverywhere() = runTest {
        val store = FakeFoodStore()
        val repo = repository(store)
        advanceUntilIdle()
        val side = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also { scopes += it }
        val changes = mutableListOf<com.enjoyyourtime.globalfitness.training.data.ChangeOrigin>()
        side.launch { repo.changes.collect { changes += it } }
        advanceUntilIdle()
        val drafts = MealCopy.entriesOf(saved(), friday, Meal.LUNCH, madrid, fridayEvening)
        val caller = side.launch { repo.addEntries(drafts) }
        store.afterWrite = { caller.cancel() }
        advanceUntilIdle()
        store.afterWrite = null
        assertTrue(caller.isCancelled)
        assertEquals("the change was announced", 1, changes.size)
        assertEquals(store.entries.values.sortedBy { it.eatenAt }, repo.entries.value)
        assertEquals(2, repo.entries.value.size)
        assertEquals(repo.entries.value, repo.snapshot().entries)
        // Its "Undo" by a cancelled caller is gone everywhere.
        val undo = side.launch { repo.deleteEntries(repo.entries.value.map { it.id }) }
        store.afterWrite = { undo.cancel() }
        advanceUntilIdle()
        store.afterWrite = null
        assertTrue(store.entries.isEmpty())
        assertTrue(repo.entries.value.isEmpty())
        assertEquals(2, repo.snapshot().tombstones.size)
        assertEquals(2, changes.size)
    }

    private fun cloud(live: List<SavedMeal> = emptyList(), dead: List<com.enjoyyourtime.globalfitness.cloud.Tombstone> = emptyList()) =
        FoodCloudSnapshot(RemoteDocs.empty(), RemoteDocs.empty(), RemoteDocs.empty(), RemoteDocs(live, dead, complete = true, maxUpdatedAt = 1L))

    @Test
    fun replacingOrAdoptingADatasetCoversTheSavedMeals() {
        val mine = saved("mine")
        val theirs = saved("theirs")
        // Restore the cloud's copy over this phone: the cloud's meal comes, this phone's own goes.
        val adopt = FoodMerge.plan(TrainingMode.ADOPT_REPLACE, FoodLocal(emptyList(), emptyList(), emptyList(), savedMeals = listOf(mine)), cloud(listOf(theirs)), null, 1_000_000L, pendingSince = 10L)
        assertEquals(listOf(theirs), adopt.apply.upsertSavedMeals)
        assertEquals(listOf("mine"), adopt.apply.removeSavedMeals)
        // Replace the cloud's copy with this phone's: this one's meal goes up, the cloud's is deleted there.
        val replace = FoodMerge.plan(TrainingMode.REPLACE_CLOUD, FoodLocal(emptyList(), emptyList(), emptyList(), savedMeals = listOf(mine)), cloud(listOf(theirs)), null, 1_000_000L, pendingSince = 10L)
        assertEquals(listOf("mine"), replace.writes.filterIsInstance<FoodWrite.PutSavedMeal>().map { it.meal.id })
        assertEquals(listOf("theirs"), replace.writes.filterIsInstance<FoodWrite.Delete>().filter { it.kind == FoodKind.SAVED_MEAL }.map { it.id })
        assertTrue(replace.apply.upsertSavedMeals.isEmpty())
        // A plain merge without a base: both stay, nothing is lost.
        val merge = FoodMerge.plan(TrainingMode.MERGE, FoodLocal(emptyList(), emptyList(), emptyList(), savedMeals = listOf(mine)), cloud(listOf(theirs)), null, 1_000_000L)
        assertEquals(listOf(theirs), merge.apply.upsertSavedMeals)
        assertEquals(listOf("mine"), merge.writes.filterIsInstance<FoodWrite.PutSavedMeal>().map { it.meal.id })
        // A local tombstone goes up as a deletion.
        val gone = FoodMerge.plan(
            TrainingMode.MERGE,
            FoodLocal(emptyList(), emptyList(), listOf(LocalTombstone(FoodTombstones.SAVED_MEAL, "theirs", 50L))),
            cloud(listOf(theirs)),
            null,
            1_000_000L,
        )
        assertEquals(listOf("theirs"), gone.writes.filterIsInstance<FoodWrite.Delete>().map { it.id })
    }
}
