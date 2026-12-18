package ir.nelinapp.myapplication

import android.content.Context
import android.util.Log
import com.farad.xadsfly.AdMobConfig
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdSource
import com.farad.xadsfly.AdsAudience
import com.farad.xadsfly.AdsConfig
import com.farad.xadsfly.AdsConsent
import com.farad.xadsfly.AdsFly
import com.farad.xadsfly.AdsLogger
import com.farad.xadsfly.TapsellConfig
import com.farad.xadsfly.YandexConfig

private const val SAMPLE_LOG_TAG = "AdsFlySample"

internal enum class SampleProvider(
    val title: String,
    val network: AdNetwork,
) {
    ADMOB("AdMob", AdNetwork.ADMOB),
    TAPSELL("Tapsell", AdNetwork.TAPSELL),
    YANDEX("Yandex", AdNetwork.YANDEX),
}

internal data class SampleProviderDraft(
    val provider: SampleProvider,
    val enabled: Boolean,
    val bannerId: String,
    val nativeId: String,
    val interstitialId: String,
    val rewardedId: String,
)

internal data class AppliedSampleConfiguration(
    val providerOrder: List<SampleProvider>,
) {
    val requestSources: List<SampleRequestSource> = buildList {
        add(SampleRequestSource("Waterfall", AdSource.Default))
        providerOrder.forEach { provider ->
            add(SampleRequestSource(provider.title, AdSource.Provider(provider.network)))
        }
    }
}

internal data class SampleRequestSource(
    val label: String,
    val source: AdSource,
)

internal object SampleTestAds {
    const val ADMOB_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TAPSELL_APP_KEY = "76798342-99a7-4a5f-bf5a-60a088d5dcfb"

    val defaults: List<SampleProviderDraft> = listOf(
        SampleProviderDraft(
            provider = SampleProvider.ADMOB,
            enabled = true,
            bannerId = "ca-app-pub-3940256099942544/9214589741",
            nativeId = "ca-app-pub-3940256099942544/1044960115",
            interstitialId = "ca-app-pub-3940256099942544/1033173712",
            rewardedId = "ca-app-pub-3940256099942544/5224354917",
        ),
        SampleProviderDraft(
            provider = SampleProvider.TAPSELL,
            enabled = true,
            bannerId = "e3d5999c-5990-4e31-8ce9-642ce040a7f4",
            nativeId = "f3fb937a-bb3d-4e54-8d4c-2f4aa963c74c",
            interstitialId = "b3972749-f62a-475a-9ff2-cfc9e2a40f87",
            rewardedId = "1d710cc7-5e96-46ac-a3e9-8463300333e6",
        ),
        SampleProviderDraft(
            provider = SampleProvider.YANDEX,
            enabled = true,
            bannerId = "demo-banner-yandex",
            nativeId = "demo-native-video-yandex",
            interstitialId = "demo-interstitial-yandex",
            rewardedId = "demo-rewarded-yandex",
        ),
    )
}

/** Holds the one configuration accepted by AdsFly for the current app process. */
internal object SampleAdsSession {
    var appliedConfiguration: AppliedSampleConfiguration? = null
        private set

    fun apply(
        context: Context,
        drafts: List<SampleProviderDraft>,
    ): AppliedSampleConfiguration {
        appliedConfiguration?.let { return it }

        val enabledDrafts = drafts.filter { it.enabled }
        require(enabledDrafts.isNotEmpty()) { "Enable at least one provider." }

        val providers = enabledDrafts.mapIndexed { priority, draft ->
            when (draft.provider) {
                SampleProvider.ADMOB -> AdMobConfig(
                    priority = priority,
                    bannerId = draft.bannerId.nullIfBlank(),
                    nativeId = draft.nativeId.nullIfBlank(),
                    interstitialId = draft.interstitialId.nullIfBlank(),
                    rewardedId = draft.rewardedId.nullIfBlank(),
                )

                SampleProvider.TAPSELL -> TapsellConfig(
                    priority = priority,
                    bannerId = draft.bannerId.nullIfBlank(),
                    nativeId = draft.nativeId.nullIfBlank(),
                    interstitialId = draft.interstitialId.nullIfBlank(),
                    rewardedId = draft.rewardedId.nullIfBlank(),
                )

                SampleProvider.YANDEX -> YandexConfig(
                    priority = priority,
                    bannerId = draft.bannerId.nullIfBlank(),
                    nativeId = draft.nativeId.nullIfBlank(),
                    interstitialId = draft.interstitialId.nullIfBlank(),
                    rewardedId = draft.rewardedId.nullIfBlank(),
                )
            }
        }

        AdsFly.initialize(
            context,
            AdsConfig(
                audience = AdsAudience.GENERAL,
                providers = providers,
                logger = AdsLogger { level, message, error ->
                    val details = error?.let { " [${it.code}]" }.orEmpty()
                    Log.d(SAMPLE_LOG_TAG, "[$level] $message$details", error?.cause)
                },
            ),
        )
        AdsFly.applyConsent(
            AdsConsent(
                canRequestAds = true,
                personalizedAds = false,
            ),
        )

        return AppliedSampleConfiguration(enabledDrafts.map { it.provider }).also {
            appliedConfiguration = it
        }
    }
}

private fun String.nullIfBlank(): String? = trim().ifBlank { null }
