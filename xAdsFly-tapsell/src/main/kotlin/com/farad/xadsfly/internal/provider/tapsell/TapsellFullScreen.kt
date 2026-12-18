package com.farad.xadsfly.internal.provider.tapsell

import com.farad.xadsfly.AdFormat
import com.farad.xadsfly.AdsErrorCode
import com.farad.xadsfly.spi.ProviderAd
import com.farad.xadsfly.spi.ProviderResult
import ir.tapsell.mediation.ad.request.RequestResultListener
import kotlinx.coroutines.CompletableDeferred

internal suspend fun <T : ProviderAd> loadTapsellFullScreen(
    zoneId: String,
    format: AdFormat,
    request: (String, RequestResultListener) -> Unit,
    createAd: (String) -> T,
): ProviderResult<T> {
    tapsellZoneIdFailure(zoneId, format)?.let { return it }

    val response = CompletableDeferred<ProviderResult<String>>()
    try {
        request(zoneId, object : RequestResultListener {
            override fun onSuccess(adId: String) {
                val result = if (adId.isBlank()) {
                    tapsellFailure(AdsErrorCode.LOAD_FAILED, "Tapsell returned an empty ${format.name.lowercase()} response.")
                } else {
                    ProviderResult.Success(adId)
                }
                response.complete(result)
            }

            override fun onFailure(message: String) {
                response.complete(tapsellLoadFailure(format, message))
            }
        })
        return when (val loaded = response.await()) {
            is ProviderResult.Failure -> loaded
            is ProviderResult.Success -> ProviderResult.Success(createAd(loaded.value))
        }
    } finally {
        // The SDK owns the fullscreen request. Stop accepting responses when our wait ends.
        response.cancel()
    }
}
