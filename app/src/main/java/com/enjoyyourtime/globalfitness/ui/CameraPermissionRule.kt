package com.enjoyyourtime.globalfitness.ui

/** What to do about the camera when the user taps "take a photo" or opens the barcode scanner. */
enum class CameraStep {
    /** The permission is held: open the camera (the camera app, or the scanner's preview). */
    OPEN,

    /** Not held yet: ask Android for it (its dialog). */
    ASK,

    /** Refused (or the dialog dismissed): say so plainly and offer the gallery where the screen has one. */
    REFUSED,

    /** Refused with "don't ask again": Android shows no dialog any more, so offer the system settings. */
    BLOCKED,

    /** No camera, or no camera app that can take the photo: the screen's usual "can't take photos" message. */
    UNAVAILABLE,
}

/** The step after Android's answer, and whether the app now knows the permission was refused at least once. */
data class CameraAnswer(val step: CameraStep, val refusedOnce: Boolean)

/**
 * The CAMERA permission, shared by every photo of the app (meals, barcodes, exercises) and the live
 * scanner. The app declares CAMERA for the scanner, and Android then refuses the camera app
 * (ACTION_IMAGE_CAPTURE) to it until the permission is held; so a photo asks for it first, only when
 * the user taps "take a photo" (never when a screen opens, never for the gallery). Pure Kotlin.
 */
object CameraPermissionRule {
    /** A tap on "take a photo" or the scanner opening; [hasCamera]: the phone has a camera at all. */
    fun onTap(hasCamera: Boolean, granted: Boolean): CameraStep = when {
        !hasCamera -> CameraStep.UNAVAILABLE
        granted -> CameraStep.OPEN
        else -> CameraStep.ASK
    }

    /**
     * Android's answer to a request. [canAskBefore] / [canAskAfter]: shouldShowRequestPermissionRationale
     * just before and just after the request; [refusedBefore]: the permission was refused at least once
     * before (kept across restarts). Android 11+ also answers "not granted" with no rationale when the
     * dialog is dismissed (Back, a tap outside) on a permission never refused: that is not "don't ask
     * again", so it can be asked again. No rationale after an answer that followed a refusal (a second
     * refusal, or Android not showing the dialog at all) means blocked.
     */
    fun onAnswer(granted: Boolean, canAskBefore: Boolean, canAskAfter: Boolean, refusedBefore: Boolean): CameraAnswer = when {
        granted -> CameraAnswer(CameraStep.OPEN, refusedOnce = false)
        canAskAfter -> CameraAnswer(CameraStep.REFUSED, refusedOnce = true)
        canAskBefore || refusedBefore -> CameraAnswer(CameraStep.BLOCKED, refusedOnce = true)
        // Never refused and no rationale either side: the dialog was dismissed without an answer.
        else -> CameraAnswer(CameraStep.REFUSED, refusedOnce = false)
    }

    /**
     * Whether "refused once" is still kept after the permission was checked ([granted]: held now). Seen
     * held (also when it was allowed in Android's settings, not through a request), the refusal is
     * forgotten: revoked there later, a dismissed dialog is again only a dismissal, not "blocked".
     */
    fun refusalKept(granted: Boolean, refusedBefore: Boolean): Boolean = refusedBefore && !granted

    /** The camera app did not start although the permission is held (none installed, or the system refused). */
    fun onLaunchFailed(): CameraStep = CameraStep.UNAVAILABLE

    /** Whether the message offers Android's settings of the app (instead of the gallery). */
    fun offersSettings(step: CameraStep): Boolean = step == CameraStep.BLOCKED
}
