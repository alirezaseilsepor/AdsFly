package com.farad.xadsfly

import androidx.annotation.RestrictTo
import com.farad.xadsfly.internal.defaultAdsSdk

/** Internal diagnostics bridge for xAdsFly provider and consent artifacts. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
object AdsDiagnostics {
    fun log(level: AdsLogLevel, message: String, error: AdsError? = null) {
        defaultAdsSdk.logger.log(level, message, error)
    }
}
