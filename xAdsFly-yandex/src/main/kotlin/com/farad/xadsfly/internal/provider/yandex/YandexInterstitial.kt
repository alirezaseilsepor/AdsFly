package com.farad.xadsfly.internal.provider.yandex

import android.app.Activity
import android.content.Context
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderFullScreenAdListener
import com.farad.xadsfly.spi.ProviderInterstitialAd
import com.farad.xadsfly.spi.ProviderResult
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.interstitial.InterstitialAd
import com.yandex.mobile.ads.interstitial.InterstitialAdEventListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoadResult
import com.yandex.mobile.ads.interstitial.InterstitialAdLoader
import kotlinx.coroutines.CancellationException

internal suspend fun loadYandexInterstitial(
    applicationContext: Context,
    adId: String,
): ProviderResult<ProviderInterstitialAd> {
    // Cancellation targets the entire loader, so each request owns its loader.
    val loader = InterstitialAdLoader(applicationContext)
    return try {
        when (val result = loader.loadAd(AdRequest.Builder(adId).build())) {
            is InterstitialAdLoadResult.Success -> ProviderResult.Success(YandexInterstitial(result.ad))
            is InterstitialAdLoadResult.Failure -> result.error.toProviderFailure(AdFormat.INTERSTITIAL)
        }
    } catch (cancellation: CancellationException) {
        try {
            loader.cancelLoading()
        } catch (_: RuntimeException) {
            // Preserve cancellation even if Yandex fails to release the request.
        }
        throw cancellation
    }
}

private class YandexInterstitial(private var ad: InterstitialAd?) : ProviderInterstitialAd {
    override fun show(activity: Activity, listener: ProviderFullScreenAdListener) {
        val current = checkNotNull(ad) { "Interstitial resources were released." }
        current.setAdEventListener(object : InterstitialAdEventListener {
            override fun onAdShown() = Unit

            override fun onAdImpression(impressionData: ImpressionData?) = dispatch(listener::onImpression)

            override fun onAdClicked() = dispatch(listener::onClicked)

            override fun onAdDismissed() = dispatch(listener::onDismissed)

            override fun onAdFailedToShow(adError: AdError) = dispatch {
                listener.onShowFailed(
                    ProviderResult.Failure(
                        AdsError(AdsErrorCode.SHOW_FAILED, "Yandex could not show the interstitial.", AdNetwork.YANDEX),
                    ),
                )
            }

            private fun dispatch(event: () -> Unit) {
                mainHandler.post { if (ad === current) event() }
            }
        })
        current.show(activity)
    }

    override fun destroy() {
        val current = ad ?: return
        ad = null
        current.setAdEventListener(null)
    }
}
