package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.food.catalog.FoodCatalogParser
import com.enjoyyourtime.globalfitness.food.catalog.FoodSearch
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.FoodRef
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The order of [FoodSearch] on the shipped catalog in every language: a food with the query's word (in its name
 * or its own search words) is never below a food without it, such as a variant listed for its base (test_fooddb's
 * SearchTest has the same cases).
 */
class FoodSearchOrderTest {
    private val foods by lazy { FoodCatalogParser.parse(File("src/main/assets/food/foods.tsv").readText(Charsets.UTF_8)) }

    /** The food names and search words (food_ and fda_ lines) in [lang]: a translation folder, or the master's English or Spanish. */
    private fun strings(lang: String): Map<String, String> {
        val master = listOf("97_foods.txt", "97_food_aliases.txt").flatMap { File("../tools/i18n/src/master/$it").readLines(Charsets.UTF_8) }
            .filter { it.startsWith("food_") || it.startsWith("fda_") }
            .associate { line ->
                val (key, text) = line.split(" = ", limit = 2)
                val (en, es) = text.split(" ||| ", limit = 2)
                key.trim() to (if (lang == "es") es else en).trim()
            }
        if (lang == "en" || lang == "es") return master
        // a line missing from the translation shows and searches the English one, as Android does
        return master + File("../tools/i18n/src/$lang").listFiles()!!.sorted().flatMap { it.readLines(Charsets.UTF_8) }
            .filter { it.startsWith("food_") || it.startsWith("fda_") }
            .associate { line -> line.split(" = ", limit = 2).let { (k, v) -> k.trim() to v.trim() } }
    }

    private fun catalog(s: Map<String, String>): FoodSearch.Index = FoodSearch.Index(
        foods.map { f ->
            val item = FoodItem(FoodRef.Catalog(f.id), s.getValue("food_${f.id}"), null, FoodUnit.G, Nutrients(kcal = 100.0), 100.0, emptyList(), null, variantOf = f.variantOf)
            FoodSearch.Entry(item, s["fda_${f.id}"])
        },
    )

    private fun ids(index: FoodSearch.Index, query: String) = FoodSearch.search(index, emptyMap(), query).map { it.foodId!! }

    /** Whether a word of [name] or of the search words [words] starts with [word] (normalised). */
    private fun has(name: String, words: String?, word: String): Boolean =
        (listOf(name) + words.orEmpty().split(',')).any { t -> FoodSearch.normalize(t).split(' ').any { it.startsWith(word) } }

    @Test
    fun turkishIzgaraListsTheGrilledDishesBeforeThePlainFish() {
        // Izgara balık (grilled fish) has 13 variants, the plain fish: most have no "ızgara" in Turkish
        val s = strings("tr")
        val tr = catalog(s)
        for (query in listOf("izgara", "ızgara", "IZGARA")) {
            val found = ids(tr, query)
            val with = found.filter { id -> "izgara" in FoodSearch.normalize(s.getValue("food_$id") + " " + s["fda_$id"].orEmpty()) }
            assertEquals("$query: the foods with the word first: $found", with, found.take(with.size))
            assertTrue("$query: Izgara köfte above the plain hake: $found", found.indexOf("kofte") in 0 until found.indexOf("hake"))
            assertTrue("$query: $found", found.indexOf("grilled_chicken") in 0 until found.indexOf("cod"))
        }
    }

    @Test
    fun hindiPaneer() {
        // Fresh cheese: "फ़्रेश चीज़ (पनीर जैसी)", search word "paneer"; Palak paneer: पालक पनीर, "palak paneer";
        // Tofu: "tofu, soya paneer, सोया पनीर"
        val hi = catalog(strings("hi"))
        val latin = ids(hi, "paneer")
        assertEquals("the paneer-like cheese first: $latin", "fresh_cheese", latin.first())
        assertTrue("its Latin name puts Palak paneer above Tofu: $latin", latin.indexOf("palak_paneer") in 0 until latin.indexOf("tofu"))
        val devanagari = ids(hi, "पनीर")
        assertTrue("names with पनीर above a search word with it: $devanagari", devanagari.indexOf("palak_paneer") in 0 until devanagari.indexOf("tofu"))
        assertTrue("$devanagari", devanagari.indexOf("fresh_cheese") in 0 until devanagari.indexOf("tofu"))
    }

    private fun item(id: String, name: String, variantOf: String? = null) =
        FoodItem(FoodRef.Catalog(id), name, null, FoodUnit.G, Nutrients(kcal = 100.0), 100.0, emptyList(), null, variantOf = variantOf)

    private fun index(vararg items: FoodItem) = FoodSearch.Index(items.map { FoodSearch.Entry(it) })

    @Test
    fun variantsFollowTheirBaseByTheRule() {
        // the same cases as test_fooddb's test_variants_and_their_base
        // (a) a variant with a word starting with the query (tier 2) follows its base, past a tier-3 food
        assertEquals(listOf("milk", "whole", "shake"), ids(index(item("milk", "Milk"), item("shake", "Milkshake"), item("whole", "Whole milk", "milk")), "milk"))
        // (b) a variant found only inside a word (tier 1) does not pass foods of tier 2 or 3 ...
        val fish = index(item("fish", "Fish"), item("sauce", "Fish sauce"), item("cake", "Thai fish cake"), item("monk", "Monkfish", "fish"))
        assertEquals(listOf("fish", "sauce", "cake", "monk"), ids(fish, "fish"))
        // ... but follows its base when only tier-1 foods are in between
        assertEquals(listOf("a", "c", "b"), ids(index(item("a", "Xfish"), item("b", "Yfish"), item("c", "Zzfish", "a")), "fish"))
        // (c) variants the query does not find come after every food it finds, grouped in their base's order
        val coffee = index(
            item("coffee", "Café"), item("cortado", "Cortado", "coffee"), item("tea", "Té"), item("latte", "Café con leche", "coffee"),
            item("cake", "Pastel de café"), item("ristretto", "Ristretto", "coffee"), item("flan", "Flan", "cake"),
        )
        assertEquals(listOf("coffee", "latte", "cake", "cortado", "ristretto", "flan"), ids(coffee, "café"))
        assertEquals("a variant found on its own stays where it ranks", listOf("cortado"), ids(coffee, "cortado"))
    }

    @Test
    fun aLatinSearchWordOfANameInAnotherScriptIsTheNameAtATie() {
        // (d) the same cases as test_fooddb's test_latin_names_of_names_in_another_script
        fun entry(id: String, name: String, words: String) = FoodSearch.Entry(item(id, name), words)
        fun latin(name: String, words: String) = entry("x", name, words).nameAliases.map { it.text }
        val index = FoodSearch.Index(listOf(entry("tofu", "टोफ़ू", "tofu, soya paneer, सोया पनीर"), entry("palak", "पालक पनीर", "palak paneer")))
        assertEquals(listOf("palak", "tofu"), ids(index, "paneer"))
        assertEquals("not \"soya paneer\" (two words) nor सोया पनीर (not Latin)", listOf("tofu"), index.entries[0].nameAliases.map { it.text })
        assertEquals(listOf("palak paneer", "saag paneer"), latin("पालक पनीर", "palak paneer, saag paneer"))
        assertEquals("a Latin name: none", emptyList<String>(), latin("Patata", "papa"))
        assertEquals("kana is not the name", listOf("tofu"), latin("豆腐", "とうふ, tofu"))
        assertEquals("no letters: never", emptyList<String>(), latin("ミルク", "123"))
        assertEquals("a name without letters: none", emptyList<String>(), latin("123", "abc"))
    }

    @Test
    fun noFoodWithoutTheWordComesBeforeOneWithItInAnyLanguage() {
        // each word that starts two food names or more, searched; the same sweep as test_fooddb's
        val langs = listOf("en", "es", "ar", "de", "fr", "hi", "id", "it", "ja", "ko", "pl", "pt-BR", "pt-PT", "ru", "tr", "vi", "zh-CN")
        val bad = ArrayList<String>()
        for (lang in langs) {
            val s = strings(lang)
            val index = catalog(s)
            val words = index.entries.groupingBy { FoodSearch.normalize(it.item.name).split(' ').first() }.eachCount()
                .filter { it.value >= 2 && it.key.isNotEmpty() }.keys
            for (w in words) {
                val found = ids(index, w).take(50)
                val flags = found.map { has(s.getValue("food_$it"), s["fda_$it"], w) }
                val last = flags.lastIndexOf(true)
                val above = (0 until maxOf(last, 0)).filter { !flags[it] }.map { found[it] }
                if (above.isNotEmpty()) bad += "$lang '$w': $above"
            }
        }
        assertEquals(emptyList<String>(), bad)
    }
}
