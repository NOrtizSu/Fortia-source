package com.enjoyyourtime.globalfitness.ui.reminders

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.food.domain.FoodMath
import com.enjoyyourtime.globalfitness.reminders.ReminderConfig
import com.enjoyyourtime.globalfitness.reminders.ReminderKind
import com.enjoyyourtime.globalfitness.reminders.Reminders
import com.enjoyyourtime.globalfitness.reminders.Weekdays
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.components.AppCard
import com.enjoyyourtime.globalfitness.ui.components.LocalAppSnackbar
import com.enjoyyourtime.globalfitness.ui.components.SectionTitle
import com.enjoyyourtime.globalfitness.ui.components.TimeInputDialog
import com.enjoyyourtime.globalfitness.ui.food.FoodFormat
import com.enjoyyourtime.globalfitness.ui.profile.SubPage
import com.enjoyyourtime.globalfitness.ui.training.notification.WorkoutNotifications
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * "Recordatorios" (from Perfil): weigh in on the chosen days, each main meal every day, train on the
 * chosen days, each at its own time and all off at first. Turning the first one on shows Android's
 * notification dialog (13+) while it can still be shown; otherwise, and while notifications cannot
 * show, a card says why and its button opens the right place (the dialog, the app's notification
 * settings, or the page of the "Reminders" channel).
 */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as GlobalFitnessApp).container
    val reminders = container.reminders
    val settings by reminders.settings.collectAsStateWithLifecycle()
    val notifications = container.workoutNotifications
    var allowed by remember { mutableStateOf(reminders.allowed()) }
    // Back from Android's settings (or its dialog), where it may have changed.
    LifecycleResumeEffect(reminders) {
        allowed = reminders.allowed()
        onPauseOrDispose { }
    }
    val activity = LocalActivity.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = reminders.allowed()
        // The workout notification follows the same permission.
        notifications.refresh()
    }
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.workout_notification_settings_failed)
    // Android's own dialog while it may still be shown (13+, not refused twice).
    val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifications.permissionGranted() &&
        (!notifications.permissionAsked || activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS) } == true)
    val ask = {
        notifications.markPermissionAsked()
        request.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // The card's button: the dialog, else the app's notification settings, or the channel's own page when only it is off.
    val fix = {
        val appOff = !reminders.appNotificationsEnabled()
        val opened = when {
            appOff && canAsk -> {
                ask()
                true
            }
            appOff -> WorkoutNotifications.openSettings(context)
            else -> openChannelSettings(context) || WorkoutNotifications.openSettings(context)
        }
        if (!opened) scope.launch { snackbar.showSnackbar(failed, withDismissAction = true) }
    }
    val update = { kind: ReminderKind, config: ReminderConfig ->
        val first = config.isOn(kind) && !settings.anyOn
        reminders.update(kind) { config }
        // Only Android's dialog here; anything else is the card's to explain (it shows now).
        if (first && !allowed && !reminders.appNotificationsEnabled() && canAsk) ask()
    }
    var editingTime by rememberSaveable { mutableStateOf<ReminderKind?>(null) }

    SubPage(title = stringResource(R.string.reminders_title), onBack = onBack) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.reminders_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (settings.anyOn && !allowed) {
                BlockedCard(appOff = !reminders.appNotificationsEnabled(), canAsk = canAsk, onFix = fix)
            }

            SectionTitle(stringResource(R.string.reminders_weight), Modifier.padding(top = 8.dp))
            ReminderBlock(
                kind = ReminderKind.WEIGHT,
                config = settings[ReminderKind.WEIGHT],
                label = stringResource(R.string.reminders_weight_switch),
                text = stringResource(R.string.reminders_weight_text),
                onChange = update,
                onEditTime = { editingTime = ReminderKind.WEIGHT },
            )

            SectionTitle(stringResource(R.string.reminders_meals), Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.reminders_meals_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (kind in ReminderKind.MEALS) {
                ReminderBlock(
                    kind = kind,
                    config = settings[kind],
                    label = stringResource(FoodFormat.mealRes(checkNotNull(kind.meal))),
                    text = null,
                    onChange = update,
                    onEditTime = { editingTime = kind },
                )
            }

            SectionTitle(stringResource(R.string.reminders_workout), Modifier.padding(top = 8.dp))
            ReminderBlock(
                kind = ReminderKind.WORKOUT,
                config = settings[ReminderKind.WORKOUT],
                label = stringResource(R.string.reminders_workout_switch),
                text = stringResource(R.string.reminders_workout_text),
                onChange = update,
                onEditTime = { editingTime = ReminderKind.WORKOUT },
            )

            Text(
                stringResource(R.string.reminders_delay_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    editingTime?.let { kind ->
        val config = settings[kind]
        TimeInputDialog(
            initial = config.time,
            onPick = { update(kind, config.copy(time = it)) },
            onDismiss = { editingTime = null },
        )
    }
}

/** Notifications cannot show: the reason in plain words and the way to allow them. */
@Composable
private fun BlockedCard(appOff: Boolean, canAsk: Boolean, onFix: () -> Unit) {
    AppCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (appOff) R.string.reminders_blocked else R.string.reminders_channel_blocked),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(onClick = onFix, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(if (appOff && canAsk) R.string.workout_notification_allow else R.string.action_open_settings))
            }
        }
    }
}

/** One reminder: its switch and, while on, its time, its days (weigh-in, workout) and a note when the time belongs to another meal. */
@Composable
private fun ReminderBlock(
    kind: ReminderKind,
    config: ReminderConfig,
    label: String,
    text: String?,
    onChange: (ReminderKind, ReminderConfig) -> Unit,
    onEditTime: () -> Unit,
) {
    SwitchRow(label, checked = config.enabled, onChange = { onChange(kind, config.copy(enabled = it)) })
    if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!config.enabled) return
    TimeRow(config, onEditTime)
    val meal = kind.meal
    if (meal != null) {
        val byTime = FoodMath.mealFor(config.time)
        if (byTime != meal) {
            Text(
                stringResource(R.string.reminders_meal_other_window, stringResource(FoodFormat.mealRes(byTime)), stringResource(FoodFormat.mealRes(meal))),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (kind.hasDays) DaysRow(config.days) { onChange(kind, config.copy(days = it)) }
}

/** "Time · 08:00": the whole row opens the time dialog (TalkBack reads the label, the time and the action). */
@Composable
private fun TimeRow(config: ReminderConfig, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.common_time), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Text(Fmt.time(config.time), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** The days of the week in the language's order, one chip each (TalkBack reads the full day name and whether it is on). */
@Composable
private fun DaysRow(days: Weekdays, onChange: (Weekdays) -> Unit) {
    val first = weekStart()
    val ordered = (0L until 7L).map { first.plus(it) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (day in ordered) {
            val full = day.getDisplayName(TextStyle.FULL, Fmt.locale)
            FilterChip(
                selected = day in days,
                onClick = { onChange(days.with(day, day !in days)) },
                label = { Text(day.getDisplayName(TextStyle.SHORT, Fmt.locale)) },
                modifier = Modifier.semantics { contentDescription = full },
            )
        }
    }
    Text(
        daysSummary(days),
        style = MaterialTheme.typography.bodySmall,
        color = if (days.isEmpty) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** "Every day", "Monday to Friday", "Weekends", the chosen days, or that none is chosen. */
@Composable
private fun daysSummary(days: Weekdays): String {
    val weekdays = Weekdays.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    val weekend = Weekdays.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    return when {
        days.isEmpty -> stringResource(R.string.reminders_days_none)
        days.isAll -> stringResource(R.string.alarm_daily)
        days == weekdays -> stringResource(R.string.alarm_weekdays)
        days == weekend -> stringResource(R.string.alarm_weekends)
        else -> {
            val first = weekStart()
            Fmt.list((0L until 7L).map { first.plus(it) }.filter { it in days }.map { it.getDisplayName(TextStyle.FULL, Fmt.locale) })
        }
    }
}

/** A setting that is a switch: the whole row toggles it, so TalkBack reads the title with the state. */
@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Perfil's line: "Off", or the reminders that are on ("Weigh-in, Lunch and Workout"). */
@Composable
fun remindersSummary(): String {
    val reminders: Reminders = (LocalContext.current.applicationContext as GlobalFitnessApp).container.reminders
    val settings by reminders.settings.collectAsStateWithLifecycle()
    val names = settings.onKinds.map { kind ->
        when (kind) {
            ReminderKind.WEIGHT -> stringResource(R.string.reminders_weight)
            ReminderKind.WORKOUT -> stringResource(R.string.reminders_workout)
            else -> stringResource(FoodFormat.mealRes(checkNotNull(kind.meal)))
        }
    }
    return if (names.isEmpty()) stringResource(R.string.reminders_off) else Fmt.list(names)
}

/** The first day of the week as Entreno counts it (TrainingViewModel: the default locale's). */
private fun weekStart(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

/** Android's page of the "Reminders" channel (its sound, its importance, on or off); false when none opens. */
private fun openChannelSettings(context: Context): Boolean = try {
    context.startActivity(
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, Reminders.CHANNEL_ID)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    true
} catch (e: ActivityNotFoundException) {
    false
}
