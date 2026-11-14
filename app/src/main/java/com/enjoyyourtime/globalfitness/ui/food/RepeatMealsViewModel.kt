package com.enjoyyourtime.globalfitness.ui.food

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.enjoyyourtime.globalfitness.AppContainer
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import com.enjoyyourtime.globalfitness.food.domain.FoodDrafts
import com.enjoyyourtime.globalfitness.food.domain.FoodMath
import com.enjoyyourtime.globalfitness.food.domain.MealCopy
import com.enjoyyourtime.globalfitness.food.model.FoodEntry
import com.enjoyyourtime.globalfitness.food.model.FoodItem
import com.enjoyyourtime.globalfitness.food.model.Meal
import com.enjoyyourtime.globalfitness.food.model.SavedMeal
import com.enjoyyourtime.globalfitness.food.model.SavedMealItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** What the snackbar tells after a repeat; [added] can be taken back with one "Undo". */
sealed interface RepeatNotice {
    /** Foods added to one meal (a meal copied, the previous day's meal repeated, a saved meal). */
    data class AddedToMeal(val added: List<FoodEntry>, val meal: Meal, val date: LocalDate) : RepeatNotice

    /** A whole day copied to [date]. */
    data class CopiedDay(val added: List<FoodEntry>, val date: LocalDate) : RepeatNotice

    data class Saved(val name: String) : RepeatNotice

    /** The limit of saved meals is reached: nothing was saved. */
    data object TooMany : RepeatNotice

    /** The saved meal being changed was deleted meanwhile (by a sync from another phone): nothing was saved. */
    data object Gone : RepeatNotice
}

/**
 * A saved meal being made or changed on its page ([id] null: a new one). [openedName] and
 * [openedItems] are the name and foods it opened with: leaving with [changed] ones asks first.
 */
data class SavedMealDraft(
    val id: String?,
    val name: String,
    val items: List<SavedMealItem>,
    val serial: Long,
    val saving: Boolean = false,
    val openedName: String = name,
    val openedItems: List<SavedMealItem> = items,
) {
    /**
     * Whether what the user edits differs from what the page opened with: the name as it is saved
     * (trimmed), and which foods there are with which amounts. Values derived from an amount (its
     * nutrients, portions and ingredients, scaled in doubles) are left out: an amount changed and set
     * back is no change.
     */
    val changed: Boolean
        get() = name.trim() != openedName.trim() || items.map { it.editedPart() } != openedItems.map { it.editedPart() }

    companion object {
        /**
         * The page's draft ([current]) once the save of [sent] ended: gone when it was [stored] or the saved
         * meal no longer exists ([gone]); after a failed write it stays as it was, ready to save again. A
         * draft opened since (another serial) is never touched.
         */
        fun afterSave(current: SavedMealDraft?, sent: SavedMealDraft, stored: Boolean, gone: Boolean): SavedMealDraft? = when {
            current == null || current.serial != sent.serial -> current
            stored || gone -> null
            else -> current.copy(saving = false)
        }
    }
}

/** What the saved meal's page lets the user change in one food: which food it is and its amount. */
private fun SavedMealItem.editedPart(): List<Any?> = listOf(foodId, customFoodId, name, amount, unit, portionKey)

/**
 * Repeating meals (activity-scoped, like [FoodViewModel]): a meal or a whole day copied to another
 * day, the previous day's meal repeated in one tap, saved meals made, changed, deleted and added in one
 * tap. Every action that adds several entries is one write and has one "Undo" (for the time the
 * snackbar offers it). A write food.db refuses is told by the food log's snackbar.
 */
class RepeatMealsViewModel(private val container: AppContainer) : ViewModel() {
    private val food = container.food
    private val repository = food.repository
    private val settings = food.settings

    val entries: StateFlow<List<FoodEntry>> = repository.entries
    val savedMeals: StateFlow<List<SavedMeal>> = repository.savedMeals

    private suspend fun <T> writing(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not save to the food log", e)
        food.reportWriteFailed()
        null
    }

    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** The meal a food added now goes to by default (as the confirm screen chooses it). */
    fun defaultMeal(): Meal = FoodMath.mealFor(LocalTime.now(zone))

    // ---- copies --------------------------------------------------------------------------------

    /** One write per action at a time: a second tap while the first is saved does nothing. */
    private val flights = SingleFlight(container.appScope)

    /** Copies [meal] of [from] into [toMeal] of [to]. */
    fun copyMeal(from: LocalDate, meal: Meal, to: LocalDate, toMeal: Meal) {
        add("meal:$from:${meal.code}:$to:${toMeal.code}", { MealCopy.copies(MealCopy.mealOn(entries.value, from, meal), to, toMeal, zone, it) }) {
            RepeatNotice.AddedToMeal(it, toMeal, to)
        }
    }

    /** "Same as yesterday": [meal] of the day before [date] into the same meal of [date]. */
    fun repeatPrevious(date: LocalDate, meal: Meal) = copyMeal(date.minusDays(1), meal, date, meal)

    /** Copies every meal of [from] into the same meals of [to]. */
    fun copyDay(from: LocalDate, to: LocalDate) {
        add("day:$from:$to", { MealCopy.copies(MealCopy.dayOn(entries.value, from), to, null, zone, it) }) { RepeatNotice.CopiedDay(it, to) }
    }

    /** Adds every food of the saved meal [id] to [meal] of [date]. */
    fun addSaved(id: String, date: LocalDate, meal: Meal) {
        val saved = repository.savedMeal(id) ?: return
        add("saved:$id:$date:${meal.code}", { MealCopy.entriesOf(saved, date, meal, zone, it) }) { RepeatNotice.AddedToMeal(it, meal, date) }
    }

    /**
     * Saves the entries [drafts] makes (given now) in one write, on the app's scope (saved whole even if the
     * page goes away), unless the same action ([key]) is still being saved.
     */
    private fun add(key: String, drafts: (Long) -> List<FoodEntry>, notice: (List<FoodEntry>) -> RepeatNotice) {
        flights.launch(key) {
            val added = writing { repository.addEntries(drafts(System.currentTimeMillis())) } ?: return@launch
            if (added.isEmpty()) return@launch
            // One accomplishment per copy, "same as yesterday" or saved meal added (not per entry).
            container.accomplishments.record()
            settings.markUsed()
            offer(notice(added))
        }
    }

    // ---- saved meals ---------------------------------------------------------------------------

    /** Saves [meal] of [date] under [name] (at most [SavedMeal.MAX_ITEMS] foods: the screen says so before). */
    fun saveMeal(name: String, date: LocalDate, meal: Meal) {
        val valid = MealCopy.validName(name) ?: return
        val items = MealCopy.mealOn(entries.value, date, meal).map(MealCopy::itemOf)
        if (items.isEmpty() || items.size > SavedMeal.MAX_ITEMS) return
        if (tooMany()) return
        flights.launch("save:$date:${meal.code}") {
            val saved = writing { repository.addSavedMeal(valid, items) } ?: return@launch
            offer(RepeatNotice.Saved(saved.name))
        }
    }

    private fun tooMany(): Boolean {
        if (savedMeals.value.size < SavedMeal.MAX_MEALS) return false
        offer(RepeatNotice.TooMany)
        return true
    }

    fun deleteSaved(id: String) {
        _draft.update { d -> if (d?.id == id) null else d }
        container.appScope.launch { writing { repository.deleteSavedMeal(id) } }
    }

    // ---- the saved meal's page -----------------------------------------------------------------

    private val _draft = MutableStateFlow<SavedMealDraft?>(null)

    /** The saved meal on its page; null once saved, deleted or closed (the page then goes back). */
    val draft: StateFlow<SavedMealDraft?> = _draft.asStateFlow()

    private var serial = 0L

    /** Opens the saved meal [id] (null: a new, empty one) on its page. */
    fun edit(id: String?) {
        val saved = id?.let(repository::savedMeal)
        _draft.value = SavedMealDraft(saved?.id, saved?.name.orEmpty(), saved?.items.orEmpty(), ++serial)
    }

    /** The name as typed: never cut here (the field says when it is too long). */
    fun setDraftName(name: String) = _draft.update { it?.copy(name = name) }

    fun removeDraftItem(index: Int) = _draft.update { d -> d?.copy(items = d.items.filterIndexed { i, _ -> i != index }) }

    /** A new amount for item [index]; false when the amount is refused (nothing changes). */
    fun setDraftAmount(index: Int, amount: Double): Boolean {
        val d = _draft.value ?: return false
        val item = d.items.getOrNull(index) ?: return false
        val scaled = MealCopy.scaled(item, amount) ?: return false
        _draft.value = d.copy(items = d.items.mapIndexed { i, it -> if (i == index) scaled else it })
        return true
    }

    /** A food chosen in the search goes into the draft at its usual portion (its amount can be changed there). */
    fun addDraftFood(item: FoodItem) {
        val d = _draft.value ?: return
        if (d.items.size >= SavedMeal.MAX_ITEMS) return
        val food = MealCopy.itemOfFood(item, FoodDrafts.startAmount(item, recall = null, estimate = null)) ?: return
        _draft.value = d.copy(items = d.items + food)
    }

    /**
     * Saves the draft (a new saved meal or the changed one): false when its name or foods are not valid.
     * The draft goes only once the write succeeded (after a failure it stays on its page, as it was), or
     * when the saved meal it changes no longer exists ([RepeatNotice.Gone] says so: the page closes).
     */
    fun saveDraft(): Boolean {
        val d = _draft.value ?: return false
        if (d.saving) return false
        val name = MealCopy.validName(d.name) ?: return false
        if (d.items.isEmpty() || d.items.size > SavedMeal.MAX_ITEMS) return false
        if (d.id == null && tooMany()) return false
        _draft.value = d.copy(saving = true)
        container.appScope.launch {
            var gone = false
            val saved = writing {
                if (d.id == null) {
                    repository.addSavedMeal(name, d.items)
                } else {
                    repository.updateSavedMeal(d.id) { it.copy(name = name, items = d.items) }.also { gone = it == null }
                }
            }
            _draft.update { cur -> SavedMealDraft.afterSave(cur, d, stored = saved != null, gone = gone) }
            if (saved != null && d.id == null) offer(RepeatNotice.Saved(saved.name))
            if (gone) offer(RepeatNotice.Gone)
        }
        return true
    }

    fun closeDraft() {
        _draft.update { d -> if (d?.saving == true) d else null }
    }

    // ---- undo ----------------------------------------------------------------------------------

    private val _notice = MutableStateFlow<RepeatNotice?>(null)

    /** What the snackbar shows (or is waiting to show); its "Undo" lasts from when it shows ([shown]). */
    val notice: StateFlow<RepeatNotice?> = _notice.asStateFlow()

    private var noticeJob: Job? = null

    private fun offer(n: RepeatNotice) {
        noticeJob?.cancel()
        noticeJob = null
        _notice.value = n
    }

    /**
     * The snackbar of [n] shows now (it waited for any other snackbar, an "Undo" of someone else's
     * included): its "Undo" is offered for [undoMillis] from here.
     */
    fun shown(n: RepeatNotice, undoMillis: Long) {
        if (_notice.value != n) return
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(undoMillis)
            dismiss(n)
        }
    }

    /** "Undo": everything that one repeat added is deleted again (one write). */
    fun undo(n: RepeatNotice) {
        dismiss(n)
        val ids = when (n) {
            is RepeatNotice.AddedToMeal -> n.added.map { it.id }
            is RepeatNotice.CopiedDay -> n.added.map { it.id }
            else -> return
        }
        container.appScope.launch { writing { repository.deleteEntries(ids) } }
    }

    /** The snackbar went away (dismissed, or its time is up). */
    fun dismiss(n: RepeatNotice) {
        if (_notice.value != n) return
        _notice.value = null
        noticeJob?.cancel()
        noticeJob = null
    }

    companion object {
        private const val TAG = "RepeatMeals"

        val Factory = viewModelFactory {
            initializer { RepeatMealsViewModel((this[APPLICATION_KEY] as GlobalFitnessApp).container) }
        }
    }
}
