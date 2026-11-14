package com.enjoyyourtime.globalfitness.training.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection
import java.sql.DriverManager

/** training.db of every earlier version, upgraded on a real SQLite: the same tables as a new file, every row kept. */
class TrainingSchemaTest {
    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    /** Every column of [table] as SQLite describes it (name, type, not null, default, key). */
    private fun Connection.tableInfo(table: String): List<String> =
        createStatement().executeQuery("PRAGMA table_info($table)").use { rs ->
            buildList { while (rs.next()) add(listOf("name", "type", "notnull", "dflt_value", "pk").joinToString("|") { rs.getString(it).orEmpty() }) }
        }

    /** The indices of [table] with their columns, and its foreign keys. */
    private fun Connection.keys(table: String): List<String> {
        val indices = createStatement().executeQuery("PRAGMA index_list($table)").use { rs ->
            buildList { while (rs.next()) add(rs.getString("name") to rs.getString("unique")) }
        }.map { (name, unique) ->
            val columns = createStatement().executeQuery("PRAGMA index_info($name)").use { rs ->
                buildList { while (rs.next()) add(rs.getString("name")) }
            }
            "index $name unique=$unique $columns"
        }.sorted()
        val foreign = createStatement().executeQuery("PRAGMA foreign_key_list($table)").use { rs ->
            buildList {
                while (rs.next()) add(listOf("table", "from", "to", "on_update", "on_delete").joinToString("|", prefix = "fk ") { rs.getString(it).orEmpty() })
            }
        }.sorted()
        return indices + foreign
    }

    private fun Connection.tables(): List<String> =
        createStatement().executeQuery("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name").use { rs ->
            buildList { while (rs.next()) add(rs.getString(1)) }
        }

    private fun Connection.count(sql: String): Int = createStatement().executeQuery(sql).use { rs ->
        rs.next()
        rs.getInt(1)
    }

    private fun sql(db: Connection) = object : TrainingSchema.Sql {
        val statements = mutableListOf<String>()

        override fun exec(sql: String) {
            statements += sql
            db.exec(sql)
        }

        override fun columns(table: String): Set<String> = db.tableInfo(table).mapTo(HashSet()) { it.substringBefore('|') }
    }

    /** The schema a new file of this version has, table by table. */
    private val current: Map<String, List<String>> = DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
        TrainingSchema.CREATE.forEach { db.exec(it) }
        db.tables().associateWith { db.tableInfo(it) + db.keys(it) }
    }

    /** training.db as version 1 created it, verbatim. */
    private val v1Schema = listOf(
        "CREATE TABLE workouts (id TEXT PRIMARY KEY, started_at INTEGER NOT NULL, ended_at INTEGER, name TEXT, note TEXT, updated_at INTEGER NOT NULL)",
        "CREATE INDEX idx_workouts_started ON workouts(started_at)",
        "CREATE TABLE workout_entries (id TEXT PRIMARY KEY, workout_id TEXT NOT NULL REFERENCES workouts(id) ON DELETE CASCADE, position INTEGER NOT NULL, exercise_id TEXT NOT NULL, note TEXT)",
        "CREATE INDEX idx_entries_workout ON workout_entries(workout_id, position)",
        "CREATE TABLE workout_sets (id TEXT PRIMARY KEY, entry_id TEXT NOT NULL REFERENCES workout_entries(id) ON DELETE CASCADE, position INTEGER NOT NULL, " +
            "weight_kg REAL, reps INTEGER, duration_s INTEGER, distance_m REAL, level INTEGER, kcal INTEGER, warmup INTEGER NOT NULL DEFAULT 0, done INTEGER NOT NULL DEFAULT 0, done_at INTEGER)",
        "CREATE INDEX idx_sets_entry ON workout_sets(entry_id, position)",
        "CREATE TABLE custom_exercises (id TEXT PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, equipment TEXT NOT NULL, primary_muscles TEXT NOT NULL, " +
            "secondary_muscles TEXT NOT NULL, archived INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
        "CREATE TABLE exercise_notes (exercise_id TEXT PRIMARY KEY, notes TEXT, photo TEXT, favorite INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL)",
        "CREATE TABLE tombstones (kind TEXT NOT NULL, id TEXT NOT NULL, deleted_at INTEGER NOT NULL, PRIMARY KEY (kind, id))",
    )

    /** Version 2 added the routines to version 1, verbatim. */
    private val v2Routines = listOf(
        "CREATE TABLE IF NOT EXISTS routines (id TEXT PRIMARY KEY, name TEXT NOT NULL, note TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS routine_exercises (routine_id TEXT NOT NULL REFERENCES routines(id) ON DELETE CASCADE, position INTEGER NOT NULL, " +
            "exercise_id TEXT NOT NULL, sets INTEGER NOT NULL, reps INTEGER, duration_s INTEGER, PRIMARY KEY (routine_id, position))",
    )

    /** A workout with one exercise and one set, a machine, its note and a deletion. */
    private fun Connection.someTraining() {
        exec("INSERT INTO workouts (id, started_at, ended_at, name, note, updated_at) VALUES ('w1', 100, 200, 'Push', NULL, 210)")
        exec("INSERT INTO workout_entries (id, workout_id, position, exercise_id, note) VALUES ('e1', 'w1', 0, 'barbell_bench_press', NULL)")
        exec("INSERT INTO workout_sets (id, entry_id, position, weight_kg, reps, done, done_at) VALUES ('s1', 'e1', 0, 80.0, 8, 1, 150)")
        exec("INSERT INTO custom_exercises (id, name, kind, equipment, primary_muscles, secondary_muscles, created_at, updated_at) VALUES ('custom_1', 'Prensa', 'reps', 'machine', 'quads', '', 1, 2)")
        exec("INSERT INTO exercise_notes (exercise_id, notes, updated_at) VALUES ('custom_1', 'seat 4', 3)")
        exec("INSERT INTO tombstones (kind, id, deleted_at) VALUES ('workout', 'gone', 5)")
    }

    private fun assertCurrent(db: Connection) {
        assertEquals("the same tables, columns, indices and foreign keys as a new file", current, db.tables().associateWith { db.tableInfo(it) + db.keys(it) })
    }

    private fun assertTrainingKept(db: Connection) {
        db.createStatement().executeQuery(
            "SELECT w.name, w.pauses, s.weight_kg, s.reps, s.done FROM workouts w JOIN workout_entries e ON e.workout_id = w.id JOIN workout_sets s ON s.entry_id = e.id",
        ).use { rs ->
            assertTrue(rs.next())
            assertEquals("Push", rs.getString(1))
            assertNull("an old workout has no pauses", rs.getObject(2))
            assertEquals(80.0, rs.getDouble(3), 0.0)
            assertEquals(8, rs.getInt(4))
            assertEquals(1, rs.getInt(5))
        }
        assertEquals(1, db.count("SELECT COUNT(*) FROM custom_exercises"))
        assertEquals(1, db.count("SELECT COUNT(*) FROM exercise_notes"))
        assertEquals(1, db.count("SELECT COUNT(*) FROM tombstones"))
    }

    @Test
    fun aVersion1FileUpgradesKeepingItsWorkouts() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.exec("PRAGMA foreign_keys = ON")
            v1Schema.forEach { db.exec(it) }
            db.someTraining()
            val sql = sql(db)
            TrainingSchema.upgrade(sql, 1)
            assertCurrent(db)
            assertTrainingKept(db)
            // The new tables work, deletions included.
            db.exec("INSERT INTO routines (id, name, created_at, updated_at) VALUES ('r1', 'Legs', 1, 1)")
            db.exec("INSERT INTO routine_exercises (routine_id, position, exercise_id, sets, reps) VALUES ('r1', 0, 'custom_1', 3, 10)")
            db.exec("DELETE FROM routines WHERE id = 'r1'")
            assertEquals(0, db.count("SELECT COUNT(*) FROM routine_exercises"))
            // Opened again by an older version (it marks the file version 1) and upgraded once more: nothing fails or is added twice.
            sql.statements.clear()
            TrainingSchema.upgrade(sql, 1)
            assertTrue(sql.statements.none { it.startsWith("ALTER") })
            assertCurrent(db)
        }
    }

    @Test
    fun aVersion2FileUpgradesKeepingItsRoutines() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            (v1Schema + v2Routines).forEach { db.exec(it) }
            db.someTraining()
            db.exec("INSERT INTO routines (id, name, created_at, updated_at) VALUES ('r1', 'Legs', 1, 1)")
            db.exec("INSERT INTO routine_exercises (routine_id, position, exercise_id, sets, reps) VALUES ('r1', 0, 'custom_1', 3, 10)")
            val sql = sql(db)
            TrainingSchema.upgrade(sql, 2)
            assertEquals(listOf("ALTER TABLE workouts ADD COLUMN pauses TEXT"), sql.statements)
            assertCurrent(db)
            assertTrainingKept(db)
            assertEquals(1, db.count("SELECT COUNT(*) FROM routine_exercises"))
            // A paused workout of this version stores its pauses.
            db.exec("UPDATE workouts SET pauses = '${PauseColumn.encode(PauseColumn.decode("120:130"))}' WHERE id = 'w1'")
            db.createStatement().executeQuery("SELECT pauses FROM workouts").use { rs ->
                rs.next()
                assertEquals("120:130", rs.getString(1))
            }
        }
    }

    @Test
    fun theComparisonSeesIndicesAndForeignKeys() {
        val sets = current.getValue("workout_sets")
        assertTrue(sets.toString(), sets.any { it.startsWith("index idx_sets_entry ") && it.endsWith("[entry_id, position]") })
        assertTrue(sets.toString(), sets.contains("fk workout_entries|entry_id|id|NO ACTION|CASCADE"))
        assertTrue(current.getValue("routine_exercises").contains("fk routines|routine_id|id|NO ACTION|CASCADE"))
    }

    @Test
    fun aCurrentFileNeedsNothing() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            TrainingSchema.CREATE.forEach { db.exec(it) }
            val sql = sql(db)
            TrainingSchema.upgrade(sql, TrainingSchema.VERSION)
            assertEquals(emptyList<String>(), sql.statements)
            // A file whose version was set back by hand (it has every column) still upgrades.
            TrainingSchema.upgrade(sql, 1)
            assertTrue(sql.statements.none { it.startsWith("ALTER") })
            assertCurrent(db)
        }
    }
}
