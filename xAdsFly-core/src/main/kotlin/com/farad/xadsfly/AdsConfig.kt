package com.farad.xadsfly

import androidx.annotation.RestrictTo
import com.farad.xadsfly.spi.AdProviderAdapter

/** Configuration supplied by the consuming app, with at most one entry per ad network. */
data class AdsConfig(
    val audience: AdsAudience,
    val providers: List<AdProviderConfig>,
    val logger: AdsLogger = AdsLogger.NoOp,
)

/**
 * Settings for a network. A lower [priority] is tried first in the default waterfall.
 * Inactive networks are skipped. A null format ID means there is no default ID for that format.
 */
interface AdProviderConfig {
    val network: AdNetwork
    val priority: Int
    val isActive: Boolean
    val bannerId: String?
    val nativeId: String?
    val interstitialId: String?
    val rewardedId: String?

    /** Creates the provider integration shipped by a separate xAdsFly artifact. */
    @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
    fun createAdapter(): AdProviderAdapter
}
