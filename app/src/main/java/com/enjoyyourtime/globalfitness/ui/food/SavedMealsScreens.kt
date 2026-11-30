package com.enjoyyourtime.globalfitness.ui.food

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.food.domain.MealCopy
import com.enjoyyourtime.globalfitness.food.model.Nutrients
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.components.ConfirmDialog
import com.enjoyyourtime.globalfitness.ui.components.InputDialog
import com.enjoyyourtime.globalfitness.ui.components.PageWidth
import com.enjoyyourtime.globalfitness.ui.components.pageContentWidth
import com.enjoyyourtime.globalfitness.ui.theme.TabularNumbers

/** The saved meals: each opens its page; a new one is made here. */
@Composable
fun SavedMealsScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    val vm = repeatMealsViewModel()
    val saved by vm.savedMeals.collectAsStateWithLifecycle()
    val full = saved.size >= SavedMeal.MAX_MEALS
    FoodSubPage(title = stringResource(R.string.saved_meals_title), onBack = onBack) { padding ->
        PageWidth(Modifier.padding(padding), min = 0.dp) { margin ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = margin, end = margin, bottom = 24.dp)) {
                if (saved.isEmpty()) {
                    item(key = "empty") { FoodSupporting(stringResource(R.string.saved_meals_empty), Modifier.padding(16.dp)) }
                }
                items(saved, key = { it.id }) { m ->
                    val total = remember(m) { Nutrients.sum(m.items.map { it.nutrients }) }
                    ListItem(
                        headlineContent = { Text(m.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(repeatPreview(m.items.size, total), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)) },
                        leadingContent = { Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.foodlog_edit_entry), role = Role.Button) {
                            vm.edit(m.id)
                            onOpen(FoodRoutes.SAVED_MEAL)
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
                }
                item(key = "new") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (full) FoodSupporting(stringResource(R.string.repeat_too_many, SavedMeal.MAX_MEALS))
                        OutlinedButton(
                            onClick = {
                                vm.edit(null)
                                onOpen(FoodRoutes.SAVED_MEAL)
                            },
                            enabled = !full,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text(stringResource(R.string.saved_meals_new), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * One saved meal (or a new one): its name, its foods (each amount can be changed, each food removed),
 * more foods from the search; saved with "Save", deleted after a confirmation.
 */
@Composable
fun SavedMealScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    val vm = repeatMealsViewModel()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val d = draft
    if (d == null) {
        // Saved, deleted or closed (or a page restored without its draft): back to the list, once.
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var amountOf by rememberSaveable(d.serial) { mutableStateOf<Int?>(null) }
    val nameValid = MealCopy.validName(d.name) != null
    val canSave = nameValid && d.items.isNotEmpty() && !d.saving
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    // The draft goes and the page follows (above); while it is being saved it stays.
    val close = { vm.closeDraft() }
    // Leaving with changes asks first (as the routine editor does).
    val leave = { if (d.changed && !d.saving) askDiscard = true else close() }
    BackHandler(enabled = d.changed && !d.saving) { askDiscard = true }
    FoodSubPage(
        title = stringResource(if (d.id == null) R.string.saved_meals_new else R.string.saved_meal_title),
        onBack = leave,
        actions = {
            if (d.id != null) {
                IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.saved_meal_delete)) }
            }
        },
        bottomBar = {
            Button(
                onClick = { vm.saveDraft() },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.action_save)) }
        },
    ) { padding ->
        PageWidth(Modifier.padding(padding).imePadding(), min = 0.dp) { margin ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = margin, end = margin, bottom = 24.dp)) {
                item(key = "name") {
                    SavedMealNameField(d.name, onChange = vm::setDraftName, onDone = {}, modifier = Modifier.padding(16.dp))
                }
                item(key = "foods") {
                    Text(
                        stringResource(R.string.saved_meal_foods),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                    )
                }
                if (d.items.isEmpty()) {
                    item(key = "none") { FoodSupporting(stringResource(R.string.saved_meal_no_foods), Modifier.padding(horizontal = 16.dp)) }
                }
                itemsIndexed(d.items) { i, item ->
                    SavedItemRow(item, onAmount = { amountOf = i }, onRemove = { vm.removeDraftItem(i) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
                }
                item(key = "add") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val full = d.items.size >= SavedMeal.MAX_ITEMS
                        if (full) FoodSupporting(stringResource(R.string.repeat_too_many_foods, SavedMeal.MAX_ITEMS))
                        OutlinedButton(
                            onClick = { onOpen(FoodRoutes.SAVED_MEAL_PICK) },
                            enabled = !full,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Text(stringResource(R.string.saved_meal_add_food), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }
    amountOf?.let { i ->
        val item = d.items.getOrNull(i)
        if (item == null) {
            amountOf = null
        } else {
            AmountDialog(item, onConfirm = { amount -> if (vm.setDraftAmount(i, amount)) amountOf = null }, onDismiss = { amountOf = null })
        }
    }
    if (deleting && d.id != null) {
        ConfirmDialog(
            title = stringResource(R.string.saved_meal_delete_title, d.name.trim()),
            text = stringResource(R.string.saved_meal_delete_text),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                deleting = false
                vm.deleteSaved(d.id)
            },
            onDismiss = { deleting = false },
        )
    }
    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text(stringResource(R.string.training_discard_changes)) },
            confirmButton = {
                TextButton(onClick = {
                    askDiscard = false
                    close()
                }) { Text(stringResource(R.string.training_discard), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun SavedItemRow(item: SavedMealItem, onAmount: () -> Unit, onRemove: () -> Unit) {
    val amount = FoodFormat.quantity(item.amount, item.unit)
    ListItem(
        headlineContent = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val kcal = item.nutrients.kcal?.let { stringResource(R.string.value_kcal, FoodFormat.kcal(it)) } ?: "—"
            Text(stringResource(R.string.foodlog_portion_chip, amount, kcal), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
        },
        leadingContent = { MealThumbnail(null, 40.dp, customFoodId = item.customFoodId) },
        trailingContent = {
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.saved_meal_remove_food, item.name)) }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.saved_meal_change_amount, item.name), role = Role.Button, onClick = onAmount),
    )
}

/** A new amount for one food of the saved meal (its values follow in proportion), read in the user's locale. */
@Composable
private fun AmountDialog(item: SavedMealItem, onConfirm: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(FoodFormat.count(item.amount)) }
    val parsed = MealCopy.validAmount(Fmt.parseDecimal(text))
    val showError = text.isNotBlank() && parsed == null
    val confirm = { parsed?.let(onConfirm) }
    InputDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.saved_meal_amount_title, item.name)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(7) },
                singleLine = true,
                label = { Text(stringResource(R.string.saved_meal_amount_label)) },
                suffix = { Text(stringResource(if (item.unit == com.enjoyyourtime.globalfitness.food.model.FoodUnit.ML) R.string.unit_ml else R.string.unit_g)) },
                isError = showError,
                supportingText = if (showError) {
                    { Text(stringResource(R.string.saved_meal_amount_error, Fmt.count(MealCopy.MAX_AMOUNT.toLong()))) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { confirm() }, enabled = parsed != null) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** The search to add a food to the saved meal being made: one tap adds it at its usual portion and goes back. */
@Composable
fun SavedMealPickScreen(onBack: () -> Unit) {
    val food = foodViewModel()
    val vm = repeatMealsViewModel()
    val query by food.query.collectAsStateWithLifecycle()
    val results by food.results.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        food.ensureCatalog()
        food.setQuery("")
    }
    FoodSubPage(title = stringResource(R.string.saved_meal_pick_title), onBack = onBack) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = food::setQuery,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.foodlog_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { food.setQuery("") }) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.foodlog_search_clear)) }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // The list already shows the results as they are typed: the search key only puts the keyboard away.
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier.pageContentWidth().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            PageWidth(Modifier.weight(1f), min = 0.dp) { margin ->
                LazyColumn(contentPadding = PaddingValues(start = margin, end = margin, bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                    if (query.isNotBlank() && results.isEmpty()) {
                        item(key = "none") { FoodSupporting(stringResource(R.string.foodlog_search_none, query.trim()), Modifier.padding(16.dp)) }
                    }
                    items(results, key = { it.ref.toString() }) { item ->
                        val kcal = item.per100.kcal?.let { stringResource(FoodFormat.kcalPer100Res(item.unit), FoodFormat.kcal(it)) } ?: "—"
                        ListItem(
                            headlineContent = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(listOfNotNull(item.brand, kcal).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingContent = { MealThumbnail(null, 48.dp, customFoodId = item.customFoodId) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.repeat_add), role = Role.Button) {
                                vm.addDraftFood(item)
                                onBack()
                            },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHighest)
                    }
                }
            }
        }
    }
}
