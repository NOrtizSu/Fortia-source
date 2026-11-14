package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.food.catalog.FoodCatalogParser
import com.enjoyyourtime.globalfitness.food.catalog.FoodSearch
import com.enjoyyourtime.globalfitness.food.catalog.FoodUsage
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.FoodRef
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The search words of the catalog foods (fda_<id>) in [FoodSearch]: ranking, index, and the shipped words. */
class FoodAliasSearchTest {
    private fun item(id: String, name: String, variantOf: String? = null) =
        FoodItem(FoodRef.Catalog(id), name, null, FoodUnit.G, Nutrients(kcal = 100.0), 100.0, emptyList(), null, variantOf = variantOf)

    private fun custom(id: String, name: String, brand: String? = null) =
        FoodItem(FoodRef.Custom(id), name, brand, FoodUnit.G, Nutrients(kcal = 100.0), 100.0, emptyList(), null)

    private fun ids(found: List<FoodItem>) = found.map { it.foodId ?: it.customFoodId }

    private fun index(vararg foods: Pair<FoodItem, String?>) = FoodSearch.Index(foods.map { (item, aliases) -> FoodSearch.Entry(item, aliases) })

    @Test
    fun aSearchWordThatOnlyStartsWithTheQueryRanksAfterTheNames() {
        val index = index(item("papaya", "Papaya") to null, item("potato", "Patata") to "papas", item("papas_arrugadas", "Papas arrugadas") to null)
        assertEquals("names that start with the query, then the search word", listOf("papaya", "papas_arrugadas", "potato"), ids(FoodSearch.search(index, emptyMap(), "papa")))
        assertEquals(listOf("potato"), ids(FoodSearch.search(index, emptyMap(), "pata")))
    }

    @Test
    fun theWholeQueryAsANameOrASearchWordComesFirst() {
        val index = index(
            item("huevos_rancheros", "Huevos rancheros") to null,
            item("huevos_rotos", "Huevos rotos") to "huevos estrellados",
            item("egg", "Huevo") to "huevos",
            item("benedict", "Huevos Benedict") to null,
        )
        assertEquals("the exact search word before every name that starts with it", listOf("egg", "huevos_rotos", "benedict", "huevos_rancheros"), ids(FoodSearch.search(index, emptyMap(), "huevos")))
        assertEquals("accents and case", listOf("egg", "huevos_rotos", "benedict", "huevos_rancheros"), ids(FoodSearch.search(index, emptyMap(), "HUÉVOS")))
        assertEquals("an exact name is the top tier too", listOf("egg", "huevos_rotos", "benedict", "huevos_rancheros"), ids(FoodSearch.search(index, emptyMap(), "huevo")))
        // an exact name and an exact search word tie at the top tier: the name first, though it is longer
        val tie = index(item("short", "Pan") to null, item("bread", "Pan blanco") to "pan de barra", item("toast", "Tostada") to "pan")
        assertEquals(listOf("short", "toast", "bread"), ids(FoodSearch.search(tie, emptyMap(), "pan")))
        assertEquals("a search word that only starts with the query: after the names, as before", listOf("short", "bread", "toast"), ids(FoodSearch.search(tie, emptyMap(), "pa")))
        // used foods still come first: a used food whose name starts with the query before the unused exact one
        val used = mapOf<FoodRef, FoodUsage>(FoodRef.Catalog("huevos_rotos") to FoodUsage(3, 30))
        assertEquals(listOf("huevos_rotos", "egg", "benedict", "huevos_rancheros"), ids(FoodSearch.search(index, used, "huevos")))
    }

    @Test
    fun aSearchWordThatStartsWithTheQueryBeatsAWordInsideAName() {
        val index = index(item("salad", "Ensalada de patata") to null, item("potato", "Patata") to "papa", item("omelette", "Tortilla") to "papa frita")
        assertEquals(listOf("potato", "omelette"), ids(FoodSearch.search(index, emptyMap(), "papa")))
        assertEquals(listOf("potato", "salad"), ids(FoodSearch.search(index, emptyMap(), "pat")))
    }

    @Test
    fun queryWordsMaySpreadOverNameAndSearchWords() {
        val index = index(item("orange_juice", "Zumo de naranja") to "jugo", item("orange", "Naranja") to null)
        assertEquals(listOf("orange_juice"), ids(FoodSearch.search(index, emptyMap(), "jugo naranja")))
        val juice = FoodSearch.Entry(item("orange_juice", "Zumo de naranja"), "jugo")
        assertEquals(3, FoodSearch.aliasTier(juice, "jug"))
        // "zumo de naranja jugo" starts with this query (3), but the name only does not: spread words are capped at 2
        assertEquals("spread over name and search word: at most 2", 2, FoodSearch.aliasTier(juice, "zumo de naranja ju"))
        assertEquals(0, FoodSearch.tier("zumo de naranja", "zumo de naranja ju"))
    }

    @Test
    fun aNameMatchBeatsASearchWordMatchOfTheSameTier() {
        // Both at tier 2, both with search words (the name match's spread text also reaches 2): the name match
        // first, although the alias-only one has the shorter name, which would otherwise win the tie.
        val index = index(item("coffee", "Café con leche") to "latte", item("milkshake", "Batido") to "batido de leche")
        assertEquals(2, FoodSearch.tier("cafe con leche", "leche"))
        assertEquals(2, FoodSearch.aliasTier(index.entries[0], "leche"))
        assertEquals(2, FoodSearch.aliasTier(index.entries[1], "leche"))
        assertEquals(listOf("coffee", "milkshake"), ids(FoodSearch.search(index, emptyMap(), "leche")))
    }

    @Test
    fun usageStillComesFirstAndNamesBeatSearchWordsAtEqualUsage() {
        val index = index(item("papaya", "Papaya") to null, item("potato", "Patata") to "papas")
        val potatoUsed = mapOf<FoodRef, FoodUsage>(FoodRef.Catalog("potato") to FoodUsage(5, 100))
        assertEquals("the user's own food first, as for names", listOf("potato", "papaya"), ids(FoodSearch.search(index, potatoUsed, "papa")))
        val bothUsed = potatoUsed + (FoodRef.Catalog("papaya") to FoodUsage(1, 10))
        assertEquals("both used: the name first, even used less", listOf("papaya", "potato"), ids(FoodSearch.search(index, bothUsed, "papa")))
    }

    @Test
    fun searchWordsAreSplitNormalisedAndDashIsNone() {
        val e = FoodSearch.Entry(item("potato", "Patata"), " Papa ,papa, -, PATATA, ,papá ")
        val index = FoodSearch.Index(listOf(e, FoodSearch.Entry(item("x", "Arroz"), "-")))
        assertEquals(listOf("potato"), ids(FoodSearch.search(index, emptyMap(), "papa")))
        assertEquals(emptyList<String?>(), ids(FoodSearch.search(index, emptyMap(), "-")))
        assertEquals(0, FoodSearch.aliasTier(index.entries[1], "arroz"))
        assertEquals("letters and decimal digits only (the Python mirror agrees)", "leche 1 l m", FoodSearch.normalize("Leche 1½ l, m²"))
    }

    @Test
    fun variantsFollowAFoodFoundByASearchWord() {
        val index = index(item("coffee_with_milk", "Café con leche") to "latte, cafe latte", item("cortado", "Cortado", "coffee_with_milk") to "macchiato", item("tea", "Té") to null)
        assertEquals(listOf("coffee_with_milk", "cortado"), ids(FoodSearch.search(index, emptyMap(), "latte")))
        assertEquals("a variant found on its own stays where it ranks", listOf("cortado"), ids(FoodSearch.search(index, emptyMap(), "macchiato")))
    }

    @Test
    fun customFoodsBarcodeProductsAndRecentFoodsAreAsBefore() {
        val items = listOf(
            custom("c1", "Galletas", brand = "Marca Rica"),
            item("cookie", "Galletas o cookies"),
            item("crackers", "Galletas saladas"),
            item("rice", "Arroz"),
        )
        val index = FoodSearch.index(items) { if (it.foodId == "cookie") "galletitas, galletas dulces" else null }
        assertEquals("brand only: found", listOf("c1"), ids(FoodSearch.search(index, emptyMap(), "rica")))
        assertEquals("by name: the shorter name first", listOf("c1", "crackers", "cookie"), ids(FoodSearch.search(index, emptyMap(), "galletas")))
        assertEquals("only the catalog food has the search word", listOf("cookie"), ids(FoodSearch.search(index, emptyMap(), "galletitas")))
        val usage = mapOf<FoodRef, FoodUsage>(FoodRef.Custom("c1") to FoodUsage(1, 50), FoodRef.Catalog("rice") to FoodUsage(3, 20))
        assertEquals("empty query: recent foods, most recent first", listOf("c1", "rice"), ids(FoodSearch.search(index, usage, " ")))
    }

    @Test
    fun aCustomFoodNamedLikeACatalogFoodsSearchWordComesFirst() {
        // the user's "Papa" (matched by its name) before the catalog's Patata (matched by its search word only)
        val items = listOf(custom("mine", "Papa"), item("potato", "Patata"), item("raw", "Patata (en crudo)"))
        val index = FoodSearch.index(items) { if (it.foodId != null) "papa, papas" else null }
        assertEquals(listOf("mine", "potato", "raw"), ids(FoodSearch.search(index, emptyMap(), "papa")))
    }

    @Test
    fun usageTiersAndVariantsGiveTheOrder() {
        val items = listOf(item("a", "Pollo asado"), item("b", "Pechuga de pollo"), custom("c", "Pollo de casa"), item("d", "Arroz con pollo", "a"))
        val usage = mapOf<FoodRef, FoodUsage>(FoodRef.Catalog("b") to FoodUsage(2, 9))
        val index = FoodSearch.index(items)
        // b is used (tier 2: boosted); then the tier-3 names, shorter first; d (a word of it starts with the
        // query: tier 2) follows its base a, past c
        assertEquals(listOf("b", "a", "d", "c"), ids(FoodSearch.search(index, usage, "pollo")))
        assertEquals("d does not have it but nothing else is found: after a", listOf("a", "d"), ids(FoodSearch.search(index, usage, "asado")))
        assertEquals(listOf("b", "a", "d", "c"), ids(FoodSearch.search(index, usage, "pol")))
        assertEquals("a word starts with it, then inside a word only (c), then d, which does not have it", listOf("a", "c", "d"), ids(FoodSearch.search(index, usage, "asa")))
        assertEquals(listOf("b"), ids(FoodSearch.search(index, usage, "")))
    }

    // ---- the shipped catalog and its words ----------------------------------------------------------

    /** `key = English ||| Spanish` lines of a master file, by key. */
    private fun master(name: String): Map<String, Pair<String, String>> =
        File("../tools/i18n/src/master/$name").readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .associate { line ->
                val (key, text) = line.split(" = ", limit = 2)
                val (en, es) = text.split(" ||| ", limit = 2)
                key.trim() to (en.trim() to es.trim())
            }

    private val foods by lazy { FoodCatalogParser.parse(File("src/main/assets/food/foods.tsv").readText(Charsets.UTF_8)) }
    private val names by lazy { master("97_foods.txt") }
    private val aliases by lazy { master("97_food_aliases.txt") }

    private fun catalog(spanish: Boolean): FoodSearch.Index = FoodSearch.Index(
        foods.map { f ->
            val name = names.getValue("food_${f.id}").let { if (spanish) it.second else it.first }
            val words = aliases["fda_${f.id}"]?.let { if (spanish) it.second else it.first }
            FoodSearch.Entry(item(f.id, name, f.variantOf), words)
        },
    )

    @Test
    fun everySearchWordLineNamesACatalogFood() {
        val ids = foods.mapTo(HashSet()) { it.id }
        val stray = aliases.keys.filter { it.removePrefix("fda_") !in ids || !it.startsWith("fda_") }
        assertTrue("fda_ keys of no catalog food: $stray", stray.isEmpty())
        val keep = File("src/main/res/raw/food_keep.xml").readText()
        assertTrue("resource shrinking keeps the search words", "@string/fda_*" in keep)
    }

    @Test
    fun commonOtherWordsFindTheCatalogFood() {
        val es = catalog(spanish = true)
        val en = catalog(spanish = false)
        val searches = listOf(
            es to "papa" to "potato", es to "durazno" to "peach", es to "jugo" to "juice", es to "jugo de naranja" to "orange_juice",
            es to "ejotes" to "green_beans", es to "vainitas" to "green_beans", es to "frutilla" to "strawberry", es to "palta" to "avocado",
            es to "choclo" to "corn", es to "poroto" to "beans", es to "frijoles" to "beans", es to "camarones" to "prawns",
            es to "manzanas" to "apple", es to "yogurt griego" to "greek_yogurt",
            en to "zucchini" to "zucchini", en to "eggplant" to "eggplant", en to "shrimp" to "prawns", en to "latte" to "coffee_with_milk",
            en to "courgette" to "zucchini", en to "aubergine" to "eggplant", en to "prawns" to "prawns", en to "apples" to "apple",
            en to "fries" to "french_fries", en to "yoghurt" to "yogurt",
        )
        for ((pair, id) in searches) {
            val (index, query) = pair
            val found = FoodSearch.search(index, emptyMap(), query).take(10).map { it.foodId }
            assertTrue("'$query' brings $id into the first 10: $found", id in found)
        }
    }

    /**
     * An entry without search words is searched by its name only. (On a phone, a language whose file lacks
     * an fda_ line falls back to the English line, as every untranslated string does.)
     */
    @Test
    fun anEntryWithoutSearchWordsIsSearchedByItsNameOnly() {
        val bare = FoodSearch.Index(foods.map { f -> FoodSearch.Entry(item(f.id, names.getValue("food_${f.id}").second, f.variantOf), null) })
        assertEquals(emptyList<String?>(), FoodSearch.search(bare, emptyMap(), "durazno").map { it.foodId })
        assertEquals("peach", FoodSearch.search(bare, emptyMap(), "melocoton").first().foodId)
    }
}
