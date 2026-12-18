package com.farad.xadsfly

/** Receives the final load result on the main thread unless the request is cancelled. */
interface AdLoadListener<T : AdHandle> {
    fun onLoaded(ad: T)
    fun onLoadFailed(error: AdsError)
}

/** Receives banner or native ad events on the main thread. */
interface AdViewListener {
    fun onLoaded(network: AdNetwork)
    fun onLoadFailed(error: AdsError)
    fun onImpression(network: AdNetwork) = Unit
    fun onClicked(network: AdNetwork) = Unit

    data object None : AdViewListener {
        override fun onLoaded(network: AdNetwork) = Unit
        override fun onLoadFailed(error: AdsError) = Unit
    }
}

/** Receives full-screen ad events on the main thread. */
interface FullScreenAdListener {
    fun onImpression(network: AdNetwork) = Unit
    fun onClicked(network: AdNetwork) = Unit
    fun onShowFailed(error: AdsError) = Unit
    fun onDismissed(network: AdNetwork) = Unit
}

interface RewardedAdListener : FullScreenAdListener {
    /** Signals a provider-confirmed reward at most once per show. The app chooses the type and amount. */
    fun onRewarded(network: AdNetwork)
}
