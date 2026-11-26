package com.enjoyyourtime.globalfitness.food.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.enjoyyourtime.globalfitness.food.domain.GoalAim
import com.enjoyyourtime.globalfitness.food.domain.GoalMode
import com.enjoyyourtime.globalfitness.food.domain.ManualGoal
import com.enjoyyourtime.globalfitness.food.domain.WaterMath
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The daily goal as the user set it (see [com.enjoyyourtime.globalfitness.food.domain.NutritionGoals]). */
data class GoalSettings(
    val mode: GoalMode = GoalMode.AUTO,
    val aim: GoalAim = GoalAim.MAINTAIN,
    /** Manual mode: the user's numbers (kcal required, macros optional). */
    val manual: ManualGoal? = null,
    /** Weight typed in the goal sheet while there is no weighing yet. */
    val weightKg: Double? = null,
)

/**
 * Preferences of the food log (own SharedPreferences file, part of Android's backup like "training").
 * The file is opened and read on [io] when the app starts (never on the main thread): until then the
 * flows hold the defaults, and a value set meanwhile wins over the one read.
 */
class FoodSettings(prefs: () -> SharedPreferences, scope: CoroutineScope, io: CoroutineDispatcher = Dispatchers.IO) {
    constructor(context: Context, scope: CoroutineScope) : this({ context.getSharedPreferences("food", Context.MODE_PRIVATE) }, scope)

    private val prefs: SharedPreferences by lazy(prefs)

    private val defaultGoal = GoalSettings()
    private val _goal = MutableStateFlow(defaultGoal)
    val goal: StateFlow<GoalSettings> = _goal.asStateFlow()

    private val _goalSet = MutableStateFlow(false)

    /** The user opened the goal sheet and saved it at least once (Hoy then shows the food card). */
    val goalSet: StateFlow<Boolean> = _goalSet.asStateFlow()

    private val _used = MutableStateFlow(false)

    /** Food was logged at least once on this phone (Hoy then shows the food card). */
    val used: StateFlow<Boolean> = _used.asStateFlow()

    private val _healthExport = MutableStateFlow<Boolean?>(null)

    /** "Save meals to Health Connect": null until touched, which means on once the permission is granted. */
    val healthExportChoice: StateFlow<Boolean?> = _healthExport.asStateFlow()

    private val _hcAsked = MutableStateFlow(false)

    /** The nutrition permission was asked in context once (after the first meal saved). */
    val healthPermissionAsked: StateFlow<Boolean> = _hcAsked.asStateFlow()

    private val _waterGoal = MutableStateFlow(WaterMath.DEFAULT_GOAL_ML)

    /** The daily water goal in millilitres ([WaterMath.GOAL_RANGE]). */
    val waterGoalMl: StateFlow<Int> = _waterGoal.asStateFlow()

    private val _waterCustom = MutableStateFlow<Int?>(null)

    /** The amount last added with "Other amount", offered again next time; null before the first. */
    val waterCustomMl: StateFlow<Int?> = _waterCustom.asStateFlow()

    private val _waterUsed = MutableStateFlow(false)

    /** Water was logged at least once on this phone (Hoy then shows the water card). */
    val waterUsed: StateFlow<Boolean> = _waterUsed.asStateFlow()

    private val _waterHealthExport = MutableStateFlow<Boolean?>(null)

    /** "Save water to Health Connect": null until touched, which means on once the permission is granted. */
    val waterHealthExportChoice: StateFlow<Boolean?> = _waterHealthExport.asStateFlow()

    private val _waterHcAsked = MutableStateFlow(false)

    /** The hydration permission was asked in context once (after the first drink saved). */
    val waterHealthPermissionAsked: StateFlow<Boolean> = _waterHcAsked.asStateFlow()

    private val _loaded = MutableStateFlow(false)

    /** The stored settings were read (until then the values are the defaults, e.g. the water goal). */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    init {
        scope.launch(io) {
            try {
                load()
            } finally {
                _loaded.value = true
            }
        }
    }

    private fun load() {
        val p = prefs
        val goal = readGoal(p)
        // compareAndSet: a value the user set while the file was being read is kept.
        _goal.compareAndSet(defaultGoal, goal)
        if (p.getBoolean(KEY_GOAL_SET, false)) _goalSet.value = true
        if (p.getBoolean(KEY_USED, false)) _used.value = true
        if (p.contains(KEY_HC_EXPORT)) _healthExport.compareAndSet(null, p.getBoolean(KEY_HC_EXPORT, true))
        if (p.getBoolean(KEY_HC_ASKED, false)) _hcAsked.value = true
        if (p.contains(KEY_WATER_GOAL)) _waterGoal.compareAndSet(WaterMath.DEFAULT_GOAL_ML, WaterMath.clampGoal(p.getInt(KEY_WATER_GOAL, WaterMath.DEFAULT_GOAL_ML)))
        if (p.contains(KEY_WATER_CUSTOM)) _waterCustom.compareAndSet(null, p.getInt(KEY_WATER_CUSTOM, 0).takeIf { it in WaterMath.DRINK_RANGE })
        if (p.getBoolean(KEY_WATER_USED, false)) _waterUsed.value = true
        if (p.contains(KEY_WATER_HC_EXPORT)) _waterHealthExport.compareAndSet(null, p.getBoolean(KEY_WATER_HC_EXPORT, true))
        if (p.getBoolean(KEY_WATER_HC_ASKED, false)) _waterHcAsked.value = true
    }

    fun setWaterGoal(ml: Int) {
        val goal = WaterMath.clampGoal(ml)
        _waterGoal.value = goal
        prefs.edit { putInt(KEY_WATER_GOAL, goal) }
    }

    fun setWaterCustom(ml: Int) {
        _waterCustom.value = ml
        prefs.edit { putInt(KEY_WATER_CUSTOM, ml) }
    }

    fun markWaterUsed() {
        if (_waterUsed.value) return
        _waterUsed.value = true
        prefs.edit { putBoolean(KEY_WATER_USED, true) }
    }

    fun setWaterHealthExport(enabled: Boolean) {
        _waterHealthExport.value = enabled
        prefs.edit { putBoolean(KEY_WATER_HC_EXPORT, enabled) }
    }

    fun markWaterHealthPermissionAsked() {
        _waterHcAsked.value = true
        prefs.edit { putBoolean(KEY_WATER_HC_ASKED, true) }
    }

    fun setGoal(goal: GoalSettings) {
        _goal.value = goal
        _goalSet.value = true
        prefs.edit {
            putString(KEY_MODE, goal.mode.code)
            putString(KEY_AIM, goal.aim.code)
            putDouble(KEY_MANUAL_KCAL, goal.manual?.kcal)
            putDouble(KEY_MANUAL_PROTEIN, goal.manual?.protein)
            putDouble(KEY_MANUAL_CARBS, goal.manual?.carbs)
            putDouble(KEY_MANUAL_FAT, goal.manual?.fat)
            putDouble(KEY_WEIGHT, goal.weightKg)
            putBoolean(KEY_GOAL_SET, true)
        }
    }

    fun markUsed() {
        if (_used.value) return
        _used.value = true
        prefs.edit { putBoolean(KEY_USED, true) }
    }

    fun setHealthExport(enabled: Boolean) {
        _healthExport.value = enabled
        prefs.edit { putBoolean(KEY_HC_EXPORT, enabled) }
    }

    fun markHealthPermissionAsked() {
        _hcAsked.value = true
        prefs.edit { putBoolean(KEY_HC_ASKED, true) }
    }

    private fun readGoal(p: SharedPreferences): GoalSettings {
        fun double(key: String): Double? = p.getString(key, null)?.toDoubleOrNull()
        val kcal = double(KEY_MANUAL_KCAL)
        return GoalSettings(
            mode = GoalMode.fromCode(p.getString(KEY_MODE, null)),
            aim = GoalAim.fromCode(p.getString(KEY_AIM, null)),
            manual = kcal?.let { ManualGoal(it, double(KEY_MANUAL_PROTEIN), double(KEY_MANUAL_CARBS), double(KEY_MANUAL_FAT)) },
            weightKg = double(KEY_WEIGHT),
        )
    }

    private fun SharedPreferences.Editor.putDouble(key: String, value: Double?) {
        if (value == null) remove(key) else putString(key, value.toString())
    }

    private companion object {
        const val KEY_MODE = "goal_mode"
        const val KEY_AIM = "goal_aim"
        const val KEY_MANUAL_KCAL = "goal_kcal"
        const val KEY_MANUAL_PROTEIN = "goal_protein"
        const val KEY_MANUAL_CARBS = "goal_carbs"
        const val KEY_MANUAL_FAT = "goal_fat"
        const val KEY_WEIGHT = "goal_weight"
        const val KEY_GOAL_SET = "goal_set"
        const val KEY_USED = "used"
        const val KEY_HC_EXPORT = "hc_export"
        const val KEY_HC_ASKED = "hc_asked"
        const val KEY_WATER_GOAL = "water_goal"
        const val KEY_WATER_CUSTOM = "water_custom"
        const val KEY_WATER_USED = "water_used"
        const val KEY_WATER_HC_EXPORT = "water_hc_export"
        const val KEY_WATER_HC_ASKED = "water_hc_asked"
    }
}
