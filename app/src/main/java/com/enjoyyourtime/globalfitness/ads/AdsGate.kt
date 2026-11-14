package com.enjoyyourtime.globalfitness.ads

/**
 * When [AdsManager] may start the Mobile Ads SDK and show a banner: never before Google Play answered
 * whether the user owns "remove ads" (or its short timeout passed), never for premium users, never
 * without the UMP consent allowing ad requests, never during the first-launch onboarding.
 */
internal object AdsGate {
    /** Premium, or not known yet: no ads in both cases. */
    fun noAds(premium: Boolean, entitlementKnown: Boolean): Boolean = premium || !entitlementKnown

    /** The Mobile Ads SDK may be initialized (nothing is requested before). */
    fun mayInitialize(canRequestAds: Boolean, noAds: Boolean, onboardingCompleted: Boolean): Boolean =
        canRequestAds && !noAds && onboardingCompleted

    /** A banner may be requested ([adsReady]: consent obtained and SDK initialized). */
    fun bannerAllowed(adsReady: Boolean, noAds: Boolean): Boolean = adsReady && !noAds
}
