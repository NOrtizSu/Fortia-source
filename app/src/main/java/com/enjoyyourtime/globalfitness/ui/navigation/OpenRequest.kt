package com.enjoyyourtime.globalfitness.ui.navigation

import com.enjoyyourtime.globalfitness.food.model.Meal

/** A page a notification asked to open, opened once the sections show. */
sealed interface OpenRequest {
    /** The workout notification: that workout. */
    data class Workout(val id: String) : OpenRequest

    /** The weigh-in reminder: where a weight is added. */
    data object AddWeight : OpenRequest

    /** A meal reminder: Comida on today, ready to add to [meal]. */
    data class AddFood(val meal: Meal) : OpenRequest

    /** The workout reminder: Entreno. */
    data object Training : OpenRequest
}
