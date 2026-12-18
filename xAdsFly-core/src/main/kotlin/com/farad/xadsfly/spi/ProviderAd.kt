package com.farad.xadsfly.spi

import android.app.Activity
import android.view.ViewGroup
import androidx.annotation.RestrictTo
import com.farad.xadsfly.NativeAdViews

/** Resources from one successful provider load. Display and release take place on the main thread. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderAd {
    /** Releases owned views, ad objects, and callback registrations. Safe to call repeatedly. */
    fun destroy()
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderNativeAd : ProviderAd {
    /** Binds [views] to the loaded ad inside the SDK-owned [container]. */
    suspend fun show(
        activity: Activity,
        container: ViewGroup,
        views: NativeAdViews,
        listener: ProviderAdListener,
    ): ProviderResult<Unit>
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderInterstitialAd : ProviderAd {
    fun show(activity: Activity, listener: ProviderFullScreenAdListener)
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderRewardedAd : ProviderAd {
    fun show(activity: Activity, listener: ProviderRewardedAdListener)
}

/** Events from one display attempt. Load completion is reported by the adapter's load result. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderAdListener {
    fun onImpression()
    fun onClicked()
    fun onShowFailed(failure: ProviderResult.Failure)
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderFullScreenAdListener : ProviderAdListener {
    fun onDismissed()
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ProviderRewardedAdListener : ProviderFullScreenAdListener {
    fun onRewarded()
}
