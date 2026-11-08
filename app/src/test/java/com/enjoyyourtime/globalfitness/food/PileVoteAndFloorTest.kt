package com.enjoyyourtime.globalfitness.food

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import com.enjoyyourtime.globalfitness.food.catalog.FoodCatalogParser
import com.enjoyyourtime.globalfitness.food.domain.AmountStart
import com.enjoyyourtime.globalfitness.food.domain.DraftAmount
import com.enjoyyourtime.globalfitness.food.domain.FoodDrafts
import com.enjoyyourtime.globalfitness.food.domain.Recall
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.FoodRef
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.recognition.DetectorSpec
import com.enjoyyourtime.globalfitness.food.recognition.GramsSpec
import com.enjoyyourtime.globalfitness.food.recognition.ModelGrams
import com.enjoyyourtime.globalfitness.food.recognition.ModelSpec
import com.enjoyyourtime.globalfitness.food.recognition.PileVote
import com.enjoyyourtime.globalfitness.food.recognition.Recognition
import com.enjoyyourtime.globalfitness.food.recognition.RecognitionMath
import com.enjoyyourtime.globalfitness.ui.food.PhotoSession
import com.enjoyyourtime.globalfitness.ui.food.PhotoStatus
import com.enjoyyourtime.globalfitness.ui.food.PlateItem
import com.enjoyyourtime.globalfitness.ui.food.SeenFood
import com.enjoyyourtime.globalfitness.wearable.banglejs.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlin.math.ln

/**
 * The pile vote (`pile_vote` in food_detector.json: a pile of one food shown as that food) and the
 * soups' grams floor (`grams.floor` in food_model.json).
 */
class PileVoteAndFloorTest {
    private val detectorFile = File("src/main/assets/food/food_detector.json")
    private val modelFile = File("src/main/assets/food/food_model.json")

    private fun detector(pileVote: String?) =
        DetectorSpec.parse("""{"input": {"width": 320}${pileVote?.let { """, "pile_vote": $it""" }.orEmpty()}}""")

    // ---- pile vote: the json -------------------------------------------------------------------

    @Test
    fun thePileVoteBlock() {
        assertNull("no block: today's plate flow", detector(null).pileVote)
        assertNull("disabled", detector("""{"enabled": false, "min_items": 2, "min_whole_confidence": 0.7}""").pileVote)
        assertNull("enabled must be true", detector("""{"enabled": "true"}""").pileVote)
        assertNull("no enabled", detector("""{"min_items": 2}""").pileVote)
        assertNull("not an object", detector("true").pileVote)
        assertEquals("defaults", PileVote(2, 0.7f), detector("""{"enabled": true}""").pileVote)
        assertEquals(PileVote(3, 0.8f), detector("""{"enabled": true, "min_items": 3, "min_whole_confidence": 0.8}""").pileVote)
        // Unusable values take the defaults (a plate has two items at least; a probability is 0..1).
        assertEquals(PileVote(2, 0.7f), detector("""{"enabled": true, "min_items": 1, "min_whole_confidence": 1.5}""").pileVote)
        assertEquals(PileVote(2, 0.7f), detector("""{"enabled": true, "min_items": "3", "min_whole_confidence": -0.1}""").pileVote)
        assertEquals(PileVote(2, 0.7f), detector("""{"enabled": true, "min_items": null, "min_whole_confidence": "high"}""").pileVote)
        assertEquals("0 would collapse any plate whose foods differ from the photo's", PileVote(2, 0.7f), detector("""{"enabled": true, "min_whole_confidence": 0}""").pileVote)
        assertEquals(PileVote(2, 1f), detector("""{"enabled": true, "min_whole_confidence": 1}""").pileVote)
        assertEquals("shipped", PileVote(2, 0.7f), DetectorSpec.parse(detectorFile.readText()).pileVote)
    }

    @Test
    fun withoutTheBlockTheDetectorSpecIsTodays() {
        val shipped = detectorFile.readText()
        val without = Regex(""""pile_vote"\s*:\s*\{[^}]*\}\s*,?""").replace(shipped, "")
        assertFalse(without.contains("pile_vote"))
        assertEquals(DetectorSpec.parse(shipped).copy(pileVote = null), DetectorSpec.parse(without))
    }

    // ---- pile vote: the rule -------------------------------------------------------------------

    private val labels = listOf("arancini", "falafel", "bread", "pomelo", ModelSpec.NOT_FOOD)

    /** A recognition whose classes have [probabilities] (in [labels] order). */
    private fun seen(vararg probabilities: Float): Recognition =
        RecognitionMath.recognize(probabilities, labels, minConfidence = 0.05f, notFood = ModelSpec.NOT_FOOD)

    private val falafel = seen(0.2f, 0.6f, 0.1f, 0.05f, 0.05f)
    private val bread = seen(0.1f, 0.1f, 0.7f, 0.05f, 0.05f)
    private val vote = PileVote(minItems = 2, minWholeConfidence = 0.7f)

    @Test
    fun aPileOfOneFoodIsShownAsTheWholePhotosFood() {
        val whole = seen(0.8f, 0.1f, 0.05f, 0.03f, 0.02f)
        assertEquals("arancini", whole.topLabel)
        assertTrue(vote.collapses(whole, listOf(falafel, bread, falafel)))
        assertTrue("exactly the threshold", vote.collapses(seen(0.7f, 0.2f, 0.05f, 0.03f, 0.02f), listOf(falafel, bread)))
    }

    @Test
    fun eachClauseOfTheRule() {
        val whole = seen(0.8f, 0.1f, 0.05f, 0.03f, 0.02f)
        // At least min_items items.
        assertFalse(PileVote(minItems = 3).collapses(whole, listOf(falafel, bread)))
        assertTrue(PileVote(minItems = 3).collapses(whole, listOf(falafel, bread, falafel)))
        assertFalse("one item is not a plate", vote.collapses(whole, listOf(falafel)))
        // The whole photo sure enough of its food.
        assertFalse(vote.collapses(seen(0.69f, 0.2f, 0.06f, 0.03f, 0.02f), listOf(falafel, bread)))
        // Its first class a food: "not food" winning never falls back to the best food, whatever the threshold.
        val notFood = seen(0.3f, 0.05f, 0.05f, 0.05f, 0.55f)
        assertTrue(notFood.notFood)
        assertFalse(PileVote(minWholeConfidence = 0f).collapses(notFood, listOf(falafel, bread)))
        // That food the first class of no item (the items already have it: they are kept).
        assertFalse(vote.collapses(whole, listOf(falafel, seen(0.5f, 0.3f, 0.1f, 0.05f, 0.05f))))
        // An item where "not food" wins (or whose recognition failed) has another first class.
        val itemNotFood = seen(0.4f, 0.0f, 0.0f, 0.0f, 0.6f)
        assertEquals(ModelSpec.NOT_FOOD, itemNotFood.topLabel)
        assertTrue(vote.collapses(whole, listOf(itemNotFood, null)))
        // No whole-photo recognition (the model failed): the items.
        assertFalse(vote.collapses(null, listOf(falafel, bread)))
    }

    @Test
    fun theWholePhotosFirstClassMustBeTheFoodThePageShowsFirst() {
        // Not in the catalog (no suggestion for it): the page would show another food first.
        val whole = RecognitionMath.recognize(floatArrayOf(0.8f, 0.1f, 0.05f, 0.03f, 0.02f), labels, 0.05f, known = { it != "arancini" })
        assertFalse(vote.collapses(whole, listOf(falafel, bread)))
    }

    @Test
    fun theShippedGramsFormulaIsThe191One() {
        // 1.9.1 (MODEL_CARD "Grams estimate"): the v5 file's formula refitted, the 1.9.0 clamp 0.1-4 kept (a higher
        // ceiling would let small dense foods - walnuts, butter, chocolate - grow to 6 portions).
        val spec = ModelSpec.parse(modelFile.readText())
        val g = spec.grams!!
        assertEquals(0.3615, g.b0, 0.0)
        assertEquals(0.9258, g.bModel, 0.0)
        assertEquals(0.0204, g.bPortion, 0.0)
        assertEquals(0.3253, g.bShare, 0.0)
        // (the clamps are read as floats)
        assertEquals(0.1, g.clampPortionMin, 1e-6)
        assertEquals(4.0, g.clampPortionMax, 1e-6)
        assertEquals(5.0, g.clampGramsMin, 1e-6)
        assertEquals(1500.0, g.clampGramsMax, 1e-6)
        assertEquals(5.0, g.roundTo, 0.0)
        // The json alone changed: the model's name says so, the embedding space (and so the scanned products) did not.
        val root = MiniJson.parse(modelFile.readText()) as Map<*, *>
        assertEquals("fortia-food-5.1", (root["model"] as Map<*, *>)["name"])
        assertEquals("fortia-food-5-int8-2026-11-07", spec.embedding!!.space)
    }

    @Test
    fun theMergedFoodGetsTheWholePhotosSingleFlowGrams() {
        // The shipped json (v5 file, 1.9.1 formula) with the model output of the emulator's arancini photo
        // (6 items, the whole photo: arancini, ln(g) 3.974, measured with v4.1; only the formula is under test).
        val spec = ModelSpec.parse(modelFile.readText()).grams!!
        val arancini = catalog("arancini")
        assertEquals(100.0, arancini.portion!!, 0.0)
        val whole = ModelGrams(spec, 3.974055290222168)
        // exp(0.3615 + 0.9258·3.974 + 0.0204·ln 100) = 62.47 → 60 g; share 1, not an item's share.
        assertEquals(60.0, whole.estimate(arancini, 1.0)!!, 0.0)
        assertEquals("one of its six items' share would give less", 35.0, whole.estimate(arancini, 1.0 / 6)!!, 0.0)
        assertEquals(DraftAmount(60.0, null, null), FoodDrafts.startAmount(arancini, null, whole.estimate(arancini, 1.0)))
        // A soup seen whole (the emulator's miso photo, ln(g) 3.627): 46.2 → 45 g without the floor, 125 g with it.
        val miso = catalog("miso_soup")
        assertEquals(45.0, ModelGrams(spec.copy(floorFraction = 0.0, floorLabels = emptySet()), 3.6273255348205566).estimate(miso, 1.0)!!, 0.0)
        assertEquals(125.0, ModelGrams(spec, 3.6273255348205566).estimate(miso, 1.0)!!, 0.0)
    }

    // ---- pile vote: the photo page --------------------------------------------------------------

    /**
     * A crop for the tests (never drawn): android.graphics.Bitmap has no constructor the JVM tests can
     * call, so one is allocated without any (only its identity matters).
     */
    private fun crop(): Bitmap {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
    }

    private fun picture(): ImageBitmap = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ImageBitmap::class.java)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.get(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "picture"
            else -> null
        }
    } as ImageBitmap

    private fun plate(vararg seen: Recognition?): List<PlateItem> = seen.mapIndexed { i, r ->
        PlateItem(id = i, share = 1.0 / seen.size, crop = crop(), preview = picture(), recognition = r, food = null, amountText = "", included = false)
    }

    private val session = PhotoSession("p.jpg", null, PhotoStatus.RECOGNIZING, meal = Meal.LUNCH, eatenAt = 0, id = 1)

    @Test
    fun withoutAPileVoteThePlateIsListedAsToday() {
        val items = plate(falafel, bread, falafel)
        assertFalse("no whole-photo run", PhotoSession.readsWhole(null, items.size))
        val s = session.withPlate(items, null, null)
        assertSame(items, s.items)
        assertEquals(PhotoStatus.DONE, s.status)
        assertNull(s.recognition)
        assertFalse(s.asOne)
        assertFalse(s.collapsed)
        assertTrue(s.showsItems)
        // "See it as one dish" then reads the whole photo (as before).
        assertTrue(s.seenAsOne(true).readsWholeNow)
        // Too few items for the vote: no run either.
        assertFalse(PhotoSession.readsWhole(PileVote(minItems = 3), 2))
        assertTrue(PhotoSession.readsWhole(PileVote(minItems = 3), 3))
    }

    @Test
    fun aPileIsShownAsOneFoodAndSplitGivesTheSameItemsBack() {
        val items = plate(falafel, bread, falafel)
        val whole = seen(0.8f, 0.1f, 0.05f, 0.03f, 0.02f)
        assertTrue(PhotoSession.readsWhole(vote, items.size))
        val pile = session.withPlate(items, whole, vote)
        assertTrue(pile.asOne)
        assertTrue(pile.collapsed)
        assertFalse(pile.showsItems)
        assertSame(whole, pile.recognition)
        assertFalse("the whole photo is already read", pile.readsWholeNow)
        // "Split into 3 foods": the same items, listed.
        val split = pile.seenAsOne(false)
        assertSame(items, split.items)
        assertTrue(split.showsItems)
        assertFalse(split.collapsed)
        // Then "See it as one dish": no new run (the whole photo's recognition stays), the usual "see one by one" button.
        val again = split.seenAsOne(true)
        assertFalse(again.readsWholeNow)
        assertSame(whole, again.recognition)
        assertTrue(again.asOne)
        assertFalse(again.collapsed)
    }

    @Test
    fun seeingItAsOneShowsTheReadingOnlyWhenTheWholePhotoIsStillToRead() {
        val listed = session.withPlate(plate(falafel, bread), null, null)
        // No whole-photo recognition yet: it is being read (one state change, not two).
        val reading = listed.seenAsOne(true, canRead = true)
        assertEquals(PhotoStatus.RECOGNIZING, reading.status)
        assertTrue(reading.readsWholeNow)
        assertEquals("without the photo it cannot be read", PhotoStatus.DONE, listed.seenAsOne(true, canRead = false).status)
        // Already read with the items (the pile vote), or back to the items: no reading.
        val read = session.withPlate(plate(falafel, bread), seen(0.8f, 0.1f, 0.05f, 0.03f, 0.02f), vote)
        assertEquals(PhotoStatus.DONE, read.seenAsOne(false, canRead = true).seenAsOne(true, canRead = true).status)
        assertEquals(PhotoStatus.DONE, listed.seenAsOne(false, canRead = true).status)
    }

    @Test
    fun aJobOfAnEarlierPhotoNeverWritesIntoTheNextOne() {
        val first = session.copy(id = 1)
        val next = session.copy(id = 2)
        // The photo's own job: its change applies.
        assertEquals(PhotoStatus.UNREADABLE, PhotoSession.updated(first, 1) { it.copy(status = PhotoStatus.UNREADABLE) }!!.status)
        // A cancelled job of photo 1 finishing a step after photo 2 came (or after the page closed): dropped.
        val items = plate(falafel, bread)
        val kept = PhotoSession.updated(next, 1) { it.withPlate(items, null, null) }
        assertSame(next, kept)
        assertNull(PhotoSession.updated(null, 1) { it.copy(status = PhotoStatus.DONE) })
    }

    @Test
    fun addAllSavesTheTickedItemsAndOnlyTicksOffThisPhotosItems() {
        val apple = FoodItem(FoodRef.Catalog("apple"), "Apple", null, FoodUnit.G, Nutrients(kcal = 52.0), 150.0, emptyList(), null)
        val (a, b, c) = plate(falafel, bread, falafel)
        val first = session.withPlate(
            listOf(a.copy(food = apple, amountText = "120", included = true), b.copy(food = apple, amountText = "", included = true), c.copy(food = apple, amountText = "80", included = false)),
            null, null,
        )
        // The ticked items with a food and an amount, each once; nothing more while it saves.
        val chosen = first.toAdd()
        assertEquals(listOf(0), chosen.map { it.id })
        val saving = first.copy(addingItems = true)
        assertTrue(saving.toAdd().isEmpty())
        // Saved while the page still shows this photo: the item is ticked off and marked added.
        val afterItem = PhotoSession.updated(saving, saving.id) { it.withItemAdded(0) }!!
        assertFalse(afterItem.items[0].included)
        assertTrue(afterItem.items[0].added)
        assertFalse(afterItem.items[2].added)
        val done = PhotoSession.updated(afterItem, saving.id) { it.addedAll(listOf("Apple")) }!!
        assertFalse(done.addingItems)
        assertEquals(listOf("Apple"), done.added)
        assertTrue("nothing left to add", done.toAdd().isEmpty())
        // The user went on to another photo while it saved: its item 0 is not ticked off, nothing is marked added.
        val next = session.copy(id = 2).withPlate(listOf(a.copy(food = apple, amountText = "50", included = true)), null, null)
        assertSame(next, PhotoSession.updated(next, saving.id) { it.withItemAdded(0) })
        assertSame(next, PhotoSession.updated(next, saving.id) { it.addedAll(listOf("Apple")) })
        assertEquals(listOf(0), next.toAdd().map { it.id })
    }

    @Test
    fun whatTheRecognizerSawIsShownAsAPlateOrAsOneFood() {
        val items = plate(falafel, bread)
        val listed = session.shown(SeenFood(items, null, null))
        assertSame(items, listed.items)
        assertEquals(PhotoStatus.DONE, listed.status)
        assertTrue(listed.showsItems)
        // A pile of one food, as the pile vote decides.
        assertTrue(session.shown(SeenFood(plate(falafel, bread, falafel), seen(0.8f, 0.1f, 0.05f, 0.03f, 0.02f), vote)).collapsed)
        assertNull(SeenFood(items, falafel, vote).single)
        val one = session.shown(SeenFood(emptyList(), falafel))
        assertEquals(PhotoStatus.DONE, one.status)
        assertSame(falafel, one.recognition)
        assertSame(falafel, SeenFood(emptyList(), falafel).single)
        assertEquals(PhotoStatus.NO_MODEL, session.shown(SeenFood(emptyList(), null)).status)
    }

    @Test
    fun aConfidentWholePhotoFoodThatIsAnItemKeepsTheItems() {
        val items = plate(falafel, seen(0.6f, 0.2f, 0.1f, 0.05f, 0.05f), bread)
        val whole = seen(0.8f, 0.1f, 0.05f, 0.03f, 0.02f)
        val s = session.withPlate(items, whole, vote)
        assertFalse(s.asOne)
        assertFalse(s.collapsed)
        assertTrue(s.showsItems)
        // Read anyway: "See it as one dish" needs no run.
        assertFalse(s.seenAsOne(true).readsWholeNow)
    }

    // ---- grams floor: the json -----------------------------------------------------------------

    private fun grams(floor: String?) = ModelSpec.parse(
        """{"labels": ["a"], "grams": {"enabled": true, "output": {"index": 1}${floor?.let { """, "floor": $it""" }.orEmpty()}}}""",
    ).grams!!

    @Test
    fun theFloorBlock() {
        val none = grams(null)
        assertEquals(0.0, none.floorFraction, 0.0)
        assertTrue(none.floorLabels.isEmpty())
        assertFalse(none.floors("miso_soup"))
        val floor = grams("""{"fraction": 0.5, "labels": ["miso_soup", "ramen", 3, ""]}""")
        assertEquals(0.5, floor.floorFraction, 0.0)
        assertEquals("only the names", setOf("miso_soup", "ramen"), floor.floorLabels)
        assertTrue(floor.floors("miso_soup"))
        assertFalse(floor.floors("orange_juice"))
        assertFalse(floor.floors(null))
        // An unusable fraction or no labels: no floor at all.
        for (bad in listOf("0", "-0.5", "1.5", "\"half\"", "null")) {
            val g = grams("""{"fraction": $bad, "labels": ["miso_soup"]}""")
            assertFalse(bad, g.floors("miso_soup"))
            assertEquals(bad, GramsSpec(outputIndex = 1), g)
        }
        assertEquals(GramsSpec(outputIndex = 1), grams("""{"fraction": 0.5, "labels": []}"""))
        assertEquals(GramsSpec(outputIndex = 1), grams("""{"fraction": 0.5, "labels": "miso_soup"}"""))
        assertEquals(GramsSpec(outputIndex = 1), grams("""{"fraction": 0.5}"""))
        assertEquals(GramsSpec(outputIndex = 1), grams("[0.5]"))
    }

    @Test
    fun theShippedFloorListsOnlySoupsTheModelAndTheCatalogKnow() {
        val spec = ModelSpec.parse(modelFile.readText())
        val g = spec.grams!!
        assertEquals(0.5, g.floorFraction, 0.0)
        val expected = setOf(
            "soup", "cream_soup", "tomato_soup", "chicken_soup", "minestrone", "french_onion_soup", "miso_soup",
            "clam_chowder", "fish_soup", "noodle_soup", "ramen", "pho", "hot_pot", "gazpacho",
        )
        assertEquals(expected, g.floorLabels)
        val foods = FoodCatalogParser.parse(File("src/main/assets/food/foods.tsv").readText()).associateBy { it.id }
        for (label in g.floorLabels) {
            assertTrue("$label is a label of the model", label in spec.labels)
            val food = foods[label]
            assertTrue("$label is in foods.tsv", food != null)
            assertEquals("$label is weighed in grams (no drink in ml)", FoodUnit.G, food!!.unit)
            assertTrue("$label has a portion", (food.portion ?: 0.0) > 0)
        }
        // Their catalog variants get the floor too: all in grams, all floored (a tiny estimate → half the portion).
        val variants = foods.values.filter { it.variantOf in g.floorLabels }
        assertTrue(variants.size >= 10)
        for (v in variants) {
            assertEquals("${v.id} is weighed in grams", FoodUnit.G, v.unit)
            val item = FoodItem.of(v, v.id)
            assertEquals(v.id, Math.round(v.portion!! * 0.5 / 5) * 5.0, ModelGrams(g, ln(1.0)).estimate(item, 1.0)!!, 0.0)
        }
    }

    @Test
    fun withoutTheFloorTheGramsSpecIsTodays() {
        val root = MiniJson.parse(modelFile.readText()) as Map<*, *>
        val block = root["grams"] as Map<*, *>
        val without = GramsSpec.parse(block.filterKeys { it != "floor" })!!
        assertEquals(ModelSpec.parse(modelFile.readText()).grams!!.copy(floorFraction = 0.0, floorLabels = emptySet()), without)
        // No floor configured: a "floored" food is estimated exactly as before.
        val miso = catalog("miso_soup")
        for (y in listOf(ln(20.0), ln(55.0), ln(400.0))) {
            assertEquals(RecognitionMath.grams(without, y, miso.portion, 1.0), RecognitionMath.grams(without, y, miso.portion, 1.0, floored = true))
            assertEquals(RecognitionMath.grams(without, y, miso.portion, 1.0), ModelGrams(without, y).estimate(miso, 1.0))
        }
    }

    // ---- grams floor: the estimate -------------------------------------------------------------

    /** exp(y) as it is (no model terms), clamped like the shipped json, with the soups' floor. */
    private val soups = GramsSpec(
        outputIndex = 1, clampPortionMin = 0.1, clampPortionMax = 4.0,
        floorFraction = 0.5, floorLabels = setOf("miso_soup", "ramen"),
    )

    private fun food(id: String, portion: Double?, unit: FoodUnit = FoodUnit.G, variantOf: String? = null) =
        FoodItem(FoodRef.Catalog(id), id, null, unit, Nutrients(kcal = 40.0), portion, emptyList(), null, variantOf = variantOf)

    private fun catalog(id: String): FoodItem {
        val f = FoodCatalogParser.parse(File("src/main/assets/food/foods.tsv").readText()).first { it.id == id }
        return FoodItem.of(f, id)
    }

    @Test
    fun aSoupGetsAtLeastHalfItsPortion() {
        val miso = food("miso_soup", 250.0)
        // The example: a 250 g bowl of miso the model sees as 55 g → 125 g.
        assertEquals(55.0, RecognitionMath.grams(soups, ln(55.0), 250.0, 1.0)!!, 0.0)
        assertEquals(125.0, ModelGrams(soups, ln(55.0)).estimate(miso, 1.0)!!, 0.0)
        // With the shipped json and the catalog's miso soup (250 g).
        val shipped = ModelSpec.parse(modelFile.readText()).grams!!
        val catalogMiso = catalog("miso_soup")
        assertEquals(250.0, catalogMiso.portion!!, 0.0)
        assertEquals(125.0, ModelGrams(shipped, ln(20.0)).estimate(catalogMiso, 1.0)!!, 0.0)
        // On a plate too (whatever its share).
        assertEquals(125.0, ModelGrams(soups, ln(55.0)).estimate(miso, 0.3)!!, 0.0)
        // A variant of a listed soup: the same dish, another recipe.
        assertEquals(125.0, ModelGrams(soups, ln(55.0)).estimate(food("miso_tofu", 250.0, variantOf = "miso_soup"), 1.0)!!, 0.0)
    }

    @Test
    fun theFloorNeverLowersAndOnlyListedFoodsGetIt() {
        val miso = food("miso_soup", 250.0)
        assertEquals("above the floor: the model's", 300.0, ModelGrams(soups, ln(300.0)).estimate(miso, 1.0)!!, 0.0)
        assertEquals(125.0, ModelGrams(soups, ln(124.0)).estimate(miso, 1.0)!!, 0.0)
        // Anything else as before: a drink in ml, any other food, the user's own foods.
        assertEquals(55.0, ModelGrams(soups, ln(55.0)).estimate(food("orange_juice", 250.0, FoodUnit.ML), 1.0)!!, 0.0)
        // Never a food in ml, even listed (or a variant of a listed one): a drink keeps the model's estimate.
        assertEquals(55.0, ModelGrams(soups, ln(55.0)).estimate(food("miso_soup", 250.0, FoodUnit.ML), 1.0)!!, 0.0)
        assertEquals(55.0, ModelGrams(soups, ln(55.0)).estimate(food("ramen_drink", 250.0, FoodUnit.ML, variantOf = "ramen"), 1.0)!!, 0.0)
        assertEquals(55.0, ModelGrams(soups, ln(55.0)).estimate(food("paella", 250.0), 1.0)!!, 0.0)
        val custom = FoodItem(FoodRef.Custom("miso_soup"), "Miso", null, FoodUnit.G, Nutrients(kcal = 30.0), 250.0, emptyList(), null)
        assertEquals(55.0, ModelGrams(soups, ln(55.0)).estimate(custom, 1.0)!!, 0.0)
        // No portion: no estimate, floor or not.
        assertNull(ModelGrams(soups, ln(55.0)).estimate(food("miso_soup", null), 1.0))
    }

    @Test
    fun theClampsComeAfterTheFloor() {
        // A 700 g ramen bowl: floor 350 g; with grams clamped to 300 at most, 300.
        val ramen = food("ramen", 700.0)
        assertEquals(350.0, ModelGrams(soups, ln(10.0)).estimate(ramen, 1.0)!!, 0.0)
        assertEquals(300.0, ModelGrams(soups.copy(clampGramsMax = 300.0), ln(10.0)).estimate(ramen, 1.0)!!, 0.0)
        // A floor of the whole portion under a portion clamp of 0.8: 0.8 × portion.
        assertEquals(200.0, ModelGrams(soups.copy(floorFraction = 1.0, clampPortionMax = 0.8), ln(10.0)).estimate(food("miso_soup", 250.0), 1.0)!!, 0.0)
        // Rounded like any estimate: 0.5 × 255 = 127.5 → 130.
        assertEquals(130.0, ModelGrams(soups, ln(10.0)).estimate(food("miso_soup", 255.0), 1.0)!!, 0.0)
    }

    @Test
    fun typedAmountsAndLastTimeStillWinOverTheFlooredSuggestion() {
        val miso = food("miso_soup", 250.0)
        val grams = ModelGrams(soups, ln(55.0))
        val recall = Recall("e1", LocalDate.of(2026, 11, 1), 180.0, null, null, emptyMap(), null)
        // A plate's item: typed, else last time's (the suggestion still shows), else the floored suggestion.
        assertEquals(AmountStart(90.0, null), FoodDrafts.plateAmount(miso, grams, 0.5, typed = 90.0, recall = recall))
        assertEquals(AmountStart(180.0, 125.0), FoodDrafts.plateAmount(miso, grams, 0.5, typed = null, recall = recall))
        assertEquals(AmountStart(125.0, 125.0), FoodDrafts.plateAmount(miso, grams, 0.5, typed = null))
        // The confirm page: last time's amount over the suggestion.
        assertEquals(DraftAmount(180.0, null, null), FoodDrafts.startAmount(miso, recall, grams.estimate(miso, 1.0)))
        assertEquals(DraftAmount(125.0, null, null), FoodDrafts.startAmount(miso, null, grams.estimate(miso, 1.0)))
    }
}
