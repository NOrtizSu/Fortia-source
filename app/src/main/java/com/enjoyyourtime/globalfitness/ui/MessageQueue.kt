package com.enjoyyourtime.globalfitness.ui

/**
 * The app-wide messages for the snackbar, shown one at a time in the order sent. A waiting message
 * replaces the one on screen at once, unless that one offers an action ("Undo"): it gets its hold
 * ([holdMs]) on screen first. Kept by the activity's view model, so nothing is lost when the activity
 * is recreated: the message being shown stays [next] until it is [done] (a new activity shows it again,
 * with its action). At most [capacity] wait; past that the oldest one without an action is dropped, and
 * a message with an action is never dropped (the queue then holds more). Pure Kotlin, any thread.
 */
class MessageQueue<T : Any>(
    private val hasAction: (T) -> Boolean,
    private val capacity: Int = CAPACITY,
) {
    private val lock = Any()
    private val waiting = ArrayDeque<T>()
    private var current: T? = null

    /** Whether a message waits behind the one shown (not counting it). */
    val hasWaiting: Boolean get() = synchronized(lock) { waiting.isNotEmpty() }

    /** How many wait behind the one shown. */
    val size: Int get() = synchronized(lock) { waiting.size }

    fun offer(message: T) = synchronized(lock) {
        waiting.addLast(message)
        while (waiting.size > capacity) {
            val plain = waiting.indexOfFirst { !hasAction(it) }
            if (plain < 0) break
            waiting.removeAt(plain)
        }
    }

    /**
     * The message to show: the one shown and not [done] yet (shown again after the activity was
     * recreated), else the next one in the order sent; null when none.
     */
    fun next(): T? = synchronized(lock) {
        current ?: waiting.removeFirstOrNull().also { current = it }
    }

    /** [message] went off the screen (its time is up, dismissed, or its action taken). */
    fun done(message: T) = synchronized(lock) {
        if (current === message) current = null
    }

    /**
     * How much longer [current], on screen for [shownForMs], stays before a waiting message replaces it:
     * [actionHoldMs] for one with an action (pass the accessibility-scaled time), nothing for a plain one.
     */
    fun holdMs(current: T, shownForMs: Long, actionHoldMs: Long = ACTION_HOLD_MS): Long =
        if (hasAction(current)) (actionHoldMs - shownForMs).coerceAtLeast(0L) else 0L

    companion object {
        const val CAPACITY = 5

        /** A message with an action is on screen at least this long (a short snackbar's time), before accessibility scaling. */
        const val ACTION_HOLD_MS = 4_000L
    }
}
