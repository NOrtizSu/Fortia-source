package com.enjoyyourtime.globalfitness.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageQueueTest {
    /** A message; [undo]: it offers "Undo". Not a data class: the queue tells messages apart by identity. */
    private class M(val text: String, val undo: Boolean = false)

    private fun queue(capacity: Int = MessageQueue.CAPACITY) = MessageQueue<M>({ it.undo }, capacity)

    /** Shows every message in turn, each one done before the next. */
    private fun MessageQueue<M>.drain(): List<String> = generateSequence { next()?.also(::done) }.map { it.text }.toList()

    @Test
    fun messagesComeOutInTheOrderSent() {
        val q = queue()
        q.offer(M("weight saved", undo = true))
        q.offer(M("scale connected"))
        q.offer(M("profile saved"))
        assertEquals(listOf("weight saved", "scale connected", "profile saved"), q.drain())
        assertNull(q.next())
        assertFalse(q.hasWaiting)
    }

    @Test
    fun aMessageWithUndoGetsItsTimeBeforeTheNextReplacesIt() {
        val q = queue()
        val undo = M("weight saved", undo = true)
        assertEquals(MessageQueue.ACTION_HOLD_MS, q.holdMs(undo, shownForMs = 0))
        assertEquals(MessageQueue.ACTION_HOLD_MS - 1_500, q.holdMs(undo, shownForMs = 1_500))
        assertEquals(0L, q.holdMs(undo, shownForMs = MessageQueue.ACTION_HOLD_MS + 10))
        // A plain message gives way at once, as before.
        assertEquals(0L, q.holdMs(M("scale connected"), shownForMs = 0))
    }

    @Test
    fun theHoldFollowsTheAccessibilityTimeout() {
        // "Time to take action" of 2 minutes: the hold the screen passes in is that long.
        val q = queue()
        val undo = M("weight saved", undo = true)
        assertEquals(120_000L - 5_000, q.holdMs(undo, shownForMs = 5_000, actionHoldMs = 120_000))
        assertEquals(0L, q.holdMs(M("scale connected"), shownForMs = 0, actionHoldMs = 120_000))
    }

    @Test
    fun theNextMessageIsReadyAsSoonAsTheUndoOneIsGone() {
        // Undo tapped (or the snackbar dismissed) half a second in: the next one shows now, not after the hold.
        val q = queue()
        val undo = M("weight saved", undo = true)
        q.offer(undo)
        q.offer(M("scale connected"))
        assertSame(undo, q.next())
        assertTrue(q.hasWaiting)
        assertSame("still the one on screen", undo, q.next())
        q.done(undo)
        assertEquals("scale connected", q.next()?.text)
    }

    @Test
    fun theMessageOnScreenIsShownAgainAfterTheActivityIsRecreated() {
        val q = queue()
        val undo = M("weight saved", undo = true)
        q.offer(undo)
        q.offer(M("scale connected"))
        // Shown by the first activity, which is destroyed (a rotation) before it went away.
        assertSame(undo, q.next())
        // The new activity starts over: the same message, with its Undo, then the rest in order.
        assertSame(undo, q.next())
        q.done(undo)
        assertEquals(listOf("scale connected"), q.drain())
        // A stale done (another message) changes nothing.
        val plain = M("profile saved")
        q.offer(plain)
        assertSame(plain, q.next())
        q.done(undo)
        assertSame(plain, q.next())
    }

    @Test
    fun theQueueIsBoundedButNeverDropsAMessageWithAnAction() {
        val q = queue(capacity = 3)
        q.offer(M("a", undo = true))
        q.offer(M("b"))
        q.offer(M("c", undo = true))
        q.offer(M("d"))
        assertEquals(3, q.size)
        assertEquals("the oldest plain one went", listOf("a", "c", "d"), q.drain())

        repeat(5) { q.offer(M("u$it", undo = true)) }
        q.offer(M("plain"))
        assertEquals("only actions wait: the queue holds more, the plain one goes", 5, q.size)
        assertEquals(listOf("u0", "u1", "u2", "u3", "u4"), q.drain())
    }
}
