package com.enjoyyourtime.globalfitness.ui.food

import com.enjoyyourtime.globalfitness.food.recognition.PileVote
import com.enjoyyourtime.globalfitness.food.recognition.Recognition
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * What the recognizer saw on a meal photo: a plate's [items] (two or more; [whole] is the whole photo
 * read for the pile [vote], when it was), or no items and [whole] the whole photo as one food (null:
 * no model).
 */
data class SeenFood(val items: List<PlateItem>, val whole: Recognition?, val vote: PileVote? = null) {
    /** The whole photo's recognition as one food, for the words' rule (none for a plate). */
    val single: Recognition? get() = whole.takeIf { items.isEmpty() }
}

/**
 * The steps of a meal photo once it is stored and shown (the view model runs them; unit-tested with fakes).
 * The food is recognized ([see]) and shown on the photo's page ([update]: it writes only while the page
 * still shows this photo) while the barcode on the photo is read and looked up ([barcode]: a product found
 * opens its page by itself). A product found by its barcode is the answer at once: nothing waits for the
 * food, which still fills the photo's page for when the user comes back to it. Otherwise (no barcode, or its
 * product not found) [afterFood] goes on once the food is recognized: the comparison with the scanned
 * products and the rule for reading the photo's words. Returns once both are done.
 */
object PhotoSteps {
    suspend fun run(
        see: suspend () -> SeenFood,
        barcode: suspend () -> BarcodeState?,
        update: ((PhotoSession) -> PhotoSession) -> Unit,
        afterFood: suspend (SeenFood, BarcodeState?) -> Unit,
    ) {
        coroutineScope {
            val food = async { see().also { seen -> update { it.shown(seen) } } }
            val state = barcode()
            if (!PhotoPackRules.barcodeDecides(state)) afterFood(food.await(), state)
        }
    }
}
