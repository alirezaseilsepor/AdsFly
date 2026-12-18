package com.farad.xadsfly.internal.provider.tapsell

import android.app.Activity
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderResult
import com.farad.xadsfly.spi.ProviderRewardedAd
import com.farad.xadsfly.spi.ProviderRewardedAdListener
import ir.tapsell.mediation.Tapsell
import ir.tapsell.mediation.ad.AdStateListener
import ir.tapsell.mediation.ad.show.AdShowCompletionState

internal suspend fun loadTapsellRewarded(zoneId: String): ProviderResult<ProviderRewardedAd> =
    loadTapsellFullScreen(zoneId, AdFormat.REWARDED, Tapsell::requestRewardedAd, ::TapsellRewarded)

private class TapsellRewarded(private var responseId: String?) : ProviderRewardedAd, AdStateListener.Rewarded {
    private var events: ProviderRewardedAdListener? = null
    private var rewardReported = false
    private var dismissalPending = false
    private val dismiss = Runnable(::finishDismissal)

    override fun show(activity: Activity, listener: ProviderRewardedAdListener) {
        val adId = checkNotNull(responseId) { "Rewarded ad resources were released or already used." }
        responseId = null
        events = listener
        Tapsell.showRewardedAd(adId, activity, this)
    }

    override fun onAdImpression() = dispatch { onImpression() }

    override fun onAdClicked() = dispatch { onClicked() }

    override fun onAdFailed(message: String) = dispatch {
        onShowFailed(tapsellFailure(AdsErrorCode.SHOW_FAILED, "Tapsell could not show the rewarded ad."))
    }

    override fun onAdClosed(completionState: AdShowCompletionState) {
        mainHandler.post {
            if (events == null || dismissalPending) return@post
            if (completionState == AdShowCompletionState.COMPLETED && !rewardReported) {
                // Legacy 1.4.0 reports a completed close immediately before the earned reward.
                // A missing reward callback still needs to release the closed ad.
                dismissalPending = true
                mainHandler.postDelayed(dismiss, REWARD_CALLBACK_WAIT_MS)
            } else {
                finishDismissal()
            }
        }
    }

    override fun onRewarded() {
        mainHandler.post {
            val listener = events ?: return@post
            if (rewardReported) return@post
            rewardReported = true
            try {
                listener.onRewarded()
            } finally {
                if (dismissalPending) finishDismissal()
            }
        }
    }

    private fun dispatch(event: ProviderRewardedAdListener.() -> Unit) {
        mainHandler.post { if (!dismissalPending) events?.event() }
    }

    private fun finishDismissal() {
        val listener = events ?: return
        destroy()
        listener.onDismissed()
    }

    override fun destroy() {
        mainHandler.removeCallbacks(dismiss)
        responseId = null
        events = null
        dismissalPending = false
    }

    private companion object {
        const val REWARD_CALLBACK_WAIT_MS = 5_000L
    }
}
