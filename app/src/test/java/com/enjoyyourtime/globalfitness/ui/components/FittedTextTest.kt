package com.enjoyyourtime.globalfitness.ui.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FittedTextTest {
    @Test
    fun aBreakAtASpaceOrAHyphenIsBetweenWords() {
        // "Assistance (kg)" on two lines: the first line ends after the space.
        assertTrue(breaksBetweenWords("Assistance (kg)", listOf(11)))
        assertTrue(breaksBetweenWords("Thời gian", listOf(5)))
        assertTrue(breaksBetweenWords("Push-up", listOf(5)))
        assertTrue(breaksBetweenWords("Set", emptyList()))
    }

    @Test
    fun aBreakInsideAWordIsNot() {
        assertFalse(breaksBetweenWords("Подход", listOf(5)))
        assertFalse(breaksBetweenWords("Уровень", listOf(4)))
        assertFalse(breaksBetweenWords("المجموعة", listOf(4)))
        assertFalse(breaksBetweenWords("Assistance (kg)", listOf(4)))
    }

    @Test
    fun scriptsWithoutSpacesMayBreakBetweenCharacters() {
        assertTrue(breaksBetweenWords("アシスト（kg）", listOf(2)))
        assertTrue(breaksBetweenWords("辅助（kg）", listOf(1)))
        assertTrue(breaksBetweenWords("어시스트(kg)", listOf(2)))
    }

    @Test
    fun theFloorIsTheMinimumAtNormalScaleAndBelow() {
        assertEquals(9f, normalScaleFloor(9f, 9f), 0f)
        // Font scale 0.85: 9 dp is 10.6 sp, the minimum stays 9 sp.
        assertEquals(9f, normalScaleFloor(9f, 9f / 0.85f), 0f)
        assertEquals(9f, density(1f).normalScaleFloor(9.sp).value, 0.01f)
    }

    @Test
    fun atALargeScaleTheFloorIsTheSameSizeOnScreen() {
        assertEquals(4.5f, normalScaleFloor(9f, 4.5f), 0f)
        val floor = density(2f).normalScaleFloor(9.sp).value
        assertTrue("9 dp at 200 % is about 4.5 sp, was $floor", floor in 4f..5f)
    }

    @Test
    fun theLargestSizeThatFitsIsFoundAmongTheSteps() {
        // From 12 down by 0.5 above a floor of 9: 12, 11.5, ... 9.5.
        assertEquals(12f, largestFitting(12f, 9f, 0.5f) { true }, 0f)
        assertEquals(10.5f, largestFitting(12f, 9f, 0.5f) { it <= 10.7f }, 0f)
        assertEquals(9.5f, largestFitting(12f, 9f, 0.5f) { it <= 9.5f }, 0f)
        assertEquals(9f, largestFitting(12f, 9f, 0.5f) { false }, 0f)
        assertEquals(4.4f, largestFitting(12f, 4.4f, 0.5f) { false }, 0f)
        // Nothing above the floor: the floor.
        assertEquals(9f, largestFitting(9f, 9f, 0.5f) { true }, 0f)
    }

    @Test
    fun theBinarySearchLaysOutFewTimes() {
        var calls = 0
        largestFitting(24f, 4.5f, 0.5f) { calls++; it <= 7f }
        assertTrue("$calls layouts", calls <= 6)
    }

    @Test
    fun theListUnderAFixedHeaderKeepsTwoRowsBeforeTheTitleGivesWay() {
        // Room for both: the list gets all but the title.
        assertEquals(500, allotListHeight(rest = 560, titleWanted = 60, listKeeps = 112))
        // Short (landscape with the keyboard): the list keeps 112, the title gets what is left.
        assertEquals(112, allotListHeight(rest = 150, titleWanted = 60, listKeeps = 112))
        // Shorter than that: the list takes it all.
        assertEquals(80, allotListHeight(rest = 80, titleWanted = 60, listKeeps = 112))
    }

    private fun density(scale: Float) = object : Density {
        override val density = 2.625f
        override val fontScale = scale
    }
}
