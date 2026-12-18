package com.farad.xadsfly.internal.provider.tapsell

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import androidx.core.widget.doAfterTextChanged
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.internal.isVisibleWithin
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderNativeAd
import com.farad.xadsfly.spi.ProviderResult
import ir.tapsell.mediation.Tapsell
import ir.tapsell.mediation.ad.AdStateListener
import ir.tapsell.mediation.ad.request.RequestResultListener
import ir.tapsell.mediation.ad.show.AdShowCompletionState
import ir.tapsell.mediation.ad.views.ntv.NativeAdView
import ir.tapsell.mediation.ad.views.ntv.NativeAdViewContainer
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun loadTapsellNative(zoneId: String): ProviderResult<ProviderNativeAd> {
    tapsellZoneIdFailure(zoneId, AdFormat.NATIVE)?.let { return it }
    return TapsellNativeRequest().load(zoneId)
}

private class TapsellNativeRequest : RequestResultListener {
    private var result: CancellableContinuation<ProviderResult<ProviderNativeAd>>? = null
    private var deliveredId: String? = null

    suspend fun load(zoneId: String): ProviderResult<ProviderNativeAd> = try {
        suspendCancellableCoroutine { continuation ->
            result = continuation
            Tapsell.requestNativeAd(zoneId, this)
        }
    } finally {
        result = null
    }

    override fun onSuccess(adId: String) {
        mainHandler.post {
            if (adId == deliveredId) return@post
            val pending = result
            result = null
            if (adId.isBlank()) {
                if (pending?.isActive == true) {
                    pending.resume(tapsellFailure(AdsErrorCode.LOAD_FAILED, "Tapsell returned an empty native response."))
                }
                return@post
            }
            if (pending?.isActive != true) {
                discardUnclaimed(adId)
                return@post
            }

            deliveredId = adId
            pending.resume(ProviderResult.Success(TapsellNative(adId))) { _, _, _ ->
                mainHandler.post { discardUnclaimed(adId) }
            }
        }
    }

    override fun onFailure(message: String) {
        mainHandler.post {
            val pending = result ?: return@post
            result = null
            if (pending.isActive) pending.resume(tapsellLoadFailure(AdFormat.NATIVE, message))
        }
    }

    private fun discardUnclaimed(adId: String) {
        try {
            Tapsell.destroyNativeAd(adId)
        } catch (_: RuntimeException) {
            // This response arrived without an active request to report a cleanup failure to.
        }
    }
}

private class TapsellNative(private var responseId: String?) : ProviderNativeAd, AdStateListener.Native {
    private var view: NativeAdViewContainer? = null
    private var mediaView: FrameLayout? = null
    private var events: ProviderAdListener? = null
    private var binding: CancellableContinuation<ProviderResult<Unit>>? = null
    private var stopWatchingTitle: (() -> Unit)? = null
    private var impressionPending = false

    override suspend fun show(
        activity: Activity,
        container: ViewGroup,
        views: NativeAdViews,
        listener: ProviderAdListener,
    ): ProviderResult<Unit> {
        val adId = checkNotNull(responseId) { "Native ad resources were released." }
        val nativeContainer = NativeAdViewContainer(container.context).apply { visibility = View.INVISIBLE }
        view = nativeContainer
        nativeContainer.addView(views.root, views.root.layoutParams ?: wrapSize())
        val media = views.mediaContainer?.let { host ->
            FrameLayout(host.context).also { frame ->
                mediaView = frame
                host.addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        }
        val nativeAdView = NativeAdView.Builder(nativeContainer)
            .withTitle(views.title)
            .withSponsored(views.sponsored)
            .apply {
                (views.callToAction as? Button)?.let(::withCtaButton)
                media?.let(::withMedia)
                views.icon?.let(::withLogo)
                views.body?.let(::withDescription)
            }
            .build()
        events = listener
        val fallbackAttribution = views.sponsored.text.toString()
        return try {
            suspendCancellableCoroutine { continuation ->
                binding = continuation
                container.addView(nativeContainer, wrapSize())
                // Legacy fills the title on the UI thread after showNativeAd returns.
                val watcher = views.title.doAfterTextChanged {
                    mainHandler.post {
                        if (view === nativeContainer && binding?.isActive == true) {
                            onTitleBound(nativeContainer, views, fallbackAttribution)
                        }
                    }
                }
                stopWatchingTitle = { views.title.removeTextChangedListener(watcher) }
                Tapsell.showNativeAd(adId, nativeAdView, activity, this)
            }
        } finally {
            binding = null
            clearTitleWatcher()
        }
    }

    private fun onTitleBound(nativeContainer: NativeAdViewContainer, views: NativeAdViews, fallbackAttribution: String) {
        if (views.title.text.isNullOrBlank() || !views.title.isVisibleWithin(views.root)) {
            finishBinding(tapsellFailure(AdsErrorCode.SHOW_FAILED, "Tapsell did not supply a visible native title."))
            return
        }
        views.sponsored.apply {
            if (text.isNullOrBlank()) text = fallbackAttribution
            visibility = View.VISIBLE
        }
        nativeContainer.visibility = View.VISIBLE
        finishBinding(ProviderResult.Success(Unit))
    }

    override fun onAdImpression() {
        mainHandler.post {
            if (binding != null) impressionPending = true else events?.onImpression()
        }
    }

    override fun onAdClicked() {
        mainHandler.post { if (binding == null) events?.onClicked() }
    }

    override fun onAdClosed(completionState: AdShowCompletionState) = Unit

    override fun onAdFailed(message: String) {
        mainHandler.post {
            val failure = tapsellFailure(AdsErrorCode.SHOW_FAILED, "Tapsell could not display the native ad.")
            if (binding != null) finishBinding(failure) else events?.onShowFailed(failure)
        }
    }

    private fun finishBinding(result: ProviderResult<Unit>) {
        val pending = binding ?: return
        binding = null
        val reportImpression = impressionPending && result is ProviderResult.Success
        impressionPending = false
        if (pending.isActive) {
            pending.resume(result)
            if (reportImpression) mainHandler.post { events?.onImpression() }
        }
    }

    private fun clearTitleWatcher() {
        stopWatchingTitle?.invoke()
        stopWatchingTitle = null
    }

    override fun destroy() {
        val currentId = responseId
        val currentView = view
        val currentMedia = mediaView
        responseId = null
        view = null
        mediaView = null
        binding = null
        events = null
        impressionPending = false
        clearTitleWatcher()
        try {
            currentId?.let(Tapsell::destroyNativeAd)
        } finally {
            try {
                (currentMedia?.parent as? ViewGroup)?.removeView(currentMedia)
            } finally {
                (currentView?.parent as? ViewGroup)?.removeView(currentView)
                currentView?.removeAllViews()
            }
        }
    }

    private fun wrapSize() = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
