package com.enjoyyourtime.globalfitness.ui.food

import com.enjoyyourtime.globalfitness.food.domain.MealCopy
import com.enjoyyourtime.globalfitness.food.model.FoodUnit
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the saved meal's page holds once its save ended ([SavedMealDraft.afterSave]). */
class SavedMealDraftTest {
    private val item = SavedMealItem(null, null, "Pan", 50.0, FoodUnit.G, null, null, Nutrients(kcal = 130.0))
    private val sent = SavedMealDraft("s1", "Desayuno", listOf(item), serial = 3, saving = true)

    @Test
    fun theDraftIsClearedOnlyAfterTheWriteSucceeded() {
        assertNull(SavedMealDraft.afterSave(sent, sent, stored = true, gone = false))
        // A failed write keeps the draft on its page, as it was, ready to save again.
        assertEquals(sent.copy(saving = false), SavedMealDraft.afterSave(sent, sent, stored = false, gone = false))
    }

    @Test
    fun aSavedMealDeletedMeanwhileClosesThePage() {
        assertNull(SavedMealDraft.afterSave(sent, sent, stored = false, gone = true))
    }

    @Test
    fun aDraftOpenedSinceIsNeverTouched() {
        val other = sent.copy(id = "s2", serial = 4, saving = false)
        assertEquals(other, SavedMealDraft.afterSave(other, sent, stored = true, gone = false))
        assertEquals(other, SavedMealDraft.afterSave(other, sent, stored = false, gone = true))
        assertNull(SavedMealDraft.afterSave(null, sent, stored = false, gone = false))
    }

    @Test
    fun onlyAChangedNameOrFoodListAsksBeforeLeaving() {
        val opened = SavedMealDraft("s1", "Desayuno", listOf(item), serial = 5)
        assertFalse(opened.changed)
        // Saving, or a failed save, is not a change.
        assertFalse(opened.copy(saving = true).changed)
        assertTrue(opened.copy(name = "Desayuno ligero").changed)
        assertTrue(opened.copy(items = emptyList()).changed)
        assertTrue(opened.copy(items = listOf(item.copy(amount = 80.0))).changed)
        // Changed back to what it opened with: nothing to lose.
        assertFalse(opened.copy(name = "Otro").copy(name = "Desayuno").changed)
        // A new, empty saved meal is unchanged until something is typed or added.
        val new = SavedMealDraft(null, "", emptyList(), serial = 6)
        assertFalse(new.changed)
        assertTrue(new.copy(items = listOf(item)).changed)
    }

    @Test
    fun anAmountSetBackOrASpaceAroundTheNameIsNoChange() {
        val bread = SavedMealItem(null, null, "Pan", 50.0, FoodUnit.G, null, 1.0, Nutrients(kcal = 133.3, protein = 4.7))
        val opened = SavedMealDraft("s1", "Desayuno", listOf(bread), serial = 7)
        // 50 g → 80 g → 50 g through the page's own scaling: the nutrients come back with rounding drift.
        val there = MealCopy.scaled(bread, 80.0)!!
        val back = MealCopy.scaled(there, 50.0)!!
        assertEquals(50.0, back.amount, 0.0)
        assertFalse(opened.copy(items = listOf(back)).changed)
        assertTrue(opened.copy(items = listOf(there)).changed)
        // The name is saved trimmed.
        assertFalse(opened.copy(name = "Desayuno ").changed)
        assertFalse(opened.copy(name = " Desayuno").changed)
        assertTrue(opened.copy(name = "Desayuno 2").changed)
        // Another food in its place, or the same food twice, is a change.
        assertTrue(opened.copy(items = listOf(bread.copy(name = "Pan integral"))).changed)
        assertTrue(opened.copy(items = listOf(bread, bread)).changed)
    }
}
