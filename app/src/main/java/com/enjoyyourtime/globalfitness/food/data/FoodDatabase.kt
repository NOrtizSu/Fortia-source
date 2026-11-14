package com.enjoyyourtime.globalfitness.food.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.FoodTombstones
import com.enjoyyourtime.globalfitness.food.model.Nutrient
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import com.enjoyyourtime.globalfitness.training.model.Tombstone

/**
 * The tables of food.db (plain SQL, so the unit tests run it on a real SQLite). Every statement is
 * safe to run again (`IF NOT EXISTS`, a column added only when missing): the upgrade steps of later
 * versions may re-run them, and a file of a newer version opens as it is (see
 * [FoodDatabase.onDowngrade]; Android then marks it with the older version, so the newer app
 * upgrades it again).
 *
 * Version 2 (1.6.0): the fourteen nutrients beyond the label in both tables, and the entry's changed
 * ingredients ([AdjustmentsColumn]) and photo grams estimate. They come after the version 1 columns,
 * as `ALTER TABLE` adds them, so a new file and an upgraded one have the same layout.
 *
 * Version 3 (1.7.0): whether the entry's values were typed by hand (`values_edited`, 1 or 0; NULL
 * reads as 0), and when a product was last asked again (`checked_at` in custom_foods, local only),
 * after the version 2 columns. 1.6.0 opens such a file as it is; a row it rewrites then loses them
 * (its values stay), which only means the next entry of that food starts from the food's own values,
 * or that the product is asked again a little earlier.
 *
 * Version 4: the product's photo from Open Food Facts in custom_foods (`image_url`, the address it
 * gave, "" for none; `image`, the downloaded file; local only), after the version 3 columns. 1.7.0
 * opens such a file as it is; a row it rewrites loses them, so that photo is downloaded again at the
 * product's next lookup (the file left behind goes with the next clean-up of unused photos).
 *
 * Version 5: water. Each drink in `water_entries` (its tombstones in `tombstones`, kind
 * [FoodTombstones.WATER]) and what this phone wrote of them to Health Connect in `hc_water_export`
 * (apart from the meals' ledger: each exporter deletes the records of the rows its entries no longer
 * have). New tables only; 1.9.1 opens such a file as it is and never touches them, so the drinks are
 * still there when this version opens it again.
 *
 * Version 6: saved meals. Each in `saved_meals`, its foods in its `items` column ([SavedMealColumn]),
 * its tombstones in `tombstones` (kind [FoodTombstones.SAVED_MEAL]). A new table only, like version 5:
 * an older version opens the file as it is and never touches it.
 */
object FoodSchema {
    const val VERSION = 6

    val SAVED_MEAL_COLUMNS = listOf("id", "name", "items", "created_at", "updated_at")

    val WATER_COLUMNS = listOf("id", "drunk_at", "zone_offset", "ml", "created_at", "updated_at")

    /** The eight nutrient columns of version 1, in [Nutrient] order. */
    val NUTRIENT_COLUMNS = Nutrient.LABEL.map { it.code }

    /** The nutrient columns added in version 2, in [Nutrient] order. */
    val EXTRA_NUTRIENT_COLUMNS = Nutrient.EXTRA.map { it.code }

    private val ENTRY_V1 = listOf(
        "id", "eaten_at", "zone_offset", "meal", "food_id", "custom_food_id", "name", "amount", "unit",
        "portion_key", "portion_count",
    ) + NUTRIENT_COLUMNS + listOf("source", "photo", "model_label", "model_confidence", "created_at", "updated_at")

    /** Columns version 2 adds to food_entries, with their types. */
    private val ENTRY_V2: List<Pair<String, String>> =
        EXTRA_NUTRIENT_COLUMNS.map { it to "REAL" } + listOf("adjustments" to "TEXT", "estimated_amount" to "REAL")

    /** Columns version 3 adds to food_entries. */
    private val ENTRY_V3: List<Pair<String, String>> = listOf("values_edited" to "INTEGER")

    /** Every column added to food_entries after version 1, in order. */
    private val ENTRY_ADDED = ENTRY_V2 + ENTRY_V3

    private val CUSTOM_FOOD_V1 = listOf("id", "name", "brand", "barcode", "unit") + NUTRIENT_COLUMNS +
        listOf("portion", "source", "created_at", "updated_at")

    /** Columns version 2 adds to custom_foods. */
    private val CUSTOM_FOOD_V2: List<Pair<String, String>> = EXTRA_NUTRIENT_COLUMNS.map { it to "REAL" }

    /** Columns version 3 adds to custom_foods. */
    private val CUSTOM_FOOD_V3: List<Pair<String, String>> = listOf("checked_at" to "INTEGER")

    /** Columns version 4 adds to custom_foods. */
    private val CUSTOM_FOOD_V4: List<Pair<String, String>> = listOf("image_url" to "TEXT", "image" to "TEXT")

    /** Every column added to custom_foods after version 1, in order. */
    private val CUSTOM_FOOD_ADDED = CUSTOM_FOOD_V2 + CUSTOM_FOOD_V3 + CUSTOM_FOOD_V4

    val ENTRY_COLUMNS = ENTRY_V1 + ENTRY_ADDED.map { it.first }

    val CUSTOM_FOOD_COLUMNS = CUSTOM_FOOD_V1 + CUSTOM_FOOD_ADDED.map { it.first }

    private val nutrientDefs = NUTRIENT_COLUMNS.joinToString(",\n") { "    $it REAL" }

    private fun defs(columns: List<Pair<String, String>>) = columns.joinToString(",\n") { (name, type) -> "    $name $type" }

    val CREATE: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS food_entries (
            id TEXT PRIMARY KEY,
            eaten_at INTEGER NOT NULL,
            zone_offset INTEGER NOT NULL,
            meal TEXT NOT NULL,
            food_id TEXT,
            custom_food_id TEXT,
            name TEXT NOT NULL,
            amount REAL NOT NULL,
            unit TEXT NOT NULL,
            portion_key TEXT,
            portion_count REAL,
        $nutrientDefs,
            source TEXT NOT NULL,
            photo TEXT,
            model_label TEXT,
            model_confidence REAL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
        ${defs(ENTRY_ADDED)}
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_food_entries_eaten ON food_entries(eaten_at)",
        """
        CREATE TABLE IF NOT EXISTS custom_foods (
            id TEXT PRIMARY KEY,
            name TEXT NOT NULL,
            brand TEXT,
            barcode TEXT,
            unit TEXT NOT NULL,
        $nutrientDefs,
            portion REAL,
            source TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
        ${defs(CUSTOM_FOOD_ADDED)}
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_custom_foods_barcode ON custom_foods(barcode)",
        """
        CREATE TABLE IF NOT EXISTS tombstones (
            kind TEXT NOT NULL,
            id TEXT NOT NULL,
            deleted_at INTEGER NOT NULL,
            PRIMARY KEY (kind, id)
        )
        """.trimIndent(),
        // Health Connect: what this phone wrote (never backed up to the cloud).
        """
        CREATE TABLE IF NOT EXISTS hc_export (
            entry_id TEXT PRIMARY KEY,
            version INTEGER NOT NULL,
            record_id TEXT,
            exported_at INTEGER NOT NULL,
            device TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS water_entries (
            id TEXT PRIMARY KEY,
            drunk_at INTEGER NOT NULL,
            zone_offset INTEGER NOT NULL,
            ml INTEGER NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS idx_water_entries_drunk ON water_entries(drunk_at)",
        // Health Connect: the drinks this phone wrote (never backed up to the cloud).
        """
        CREATE TABLE IF NOT EXISTS hc_water_export (
            entry_id TEXT PRIMARY KEY,
            version INTEGER NOT NULL,
            record_id TEXT,
            exported_at INTEGER NOT NULL,
            device TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS saved_meals (
            id TEXT PRIMARY KEY,
            name TEXT NOT NULL,
            items TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
    )

    /** What [upgrade] needs of a database: run a statement, list a table's columns. */
    interface Sql {
        fun exec(sql: String)

        fun columns(table: String): Set<String>
    }

    /**
     * Brings a file of [oldVersion] to [VERSION]. Safe to run again on a file that already has some
     * or all of it (a newer file opened by an older app, then by this one again).
     */
    fun upgrade(sql: Sql, oldVersion: Int) {
        if (oldVersion >= VERSION) return
        CREATE.forEach(sql::exec)
        addMissing(sql, "food_entries", ENTRY_ADDED)
        addMissing(sql, "custom_foods", CUSTOM_FOOD_ADDED)
    }

    private fun addMissing(sql: Sql, table: String, columns: List<Pair<String, String>>) {
        val existing = sql.columns(table)
        for ((name, type) in columns) if (name !in existing) sql.exec("ALTER TABLE $table ADD COLUMN $name $type")
    }
}

/**
 * The food log in its own SQLite file (food.db), like training.db: entries, custom foods and
 * cached barcode products, drinks of water, saved meals, tombstones for the cloud backup and the Health Connect ledger. All
 * methods are blocking.
 */
class FoodDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, FoodSchema.VERSION), FoodStore {

    override fun onCreate(db: SQLiteDatabase) {
        FoodSchema.CREATE.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        FoodSchema.upgrade(
            object : FoodSchema.Sql {
                override fun exec(sql: String) = db.execSQL(sql)

                override fun columns(table: String): Set<String> =
                    db.rawQuery("PRAGMA table_info($table)", null).use { c ->
                        val name = c.getColumnIndexOrThrow("name")
                        buildSet { while (c.moveToNext()) add(c.getString(name)) }
                    }
            },
            oldVersion,
        )
    }

    /**
     * A file of a newer app version (the app was downgraded) opens as it is: the newer columns are left
     * alone (rows this version rewrites lose their values there); see [FoodSchema].
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---- reads ------------------------------------------------------------------------------

    override fun loadEntries(): List<FoodEntry> =
        readableDatabase.rawQuery("SELECT ${FoodSchema.ENTRY_COLUMNS.joinToString()} FROM food_entries ORDER BY eaten_at, id", null).use { c ->
            val row = c.row(FoodSchema.ENTRY_COLUMNS)
            buildList { while (c.moveToNext()) add(FoodRows.entryOf(row)) }
        }

    override fun loadCustomFoods(): List<CustomFood> =
        readableDatabase.rawQuery("SELECT ${FoodSchema.CUSTOM_FOOD_COLUMNS.joinToString()} FROM custom_foods ORDER BY created_at, id", null).use { c ->
            val row = c.row(FoodSchema.CUSTOM_FOOD_COLUMNS)
            buildList { while (c.moveToNext()) add(FoodRows.customFoodOf(row)) }
        }

    override fun loadTombstones(): List<Tombstone> =
        readableDatabase.rawQuery("SELECT kind, id, deleted_at FROM tombstones", null).use { c ->
            buildList { while (c.moveToNext()) add(Tombstone(c.getString(0), c.getString(1), c.getLong(2))) }
        }

    override fun loadWater(): List<WaterEntry> =
        readableDatabase.rawQuery("SELECT ${FoodSchema.WATER_COLUMNS.joinToString()} FROM water_entries ORDER BY drunk_at, id", null).use { c ->
            val row = c.row(FoodSchema.WATER_COLUMNS)
            buildList { while (c.moveToNext()) add(FoodRows.waterOf(row)) }
        }

    override fun loadSavedMeals(): SavedMealRows =
        readableDatabase.rawQuery("SELECT ${FoodSchema.SAVED_MEAL_COLUMNS.joinToString()} FROM saved_meals ORDER BY created_at, id", null).use { c ->
            val row = c.row(FoodSchema.SAVED_MEAL_COLUMNS)
            val meals = ArrayList<SavedMeal>()
            val unreadable = LinkedHashSet<String>()
            while (c.moveToNext()) {
                val meal = FoodRows.savedMealOf(row)
                if (meal != null) meals += meal else unreadable += FoodRows.savedMealId(row)
            }
            SavedMealRows(meals, unreadable)
        }

    override fun loadExportLedger(): Map<String, ExportLedgerEntry> = loadLedger("hc_export")

    override fun loadWaterLedger(): Map<String, ExportLedgerEntry> = loadLedger("hc_water_export")

    private fun loadLedger(table: String): Map<String, ExportLedgerEntry> =
        readableDatabase.rawQuery("SELECT entry_id, version, record_id, exported_at, device FROM $table", null).use { c ->
            buildMap {
                while (c.moveToNext()) put(c.getString(0), ExportLedgerEntry(c.getString(0), c.getLong(1), if (c.isNull(2)) null else c.getString(2), c.getLong(3), c.getString(4)))
            }
        }

    // ---- writes -----------------------------------------------------------------------------

    override fun upsertEntry(entry: FoodEntry) {
        writableDatabase.transaction { writeEntry(entry) }
    }

    override fun deleteEntry(id: String, deletedAt: Long) {
        writableDatabase.transaction {
            delete("food_entries", "id = ?", arrayOf(id))
            tombstone(FoodTombstones.ENTRY, id, deletedAt)
        }
    }

    override fun deleteEntries(ids: Collection<String>, deletedAt: Long) {
        if (ids.isEmpty()) return
        writableDatabase.transaction { FoodWrites.deleteEntries(writer(), ids, deletedAt) }
    }

    override fun upsertSavedMeal(meal: SavedMeal) {
        writableDatabase.transaction { writeSavedMeal(meal) }
    }

    override fun deleteSavedMeal(id: String, deletedAt: Long) {
        writableDatabase.transaction {
            delete("saved_meals", "id = ?", arrayOf(id))
            tombstone(FoodTombstones.SAVED_MEAL, id, deletedAt)
        }
    }

    override fun upsertCustomFood(food: CustomFood) {
        writableDatabase.transaction { writeCustomFood(food) }
    }

    override fun deleteCustomFood(id: String, deletedAt: Long) {
        writableDatabase.transaction {
            delete("custom_foods", "id = ?", arrayOf(id))
            tombstone(FoodTombstones.CUSTOM_FOOD, id, deletedAt)
        }
    }

    override fun upsertWater(entry: WaterEntry) {
        writableDatabase.transaction { writeWater(entry) }
    }

    override fun deleteWater(id: String, deletedAt: Long) {
        writableDatabase.transaction {
            delete("water_entries", "id = ?", arrayOf(id))
            tombstone(FoodTombstones.WATER, id, deletedAt)
        }
    }

    override fun dropTombstones(tombstones: Collection<Tombstone>) {
        if (tombstones.isEmpty()) return
        writableDatabase.transaction {
            for (t in tombstones) delete("tombstones", "kind = ? AND id = ? AND deleted_at <= ?", arrayOf(t.kind, t.id, t.deletedAt.toString()))
        }
    }

    override fun applyBatch(batch: FoodBatch) {
        if (batch.isEmpty) return
        writableDatabase.transaction { FoodWrites.batch(writer(), batch) }
    }

    override fun putExportLedger(entries: Collection<ExportLedgerEntry>) = putLedger("hc_export", entries)

    override fun removeExportLedger(entryIds: Collection<String>) = removeLedger("hc_export", entryIds)

    override fun putWaterLedger(entries: Collection<ExportLedgerEntry>) = putLedger("hc_water_export", entries)

    override fun removeWaterLedger(entryIds: Collection<String>) = removeLedger("hc_water_export", entryIds)

    private fun putLedger(table: String, entries: Collection<ExportLedgerEntry>) {
        if (entries.isEmpty()) return
        writableDatabase.transaction {
            for (e in entries) {
                insertWithOnConflict(
                    table,
                    null,
                    ContentValues().apply {
                        put("entry_id", e.entryId)
                        put("version", e.version)
                        if (e.recordId == null) putNull("record_id") else put("record_id", e.recordId)
                        put("exported_at", e.exportedAt)
                        put("device", e.device)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
        }
    }

    private fun removeLedger(table: String, entryIds: Collection<String>) {
        if (entryIds.isEmpty()) return
        writableDatabase.transaction { for (id in entryIds) delete(table, "entry_id = ?", arrayOf(id)) }
    }

    private fun SQLiteDatabase.writeWater(w: WaterEntry) = FoodWrites.water(writer(), w)

    private fun SQLiteDatabase.writeSavedMeal(m: SavedMeal) = FoodWrites.savedMeal(writer(), m)

    private fun SQLiteDatabase.writeEntry(e: FoodEntry) = FoodWrites.entry(writer(), e)

    private fun SQLiteDatabase.writeCustomFood(f: CustomFood) = FoodWrites.customFood(writer(), f)

    private fun SQLiteDatabase.tombstone(kind: String, id: String, at: Long) = FoodWrites.tombstone(writer(), kind, id, at)

    /** [FoodWrites] on this database (inside the caller's transaction). */
    private fun SQLiteDatabase.writer() = object : FoodWrites.Writer {
        override fun replace(table: String, row: Map<String, Any?>) {
            insertWithOnConflict(table, null, row.toContentValues(), SQLiteDatabase.CONFLICT_REPLACE)
        }

        override fun delete(table: String, where: String, args: Array<String>) {
            this@writer.delete(table, where, args)
        }
    }

    /** A row of [FoodRows] as the values of an insert. */
    private fun Map<String, Any?>.toContentValues() = ContentValues().apply {
        for ((key, v) in this@toContentValues) {
            when (v) {
                null -> putNull(key)
                is String -> put(key, v)
                is Long -> put(key, v)
                is Int -> put(key, v)
                is Double -> put(key, v)
                else -> error("Unexpected value for $key: $v")
            }
        }
    }

    /** Reads the current row of a SELECT of [names] by column name (null, Long, Double or String). */
    private fun Cursor.row(names: List<String>): (String) -> Any? {
        val index = names.withIndex().associate { (i, name) -> name to i }
        return { name ->
            val i = index.getValue(name)
            when (getType(i)) {
                Cursor.FIELD_TYPE_NULL -> null
                Cursor.FIELD_TYPE_INTEGER -> getLong(i)
                Cursor.FIELD_TYPE_FLOAT -> getDouble(i)
                else -> getString(i)
            }
        }
    }

    companion object {
        const val DB_NAME = "food.db"
    }
}
