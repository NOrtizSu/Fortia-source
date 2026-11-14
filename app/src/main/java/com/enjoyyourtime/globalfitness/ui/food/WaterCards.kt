package com.enjoyyourtime.globalfitness.ui.food

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.food.domain.WaterMath
import com.enjoyyourtime.globalfitness.food.domain.WaterProgress
import com.enjoyyourtime.globalfitness.health.HealthPermissions
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.components.AppCard
import com.enjoyyourtime.globalfitness.ui.components.AppIcons
import com.enjoyyourtime.globalfitness.ui.components.InputDialog
import com.enjoyyourtime.globalfitness.ui.components.LocalAppSnackbar
import com.enjoyyourtime.globalfitness.ui.theme.TabularNumbers
import java.time.LocalDate

/** The water view model shared by Comida's card, Hoy's card and [WaterHost] (activity scoped). */
@Composable
fun waterViewModel(): WaterViewModel {
    val owner = LocalActivity.current as? ViewModelStoreOwner ?: checkNotNull(LocalViewModelStoreOwner.current)
    return viewModel(viewModelStoreOwner = owner, factory = WaterViewModel.Factory)
}

/** How long "Undo" is offered (longer with accessibility services that ask for it). */
@Composable
private fun rememberUndoMillis(): Long {
    val a11y = LocalAccessibilityManager.current
    return remember(a11y) {
        a11y?.calculateRecommendedTimeoutMillis(FoodViewModel.UNDO_MS, containsIcons = true, containsText = true, containsControls = true)
            ?: FoodViewModel.UNDO_MS
    }
}

/**
 * The water log's part of the main scaffold: the "Undo" of each drink added or deleted (on Hoy or
 * Comida, in the app's snackbar) and the hydration permission asked in context, once (after the first
 * drink saved while Health Connect is set up; the drink never waits for it).
 */
@Composable
fun WaterHost() {
    val vm = waterViewModel()
    val ask by vm.askHealthPermission.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(vm.healthPermissionContract) { vm.onHealthPermissionResult() }
    LaunchedEffect(ask) {
        if (!ask) return@LaunchedEffect
        vm.onHealthPermissionAsked()
        runCatching { launcher.launch(setOf(HealthPermissions.WRITE_HYDRATION)) }
    }
    val undo by vm.undo.collectAsStateWithLifecycle()
    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    // The view model ends the "Undo" on time: the snackbar shows it while it lasts.
    LaunchedEffect(undo) {
        val u = undo ?: return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(
            resources.getString(if (u.added) R.string.water_added else R.string.water_deleted, Fmt.count(u.entry.ml.toLong())),
            actionLabel = resources.getString(R.string.foodlog_undo),
            withDismissAction = true,
            duration = SnackbarDuration.Indefinite,
        )
        if (result == SnackbarResult.ActionPerformed) vm.undo(u) else vm.confirm(u)
    }
}

/**
 * Comida's water card for the day the screen shows: the total against the goal (in words and a bar),
 * a glass, a bottle or another amount in one tap, the goal, and the day's drinks (each can be deleted).
 * [today]: the day the screen takes for today; while [date] is that day, a drink is drunk now (also in
 * the moment after midnight before the screen rolls over).
 */
@Composable
fun WaterCard(date: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val vm = waterViewModel()
    val all by vm.water.collectAsStateWithLifecycle()
    val goal by vm.goalMl.collectAsStateWithLifecycle()
    val custom by vm.customMl.collectAsStateWithLifecycle()
    val drinks = remember(all, date) { WaterMath.drinksOn(all, date) }
    val progress = WaterProgress(drinks.sumOf { it.ml }, goal)
    val undoMillis = rememberUndoMillis()
    var askAmount by rememberSaveable { mutableStateOf(false) }
    var editGoal by rememberSaveable { mutableStateOf(false) }
    var showDrinks by rememberSaveable(date) { mutableStateOf(false) }
    val title = stringResource(R.string.water_title)
    val followsToday = date == today

    AppCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.WaterDrop, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                IconButton(onClick = { editGoal = true }) {
                    Icon(AppIcons.Flag, contentDescription = stringResource(R.string.water_goal_edit))
                }
            }
            WaterProgressBlock(progress, title, large = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { vm.add(WaterMath.GLASS_ML, date, followsToday, undoMillis) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.water_add_glass, Fmt.count(WaterMath.GLASS_ML.toLong())))
                }
                FilledTonalButton(onClick = { vm.add(WaterMath.BOTTLE_ML, date, followsToday, undoMillis) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.water_add_bottle, Fmt.count(WaterMath.BOTTLE_ML.toLong())))
                }
                OutlinedButton(onClick = { askAmount = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.water_add_other))
                }
            }
            if (drinks.isEmpty()) {
                Text(stringResource(R.string.water_empty_day), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TextButton(onClick = { showDrinks = !showDrinks }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (showDrinks) stringResource(R.string.water_drinks_hide) else pluralStringResource(R.plurals.water_drinks_show, drinks.size, drinks.size))
                    Spacer(Modifier.width(4.dp))
                    Icon(if (showDrinks) AppIcons.ExpandLess else AppIcons.ExpandMore, contentDescription = null)
                }
                if (showDrinks) {
                    Column {
                        drinks.forEachIndexed { i, d ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
                            // The time where it was drunk, like its day (not the phone's zone now).
                            val time = Fmt.time(WaterMath.localTime(d))
                            val ml = Fmt.count(d.ml.toLong())
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(time, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers), modifier = Modifier.weight(1f))
                                Text(stringResource(R.string.value_ml, ml), style = MaterialTheme.typography.titleSmall.merge(TabularNumbers))
                                IconButton(onClick = { vm.delete(d.id, undoMillis) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.water_drink_delete, ml, time))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (askAmount) {
        WaterAmountDialog(
            title = stringResource(R.string.water_custom_title),
            text = null,
            initial = custom ?: WaterMath.GLASS_ML,
            range = WaterMath.DRINK_RANGE,
            confirmLabel = stringResource(R.string.water_add),
            onConfirm = {
                askAmount = false
                vm.addCustom(it, date, followsToday, undoMillis)
            },
            onDismiss = { askAmount = false },
        )
    }
    if (editGoal) {
        WaterAmountDialog(
            title = stringResource(R.string.water_goal_title),
            text = stringResource(R.string.water_goal_text),
            initial = goal,
            range = WaterMath.GOAL_RANGE,
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = {
                editGoal = false
                vm.setGoal(it)
            },
            onDismiss = { editGoal = false },
        )
    }
}

/** Hoy's compact water card: today's total against the goal and a glass in one tap; opens Comida. */
@Composable
fun WaterTodayCard(date: LocalDate, onOpen: () -> Unit) {
    val vm = waterViewModel()
    val all by vm.water.collectAsStateWithLifecycle()
    val goal by vm.goalMl.collectAsStateWithLifecycle()
    val progress = remember(all, date, goal) { WaterMath.progress(all, date, goal) }
    val undoMillis = rememberUndoMillis()
    val title = stringResource(R.string.water_today_title)
    AppCard(onClick = onOpen, onClickLabel = stringResource(R.string.foodlog_today_open)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WaterProgressBlock(progress, title, large = false)
            // Hoy always shows today: a drink is drunk now.
            FilledTonalButton(onClick = { vm.add(WaterMath.GLASS_ML, date, followsToday = true, undoMillis = undoMillis) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.water_add_glass, Fmt.count(WaterMath.GLASS_ML.toLong())))
            }
        }
    }
}

/**
 * The total against the goal in words ("750 / 2,000 ml", "1,250 ml to go" or "Goal reached" with a
 * check), never by colour alone, and the bar. TalkBack reads it as one progress bar: its title and
 * what is left, with "750 of 2,000 ml" as its state.
 */
@Composable
private fun WaterProgressBlock(p: WaterProgress, title: String, large: Boolean) {
    val total = Fmt.count(p.totalMl.toLong())
    val goal = Fmt.count(p.goalMl.toLong())
    val amount = stringResource(R.string.water_amount_of, total, goal)
    val state = stringResource(R.string.water_progress_desc, total, goal)
    val status = if (p.reached) stringResource(R.string.water_reached) else stringResource(R.string.water_left, Fmt.count(p.leftMl.toLong()))
    val description = stringResource(R.string.foodlog_label_value, title, status)
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = description
            stateDescription = state
            progressBarRangeInfo = ProgressBarRangeInfo(p.fraction, 0f..1f)
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (large) {
            Text(amount, style = MaterialTheme.typography.headlineSmall.merge(TabularNumbers))
        } else {
            TodayTitleAndValue(AppIcons.WaterDrop, title, amount)
        }
        LinearProgressIndicator(
            progress = { p.fraction },
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth().height(8.dp),
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (p.reached) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(status, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A number of millilitres typed by hand (a drink, the goal), read in the user's locale
 * ([Fmt.parseDecimal]) and accepted only within [range].
 */
@Composable
private fun WaterAmountDialog(
    title: String,
    text: String?,
    initial: Int,
    range: IntRange,
    confirmLabel: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    // Without grouping: "2000", not "2,000" (which reads as 2 in a locale with a decimal comma).
    var value by rememberSaveable { mutableStateOf(Fmt.num(initial.toDouble(), 0)) }
    val parsed = WaterMath.validMl(Fmt.parseDecimal(value), range)
    val showError = value.isNotBlank() && parsed == null
    val confirm = { parsed?.let(onConfirm) }
    InputDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.take(6) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.water_amount_label)) },
                    suffix = { Text(stringResource(R.string.unit_ml)) },
                    isError = showError,
                    supportingText = if (showError) {
                        { Text(stringResource(R.string.water_amount_error, Fmt.count(range.first.toLong()), Fmt.count(range.last.toLong()))) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { confirm() }, enabled = parsed != null) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
