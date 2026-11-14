package com.enjoyyourtime.globalfitness.ui.food

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.domain.SearchFolding
import com.enjoyyourtime.globalfitness.food.domain.FoodMath
import com.enjoyyourtime.globalfitness.food.domain.MealCopy
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.components.AppCard
import com.enjoyyourtime.globalfitness.ui.components.DatePickerModal
import com.enjoyyourtime.globalfitness.ui.components.InputDialog
import com.enjoyyourtime.globalfitness.ui.components.LocalAppSnackbar
import com.enjoyyourtime.globalfitness.ui.theme.TabularNumbers
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** The repeat view model shared by Comida, its menus, the add sheet, the search and the saved meals' pages (activity scoped). */
@Composable
fun repeatMealsViewModel(): RepeatMealsViewModel {
    val owner = LocalActivity.current as? ViewModelStoreOwner ?: checkNotNull(LocalViewModelStoreOwner.current)
    return viewModel(viewModelStoreOwner = owner, factory = RepeatMealsViewModel.Factory)
}

/** How long "Undo" is offered (longer with accessibility services that ask for it). */
@Composable
internal fun rememberRepeatUndoMillis(): Long {
    val a11y = LocalAccessibilityManager.current
    return remember(a11y) {
        a11y?.calculateRecommendedTimeoutMillis(FoodViewModel.UNDO_MS, containsIcons = true, containsText = true, containsControls = true)
            ?: FoodViewModel.UNDO_MS
    }
}

/** "3 foods · 450 kcal". */
@Composable
internal fun repeatPreview(count: Int, nutrients: Nutrients): String =
    pluralStringResource(R.plurals.repeat_preview, count, count, FoodFormat.kcal(nutrients.kcal ?: 0.0))

/**
 * Repeating meals' part of the main scaffold: what a copy, a "Same as yesterday" or a saved meal added
 * (TalkBack reads the snackbar), with one "Undo" that takes all of it back. It waits for a snackbar
 * already showing (another one's "Undo" is never taken away); its own "Undo" lasts from when it shows.
 */
@Composable
fun RepeatHost() {
    val vm = repeatMealsViewModel()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val snackbar = LocalAppSnackbar.current
    val resources = LocalResources.current
    val undoMillis = rememberRepeatUndoMillis()
    LaunchedEffect(notice) {
        val n = notice ?: return@LaunchedEffect
        snapshotFlow { snackbar.currentSnackbarData }.first { it == null }
        vm.shown(n, undoMillis)
        val (text, undo) = when (n) {
            is RepeatNotice.AddedToMeal ->
                resources.getQuantityString(R.plurals.repeat_added, n.added.size, n.added.size, resources.getString(FoodFormat.mealRes(n.meal))) to true
            is RepeatNotice.CopiedDay -> resources.getQuantityString(R.plurals.repeat_copied_day, n.added.size, n.added.size, Fmt.weekdayDayMonth(n.date)) to true
            is RepeatNotice.Saved -> resources.getString(R.string.repeat_saved, n.name) to false
            RepeatNotice.TooMany -> resources.getString(R.string.repeat_too_many, SavedMeal.MAX_MEALS) to false
            RepeatNotice.Gone -> resources.getString(R.string.saved_meal_gone) to false
        }
        val result = snackbar.showSnackbar(
            text,
            actionLabel = if (undo) resources.getString(R.string.foodlog_undo) else null,
            withDismissAction = true,
            duration = if (undo) SnackbarDuration.Indefinite else SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) vm.undo(n) else vm.dismiss(n)
    }
}

/** The meals of the day before [date] (for "Same as yesterday" on Comida's empty meals). */
@Composable
fun rememberDayBeforeMeals(date: LocalDate): Map<Meal, List<FoodEntry>> {
    val vm = repeatMealsViewModel()
    val all by vm.entries.collectAsStateWithLifecycle()
    return remember(all, date) { FoodMath.dayLog(all, date.minusDays(1)).meals }
}

/**
 * An empty meal of the day shown whose day before had foods: its name and "Same as yesterday" with what
 * it adds, in one tap (one "Undo" takes it back).
 */
@Composable
fun SameAsBeforeRow(date: LocalDate, meal: Meal, before: List<FoodEntry>) {
    val vm = repeatMealsViewModel()
    val total = remember(before) { Nutrients.sum(before.map { it.nutrients }) }
    val action = stringResource(if (date == LocalDate.now()) R.string.repeat_same_as_yesterday else R.string.repeat_same_as_day_before)
    AppCard {
        ListItem(
            overlineContent = { Text(stringResource(FoodFormat.mealRes(meal)), modifier = Modifier.semantics { heading() }) },
            headlineContent = { Text(action) },
            supportingContent = { Text(repeatPreview(before.size, total), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)) },
            leadingContent = { Icon(Icons.Filled.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.repeat_add), role = Role.Button) { vm.repeatPrevious(date, meal) },
        )
    }
}

/** A meal's menu on Comida: copy it to another day or meal, save it as a saved meal. */
@Composable
fun MealMenuButton(date: LocalDate, meal: Meal, entries: List<FoodEntry>, onShowDay: (LocalDate) -> Unit) {
    val vm = repeatMealsViewModel()
    var menu by remember { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf(false) }
    val mealName = stringResource(FoodFormat.mealRes(meal))
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.repeat_meal_options, mealName))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.repeat_copy_to)) },
                leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                onClick = {
                    menu = false
                    copying = true
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.repeat_save_meal)) },
                leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
                onClick = {
                    menu = false
                    saving = true
                },
            )
        }
    }
    if (copying) {
        CopyDialog(
            title = stringResource(R.string.repeat_copy_meal_title, mealName),
            text = null,
            initialMeal = meal,
            onConfirm = { to, toMeal ->
                copying = false
                vm.copyMeal(date, meal, to, toMeal ?: meal)
                onShowDay(to)
            },
            onDismiss = { copying = false },
        )
    }
    if (saving) {
        SaveMealDialog(
            initialName = mealName,
            tooManyFoods = entries.size > SavedMeal.MAX_ITEMS,
            onSave = { name ->
                saving = false
                vm.saveMeal(name, date, meal)
            },
            onDismiss = { saving = false },
        )
    }
}

/** The day's menu on Comida: copy the whole day to another day, the saved meals. */
@Composable
fun DayMenuButton(date: LocalDate, hasEntries: Boolean, onShowDay: (LocalDate) -> Unit, onSavedMeals: () -> Unit) {
    val vm = repeatMealsViewModel()
    var menu by remember { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.repeat_day_options))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (hasEntries) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.repeat_copy_day)) },
                    leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                    onClick = {
                        menu = false
                        copying = true
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.saved_meals_title)) },
                leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
                onClick = {
                    menu = false
                    onSavedMeals()
                },
            )
        }
    }
    if (copying) {
        CopyDialog(
            title = stringResource(R.string.repeat_copy_day_title),
            text = stringResource(R.string.repeat_copy_day_text, Fmt.weekdayDayMonth(date)),
            initialMeal = null,
            onConfirm = { to, _ ->
                copying = false
                vm.copyDay(date, to)
                onShowDay(to)
            },
            onDismiss = { copying = false },
        )
    }
}

/** Where a copy goes: a day (today by default, never after today) and, for one meal, a meal (the same by default). */
@Composable
private fun CopyDialog(title: String, text: String?, initialMeal: Meal?, onConfirm: (LocalDate, Meal?) -> Unit, onDismiss: () -> Unit) {
    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    val dayText = Fmt.relativeDay(day, LocalDate.now()).replaceFirstChar { it.titlecase(Fmt.locale) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(stringResource(R.string.repeat_to_day), style = MaterialTheme.typography.labelLarge)
                val dayDescription = stringResource(R.string.repeat_change_day, dayText)
                OutlinedButton(
                    onClick = { pickDay = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = dayDescription },
                ) { Text(dayText, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                meal?.let { m ->
                    Text(stringResource(R.string.foodlog_meal), style = MaterialTheme.typography.labelLarge)
                    MealChooser(m, onChange = { meal = it }, label = { stringResource(FoodFormat.mealRes(it)) })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(day, meal) }) { Text(stringResource(R.string.repeat_copy)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    if (pickDay) {
        DatePickerModal(initial = day, onPick = { day = minOf(it, LocalDate.now()) }, onDismiss = { pickDay = false })
    }
}

/** A meal chosen from the five (a button that opens the list); [label] is what the button says for a meal. */
@Composable
internal fun MealChooser(meal: Meal, onChange: (Meal) -> Unit, modifier: Modifier = Modifier, label: @Composable (Meal) -> String) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(label(meal), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (m in Meal.entries) {
                DropdownMenuItem(
                    text = { Text(stringResource(FoodFormat.mealRes(m))) },
                    onClick = {
                        open = false
                        onChange(m)
                    },
                )
            }
        }
    }
}

/** The name of a new saved meal, prefilled ([initialName]: the meal's name), validated as typed. */
@Composable
internal fun SaveMealDialog(initialName: String, tooManyFoods: Boolean, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    val valid = MealCopy.validName(name)
    val save = { if (valid != null && !tooManyFoods) onSave(valid) }
    InputDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repeat_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.repeat_save_text), style = MaterialTheme.typography.bodyMedium)
                SavedMealNameField(name, onChange = { name = it }, onDone = { save() })
                if (tooManyFoods) {
                    Text(stringResource(R.string.repeat_too_many_foods, SavedMeal.MAX_ITEMS), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { save() }, enabled = valid != null && !tooManyFoods) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A saved meal's name: an error under the field while it is empty or too long. */
@Composable
internal fun SavedMealNameField(name: String, onChange: (String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val error = MealCopy.validName(name) == null
    OutlinedTextField(
        value = name,
        // A little room past the limit, so the error shows instead of the text being cut silently.
        onValueChange = { onChange(SavedMeal.cut(it, SavedMeal.MAX_NAME + 10)) },
        singleLine = true,
        label = { Text(stringResource(R.string.repeat_name_label)) },
        isError = error,
        supportingText = if (error) {
            { Text(stringResource(R.string.repeat_name_error, SavedMeal.MAX_NAME)) }
        } else {
            null
        },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth(),
    )
}

/** [query] matches a saved meal's name: accents and case ignored, every word found. */
internal fun savedMealMatches(name: String, query: String): Boolean {
    val words = fold(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val n = fold(name)
    return words.all { it in n }
}

/** As every search reads text ([SearchFolding.plain]): no optional accents, lower case, ı as i, Hindi vowels kept. */
private fun fold(s: String): String = SearchFolding.plain(s)

/**
 * The saved meals where food is added (the add sheet, the search): each adds all its foods to [date]'s
 * meal chosen here (the time of day's meal by default) in one tap, with one "Undo". [query] filters them
 * by name, [limit] keeps the add sheet short (the rest are in the search and on their page); nothing
 * shows when no saved meal matches.
 */
@Composable
fun SavedMealsAddBlock(date: LocalDate, query: String, onAdded: () -> Unit, onManage: () -> Unit, modifier: Modifier = Modifier, limit: Int = Int.MAX_VALUE) {
    val vm = repeatMealsViewModel()
    val saved by vm.savedMeals.collectAsStateWithLifecycle()
    val shown = remember(saved, query, limit) { saved.filter { savedMealMatches(it.name, query) }.take(limit) }
    if (shown.isEmpty()) return
    var meal by rememberSaveable { mutableStateOf(vm.defaultMeal()) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.saved_meals_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            val manageDescription = stringResource(R.string.saved_meals_manage_desc)
            TextButton(onClick = onManage, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = manageDescription }) {
                Text(stringResource(R.string.saved_meals_manage))
            }
        }
        MealChooser(meal, onChange = { meal = it }, modifier = Modifier.padding(horizontal = 16.dp)) { stringResource(R.string.saved_meals_add_to, stringResource(FoodFormat.mealRes(it))) }
        Spacer(Modifier.height(4.dp))
        shown.forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
            val total = remember(m) { Nutrients.sum(m.items.map { it.nutrients }) }
            ListItem(
                headlineContent = { Text(m.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(repeatPreview(m.items.size, total), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)) },
                leadingContent = { Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClickLabel = stringResource(R.string.repeat_add), role = Role.Button) {
                    vm.addSaved(m.id, date, meal)
                    onAdded()
                },
            )
        }
    }
}

/** The saved meals the add sheet shows (all of them are in the search). */
internal const val SHEET_SAVED_MEALS = 3
