package com.farad.xadsfly.internal.provider.admob

import android.app.Activity
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.spi.ProviderResult
import com.farad.xadsfly.spi.ProviderRewardedAd
import com.farad.xadsfly.spi.ProviderRewardedAdListener
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAd
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAdEventCallback

internal suspend fun loadAdMobRewarded(adId: String): ProviderResult<ProviderRewardedAd> =
    loadAdMobFullScreen(adId, AdFormat.REWARDED, RewardedAd::load, ::AdMobRewarded)

private class AdMobRewarded(private var ad: RewardedAd?) : ProviderRewardedAd {
    override fun show(activity: Activity, listener: ProviderRewardedAdListener) {
        val current = checkNotNull(ad) { "Rewarded ad resources were released." }
        val events = object : AdMobFullScreenEvents("rewarded ad", { ad === current }, listener), RewardedAdEventCallback {}
        current.adEventCallback = events
        current.show(activity) { events.dispatch(listener::onRewarded) }
    }

    override fun destroy() {
        val current = ad ?: return
        ad = null
        try {
            current.adEventCallback = null
        } finally {
            current.destroy()
        }
    }
}
