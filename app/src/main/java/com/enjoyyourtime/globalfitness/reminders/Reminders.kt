package com.enjoyyourtime.globalfitness.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.enjoyyourtime.globalfitness.MainActivity
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.data.Repository
import com.enjoyyourtime.globalfitness.food.data.FoodRepository
import com.enjoyyourtime.globalfitness.training.data.TrainingRepository
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The optional reminders (weigh in, log a meal, train) at the times the user chose ([ReminderSchedule]),
 * each skipped when it is no longer useful ([ReminderSkip], decided when it goes off from the data on
 * the phone), and taken away once done while it still shows.
 *
 * One inexact alarm at a time (`setAndAllowWhileIdle`: it goes off also while the phone sleeps, never
 * early, and needs no exact-alarm permission): a reminder's moment or the checkpoint before it (see
 * [ReminderSchedule] for how late Android may be). Every alarm, the app's start, a change of the
 * settings, a reboot, an app update and a change of the clock or the time zone run [run]: show what
 * is due, then set the next alarm, always. The receiver of those system broadcasts is turned on only
 * while some reminder is on.
 */
class Reminders(
    private val context: Context,
    private val store: ReminderStore,
    private val weights: Repository,
    private val training: TrainingRepository,
    private val food: FoodRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val manager = NotificationManagerCompat.from(context)
    private val lock = Mutex()

    /**
     * A reminder of this app may be showing: true at the start (an earlier process may have posted
     * one) and after each post, false once a look found none. Until then data changes cost no look.
     */
    @Volatile
    private var mayBeShowing = true

    val settings: StateFlow<ReminderSettings> = store.settings

    init {
        createChannel()
        // A reminder still showing goes away once done (a weight recorded, the meal logged, a workout started).
        scope.launch {
            combine(weights.measurements, food.entries, training.workouts) { m, f, w -> activityOf(m.map { it.timestamp }, f, w) }
                .collect(::dismissDone)
        }
    }

    /** Changes one reminder; the next alarm follows. */
    fun update(kind: ReminderKind, transform: (ReminderConfig) -> ReminderConfig) {
        val config = transform(store.settings.value[kind])
        store.save(kind, config, clock())
        refresh()
    }

    /** The app came to the front (the language or the time zone may have changed): channel name and alarm again. */
    fun refresh() {
        createChannel()
        scope.launch { run() }
    }

    /**
     * Shows the reminders that are due (unless already done that day or notifications are off), marks
     * them handled and sets the next alarm, even when the work before fails or runs out of time.
     * Serialized: a reminder never shows twice.
     */
    suspend fun run() = lock.withLock {
        try {
            // After a time zone change a running process may still hold the old default zone.
            TimeZone.setDefault(null)
            val now = clock()
            val zone = ZoneId.systemDefault()
            val raw = store.marks()
            val marks = ReminderSchedule.clamp(raw, now, zone)
            if (marks != raw) withContext(Dispatchers.IO) { store.putMarks(marks) }
            val decision = ReminderSchedule.decide(store.settings.value, marks, now, zone)
            // Reading the data may run out of time; showing and marking then happen together, never apart.
            val activity = if (decision.fire.isNotEmpty()) loadedActivity() else null
            showAndMark(
                decision,
                done = { slot -> activity != null && ReminderSkip.alreadyDone(slot.kind, slot.date, zone, activity) },
                show = ::post,
                markHandled = { slots -> withContext(Dispatchers.IO) { store.markHandled(slots) } },
            )
        } finally {
            withContext(NonCancellable) { scheduleNext() }
        }
    }

    /** Sets the alarm of the next reminder (or none) from what is stored now. */
    private fun scheduleNext() {
        try {
            val now = clock()
            val zone = ZoneId.systemDefault()
            val settings = store.settings.value
            val next = ReminderSchedule.next(settings, ReminderSchedule.clamp(store.marks(), now, zone), now, zone)
            val alarms = context.getSystemService(AlarmManager::class.java)
            if (alarms != null) {
                val intent = alarmIntent()
                // Replaces the previous alarm (same PendingIntent).
                if (next == null) alarms.cancel(intent) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ReminderSchedule.alarmAt(now, next.at), intent)
            }
            setSystemReceiver(settings.anyOn)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not set the reminders' alarm", e)
        }
    }

    /** What was done, from the loaded data; null when it could not be read in time (the reminder then shows). */
    private suspend fun loadedActivity(): DayActivity? = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
        weights.awaitLoaded()
        training.awaitLoaded()
        food.awaitLoaded()
        activityOf(weights.measurements.value.map { it.timestamp }, food.entries.value, training.workouts.value)
    }

    private fun activityOf(
        weighings: List<Long>,
        entries: List<com.enjoyyourtime.globalfitness.food.model.FoodEntry>,
        workouts: List<com.enjoyyourtime.globalfitness.training.model.Workout>,
    ) = DayActivity(
        weighings = weighings,
        meals = entries.map { it.localDate to it.meal },
        workouts = workouts.map { it.startedAt to it.endedAt },
    )

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_ALARM,
        ReminderReceiver.alarmIntent(context),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Boot, update, clock and time zone broadcasts wake the app only while a reminder is on. */
    private fun setSystemReceiver(on: Boolean) {
        val component = ComponentName(context, ReminderSystemReceiver::class.java)
        val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        if (context.packageManager.getComponentEnabledSetting(component) != state) {
            context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }

    // ---- the notification -----------------------------------------------------------------------

    private fun post(slot: ReminderSlot) {
        if (!allowed()) return
        val kind = slot.kind
        val (title, text) = texts(kind)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent(kind))
            // The day it reminds of: taken away once that day's weight, meal or workout is there.
            .addExtras(android.os.Bundle().apply { putLong(EXTRA_DAY, slot.date.toEpochDay()) })
            .build()
        try {
            mayBeShowing = true
            manager.notify(NOTIFICATION_BASE_ID + kind.ordinal, notification)
        } catch (e: SecurityException) {
            // The permission was revoked between the check and the post.
            Log.w(TAG, "Reminder not posted", e)
        }
    }

    /** Takes away the reminders still showing whose weight, meal or workout is now there. */
    private fun dismissDone(activity: DayActivity) {
        if (!mayBeShowing) return
        val shown = try {
            manager.activeNotifications
        } catch (e: RuntimeException) {
            return
        }
        val zone = ZoneId.systemDefault()
        var remaining = 0
        for (n in shown) {
            val kind = ReminderKind.entries.getOrNull(n.id - NOTIFICATION_BASE_ID) ?: continue
            if (n.tag != null || n.notification.channelId != CHANNEL_ID) continue
            val day = n.notification.extras.getLong(EXTRA_DAY, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
            if (day != null && ReminderSkip.alreadyDone(kind, LocalDate.ofEpochDay(day), zone, activity)) manager.cancel(n.id) else remaining++
        }
        mayBeShowing = remaining > 0
    }

    private fun texts(kind: ReminderKind): Pair<String, String> = when (kind) {
        ReminderKind.WEIGHT -> context.getString(R.string.reminder_weight_title) to context.getString(R.string.reminder_weight_text)
        ReminderKind.BREAKFAST -> context.getString(R.string.reminder_breakfast_title) to context.getString(R.string.reminder_meal_text)
        ReminderKind.LUNCH -> context.getString(R.string.reminder_lunch_title) to context.getString(R.string.reminder_meal_text)
        ReminderKind.DINNER -> context.getString(R.string.reminder_dinner_title) to context.getString(R.string.reminder_meal_text)
        ReminderKind.WORKOUT -> context.getString(R.string.reminder_workout_title) to context.getString(R.string.reminder_workout_text)
    }

    private fun openIntent(kind: ReminderKind): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN_BASE + kind.ordinal,
        MainActivity.openReminderIntent(context, kind),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.reminders_channel))
                .setDescription(context.getString(R.string.reminders_channel_text))
                .build(),
        )
    }

    /** Notifications allowed for the app (Android 13+: the permission) and the reminders' channel not turned off. */
    fun allowed(): Boolean = manager.areNotificationsEnabled() && !channelBlocked()

    /** Whether the app's notifications as a whole are on (false: Android 13+ permission refused, or turned off). */
    fun appNotificationsEnabled(): Boolean = manager.areNotificationsEnabled()

    /** Only the reminders' channel is turned off in Android's settings. */
    fun channelBlocked(): Boolean = manager.getNotificationChannelCompat(CHANNEL_ID)?.importance == NotificationManagerCompat.IMPORTANCE_NONE

    companion object {
        const val CHANNEL_ID = "reminders"
        private const val TAG = "Reminders"
        private const val NOTIFICATION_BASE_ID = 3000
        private const val REQUEST_ALARM = 300
        private const val REQUEST_OPEN_BASE = 310
        private const val EXTRA_DAY = "com.enjoyyourtime.globalfitness.reminder_day"

        /** The data on the phone is read within this time, under the ten seconds of a broadcast. */
        private const val LOAD_TIMEOUT_MS = 6_000L
    }
}
