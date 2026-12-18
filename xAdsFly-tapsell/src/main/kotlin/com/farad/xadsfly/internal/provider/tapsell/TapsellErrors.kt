package com.farad.xadsfly.internal.provider.tapsell

import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.spi.ProviderResult

private val tapsellZoneIdPattern = Regex("[a-fA-F0-9]{24}|[a-fA-F0-9]{8}(?:-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")

// SDK 1.4.0 drops malformed zone IDs without invoking RequestResultListener.
internal fun tapsellZoneIdFailure(zoneId: String, format: AdFormat): ProviderResult.Failure? {
    if (tapsellZoneIdPattern.matches(zoneId)) return null
    return tapsellFailure(AdsErrorCode.INVALID_CONFIG, "The Tapsell ${format.name.lowercase()} zone ID is invalid.")
}

internal fun tapsellLoadFailure(format: AdFormat, message: String): ProviderResult.Failure {
    val code = when {
        message.contains("No ad available", ignoreCase = true) -> AdsErrorCode.NO_FILL
        message.contains("Banner size not supported", ignoreCase = true) -> AdsErrorCode.INVALID_SIZE
        message.contains("App is inactive", ignoreCase = true) -> AdsErrorCode.INVALID_CONFIG
        message.contains("requestParams is not valid", ignoreCase = true) -> AdsErrorCode.INVALID_CONFIG
        else -> AdsErrorCode.LOAD_FAILED
    }
    return tapsellFailure(code, "Tapsell could not load the ${format.name.lowercase()}.")
}

internal fun tapsellFailure(code: AdsErrorCode, message: String, diagnostic: String? = null) =
    ProviderResult.Failure(AdsError(code, message, AdNetwork.TAPSELL), diagnosticMessage = diagnostic)
