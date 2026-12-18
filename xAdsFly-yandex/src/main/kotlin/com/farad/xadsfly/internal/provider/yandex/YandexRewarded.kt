package com.farad.xadsfly.internal.provider.yandex

import android.app.Activity
import android.content.Context
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderResult
import com.farad.xadsfly.spi.ProviderRewardedAd
import com.farad.xadsfly.spi.ProviderRewardedAdListener
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.rewarded.Reward
import com.yandex.mobile.ads.rewarded.RewardedAd
import com.yandex.mobile.ads.rewarded.RewardedAdEventListener
import com.yandex.mobile.ads.rewarded.RewardedAdLoadResult
import com.yandex.mobile.ads.rewarded.RewardedAdLoader
import kotlinx.coroutines.CancellationException

internal suspend fun loadYandexRewarded(
    applicationContext: Context,
    adId: String,
): ProviderResult<ProviderRewardedAd> {
    // Cancellation targets the entire loader, so each request owns its loader.
    val loader = RewardedAdLoader(applicationContext)
    return try {
        when (val result = loader.loadAd(AdRequest.Builder(adId).build())) {
            is RewardedAdLoadResult.Success -> ProviderResult.Success(YandexRewarded(result.ad))
            is RewardedAdLoadResult.Failure -> result.error.toProviderFailure(AdFormat.REWARDED)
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

private class YandexRewarded(private var ad: RewardedAd?) : ProviderRewardedAd {
    override fun show(activity: Activity, listener: ProviderRewardedAdListener) {
        val current = checkNotNull(ad) { "Rewarded ad resources were released." }
        current.setAdEventListener(object : RewardedAdEventListener {
            override fun onAdShown() = Unit

            override fun onAdImpression(impressionData: ImpressionData?) = dispatch(listener::onImpression)

            override fun onAdClicked() = dispatch(listener::onClicked)

            override fun onRewarded(reward: Reward) = dispatch(listener::onRewarded)

            override fun onAdDismissed() = dispatch(listener::onDismissed)

            override fun onAdFailedToShow(adError: AdError) = dispatch {
                listener.onShowFailed(
                    ProviderResult.Failure(
                        AdsError(AdsErrorCode.SHOW_FAILED, "Yandex could not show the rewarded ad.", AdNetwork.YANDEX),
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
