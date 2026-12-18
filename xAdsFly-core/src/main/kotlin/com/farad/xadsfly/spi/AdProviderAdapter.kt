package com.farad.xadsfly.spi

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import androidx.annotation.RestrictTo
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsAudience
import com.farad.xadsfly.AdsConsent
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.internal.BannerHostSize
import com.farad.xadsfly.internal.inflateViews

/**
 * One network integration. Calls enter on the main thread and each adapter handles any additional
 * thread requirements of its SDK. Provider events are delivered to the core on the main thread.
 *
 * Each load owns its own attempt. Cancellation propagates to the caller, and the adapter releases
 * any resources it still owns, including ads delivered after cancellation. A successful result
 * transfers ownership of its [ProviderAd] to the caller. An [Activity] belongs to its request
 * and is never retained by the adapter across requests.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface AdProviderAdapter {
    val network: AdNetwork

    /** Formats this adapter can handle, regardless of its initialization status. */
    val supportedFormats: Set<AdFormat>

    /** Validates provider-specific app metadata without initializing the third-party SDK. */
    fun validate(applicationContext: Context): AdsError? = null

    suspend fun initialize(applicationContext: Context): ProviderResult<Unit>

    /** Whether a timed-out initialization can finish now without waiting for the SDK again. */
    fun canRetryInitialization(): Boolean = false

    /** Whether the network is ready and supports [format]. */
    fun isAvailable(format: AdFormat): Boolean

    /**
     * Makes the audience and privacy choices effective before the next load.
     * The core disables personalization for [AdsAudience.CHILD] and [AdsAudience.TEEN].
     */
    fun applyRequestPolicy(consent: AdsConsent, audience: AdsAudience): ProviderResult<Unit>

    /**
     * Loads and starts rendering a banner in the SDK-owned [container]. Failures before the
     * banner is ready are returned as results. The [listener] receives subsequent display events.
     */
    suspend fun loadBanner(
        activity: Activity,
        container: ViewGroup,
        adId: String,
        size: AdBannerSize,
        hostSize: BannerHostSize,
        listener: ProviderAdListener,
    ): ProviderResult<ProviderAd>

    suspend fun loadNative(activity: Activity, adId: String): ProviderResult<ProviderNativeAd>

    fun supportsNativeLayout(layout: NativeAdLayout): Boolean = AdFormat.NATIVE in supportedFormats

    fun createNativeViews(layout: NativeAdLayout, container: ViewGroup): NativeAdViews = layout.inflateViews(container)

    suspend fun loadInterstitial(
        applicationContext: Context,
        adId: String,
    ): ProviderResult<ProviderInterstitialAd>

    suspend fun loadRewarded(
        applicationContext: Context,
        adId: String,
    ): ProviderResult<ProviderRewardedAd>
}
