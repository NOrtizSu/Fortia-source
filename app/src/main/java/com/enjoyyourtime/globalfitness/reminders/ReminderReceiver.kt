package com.enjoyyourtime.globalfitness.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Runs the reminders in a broadcast: what is due is shown and the next alarm set, within Android's ten seconds. */
private fun BroadcastReceiver.runReminders(context: Context) {
    val container = (context.applicationContext as GlobalFitnessApp).container
    val pending = goAsync()
    container.appScope.launch {
        try {
            withTimeoutOrNull(WORK_TIMEOUT_MS) { container.reminders.run() }
        } finally {
            pending.finish()
        }
    }
}

/** Under the ten seconds Android lets a broadcast run. */
private const val WORK_TIMEOUT_MS = 8_000L

/** The reminders' alarm (not exported: only this app's immutable PendingIntent reaches it). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ALARM) runReminders(context)
    }

    companion object {
        const val ACTION_ALARM = "com.enjoyyourtime.globalfitness.action.REMINDER_ALARM"

        fun alarmIntent(context: Context): Intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_ALARM)
    }
}

/**
 * The system's broadcasts that clear or move the alarm: a reboot (alarms are cleared), an app update,
 * a change of the clock or of the time zone. Disabled in the manifest; [Reminders] turns it on only
 * while a reminder is on, so these broadcasts never start the app for nothing.
 */
class ReminderSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> runReminders(context)
        }
    }
}
