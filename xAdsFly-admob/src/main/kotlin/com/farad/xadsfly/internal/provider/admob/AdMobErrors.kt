package com.farad.xadsfly.internal.provider.admob

import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.spi.ProviderResult
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError

internal fun LoadAdError.toProviderFailure(format: AdFormat): ProviderResult.Failure {
    val mappedCode = when (code) {
        LoadAdError.ErrorCode.APP_ID_MISSING, LoadAdError.ErrorCode.INVALID_REQUEST -> AdsErrorCode.INVALID_CONFIG
        LoadAdError.ErrorCode.NETWORK_ERROR -> AdsErrorCode.NETWORK_ERROR
        LoadAdError.ErrorCode.NO_FILL -> AdsErrorCode.NO_FILL
        LoadAdError.ErrorCode.TIMEOUT -> AdsErrorCode.TIMEOUT
        else -> AdsErrorCode.LOAD_FAILED
    }
    val formatName = format.name.lowercase()
    return ProviderResult.Failure(
        AdsError(mappedCode, "AdMob could not load the $formatName.", AdNetwork.ADMOB),
        diagnosticMessage = "AdMob $formatName load failed with $code.",
    )
}
