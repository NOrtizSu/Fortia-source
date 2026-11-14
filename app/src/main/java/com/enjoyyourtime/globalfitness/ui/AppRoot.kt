package com.enjoyyourtime.globalfitness.ui

import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.data.Sex
import com.enjoyyourtime.globalfitness.domain.Metric
import com.enjoyyourtime.globalfitness.food.domain.WaterMath
import com.enjoyyourtime.globalfitness.ui.account.AccountScreen
import com.enjoyyourtime.globalfitness.ui.account.AccountViewModel
import com.enjoyyourtime.globalfitness.ui.achievements.CelebrationHost
import com.enjoyyourtime.globalfitness.ui.ads.AdBanner
import com.enjoyyourtime.globalfitness.ui.wearables.WearableActivity
import com.enjoyyourtime.globalfitness.ui.body.BodyScreen
import com.enjoyyourtime.globalfitness.ui.body.ChartRange
import com.enjoyyourtime.globalfitness.ui.body.ManualEntryDialog
import com.enjoyyourtime.globalfitness.ui.components.LocalAppSnackbar
import com.enjoyyourtime.globalfitness.ui.components.PageMaxWidth
import com.enjoyyourtime.globalfitness.ui.devices.DevicesScreen
import com.enjoyyourtime.globalfitness.ui.food.FoodHost
import com.enjoyyourtime.globalfitness.ui.food.RepeatHost
import com.enjoyyourtime.globalfitness.ui.food.WaterHost
import com.enjoyyourtime.globalfitness.ui.food.FoodRoutes
import com.enjoyyourtime.globalfitness.ui.food.FoodScreen
import com.enjoyyourtime.globalfitness.ui.food.foodGraph
import com.enjoyyourtime.globalfitness.ui.food.foodViewModel
import com.enjoyyourtime.globalfitness.ui.food.waterViewModel
import com.enjoyyourtime.globalfitness.ui.health.ActivityScreen
import com.enjoyyourtime.globalfitness.ui.health.HealthViewModel
import com.enjoyyourtime.globalfitness.ui.navigation.LocalSnackbarClearance
import com.enjoyyourtime.globalfitness.ui.navigation.OpenRequest
import com.enjoyyourtime.globalfitness.ui.navigation.Routes
import com.enjoyyourtime.globalfitness.ui.navigation.START_SECTION
import com.enjoyyourtime.globalfitness.ui.navigation.SectionNavigation
import com.enjoyyourtime.globalfitness.ui.navigation.SectionNavigationBar
import com.enjoyyourtime.globalfitness.ui.navigation.SectionRailFrame
import com.enjoyyourtime.globalfitness.ui.navigation.SnackbarClearance
import com.enjoyyourtime.globalfitness.ui.navigation.TopLevel
import com.enjoyyourtime.globalfitness.ui.navigation.openSubPage
import com.enjoyyourtime.globalfitness.ui.navigation.rememberSectionNavigation
import com.enjoyyourtime.globalfitness.ui.navigation.subPage
import com.enjoyyourtime.globalfitness.ui.onboarding.OnboardingFlow
import com.enjoyyourtime.globalfitness.ui.premium.RemoveAdsScreen
import com.enjoyyourtime.globalfitness.ui.progress.MusclesPage
import com.enjoyyourtime.globalfitness.ui.progress.MusclesViewModel
import com.enjoyyourtime.globalfitness.ui.progress.ProgressScreen
import com.enjoyyourtime.globalfitness.ui.progress.ProgressTab
import com.enjoyyourtime.globalfitness.ui.progress.rememberProgressLists
import com.enjoyyourtime.globalfitness.ui.profile.OpenSourceScreen
import com.enjoyyourtime.globalfitness.ui.profile.PrivacyPolicyScreen
import com.enjoyyourtime.globalfitness.ui.profile.ProfileScreen
import com.enjoyyourtime.globalfitness.ui.reminders.RemindersScreen
import com.enjoyyourtime.globalfitness.ui.theme.AppMotion
import com.enjoyyourtime.globalfitness.ui.today.TodayScreen
import com.enjoyyourtime.globalfitness.ui.today.TodayStatus
import com.enjoyyourtime.globalfitness.ui.training.TrainingRoutes
import com.enjoyyourtime.globalfitness.ui.training.TrainingScreen
import com.enjoyyourtime.globalfitness.ui.training.music.SpotifyCoversQuestion
import com.enjoyyourtime.globalfitness.ui.training.trainingGraph
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Single-activity root: loading → onboarding (first launch) → the five sections. [openRequest]: a
 * page a notification asked to open (a workout, a reminder's page), opened once the sections show
 * ([onOpened]).
 */
@Composable
fun AppRoot(openRequest: StateFlow<OpenRequest?>, onOpened: () -> Unit) {
    // Activity-scoped: shared by every section.
    val vm: MainViewModel = viewModel(factory = MainViewModel.Factory)
    val healthVm: HealthViewModel = viewModel(factory = HealthViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val loadError by vm.loadError.collectAsStateWithLifecycle()
    val rationaleSeen by vm.permissionRationaleSeen.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val access = rememberBleAccess(
        rationaleSeen = rationaleSeen,
        onRationaleSeen = vm::markPermissionRationaleSeen,
        onChanged = vm::refreshScanner,
    )
    val healthPermissions = rememberLauncherForActivityResult(healthVm.permissionContract) { healthVm.onPermissionsResult() }
    val connectHealth = { healthPermissions.launch(healthVm.requestedPermissions()) }

    // One message at a time, in the order sent: a later one replaces the one on screen at once, except
    // one with "Undo" (shown longer), which first gets its time on screen (see MessageQueue). The queue
    // lives in the view model: a recreated activity shows again the message that was on screen.
    val a11y = LocalAccessibilityManager.current
    val actionHoldMs = remember(a11y) {
        a11y?.calculateRecommendedTimeoutMillis(MessageQueue.ACTION_HOLD_MS, containsIcons = true, containsText = true, containsControls = true)
            ?: MessageQueue.ACTION_HOLD_MS
    }
    val messages = vm.messages
    LaunchedEffect(Unit) {
        while (true) {
            val arrivals = vm.messageArrivals.value
            val message = messages.next()
            if (message == null) {
                vm.messageArrivals.first { it != arrivals }
                continue
            }
            if (message.haptic) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            val undo = message.undo
            val visuals = MessageVisuals(
                message.text.resolve(context),
                actionLabel = undo?.let { context.getString(R.string.foodlog_undo) },
                duration = if (undo == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            val showing = launch {
                // Cancelled with the activity before this, the message stays next for the new one.
                val result = snackbar.showSnackbar(visuals)
                messages.done(message)
                if (result == SnackbarResult.ActionPerformed) undo?.invoke()
            }
            // Its time counts from when it shows (another page's message may be on screen before it).
            val onScreen = async {
                val data = snapshotFlow { snackbar.currentSnackbarData }.filterNotNull().first { it.visuals === visuals }
                data to SystemClock.uptimeMillis()
            }
            while (showing.isActive) {
                val seen = vm.messageArrivals.value
                if (onScreen.isCompleted && messages.hasWaiting) {
                    val (data, shownAt) = onScreen.await()
                    // Until its hold is over, or sooner once it is gone (Undo tapped, dismissed, replaced elsewhere).
                    withTimeoutOrNull(messages.holdMs(message, SystemClock.uptimeMillis() - shownAt, actionHoldMs)) { showing.join() }
                    data.dismiss()
                    break
                }
                val arrived = async { vm.messageArrivals.first { it != seen } }
                select<Unit> {
                    showing.onJoin { }
                    arrived.onAwait { }
                    if (!onScreen.isCompleted) onScreen.onAwait { }
                }
                arrived.cancel()
            }
            onScreen.cancel()
            showing.join()
        }
    }

    if (!state.loaded) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            val error = loadError
            if (error == null) {
                CircularProgressIndicator()
            } else {
                Text(
                    stringResource(R.string.error_database_open, error.ifBlank { stringResource(R.string.common_error_unknown) }),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        return
    }

    // Decided once the data is loaded: a first launch walks through the onboarding to the end.
    var onboarding by rememberSaveable { mutableStateOf(state.profile == null) }
    if (onboarding || state.profile == null) {
        val accountVm: AccountViewModel = viewModel(factory = AccountViewModel.Factory)
        OnboardingFlow(
            vm = vm,
            accountVm = accountVm,
            healthVm = healthVm,
            access = access,
            snackbar = snackbar,
            onConnectHealth = connectHealth,
            onFinished = { onboarding = false },
        )
        return
    }
    // Only now may the ad consent form appear (it never covers the onboarding).
    LaunchedEffect(Unit) { vm.markOnboardingCompleted() }

    // Sub-pages report their own bottom bar here so app-wide messages appear above it.
    val snackbarClearance = remember { SnackbarClearance() }
    CompositionLocalProvider(LocalAppSnackbar provides snackbar, LocalSnackbarClearance provides snackbarClearance) {
        MainScaffold(vm, healthVm, access, snackbar, connectHealth, openRequest, onOpened)
    }
}

@Composable
private fun MainScaffold(
    vm: MainViewModel,
    healthVm: HealthViewModel,
    access: BleAccess,
    snackbar: SnackbarHostState,
    connectHealth: () -> Unit,
    openRequest: StateFlow<OpenRequest?>,
    onOpened: () -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val section = TopLevel.of(route)
    val context = LocalContext.current
    val activity = LocalActivity.current

    // Activity scoped: Hoy's weekly card and Progreso → Músculos share the statistics.
    val musclesVm: MusclesViewModel = viewModel(factory = MusclesViewModel.Factory)
    var bodyMetric by rememberSaveable { mutableStateOf(Metric.WEIGHT) }
    var bodyRange by rememberSaveable { mutableStateOf(ChartRange.M3) }
    var showManual by rememberSaveable { mutableStateOf(false) }
    // Comida's "Add" button lives in the scaffold (the app-wide snackbar moves it up) and opens the tab's sheet.
    var addFood by rememberSaveable { mutableStateOf(false) }
    // Hoisted so Hoy can open Progreso on a given tab (a metric → Cuerpo, "View activity" → Actividad).
    var progressTab by rememberSaveable { mutableStateOf(ProgressTab.MUSCLES) }
    val progressLists = rememberProgressLists()
    // "Añadir peso manual" shrinks to its icon once the body page leaves the top (it would cover the chart and rows).
    val manualFabExpanded by remember { derivedStateOf { progressLists.body.firstVisibleItemIndex == 0 } }
    val openProgress = { tab: ProgressTab ->
        progressTab = tab
        navController.navigateToSection(TopLevel.PROGRESS)
    }
    val openRoute = { route: String -> navController.openSubPage(route) }

    // Interstitial opportunity on every section change (not on the first one, not on sub-pages).
    var lastSection by rememberSaveable { mutableStateOf<String?>(null) }
    // A section a notification's tap opens: reaching it is not an opportunity (the user came to act).
    var quietSection by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(section) {
        val current = section?.route ?: return@LaunchedEffect
        val previous = lastSection
        lastSection = current
        val quiet = current == quietSection
        quietSection = null
        if (!quiet && previous != null && previous != current) activity?.let(vm::onSectionChanged)
    }
    /** Opens [target] for a notification's tap, without the section change's interstitial opportunity. */
    val openSectionQuietly = { target: TopLevel ->
        if (lastSection != target.route) quietSection = target.route
        navController.navigateToSection(target)
    }

    val openWearable: (String) -> Unit = { id -> context.startActivity(WearableActivity.intent(context, id)) }
    // The health view model outlives the screens: refresh "today" (and band.db) on every resume.
    val foodVm = foodViewModel()

    // A notification's tap: the workout over Hoy at a cold start, over whatever page shows otherwise;
    // a reminder's page as a section (the weight's dialog, Comida's "Add" sheet on today for the meal).
    val request by openRequest.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        onOpened()
        when (r) {
            is OpenRequest.Workout -> navController.openWorkout(r.id)
            OpenRequest.AddWeight -> {
                bodyMetric = Metric.WEIGHT
                progressTab = ProgressTab.BODY
                openSectionQuietly(TopLevel.PROGRESS)
                showManual = true
            }
            is OpenRequest.AddFood -> {
                foodVm.preferMeal(r.meal)
                foodVm.showDay(LocalDate.now())
                openSectionQuietly(TopLevel.FOOD)
                addFood = true
            }
            OpenRequest.Training -> openSectionQuietly(TopLevel.TRAINING)
        }
    }
    LifecycleResumeEffect(Unit) {
        healthVm.onResume()
        // Comida and Hoy's card follow midnight and a change of language.
        foodVm.onResume()
        onPauseOrDispose { }
    }

    // A bottom bar on a compact window, a rail beside the pages on a wider one (tablet, foldable, landscape).
    val navigation = rememberSectionNavigation()
    val showNavigation = route == null || section != null
    val onSelectSection = { item: TopLevel -> navController.navigateToSection(item) }

    // The celebration of new achievement levels covers every page (sub-pages too), under dialogs.
    CelebrationHost(onOpenAchievements = { navController.openSubPage(TrainingRoutes.ACHIEVEMENTS) }) {
        SectionRailFrame(navigation, showNavigation, section, onSelectSection) { railConsumed ->
            Scaffold(
                modifier = railConsumed,
                // Landscape: nothing under the side navigation bar or a display cutout (the rail pads its own side).
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                bottomBar = {
                    // With the rail, the banner leaves at once: the page widens only once the rail has faded
                    // out, and a banner still on screen then would load a second ad for the new width.
                    AnimatedVisibility(
                        visible = showNavigation,
                        enter = expandVertically() + fadeIn(),
                        exit = if (navigation == SectionNavigation.BAR) shrinkVertically() + fadeOut() else ExitTransition.None,
                    ) {
                        Column {
                            AdBanner(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)))
                            if (navigation == SectionNavigation.BAR) {
                                SectionNavigationBar(section, onSelectSection)
                            } else {
                                // With the rail, the banner sits at the bottom of the page, above the navigation bar.
                                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (section == TopLevel.PROGRESS && progressTab == ProgressTab.BODY) {
                        ExtendedFloatingActionButton(
                            onClick = { showManual = true },
                            expanded = manualFabExpanded,
                            // The icon names the button for TalkBack: Material 3 hides the text slot from accessibility.
                            icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_manual_weight)) },
                            text = { Text(stringResource(R.string.action_add_manual_weight)) },
                        )
                    } else if (section == TopLevel.FOOD) {
                        ExtendedFloatingActionButton(
                            onClick = { addFood = true },
                            icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.foodlog_add_title)) },
                            text = { Text(stringResource(R.string.foodlog_add)) },
                        )
                    }
                },
                snackbarHost = {
                    // Sub-pages have no bottom bar: app-wide messages (a weighing saved during a workout) stay
                    // above the system navigation bar, the keyboard and the page's own bottom bar.
                    val onSubPage = route != null && section == null
                    val insets = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
                    val clearance = LocalSnackbarClearance.current.bottom
                    SnackbarHost(snackbar, Modifier.widthIn(max = PageMaxWidth).padding(bottom = if (onSubPage) maxOf(insets, clearance) else 0.dp))
                },
            ) { padding ->
                NavHost(
                    navController = navController,
                    startDestination = START_SECTION.route,
                    modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                    enterTransition = { fadeIn(AppMotion.effects()) },
                    exitTransition = { fadeOut(AppMotion.effects()) },
                ) {
                    composable(TopLevel.TODAY.route) {
                        // Collected here, read by the cards that show them (a change does not recompose all of Hoy).
                        val live = vm.live.collectAsStateWithLifecycle()
                        val sessions = vm.sessions.collectAsStateWithLifecycle()
                        val scanStatus = vm.scanStatus.collectAsStateWithLifecycle()
                        val health = healthVm.uiState.collectAsStateWithLifecycle()
                        val dashboard = healthVm.dashboard.collectAsStateWithLifecycle()
                        val user = vm.accountUser.collectAsStateWithLifecycle()
                        val cloud = vm.cloudStatus.collectAsStateWithLifecycle()
                        val wearable = vm.wearable.collectAsStateWithLifecycle()
                        val suggestion = vm.scaleSuggestion.collectAsStateWithLifecycle()
                        val status = remember(scanStatus, live, sessions, health, dashboard, user, cloud, wearable, suggestion) {
                            TodayStatus(scanStatus, live, sessions, health, dashboard, user, cloud, wearable, suggestion)
                        }
                        val state by vm.uiState.collectAsStateWithLifecycle()
                        val muscles by musclesVm.state.collectAsStateWithLifecycle()
                        val food by foodViewModel().today.collectAsStateWithLifecycle()
                        val todayDate by foodViewModel().todayDate.collectAsStateWithLifecycle()
                        val waterUsed by waterViewModel().used.collectAsStateWithLifecycle()
                        val hasWater by waterViewModel().hasWater.collectAsStateWithLifecycle()
                        TodayScreen(
                            state = state,
                            status = status,
                            muscles = muscles,
                            food = food,
                            // Once water was logged here or is in the log (restored, another phone), or with the food card.
                            waterDate = todayDate.takeIf { WaterMath.showOnHoy(waterUsed, hasWater, food != null) },
                            onOpenFood = { navController.navigateToSection(TopLevel.FOOD) },
                            access = access,
                            onRetryScan = vm::refreshScanner,
                            onConnectHealth = connectHealth,
                            onInstallHealth = { healthVm.openPlayStore() },
                            onOpenMetric = { metric ->
                                bodyMetric = metric
                                openProgress(ProgressTab.BODY)
                            },
                            onAddWeight = { showManual = true },
                            onOpenAccount = { navController.openSubPage(Routes.ACCOUNT) },
                            onOpenDevices = { navController.openSubPage(Routes.DEVICES) },
                            onOpenActivity = { openProgress(ProgressTab.ACTIVITY) },
                            onOpenBand = { status.wearable?.let { openWearable(it.device.id) } ?: navController.openSubPage(Routes.DEVICES) },
                            onOpenTraining = { navController.navigateToSection(TopLevel.TRAINING) },
                            onOpenMuscles = { openProgress(ProgressTab.MUSCLES) },
                            onOpenSubPage = openRoute,
                            onAcceptSuggestion = vm::acceptScaleSuggestion,
                            onDeclineSuggestion = vm::declineScaleSuggestion,
                        )
                    }
                    composable(TopLevel.TRAINING.route) {
                        TrainingScreen(onOpen = openRoute)
                    }
                    composable(TopLevel.FOOD.route) {
                        FoodScreen(onOpen = openRoute, adding = addFood, onAdding = { addFood = it })
                    }
                    composable(TopLevel.PROGRESS.route) {
                        val state by vm.uiState.collectAsStateWithLifecycle()
                        ProgressScreen(
                            tab = progressTab,
                            onTab = { tab ->
                                // Cuerpo and Actividad were sections: switching tabs stays an interstitial
                                // opportunity (the policy's frequency cap applies as for any section change).
                                if (tab != progressTab) activity?.let(vm::onSectionChanged)
                                progressTab = tab
                            },
                            lists = progressLists,
                            muscles = {
                                MusclesPage(
                                    vm = musclesVm,
                                    female = state.profile?.sex == Sex.FEMALE,
                                    listState = progressLists.muscles,
                                    onOpenTraining = { navController.navigateToSection(TopLevel.TRAINING) },
                                    onOpen = openRoute,
                                )
                            },
                            body = {
                                BodyScreen(
                                    state = state,
                                    metric = bodyMetric,
                                    onMetric = { bodyMetric = it },
                                    range = bodyRange,
                                    onRange = { bodyRange = it },
                                    onDelete = vm::deleteMeasurement,
                                    listState = progressLists.body,
                                )
                            },
                            activity = { ActivityScreen(healthVm, onConnect = connectHealth, listState = progressLists.activity) },
                        )
                    }
                    composable(TopLevel.PROFILE.route) {
                        ProfileScreen(
                            vm = vm,
                            healthVm = healthVm,
                            onConnectHealth = connectHealth,
                            onOpenDevices = { navController.openSubPage(Routes.DEVICES) },
                            onOpenTrainingSettings = { navController.openSubPage(TrainingRoutes.SETTINGS) },
                            onOpenFoodGoal = { navController.openSubPage(FoodRoutes.GOAL) },
                            onOpenReminders = { navController.openSubPage(Routes.REMINDERS) },
                            onOpenAchievements = { navController.openSubPage(TrainingRoutes.ACHIEVEMENTS) },
                            onOpenAccount = { navController.openSubPage(Routes.ACCOUNT) },
                            onOpenRemoveAds = { navController.openSubPage(Routes.REMOVE_ADS) },
                            onOpenPrivacyPolicy = { navController.openSubPage(Routes.PRIVACY_POLICY) },
                            onOpenLicenses = { navController.openSubPage(Routes.LICENSES) },
                        )
                    }
                    subPage(Routes.ACCOUNT, navController) { back -> AccountScreen(onBack = back) }
                    subPage(Routes.REMOVE_ADS, navController) { back -> RemoveAdsScreen(onBack = back) }
                    subPage(Routes.PRIVACY_POLICY, navController) { back -> PrivacyPolicyScreen(onBack = back) }
                    subPage(Routes.LICENSES, navController) { back -> OpenSourceScreen(onBack = back) }
                    subPage(Routes.REMINDERS, navController) { back -> RemindersScreen(onBack = back) }
                    subPage(Routes.DEVICES, navController) { back ->
                        DevicesScreen(vm, healthVm, onConnectHealth = connectHealth, onOpenWearable = openWearable, onBack = back)
                    }
                    trainingGraph(navController)
                    foodGraph(navController)
                }
            }
        }
    }

    // Once per install, after the start's ad consent: may the music cards load Spotify's covers?
    SpotifyCoversQuestion(onMainSection = section != null)
    // After the first meal saved with Health Connect set up: may Fortia write nutrition? (never blocks the save)
    // Also the message when a change to the food log could not be saved.
    FoodHost()
    // "Undo" of a drink added or deleted, and once: may Fortia write hydration?
    WaterHost()
    // What a copy or a saved meal added, with one "Undo".
    RepeatHost()
    if (showManual) {
        val entries = vm.uiState.collectAsStateWithLifecycle().value.entries
        ManualEntryDialog(
            lastWeightKg = entries.lastOrNull()?.measurement?.weightKg,
            onSave = { weight, timestamp ->
                vm.addManual(weight, timestamp)
                showManual = false
            },
            onDismiss = { showManual = false },
        )
    }
}

/** An app-wide message on the snackbar (compared by identity: which one is on screen). */
private class MessageVisuals(
    override val message: String,
    override val actionLabel: String?,
    override val duration: SnackbarDuration,
) : SnackbarVisuals {
    override val withDismissAction: Boolean get() = true
}

/** The workout's page: back to it when it is already open under other pages, else opened on top (never twice). */
private fun NavHostController.openWorkout(id: String) {
    val route = TrainingRoutes.workout(id)
    if (!popBackStack(route, inclusive = false)) openSubPage(route)
}

/** Bottom-bar navigation: one copy of each section, state saved and restored when switching. */
private fun NavHostController.navigateToSection(section: TopLevel) {
    navigate(section.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
