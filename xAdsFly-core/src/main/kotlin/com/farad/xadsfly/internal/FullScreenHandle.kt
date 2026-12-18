package com.farad.xadsfly.internal

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import com.farad.xadsfly.AdHandle
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.AdsLogLevel
import com.farad.xadsfly.FullScreenAdListener
import com.farad.xadsfly.InterstitialAdHandle
import com.farad.xadsfly.RewardedAdHandle
import com.farad.xadsfly.RewardedAdListener
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderFullScreenAdListener
import com.farad.xadsfly.spi.ProviderInterstitialAd
import com.farad.xadsfly.spi.ProviderResult
import com.farad.xadsfly.spi.ProviderRewardedAd
import com.farad.xadsfly.spi.ProviderRewardedAdListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal abstract class FullScreenHandle<A : ProviderAd>(
    private val formatName: String,
    private val logger: AdsLoggerSink,
    private val onClosed: (FullScreenHandle<*>) -> Unit,
) : AdHandle {
    private val state = AtomicReference(State.LOADING)
    protected var network: AdNetwork? = null
        private set
    private var loadJob: Job? = null
    private var ad: A? = null
    private var expiresAt = 0L
    private var terminalError: AdsError? = null
    private val expire = Runnable { close(expirationError()) }

    override val isDestroyed: Boolean get() = state.get() == State.CLOSED

    fun start(scope: CoroutineScope, network: AdNetwork?, load: suspend () -> Unit) {
        if (isDestroyed) return
        this.network = network
        val job = scope.launch(start = CoroutineStart.LAZY) { load() }
        loadJob = job
        job.start()
    }

    fun keep(loadedAd: A, network: AdNetwork): Boolean {
        if (!state.compareAndSet(State.LOADING, State.READY)) {
            destroyAd(loadedAd)
            return false
        }
        loadJob = null
        ad = loadedAd
        this.network = network
        expiresAt = SystemClock.elapsedRealtime() + LIFETIME_MS
        mainHandler.postDelayed(expire, LIFETIME_MS)
        return !isDestroyed
    }

    fun discardBeforeShow(error: AdsError) {
        if (state.get() != State.SHOWING) {
            close(error.copy(network = network))
        }
    }

    protected fun showFullScreen(
        activity: Activity,
        listener: FullScreenAdListener,
        show: (A, ProviderFullScreenAdListener) -> Unit,
    ) {
        mainHandler.post { showOnMain(activity, listener, show) }
    }

    private fun showOnMain(
        activity: Activity,
        listener: FullScreenAdListener,
        show: (A, ProviderFullScreenAdListener) -> Unit,
    ) {
        val currentState: State = state.get()
        val stateError = when (currentState) {
            State.LOADING -> showFailure("The $formatName is still loading.")
            State.SHOWING -> showFailure("The $formatName has already been used.")
            State.CLOSED -> closedError()
            State.READY -> null
        }
        if (stateError != null) {
            listener.onShowFailed(stateError)
            return
        }

        val error = when {
            SystemClock.elapsedRealtime() >= expiresAt -> expirationError()
            activity.isFinishing || activity.isDestroyed -> showFailure("The activity is no longer available.")
            else -> null
        }
        if (error != null) {
            listener.onShowFailed(if (close(error)) error else closedError())
            return
        }
        if (!state.compareAndSet(State.READY, State.SHOWING)) {
            listener.onShowFailed(closedError())
            return
        }
        mainHandler.removeCallbacks(expire)
        val events = object : ProviderFullScreenAdListener {
            override fun onImpression() {
                if (!isDestroyed) network?.let(listener::onImpression)
            }

            override fun onClicked() {
                if (!isDestroyed) network?.let(listener::onClicked)
            }

            override fun onDismissed() {
                if (close()) network?.let(listener::onDismissed)
            }

            override fun onShowFailed(failure: ProviderResult.Failure) {
                val mappedError = failure.error.copy(network = network)
                if (close(mappedError)) {
                    logger.log(AdsLogLevel.WARNING, failure.diagnosticMessage ?: mappedError.message, mappedError)
                    listener.onShowFailed(mappedError)
                }
            }
        }
        try {
            show(checkNotNull(ad), events)
        } catch (_: RuntimeException) {
            events.onShowFailed(ProviderResult.Failure(showFailure("Could not show the $formatName.")))
        }
    }

    fun close(error: AdsError? = null): Boolean {
        if (state.getAndSet(State.CLOSED) == State.CLOSED) return false
        if (Looper.myLooper() == mainHandler.looper) release(error) else mainHandler.post { release(error) }
        return true
    }

    override fun destroy() {
        close()
    }

    private fun release(error: AdsError?) {
        terminalError = error
        mainHandler.removeCallbacks(expire)
        loadJob?.cancel()
        loadJob = null
        val currentAd = ad
        ad = null
        if (currentAd != null) destroyAd(currentAd)
        onClosed(this)
    }

    private fun destroyAd(ad: A) {
        try {
            ad.destroy()
        } catch (_: RuntimeException) {
            logger.log(AdsLogLevel.WARNING, "Could not release provider $formatName resources.")
        }
    }

    private fun expirationError() = AdsError(AdsErrorCode.AD_EXPIRED, "The $formatName has expired.", network)

    private fun showFailure(message: String) = AdsError(AdsErrorCode.SHOW_FAILED, message, network)

    private fun closedError(): AdsError = terminalError ?: showFailure("The $formatName was already released.")

    private enum class State { LOADING, READY, SHOWING, CLOSED }

    private companion object {
        val LIFETIME_MS = TimeUnit.MINUTES.toMillis(30)
    }
}

internal class InterstitialHandle(
    logger: AdsLoggerSink,
    onClosed: (FullScreenHandle<*>) -> Unit,
) : FullScreenHandle<ProviderInterstitialAd>("interstitial", logger, onClosed), InterstitialAdHandle {
    override fun show(activity: Activity, listener: FullScreenAdListener) {
        showFullScreen(activity, listener) { ad, events -> ad.show(activity, events) }
    }
}

internal class RewardedHandle(
    logger: AdsLoggerSink,
    onClosed: (FullScreenHandle<*>) -> Unit,
) : FullScreenHandle<ProviderRewardedAd>("rewarded ad", logger, onClosed), RewardedAdHandle {
    override fun show(activity: Activity, listener: RewardedAdListener) {
        showFullScreen(activity, listener) { ad, events ->
            var rewardDelivered = false
            ad.show(activity, object : ProviderRewardedAdListener, ProviderFullScreenAdListener by events {
                override fun onRewarded() {
                    val rewardedNetwork = network ?: return
                    if (isDestroyed || rewardDelivered) return
                    rewardDelivered = true
                    listener.onRewarded(rewardedNetwork)
                }
            })
        }
    }
}
