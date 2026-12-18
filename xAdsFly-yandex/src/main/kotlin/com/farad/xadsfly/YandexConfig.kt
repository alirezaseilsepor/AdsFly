package com.farad.xadsfly

import com.farad.xadsfly.internal.provider.yandex.YandexAdapter
import com.farad.xadsfly.spi.AdProviderAdapter

data class YandexConfig(
    override val priority: Int,
    override val isActive: Boolean = true,
    override val bannerId: String? = null,
    override val nativeId: String? = null,
    override val interstitialId: String? = null,
    override val rewardedId: String? = null,
) : AdProviderConfig {
    override val network: AdNetwork get() = AdNetwork.YANDEX
    override fun createAdapter(): AdProviderAdapter = YandexAdapter()
}
