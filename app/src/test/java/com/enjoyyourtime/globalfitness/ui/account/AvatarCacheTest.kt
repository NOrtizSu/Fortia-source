package com.enjoyyourtime.globalfitness.ui.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarCacheTest {
    private val photo = "https://lh3.googleusercontent.com/a/ACg8ocJexample=s96-c"

    @Test
    fun oneFilePerAddressWithoutTheAddressInItsName() {
        val name = AvatarCache.fileName(photo)
        assertEquals(name, AvatarCache.fileName(photo))
        assertNotEquals(name, AvatarCache.fileName("$photo&other"))
        assertTrue(name.matches(Regex("avatar_[0-9a-f]{32}")))
        assertFalse(name.contains("google"))
    }

    @Test
    fun aCopyIsUsedForAWeek() {
        val now = 1_000_000_000_000L
        assertTrue(AvatarCache.isFresh(now, now))
        assertTrue(AvatarCache.isFresh(now - AvatarCache.MAX_AGE_MS + 1, now))
        assertFalse(AvatarCache.isFresh(now - AvatarCache.MAX_AGE_MS, now))
        // A clock that went back: downloaded again.
        assertFalse(AvatarCache.isFresh(now + 60_000, now))
    }

    @Test
    fun decodedAtTheSizeShownNeverSmaller() {
        assertEquals(1, AvatarCache.sampleSize(96, 96, 144))
        assertEquals(1, AvatarCache.sampleSize(256, 256, 144))
        assertEquals(2, AvatarCache.sampleSize(400, 300, 144))
        assertEquals(8, AvatarCache.sampleSize(1200, 1200, 144))
        assertEquals(1, AvatarCache.sampleSize(0, 0, 144))
        for (w in listOf(50, 144, 300, 1000, 4000)) {
            val s = AvatarCache.sampleSize(w, w, 144)
            assertTrue(w / s >= minOf(w, 144))
        }
    }
}
