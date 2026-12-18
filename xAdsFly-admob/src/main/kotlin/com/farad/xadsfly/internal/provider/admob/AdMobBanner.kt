package com.farad.xadsfly.internal.provider.admob

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.BannerHostSize
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderResult
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRefreshCallback
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun loadAdMobBanner(
    activity: Activity,
    container: ViewGroup,
    adId: String,
    size: AdBannerSize,
    hostSize: BannerHostSize,
    listener: ProviderAdListener,
): ProviderResult<ProviderAd> {
    val adSize = when (size) {
        AdBannerSize.Adaptive -> AdSize.getLargeAnchoredAdaptiveBannerAdSize(activity, hostSize.widthDp)
        is AdBannerSize.Fixed -> AdSize(size.widthDp, size.heightDp)
    }
    if (!hostSize.fits(adSize.width, adSize.height)) {
        return ProviderResult.Failure(AdsError(AdsErrorCode.INVALID_SIZE, "The AdMob banner size does not fit its host.", AdNetwork.ADMOB))
    }

    val request = BannerAdRequest.Builder(adId, adSize).build()
    val view = AdView(activity).apply { visibility = View.INVISIBLE }
    val resource = AdMobBanner(view)
    var transferred = false
    try {
        container.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL),
        )
        return when (val result = view.awaitLoad(request)) {
            is ProviderResult.Failure -> result
            is ProviderResult.Success -> {
                resource.bindEvents(result.value, listener)
                view.visibility = View.VISIBLE
                transferred = true
                ProviderResult.Success(resource)
            }
        }
    } finally {
        if (!transferred) resource.destroy()
    }
}

private suspend fun AdView.awaitLoad(request: BannerAdRequest): ProviderResult<BannerAd> =
    suspendCancellableCoroutine { continuation ->
        loadAd(request, object : AdLoadCallback<BannerAd> {
            override fun onAdLoaded(ad: BannerAd) {
                mainHandler.post {
                    if (continuation.isActive) continuation.resume(ProviderResult.Success(ad))
                }
            }

            override fun onAdFailedToLoad(adError: LoadAdError) {
                mainHandler.post {
                    if (continuation.isActive) continuation.resume(adError.toProviderFailure(AdFormat.BANNER))
                }
            }
        })
    }

private class AdMobBanner(private var view: AdView?) : ProviderAd {
    private var currentAd: BannerAd? = null

    fun bindEvents(ad: BannerAd, listener: ProviderAdListener) {
        if (view == null || currentAd === ad) return
        clearCallbacks()
        currentAd = ad
        ad.adEventCallback = object : BannerAdEventCallback {
            override fun onAdImpression() {
                mainHandler.post { if (currentAd === ad) listener.onImpression() }
            }

            override fun onAdClicked() {
                mainHandler.post { if (currentAd === ad) listener.onClicked() }
            }
        }
        ad.bannerAdRefreshCallback = object : BannerAdRefreshCallback {
            override fun onAdRefreshed() {
                mainHandler.post { view?.getBannerAd()?.let { bindEvents(it, listener) } }
            }
        }
    }

    override fun destroy() {
        val adView = view ?: return
        view = null
        try {
            clearCallbacks()
        } finally {
            try {
                adView.destroy()
            } finally {
                (adView.parent as? ViewGroup)?.removeView(adView)
            }
        }
    }

    private fun clearCallbacks() {
        currentAd?.adEventCallback = null
        currentAd?.bannerAdRefreshCallback = null
        currentAd = null
    }
}
