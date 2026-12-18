package ir.nelinapp.myapplication

import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import com.farad.xadsfly.AdBannerSize
import com.farad.xadsfly.AdHandle
import com.farad.xadsfly.AdLoadListener
import com.farad.xadsfly.AdNetwork
import com.farad.xadsfly.AdSource
import com.farad.xadsfly.AdViewListener
import com.farad.xadsfly.AdsError
import com.farad.xadsfly.AdsFly
import com.farad.xadsfly.FullScreenAdListener
import com.farad.xadsfly.InterstitialAdHandle
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.RewardedAdHandle
import com.farad.xadsfly.RewardedAdListener

@Composable
internal fun AdsFlySampleScreen(
    activity: Activity,
    lifecycleOwner: LifecycleOwner,
    requestSources: List<SampleRequestSource>,
    providerOrder: List<String>,
    modifier: Modifier = Modifier,
) {
    var adsEnabled by rememberSaveable { mutableStateOf(true) }
    var selectedSourceIndex by remember { mutableIntStateOf(0) }
    val selectedSource = requestSources.getOrElse(selectedSourceIndex) { requestSources.first() }
    SideEffect {
        AdsFly.setAdsEnabled(adsEnabled)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.adsfly_sample_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.adsfly_sample_subtitle),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.adsfly_active_configuration),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(
                        R.string.adsfly_active_priority,
                        providerOrder.joinToString(" → "),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Text(
            text = stringResource(R.string.adsfly_request_source),
            style = MaterialTheme.typography.titleMedium,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            requestSources.forEachIndexed { index, item ->
                FilterChip(
                    selected = selectedSourceIndex == index,
                    onClick = { selectedSourceIndex = index },
                    label = { Text(item.label) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.adsfly_enabled),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.adsfly_enabled_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = adsEnabled,
                onCheckedChange = { adsEnabled = it },
            )
        }

        HorizontalDivider()

        ViewAdDemo(
            title = stringResource(R.string.adsfly_banner_title),
            description = stringResource(R.string.adsfly_banner_description),
            hostHeight = 90.dp,
            activity = activity,
            lifecycleOwner = lifecycleOwner,
            source = selectedSource.source,
            load = { host, owner, listener, source ->
                AdsFly.showBanner(
                    activity = activity,
                    host = host,
                    lifecycleOwner = owner,
                    size = AdBannerSize.Adaptive,
                    source = source,
                    listener = listener,
                )
            },
        )

        ViewAdDemo(
            title = stringResource(R.string.adsfly_native_title),
            description = stringResource(R.string.adsfly_native_description),
            hostHeight = 280.dp,
            activity = activity,
            lifecycleOwner = lifecycleOwner,
            source = selectedSource.source,
            load = { host, owner, listener, source ->
                AdsFly.showNative(
                    activity = activity,
                    host = host,
                    lifecycleOwner = owner,
                    layout = NativeAdLayout.Media,
                    source = source,
                    listener = listener,
                )
            },
        )

        FullScreenAdDemo(
            title = stringResource(R.string.adsfly_interstitial_title),
            description = stringResource(R.string.adsfly_interstitial_description),
            activity = activity,
            format = FullScreenFormat.INTERSTITIAL,
            source = selectedSource.source,
        )

        FullScreenAdDemo(
            title = stringResource(R.string.adsfly_rewarded_title),
            description = stringResource(R.string.adsfly_rewarded_description),
            activity = activity,
            format = FullScreenFormat.REWARDED,
            source = selectedSource.source,
        )
    }
}

@Composable
private fun ViewAdDemo(
    title: String,
    description: String,
    hostHeight: Dp,
    activity: Activity,
    lifecycleOwner: LifecycleOwner,
    source: AdSource,
    load: (ViewGroup, LifecycleOwner, AdViewListener, AdSource) -> AdHandle,
) {
    var host by remember { mutableStateOf<FrameLayout?>(null) }
    var requestId by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("Not requested") }
    val latestLoad by rememberUpdatedState(load)
    val latestStatusUpdate by rememberUpdatedState(
        newValue = { value: String -> status = value },
    )

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hostHeight),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
            ) {
                AndroidView(
                    factory = { context ->
                        FrameLayout(context).also { host = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    status = "Loading…"
                    requestId += 1
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.adsfly_request_ad))
            }
        }
    }

    DisposableEffect(activity, lifecycleOwner, host, requestId) {
        val currentHost = host
        if (currentHost == null || requestId == 0) {
            onDispose { }
        } else {
            val handle = latestLoad(
                currentHost,
                lifecycleOwner,
                object : AdViewListener {
                    override fun onLoaded(network: AdNetwork) {
                        latestStatusUpdate("Loaded from ${network.id}")
                    }

                    override fun onLoadFailed(error: AdsError) {
                        latestStatusUpdate(error.asStatus())
                    }

                    override fun onImpression(network: AdNetwork) {
                        latestStatusUpdate("Impression from ${network.id}")
                    }

                    override fun onClicked(network: AdNetwork) {
                        latestStatusUpdate("Clicked ${network.id}")
                    }
                },
                source,
            )
            onDispose {
                handle.destroy()
            }
        }
    }
}

private enum class FullScreenFormat {
    INTERSTITIAL,
    REWARDED,
}

@Composable
private fun FullScreenAdDemo(
    title: String,
    description: String,
    activity: Activity,
    format: FullScreenFormat,
    source: AdSource,
) {
    var activeHandle by remember { mutableStateOf<AdHandle?>(null) }
    var status by remember { mutableStateOf("Not requested") }
    val latestHandle by rememberUpdatedState(activeHandle)

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    activeHandle?.destroy()
                    status = "Loading…"
                    activeHandle = when (format) {
                        FullScreenFormat.INTERSTITIAL -> loadInterstitial(
                            activity = activity,
                            source = source,
                            onStatus = { status = it },
                            onReleased = { activeHandle = null },
                        )

                        FullScreenFormat.REWARDED -> loadRewarded(
                            activity = activity,
                            source = source,
                            onStatus = { status = it },
                            onReleased = { activeHandle = null },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.adsfly_load_and_show))
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            latestHandle?.destroy()
        }
    }
}

private fun loadInterstitial(
    activity: Activity,
    source: AdSource,
    onStatus: (String) -> Unit,
    onReleased: () -> Unit,
): AdHandle = AdsFly.loadInterstitial(
    source = source,
    listener = object : AdLoadListener<InterstitialAdHandle> {
        override fun onLoaded(ad: InterstitialAdHandle) {
            onStatus("Loaded. Opening interstitial…")
            ad.show(
                activity,
                object : FullScreenAdListener {
                    override fun onImpression(network: AdNetwork) {
                        onStatus("Impression from ${network.id}")
                    }

                    override fun onClicked(network: AdNetwork) {
                        onStatus("Clicked ${network.id}")
                    }

                    override fun onShowFailed(error: AdsError) {
                        onStatus(error.asStatus())
                        onReleased()
                    }

                    override fun onDismissed(network: AdNetwork) {
                        onStatus("Dismissed ${network.id}")
                        onReleased()
                    }
                },
            )
        }

        override fun onLoadFailed(error: AdsError) {
            onStatus(error.asStatus())
            onReleased()
        }
    },
)

private fun loadRewarded(
    activity: Activity,
    source: AdSource,
    onStatus: (String) -> Unit,
    onReleased: () -> Unit,
): AdHandle = AdsFly.loadRewarded(
    source = source,
    listener = object : AdLoadListener<RewardedAdHandle> {
        override fun onLoaded(ad: RewardedAdHandle) {
            onStatus("Loaded. Opening rewarded ad…")
            ad.show(
                activity,
                object : RewardedAdListener {
                    override fun onRewarded(network: AdNetwork) {
                        onStatus("Reward confirmed by ${network.id}")
                    }

                    override fun onImpression(network: AdNetwork) {
                        onStatus("Impression from ${network.id}")
                    }

                    override fun onClicked(network: AdNetwork) {
                        onStatus("Clicked ${network.id}")
                    }

                    override fun onShowFailed(error: AdsError) {
                        onStatus(error.asStatus())
                        onReleased()
                    }

                    override fun onDismissed(network: AdNetwork) {
                        onStatus("Dismissed ${network.id}")
                        onReleased()
                    }
                },
            )
        }

        override fun onLoadFailed(error: AdsError) {
            onStatus(error.asStatus())
            onReleased()
        }
    },
)

private fun AdsError.asStatus(): String = buildString {
    append(code.name)
    append(": ")
    append(message)
    network?.let {
        append(" (")
        append(it.id)
        append(')')
    }
}
