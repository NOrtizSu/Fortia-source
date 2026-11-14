package com.enjoyyourtime.globalfitness.ads

import org.junit.Assert.assertEquals
import org.junit.Test

/** No ad is requested before the "remove ads" entitlement is known, the consent allows it and the onboarding is over. */
class AdsGateTest {
    @Test
    fun theSdkStartsOnlyWithConsentAKnownNonPremiumEntitlementAndAfterTheOnboarding() {
        for (consent in listOf(false, true)) {
            for (premium in listOf(false, true)) {
                for (known in listOf(false, true)) {
                    for (onboarded in listOf(false, true)) {
                        val noAds = AdsGate.noAds(premium, known)
                        val expected = consent && known && !premium && onboarded
                        assertEquals("consent=$consent premium=$premium known=$known onboarded=$onboarded", expected, AdsGate.mayInitialize(consent, noAds, onboarded))
                        for (ready in listOf(false, true)) {
                            assertEquals(ready && known && !premium, AdsGate.bannerAllowed(ready, noAds))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun anUnknownEntitlementMeansNoAds() {
        assertEquals(true, AdsGate.noAds(premium = false, entitlementKnown = false))
        assertEquals(false, AdsGate.noAds(premium = false, entitlementKnown = true))
        assertEquals(true, AdsGate.noAds(premium = true, entitlementKnown = true))
    }
}
