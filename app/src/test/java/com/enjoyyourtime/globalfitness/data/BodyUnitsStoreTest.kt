package com.enjoyyourtime.globalfitness.data

import android.content.SharedPreferences
import com.enjoyyourtime.globalfitness.domain.BodyUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Locale

class BodyUnitsStoreTest {
    /** SharedPreferences kept in a map (commit and apply write at once). */
    private class MemoryPreferences(initial: Map<String, Any?> = emptyMap()) : SharedPreferences {
        val values = initial.toMutableMap()

        override fun getAll(): Map<String, *> = values.toMap()
        override fun getString(key: String, defValue: String?): String? = values[key] as String? ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = values[key] as Set<String>? ?: defValues
        override fun getInt(key: String, defValue: Int): Int = values[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long): Long = values[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = values[key] as Float? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as Boolean? ?: defValue
        override fun contains(key: String): Boolean = key in values
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val changes = mutableMapOf<String, Any?>()
            private var clear = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putStringSet(key: String, values: Set<String>?): SharedPreferences.Editor = apply { changes[key] = values }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { changes[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { changes[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { changes[key] = null }
            override fun clear(): SharedPreferences.Editor = apply { clear = true }

            override fun commit(): Boolean {
                if (clear) values.clear()
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                return true
            }

            override fun apply() {
                commit()
            }
        }
    }

    /**
     * A phone whose own locale is [device]. ICU's measurement system is not in the unit-test runtime: the
     * stand-in gives the US system to the regions ICU gives it (US, LR, MM) and records what it is asked.
     */
    private class Setup(
        val device: Locale,
        stored: String? = null,
        loadUnitSet: Boolean = false,
    ) {
        val prefs = MemoryPreferences(
            buildMap {
                if (stored != null) put(BodyUnitsStore.KEY_UNITS, stored)
                put("selected_profile_id", 7L)
            },
        )
        var loadUnitChosen = loadUnitSet
        var poundsSet = 0
        val asked = mutableListOf<Locale>()
        val store = BodyUnitsStore(
            prefs = prefs,
            deviceLocale = { device },
            usMeasurementSystem = { locale ->
                asked += locale
                locale.country in setOf("US", "LR", "MM")
            },
            loadUnitChosen = { loadUnitChosen },
            setLoadUnitPounds = {
                poundsSet++
                loadUnitChosen = true
            },
        )
    }

    private lateinit var appLanguage: Locale

    @Before
    fun keepAppLanguage() {
        appLanguage = Locale.getDefault()
    }

    @After
    fun restoreAppLanguage() {
        Locale.setDefault(appLanguage)
    }

    /** The suggestion with the app's own language set to [app] (Locale.getDefault(), as on Android 13+). */
    private fun suggestionWith(device: String, app: String): Pair<BodyUnits, Setup> {
        Locale.setDefault(Locale.forLanguageTag(app))
        val s = Setup(Locale.forLanguageTag(device))
        val units = s.store.suggestion()
        // ICU was only ever asked about the device's own locale, region included.
        assertTrue(s.asked.all { it == s.device })
        return units to s
    }

    @Test
    fun theSuggestionComesFromTheDeviceNotTheAppLanguage() {
        assertEquals(BodyUnits.METRIC, suggestionWith(device = "es-ES", app = "en").first)
        val (us, usSetup) = suggestionWith(device = "en-US", app = "es")
        assertEquals(BodyUnits.IMPERIAL, us)
        assertEquals(listOf(Locale.US), usSetup.asked)
        assertEquals(BodyUnits.METRIC, suggestionWith(device = "en-GB", app = "en-US").first)
        // The device's measurement-system preference wins.
        assertEquals(BodyUnits.METRIC, suggestionWith(device = "en-US-u-ms-metric", app = "en-US").first)
        assertEquals(BodyUnits.IMPERIAL, suggestionWith(device = "es-ES-u-ms-ussystem", app = "es-ES").first)
    }

    @Test
    fun theLoadsFollowTheTrainingDefaultOfTheDeviceLocale() {
        // An en-US phone with the app in Spanish: imperial kept in the onboarding sets the loads to pounds.
        Locale.setDefault(Locale.forLanguageTag("es-ES"))
        val us = Setup(Locale.US)
        us.store.onLoaded(profileExists = false)
        us.store.choose(BodyUnits.IMPERIAL)
        assertEquals(1, us.poundsSet)
        // A Spanish phone with the app in English (en-US): imperial picked by hand, the loads stay kilograms.
        Locale.setDefault(Locale.US)
        val spain = Setup(Locale.forLanguageTag("es-ES-u-ms-ussystem"))
        spain.store.onLoaded(profileExists = false)
        assertEquals(BodyUnits.IMPERIAL, spain.store.units.value)
        spain.store.choose(BodyUnits.IMPERIAL)
        assertEquals(0, spain.poundsSet)
    }

    @Test
    fun theOnboardingFormGetsTheSuggestionEvenBeforeTheDataIsLoaded() {
        val s = Setup(Locale.US)
        // Nothing loaded yet: the app shows metric, the new profile's form starts from the suggestion.
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        assertEquals(BodyUnits.IMPERIAL, s.store.forNewProfile())
        // Sent before the load finished, it is still a fresh install's choice.
        s.store.choose(BodyUnits.IMPERIAL)
        assertEquals(1, s.poundsSet)
        s.store.onLoaded(profileExists = false)
        assertEquals(BodyUnits.IMPERIAL, s.store.units.value)

        // A stored choice (an Android backup with the setting) is what the form starts with.
        assertEquals(BodyUnits.METRIC, Setup(Locale.US, stored = "metric").store.forNewProfile())
    }

    @Test
    fun anExistingInstallStaysMetricEvenInTheUnitedStates() {
        val s = Setup(Locale.US)
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        s.store.onLoaded(profileExists = true)
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        assertEquals("metric", s.prefs.values[BodyUnitsStore.KEY_UNITS])
        s.store.onProfileExists()
        assertEquals(0, s.poundsSet)
    }

    @Test
    fun aFreshUsInstallSuggestsImperialUntilTheOnboardingFormChooses() {
        val s = Setup(Locale.US)
        s.store.onLoaded(profileExists = false)
        assertEquals(BodyUnits.IMPERIAL, s.store.units.value)
        // Only a suggestion: nothing stored before the form is sent.
        assertNull(s.prefs.values[BodyUnitsStore.KEY_UNITS])

        s.store.choose(BodyUnits.IMPERIAL)
        assertEquals("imperial", s.prefs.values[BodyUnitsStore.KEY_UNITS])
        assertEquals(1, s.poundsSet)
        // The profile the form created changes nothing.
        s.store.onProfileExists()
        assertEquals("imperial", s.prefs.values[BodyUnitsStore.KEY_UNITS])
        assertEquals(1, s.poundsSet)
    }

    @Test
    fun aFreshMetricOrUkInstallSuggestsMetric() {
        val s = Setup(Locale.forLanguageTag("es-ES"))
        s.store.onLoaded(profileExists = false)
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        s.store.choose(BodyUnits.METRIC)
        assertEquals(0, s.poundsSet)
    }

    @Test
    fun theLoadsBecomePoundsOnlyWhereTheTrainingDefaultIsPoundsAndNeverSet() {
        // A UK user picks imperial in the onboarding: the loads keep the training module's kilograms.
        val uk = Setup(Locale.UK)
        uk.store.onLoaded(profileExists = false)
        uk.store.choose(BodyUnits.IMPERIAL)
        assertEquals("imperial", uk.prefs.values[BodyUnitsStore.KEY_UNITS])
        assertEquals(0, uk.poundsSet)

        val chosenBefore = Setup(Locale.US, loadUnitSet = true)
        chosenBefore.store.onLoaded(profileExists = false)
        chosenBefore.store.choose(BodyUnits.IMPERIAL)
        assertEquals(0, chosenBefore.poundsSet)
    }

    @Test
    fun afterwardsTheTwoSettingsAreIndependent() {
        val s = Setup(Locale.US)
        s.store.onLoaded(profileExists = false)
        s.store.choose(BodyUnits.METRIC)
        assertEquals(0, s.poundsSet)
        s.store.choose(BodyUnits.IMPERIAL)
        assertEquals(0, s.poundsSet)
    }

    @Test
    fun aProfileRestoredFromTheCloudDuringTheOnboardingIsMetricWithTheLoadsUntouched() {
        // A US phone: imperial is suggested, but the user signs in and the profile arrives without the form.
        val s = Setup(Locale.US)
        s.store.onLoaded(profileExists = false)
        s.store.onProfileExists()
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        assertEquals("metric", s.prefs.values[BodyUnitsStore.KEY_UNITS])
        assertEquals(0, s.poundsSet)
        // Choosing imperial later in Perfil is the user's own choice and leaves the loads alone.
        s.store.choose(BodyUnits.IMPERIAL)
        assertEquals(0, s.poundsSet)
    }

    @Test
    fun anAndroidBackupRestoredWithoutTheSettingIsMetric() {
        // The restored database has the profile, the restored preferences have no units.
        val s = Setup(Locale.US)
        s.store.onLoaded(profileExists = true)
        assertEquals("metric", s.prefs.values[BodyUnitsStore.KEY_UNITS])
        assertEquals(0, s.poundsSet)
    }

    @Test
    fun aStoredChoiceIsKeptAndNotDecidedAgain() {
        val s = Setup(Locale.US, stored = "metric")
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        s.store.onLoaded(profileExists = false)
        assertEquals(BodyUnits.METRIC, s.store.units.value)
        s.store.onProfileExists()
        s.store.choose(BodyUnits.IMPERIAL)
        assertEquals(0, s.poundsSet)

        // An Android backup with the setting keeps it.
        val restored = Setup(Locale.forLanguageTag("es-ES"), stored = "imperial")
        restored.store.onLoaded(profileExists = true)
        assertEquals(BodyUnits.IMPERIAL, restored.store.units.value)
    }

    @Test
    fun switchingBackAndForthTouchesNothingElse() {
        val s = Setup(Locale.US, stored = "metric")
        val before = s.prefs.values.filterKeys { it != BodyUnitsStore.KEY_UNITS }
        repeat(3) {
            s.store.choose(BodyUnits.IMPERIAL)
            assertTrue(s.store.units.value == BodyUnits.IMPERIAL)
            s.store.choose(BodyUnits.METRIC)
            assertFalse(s.store.units.value == BodyUnits.IMPERIAL)
        }
        assertEquals(before, s.prefs.values.filterKeys { it != BodyUnitsStore.KEY_UNITS })
    }
}
