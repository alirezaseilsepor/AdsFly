package com.farad.xadsfly

import android.app.Activity
import android.content.Context
import com.farad.xadsfly.internal.mainHandler
import com.farad.xadsfly.spi.ManifestMetadata
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.FormError
import com.google.android.ump.UserMessagingPlatform
import java.lang.ref.WeakReference

/** Google UMP integration. The app forwards the resulting [AdsConsent] to [AdsFly.applyConsent]. */
object GoogleUmpConsentManager {
    private const val ADMOB_APP_ID = "com.google.android.gms.ads.APPLICATION_ID"
    private var activeRequest: ConsentRequest? = null
    private var pendingRequest: ConsentRequest? = null

    /**
     * Refreshes UMP at app launch and shows its consent form if required. The result uses UMP's
     * request eligibility and leaves personalization unspecified. Child-directed requests are
     * tagged as under the age of consent before UMP contacts its backend.
     */
    fun request(activity: Activity, audience: AdsAudience, onResult: (AdsConsent) -> Unit) =
        enqueue(activity, Operation.REFRESH, audience, onResult)

    /** Whether the app should present a UMP privacy options entry point after refreshing consent. */
    fun isPrivacyOptionsRequired(context: Context): Boolean =
        UserMessagingPlatform.getConsentInformation(context.applicationContext).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    /** Opens the privacy options form from the app's privacy settings. */
    fun showPrivacyOptions(activity: Activity, onResult: (AdsConsent) -> Unit) =
        enqueue(activity, Operation.PRIVACY_OPTIONS, null, onResult)

    private fun enqueue(
        activity: Activity,
        operation: Operation,
        audience: AdsAudience?,
        onResult: (AdsConsent) -> Unit,
    ) {
        mainHandler.post {
            if (activity.isFinishing || activity.isDestroyed) {
                onResult(AdsConsent(canRequestAds = false))
                return@post
            }
            val existing = activeRequest?.takeIf { it.operation == operation && it.audience == audience }
                ?: pendingRequest?.takeIf { it.operation == operation && it.audience == audience }
            if (existing != null) {
                existing.activity = WeakReference(activity)
                existing.callbacks += onResult
                return@post
            }

            val context = activity.applicationContext
            if (ManifestMetadata.read(context, ADMOB_APP_ID) == null) {
                val error = AdsError(AdsErrorCode.INVALID_CONFIG, "Missing manifest entry $ADMOB_APP_ID.")
                AdsDiagnostics.log(AdsLogLevel.WARNING, error.message, error)
                onResult(AdsConsent(canRequestAds = false))
                return@post
            }

            val information = UserMessagingPlatform.getConsentInformation(context)
            val request = ConsentRequest(operation, audience, information, WeakReference(activity), mutableListOf(onResult))
            if (activeRequest == null) {
                start(request)
            } else {
                // Keep one follow-up operation while the current UMP UI or network call completes.
                pendingRequest = request
            }
        }
    }

    private fun start(request: ConsentRequest) {
        activeRequest = request
        val activity = request.activity.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            finish(request)
            return
        }
        callUmp(request) {
            when (request.operation) {
                Operation.REFRESH -> request.information.requestConsentInfoUpdate(
                    activity,
                    ConsentRequestParameters.Builder()
                        .setTagForUnderAgeOfConsent(request.audience == AdsAudience.CHILD)
                        .build(),
                    { mainHandler.post { showRequiredForm(request) } },
                    { error -> finish(request, error) },
                )
                Operation.PRIVACY_OPTIONS -> UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
                    finish(request, error)
                }
            }
        }
    }

    private fun showRequiredForm(request: ConsentRequest) {
        if (activeRequest !== request) return
        val activity = request.activity.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            finish(request)
            return
        }
        callUmp(request) {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error -> finish(request, error) }
        }
    }

    private fun callUmp(request: ConsentRequest, call: () -> Unit) {
        try {
            call()
        } catch (_: RuntimeException) {
            AdsDiagnostics.log(AdsLogLevel.WARNING, "Could not perform the Google UMP operation.")
            finish(request)
        }
    }

    private fun finish(request: ConsentRequest, error: FormError? = null) {
        mainHandler.post {
            if (activeRequest !== request) return@post
            activeRequest = null
            val next = pendingRequest
            pendingRequest = null
            if (error != null) {
                AdsDiagnostics.log(AdsLogLevel.WARNING, "Google UMP failed with code ${error.errorCode}.")
            }

            val consent = AdsConsent(canRequestAds = request.information.canRequestAds())
            try {
                for (callback in request.callbacks) callback(consent)
            } finally {
                next?.let(::start)
            }
        }
    }

    private enum class Operation { REFRESH, PRIVACY_OPTIONS }

    private class ConsentRequest(
        val operation: Operation,
        val audience: AdsAudience?,
        val information: ConsentInformation,
        var activity: WeakReference<Activity>,
        val callbacks: MutableList<(AdsConsent) -> Unit>,
    )
}
