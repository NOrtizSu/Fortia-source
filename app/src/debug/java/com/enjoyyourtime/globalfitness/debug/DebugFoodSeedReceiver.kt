package com.enjoyyourtime.globalfitness.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Log
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import com.enjoyyourtime.globalfitness.food.data.GoalSettings
import com.enjoyyourtime.globalfitness.food.domain.FoodMath
import com.enjoyyourtime.globalfitness.food.domain.GoalAim
import com.enjoyyourtime.globalfitness.food.domain.GoalMode
import com.enjoyyourtime.globalfitness.food.model.CustomFood
import com.enjoyyourtime.globalfitness.food.model.CustomFoodSource
import com.enjoyyourtime.globalfitness.food.model.EntrySource
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.PortionKey
import com.enjoyyourtime.globalfitness.food.pack.Embedded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Debug-only test helper: logs a sample day of food from the catalog (breakfast, lunch and an
 * afternoon snack, as searched: no meal photos) and sets the daily goal to automatic, "maintain",
 * so the Comida tab shows the ring with what is left for dinner (store screenshots, see
 * docs/store-assets, and checks on an emulator).
 *
 *     adb shell am broadcast -n com.enjoyyourtime.globalfitness/.debug.DebugFoodSeedReceiver
 *
 * The day's entries are deleted first, so a second run gives the same day (`--ez replace false`
 * keeps them); `--es date 2026-10-17` logs another day than today.
 *
 * `--es photos <folder>` (a folder of the app's files, e.g. `screenshots`): each food with a
 * `<folder>/<food id>.jpg` gets it as its meal photo (stored as the app stores one), as if logged
 * from a photo. `--es product honey --es product_photo <folder>/<file>.jpg` also keeps a product
 * named like that catalog food in the app's language, with its values, as if logged from that photo
 * before: no package photo (so no Open Food Facts credit), the photo's embedding is one of its
 * references, for "Is it …?" on the photo page; the products kept this way before (the user's own
 * with that food's values) are deleted first.
 */
class DebugFoodSeedReceiver : BroadcastReceiver() {

    private data class Item(val meal: Meal, val time: LocalTime, val foodId: String, val portion: PortionKey, val count: Double = 1.0)

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = (context.applicationContext as GlobalFitnessApp).container
        val food = container.food
        val repo = food.repository
        val replace = intent.getBooleanExtra("replace", true)
        val zone = ZoneId.systemDefault()
        val date = intent.getStringExtra("date")?.let(LocalDate::parse) ?: LocalDate.now(zone)
        val photos = intent.getStringExtra("photos")?.let { File(context.filesDir, it) }
        val product = intent.getStringExtra("product")
        val productPhoto = intent.getStringExtra("product_photo")?.let { File(context.filesDir, it) }
        container.appScope.launch {
            try {
                repo.awaitLoaded()
                val catalog = food.catalog.foods()
                val removed = if (replace) repo.entries.value.filter { it.localDate == date } else emptyList()
                for (e in removed) {
                    repo.deleteEntry(e.id)
                    e.photo?.let(food::deletePhotoIfUnused)
                }
                var kcal = 0.0
                var withPhoto = 0
                for (item in DAY) {
                    val f = catalog[item.foodId] ?: error("No catalog food ${item.foodId}")
                    val portion = f.portions.firstOrNull { it.key == item.portion } ?: error("${f.id} has no portion ${item.portion.code}")
                    val amount = FoodMath.amountOf(portion, item.count)
                    val nutrients = FoodMath.nutrientsFor(f.per100, amount)
                    val at = date.atTime(item.time).atZone(zone)
                    val photo = photos?.let { dir ->
                        withContext(Dispatchers.IO) {
                            File(dir, "${f.id}.jpg").takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }?.let { food.photos.store(it) }
                        }
                    }
                    if (photo != null) withPhoto++
                    repo.addEntry(
                        FoodEntry(
                            id = "",
                            eatenAt = at.toInstant().toEpochMilli(),
                            zoneOffsetSeconds = at.offset.totalSeconds,
                            meal = item.meal,
                            foodId = f.id,
                            customFoodId = null,
                            name = food.catalog.name(f.id),
                            amount = amount,
                            unit = f.unit,
                            portionKey = item.portion,
                            portionCount = item.count,
                            nutrients = nutrients,
                            source = if (photo != null) EntrySource.PHOTO else EntrySource.SEARCH,
                            photo = photo,
                            modelLabel = null,
                            modelConfidence = null,
                            createdAt = 0,
                            updatedAt = 0,
                        ),
                    )
                    kcal += nutrients.kcal ?: 0.0
                }
                food.settings.setGoal(GoalSettings(mode = GoalMode.AUTO, aim = GoalAim.MAINTAIN))
                food.settings.markUsed()
                Log.i(TAG, "Seeded ${DAY.size} food entries on $date (${Math.round(kcal)} kcal, $withPhoto with a photo), removed ${removed.size}")
                if (product != null) {
                    val f = catalog[product] ?: error("No catalog food $product")
                    // The products kept this way before: the user's own, with that food's values.
                    for (old in repo.customFoods.value.filter { it.source == CustomFoodSource.USER && it.barcode == null && it.per100 == f.per100 }) {
                        repo.deleteCustomFood(old.id)
                    }
                    val picture = withContext(Dispatchers.IO) {
                        productPhoto?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }
                    } ?: error("No product photo $productPhoto")
                    val vector = (food.recognizer.embed(picture) as? Embedded.Vector)?.values ?: error("The photo has no embedding")
                    val kept = repo.addCustomFood(
                        CustomFood(
                            id = "",
                            name = food.catalog.name(f.id),
                            brand = null,
                            barcode = null,
                            unit = f.unit,
                            per100 = f.per100,
                            portion = f.portion,
                            source = CustomFoodSource.USER,
                            createdAt = 0,
                            updatedAt = 0,
                        ),
                    )
                    // As if logged from that photo before: its embedding is one of the product's references.
                    food.packs.remember(kept.id, null, listOf(vector), null)
                    Log.i(TAG, "Seeded product \"${kept.name}\" with the embedding of its photo")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Food seeding failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "DebugFoodSeed"

        /**
         * One minute apart within a meal, so the foods keep this order. The coffee comes second: in
         * 02-food the "Add" button covers the end of the breakfast's second row, and its short
         * "80 kcal" hides under it whole in every language (Arabic's "… سعرة حرارية" too).
         */
        val DAY = listOf(
            Item(Meal.BREAKFAST, LocalTime.of(8, 20), "bread_with_tomato", PortionKey.UNIT),
            Item(Meal.BREAKFAST, LocalTime.of(8, 21), "coffee_with_milk", PortionKey.CUP),
            Item(Meal.LUNCH, LocalTime.of(14, 30), "paella", PortionKey.PLATE),
            Item(Meal.LUNCH, LocalTime.of(14, 31), "green_salad", PortionKey.SMALL_PLATE),
            Item(Meal.LUNCH, LocalTime.of(14, 32), "spanish_omelette", PortionKey.SLICE),
            Item(Meal.SNACK, LocalTime.of(17, 15), "yogurt", PortionKey.UNIT),
            Item(Meal.SNACK, LocalTime.of(17, 16), "banana", PortionKey.UNIT),
        )
    }
}
