package com.enjoyyourtime.globalfitness.reminders

import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowAndMarkTest {
    private val day = LocalDate.of(2026, 11, 16)
    private val lunch = ReminderSlot(ReminderKind.LUNCH, day, 1_000L)
    private val weight = ReminderSlot(ReminderKind.WEIGHT, day, 2_000L)
    private val oldDinner = ReminderSlot(ReminderKind.DINNER, day.minusDays(1), 500L)
    private val decision = ReminderDecision(fire = listOf(lunch, weight), missed = listOf(oldDinner))

    @Test
    fun aShownReminderIsMarkedEvenWhenTheBroadcastsTimeRunsOut() = runTest {
        val shown = mutableListOf<ReminderSlot>()
        val marked = mutableListOf<ReminderSlot>()
        // The broadcast's timeout lands while the mark is being written (slow disk).
        val result = withTimeoutOrNull(100) {
            showAndMark(decision, done = { false }, show = { shown += it }, markHandled = { delay(1_000); marked += it })
        }
        assertNull(result)
        assertEquals(listOf(lunch, weight), shown)
        assertEquals(listOf(lunch, weight, oldDinner), marked)
    }

    @Test
    fun aCancelledRunStillMarksWhatItShowed() = runTest {
        val shown = mutableListOf<ReminderSlot>()
        val marked = mutableListOf<ReminderSlot>()
        val job = launch {
            showAndMark(decision, done = { false }, show = { shown += it }, markHandled = { delay(1_000); marked += it })
        }
        advanceTimeBy(10)
        job.cancel()
        advanceUntilIdle()
        assertTrue(job.isCancelled)
        assertEquals(shown, marked.filter { it in decision.fire })
        assertEquals(3, marked.size)
    }

    @Test
    fun aReminderAlreadyDoneIsMarkedWithoutShowing() = runTest {
        val shown = mutableListOf<ReminderSlot>()
        val marked = mutableListOf<ReminderSlot>()
        showAndMark(decision, done = { it.kind == ReminderKind.WEIGHT }, show = { shown += it }, markHandled = { marked += it })
        assertEquals(listOf(lunch), shown)
        assertEquals(listOf(lunch, weight, oldDinner), marked)
    }
}
