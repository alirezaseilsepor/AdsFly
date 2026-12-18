package com.farad.xadsfly.internal.provider.tapsell

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.BannerHostSize
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderResult
import ir.tapsell.mediation.Tapsell
import ir.tapsell.mediation.ad.AdStateListener
import ir.tapsell.mediation.ad.request.BannerSize
import ir.tapsell.mediation.ad.request.RequestResultListener
import ir.tapsell.mediation.ad.views.banner.BannerContainer
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun loadTapsellBanner(
    activity: Activity,
    container: ViewGroup,
    adId: String,
    size: AdBannerSize,
    hostSize: BannerHostSize,
    listener: ProviderAdListener,
): ProviderResult<ProviderAd> {
    // Legacy has no adaptive size. Use its standard banner in an adaptive slot when it fits.
    val fixedSize = when (size) {
        AdBannerSize.Adaptive -> AdBannerSize.Fixed.STANDARD
        is AdBannerSize.Fixed -> size
    }
    val bannerSize = when (fixedSize) {
        AdBannerSize.Fixed.STANDARD -> BannerSize.BANNER_320_50
        AdBannerSize.Fixed.LARGE -> BannerSize.BANNER_320_100
        AdBannerSize.Fixed.MEDIUM_RECTANGLE -> BannerSize.BANNER_300_250
        AdBannerSize.Fixed.FULL_BANNER, AdBannerSize.Fixed.LEADERBOARD -> return tapsellFailure(
            AdsErrorCode.INVALID_SIZE,
            "Tapsell Legacy does not support this banner size.",
        )
    }
    if (!hostSize.fits(fixedSize.widthDp, fixedSize.heightDp)) {
        return tapsellFailure(AdsErrorCode.INVALID_SIZE, "The Tapsell banner does not fit its host.")
    }
    tapsellZoneIdFailure(adId, AdFormat.BANNER)?.let { return it }

    val banner = TapsellBanner()
    var transferred = false
    try {
        val loaded = banner.request(adId, bannerSize)
        if (loaded is ProviderResult.Failure) return loaded
        if (activity.isFinishing || activity.isDestroyed) {
            throw CancellationException("The Tapsell banner activity is no longer available.")
        }

        val layoutParams = FrameLayout.LayoutParams(
            hostSize.toPixels(fixedSize.widthDp),
            hostSize.toPixels(fixedSize.heightDp),
            Gravity.CENTER_HORIZONTAL,
        )
        return when (val shown = banner.show(activity, container, layoutParams, listener)) {
            is ProviderResult.Failure -> shown
            is ProviderResult.Success -> {
                transferred = true
                ProviderResult.Success(banner)
            }
        }
    } finally {
        if (!transferred) banner.destroy()
    }
}

private class TapsellBanner : ProviderAd, RequestResultListener, AdStateListener.Banner {
    private var requestResult: CancellableContinuation<ProviderResult<Unit>>? = null
    private var displayResult: CancellableContinuation<ProviderResult<Unit>>? = null
    private var responseId: String? = null
    private var view: BannerContainer? = null
    private var events: ProviderAdListener? = null

    suspend fun request(zoneId: String, size: BannerSize): ProviderResult<Unit> =
        suspendCancellableCoroutine { continuation ->
            requestResult = continuation
            Tapsell.requestBannerAd(zoneId, size, this)
        }

    override fun onSuccess(adId: String) {
        mainHandler.post {
            val pending = requestResult
            requestResult = null
            if (adId.isBlank()) {
                if (pending?.isActive == true) {
                    pending.resume(tapsellFailure(AdsErrorCode.LOAD_FAILED, "Tapsell returned an empty banner response."))
                }
            } else if (pending?.isActive == true) {
                responseId = adId
                pending.resume(ProviderResult.Success(Unit))
            } else if (adId != responseId) {
                try {
                    Tapsell.destroyBannerAd(adId)
                } catch (_: RuntimeException) {
                    // This response arrived after its request ended and has no view or caller to notify.
                }
            }
        }
    }

    override fun onFailure(message: String) {
        mainHandler.post {
            val pending = requestResult ?: return@post
            requestResult = null
            if (!pending.isActive) return@post
            pending.resume(tapsellLoadFailure(AdFormat.BANNER, message))
        }
    }

    suspend fun show(
        activity: Activity,
        container: ViewGroup,
        layoutParams: FrameLayout.LayoutParams,
        listener: ProviderAdListener,
    ): ProviderResult<Unit> = suspendCancellableCoroutine { continuation ->
        val bannerView = BannerContainer(activity)
        view = bannerView
        events = listener
        displayResult = continuation
        // Adding the banner view starts rendering. Impression is a separate SDK event.
        bannerView.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View, child: View) {
                mainHandler.post {
                    if (view === bannerView && child.parent === bannerView) {
                        finishDisplay(ProviderResult.Success(Unit))
                    }
                }
            }

            override fun onChildViewRemoved(parent: View, child: View) = Unit
        })
        container.addView(bannerView, layoutParams)
        try {
            Tapsell.showBannerAd(checkNotNull(responseId), bannerView, activity, this)
        } catch (error: RuntimeException) {
            finishDisplay(
                tapsellFailure(
                    AdsErrorCode.SHOW_FAILED,
                    "Tapsell could not display the banner.",
                    "Tapsell banner show raised ${error.javaClass.simpleName}.",
                ),
            )
        }
    }

    override fun onAdFailed(message: String) {
        mainHandler.post {
            val failure = tapsellFailure(AdsErrorCode.SHOW_FAILED, "Tapsell could not display the banner.")
            if (displayResult != null) finishDisplay(failure) else events?.onShowFailed(failure)
        }
    }

    override fun onAdClicked() {
        mainHandler.post { if (displayResult == null) events?.onClicked() }
    }

    override fun onAdImpression() {
        mainHandler.post { if (displayResult == null) events?.onImpression() }
    }

    private fun finishDisplay(result: ProviderResult<Unit>) {
        val pending = displayResult ?: return
        displayResult = null
        view?.setOnHierarchyChangeListener(null)
        if (pending.isActive) pending.resume(result)
    }

    override fun destroy() {
        val currentView = view
        val currentId = responseId
        view = null
        responseId = null
        events = null
        requestResult = null
        displayResult = null
        try {
            currentId?.let(Tapsell::destroyBannerAd)
        } finally {
            currentView?.setOnHierarchyChangeListener(null)
            (currentView?.parent as? ViewGroup)?.removeView(currentView)
        }
    }
}
