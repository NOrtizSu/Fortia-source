package com.enjoyyourtime.globalfitness.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPermissionRuleTest {
    @Test
    fun aTapOpensTheCameraWhenThePermissionIsHeldAndAsksOtherwise() {
        assertEquals(CameraStep.OPEN, CameraPermissionRule.onTap(hasCamera = true, granted = true))
        assertEquals(CameraStep.ASK, CameraPermissionRule.onTap(hasCamera = true, granted = false))
    }

    @Test
    fun withoutACameraNothingIsAsked() {
        assertEquals(CameraStep.UNAVAILABLE, CameraPermissionRule.onTap(hasCamera = false, granted = false))
        assertEquals(CameraStep.UNAVAILABLE, CameraPermissionRule.onTap(hasCamera = false, granted = true))
    }

    /** granted, rationale before, rationale after, refused before → step, refused once (what is kept). */
    @Test
    fun theAnswerTable() {
        val table = listOf(
            // Allowed, whatever came before: the refusal is forgotten.
            listOf(true, false, false, false) to CameraAnswer(CameraStep.OPEN, false),
            listOf(true, true, false, true) to CameraAnswer(CameraStep.OPEN, false),
            // First refusal: Android would ask again.
            listOf(false, false, true, false) to CameraAnswer(CameraStep.REFUSED, true),
            // Refused again while asking was still possible.
            listOf(false, true, true, true) to CameraAnswer(CameraStep.REFUSED, true),
            // Dismissed (Back, a tap outside) on a permission never refused: ask again next time.
            listOf(false, false, false, false) to CameraAnswer(CameraStep.REFUSED, false),
            // Second refusal ("don't ask again"): the rationale was shown before, not any more.
            listOf(false, true, false, true) to CameraAnswer(CameraStep.BLOCKED, true),
            listOf(false, true, false, false) to CameraAnswer(CameraStep.BLOCKED, true),
            // Already blocked: Android answers at once, without a dialog.
            listOf(false, false, false, true) to CameraAnswer(CameraStep.BLOCKED, true),
        )
        for ((input, expected) in table) {
            val (granted, before, after, refused) = input
            assertEquals("$input", expected, CameraPermissionRule.onAnswer(granted, canAskBefore = before, canAskAfter = after, refusedBefore = refused))
        }
    }

    @Test
    fun twoDismissalsInARowStayAskable() {
        var refused = false
        repeat(2) {
            val answer = CameraPermissionRule.onAnswer(granted = false, canAskBefore = false, canAskAfter = false, refusedBefore = refused)
            assertEquals(CameraStep.REFUSED, answer.step)
            refused = answer.refusedOnce
        }
    }

    @Test
    fun aFailedLaunchGetsTheScreensUnavailableMessage() {
        assertEquals(CameraStep.UNAVAILABLE, CameraPermissionRule.onLaunchFailed())
        assertFalse(CameraPermissionRule.offersSettings(CameraPermissionRule.onLaunchFailed()))
    }

    @Test
    fun onlyABlockedPermissionOffersTheSettings() {
        assertTrue(CameraPermissionRule.offersSettings(CameraStep.BLOCKED))
        for (s in CameraStep.entries - CameraStep.BLOCKED) assertFalse(CameraPermissionRule.offersSettings(s))
    }

    @Test
    fun aRefusalIsForgottenOnceThePermissionIsSeenHeld() {
        assertFalse(CameraPermissionRule.refusalKept(granted = true, refusedBefore = true))
        assertFalse(CameraPermissionRule.refusalKept(granted = true, refusedBefore = false))
        assertTrue(CameraPermissionRule.refusalKept(granted = false, refusedBefore = true))
        assertFalse(CameraPermissionRule.refusalKept(granted = false, refusedBefore = false))
    }

    @Test
    fun allowedThenRevokedInTheSettingsADismissedDialogIsNotBlocked() {
        // Refused once in the app's dialog.
        var refused = CameraPermissionRule.onAnswer(granted = false, canAskBefore = false, canAskAfter = true, refusedBefore = false).refusedOnce
        assertTrue(refused)
        // Allowed in Android's settings: the next tap sees it held and opens.
        refused = CameraPermissionRule.refusalKept(granted = true, refusedBefore = refused)
        assertEquals(CameraStep.OPEN, CameraPermissionRule.onTap(hasCamera = true, granted = true))
        // Revoked there later (Android resets the rationale): the tap asks, and the dialog is dismissed.
        refused = CameraPermissionRule.refusalKept(granted = false, refusedBefore = refused)
        assertEquals(CameraStep.ASK, CameraPermissionRule.onTap(hasCamera = true, granted = false))
        val answer = CameraPermissionRule.onAnswer(granted = false, canAskBefore = false, canAskAfter = false, refusedBefore = refused)
        assertEquals(CameraStep.REFUSED, answer.step)
        assertFalse(CameraPermissionRule.offersSettings(answer.step))
    }

    @Test
    fun grantedInTheSettingsTheNextTapOpens() {
        // Blocked, then allowed in Android's settings: the next tap checks again and opens, no restart.
        assertEquals(CameraStep.BLOCKED, CameraPermissionRule.onAnswer(granted = false, canAskBefore = false, canAskAfter = false, refusedBefore = true).step)
        assertEquals(CameraStep.OPEN, CameraPermissionRule.onTap(hasCamera = true, granted = true))
    }
}
