package com.farad.xadsfly.internal.provider.tapsell

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.core.view.isEmpty
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsAudience
import com.farad.xadsfly.AdsConsent
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.internal.BannerHostSize
import com.farad.xadsfly.internal.isVisibleWithin
import com.farad.xadsfly.internal.useInlineMedia
import com.farad.xadsfly.spi.AdProviderAdapter
import com.farad.xadsfly.spi.ManifestMetadata
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderResult
import ir.tapsell.mediation.Tapsell
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal class TapsellAdapter : AdProviderAdapter {
    override val network = AdNetwork.TAPSELL
    override val supportedFormats = setOf(AdFormat.BANNER, AdFormat.NATIVE, AdFormat.INTERSTITIAL, AdFormat.REWARDED)

    private var consent = AdsConsent(canRequestAds = false)
    private var appliedPersonalization: Boolean? = null
    private var initialization: CompletableDeferred<Unit>? = null

    override fun validate(applicationContext: Context): AdsError? =
        if (ManifestMetadata.read(applicationContext, TAPSELL_APP_KEY) == null) {
            AdsError(AdsErrorCode.INVALID_CONFIG, "Missing Tapsell application key in the manifest.", network)
        } else {
            null
        }

    override suspend fun initialize(applicationContext: Context): ProviderResult<Unit> {
        if (!consent.canRequestAds) {
            return tapsellFailure(AdsErrorCode.CONSENT_REQUIRED, "Consent does not permit Tapsell initialization.")
        }
        if (ManifestMetadata.read(applicationContext, TAPSELL_APP_KEY) == null) {
            return tapsellFailure(AdsErrorCode.INVALID_CONFIG, "Missing Tapsell application key in the manifest.")
        }

        val ready = try {
            initialization ?: CompletableDeferred<Unit>().also { completion ->
                // The listener needs the components set up by initialize(). It also works after completion.
                Tapsell.initialize(applicationContext)
                Tapsell.setInitializationListener { completion.complete(Unit) }
                initialization = completion
            }
        } catch (error: RuntimeException) {
            return tapsellFailure(
                AdsErrorCode.NOT_INITIALIZED,
                "Could not initialize Tapsell.",
                "Tapsell initialization raised ${error.javaClass.simpleName}.",
            )
        }

        // Keep a single SDK listener even if waiting for it is cancelled or times out.
        if (withTimeoutOrNull(INITIALIZATION_TIMEOUT_MS) { ready.await() } == null) {
            return tapsellFailure(AdsErrorCode.TIMEOUT, "Tapsell initialization timed out.")
        }
        return updateSdkConsent()
    }

    override fun applyRequestPolicy(consent: AdsConsent, audience: AdsAudience): ProviderResult<Unit> {
        this.consent = consent
        return if (initialization?.isCompleted == true) updateSdkConsent() else ProviderResult.Success(Unit)
    }

    private fun updateSdkConsent(): ProviderResult<Unit> {
        val personalizedAds = consent.personalizedAds
        val choice = when {
            !consent.canRequestAds -> false
            personalizedAds != null -> personalizedAds
            appliedPersonalization == true -> false
            else -> null
        }
        if (choice == null || choice == appliedPersonalization) return ProviderResult.Success(Unit)

        return try {
            Tapsell.setUserConsent(choice)
            appliedPersonalization = choice
            ProviderResult.Success(Unit)
        } catch (error: RuntimeException) {
            tapsellFailure(
                AdsErrorCode.UNKNOWN,
                "Could not apply Tapsell consent.",
                "Tapsell consent update raised ${error.javaClass.simpleName}.",
            )
        }
    }

    override fun isAvailable(format: AdFormat): Boolean =
        consent.canRequestAds && initialization?.isCompleted == true && format in supportedFormats

    override fun canRetryInitialization(): Boolean = initialization?.isCompleted == true

    override suspend fun loadBanner(
        activity: Activity,
        container: ViewGroup,
        adId: String,
        size: AdBannerSize,
        hostSize: BannerHostSize,
        listener: ProviderAdListener,
    ) = loadTapsellBanner(activity, container, adId, size, hostSize, listener)

    override fun createNativeViews(layout: NativeAdLayout, container: ViewGroup): NativeAdViews {
        val views = super.createNativeViews(layout, container)
        require(views.callToAction == null || views.callToAction is Button) {
            "Tapsell needs a Button for the native call to action."
        }
        val inlineMedia = views.useInlineMedia()
        val media = inlineMedia ?: views.mediaContainer
        if (media != null) {
            require(media.isEmpty() && media.isVisibleWithin(views.root)) {
                "Tapsell needs an empty, visible native media container."
            }
        }
        if (inlineMedia == null) return views

        views.icon?.visibility = View.GONE
        return views.copy(icon = null, mediaContainer = inlineMedia)
    }

    override suspend fun loadNative(activity: Activity, adId: String) = loadTapsellNative(adId)

    override suspend fun loadInterstitial(applicationContext: Context, adId: String) = loadTapsellInterstitial(adId)

    override suspend fun loadRewarded(applicationContext: Context, adId: String) = loadTapsellRewarded(adId)

    private companion object {
        const val TAPSELL_APP_KEY = "ir.tapsell.mediation.APPLICATION_KEY"
        const val INITIALIZATION_TIMEOUT_MS = 20_000L
    }
}
