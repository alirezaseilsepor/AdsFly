package com.farad.xadsfly

import com.farad.xadsfly.internal.provider.tapsell.TapsellAdapter
import com.farad.xadsfly.spi.AdProviderAdapter

data class TapsellConfig(
    override val priority: Int,
    override val isActive: Boolean = true,
    override val bannerId: String? = null,
    override val nativeId: String? = null,
    override val interstitialId: String? = null,
    override val rewardedId: String? = null,
) : AdProviderConfig {
    override val network: AdNetwork get() = AdNetwork.TAPSELL
    override fun createAdapter(): AdProviderAdapter = TapsellAdapter()
}
