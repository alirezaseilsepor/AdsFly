package com.farad.xadsfly.internal.provider.admob

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsAudience
import com.farad.xadsfly.AdsConsent
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.BannerHostSize
import com.farad.xadsfly.spi.AdProviderAdapter
import com.farad.xadsfly.spi.ManifestMetadata
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderResult
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.AgeRestrictedTreatment
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration.MaxAdContentRating
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration.PublisherPrivacyPersonalizationState
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ADMOB_APP_ID = "com.google.android.gms.ads.APPLICATION_ID"

internal class AdMobAdapter : AdProviderAdapter {
    override val network = AdNetwork.ADMOB
    override val supportedFormats = setOf(AdFormat.BANNER, AdFormat.NATIVE, AdFormat.INTERSTITIAL, AdFormat.REWARDED)
    @Volatile private var consent = AdsConsent(canRequestAds = false)
    @Volatile private var audience = AdsAudience.GENERAL

    override fun validate(applicationContext: Context): AdsError? =
        if (ManifestMetadata.read(applicationContext, ADMOB_APP_ID) == null) {
            AdsError(AdsErrorCode.INVALID_CONFIG, "Missing AdMob application ID in the manifest.", network)
        } else {
            null
        }

    override suspend fun initialize(applicationContext: Context): ProviderResult<Unit> {
        val appId = ManifestMetadata.read(applicationContext, ADMOB_APP_ID)
            ?: return failure(AdsErrorCode.INVALID_CONFIG, "Missing AdMob application ID in the manifest.")
        val initialPolicy = withContext(Dispatchers.IO) {
            val currentConsent = consent
            val currentAudience = audience
            if (!currentConsent.canRequestAds) return@withContext null
            val config = InitializationConfig.Builder(appId)
                .setRequestConfiguration(requestConfiguration(currentConsent, currentAudience))
                .build()
            MobileAds.initialize(applicationContext, config)
            currentConsent to currentAudience
        } ?: return failure(AdsErrorCode.CONSENT_REQUIRED, "Consent does not permit AdMob initialization.")

        if (consent != initialPolicy.first || audience != initialPolicy.second) {
            MobileAds.setRequestConfiguration(requestConfiguration(consent, audience))
        }
        return ProviderResult.Success(Unit)
    }

    override fun isAvailable(format: AdFormat): Boolean = MobileAds.isInitialized && format in supportedFormats

    override fun applyRequestPolicy(consent: AdsConsent, audience: AdsAudience): ProviderResult<Unit> {
        this.consent = consent
        this.audience = audience
        if (MobileAds.isInitialized) MobileAds.setRequestConfiguration(requestConfiguration(consent, audience))
        return ProviderResult.Success(Unit)
    }

    override suspend fun loadBanner(
        activity: Activity,
        container: ViewGroup,
        adId: String,
        size: AdBannerSize,
        hostSize: BannerHostSize,
        listener: ProviderAdListener,
    ): ProviderResult<ProviderAd> = loadAdMobBanner(activity, container, adId, size, hostSize, listener)

    override suspend fun loadNative(activity: Activity, adId: String) = loadAdMobNative(activity, adId)

    override suspend fun loadInterstitial(applicationContext: Context, adId: String) = loadAdMobInterstitial(adId)

    override suspend fun loadRewarded(applicationContext: Context, adId: String) = loadAdMobRewarded(adId)

    private fun failure(code: AdsErrorCode, message: String) = ProviderResult.Failure(AdsError(code, message, network))

    private fun requestConfiguration(consent: AdsConsent, audience: AdsAudience): RequestConfiguration {
        val personalization = when {
            audience != AdsAudience.GENERAL || !consent.canRequestAds || consent.personalizedAds == false ->
                PublisherPrivacyPersonalizationState.DISABLED
            consent.personalizedAds == true -> PublisherPrivacyPersonalizationState.ENABLED
            else -> PublisherPrivacyPersonalizationState.DEFAULT
        }
        return RequestConfiguration.Builder()
            .setPublisherPrivacyPersonalizationState(personalization)
            .setAgeRestrictedTreatment(
                when (audience) {
                    AdsAudience.CHILD -> AgeRestrictedTreatment.CHILD
                    AdsAudience.TEEN -> AgeRestrictedTreatment.TEEN
                    AdsAudience.GENERAL -> AgeRestrictedTreatment.UNSPECIFIED
                },
            )
            .setMaxAdContentRating(
                when (audience) {
                    AdsAudience.CHILD -> MaxAdContentRating.MAX_AD_CONTENT_RATING_G
                    AdsAudience.TEEN -> MaxAdContentRating.MAX_AD_CONTENT_RATING_T
                    AdsAudience.GENERAL -> MaxAdContentRating.MAX_AD_CONTENT_RATING_UNSPECIFIED
                },
            )
            .setCoarseLocationCollectionEnabled(false)
            .build()
    }
}
