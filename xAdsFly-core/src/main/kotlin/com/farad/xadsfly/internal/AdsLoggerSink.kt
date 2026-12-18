package com.farad.xadsfly.internal

import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsLogLevel
import com.farad.xadsfly.AdsLogger

internal class AdsLoggerSink {
    var delegate: AdsLogger = AdsLogger.NoOp

    fun log(level: AdsLogLevel, message: String, error: AdsError? = null) {
        try {
            delegate.log(level, message, error)
        } catch (_: Exception) {
            // A consumer logger cannot interfere with SDK state or request callbacks.
        }
    }
}
