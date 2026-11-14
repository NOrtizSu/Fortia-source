package com.enjoyyourtime.globalfitness.food.catalog

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.util.Log
import com.enjoyyourtime.globalfitness.food.model.CatalogFood
import com.enjoyyourtime.globalfitness.food.model.FoodGroup
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.RecipeIngredient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/**
 * The offline food catalog (`assets/food/foods.tsv`) and the ingredients of its dishes
 * (`assets/food/recipes.tsv`, optional), read on first use off the main thread. Names are the string
 * resources `food_<id>` (and `food_group_<group>`) in the current language, the search words
 * `fda_<id>`, found by name so the catalog file and its strings can grow without code changes
 * (res/raw/food_keep.xml keeps them through resource shrinking). [resources] gives the strings in the
 * language the screens show (the app passes Fmt's, which follow a language changed in the background).
 */
class FoodCatalog(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val resources: () -> Resources = { context.resources },
) {
    private val mutex = Mutex()

    @Volatile
    private var foods: Map<String, CatalogFood>? = null

    @Volatile
    private var recipes: Map<String, List<RecipeIngredient>>? = null

    private val named = LanguageCache<Named>(::language) { it.language }

    private val nameIds = HashMap<String, Int>()

    /** Every catalog food by id (empty when the file cannot be read). */
    suspend fun foods(): Map<String, CatalogFood> {
        foods?.let { return it }
        return mutex.withLock {
            foods ?: withContext(io) {
                try {
                    context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { FoodCatalogParser.parse(it.readText()) }
                } catch (e: Exception) {
                    Log.w(TAG, "Food catalog not readable", e)
                    emptyList()
                }.associateBy { it.id }
            }.also { foods = it }
        }
    }

    /**
     * The ingredients of every dish that has them, by dish id (only foods of the catalog; empty when
     * the app ships no recipes).
     */
    suspend fun recipes(): Map<String, List<RecipeIngredient>> {
        recipes?.let { return it }
        val all = foods()
        return mutex.withLock {
            recipes ?: withContext(io) {
                try {
                    context.assets.open(RECIPES).bufferedReader(Charsets.UTF_8).use { RecipeParser.parse(it.readText(), all::containsKey) }
                } catch (e: FileNotFoundException) {
                    emptyMap()
                } catch (e: Exception) {
                    Log.w(TAG, "Food recipes not readable", e)
                    emptyMap()
                }
            }.also { recipes = it }
        }
    }

    /** The catalog as items named in the current language (cached per language). */
    suspend fun items(): List<FoodItem> = named().items

    /**
     * The catalog in the current language: its items and their search index (names and search words
     * normalised once), both from the same strings. Cached per language: the first call after a change
     * of language (the language of the resources the strings come from) reads them again. A build whose
     * language changed meanwhile is neither kept nor returned ([LanguageCache]).
     */
    suspend fun named(): Named {
        val all = foods()
        return named.get { language ->
            withContext(io) {
                val res = resources()
                val items = all.values.map { FoodItem.of(it, name(it.id, res)) }
                Named(language, items, FoodSearch.entries(items) { item -> item.foodId?.let { aliases(it, res) } })
            }
        }
    }

    /** The language the catalog's strings are read in now (the resources' locales). */
    fun language(): String = resources().configuration.locales.toLanguageTags()

    /** [items] named in [language] (resource locales), with their [search] entries. */
    class Named(val language: String, val items: List<FoodItem>, val search: List<FoodSearch.Entry>)

    /** The name of catalog food [id] in the current language (a readable form of the id if it has none). */
    fun name(id: String): String = name(id, resources())

    private fun name(id: String, res: Resources): String = string("food_$id", res) ?: id.replace('_', ' ').replaceFirstChar { it.titlecase() }

    /** The name of catalog food [id] in the current language, or null when the catalog has no such food (any more). */
    fun localName(id: String): String? = string("food_$id", resources())

    /**
     * The search words of catalog food [id] in the current language (comma-separated string resource
     * `fda_<id>`, never shown), or null when it has none.
     */
    fun aliases(id: String): String? = aliases(id, resources())

    private fun aliases(id: String, res: Resources): String? = string("fda_$id", res)

    fun groupName(group: FoodGroup): String = string("food_group_${group.code}", resources()) ?: group.code.replace('_', ' ')

    private fun string(name: String, res: Resources): String? {
        val id = resId(name)
        return if (id != 0) res.getString(id) else null
    }

    @SuppressLint("DiscouragedApi")
    private fun resId(name: String): Int = synchronized(nameIds) {
        nameIds.getOrPut(name) { context.resources.getIdentifier(name, "string", context.packageName) }
    }

    companion object {
        private const val TAG = "FoodCatalog"
        private const val ASSET = "food/foods.tsv"
        private const val RECIPES = "food/recipes.tsv"

        /**
         * The variants offered with catalog food [id]: its base first (the "typical" one), then the
         * base's variants in the catalog's order. Empty when the food has none.
         */
        fun variantsOf(id: String, foods: Map<String, CatalogFood>): List<CatalogFood> {
            val food = foods[id] ?: return emptyList()
            val base = food.variantOf?.let(foods::get) ?: food
            val variants = foods.values.filter { it.variantOf == base.id }
            return if (variants.isEmpty()) emptyList() else listOf(base) + variants
        }
    }
}
