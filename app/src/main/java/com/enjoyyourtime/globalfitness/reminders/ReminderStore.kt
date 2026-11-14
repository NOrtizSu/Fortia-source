package com.enjoyyourtime.globalfitness.reminders

import android.content.Context
import androidx.core.content.edit
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The reminders' settings and the scheduler's marks, on this phone only: their own preferences file,
 * left out of Android's backups and of the cloud backup (a restored phone has none of its alarms and
 * would have to ask for notifications again).
 */
class ReminderStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<ReminderSettings> = _settings.asStateFlow()

    private fun readSettings(): ReminderSettings = ReminderSettings(
        ReminderKind.entries.associateWith { kind ->
            val default = ReminderConfig.default(kind)
            val minute = prefs.getInt(kind.key + KEY_MINUTE, -1)
            ReminderConfig(
                enabled = prefs.getBoolean(kind.key + KEY_ON, false),
                time = if (minute in 0 until 24 * 60) LocalTime.of(minute / 60, minute % 60) else default.time,
                days = Weekdays(prefs.getInt(kind.key + KEY_DAYS, default.days.bits)),
            )
        },
    )

    /** Saves [config] for [kind] and arms it from [now] (moments up to now never fire). */
    fun save(kind: ReminderKind, config: ReminderConfig, now: Long) {
        prefs.edit(commit = true) {
            putBoolean(kind.key + KEY_ON, config.enabled)
            putInt(kind.key + KEY_MINUTE, config.time.hour * 60 + config.time.minute)
            putInt(kind.key + KEY_DAYS, config.days.bits)
            putLong(kind.key + KEY_ARMED, now)
        }
        _settings.value = _settings.value.with(kind, config)
    }

    fun marks(): Map<ReminderKind, ReminderMark> = ReminderKind.entries.associateWith { kind ->
        ReminderMark(
            handledEpochDay = prefs.getLong(kind.key + KEY_HANDLED, NONE).takeIf { it != NONE },
            armedAt = prefs.getLong(kind.key + KEY_ARMED, 0L),
        )
    }

    /** Replaces the marks (brought back to the present after the clock went back, see [ReminderSchedule.clamp]). */
    fun putMarks(marks: Map<ReminderKind, ReminderMark>) {
        prefs.edit(commit = true) {
            for ((kind, mark) in marks) {
                val day = mark.handledEpochDay
                if (day == null) remove(kind.key + KEY_HANDLED) else putLong(kind.key + KEY_HANDLED, day)
                putLong(kind.key + KEY_ARMED, mark.armedAt)
            }
        }
    }

    /** The days of [slots] were reminded (or skipped or missed): written to disk before returning. */
    fun markHandled(slots: List<ReminderSlot>) {
        if (slots.isEmpty()) return
        val current = marks()
        prefs.edit(commit = true) {
            for ((kind, kindSlots) in slots.groupBy { it.kind }) {
                val day = kindSlots.maxOf { it.date.toEpochDay() }
                val before = current[kind]?.handledEpochDay
                if (before == null || day > before) putLong(kind.key + KEY_HANDLED, day)
            }
        }
    }

    private companion object {
        /** Own file, excluded from backups (backup_rules.xml, data_extraction_rules.xml). */
        const val PREFS = "reminders"
        const val KEY_ON = "_on"
        const val KEY_MINUTE = "_minute"
        const val KEY_DAYS = "_days"
        const val KEY_HANDLED = "_handled_day"
        const val KEY_ARMED = "_armed_at"
        const val NONE = Long.MIN_VALUE
    }
}
