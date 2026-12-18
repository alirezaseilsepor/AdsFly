package com.farad.xadsfly.spi

import androidx.annotation.RestrictTo
import com.farad.xadsfly.AdsError

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
sealed interface ProviderResult<out T> {
    data class Success<T>(val value: T) : ProviderResult<T>

    /**
     * [error] is safe for the public callback. [diagnosticMessage] is for logging and must omit
     * full ad IDs and user data.
     */
    data class Failure(
        val error: AdsError,
        val diagnosticMessage: String? = null,
    ) : ProviderResult<Nothing>
}
