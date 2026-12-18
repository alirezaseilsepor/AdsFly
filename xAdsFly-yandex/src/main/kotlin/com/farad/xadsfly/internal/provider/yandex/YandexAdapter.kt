package com.farad.xadsfly.internal.provider.yandex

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
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.internal.BannerHostSize
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.AdProviderAdapter
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderResult
import com.yandex.mobile.ads.common.YandexAds
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

internal class YandexAdapter : AdProviderAdapter {
    override val network = AdNetwork.YANDEX
    override val supportedFormats = setOf(AdFormat.BANNER, AdFormat.NATIVE, AdFormat.INTERSTITIAL, AdFormat.REWARDED)

    private var canRequestAds = false
    private var explicitUserConsent: Boolean? = null
    private var initialized = false

    override suspend fun initialize(applicationContext: Context): ProviderResult<Unit> {
        if (!canRequestAds) {
            return failure(AdsErrorCode.CONSENT_REQUIRED, "Consent does not permit Yandex initialization.")
        }
        if (initialized) return ProviderResult.Success(Unit)

        return try {
            suspendCancellableCoroutine { continuation ->
                YandexAds.setLocationTracking(false)
                YandexAds.initialize(applicationContext) {
                    mainHandler.post {
                        initialized = true
                        if (continuation.isActive) continuation.resume(ProviderResult.Success(Unit))
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: RuntimeException) {
            failure(
                AdsErrorCode.UNKNOWN,
                "Could not initialize Yandex Mobile Ads.",
                "Yandex initialization raised ${error.javaClass.simpleName}.",
            )
        }
    }

    override fun applyRequestPolicy(consent: AdsConsent, audience: AdsAudience): ProviderResult<Unit> {
        // Yandex reads CMP-provided TCF data itself. Its boolean setter represents an explicit choice.
        val personalizedAds = consent.personalizedAds
        val choice = when {
            personalizedAds != null -> consent.canRequestAds && personalizedAds
            explicitUserConsent == true -> false
            else -> null
        }

        return try {
            YandexAds.setAgeRestricted(audience == AdsAudience.CHILD)
            if (choice != null && choice != explicitUserConsent) {
                YandexAds.setUserConsent(choice)
                explicitUserConsent = choice
            }
            canRequestAds = consent.canRequestAds
            ProviderResult.Success(Unit)
        } catch (error: RuntimeException) {
            canRequestAds = false
            failure(
                AdsErrorCode.UNKNOWN,
                "Could not apply the Yandex request policy.",
                "Yandex request policy update raised ${error.javaClass.simpleName}.",
            )
        }
    }

    override fun isAvailable(format: AdFormat): Boolean = initialized && format in supportedFormats

    override suspend fun loadBanner(
        activity: Activity,
        container: ViewGroup,
        adId: String,
        size: AdBannerSize,
        hostSize: BannerHostSize,
        listener: ProviderAdListener,
    ) = loadYandexBanner(activity, container, adId, size, hostSize, listener)

    override fun createNativeViews(layout: NativeAdLayout, container: ViewGroup) =
        layout.inflateYandexViews(container)

    override suspend fun loadNative(activity: Activity, adId: String) = loadYandexNative(activity.applicationContext, adId)

    override suspend fun loadInterstitial(applicationContext: Context, adId: String) =
        loadYandexInterstitial(applicationContext, adId)

    override suspend fun loadRewarded(applicationContext: Context, adId: String) =
        loadYandexRewarded(applicationContext, adId)

    private fun failure(code: AdsErrorCode, message: String, diagnostic: String? = null) =
        ProviderResult.Failure(AdsError(code, message, network), diagnosticMessage = diagnostic)
}
