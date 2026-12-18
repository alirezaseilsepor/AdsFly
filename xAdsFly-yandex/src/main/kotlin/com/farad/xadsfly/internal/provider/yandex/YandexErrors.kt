package com.farad.xadsfly.internal.provider.yandex

import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.spi.ProviderResult
import com.yandex.mobile.ads.common.AdRequestError

internal fun AdRequestError.toProviderFailure(format: AdFormat): ProviderResult.Failure {
    val mappedCode = when (code) {
        AdRequestError.Code.INVALID_REQUEST -> AdsErrorCode.INVALID_CONFIG
        AdRequestError.Code.NETWORK_ERROR -> AdsErrorCode.NETWORK_ERROR
        AdRequestError.Code.NO_FILL -> AdsErrorCode.NO_FILL
        else -> AdsErrorCode.LOAD_FAILED
    }
    val formatName = format.name.lowercase()
    return ProviderResult.Failure(
        AdsError(mappedCode, "Yandex could not load the $formatName.", AdNetwork.YANDEX),
        diagnosticMessage = "Yandex $formatName load failed with code $code.",
    )
}
