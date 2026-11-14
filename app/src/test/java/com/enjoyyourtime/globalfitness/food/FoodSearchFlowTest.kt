package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.food.catalog.FoodSearch
import com.enjoyyourtime.globalfitness.food.catalog.LanguageCache
import com.enjoyyourtime.globalfitness.ui.food.SEARCH_DEBOUNCE_MS
import com.enjoyyourtime.globalfitness.ui.food.searchQueries
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** The search's query timing, its catalog rebuilt per language, and its pre-split texts. */
@OptIn(ExperimentalCoroutinesApi::class)
class FoodSearchFlowTest {
    @Test
    fun queriesWaitForAPauseButTheFirstAndABlankOneGoAtOnce() = runTest {
        val query = MutableStateFlow("")
        val seen = mutableListOf<String>()
        val job = launch { searchQueries(query).collect { seen += it } }
        runCurrent()
        assertEquals("the first one at once", listOf(""), seen)
        query.value = "p"
        runCurrent()
        query.value = "pa"
        advanceTimeBy(SEARCH_DEBOUNCE_MS - 1)
        runCurrent()
        assertEquals("still typing", listOf(""), seen)
        advanceTimeBy(2)
        runCurrent()
        assertEquals("after the pause, the last one only", listOf("", "pa"), seen)
        query.value = "pap"
        runCurrent()
        query.value = ""
        runCurrent()
        assertEquals("cleared: the recent foods at once", listOf("", "pa", ""), seen)
        advanceUntilIdle()
        assertEquals("the query replaced by the blank one is never searched", listOf("", "pa", ""), seen)
        job.cancel()
    }

    @Test
    fun aFirstQueryThatIsNotBlankIsNotDelayed() = runTest {
        val seen = mutableListOf<String>()
        val job = launch { searchQueries(MutableStateFlow("pollo")).collect { seen += it } }
        runCurrent()
        assertEquals(listOf("pollo"), seen)
        job.cancel()
    }

    @Test
    fun aBuildOvertakenByALanguageChangeIsDroppedAndRebuilt() = runTest {
        var language = "es"
        val builds = mutableListOf<String>()
        val cache = LanguageCache<String>({ language }) { it.substringBefore(':') }
        val got = cache.get { l ->
            builds += l
            if (builds.size == 1) language = "en" // the user changes the language while the Spanish build runs
            "$l:${builds.size}"
        }
        assertEquals("en:2", got)
        assertEquals(listOf("es", "en"), builds)
        assertEquals("kept while the language stays", "en:2", cache.get { error("rebuilt for nothing") })
    }

    @Test
    fun aSlowerOlderBuildDoesNotReplaceANewerOne() = runTest {
        var language = "es"
        var n = 0
        val spanishMayEnd = CompletableDeferred<Unit>()
        val cache = LanguageCache<String>({ language }) { it.substringBefore(':') }
        val slow = async { cache.get { l -> n++; if (l == "es") spanishMayEnd.await(); "$l:$n" } }
        runCurrent() // the Spanish build waits
        language = "en"
        val fast = cache.get { l -> n++; "$l:$n" }
        spanishMayEnd.complete(Unit)
        assertEquals("en:2", fast)
        assertEquals("the slow caller gets the catalog in the language now", "en:2", slow.await())
        assertEquals("en:2", cache.get { error("the newer build was replaced") })
    }

    @Test
    fun preSplitTiersEqualTheTextOnes() {
        val entry = FoodSearch.Entry(
            com.enjoyyourtime.globalfitness.food.model.FoodItem(
                com.enjoyyourtime.globalfitness.food.model.FoodRef.Catalog("x"), "Zumo de naranja natural", null,
                com.enjoyyourtime.globalfitness.food.model.FoodUnit.ML,
                com.enjoyyourtime.globalfitness.food.model.Nutrients(kcal = 45.0), 200.0, emptyList(), null,
            ),
            "jugo de naranja, jugo",
        )
        for ((q, t) in listOf("zumo" to 3, "naranja zu" to 2, "ranj" to 1, "jugo nat" to 0, "x" to 0)) {
            assertEquals(q, t, FoodSearch.tier("zumo de naranja natural", q))
        }
        assertEquals(3, FoodSearch.aliasTier(entry, "jugo de"))
        assertEquals("spread words", 2, FoodSearch.aliasTier(entry, "jugo nat"))
    }
}
