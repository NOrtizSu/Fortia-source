package com.enjoyyourtime.globalfitness.reminders

import com.enjoyyourtime.globalfitness.food.model.Meal
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * The reminders the user can turn on ("Recordatorios", from Perfil): weighing in, each main meal and
 * training. [key] names the stored settings (never change it). Meals remind every day; the weigh-in
 * and the workout on the days the user picks ([hasDays]).
 */
enum class ReminderKind(val key: String, val meal: Meal?, val hasDays: Boolean, val defaultTime: LocalTime, val defaultDays: Weekdays) {
    WEIGHT("weight", null, true, LocalTime.of(8, 0), Weekdays.ALL),
    BREAKFAST("breakfast", Meal.BREAKFAST, false, LocalTime.of(8, 30), Weekdays.ALL),
    LUNCH("lunch", Meal.LUNCH, false, LocalTime.of(13, 30), Weekdays.ALL),
    DINNER("dinner", Meal.DINNER, false, LocalTime.of(20, 30), Weekdays.ALL),
    WORKOUT("workout", null, true, LocalTime.of(18, 0), Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
    ;

    companion object {
        val MEALS = listOf(BREAKFAST, LUNCH, DINNER)
    }
}

/** A set of days of the week: bit 0 is Monday, bit 6 Sunday. */
@JvmInline
value class Weekdays(val bits: Int) {
    operator fun contains(day: DayOfWeek): Boolean = bits and flag(day) != 0

    fun with(day: DayOfWeek, on: Boolean): Weekdays = Weekdays(if (on) bits or flag(day) else bits and flag(day).inv())

    val isEmpty: Boolean get() = bits and ALL_BITS == 0

    val isAll: Boolean get() = bits and ALL_BITS == ALL_BITS

    companion object {
        private const val ALL_BITS = 0x7F
        val ALL = Weekdays(ALL_BITS)
        val NONE = Weekdays(0)

        private fun flag(day: DayOfWeek) = 1 shl (day.value - 1)

        fun of(vararg days: DayOfWeek): Weekdays = Weekdays(days.fold(0) { acc, d -> acc or flag(d) })
    }
}

/** One reminder as the user set it. Meals ignore [days] (every day). */
data class ReminderConfig(val enabled: Boolean, val time: LocalTime, val days: Weekdays) {
    /** Whether it reminds on [day] at all. */
    fun remindsOn(kind: ReminderKind, day: DayOfWeek): Boolean = enabled && (!kind.hasDays || day in days)

    /** Switched on and with a day to remind on: a weigh-in or workout reminder with no day chosen is off. */
    fun isOn(kind: ReminderKind): Boolean = enabled && (!kind.hasDays || !days.isEmpty)

    companion object {
        fun default(kind: ReminderKind) = ReminderConfig(enabled = false, time = kind.defaultTime, days = kind.defaultDays)
    }
}

/** Every reminder's settings; a kind never set is off at its default time. */
data class ReminderSettings(val configs: Map<ReminderKind, ReminderConfig> = emptyMap()) {
    operator fun get(kind: ReminderKind): ReminderConfig = configs[kind] ?: ReminderConfig.default(kind)

    fun with(kind: ReminderKind, config: ReminderConfig) = ReminderSettings(configs + (kind to config))

    /** Some reminder can go off ([ReminderConfig.isOn]). */
    val anyOn: Boolean get() = ReminderKind.entries.any { get(it).isOn(it) }

    /** The reminders that can go off, in display order. */
    val onKinds: List<ReminderKind> get() = ReminderKind.entries.filter { get(it).isOn(it) }
}

/**
 * What the scheduler remembers of one reminder: [handledEpochDay], the last local day (epoch day)
 * whose reminder was shown, skipped or missed (so a day never reminds twice, also when the clock or
 * the time zone goes back); [armedAt], when it was last turned on or changed (epoch ms): moments at
 * or before it never fire, so a time set a minute ago in the past does not remind at once.
 */
data class ReminderMark(val handledEpochDay: Long? = null, val armedAt: Long = 0L)
