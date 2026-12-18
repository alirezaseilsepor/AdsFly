package com.farad.xadsfly

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import androidx.lifecycle.LifecycleOwner
import com.farad.xadsfly.internal.defaultAdsSdk

/**
 * Shared entry points for the four supported ad formats.
 * Public callbacks are delivered on the main thread.
 */
interface AdsFly {
    /**
     * Configures the SDK using the application context derived from [context]. The first valid
     * configuration is kept for the lifetime of the app process. Active adapters start after
     * consent permits requests. Declare `com.google.android.gms.ads.APPLICATION_ID` for AdMob in
     * the consuming app's manifest when using AdMob. When using Tapsell, declare
     * `ir.tapsell.mediation.APPLICATION_KEY` in the consuming app's manifest with the app key.
     * Its value can be supplied with a Gradle placeholder such as `TapsellMediationAppKey`.
     */
    fun initialize(context: Context, config: AdsConfig)

    /**
     * Enables or disables ads for the app. Ads are enabled by default and still require consent.
     * Disabling cancels pending requests, removes view ads, and releases unshown full-screen ads.
     * An already open full-screen ad can finish normally. After re-enabling, make new requests.
     */
    fun setAdsEnabled(enabled: Boolean)

    /** Updates ad eligibility and personalization. A changed decision invalidates existing view ad handles. */
    fun applyConsent(consent: AdsConsent)

    /**
     * Updates the app's audience policy for configured providers and invalidates loaded or visible
     * ads when the policy changes. New default requests use the configured provider priority.
     * Set the applicable audience before allowing requests.
     */
    fun applyAudience(audience: AdsAudience)

    /**
     * Loads and displays one banner in a dedicated [host].
     * The SDK measures the host after layout and owns only the views it adds.
     * Destroying [lifecycleOwner], when supplied, automatically destroys the handle.
     */
    fun showBanner(
        activity: Activity,
        host: ViewGroup,
        lifecycleOwner: LifecycleOwner? = null,
        size: AdBannerSize = AdBannerSize.Adaptive,
        source: AdSource = AdSource.Default,
        listener: AdViewListener = AdViewListener.None,
    ): AdHandle

    /**
     * Loads and displays one native ad in a dedicated [host] using [layout].
     * The SDK supplies [NativeAdLayout.Compact] by default. Use [NativeAdLayout.Media] for video.
     * Destroying [lifecycleOwner], when supplied, automatically destroys the handle.
     */
    fun showNative(
        activity: Activity,
        host: ViewGroup,
        lifecycleOwner: LifecycleOwner? = null,
        layout: NativeAdLayout = NativeAdLayout.Compact,
        source: AdSource = AdSource.Default,
        listener: AdViewListener = AdViewListener.None,
    ): AdHandle

    /**
     * Starts loading an interstitial and returns a handle for cancellation.
     * On success, the listener receives the same handle with the ability to show the ad.
     */
    fun loadInterstitial(
        source: AdSource = AdSource.Default,
        listener: AdLoadListener<InterstitialAdHandle>,
    ): AdHandle

    /**
     * Starts loading a rewarded ad and returns a handle for cancellation.
     * On success, the listener receives the same handle with the ability to show the ad.
     */
    fun loadRewarded(
        source: AdSource = AdSource.Default,
        listener: AdLoadListener<RewardedAdHandle>,
    ): AdHandle

    companion object : AdsFly by defaultAdsSdk
}
