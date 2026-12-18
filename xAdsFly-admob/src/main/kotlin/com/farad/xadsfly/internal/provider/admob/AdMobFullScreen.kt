package com.farad.xadsfly.internal.provider.admob

import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderFullScreenAdListener
import com.farad.xadsfly.spi.ProviderResult
import com.google.android.libraries.ads.mobile.sdk.common.Ad
import com.google.android.libraries.ads.mobile.sdk.common.AdEventCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun <T : Ad, A : ProviderAd> loadAdMobFullScreen(
    adId: String,
    format: AdFormat,
    load: (AdRequest, AdLoadCallback<T>) -> Unit,
    wrap: (T) -> A,
): ProviderResult<A> = suspendCancellableCoroutine { continuation ->
    load(AdRequest.Builder(adId).build(), object : AdLoadCallback<T> {
        override fun onAdLoaded(ad: T) {
            mainHandler.post {
                val loaded = wrap(ad)
                if (continuation.isActive) {
                    continuation.resume(ProviderResult.Success(loaded)) { _, _, _ ->
                        mainHandler.post(loaded::discardUnclaimed)
                    }
                } else {
                    loaded.discardUnclaimed()
                }
            }
        }

        override fun onAdFailedToLoad(adError: LoadAdError) {
            mainHandler.post {
                if (continuation.isActive) continuation.resume(adError.toProviderFailure(format))
            }
        }
    })
}

internal fun ProviderAd.discardUnclaimed() {
    try {
        destroy()
    } catch (_: RuntimeException) {
        // The provider completed the request after its owner had cancelled it.
    }
}

internal open class AdMobFullScreenEvents(
    private val formatName: String,
    private val isCurrent: () -> Boolean,
    private val listener: ProviderFullScreenAdListener,
) : AdEventCallback {
    override fun onAdImpression() = dispatch(listener::onImpression)

    override fun onAdClicked() = dispatch(listener::onClicked)

    override fun onAdDismissedFullScreenContent() = dispatch(listener::onDismissed)

    override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = dispatch {
        listener.onShowFailed(
            ProviderResult.Failure(
                AdsError(AdsErrorCode.SHOW_FAILED, "AdMob could not show the $formatName.", AdNetwork.ADMOB),
                diagnosticMessage = "AdMob $formatName show failed with ${fullScreenContentError.code}.",
            ),
        )
    }

    fun dispatch(event: () -> Unit) {
        mainHandler.post { if (isCurrent()) event() }
    }
}
