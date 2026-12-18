package com.farad.xadsfly

/**
 * Ad-request eligibility and the separately reported personalization preference.
 * A null [personalizedAds] means the consent source supplied no explicit preference.
 */
data class AdsConsent(
    val canRequestAds: Boolean,
    val personalizedAds: Boolean? = null,
)
