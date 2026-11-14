package com.enjoyyourtime.globalfitness.wearable

import com.enjoyyourtime.globalfitness.scale.Bytes
import com.enjoyyourtime.globalfitness.scale.MatchConfidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WearableAdvertFilterTest {
    private val registry = AllWearables.registry()

    /** Every driver of the app, counting how often a driver is asked to match (one detect = drivers.size calls). */
    private class Counting(private val driver: WearableDriver, private val calls: IntArray) : WearableDriver by driver {
        override fun match(device: WearableSighting): MatchConfidence? {
            calls[0]++
            return driver.match(device)
        }
    }

    private fun adv(address: String, name: String?, rssi: Int = -55, services: List<Int> = emptyList()) =
        WearableSighting(address, name, rssi = rssi, serviceUuids = services.map { Bytes.uuid16(it) })

    @Test
    fun unknownDevicesAreDroppedRecognisedOnesAlwaysPass() {
        val filter = WearableAdvertFilter(registry)
        assertFalse(filter.mayMatter(adv("B0:00:00:00:00:01", "Headphones"), 0))
        assertFalse(filter.mayMatter(adv("B0:00:00:00:00:02", null), 0))
        assertTrue(filter.mayMatter(adv("B0:00:00:00:00:03", "Amazfit Bip 5"), 0))
        // The same device in an advertisement without its name (a scan response missing): still passes.
        assertTrue(filter.mayMatter(adv("b0:00:00:00:00:03", null), 10))
    }

    @Test
    fun aNameArrivingLaterIsRecognisedAtTheNextAttempt() {
        val filter = WearableAdvertFilter(registry, rematchIntervalMs = 2_000)
        val address = "B1:00:00:00:00:01"
        assertFalse(filter.mayMatter(adv(address, null), 0))
        // Within the detector's re-match interval the detector ignored it too.
        assertFalse(filter.mayMatter(adv(address, "Amazfit Bip 5"), 1_000))
        assertTrue(filter.mayMatter(adv(address, "Amazfit Bip 5"), 2_000))
        assertTrue(filter.mayMatter(adv(address, null), 2_100))
    }

    /** A crowd of phones, headphones, bands and watches, some advertising without their name now and then. */
    private fun crowd(random: Random, count: Int, devices: Int = 24): List<WearableSighting> {
        val names = listOf("Amazfit Bip 5", "Xiaomi Smart Band 9 3A7F", "InfiniTime", "Bangle.js 1a2b", "Headphones", "Galaxy S24", null, "Strap")
        return List(count) {
            val device = random.nextInt(devices)
            val name = names[device % names.size].takeIf { random.nextInt(4) != 0 }
            val services = if (device % names.size == 7) listOf(0x180D) else emptyList()
            adv("C0:00:00:00:%02X:%02X".format(device / 256, device % 256), name, rssi = -40 - random.nextInt(50), services = services)
        }
    }

    @Test
    fun theDetectorDecidesExactlyAsWithoutTheFilter() {
        for (seed in 1..30) {
            val sightings = crowd(Random(seed), 600)
            val plain = WearableDetector(registry)
            val filtered = WearableDetector(registry)
            val filter = WearableAdvertFilter(registry)
            sightings.forEachIndexed { i, s ->
                val now = i * 37L
                val expected = plain.onSighting(s, now, emptySet(), emptySet())
                if (filter.mayMatter(s, now)) {
                    assertEquals("seed $seed #$i", expected, filtered.onSighting(s, now, emptySet(), emptySet()))
                } else {
                    // Dropped early: the detector ignored it.
                    assertEquals("seed $seed #$i", WearableDetection.Ignored, expected)
                }
            }
            assertEquals(plain.detected(sightings.size * 37L), filtered.detected(sightings.size * 37L))
        }
    }

    @Test
    fun theFilterCostsNoMoreMatchingThanTheDetectorAlone() {
        // 50 devices nearby, about 10 advertisements a second each, for 20 s.
        val sightings = crowd(Random(7), 10_000, devices = 50)
        val alone = IntArray(1)
        val withFilter = IntArray(1)
        val plain = WearableDetector(WearableRegistry(registry.drivers.map { Counting(it, alone) }))
        val countingRegistry = WearableRegistry(registry.drivers.map { Counting(it, withFilter) })
        val filtered = WearableDetector(countingRegistry)
        val filter = WearableAdvertFilter(countingRegistry)
        val recognised = HashSet<String>()
        sightings.forEachIndexed { i, s ->
            val now = i * 2L
            plain.onSighting(s, now, emptySet(), emptySet())
            if (filter.mayMatter(s, now)) {
                recognised += s.address
                filtered.onSighting(s, now, emptySet(), emptySet())
            }
        }
        val drivers = registry.drivers.size
        // At most one extra match per device the first time it is recognised.
        assertTrue("${withFilter[0] / drivers} vs ${alone[0] / drivers}", withFilter[0] <= alone[0] + recognised.size * drivers)
        // And far fewer than one match per advertisement.
        assertTrue(withFilter[0] / drivers < sightings.size / 5)
    }
}
