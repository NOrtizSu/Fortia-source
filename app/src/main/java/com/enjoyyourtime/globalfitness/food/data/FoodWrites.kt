package com.enjoyyourtime.globalfitness.food.data

import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.FoodTombstones
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.WaterEntry

/**
 * The row writes of food.db, on any SQL connection: [FoodDatabase] runs them on the phone inside one
 * transaction per call of [FoodStore], the unit tests on a real SQLite (JDBC) the same way. Pure
 * Kotlin: a [Writer] replaces a row or deletes rows.
 */
object FoodWrites {
    interface Writer {
        /** Inserts [row] (column -> value, as [FoodRows] makes it), replacing the row of the same key. */
        fun replace(table: String, row: Map<String, Any?>)

        fun delete(table: String, where: String, args: Array<String>)
    }

    fun entry(w: Writer, e: FoodEntry) {
        w.replace("food_entries", FoodRows.entryRow(e))
        // An entry restored (undo) or recreated after a deletion is live again.
        w.delete("tombstones", "kind = ? AND id = ?", arrayOf(FoodTombstones.ENTRY, e.id))
    }

    fun customFood(w: Writer, f: CustomFood) {
        w.replace("custom_foods", FoodRows.customFoodRow(f))
        w.delete("tombstones", "kind = ? AND id = ?", arrayOf(FoodTombstones.CUSTOM_FOOD, f.id))
    }

    fun water(w: Writer, entry: WaterEntry) {
        w.replace("water_entries", FoodRows.waterRow(entry))
        w.delete("tombstones", "kind = ? AND id = ?", arrayOf(FoodTombstones.WATER, entry.id))
    }

    fun savedMeal(w: Writer, m: SavedMeal) {
        w.replace("saved_meals", FoodRows.savedMealRow(m))
        w.delete("tombstones", "kind = ? AND id = ?", arrayOf(FoodTombstones.SAVED_MEAL, m.id))
    }

    fun tombstone(w: Writer, kind: String, id: String, at: Long) {
        w.replace("tombstones", linkedMapOf("kind" to kind, "id" to id, "deleted_at" to at))
    }

    /** [FoodStore.applyBatch]: upserts, then removals (no local tombstones). */
    fun batch(w: Writer, batch: FoodBatch) {
        batch.upsertCustomFoods.forEach { customFood(w, it) }
        batch.upsertEntries.forEach { entry(w, it) }
        batch.removeEntries.forEach { w.delete("food_entries", "id = ?", arrayOf(it)) }
        batch.removeCustomFoods.forEach { w.delete("custom_foods", "id = ?", arrayOf(it)) }
        batch.upsertWater.forEach { water(w, it) }
        batch.removeWater.forEach { w.delete("water_entries", "id = ?", arrayOf(it)) }
        batch.upsertSavedMeals.forEach { savedMeal(w, it) }
        batch.removeSavedMeals.forEach { w.delete("saved_meals", "id = ?", arrayOf(it)) }
    }

    /** [FoodStore.deleteEntries]: each entry goes and leaves a tombstone. */
    fun deleteEntries(w: Writer, ids: Collection<String>, deletedAt: Long) {
        for (id in ids) {
            w.delete("food_entries", "id = ?", arrayOf(id))
            tombstone(w, FoodTombstones.ENTRY, id, deletedAt)
        }
    }
}
