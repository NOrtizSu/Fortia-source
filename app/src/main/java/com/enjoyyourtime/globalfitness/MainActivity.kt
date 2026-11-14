package com.enjoyyourtime.globalfitness

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import com.enjoyyourtime.globalfitness.reminders.ReminderKind
import com.enjoyyourtime.globalfitness.ui.AppRoot
import com.enjoyyourtime.globalfitness.ui.MainViewModel
import com.enjoyyourtime.globalfitness.ui.Fmt
import com.enjoyyourtime.globalfitness.ui.navigation.OpenRequest
import com.enjoyyourtime.globalfitness.ui.theme.GlobalFitnessTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** The page a notification (workout, reminder) asked to open, until the navigation opens it. */
    private val openRequest = MutableStateFlow<OpenRequest?>(null)

    override fun onStart() {
        super.onStart()
        // The 24-hour clock setting or the app language may have changed while the app was in the background.
        Fmt.init(this)
        // So may the notification permission or the language; a swiped-away workout notification comes back.
        (application as GlobalFitnessApp).container.workoutNotifications.refresh()
        // The reminders' channel name follows the language; a time zone change moves their alarm.
        (application as GlobalFitnessApp).container.reminders.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: the splash theme hands over to Theme.GlobalFitness.
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The splash stays until the first data is loaded (the same view model the app's root uses), within a
        // cap counted from the launch (the view model's timer survives a recreation).
        val main = ViewModelProvider(this, MainViewModel.Factory)[MainViewModel::class.java]
        splash.setKeepOnScreenCondition { main.splash.keep(main.uiState.value.loaded, main.loadError.value != null) }

        val scanner = (application as GlobalFitnessApp).container.scanner
        // Scan only while the app is visible.
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> scanner.onForegroundStart()
                    Lifecycle.Event.ON_STOP -> scanner.onForegroundStop()
                    else -> Unit
                }
            },
        )
        // Not again when the activity is recreated: its pages are restored as they were.
        if (savedInstanceState == null) takeOpenRequest(intent)

        setContent {
            GlobalFitnessTheme {
                AppRoot(openRequest = openRequest, onOpened = { openRequest.value = null })
            }
        }
        // The modules the first screen does not need start after the window's first traversal (the first
        // frame, or the first frame held by the splash screen while the data loads: then they use that wait).
        window.decorView.post { (application as GlobalFitnessApp).container.startDeferred() }
        notifyFirstDraw()
    }

    /** Tells the container when the first frame was really drawn (not held by the splash screen). */
    private fun notifyFirstDraw() {
        val decor = window.decorView
        decor.viewTreeObserver.addOnDrawListener(
            object : ViewTreeObserver.OnDrawListener {
                private var drawn = false

                override fun onDraw() {
                    if (drawn) return
                    drawn = true
                    // A listener cannot be removed while it is called: in the next message, after this frame.
                    decor.post {
                        decor.viewTreeObserver.removeOnDrawListener(this)
                        (application as GlobalFitnessApp).container.onFirstFrameDrawn()
                    }
                }
            },
        )
    }

    /** The app was in the background (singleTop): the notification's tap arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeOpenRequest(intent)
    }

    private fun takeOpenRequest(intent: Intent?) {
        if (intent == null) return
        // Reopened from the recent apps with the intent of an old tap: the workout may be long finished.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val request = when (intent.action) {
            ACTION_OPEN_WORKOUT -> intent.getStringExtra(EXTRA_WORKOUT_ID)?.let { OpenRequest.Workout(it) }
            ACTION_OPEN_REMINDER -> ReminderKind.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_REMINDER) }?.let { kind ->
                val meal = kind.meal
                when {
                    meal != null -> OpenRequest.AddFood(meal)
                    kind == ReminderKind.WEIGHT -> OpenRequest.AddWeight
                    else -> OpenRequest.Training
                }
            }
            else -> null
        }
        if (request != null) openRequest.value = request
    }

    companion object {
        private const val ACTION_OPEN_WORKOUT = "com.enjoyyourtime.globalfitness.action.OPEN_WORKOUT"
        private const val EXTRA_WORKOUT_ID = "workoutId"
        private const val ACTION_OPEN_REMINDER = "com.enjoyyourtime.globalfitness.action.OPEN_REMINDER"
        private const val EXTRA_REMINDER = "reminder"

        /**
         * Opens the app on the workout [workoutId] (the workout notification's tap): the existing
         * activity, brought to the front with whatever was above it closed, or a new one at a cold
         * start. Never a second copy of the app.
         */
        fun openWorkoutIntent(context: Context, workoutId: String): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_WORKOUT)
                .putExtra(EXTRA_WORKOUT_ID, workoutId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** Opens the app where the reminder of [kind] is acted on (a reminder's tap), the same way as [openWorkoutIntent]. */
        fun openReminderIntent(context: Context, kind: ReminderKind): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_REMINDER)
                .putExtra(EXTRA_REMINDER, kind.key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
