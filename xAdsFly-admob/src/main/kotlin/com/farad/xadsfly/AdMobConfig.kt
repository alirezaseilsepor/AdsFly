package com.farad.xadsfly

import com.farad.xadsfly.internal.provider.admob.AdMobAdapter
import com.farad.xadsfly.spi.AdProviderAdapter

data class AdMobConfig(
    override val priority: Int,
    override val isActive: Boolean = true,
    override val bannerId: String? = null,
    override val nativeId: String? = null,
    override val interstitialId: String? = null,
    override val rewardedId: String? = null,
) : AdProviderConfig {
    override val network: AdNetwork get() = AdNetwork.ADMOB
    override fun createAdapter(): AdProviderAdapter = AdMobAdapter()
}
