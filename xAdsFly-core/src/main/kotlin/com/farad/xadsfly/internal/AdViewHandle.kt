package com.farad.xadsfly.internal

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RestrictTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.farad.xadsfly.AdHandle
import com.farad.xadsfly.AdsLogLevel
import com.farad.xadsfly.R
import com.farad.xadsfly.spi.ProviderAd
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

internal class AdViewHandle(private val logger: AdsLoggerSink) : AdHandle {
    private val destroyed = AtomicBoolean()
    private var job: Job? = null
    private var ad: ProviderAd? = null
    private var container: FrameLayout? = null
    private var detach: (() -> Unit)? = null

    override val isDestroyed: Boolean get() = destroyed.get()

    fun start(
        scope: CoroutineScope,
        host: ViewGroup,
        owner: LifecycleOwner?,
        onClosed: () -> Unit,
        load: suspend () -> Unit,
    ) {
        (host.getTag(R.id.xadsfly_view_ad_handle) as? AdViewHandle)?.release()
        host.setTag(R.id.xadsfly_view_ad_handle, this)

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) destroy()
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) = destroy()
        }
        detach = {
            owner?.lifecycle?.removeObserver(observer)
            host.removeOnAttachStateChangeListener(attachListener)
            if (host.getTag(R.id.xadsfly_view_ad_handle) === this) host.setTag(R.id.xadsfly_view_ad_handle, null)
            onClosed()
        }
        host.addOnAttachStateChangeListener(attachListener)
        owner?.lifecycle?.addObserver(observer)

        if (isDestroyed) {
            release()
            return
        }
        val requestJob = scope.launch(start = CoroutineStart.LAZY) { load() }
        job = requestJob
        requestJob.start()
    }

    fun beginAttempt(host: ViewGroup): FrameLayout = FrameLayout(host.context).also { container = it }

    fun discardAttempt(attempt: FrameLayout) {
        if (container === attempt) container = null
        (attempt.parent as? ViewGroup)?.removeView(attempt)
    }

    fun keep(loadedAd: ProviderAd): Boolean {
        if (isDestroyed) {
            discard(loadedAd)
            return false
        }
        ad = loadedAd
        return true
    }

    fun owns(container: FrameLayout): Boolean = !isDestroyed && ad != null && this.container === container

    fun close(): Boolean {
        if (!destroyed.compareAndSet(false, true)) return false
        if (Looper.myLooper() == mainHandler.looper) release() else mainHandler.post(::release)
        return true
    }

    override fun destroy() {
        close()
    }

    private fun release() {
        destroyed.set(true)
        job?.cancel()
        job = null
        val currentAd = ad
        val currentContainer = container
        val removeViewsAndListeners = detach
        ad = null
        container = null
        detach = null
        if (currentAd != null) discard(currentAd)
        try {
            (currentContainer?.parent as? ViewGroup)?.removeView(currentContainer)
        } finally {
            removeViewsAndListeners?.invoke()
        }
    }

    fun discard(ad: ProviderAd) {
        try {
            ad.destroy()
        } catch (_: RuntimeException) {
            logger.log(AdsLogLevel.WARNING, "Could not release provider view-ad resources.")
        }
    }
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
suspend fun View.awaitAdLayout() {
    if (isLaidOut && !isLayoutRequested) return

    var listener: View.OnLayoutChangeListener? = null
    try {
        suspendCancellableCoroutine<Unit> { continuation ->
            val callback = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                mainHandler.post { if (continuation.isActive) continuation.resume(Unit) }
            }
            listener = callback
            addOnLayoutChangeListener(callback)
        }
    } finally {
        listener?.let(::removeOnLayoutChangeListener)
    }
}
