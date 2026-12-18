package com.farad.xadsfly.internal.provider.tapsell

import android.app.Activity
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderFullScreenAdListener
import com.farad.xadsfly.spi.ProviderInterstitialAd
import com.farad.xadsfly.spi.ProviderResult
import ir.tapsell.mediation.Tapsell
import ir.tapsell.mediation.ad.AdStateListener
import ir.tapsell.mediation.ad.show.AdShowCompletionState

internal suspend fun loadTapsellInterstitial(zoneId: String): ProviderResult<ProviderInterstitialAd> =
    loadTapsellFullScreen(zoneId, AdFormat.INTERSTITIAL, Tapsell::requestInterstitialAd, ::TapsellInterstitial)

private class TapsellInterstitial(private var responseId: String?) : ProviderInterstitialAd, AdStateListener.Interstitial {
    private var events: ProviderFullScreenAdListener? = null

    override fun show(activity: Activity, listener: ProviderFullScreenAdListener) {
        val adId = checkNotNull(responseId) { "Interstitial resources were released or already used." }
        responseId = null
        events = listener
        Tapsell.showInterstitialAd(adId, activity, this)
    }

    override fun onAdImpression() = dispatch { onImpression() }

    override fun onAdClicked() = dispatch { onClicked() }

    override fun onAdClosed(completionState: AdShowCompletionState) = dispatch { onDismissed() }

    override fun onAdFailed(message: String) = dispatch {
        onShowFailed(tapsellFailure(AdsErrorCode.SHOW_FAILED, "Tapsell could not show the interstitial."))
    }

    private fun dispatch(event: ProviderFullScreenAdListener.() -> Unit) {
        mainHandler.post { events?.event() }
    }

    override fun destroy() {
        // The SDK owns the cached ad; this handle owns only the ID and callback references.
        responseId = null
        events = null
    }
}
