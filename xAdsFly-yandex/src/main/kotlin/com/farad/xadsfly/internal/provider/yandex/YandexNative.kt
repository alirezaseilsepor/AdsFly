package com.farad.xadsfly.internal.provider.yandex

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.isNotEmpty
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.yandex.R
import com.farad.xadsfly.internal.awaitAdLayout
import com.farad.xadsfly.internal.inlineMediaContainer
import com.farad.xadsfly.internal.isVisibleWithin
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderNativeAd
import com.farad.xadsfly.spi.ProviderResult
import com.farad.xadsfly.internal.useInlineMedia
import com.yandex.mobile.ads.common.AdBindingResult
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.nativeads.MediaView
import com.yandex.mobile.ads.nativeads.NativeAd
import com.yandex.mobile.ads.nativeads.NativeAdAssets
import com.yandex.mobile.ads.nativeads.NativeAdEventListener
import com.yandex.mobile.ads.nativeads.NativeAdLoadResult
import com.yandex.mobile.ads.nativeads.NativeAdLoader
import com.yandex.mobile.ads.nativeads.NativeAdType
import com.yandex.mobile.ads.nativeads.NativeAdView
import com.yandex.mobile.ads.nativeads.NativeAdViewBinder
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

internal suspend fun loadYandexNative(applicationContext: Context, adId: String): ProviderResult<ProviderNativeAd> {
    val loader = NativeAdLoader(applicationContext)
    return try {
        when (val result = loader.loadAd(AdRequest.Builder(adId).build())) {
            is NativeAdLoadResult.Success -> ProviderResult.Success(YandexNative(result.ad))
            is NativeAdLoadResult.Failure -> result.error.toProviderFailure(AdFormat.NATIVE)
        }
    } catch (cancellation: CancellationException) {
        try {
            loader.cancelLoading()
        } catch (_: RuntimeException) {
            // Preserve cancellation even if Yandex fails to release the request.
        }
        throw cancellation
    }
}

private class YandexNative(private var ad: NativeAd?) : ProviderNativeAd {
    private var nativeView: NativeAdView? = null
    private var mediaView: MediaView? = null

    override suspend fun show(
        activity: Activity,
        container: ViewGroup,
        views: NativeAdViews,
        listener: ProviderAdListener,
    ): ProviderResult<Unit> {
        val current = checkNotNull(ad) { "Native ad resources were released." }
        val view = views.root as? NativeAdView
            ?: return failure(AdsErrorCode.INVALID_CONFIG, "Yandex could not use the native ad layout.")
        nativeView = view
        val customContent = view.findViewById<ViewGroup>(R.id.xadsfly_yandex_native_custom_content)
        val assets = current.adAssets
        if (assets.title.isNullOrBlank()) {
            return failure(AdsErrorCode.SHOW_FAILED, "Yandex did not supply the native ad title.")
        }

        val media = assets.media
        val hasVideo = media?.hasVideo == true
        val compact = views.inlineMediaContainer != null
        if (hasVideo && compact) {
            return failure(AdsErrorCode.INVALID_SIZE, "The compact native layout does not support video.")
        }
        val hasMedia = media != null || assets.image != null
        val inlineImage = if (hasMedia && !hasVideo && customContent == null) {
            views.useInlineMedia { it.fitInlineImage(assets) }
        } else {
            null
        }
        val mediaHost = inlineImage ?: views.mediaContainer
        if (hasMedia && (mediaHost?.isVisibleWithin(view) != true || mediaHost.isNotEmpty())) {
            return failure(AdsErrorCode.INVALID_CONFIG, "The Yandex native layout needs an empty, visible media container.")
        }
        val requiresIcon = current.adType == NativeAdType.APP_INSTALL && assets.icon != null
        if (requiresIcon && views.icon?.isVisibleWithin(view) != true) {
            return failure(AdsErrorCode.INVALID_CONFIG, "The Yandex native layout needs a visible view for the supplied app icon.")
        }
        val showIcon = assets.icon != null && (requiresIcon || !compact || !hasMedia)

        val density = view.resources.displayMetrics.density
        val minVideoHeight = ceil(160 * density).toInt()
        val minimumBuiltInHeight = if (hasVideo && customContent == null) minVideoHeight else 0
        val preparedMedia = mediaHost?.let { prepareMedia(it, hasMedia, minimumBuiltInHeight) }
        mediaView = preparedMedia
        val details = customContent?.let {
            (it.parent as ViewGroup).children.first { child -> child.id == R.id.xadsfly_yandex_native_custom_details }
        } ?: view
        val binder = createBinder(view, views, details, assets, preparedMedia, showIcon)

        view.visibility = View.INVISIBLE
        container.addView(view)
        if (current.bindNativeAd(binder) is AdBindingResult.Failure) {
            return failure(AdsErrorCode.SHOW_FAILED, "Yandex could not bind the native ad assets.")
        }
        if (preparedMedia != null) {
            view.awaitAdLayout()
            val minWidth = if (hasVideo) ceil(300 * density).toInt() else 1
            val minHeight = if (hasVideo) minVideoHeight else 1
            if (preparedMedia.width < minWidth || preparedMedia.height < minHeight) {
                val message = if (hasVideo) "The Yandex native video container must be at least 300 by 160 dp."
                else "The Yandex native media container has no usable size."
                return failure(AdsErrorCode.INVALID_SIZE, message)
            }
        }

        current.setNativeAdEventListener(object : NativeAdEventListener {
            override fun onAdClicked() {
                mainHandler.post { if (ad === current) listener.onClicked() }
            }

            override fun onImpression(impressionData: ImpressionData?) {
                mainHandler.post { if (ad === current) listener.onImpression() }
            }
        })
        view.visibility = View.VISIBLE
        return ProviderResult.Success(Unit)
    }

    private fun createBinder(
        view: NativeAdView,
        views: NativeAdViews,
        details: View,
        assets: NativeAdAssets,
        mediaView: MediaView?,
        showIcon: Boolean,
    ): NativeAdViewBinder {
        val age = details.findViewById<TextView>(R.id.xadsfly_yandex_native_age)
        val domain = details.findViewById<TextView>(R.id.xadsfly_yandex_native_domain)
        val feedback = view.findViewById<ImageView>(R.id.xadsfly_yandex_native_feedback)
        val price = details.findViewById<TextView>(R.id.xadsfly_yandex_native_price)
        val warning = details.findViewById<TextView>(R.id.xadsfly_yandex_native_warning)
        val hasFeedback = assets.isFeedbackAvailable
        val binder = NativeAdViewBinder.Builder(view).setTitleView(views.title)

        if (!assets.sponsored.isNullOrBlank()) binder.setSponsoredView(views.sponsored)
        if (hasFeedback) {
            feedback.contentDescription = if (feedback.resources.configuration.locales[0]?.language == "fa") {
                "گزینه‌های تبلیغ"
            } else {
                "Ad options"
            }
        } else if (details === view) {
            views.sponsored.layoutParams = (views.sponsored.layoutParams as ViewGroup.MarginLayoutParams).apply {
                marginEnd = 0
            }
        }
        binder.setAgeView(age.withAsset(!assets.age.isNullOrBlank()))
        binder.setDomainView(domain.withAsset(!assets.domain.isNullOrBlank()))
        binder.setFeedbackView(feedback.withAsset(hasFeedback))
        binder.setPriceView(price.withAsset(!assets.price.isNullOrBlank()))
        binder.setWarningView(warning.withAsset(assets.warning != null))
        views.body?.let { binder.setBodyView(it.withAsset(!assets.body.isNullOrBlank())) }
        views.callToAction?.let { binder.setCallToActionView(it.withAsset(!assets.callToAction.isNullOrBlank())) }
        val icon = views.icon?.withAsset(showIcon)
        if (showIcon && icon != null) binder.setIconView(icon)
        mediaView?.let(binder::setMediaView)
        return binder.build()
    }

    private fun prepareMedia(host: ViewGroup, hasMedia: Boolean, minimumBuiltInHeight: Int): MediaView? {
        if (!hasMedia) {
            host.visibility = View.GONE
            return null
        }
        if (minimumBuiltInHeight > host.layoutParams.height && minimumBuiltInHeight > 0) {
            host.layoutParams = host.layoutParams.apply { height = minimumBuiltInHeight }
        }
        return MediaView(host.context).also {
            host.addView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }

    private fun ViewGroup.fitInlineImage(assets: NativeAdAssets): Boolean {
        val ratio = assets.image?.takeIf { it.width > 0 && it.height > 0 }
            ?.let { it.width.toFloat() / it.height }
            ?: assets.media?.aspectRatio?.takeIf { it.isFinite() && it > 0f }
            ?: return false
        layoutParams = layoutParams.apply {
            val fittedWidth = minOf(width, (height * ratio).roundToInt())
            val fittedHeight = minOf(height, (width / ratio).roundToInt())
            width = fittedWidth.coerceAtLeast(1)
            height = fittedHeight.coerceAtLeast(1)
        }
        return true
    }

    override fun destroy() {
        val current = ad ?: return
        val view = nativeView
        val media = mediaView
        ad = null
        nativeView = null
        mediaView = null
        try {
            current.setNativeAdEventListener(null)
        } finally {
            (view?.parent as? ViewGroup)?.removeView(view)
            (media?.parent as? ViewGroup)?.removeView(media)
            view?.findViewById<ViewGroup>(R.id.xadsfly_yandex_native_custom_content)?.removeAllViews()
        }
    }

    private fun <V : View> V.withAsset(available: Boolean): V = apply {
        visibility = if (available) View.VISIBLE else View.GONE
    }

    private fun failure(code: AdsErrorCode, message: String) = ProviderResult.Failure(AdsError(code, message, AdNetwork.YANDEX))
}
