package com.farad.xadsfly

enum class AdsLogLevel {
    DEBUG,
    INFO,
    WARNING,
    ERROR,
}

fun interface AdsLogger {
    /** Implementations should return promptly and avoid blocking operations. */
    fun log(level: AdsLogLevel, message: String, error: AdsError?)

    companion object {
        val NoOp: AdsLogger = AdsLogger { _, _, _ -> }
    }
}
