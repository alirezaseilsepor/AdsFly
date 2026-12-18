package com.farad.xadsfly.internal.provider.yandex

import android.app.Activity
import android.view.Gravity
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
import com.yandex.mobile.ads.banner.BannerAdEventListener
import com.yandex.mobile.ads.banner.BannerAdSize
import com.yandex.mobile.ads.banner.BannerAdView
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun loadYandexBanner(
    activity: Activity,
    container: ViewGroup,
    adId: String,
    size: AdBannerSize,
    hostSize: BannerHostSize,
    listener: ProviderAdListener,
): ProviderResult<ProviderAd> {
    val adSize = try {
        when (size) {
            AdBannerSize.Adaptive -> BannerAdSize.sticky(activity, hostSize.widthDp)
            is AdBannerSize.Fixed -> BannerAdSize.fixed(activity, size.widthDp, size.heightDp)
        }
    } catch (_: IllegalArgumentException) {
        return invalidBannerSize()
    }
    if (!hostSize.fits(adSize.width, adSize.height)) {
        return invalidBannerSize()
    }

    val request = AdRequest.Builder(adId).build()
    val view = BannerAdView(activity)
    val resource = YandexBanner(view)
    var transferred = false
    try {
        view.setAdSize(adSize)
        container.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL),
        )
        return when (val loaded = resource.awaitLoad(request, listener)) {
            is ProviderResult.Failure -> loaded
            is ProviderResult.Success -> {
                transferred = true
                ProviderResult.Success(resource)
            }
        }
    } finally {
        if (!transferred) resource.destroy()
    }
}

private fun invalidBannerSize() = ProviderResult.Failure(
    AdsError(AdsErrorCode.INVALID_SIZE, "Yandex could not provide a banner size that fits the host.", AdNetwork.YANDEX),
)

private class YandexBanner(private var view: BannerAdView?) : ProviderAd {
    private var initialLoad: CancellableContinuation<ProviderResult<Unit>>? = null

    suspend fun awaitLoad(request: AdRequest, listener: ProviderAdListener): ProviderResult<Unit> =
        suspendCancellableCoroutine { continuation ->
            val current = checkNotNull(view)
            initialLoad = continuation
            current.setBannerAdEventListener(object : BannerAdEventListener {
                override fun onAdLoaded() {
                    mainHandler.post { finishLoad(ProviderResult.Success(Unit)) }
                }

                override fun onAdFailedToLoad(error: AdRequestError) {
                    mainHandler.post { finishLoad(error.toProviderFailure(AdFormat.BANNER)) }
                }

                override fun onAdClicked() {
                    mainHandler.post { if (view === current && initialLoad == null) listener.onClicked() }
                }

                override fun onImpression(impressionData: ImpressionData?) {
                    mainHandler.post { if (view === current && initialLoad == null) listener.onImpression() }
                }
            })
            current.loadAd(request)
        }

    private fun finishLoad(result: ProviderResult<Unit>) {
        val pending = initialLoad ?: return
        initialLoad = null
        if (pending.isActive) pending.resume(result)
    }

    override fun destroy() {
        val current = view ?: return
        view = null
        initialLoad = null
        try {
            current.setBannerAdEventListener(null)
        } finally {
            try {
                current.destroy()
            } finally {
                (current.parent as? ViewGroup)?.removeView(current)
            }
        }
    }
}
