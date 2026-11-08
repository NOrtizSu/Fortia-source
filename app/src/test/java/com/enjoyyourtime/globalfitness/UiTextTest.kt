package com.enjoyyourtime.globalfitness

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.SocketTimeoutException

/** An error's detail for the user never shows a class name a release build renamed. */
class UiTextTest {
    /** One of the app's own classes: R8 renames it in a release build. */
    private class OwnError : Exception()

    @Test
    fun anErrorTellsItsMessageElseThePlatformsClassNameElseUnknown() {
        assertEquals(UiText.raw("disk I/O error"), UiText.detailOf(IllegalStateException("disk I/O error")))
        // No message (or a blank one): the platform's classes keep their names.
        assertEquals(UiText.raw("IllegalStateException"), UiText.detailOf(IllegalStateException()))
        assertEquals(UiText.raw("SocketTimeoutException"), UiText.detailOf(SocketTimeoutException(" ")))
        assertEquals(UiText.raw("UninitializedPropertyAccessException"), UiText.detailOf(UninitializedPropertyAccessException()))
        // The app's own: the generic words.
        assertEquals(UiText.res(R.string.common_error_unknown), UiText.detailOf(OwnError()))
    }
}
