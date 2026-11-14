package com.enjoyyourtime.globalfitness.ui.food

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.enjoyyourtime.globalfitness.AppContainer
import com.enjoyyourtime.globalfitness.GlobalFitnessApp
import com.enjoyyourtime.globalfitness.food.domain.WaterMath
import com.enjoyyourtime.globalfitness.food.model.WaterEntry
import com.enjoyyourtime.globalfitness.health.HcAvailability
import com.enjoyyourtime.globalfitness.health.HealthPermissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** A drink just added or deleted, while its "Undo" is offered. */
data class WaterUndo(val entry: WaterEntry, val added: Boolean)

/**
 * The water log for Comida's card and Hoy's (activity-scoped, like [FoodViewModel]): one-tap drinks,
 * an amount typed by hand, deleting a drink, the daily goal, "Undo" of each add and delete, and the
 * hydration permission asked in context once. A write food.db refuses is told by the food log's
 * snackbar ([com.enjoyyourtime.globalfitness.food.FoodModule.writeFailed]).
 */
class WaterViewModel(private val container: AppContainer) : ViewModel() {
    private val food = container.food
    private val repository = food.repository
    private val settings = food.settings

    val water: StateFlow<List<WaterEntry>> = repository.water
    val goalMl: StateFlow<Int> = settings.waterGoalMl
    val customMl: StateFlow<Int?> = settings.waterCustomMl
    val used: StateFlow<Boolean> = settings.waterUsed

    /** The food log holds a drink (also one restored from the cloud or logged on another phone). */
    val hasWater: StateFlow<Boolean> = repository.water.map { it.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, repository.water.value.isNotEmpty())

    private suspend fun <T> writing(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not save to the water log", e)
        food.reportWriteFailed()
        null
    }

    /**
     * Adds a drink of [ml] to [day]: now when the screen [followsToday] (or [day] is today), the same time
     * of day for a past day the user chose; "Undo" for [undoMillis].
     */
    fun add(ml: Int, day: LocalDate, followsToday: Boolean, undoMillis: Long = FoodViewModel.UNDO_MS) {
        if (ml !in WaterMath.DRINK_RANGE) return
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val at = WaterMath.drunkAtFor(day, System.currentTimeMillis(), zone, followsToday)
            val entry = writing { repository.addWater(ml, at, WaterMath.offsetSeconds(at, zone)) } ?: return@launch
            settings.markWaterUsed()
            offerUndo(WaterUndo(entry, added = true), undoMillis)
            maybeAskHealthPermission()
        }
    }

    /** "Other amount": the amount is remembered for next time, then added like a glass. */
    fun addCustom(ml: Int, day: LocalDate, followsToday: Boolean, undoMillis: Long = FoodViewModel.UNDO_MS) {
        if (ml !in WaterMath.DRINK_RANGE) return
        settings.setWaterCustom(ml)
        add(ml, day, followsToday, undoMillis)
    }

    fun delete(id: String, undoMillis: Long = FoodViewModel.UNDO_MS) {
        viewModelScope.launch {
            val gone = writing { repository.deleteWater(id) } ?: return@launch
            offerUndo(WaterUndo(gone, added = false), undoMillis)
        }
    }

    fun setGoal(ml: Int) = settings.setWaterGoal(ml)

    // ---- undo ----------------------------------------------------------------------------------

    private val _undo = MutableStateFlow<WaterUndo?>(null)

    /** The change whose "Undo" is offered now (the snackbar only shows it: the timing is here). */
    val undo: StateFlow<WaterUndo?> = _undo.asStateFlow()

    private var undoJob: Job? = null

    private fun offerUndo(u: WaterUndo, undoMillis: Long) {
        _undo.value = u
        undoJob?.cancel()
        undoJob = viewModelScope.launch {
            delay(undoMillis)
            confirm(u)
        }
    }

    /** "Undo" of [u]: an added drink is deleted again, a deleted one comes back. */
    fun undo(u: WaterUndo) {
        confirm(u)
        viewModelScope.launch {
            if (u.added) {
                writing { repository.deleteWater(u.entry.id) }
            } else if (repository.waterEntry(u.entry.id) == null) {
                writing { repository.restoreWater(u.entry) }
            }
        }
    }

    /** "Undo" was not taken (dismissed, or its time is up). */
    fun confirm(u: WaterUndo) {
        if (_undo.value != u) return
        _undo.value = null
        undoJob?.cancel()
        undoJob = null
    }

    // ---- Health Connect ------------------------------------------------------------------------

    private val _askHealth = MutableStateFlow(false)

    /** Ask for the hydration permission now (once, after the first drink saved while Health Connect is set up). */
    val askHealthPermission: StateFlow<Boolean> = _askHealth.asStateFlow()

    private fun maybeAskHealthPermission() {
        val gateway = container.health.gateway
        val granted = gateway.granted.value
        val setUp = gateway.availability.value == HcAvailability.AVAILABLE && granted.isNotEmpty()
        if (!setUp || HealthPermissions.canExportWater(granted) || settings.waterHealthPermissionAsked.value || settings.waterHealthExportChoice.value == false) return
        settings.markWaterHealthPermissionAsked()
        _askHealth.value = true
    }

    fun onHealthPermissionAsked() {
        _askHealth.value = false
    }

    fun onHealthPermissionResult() {
        viewModelScope.launch(Dispatchers.IO) { container.health.gateway.refresh() }
    }

    val healthPermissionContract = container.health.gateway.permissionContract()

    companion object {
        private const val TAG = "WaterViewModel"

        val Factory = viewModelFactory {
            initializer { WaterViewModel((this[APPLICATION_KEY] as GlobalFitnessApp).container) }
        }
    }
}
