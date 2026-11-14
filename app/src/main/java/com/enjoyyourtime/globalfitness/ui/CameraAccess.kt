package com.enjoyyourtime.globalfitness.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.enjoyyourtime.globalfitness.R

/** The CAMERA permission on the phone (see [CameraPermissionRule] for what to do with it). */
object CameraAccess {
    /** Whether the permission is held; seen held, an earlier refusal is forgotten ([CameraPermissionRule.refusalKept]). */
    fun granted(context: Context): Boolean {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val p = prefs(context)
        val refused = p.getBoolean(KEY_REFUSED, false)
        if (refused != CameraPermissionRule.refusalKept(granted, refused)) p.edit().putBoolean(KEY_REFUSED, false).apply()
        return granted
    }

    /** Whether Android would show its dialog again after a refusal (false once "don't ask again" applies). */
    fun canAskAgain(activity: Activity?): Boolean =
        activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

    private const val PREFS = "camera_access"
    private const val KEY_REFUSED = "refused_once"
    private const val KEY_RATIONALE_BEFORE = "rationale_before"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Before a request: what Android would say about the rationale (kept in case the activity is recreated meanwhile). */
    fun beforeRequest(context: Context, activity: Activity?) {
        prefs(context).edit().putBoolean(KEY_RATIONALE_BEFORE, canAskAgain(activity)).apply()
    }

    /** After Android's answer: the step, with "refused once" kept across restarts (see [CameraPermissionRule.onAnswer]). */
    fun afterRequest(context: Context, activity: Activity?, granted: Boolean): CameraStep {
        val p = prefs(context)
        val answer = CameraPermissionRule.onAnswer(
            granted = granted,
            canAskBefore = p.getBoolean(KEY_RATIONALE_BEFORE, false),
            canAskAfter = canAskAgain(activity),
            refusedBefore = p.getBoolean(KEY_REFUSED, false),
        )
        p.edit().putBoolean(KEY_REFUSED, answer.refusedOnce).apply()
        return answer.step
    }

    /** Whether the phone has any camera (the scanner is offered only then; a barcode photo works without). */
    fun hasCamera(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    /** Android's page of this app (its permissions); false when it cannot open. */
    fun openAppSettings(context: Context): Boolean = try {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

/**
 * Asks Android for the CAMERA permission (its dialog) when the returned function runs; [onAnswer] gets
 * the step that follows ([CameraStep.OPEN], [CameraStep.REFUSED] or [CameraStep.BLOCKED]).
 */
@Composable
fun rememberCameraPermissionRequest(onAnswer: (CameraStep) -> Unit): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val answer by rememberUpdatedState(onAnswer)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        answer(CameraAccess.afterRequest(context, activity, granted))
    }
    return remember(permission, activity) {
        {
            CameraAccess.beforeRequest(context, activity)
            try {
                permission.launch(Manifest.permission.CAMERA)
            } catch (e: ActivityNotFoundException) {
                answer(CameraStep.REFUSED)
            }
        }
    }
}

/**
 * "Take a photo": opens the camera app through [openCamera] (true when it started), asking for the
 * CAMERA permission first when the app does not hold it. The app declares CAMERA (the live barcode
 * scanner), and Android then refuses ACTION_IMAGE_CAPTURE to it without the permission. [onRefused]
 * gets [CameraStep.REFUSED] or [CameraStep.BLOCKED] when it is refused, [CameraStep.UNAVAILABLE] when
 * the phone has no camera or the camera app cannot start (nothing is asked then). Nothing is asked
 * until the returned function runs (a tap).
 */
@Composable
fun rememberCameraAppStarter(openCamera: () -> Boolean, onRefused: (CameraStep) -> Unit): () -> Unit {
    val context = LocalContext.current
    val open by rememberUpdatedState(openCamera)
    val refused by rememberUpdatedState(onRefused)
    fun proceed(step: CameraStep) {
        when (step) {
            CameraStep.OPEN -> if (!open()) refused(CameraPermissionRule.onLaunchFailed())
            CameraStep.REFUSED, CameraStep.BLOCKED, CameraStep.UNAVAILABLE -> refused(step)
            CameraStep.ASK -> Unit
        }
    }
    val ask = rememberCameraPermissionRequest { step -> proceed(step) }
    return remember(ask) {
        {
            when (val step = CameraPermissionRule.onTap(CameraAccess.hasCamera(context), CameraAccess.granted(context))) {
                CameraStep.ASK -> ask()
                else -> proceed(step)
            }
        }
    }
}

/**
 * The plain message of a refused camera ([CameraStep.REFUSED]: with [onGallery] as its action when the
 * screen has a gallery; [CameraStep.BLOCKED]: with Android's settings of the app).
 */
suspend fun SnackbarHostState.showCameraRefused(context: Context, step: CameraStep, onGallery: (() -> Unit)?) {
    val settings = CameraPermissionRule.offersSettings(step)
    currentSnackbarData?.dismiss()
    val result = showSnackbar(
        context.getString(if (settings) R.string.photo_camera_blocked else R.string.photo_camera_refused),
        actionLabel = when {
            settings -> context.getString(R.string.photo_camera_settings)
            onGallery != null -> context.getString(R.string.photo_camera_gallery)
            else -> null
        },
        withDismissAction = true,
        duration = SnackbarDuration.Long,
    )
    if (result == SnackbarResult.ActionPerformed) {
        if (settings) CameraAccess.openAppSettings(context) else onGallery?.invoke()
    }
}
