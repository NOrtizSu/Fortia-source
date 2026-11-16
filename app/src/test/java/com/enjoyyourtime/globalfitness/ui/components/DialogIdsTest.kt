package com.enjoyyourtime.globalfitness.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class DialogIdsTest {
    @Test
    fun anOpenDialogSurvivesTheRoundTrip() {
        val ids = DialogIds(catalogOpen = true, binding = "xiaomi_mi_scale_2", renaming = null, removing = "scale-7")
        assertEquals(ids, DialogIds.fromList(ids.toList()))
        assertEquals(DialogIds(), DialogIds.fromList(DialogIds().toList()))
    }

    @Test
    fun nothingSavedMeansNothingOpen() {
        assertEquals(DialogIds(), DialogIds.fromList(emptyList()))
        assertEquals(listOf("", "", "", ""), DialogIds().toList())
    }

    @Test
    fun theIdsFoundAgainAreDropped() {
        val ids = DialogIds(binding = "a", renaming = "b", removing = "c")
        assertEquals(DialogIds(renaming = "b"), ids.without(binding = true, renaming = false, removing = true))
    }
}
