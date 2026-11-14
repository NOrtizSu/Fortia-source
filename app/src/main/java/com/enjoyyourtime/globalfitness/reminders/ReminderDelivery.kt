package com.enjoyyourtime.globalfitness.reminders

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Shows the due reminders of [decision] (each unless [done]) and marks every slot of it handled, as
 * one step that a cancellation (the broadcast's time running out) cannot split: a reminder shown is
 * always marked, so the next run never shows it, and alerts, a second time.
 */
internal suspend fun showAndMark(
    decision: ReminderDecision,
    done: (ReminderSlot) -> Boolean,
    show: (ReminderSlot) -> Unit,
    markHandled: suspend (List<ReminderSlot>) -> Unit,
) = withContext(NonCancellable) {
    for (slot in decision.fire) {
        if (!done(slot)) show(slot)
    }
    markHandled(decision.fire + decision.missed)
}
