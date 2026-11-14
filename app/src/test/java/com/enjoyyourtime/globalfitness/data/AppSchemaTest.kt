package com.enjoyyourtime.globalfitness.data

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

/** globalfitness.db upgrades on a real SQLite: every old version, twice, and a file of a newer version. */
class AppSchemaTest {
    private val v1Columns = listOf("id", "profile_id", "timestamp", "weight_kg", "impedance", "scale_key", "source")
    private val allColumns = v1Columns + (AppSchema.V2_COLUMNS + AppSchema.V3_COLUMNS).map { it.first }

    private fun columns(db: Connection, table: String): List<String> =
        db.createStatement().executeQuery("PRAGMA table_info($table)").use { rs ->
            buildList { while (rs.next()) add(rs.getString("name")) }
        }

    private fun tables(db: Connection): Set<String> =
        db.createStatement().executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { rs ->
            buildSet { while (rs.next()) add(rs.getString(1)) }
        }

    /** [AppSchema.upgrade]'s view of a JDBC connection (what AppDatabase gives it on the phone). */
    private fun sql(db: Connection) = object : AppSchema.Sql {
        override fun exec(sql: String) {
            db.createStatement().execute(sql)
        }

        override fun columns(table: String): Set<String> = columns(db, table).toSet()
    }

    private fun exec(db: Connection, sql: String) {
        db.createStatement().execute(sql)
    }

    /** A file as version [version] created it, with one scale row (impedance) and one manual row. */
    private fun fileOfVersion(db: Connection, version: Int) {
        AppSchema.CREATE_V1.forEach { exec(db, it) }
        exec(db, "INSERT INTO profiles (name, sex, birth_date, height_cm, color_index, created_at) VALUES ('Nico', 'M', 7000, 180, 0, 1)")
        exec(db, "INSERT INTO measurements (profile_id, timestamp, weight_kg, impedance, scale_key, source) VALUES (1, 1000, 80.5, 500, 'k1', 'scale')")
        exec(db, "INSERT INTO measurements (profile_id, timestamp, weight_kg, source) VALUES (1, 2000, 80.1, 'manual')")
        if (version >= 2) {
            for ((c, t) in AppSchema.V2_COLUMNS) exec(db, "ALTER TABLE measurements ADD COLUMN $c $t")
            exec(db, "UPDATE measurements SET device_driver = '${AppSchema.LEGACY_DRIVER}' WHERE source = 'scale'")
            // A later scale on a v2 file: a second run of the v2 step must never relabel it.
            exec(db, "INSERT INTO measurements (profile_id, timestamp, weight_kg, scale_key, source, device_driver) VALUES (1, 3000, 79.9, 'k2', 'scale', 'other_scale')")
        }
        if (version >= 3) {
            for ((c, t) in AppSchema.V3_COLUMNS) exec(db, "ALTER TABLE measurements ADD COLUMN $c $t")
            exec(db, "CREATE TABLE deleted_scale_keys (scale_key TEXT PRIMARY KEY, deleted_at INTEGER NOT NULL)")
        }
    }

    private fun drivers(db: Connection): List<String?> =
        db.createStatement().executeQuery("SELECT device_driver FROM measurements ORDER BY timestamp").use { rs ->
            buildList { while (rs.next()) add(rs.getString(1)) }
        }

    @Test
    fun everyOldVersionUpgradesToTheCurrentLayout() {
        for (version in 1..AppDatabase.DB_VERSION) {
            DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
                fileOfVersion(db, version)
                AppSchema.upgrade(sql(db), version)
                assertEquals("from v$version", allColumns, columns(db, "measurements"))
                assertTrue("from v$version", "deleted_scale_keys" in tables(db))
                // Every row is kept; the legacy rows are tagged once.
                val expected = if (version == 1) listOf(AppSchema.LEGACY_DRIVER, null) else listOf(AppSchema.LEGACY_DRIVER, null, "other_scale")
                assertEquals("from v$version", expected, drivers(db))
            }
        }
    }

    @Test
    fun upgradeStepsAreSafeToRunTwice() {
        for (version in 1..AppDatabase.DB_VERSION) {
            DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
                fileOfVersion(db, version)
                AppSchema.upgrade(sql(db), version)
                exec(db, "INSERT INTO measurements (profile_id, timestamp, weight_kg, scale_key, source, device_driver) VALUES (1, 4000, 79.5, 'k3', 'scale', 's400')")
                // A newer file opened by this version and upgraded again (or an interrupted step re-run).
                AppSchema.upgrade(sql(db), 1)
                AppSchema.upgrade(sql(db), 2)
                assertEquals("from v$version", allColumns, columns(db, "measurements"))
                assertEquals("from v$version", "s400", drivers(db).last())
            }
        }
    }

    @Test
    fun aNewerFileOpensAsItIs() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            fileOfVersion(db, AppDatabase.DB_VERSION)
            exec(db, "ALTER TABLE measurements ADD COLUMN future_column TEXT")
            AppSchema.upgrade(sql(db), AppDatabase.DB_VERSION)
            assertEquals(allColumns + "future_column", columns(db, "measurements"))
        }
        // The default onDowngrade throws ("Can't downgrade database"); AppDatabase overrides it, as food.db and training.db do.
        val method = AppDatabase::class.java.getDeclaredMethod(
            "onDowngrade",
            SQLiteDatabase::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
        assertEquals(AppDatabase::class.java, method.declaringClass)
    }

    @Test
    fun aNewFileHasTheCurrentLayout() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            AppSchema.CREATE_V1.forEach { exec(db, it) }
            AppSchema.upgrade(sql(db), 1)
            assertEquals(allColumns, columns(db, "measurements"))
        }
    }
}
