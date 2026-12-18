package com.farad.xadsfly.internal.provider.admob

import android.app.Activity
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.spi.ProviderFullScreenAdListener
import com.farad.xadsfly.spi.ProviderInterstitialAd
import com.farad.xadsfly.spi.ProviderResult
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback

internal suspend fun loadAdMobInterstitial(adId: String): ProviderResult<ProviderInterstitialAd> =
    loadAdMobFullScreen(adId, AdFormat.INTERSTITIAL, InterstitialAd::load, ::AdMobInterstitial)

private class AdMobInterstitial(private var ad: InterstitialAd?) : ProviderInterstitialAd {
    override fun show(activity: Activity, listener: ProviderFullScreenAdListener) {
        val current = checkNotNull(ad) { "Interstitial resources were released." }
        current.adEventCallback = object : AdMobFullScreenEvents("interstitial", { ad === current }, listener),
            InterstitialAdEventCallback {}
        current.show(activity)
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
