package com.enjoyyourtime.globalfitness.ble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/** The scanner's hand-off from the scan callback to the scale monitor and the wearables never loses or reorders an advertisement. */
class OrderedHandOffTest {
    private val burst = 5_000

    @Test
    fun aBurstWithSlowSubscribersArrivesWholeAndInOrder() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val handOff = OrderedHandOff<Int, Int>(scope, Dispatchers.Default.limitedParallelism(1)) { it }
            val slow = Collections.synchronizedList(ArrayList<Int>())
            val slower = Collections.synchronizedList(ArrayList<Int>())
            // Like the scale monitor and the wearables: two subscribers, both far slower than the burst.
            scope.launch { handOff.output.collect { slow += it; if (it % 50 == 0) delay(2) } }
            scope.launch { handOff.output.collect { slower += it; if (it % 20 == 0) delay(3) } }
            withTimeout(5_000) { handOff.subscriptionCount.first { it == 2 } }
            // All at once from one thread, as a crowded cold start with a busy main thread delivers them.
            repeat(burst) { handOff.offer(it) }
            withTimeout(60_000) {
                while (slow.size < burst || slower.size < burst) delay(20)
            }
            val expected = List(burst) { it }
            assertEquals(expected, slow.toList())
            assertEquals(expected, slower.toList())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun anErrorInOneItemDoesNotStopTheRest() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val handOff = OrderedHandOff<Int, Int>(scope, Dispatchers.Default.limitedParallelism(1)) {
                when (it) {
                    3 -> throw OutOfMemoryError("one huge record")
                    5 -> throw StackOverflowError()
                    else -> it
                }
            }
            val received = Collections.synchronizedList(ArrayList<Int>())
            scope.launch { handOff.output.collect { received += it } }
            withTimeout(5_000) { handOff.subscriptionCount.first { it == 1 } }
            repeat(10) { handOff.offer(it) }
            withTimeout(30_000) { while (received.size < 8) delay(10) }
            assertEquals(listOf(0, 1, 2, 4, 6, 7, 8, 9), received.toList())
            // Still reading after the errors.
            assertTrue(handOff.offer(10))
            withTimeout(30_000) { while (received.size < 9) delay(10) }
            assertEquals(10, received.last())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun onceStoppedItAcceptsNothingMore() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val handOff = OrderedHandOff<Int, Int>(scope, Dispatchers.Default.limitedParallelism(1)) { it }
        assertTrue(handOff.offer(1))
        scope.cancel()
        withTimeout(5_000) { while (handOff.offer(2)) delay(10) }
        assertFalse(handOff.offer(3))
    }

    @Test
    fun anItemThatCannotBeReadIsSkippedAndTheRestGoOn() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val handOff = OrderedHandOff<Int, Int>(scope, Dispatchers.Default.limitedParallelism(1)) {
                when {
                    it % 7 == 0 -> null
                    it % 11 == 0 -> throw IllegalArgumentException("malformed")
                    else -> it
                }
            }
            val received = Collections.synchronizedList(ArrayList<Int>())
            scope.launch { handOff.output.collect { received += it } }
            withTimeout(5_000) { handOff.subscriptionCount.first { it == 1 } }
            repeat(1_000) { handOff.offer(it) }
            val expected = (0 until 1_000).filter { it % 7 != 0 && it % 11 != 0 }
            withTimeout(30_000) { while (received.size < expected.size) delay(10) }
            assertEquals(expected, received.toList())
        } finally {
            scope.cancel()
        }
    }
}
