package com.enjoyyourtime.globalfitness.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import com.enjoyyourtime.globalfitness.training.data.TrainingSettings
import com.enjoyyourtime.globalfitness.training.model.LoadUnit
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The units body weights and heights are shown in. A display preference kept like the training-load
 * unit: SharedPreferences ("settings", in the Android backup with the app's other preferences; the
 * cloud backup carries no settings). Nothing stored changes with it.
 *
 * Imperial is only ever chosen by the user in a form they saw. An install that already has a profile
 * when this version first runs stays metric, and so does a profile that arrives without the profile
 * form (a cloud restore in the onboarding, an Android backup without the setting). A fresh install
 * suggests [suggestion] in the onboarding's profile form; if the user keeps imperial there, the
 * training-load unit was never set and the training module's default for the same device locale is
 * pounds, the loads are stored as pounds too. From then on the two are independent.
 */
class BodyUnitsStore(
    private val prefs: SharedPreferences,
    /**
     * The device's own locale (`Resources.getSystem()`: its region and the user's measurement-system
     * preference), never the app's language, which can be a plain "en" on a Spanish phone.
     */
    private val deviceLocale: () -> Locale,
    /** Whether ICU gives [Locale] the US measurement system. */
    private val usMeasurementSystem: (Locale) -> Boolean,
    /** Whether the user (or a restored backup) has ever set the training-load unit. */
    private val loadUnitChosen: () -> Boolean,
    private val setLoadUnitPounds: () -> Unit,
) {
    /** What a fresh install suggests on this device. */
    fun suggestion(): BodyUnits = BodyUnits.suggestion(deviceLocale(), usMeasurementSystem)

    /** Whether the training module's default for this device's locale is pounds. */
    private fun loadsDefaultToPounds(): Boolean = TrainingSettings.defaultUnit(deviceLocale()) == LoadUnit.LB

    /**
     * The units a new profile's form starts with: the stored choice, else this device's suggestion,
     * computed now, so the onboarding's form never depends on when the data finished loading.
     */
    fun forNewProfile(): BodyUnits = BodyUnits.fromCode(prefs.getString(KEY_UNITS, null)) ?: suggestion()

    private val _units = MutableStateFlow(BodyUnits.fromCode(prefs.getString(KEY_UNITS, null)) ?: BodyUnits.METRIC)

    /** The units shown; metric until the data is loaded on a fresh install. */
    val units: StateFlow<BodyUnits> = _units.asStateFlow()

    /** A profile was there when the data was loaded (an existing install). */
    private var profileAtLoad = false

    /** The profile's data is loaded; [profileExists]: a profile was already there. */
    @Synchronized
    fun onLoaded(profileExists: Boolean) {
        profileAtLoad = profileExists
        if (prefs.contains(KEY_UNITS)) return
        if (profileExists) store(BodyUnits.METRIC) else _units.value = suggestion()
    }

    /**
     * A profile now exists. Created through the onboarding's form, the choice is already stored; one that
     * arrived any other way (restored from the cloud) is an existing user's: metric, the loads untouched.
     */
    @Synchronized
    fun onProfileExists() {
        if (!prefs.contains(KEY_UNITS)) store(BodyUnits.METRIC)
    }

    /**
     * The user's choice in the profile form (onboarding or Perfil). With nothing stored yet and no profile
     * at load it is a fresh install's onboarding form, whenever the load itself finished.
     */
    @Synchronized
    fun choose(units: BodyUnits) {
        val fresh = !prefs.contains(KEY_UNITS) && !profileAtLoad
        store(units)
        if (fresh && units == BodyUnits.IMPERIAL && !loadUnitChosen() && loadsDefaultToPounds()) setLoadUnitPounds()
    }

    private fun store(units: BodyUnits) {
        _units.value = units
        prefs.edit { putString(KEY_UNITS, units.code) }
    }

    companion object {
        const val PREFS = "settings"
        const val KEY_UNITS = "body_units"
    }
}
