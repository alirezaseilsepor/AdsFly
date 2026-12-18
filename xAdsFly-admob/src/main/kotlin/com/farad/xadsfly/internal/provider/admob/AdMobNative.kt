package com.farad.xadsfly.internal.provider.admob

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.R
import com.farad.xadsfly.internal.awaitAdLayout
import com.farad.xadsfly.internal.inlineMediaContainer
import com.farad.xadsfly.internal.isVisibleWithin
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderNativeAd
import com.farad.xadsfly.spi.ProviderResult
import com.farad.xadsfly.internal.useInlineMedia
import com.google.android.libraries.ads.mobile.sdk.common.AdChoicesPlacement
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.nativead.MediaView
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAd
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdLoader
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdLoaderCallback
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdRequest
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdView
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun loadAdMobNative(activity: Activity, adId: String): ProviderResult<ProviderNativeAd> =
    suspendCancellableCoroutine { continuation ->
        val adChoices = if (activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            AdChoicesPlacement.TOP_LEFT
        } else {
            AdChoicesPlacement.TOP_RIGHT
        }
        val request = NativeAdRequest.Builder(adId, listOf(NativeAd.NativeAdType.NATIVE))
            .setAdChoicesPlacement(adChoices)
            .build()
        NativeAdLoader.load(request, object : NativeAdLoaderCallback {
            override fun onNativeAdLoaded(nativeAd: NativeAd) {
                mainHandler.post {
                    val loaded = AdMobNative(nativeAd)
                    if (continuation.isActive) {
                        continuation.resume(ProviderResult.Success(loaded)) { _, _, _ ->
                            mainHandler.post(loaded::discardUnclaimed)
                        }
                    } else {
                        loaded.discardUnclaimed()
                    }
                }
            }

            override fun onAdFailedToLoad(adError: LoadAdError) {
                mainHandler.post {
                    if (continuation.isActive) continuation.resume(adError.toProviderFailure(AdFormat.NATIVE))
                }
            }
        })
    }

private class AdMobNative(private var ad: NativeAd?) : ProviderNativeAd {
    private var nativeView: NativeAdView? = null

    override suspend fun show(
        activity: Activity,
        container: ViewGroup,
        views: NativeAdViews,
        listener: ProviderAdListener,
    ): ProviderResult<Unit> {
        val current = checkNotNull(ad) { "Native ad resources were released." }
        if (current.headline.isNullOrBlank() || current.callToAction.isNullOrBlank()) {
            return failure(AdsErrorCode.SHOW_FAILED, "AdMob did not supply the required native ad assets.")
        }
        val media = current.mediaContent
        val video = media.hasVideoContent
        val compact = views.inlineMediaContainer != null
        if (video && compact) {
            return failure(AdsErrorCode.INVALID_SIZE, "The compact native layout does not support video.")
        }
        val icon = current.icon?.drawable
        val mainImage = media.mainImage ?: current.image?.drawable
        // The icon is required when supplied. The main still image is optional.
        val showImage = !video && mainImage != null && (!compact || icon == null)
        val showMedia = video || showImage
        val mediaContainer = if (showImage) {
            views.useInlineMedia() ?: views.mediaContainer
        } else {
            views.mediaContainer
        }
        validateAssets(views, icon != null, mediaContainer, video, showMedia)?.let { return it }

        val view = NativeAdView(activity).apply { visibility = View.INVISIBLE }
        nativeView = view
        views.root.findViewById<View>(R.id.xadsfly_native_ad_choices_space)?.visibility = View.INVISIBLE
        view.addView(views.root, views.root.layoutParams ?: wrapSize())
        view.headlineView = views.title
        view.bodyView = views.body
        view.iconView = views.icon
        view.callToActionView = views.callToAction

        views.title.text = current.headline
        views.body?.bindText(current.body)
        views.callToAction?.bindText(current.callToAction)
        views.icon?.apply {
            setImageDrawable(icon)
            visibility = if (icon == null) View.GONE else View.VISIBLE
        }

        val minimumVideoPx = (120 * activity.resources.displayMetrics.density).roundToInt()
        val mediaView = mediaContainer?.let { host ->
            if (showMedia) {
                host.visibility = View.VISIBLE
                if (!video && media.mainImage == null) media.mainImage = mainImage
                MediaView(activity).apply {
                    imageScaleType = ImageView.ScaleType.FIT_CENTER
                    if (video) minimumHeight = minimumVideoPx
                    host.addView(this, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
            } else {
                host.visibility = View.GONE
                null
            }
        }
        container.addView(view, wrapSize())
        if (video && mediaView != null) {
            mediaView.awaitAdLayout()
            if (mediaView.width < minimumVideoPx || mediaView.height < minimumVideoPx) {
                return failure(AdsErrorCode.INVALID_SIZE, "The AdMob native video container must be at least 120 by 120 dp.")
            }
        }

        current.adEventCallback = object : NativeAdEventCallback {
            override fun onAdImpression() {
                mainHandler.post { if (ad === current) listener.onImpression() }
            }

            override fun onAdClicked() {
                mainHandler.post { if (ad === current) listener.onClicked() }
            }

            override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) {
                mainHandler.post {
                    if (ad === current) listener.onShowFailed(
                        ProviderResult.Failure(
                            AdsError(AdsErrorCode.SHOW_FAILED, "AdMob could not show the native ad overlay.", AdNetwork.ADMOB),
                            diagnosticMessage = "AdMob native ad overlay failed with ${fullScreenContentError.code}.",
                        ),
                    )
                }
            }
        }
        view.registerNativeAd(current, mediaView)
        view.visibility = View.VISIBLE
        return ProviderResult.Success(Unit)
    }

    override fun destroy() {
        val current = ad ?: return
        val view = nativeView
        ad = null
        nativeView = null
        try {
            if (view != null) {
                try {
                    view.destroy()
                } finally {
                    (view.parent as? ViewGroup)?.removeView(view)
                }
            }
        } finally {
            try {
                current.adEventCallback = null
            } finally {
                current.destroy()
            }
        }
    }

    private fun validateAssets(
        views: NativeAdViews,
        hasIcon: Boolean,
        mediaContainer: ViewGroup?,
        video: Boolean,
        showMedia: Boolean,
    ): ProviderResult.Failure? {
        val problem = when {
            views.callToAction?.isVisibleWithin(views.root) != true ->
                "The AdMob native layout needs a visible call to action."
            hasIcon && views.icon?.isVisibleWithin(views.root) != true ->
                "The AdMob native layout needs a visible view for the supplied icon."
            video && mediaContainer?.isVisibleWithin(views.root) != true ->
                "The AdMob native layout needs a visible video container."
            showMedia && (mediaContainer?.childCount ?: 0) > 0 ->
                "The AdMob native media container must be empty."
            else -> null
        }
        return problem?.let { failure(AdsErrorCode.INVALID_CONFIG, it) }
    }

    private fun TextView.bindText(value: CharSequence?) {
        text = value
        visibility = if (value.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    private fun failure(code: AdsErrorCode, message: String) = ProviderResult.Failure(AdsError(code, message, AdNetwork.ADMOB))

    private fun wrapSize() = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
