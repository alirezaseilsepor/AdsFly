package com.farad.xadsfly

enum class AdsErrorCode {
    INVALID_CONFIG,
    NOT_INITIALIZED,
    CONSENT_REQUIRED,
    MISSING_AD_ID,
    INVALID_SIZE,
    NO_FILL,
    NETWORK_ERROR,
    TIMEOUT,
    LOAD_FAILED,
    SHOW_FAILED,
    AD_EXPIRED,
    AUDIENCE_CHANGED,
    UNKNOWN,
    ADS_DISABLED,
}

/** A provider-neutral error. [cause] is reserved for SDK errors safe to expose to the app. */
data class AdsError(
    val code: AdsErrorCode,
    val message: String,
    val network: AdNetwork? = null,
    val cause: Throwable? = null,
)
