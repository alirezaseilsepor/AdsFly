package com.farad.xadsfly

/** Stable provider identifier. New provider artifacts do not require a Core release. */
@JvmInline
value class AdNetwork private constructor(val id: String) {
    companion object {
        val ADMOB = AdNetwork("admob")
        val YANDEX = AdNetwork("yandex")
        val TAPSELL = AdNetwork("tapsell")

        /** Creates an identifier for a provider implemented outside the built-in artifacts. */
        fun of(id: String): AdNetwork {
            val normalized = id.trim().lowercase()
            require(normalized.matches(Regex("[a-z][a-z0-9._-]*"))) { "Invalid ad network ID." }
            return AdNetwork(normalized)
        }
    }
}

sealed interface AdSource {
    /** Tries eligible networks in priority order, with up to 20 seconds for the entire request. */
    data object Default : AdSource

    /** Requests one network with its configured ID and no fallback. */
    data class Provider(val network: AdNetwork) : AdSource

    /** Requests one network with an ID supplied for this request and no fallback. */
    data class Custom(val network: AdNetwork, val id: String) : AdSource
}
