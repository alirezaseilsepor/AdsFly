package com.farad.xadsfly.internal

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdHandle
import com.farad.xadsfly.AdLoadListener
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdProviderConfig
import com.farad.xadsfly.AdSource
import com.farad.xadsfly.AdViewListener
import com.farad.xadsfly.AdsConfig
import com.farad.xadsfly.AdsConsent
import com.farad.xadsfly.AdsAudience
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.AdsFly
import com.farad.xadsfly.AdsLogLevel
import com.farad.xadsfly.InterstitialAdHandle
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.RewardedAdHandle
import com.farad.xadsfly.forNetwork
import com.farad.xadsfly.spi.AdProviderAdapter
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderAdListener
import com.farad.xadsfly.spi.ProviderResult
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val defaultAdsSdk by lazy { DefaultAdsSdk() }

internal class DefaultAdsSdk : AdsFly {
    internal val logger = AdsLoggerSink()

    // Adapter initialization belongs to the process. Each ad handle cancels its child job on release.
    private val sdkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val viewAds = Collections.newSetFromMap(WeakHashMap<AdViewHandle, Boolean>())
    private val fullScreenAds = Collections.newSetFromMap(WeakHashMap<FullScreenHandle<*>, Boolean>())
    private var configuration: Configuration? = null
    private var configurationError: AdsError? = null
    private var consent: AdsConsent? = null
    private var audience: AdsAudience? = null
    private var adsEnabled = true

    override fun initialize(context: Context, config: AdsConfig) {
        val applicationContext = context.applicationContext
        val snapshot = config.copy(providers = config.providers.toList())
        mainHandler.post { configure(applicationContext, snapshot) }
    }

    private fun configure(context: Context, config: AdsConfig) {
        if (configuration != null) return
        logger.delegate = config.logger
        audience = config.audience

        if (config.providers.distinctBy { it.network }.size != config.providers.size) {
            val error = AdsError(AdsErrorCode.INVALID_CONFIG, "Configure each ad network at most once.")
            configurationError = error
            logger.log(AdsLogLevel.ERROR, error.message, error)
            return
        }

        val providers = config.providers.filter { it.isActive }.map { providerConfig ->
            val adapter = providerConfig.createAdapter()
            val providerError = (when {
                adapter.network != providerConfig.network -> AdsError(
                    AdsErrorCode.INVALID_CONFIG,
                    "The provider config and adapter network IDs do not match.",
                    providerConfig.network,
                )
                else -> try {
                    adapter.validate(context)
                } catch (_: RuntimeException) {
                    AdsError(AdsErrorCode.INVALID_CONFIG, "Could not validate the provider configuration.", adapter.network)
                }
            })?.copy(network = adapter.network)
            if (providerError != null) {
                logger.log(AdsLogLevel.WARNING, providerError.message, providerError)
            }
            ProviderState(providerConfig, adapter, providerError)
        }.sortedBy { it.config.priority }

        configuration = Configuration(context, providers)
        configurationError = null
        refreshProviders()
    }

    override fun setAdsEnabled(enabled: Boolean) {
        mainHandler.post {
            if (adsEnabled == enabled) return@post

            adsEnabled = enabled
            if (enabled) {
                refreshProviders()
            } else {
                discardAdsForEligibilityChange(adsDisabledError)
            }
        }
    }

    override fun applyConsent(consent: AdsConsent) {
        mainHandler.post {
            val previousConsent = this.consent
            this.consent = consent
            if (previousConsent != consent) {
                discardAdsForEligibilityChange(
                    AdsError(AdsErrorCode.CONSENT_REQUIRED, "Consent changed before the ad was shown."),
                )
            }
            refreshProviders()
        }
    }

    override fun applyAudience(audience: AdsAudience) {
        mainHandler.post {
            val previousAudience = this.audience
            this.audience = audience
            if (previousAudience != null && previousAudience != audience) {
                discardAdsForEligibilityChange(
                    AdsError(AdsErrorCode.AUDIENCE_CHANGED, "Audience policy changed before the ad was shown."),
                )
            }
            refreshProviders()
        }
    }

    private fun discardAdsForEligibilityChange(error: AdsError) {
        viewAds.toList().forEach { it.destroy() }
        fullScreenAds.toList().forEach { it.discardBeforeShow(error) }
    }

    private fun refreshProviders() {
        val configuration = configuration ?: return
        val currentConsent = consent ?: return
        val currentAudience = audience ?: return
        val canStartProviders = adsEnabled && currentConsent.canRequestAds
        for (provider in configuration.providers) {
            if (provider.configurationError != null) continue
            val needsInitialization = !provider.initialized && provider.initialization == null
            if (!canStartProviders && needsInitialization) continue
            if (!applyProviderPolicy(provider, currentConsent, currentAudience)) continue
            if (needsInitialization) {
                startProvider(provider, configuration.context)
            }
        }
    }

    private fun applyProviderPolicy(
        provider: ProviderState,
        consent: AdsConsent,
        audience: AdsAudience,
    ): Boolean {
        if (provider.appliedConsent == consent && provider.appliedAudience == audience) return true
        provider.appliedConsent = null
        provider.appliedAudience = null

        val requestConsent = if (audience != AdsAudience.GENERAL && consent.personalizedAds != false) {
            consent.copy(personalizedAds = false)
        } else {
            consent
        }
        val result = try {
            provider.adapter.applyRequestPolicy(requestConsent, audience)
        } catch (_: Exception) {
            ProviderResult.Failure(AdsError(AdsErrorCode.UNKNOWN, "Could not apply the provider request policy."))
        }
        if (result is ProviderResult.Failure) {
            logProviderFailure(provider.adapter, result)
            return false
        }
        provider.appliedConsent = consent
        provider.appliedAudience = audience
        return true
    }

    private fun startProvider(provider: ProviderState, context: Context) {
        provider.initializationError = null
        val job = sdkScope.launch(start = CoroutineStart.LAZY) {
            try {
                when (val result = provider.adapter.initialize(context)) {
                    is ProviderResult.Success -> provider.initialized = true
                    is ProviderResult.Failure -> {
                        provider.initializationError = result.error.copy(network = provider.adapter.network)
                        logProviderFailure(provider.adapter, result)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                val error = AdsError(AdsErrorCode.UNKNOWN, "Could not initialize the provider.", provider.adapter.network)
                provider.initializationError = error
                logger.log(AdsLogLevel.WARNING, error.message, error)
            } finally {
                provider.initialization = null
            }
        }
        provider.initialization = job
        job.start()
    }

    private fun logProviderFailure(adapter: AdProviderAdapter, failure: ProviderResult.Failure) {
        val error = failure.error.copy(network = adapter.network)
        logger.log(AdsLogLevel.WARNING, failure.diagnosticMessage ?: error.message, error)
    }

    override fun showBanner(
        activity: Activity,
        host: ViewGroup,
        lifecycleOwner: LifecycleOwner?,
        size: AdBannerSize,
        source: AdSource,
        listener: AdViewListener,
    ): AdHandle = showViewAd(
        activity, host, lifecycleOwner, AdFormat.BANNER, source, listener,
        prepare = {
            host.awaitAdLayout()
            if (bannerHostSize(host, size) == null) invalidBannerHost() else null
        },
    ) { _, container, target, events ->
        val hostSize = bannerHostSize(host, size) ?: return@showViewAd ProviderResult.Failure(invalidBannerHost())
        providerCall(AdsErrorCode.LOAD_FAILED, "Could not load a banner.") {
            attachAdContainer(host, container)
            target.provider.adapter.loadBanner(activity, container, target.adId, size, hostSize, events)
        }
    }

    private fun showViewAd(
        activity: Activity,
        host: ViewGroup,
        lifecycleOwner: LifecycleOwner?,
        format: AdFormat,
        source: AdSource,
        listener: AdViewListener,
        nativeLayout: NativeAdLayout? = null,
        prepare: suspend () -> AdsError? = { null },
        load: suspend (AdViewHandle, FrameLayout, AdTarget, ProviderAdListener) -> ProviderResult<ProviderAd>,
    ): AdHandle {
        val deadline = source.requestDeadline()
        val handle = AdViewHandle(logger)
        mainHandler.post {
            if (handle.isDestroyed) return@post
            if (activity.isFinishing || activity.isDestroyed || lifecycleOwner?.lifecycle?.currentState == Lifecycle.State.DESTROYED) {
                handle.destroy()
                return@post
            }
            val targets = when (val result = selectTargets(source, format, deadline, nativeLayout)) {
                is ProviderResult.Success -> result.value
                is ProviderResult.Failure -> {
                    if (handle.close()) listener.onLoadFailed(result.error)
                    return@post
                }
            }

            viewAds.add(handle)
            handle.start(sdkScope, host, lifecycleOwner, onClosed = { viewAds.remove(handle) }) {
                val result = runRequest(handle, format, targets, deadline, prepare) { target ->
                    requireViewRequestActive(handle, activity)
                    val container = handle.beginAttempt(host)
                    var kept = false
                    try {
                        val events = viewAdEvents(handle, container, target.provider, listener)
                        when (val loaded = load(handle, container, target, events)) {
                            is ProviderResult.Failure -> loaded
                            is ProviderResult.Success -> {
                                kept = handle.keep(loaded.value)
                                requireViewRequestActive(handle, activity)
                                ProviderResult.Success(Unit)
                            }
                        }
                    } finally {
                        if (!kept) handle.discardAttempt(container)
                    }
                }
                if (activity.isFinishing || activity.isDestroyed) handle.destroy()
                when (result) {
                    is ProviderResult.Success -> if (!handle.isDestroyed) listener.onLoaded(result.value)
                    is ProviderResult.Failure -> if (handle.close()) listener.onLoadFailed(result.error)
                }
            }
        }
        return handle
    }

    private fun selectTargets(
        source: AdSource,
        format: AdFormat,
        deadline: Long?,
        nativeLayout: NativeAdLayout? = null,
    ): ProviderResult<List<AdTarget>> {
        if (deadlineReached(deadline)) return timeoutFailure()
        requestBlock()?.let { return ProviderResult.Failure(it) }
        val formatName = format.name.lowercase()
        val providers = configuration?.providers.orEmpty().filter { provider ->
            val adapter = provider.adapter
            format in adapter.supportedFormats &&
                (nativeLayout == null || adapter.supportsNativeLayout(nativeLayout.forNetwork(adapter.network)))
        }
        val chosenNetwork = when (source) {
            AdSource.Default -> {
                val targets = providers.mapNotNull { provider ->
                    val id = provider.config.idFor(format)?.trim()
                    if (id.isNullOrEmpty()) null else AdTarget(provider, id)
                }
                return if (targets.isEmpty()) noProviderLoaded(format) else ProviderResult.Success(targets)
            }
            is AdSource.Provider -> source.network
            is AdSource.Custom -> source.network
        }
        val provider = providers.firstOrNull { it.adapter.network == chosenNetwork } ?: return ProviderResult.Failure(
            AdsError(AdsErrorCode.LOAD_FAILED, "No active $formatName provider is available for this request.", chosenNetwork),
        )

        provider.configurationError?.let { return ProviderResult.Failure(it) }
        val adId = ((source as? AdSource.Custom)?.id ?: provider.config.idFor(format))?.trim()
        if (adId.isNullOrEmpty()) {
            return ProviderResult.Failure(AdsError(AdsErrorCode.MISSING_AD_ID, "No $formatName ID was supplied.", provider.adapter.network))
        }
        return ProviderResult.Success(listOf(AdTarget(provider, adId)))
    }

    private fun AdProviderConfig.idFor(format: AdFormat): String? = when (format) {
        AdFormat.BANNER -> bannerId
        AdFormat.NATIVE -> nativeId
        AdFormat.INTERSTITIAL -> interstitialId
        AdFormat.REWARDED -> rewardedId
    }

    private fun bannerHostSize(host: ViewGroup, size: AdBannerSize): BannerHostSize? {
        val hostSize = BannerHostSize(host)
        if (hostSize.widthDp <= 0) return null
        if (size is AdBannerSize.Fixed && !hostSize.fits(size.widthDp, size.heightDp)) return null
        return hostSize
    }

    private fun invalidBannerHost() = AdsError(AdsErrorCode.INVALID_SIZE, "The banner does not fit its host.")

    override fun showNative(
        activity: Activity,
        host: ViewGroup,
        lifecycleOwner: LifecycleOwner?,
        layout: NativeAdLayout,
        source: AdSource,
        listener: AdViewListener,
    ): AdHandle = showViewAd(activity, host, lifecycleOwner, AdFormat.NATIVE, source, listener, layout) { handle, container, target, events ->
        loadNative(handle, activity, host, container, layout, target, events)
    }

    private suspend fun loadNative(
        handle: AdViewHandle,
        activity: Activity,
        host: ViewGroup,
        container: FrameLayout,
        layout: NativeAdLayout,
        target: AdTarget,
        events: ProviderAdListener,
    ): ProviderResult<ProviderAd> {
        val adapter = target.provider.adapter
        val networkLayout = layout.forNetwork(adapter.network)
        val views = when (val created = providerCall(AdsErrorCode.INVALID_CONFIG, "Could not create a valid native ad layout.") {
            ProviderResult.Success(adapter.createNativeViews(networkLayout, container))
        }) {
            is ProviderResult.Success -> created.value
            is ProviderResult.Failure -> return created
        }
        val ad = when (val loaded = providerCall(AdsErrorCode.LOAD_FAILED, "Could not load a native ad.") {
            adapter.loadNative(activity, target.adId)
        }) {
            is ProviderResult.Success -> loaded.value
            is ProviderResult.Failure -> return loaded
        }

        var transferred = false
        try {
            requireViewRequestActive(handle, activity)
            val result = providerCall(AdsErrorCode.SHOW_FAILED, "Could not display the native ad.") {
                attachAdContainer(host, container)
                withTimeoutOrNull(TimeUnit.MINUTES.toMillis(30)) {
                    ad.show(activity, container, views, events)
                } ?: ProviderResult.Failure(AdsError(AdsErrorCode.AD_EXPIRED, "The native ad expired before it could be displayed."))
            }
            return when (result) {
                is ProviderResult.Failure -> result
                is ProviderResult.Success -> {
                    transferred = true
                    ProviderResult.Success(ad)
                }
            }
        } finally {
            if (!transferred) handle.discard(ad)
        }
    }

    private fun requireViewRequestActive(handle: AdViewHandle, activity: Activity) {
        if (handle.isDestroyed || activity.isFinishing || activity.isDestroyed) {
            throw CancellationException("The view ad request was released.")
        }
    }

    private fun attachAdContainer(host: ViewGroup, container: FrameLayout) {
        host.addView(container, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun viewAdEvents(
        handle: AdViewHandle,
        container: FrameLayout,
        provider: ProviderState,
        listener: AdViewListener,
    ): ProviderAdListener =
        object : ProviderAdListener {
            override fun onImpression() {
                if (handle.owns(container)) listener.onImpression(provider.adapter.network)
            }

            override fun onClicked() {
                if (handle.owns(container)) listener.onClicked(provider.adapter.network)
            }

            override fun onShowFailed(failure: ProviderResult.Failure) {
                if (handle.owns(container)) logProviderFailure(provider.adapter, failure)
            }
        }

    override fun loadInterstitial(
        source: AdSource,
        listener: AdLoadListener<InterstitialAdHandle>,
    ): AdHandle = loadFullScreen(
        source = source,
        format = AdFormat.INTERSTITIAL,
        handle = InterstitialHandle(logger) { fullScreenAds.remove(it) },
        listener = listener,
        load = AdProviderAdapter::loadInterstitial,
    )

    override fun loadRewarded(
        source: AdSource,
        listener: AdLoadListener<RewardedAdHandle>,
    ): AdHandle = loadFullScreen(
        source = source,
        format = AdFormat.REWARDED,
        handle = RewardedHandle(logger) { fullScreenAds.remove(it) },
        listener = listener,
        load = AdProviderAdapter::loadRewarded,
    )

    private fun <A : ProviderAd, H : FullScreenHandle<A>> loadFullScreen(
        source: AdSource,
        format: AdFormat,
        handle: H,
        listener: AdLoadListener<in H>,
        load: suspend (AdProviderAdapter, Context, String) -> ProviderResult<A>,
    ): AdHandle {
        val deadline = source.requestDeadline()
        mainHandler.post {
            if (handle.isDestroyed) return@post
            val targets = when (val result = selectTargets(source, format, deadline)) {
                is ProviderResult.Success -> result.value
                is ProviderResult.Failure -> {
                    if (handle.close(result.error)) listener.onLoadFailed(result.error)
                    return@post
                }
            }

            val context = checkNotNull(configuration).context
            fullScreenAds.add(handle)
            val requestedNetwork = if (source == AdSource.Default) null else targets.single().provider.adapter.network
            handle.start(sdkScope, requestedNetwork) {
                val result = runRequest(handle, format, targets, deadline) { target ->
                    val adapter = target.provider.adapter
                    val loaded = providerCall(AdsErrorCode.LOAD_FAILED, "Could not load the ${format.name.lowercase()} ad.") {
                        load(adapter, context, target.adId)
                    }
                    when (loaded) {
                        is ProviderResult.Failure -> loaded
                        is ProviderResult.Success -> {
                            handle.keep(loaded.value, adapter.network)
                            ProviderResult.Success(Unit)
                        }
                    }
                }
                when (result) {
                    is ProviderResult.Success -> if (!handle.isDestroyed) listener.onLoaded(handle)
                    is ProviderResult.Failure -> if (handle.close(result.error)) listener.onLoadFailed(result.error)
                }
            }
        }
        return handle
    }

    private suspend fun runRequest(
        handle: AdHandle,
        format: AdFormat,
        targets: List<AdTarget>,
        deadline: Long?,
        prepare: suspend () -> AdsError? = { null },
        attempt: suspend (AdTarget) -> ProviderResult<Unit>,
    ): ProviderResult<AdNetwork> {
        suspend fun tryTargets(): ProviderResult<AdNetwork> {
            prepare()?.let { error ->
                val network = if (deadline == null) targets.single().provider.adapter.network else null
                return ProviderResult.Failure(error.copy(network = network))
            }
            for (target in targets) {
                requireRequestActive(handle)
                if (deadlineReached(deadline)) return timeoutFailure()
                requestBlock()?.let { return ProviderResult.Failure(it) }

                val provider = target.provider
                awaitProviderInitialization(provider)
                requireRequestActive(handle)
                if (deadlineReached(deadline)) return timeoutFailure()
                requestBlock()?.let { return ProviderResult.Failure(it) }

                val error = provider.configurationError ?: provider.readinessError(format, consent, audience)
                val result = if (error == null) attempt(target) else ProviderResult.Failure(error)
                when (result) {
                    is ProviderResult.Success -> return ProviderResult.Success(provider.adapter.network)
                    is ProviderResult.Failure -> {
                        logProviderFailure(provider.adapter, result)
                        if (deadline == null) {
                            return ProviderResult.Failure(result.error.copy(network = provider.adapter.network))
                        }
                    }
                }
            }
            return noProviderLoaded(format)
        }

        return try {
            requireRequestActive(handle)
            if (deadline == null) {
                tryTargets()
            } else {
                // Attempts hand resources to the handle before leaving the timed block.
                val result = withTimeoutOrNull(deadline - SystemClock.elapsedRealtime()) { tryTargets() }
                if (result == null || deadlineReached(deadline)) timeoutFailure() else result
            }
        } catch (cancellation: CancellationException) {
            handle.destroy()
            throw cancellation
        }
    }

    private suspend fun awaitProviderInitialization(provider: ProviderState) {
        if (provider.configurationError != null) return
        provider.initialization?.join()
        if (provider.initializationError?.code != AdsErrorCode.TIMEOUT || !provider.adapter.canRetryInitialization()) return

        val config = configuration ?: return
        val currentConsent = consent?.takeIf { it.canRequestAds } ?: return
        val currentAudience = audience ?: return
        if (applyProviderPolicy(provider, currentConsent, currentAudience)) {
            startProvider(provider, config.context)
            provider.initialization?.join()
        }
    }

    private suspend fun requireRequestActive(handle: AdHandle) {
        currentCoroutineContext().ensureActive()
        if (handle.isDestroyed) throw CancellationException("The ad request was released.")
    }

    private inline fun <T> providerCall(
        code: AdsErrorCode,
        message: String,
        block: () -> ProviderResult<T>,
    ): ProviderResult<T> = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: RuntimeException) {
        ProviderResult.Failure(AdsError(code, message))
    }

    private fun AdSource.requestDeadline(): Long? =
        if (this == AdSource.Default) SystemClock.elapsedRealtime() + WATERFALL_TIMEOUT_MS else null

    private fun deadlineReached(deadline: Long?): Boolean = deadline != null && SystemClock.elapsedRealtime() >= deadline

    private fun timeoutFailure() = ProviderResult.Failure(AdsError(AdsErrorCode.TIMEOUT, "The ad request timed out."))

    private fun noProviderLoaded(format: AdFormat) =
        ProviderResult.Failure(AdsError(AdsErrorCode.LOAD_FAILED, "No provider loaded the ${format.name.lowercase()} ad."))

    private fun requestBlock(): AdsError? = when {
        !adsEnabled -> adsDisabledError
        configurationError != null -> configurationError
        configuration == null -> AdsError(AdsErrorCode.NOT_INITIALIZED, "Call AdsFly.initialize first.")
        consent?.canRequestAds != true -> AdsError(AdsErrorCode.CONSENT_REQUIRED, "Consent does not permit ad requests.")
        else -> null
    }

    private class Configuration(val context: Context, val providers: List<ProviderState>)

    private class AdTarget(val provider: ProviderState, val adId: String)

    private class ProviderState(
        val config: AdProviderConfig,
        val adapter: AdProviderAdapter,
        val configurationError: AdsError?,
    ) {
        var appliedConsent: AdsConsent? = null
        var appliedAudience: AdsAudience? = null
        var initialization: Job? = null
        var initializationError: AdsError? = null
        var initialized = false

        fun readinessError(
            format: AdFormat,
            consent: AdsConsent?,
            audience: AdsAudience?,
        ): AdsError? = initializationError ?: when {
            !initialized || appliedConsent != consent || appliedAudience != audience || !adapter.isAvailable(format) ->
                AdsError(AdsErrorCode.LOAD_FAILED, "The ${format.name.lowercase()} provider is unavailable.", adapter.network)
            else -> null
        }
    }

    private companion object {
        const val WATERFALL_TIMEOUT_MS = 20_000L
        val adsDisabledError = AdsError(AdsErrorCode.ADS_DISABLED, "The app has disabled ads.")
    }
}
