package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.food.model.EntrySource
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.FoodRef
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.recognition.Recognition
import com.enjoyyourtime.globalfitness.food.recognition.Suggestion
import com.enjoyyourtime.globalfitness.ui.food.BarcodeState
import com.enjoyyourtime.globalfitness.ui.food.PhotoSession
import com.enjoyyourtime.globalfitness.ui.food.PhotoStatus
import com.enjoyyourtime.globalfitness.ui.food.PhotoSteps
import com.enjoyyourtime.globalfitness.ui.food.SeenFood
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steps of a meal photo (PhotoSteps): the food is recognized and shown while the barcode is read and
 * looked up; a product found by its barcode never waits for the food, which still fills the page.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoStepsTest {
    private val session = PhotoSession("p.jpg", null, PhotoStatus.RECOGNIZING, meal = Meal.LUNCH, eatenAt = 0, id = 1)
    private val cookies = Recognition(listOf(Suggestion("cookies", 0.61f)), notFood = false, topLabel = "cookies", topConfidence = 0.61f)
    private val product = FoodItem(FoodRef.Custom("p1"), "La Buena María", null, FoodUnit.G, Nutrients.NONE, null, emptyList(), null)
    private val found = BarcodeState.Found("8410000807363", product, emptyList(), fromCache = true)

    /** What happened, in order: "barcode", "food", "after". */
    private val events = mutableListOf<String>()

    private val page = MutableStateFlow<PhotoSession?>(session)

    /** The view model's write: only while the page still shows photo 1. */
    private fun write(transform: (PhotoSession) -> PhotoSession) = page.update { PhotoSession.updated(it, 1, transform) }

    private suspend fun steps(foodMs: Long, barcodeMs: Long, barcode: BarcodeState?, seen: SeenFood = SeenFood(emptyList(), cookies)) = PhotoSteps.run(
        see = {
            delay(foodMs)
            events += "food"
            seen
        },
        barcode = {
            delay(barcodeMs)
            events += "barcode"
            barcode
        },
        update = { write(it) },
        afterFood = { food, state ->
            events += "after"
            // The page shows the food before the comparison and the words' rule look at it.
            assertTrue(page.value!!.status != PhotoStatus.RECOGNIZING)
            assertSame(seen.single, food.single)
            assertEquals(barcode, state)
        },
    )

    @Test
    fun aProductFoundByItsBarcodeIsTheAnswerAtOnceAndTheFoodStillFillsThePage() = runTest {
        val job = launch { steps(foodMs = 400, barcodeMs = 50, barcode = found) }
        advanceTimeBy(100)
        // The product was found (its page opens by itself) while the food is still being recognized.
        assertEquals(listOf("barcode"), events)
        assertEquals(PhotoStatus.RECOGNIZING, page.value!!.status)
        advanceUntilIdle()
        // The recognition went on to its end: the suggestions are there when the user comes back.
        assertTrue(job.isCompleted)
        assertEquals(listOf("barcode", "food"), events)
        assertEquals(PhotoStatus.DONE, page.value!!.status)
        assertSame(cookies, page.value!!.recognition)
    }

    @Test
    fun withoutItsProductTheComparisonAndTheWordsWaitForTheFood() = runTest {
        val code = "8410000807363"
        for (barcode in listOf(null, BarcodeState.NotFound(code), BarcodeState.Offline(code), BarcodeState.Failed(code))) {
            events.clear()
            page.value = session
            steps(foodMs = 400, barcodeMs = 50, barcode = barcode)
            assertEquals("$barcode", listOf("barcode", "food", "after"), events)
        }
    }

    @Test
    fun aFoodRecognizedFirstStaysWhateverTheBarcodeFinds() = runTest {
        steps(foodMs = 0, barcodeMs = 500, barcode = found)
        assertEquals(listOf("food", "barcode"), events)
        assertEquals(PhotoStatus.DONE, page.value!!.status)
        assertSame(cookies, page.value!!.recognition)
        // Without a model, the page says so (never "recognizing" for ever).
        events.clear()
        page.value = session
        steps(foodMs = 0, barcodeMs = 10, barcode = null, seen = SeenFood(emptyList(), null))
        assertEquals(PhotoStatus.NO_MODEL, page.value!!.status)
    }

    @Test
    fun aNewPhotoMeanwhileIsNeverWrittenByTheEarlierOnesSteps() = runTest {
        val next = session.copy(id = 2)
        val job = launch { steps(foodMs = 400, barcodeMs = 50, barcode = found) }
        advanceTimeBy(100)
        page.value = next
        advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertSame(next, page.value)
    }

    @Test
    fun onlyAFoodOfThePhotoKeepsWhatTheModelSaw() {
        val recognized = session.copy(status = PhotoStatus.DONE, recognition = cookies)
        // A food chosen among the photo's suggestions, searched or typed for the photo: the model's reading stays with it.
        for (source in EntrySource.entries.filter { it != EntrySource.BARCODE }) assertSame("$source", cookies, recognized.modelFor(source))
        // A product found by its barcode: never (whether or not the food was recognized by then).
        assertNull(recognized.modelFor(EntrySource.BARCODE))
        assertNull(session.modelFor(EntrySource.BARCODE))
        // Not recognized (yet): nothing to keep.
        assertNull(session.modelFor(EntrySource.PHOTO))
    }
}
