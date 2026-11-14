package com.enjoyyourtime.globalfitness.food.catalog

import com.enjoyyourtime.globalfitness.domain.SearchFolding
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.FoodRef

/** How often and how recently the user logged a food. */
data class FoodUsage(val count: Int, val lastUsed: Long)

/**
 * Finding foods by name in the user's language: case- and accent-insensitive ("platano" finds
 * "Plátano"), every word of the query must match. A catalog food is also found by its search words
 * (`fda_<id>`, never shown: "papa" finds Patata, "zucchini" finds Courgette). Ranking: the name (or a
 * search word) is the whole query, then it starts with the query, then a word of it does, then it
 * only contains it; foods the user logs come first among all but the last kind (most used, then most
 * recent), so everyday foods are one tap away. At the same tier and usage, a match on the displayed
 * name (or on a name in another script written in Latin letters, [Entry.nameAliases]) comes before a match on a search
 * word only. A variant the query does not find itself never comes before a food it finds ([withVariants]).
 * The texts are normalised once per catalog and language ([Index]). Pure Kotlin.
 */
object FoodSearch {
    /**
     * A food with its texts as the search compares them, normalised once: its name, its name and
     * brand (products), and its search words ([aliases]: comma-separated, as in `fda_<id>`; "-" or
     * empty: none). Two foods may share a search word ("pepper"); both are then found by it.
     */
    class Entry(val item: FoodItem, aliases: String? = null) {
        internal val name: Text = Text(normalize(item.name))
        internal val withBrand: Text? = item.brand?.let { Text(normalize(item.name + " " + it)) }
        internal val aliases: List<Text> = aliases.orEmpty().split(',').map(::normalize)
            .filter { it.isNotEmpty() && it != name.text }.distinct().map(::Text)

        /** The name and every search word: a query whose words are spread over them ("jugo naranja"). */
        internal val all: Text = if (this.aliases.isEmpty()) name else Text((listOf(name) + this.aliases).joinToString(" ") { it.text })

        /**
         * The search words that are the name written in Latin letters (the "palak paneer" of पालक पनीर): a
         * Latin search word of a name in another script, as many words. Nothing else (not the kana of a kanji
         * name: those are other words as often as readings). A match on one counts as a match on the name at a tie.
         */
        internal val nameAliases: List<Text> = script(name.text).let { s ->
            if (s == null || s == Character.UnicodeScript.LATIN) emptyList()
            else this.aliases.filter { script(it.text) == Character.UnicodeScript.LATIN && it.words.size == name.words.size }
        }
    }

    /** The script of the first letter of [text] (null: no letter). */
    private fun script(text: String): Character.UnicodeScript? {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.isLetter(cp)) return Character.UnicodeScript.of(cp)
            i += Character.charCount(cp)
        }
        return null
    }

    /** A normalised text and its words, split once (an entry's texts, or the query). */
    internal class Text(val text: String) {
        val words: List<String> = text.split(' ')
    }

    /**
     * The foods searched, in the order of the list shown before any ranking (the user's own foods,
     * then the catalog), with each catalog food's variants. Build it once per catalog, language and
     * set of custom foods, not per query.
     */
    class Index(val entries: List<Entry>) {
        val items: List<FoodItem> = entries.map { it.item }
        internal val variants: Map<String, List<FoodItem>> = variantsOf(items)
    }

    /** An index of [items]; [aliasesOf] gives a food's search words in the current language (null: none). */
    fun index(items: List<FoodItem>, aliasesOf: (FoodItem) -> String? = { null }): Index = Index(entries(items, aliasesOf))

    fun entries(items: List<FoodItem>, aliasesOf: (FoodItem) -> String? = { null }): List<Entry> = items.map { Entry(it, aliasesOf(it)) }

    /**
     * [SearchFolding.plain] (no optional accents, lower case, the folded letters: "kayisi" finds Kayısı,
     * पनीर keeps its vowels, ぴざ finds ピザ), then words of letters, digits and the marks it kept,
     * single spaces.
     */
    fun normalize(s: String): String {
        val plain = SearchFolding.plain(s)
        val out = StringBuilder(plain.length)
        var space = true
        for (c in plain) {
            if (c.isLetterOrDigit() || SearchFolding.isMark(c)) {
                out.append(c)
                space = false
            } else if (!space) {
                out.append(' ')
                space = true
            }
        }
        return out.toString().trimEnd()
    }

    /** 3: the name starts with the query; 2: every query word starts a word of the name; 1: every word is in it; 0: no match. */
    fun tier(name: String, query: String): Int = tier(Text(name), Text(query))

    /** [tier] of texts already split into words (the search splits each text and the query once). */
    internal fun tier(name: Text, query: Text): Int {
        val q = query.text
        if (q.isEmpty()) return 0
        if (name.text.startsWith(q)) return 3
        if (query.words.all { t -> name.words.any { it.startsWith(t) } }) return 2
        if (query.words.all { name.text.contains(it) }) return 1
        return 0
    }

    /** Each food's usage in [entries] (by catalog or custom food; quick manual entries have none). */
    fun usage(entries: Iterable<FoodEntry>): Map<FoodRef, FoodUsage> {
        val out = HashMap<FoodRef, FoodUsage>()
        for (e in entries) {
            val ref = FoodRef.of(e.foodId, e.customFoodId) ?: continue
            val u = out[ref]
            out[ref] = if (u == null) FoodUsage(1, e.eatenAt) else FoodUsage(u.count + 1, maxOf(u.lastUsed, e.eatenAt))
        }
        return out
    }

    /**
     * How well [entry]'s search words match [query] ([tier]'s scale): the best single word, or at most
     * 2 when the query's words are spread over the name and the search words ("jugo naranja" for
     * "Zumo de naranja" with "jugo").
     */
    internal fun aliasTier(entry: Entry, query: String): Int = aliasTier(entry, Text(query))

    private fun aliasTier(entry: Entry, query: Text): Int {
        if (entry.aliases.isEmpty()) return 0
        var best = minOf(2, tier(entry.all, query))
        for (a in entry.aliases) {
            if (best == 3) break
            best = maxOf(best, tier(a, query))
        }
        return best
    }

    /**
     * The tier above [tier]'s: the whole query is the name, or one search word ("huevos" for Huevo).
     * The food then comes before every food whose name only starts with the query ("Huevos rancheros").
     */
    internal const val EXACT = 4

    /** The best [limit] matches of [query] among [items] (builds their index: prefer the [Index] overload). */
    fun search(items: List<FoodItem>, usage: Map<FoodRef, FoodUsage>, query: String, limit: Int = 50): List<FoodItem> =
        search(index(items), usage, query, limit)

    /**
     * The best [limit] matches of [query] in [index]. An empty query lists the recent foods (most
     * recently logged first).
     */
    fun search(index: Index, usage: Map<FoodRef, FoodUsage>, query: String, limit: Int = 50): List<FoodItem> {
        val q = Text(normalize(query))
        if (q.text.isEmpty()) {
            return index.items.mapNotNull { item -> item.ref?.let(usage::get)?.let { item to it } }
                .sortedWith(compareByDescending<Pair<FoodItem, FoodUsage>> { it.second.lastUsed }.thenByDescending { it.second.count })
                .take(limit)
                .map { it.first }
        }
        data class Hit(val item: FoodItem, val tier: Int, val byName: Boolean, val used: FoodUsage?, val name: String)
        val hits = index.entries.mapNotNull { e ->
            var t = if (e.name.text == q.text) EXACT else tier(e.name, q)
            if (t == 0 && e.withBrand != null) t = if (tier(e.withBrand, q) > 0) 1 else 0
            val a = when {
                t == EXACT -> 0
                e.aliases.any { it.text == q.text } -> EXACT
                t == 3 -> 0
                else -> aliasTier(e, q)
            }
            if (t == 0 && a == 0) return@mapNotNull null
            val byName = t >= a || e.nameAliases.any { w -> (if (w.text == q.text) EXACT else tier(w, q)) >= a }
            Hit(e.item, maxOf(t, a), byName, e.item.ref?.let(usage::get), e.name.text)
        }
        val ranked = hits.sortedWith(
            compareByDescending<Hit> { if (it.used != null && it.tier >= 2) 1 else 0 }
                .thenByDescending { it.tier }
                .thenByDescending { it.byName }
                .thenByDescending { it.used?.count ?: 0 }
                .thenByDescending { it.used?.lastUsed ?: 0L }
                .thenBy { it.name.length }
                .thenBy { it.name },
        )
        return withVariants(ranked.map { it.item }, ranked.map { it.tier }, index.variants).take(limit)
    }

    /** The variants of each catalog food among [items], by the base food's id. */
    private fun variantsOf(items: List<FoodItem>): Map<String, List<FoodItem>> {
        val out = LinkedHashMap<String, MutableList<FoodItem>>()
        for (item in items) item.variantOf?.let { out.getOrPut(it) { ArrayList() } += item }
        return out
    }

    /**
     * [ranked] (of [tiers]) with the variants of each catalog food in it (a search that finds "Coffee" also
     * lists "Cortado"), each food once. A variant the query finds too follows its base when a word of it
     * starts with the query (tier 2 or better: "milk" lists Whole milk under Milk), or, found only inside a
     * word (tier 1), when that passes no food of a better tier; the other variants come after every food the
     * query finds, in their base's order, so a food with the query's word is never below one without it
     * ("ızgara": the grilled dishes before the plain fish of Izgara balık).
     */
    private fun withVariants(ranked: List<FoodItem>, tiers: List<Int>, variants: Map<String, List<FoodItem>>): List<FoodItem> {
        if (variants.isEmpty()) return ranked
        val place = HashMap<FoodRef, Int>()
        ranked.forEachIndexed { k, item -> item.ref?.let { place.putIfAbsent(it, k) } }
        // strong[k]: the first place after k of a food of tier 2 or better (ranked.size: none)
        val strong = IntArray(ranked.size)
        var next = ranked.size
        for (k in ranked.indices.reversed()) {
            strong[k] = next
            if (tiers[k] >= 2) next = k
        }
        val out = ArrayList<FoodItem>(ranked.size)
        val seen = HashSet<FoodRef>()
        for ((k, item) in ranked.withIndex()) {
            val ref = item.ref
            if (ref != null && !seen.add(ref)) continue
            out += item
            val id = item.foodId ?: continue
            for (v in variants[id].orEmpty()) {
                val p = v.ref?.let(place::get) ?: continue
                if (p > k && (tiers[p] >= 2 || strong[k] >= p) && seen.add(v.ref!!)) out += v
            }
        }
        for (item in ranked) {
            val id = item.foodId ?: continue
            for (v in variants[id].orEmpty()) if (v.ref?.let(seen::add) != false) out += v
        }
        return out
    }
}
