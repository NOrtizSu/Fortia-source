package com.enjoyyourtime.globalfitness.ui.food

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs one write per action at a time on [scope]: a second tap on the same action ([key]) while the first
 * is still being saved does nothing (two quick taps never add the same foods twice). Thread-safe; pure
 * Kotlin (unit-tested).
 */
class SingleFlight(private val scope: CoroutineScope) {
    private val running: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Launches [block] unless [key] is already running; true when it was launched. */
    fun launch(key: String, block: suspend () -> Unit): Boolean {
        if (!running.add(key)) return false
        scope.launch {
            try {
                block()
            } finally {
                running.remove(key)
            }
        }
        return true
    }

    fun isRunning(key: String): Boolean = key in running
}
