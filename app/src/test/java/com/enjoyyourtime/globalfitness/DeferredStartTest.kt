package com.enjoyyourtime.globalfitness

import com.enjoyyourtime.globalfitness.DeferredStart.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeferredStartTest {
    /** A main thread: posted messages run when [runAll] says so, one at a time, in order. */
    private class Looper {
        val queue = ArrayDeque<() -> Unit>()
        var messages = 0

        fun post(message: () -> Unit) {
            queue.addLast(message)
        }

        fun runAll() {
            while (queue.isNotEmpty()) {
                messages++
                queue.removeFirst()()
            }
        }
    }

    /** What the container's modules record when built (each message builds one). */
    private class Modules(private val looper: Looper) : DeferredStart.Modules {
        val built = mutableListOf<String>()
        val messageOf = mutableMapOf<String, Int>()

        private fun build(name: String) {
            built += name
            messageOf[name] = looper.messages
        }

        override fun billing() = build("billing")
        override fun account() = build("account")
        override fun cloudSync() = build("cloudSync")
        override fun ads() = build("ads")
        override fun reviews() = build("reviews")
        override fun wearables() = build("wearables")
    }

    private val looper = Looper()
    private val modules = Modules(looper)
    private val deferred = DeferredStart(looper::post, modules)

    @Test
    fun eachStepBuildsItsModuleOnceInItsOwnMessageInOrder() {
        deferred.start(DeferredStart.ORDER)
        deferred.start(DeferredStart.ORDER)
        assertTrue("nothing is built at once", modules.built.isEmpty())
        looper.runAll()
        assertEquals(listOf("billing", "account", "cloudSync", "ads", "reviews", "wearables"), modules.built)
        assertEquals("one module per message", modules.built.size, modules.messageOf.values.toSet().size)
    }

    @Test
    fun theAdsAreNeverBuiltBeforeThePurchaseNorTheCloudSyncBeforeTheAccount() {
        // Whatever is asked first and in which order.
        deferred.start(listOf(Step.WEARABLES, Step.ADS, Step.CLOUD_SYNC, Step.REVIEWS, Step.ACCOUNT, Step.BILLING))
        looper.runAll()
        assertTrue(modules.built.indexOf("billing") < modules.built.indexOf("ads"))
        assertTrue(modules.built.indexOf("account") < modules.built.indexOf("cloudSync"))
        assertTrue(modules.built.indexOf("ads") < modules.built.indexOf("reviews"))
    }

    @Test
    fun aProcessWithoutAScreenBuildsOnlyThePurchaseAndTheBackup() {
        assertEquals(listOf(Step.BILLING, Step.ACCOUNT, Step.CLOUD_SYNC), DeferredStart.WITHOUT_UI)
        deferred.start(DeferredStart.WITHOUT_UI)
        looper.runAll()
        assertEquals(listOf("billing", "account", "cloudSync"), modules.built)
        assertFalse("no ads, rating card or wearables: the screens keep neutral values", deferred.ready.value)

        // A screen opened later: the rest, each once.
        deferred.start(DeferredStart.ORDER)
        looper.runAll()
        assertEquals(listOf("billing", "account", "cloudSync", "ads", "reviews", "wearables"), modules.built)
        assertTrue(deferred.ready.value)
    }

    @Test
    fun readyOnlyAfterEveryModuleWasBuilt() {
        deferred.start(DeferredStart.ORDER)
        assertFalse(deferred.ready.value)
        while (looper.queue.size > 1) {
            looper.queue.removeFirst()()
            assertFalse(deferred.ready.value)
        }
        looper.runAll()
        assertEquals(6, modules.built.size)
        assertTrue(deferred.ready.value)
    }
}
