package com.enjoyyourtime.globalfitness.food.model

/**
 * One food of a saved meal: a snapshot of what logging it again needs, exactly as it was logged (the
 * food it came from may be edited or deleted later; the item keeps working). [nutrients] are for
 * [amount] (absolute, like an entry's), [adjustments] the dish's changed ingredients, [valuesEdited]
 * the mark of values typed by hand.
 */
data class SavedMealItem(
    val foodId: String?,
    val customFoodId: String?,
    val name: String,
    val amount: Double,
    val unit: FoodUnit,
    val portionKey: PortionKey?,
    val portionCount: Double?,
    val nutrients: Nutrients,
    val adjustments: List<IngredientAdjustment> = emptyList(),
    val valuesEdited: Boolean = false,
)

/**
 * A meal the user saved under a name ("Usual breakfast") to add all its foods again in one tap. User
 * data like the user's own foods: kept in food.db, backed up and merged between phones, its deletions
 * travel as tombstones ([FoodTombstones.SAVED_MEAL]).
 */
data class SavedMeal(
    val id: String,
    val name: String,
    val items: List<SavedMealItem>,
    val createdAt: Long,
    val updatedAt: Long,
) {
    companion object {
        /** The longest name, in characters as the user sees them (Unicode code points, an emoji is one). */
        const val MAX_NAME = 60

        /** The length of [name] as [MAX_NAME] counts it. */
        fun nameLength(name: String): Int = name.codePointCount(0, name.length)

        /** The first [max] code points of [text] (a surrogate pair is never split). */
        fun cut(text: String, max: Int): String =
            if (nameLength(text) <= max) text else text.substring(0, text.offsetByCodePoints(0, max))

        /** The most foods one saved meal holds. */
        const val MAX_ITEMS = 30

        /** The most saved meals one user keeps. */
        const val MAX_MEALS = 200
    }
}
