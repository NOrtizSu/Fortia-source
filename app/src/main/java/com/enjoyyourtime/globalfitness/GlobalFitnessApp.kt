package com.enjoyyourtime.globalfitness

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.enjoyyourtime.globalfitness.account.AccountManager
import com.enjoyyourtime.globalfitness.ads.Accomplishments
import com.enjoyyourtime.globalfitness.ads.AdSuppression
import com.enjoyyourtime.globalfitness.ads.AdsManager
import com.enjoyyourtime.globalfitness.billing.BillingRepository
import com.enjoyyourtime.globalfitness.ble.LiveScale
import com.enjoyyourtime.globalfitness.ble.ScaleMonitor
import com.enjoyyourtime.globalfitness.ble.ScaleScanner
import com.enjoyyourtime.globalfitness.cloud.CloudSyncEngine
import com.enjoyyourtime.globalfitness.cloud.ExercisePhotoFiles
import com.enjoyyourtime.globalfitness.cloud.FoodBackupSource
import com.enjoyyourtime.globalfitness.cloud.RepositoryBackupAdapter
import com.enjoyyourtime.globalfitness.cloud.TrainingBackupSource
import com.enjoyyourtime.globalfitness.data.AppDatabase
import com.enjoyyourtime.globalfitness.data.BodyUnitsStore
import com.enjoyyourtime.globalfitness.data.Repository
import com.enjoyyourtime.globalfitness.data.SettingsStore
import com.enjoyyourtime.globalfitness.domain.MeasurementRecorder
import com.enjoyyourtime.globalfitness.food.FoodModule
import com.enjoyyourtime.globalfitness.health.HealthModule
import com.enjoyyourtime.globalfitness.reminders.ReminderStore
import com.enjoyyourtime.globalfitness.reminders.Reminders
import com.enjoyyourtime.globalfitness.review.ReviewPrompter
import com.enjoyyourtime.globalfitness.scale.SessionStatus
import com.enjoyyourtime.globalfitness.domain.RecordOutcome
import com.enjoyyourtime.globalfitness.scale.GattSession
import com.enjoyyourtime.globalfitness.scale.ScaleContext
import com.enjoyyourtime.globalfitness.scale.drivers.AllDrivers
import com.enjoyyourtime.globalfitness.training.TrainingModule
import com.enjoyyourtime.globalfitness.training.model.LoadUnit
import com.enjoyyourtime.globalfitness.ui.BodyHistory
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.training.notification.WorkoutNotifications
import com.enjoyyourtime.globalfitness.wearable.WearableAdvertFilter
import com.enjoyyourtime.globalfitness.wearable.WearableManager
import com.enjoyyourtime.globalfitness.wearable.WearableSighting
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/** Manual dependency container (no DI library). */
class AppContainer(context: Context) {
    private val crashGuard = CoroutineExceptionHandler { _, e ->
        Log.e("GlobalFitness", "Unhandled error in application scope", e)
    }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + crashGuard)
    val settings = SettingsStore(context)
    val database = AppDatabase(context)
    val repository = Repository(database, appScope, preferredProfileId = { settings.selectedProfileId.value })
    val scanner = ScaleScanner(context, settings, appScope)

    /** Mirrors [WearableManager.linkActive] once the wearables exist (none can be connected before). */
    private val wearableLinkActive = MutableStateFlow(false)

    /** Where the wearables' advertisement filter runs (one at a time, in order). */
    private val wearableFiltering = Dispatchers.Default.limitedParallelism(1)
    val recorder = MeasurementRecorder(repository)
    val scaleRegistry = AllDrivers.registry()
    val scaleMonitor = ScaleMonitor(
        advertisements = scanner.advertisements,
        registry = scaleRegistry,
        settings = settings,
        recorder = recorder,
        contextProvider = {
            val last = repository.measurements.value.lastOrNull()
            ScaleContext.from(repository.profile.value, last?.weightKg, last?.impedance)
        },
        linkFactory = { address -> GattSession(context.applicationContext, address) },
        scope = appScope,
        wallClock = System::currentTimeMillis,
        elapsedClock = SystemClock::elapsedRealtime,
    ).also { monitor ->
        // A running scan disturbs connection setup: paused while a scale or a wearable connects or is connected.
        appScope.launch { combine(monitor.gattConnecting, wearableLinkActive) { scale, wearable -> scale || wearable }.collect { scanner.setPaused(it) } }
    }

    /**
     * Experimental direct mode for bands and watches of every supported family (Xiaomi, Huami /
     * Zepp OS, standard BLE, PineTime, Bangle.js); it includes the original Smart Band 9 mode.
     */
    val wearables: WearableManager by lazy {
        WearableManager(context.applicationContext, appScope).also { manager ->
            // No interstitials while any wearable streams live heart rate.
            appScope.launch {
                manager.liveHeartRateActive.collect { adSuppression.set(AdSuppression.BAND_LIVE_HEART_RATE, it) }
            }
            // Off the main thread: only advertisements a wearable driver may recognise reach the manager (in order).
            appScope.launch(wearableFiltering) {
                val filter = WearableAdvertFilter(manager.registry)
                scanner.advertisements.collect { adv ->
                    if (filter.mayMatter(WearableSighting.fromAdvertisement(adv), SystemClock.elapsedRealtime())) withContext(Dispatchers.Main.immediate) { manager.onAdvertisement(adv) }
                }
            }
            appScope.launch { manager.linkActive.collect { wearableLinkActive.value = it } }
            _builtWearables.value = manager
        }
    }

    private val _builtWearables = MutableStateFlow<WearableManager?>(null)

    /**
     * [wearables] once built (null before). The manager must be built on the main thread: screens and
     * background work read this instead of [wearables] when they must not build it.
     */
    val builtWearables: StateFlow<WearableManager?> = _builtWearables.asStateFlow()

    /** Exercise and machine catalog, workouts and the muscle statistics' data. */
    val training = TrainingModule(context, appScope)

    /** kg and cm, or lb and ft + in, for body weights and heights (display only; see [BodyUnitsStore]). */
    val bodyUnits = BodyUnitsStore(
        prefs = context.getSharedPreferences(BodyUnitsStore.PREFS, Context.MODE_PRIVATE),
        // The device's locale (region, measurement-system preference), not the app's language.
        deviceLocale = { Resources.getSystem().configuration.locales[0] },
        usMeasurementSystem = { locale -> LocaleData.getMeasurementSystem(ULocale.forLocale(locale)) == LocaleData.MeasurementSystem.US },
        loadUnitChosen = { training.settings.loadUnitChosen },
        setLoadUnitPounds = { training.settings.setLoadUnit(LoadUnit.LB) },
    ).also { store ->
        appScope.launch { store.units.collect { Fmt.bodyUnits = it } }
        appScope.launch {
            repository.loaded.first { it }
            store.onLoaded(profileExists = repository.profile.value != null)
            repository.profile.first { it != null }
            store.onProfileExists()
        }
    }

    /** The food log ("Comida"): meals, custom foods, catalog, recognizer, barcodes, daily goal. */
    val food = FoodModule(context, appScope)

    /** The ongoing notification of the workout in progress (posted again at every start of the process). */
    val workoutNotifications = WorkoutNotifications(context, training.repository, training.rest, training.settings, appScope).also { it.start() }
    val health = HealthModule(context, repository, scaleRegistry, appScope, training, food)

    /** Optional reminders to weigh in, log meals and train (alarm set again at every start of the process). */
    val reminders = Reminders(context, ReminderStore(context), repository, training.repository, food.repository, appScope).also { it.refresh() }
    // ---- Optional Google account + cloud backup, ads and the "Quitar anuncios" purchase --------
    val adSuppression = AdSuppression().also { suppression ->
        // No interstitials while a workout is in progress: the user is logging sets in the gym.
        appScope.launch {
            training.repository.activeWorkout.collect { suppression.set(AdSuppression.WORKOUT_IN_PROGRESS, it != null) }
        }
    }

    /**
     * The last accomplishment (a measurement saved, a workout finished here, a meal logged by the user),
     * recorded from the start of the process and read by the ads whenever they are built.
     */
    val accomplishments = Accomplishments(SystemClock::elapsedRealtime).also { holder ->
        holder.recordFrom(
            appScope,
            scaleMonitor.outcomes.filter { it !is RecordOutcome.Duplicate }.map { },
            Accomplishments.workoutsFinishedHere(
                training.repository.changes,
                loaded = training.repository::awaitLoaded,
                active ={ training.repository.workouts.value.lastOrNull { it.inProgress }?.id },
                finished = { id -> training.repository.workouts.value.any { it.id == id && !it.inProgress } },
            ),
        )
        // Meals: the food screens call record() once per action that logs them (see FoodViewModel, RepeatMealsViewModel).
    }

    // Built after the first frame by [startDeferred] (or at their first use, if that comes earlier).
    val billing: BillingRepository by lazy { BillingRepository(context, appScope, adSuppression) }
    val account: AccountManager by lazy { AccountManager(context) }
    val cloudSync: CloudSyncEngine by lazy {
        CloudSyncEngine(
            context,
            appScope,
            account,
            RepositoryBackupAdapter(repository, settings),
            billing.isPremium,
            training = TrainingBackupSource(training.repository, ExercisePhotoFiles(training.photos)),
            food = FoodBackupSource(food.repository, food::deleteMealPhotos),
        )
    }
    val onboarding = OnboardingStore(context)

    /** The [MainActivity] on screen (resumed), for the modules built after it resumed. */
    private var resumedMain: WeakReference<MainActivity>? = null

    /** A [MainActivity] was created in this process: it starts the deferred modules itself. */
    private var mainCreated = false

    init {
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    if (activity is MainActivity) resumedMain = WeakReference(activity)
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumedMain?.get() === activity) resumedMain = null
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    if (activity is MainActivity) mainCreated = true
                }
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    /** Ads wait for the "remove ads" entitlement ([billing] is built first) and the consent, as before. */
    val ads: AdsManager by lazy {
        AdsManager(
            application = context.applicationContext as Application,
            scope = appScope,
            premium = billing.isPremium,
            entitlementKnown = billing.entitlementKnown,
            suppression = adSuppression,
            accomplishedAt = accomplishments.lastAt,
            // A passive weighing in progress or any GATT scale session that has not finished.
            scaleBusy = combine(scaleMonitor.live, scaleMonitor.sessions) { live, sessions ->
                live is LiveScale.Connecting || live is LiveScale.Measuring || live is LiveScale.Stabilized ||
                    sessions.values.any { it.status in BUSY_SESSION_STATES }
            },
            onboardingCompleted = onboarding.completed,
        ).also { manager ->
            // Built after the app's screen resumed: its consent step starts now, as on that resume.
            resumedMain?.get()?.let(manager::onMainActivityResumed)
        }
    }

    /** Google Play's rating card at good moments. Built at startup ([startDeferred]): it notes the first day of use. */
    val reviews: ReviewPrompter by lazy {
        ReviewPrompter(
            context = context,
            scope = appScope,
            suppression = adSuppression,
            interstitialShowing = { ads.interstitials.showing },
            workouts = training.repository.workouts,
            onboardingCompleted = onboarding.completed,
        )
    }

    /**
     * The weighings with their body composition, read once for Hoy, Cuerpo, the achievements and the
     * muscle map (null until first read); read again only when the profile or the weighings change. Kept
     * for the life of the app (never recomputed from scratch for a new subscriber).
     */
    val bodyHistory: StateFlow<BodyHistory?> =
        combine(repository.loaded, repository.profile, repository.measurements) { loaded, profile, list -> Triple(loaded, profile, list) }
            .runningFold(null as BodyHistory?) { previous, (loaded, profile, list) -> BodyHistory.of(loaded, profile, list, previous) }
            .filterNotNull()
            .flowOn(Dispatchers.Default)
            .stateIn(appScope, SharingStarted.Eagerly, null)

    private val _firstFrameDrawn = MutableStateFlow(false)

    /** The app's first screen was drawn (or no screen showed in time): work it does not need may start. */
    val firstFrameDrawn: StateFlow<Boolean> = _firstFrameDrawn.asStateFlow()

    /** Called by [MainActivity] once its first frame was drawn. */
    fun onFirstFrameDrawn() {
        _firstFrameDrawn.value = true
    }

    private val main = Handler(Looper.getMainLooper())

    private val deferred = DeferredStart(
        post = { main.post(it) },
        modules = object : DeferredStart.Modules {
            override fun billing() {
                this@AppContainer.billing
            }

            override fun account() {
                this@AppContainer.account
            }

            override fun cloudSync() {
                this@AppContainer.cloudSync
            }

            override fun ads() {
                this@AppContainer.ads
            }

            override fun reviews() {
                this@AppContainer.reviews
            }

            override fun wearables() {
                this@AppContainer.wearables
            }
        },
    )

    /**
     * Every deferred module was built. Until then the first screen shows neutral values (no account
     * chip, no banner, no wearable) instead of building them inside its first frame.
     */
    val deferredReady: StateFlow<Boolean> = deferred.ready

    /**
     * Builds the modules the first screen does not need (see [DeferredStart]). Called by [MainActivity]
     * after its first traversal; any earlier use builds a module at once. Main thread only.
     */
    fun startDeferred() = deferred.start(DeferredStart.ORDER)

    init {
        // No screen in this process after a while (a notification action, an alarm): only what such a
        // process needs. A screen opened later starts the rest.
        main.postDelayed({ if (!mainCreated) deferred.start(DeferredStart.WITHOUT_UI) }, DEFERRED_FALLBACK_MS)
    }

    private companion object {
        /** No screen within this time of the start: the modules a process without one needs start. */
        const val DEFERRED_FALLBACK_MS = 2_000L

        val BUSY_SESSION_STATES = setOf(SessionStatus.CONNECTING, SessionStatus.CONNECTED, SessionStatus.MEASURING)
    }
}

class GlobalFitnessApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Fmt.init(this)
        container = AppContainer(this)
        registerActivityLifecycleCallbacks(container.health)
    }

    /** A new app or system language (or another change) while the app runs, in front or not: Fmt follows it. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Fmt.init(this)
    }
}
