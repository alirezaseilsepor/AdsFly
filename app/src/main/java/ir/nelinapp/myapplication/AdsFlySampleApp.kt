package ir.nelinapp.myapplication

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.LifecycleOwner

@Composable
internal fun AdsFlySampleApp(
    activity: Activity,
    lifecycleOwner: LifecycleOwner,
    modifier: Modifier = Modifier,
) {
    var appliedConfiguration by remember {
        mutableStateOf(SampleAdsSession.appliedConfiguration)
    }

    val configuration = appliedConfiguration
    if (configuration == null) {
        AdsFlyConfigurationScreen(
            modifier = modifier,
            onApply = { drafts ->
                runCatching {
                    SampleAdsSession.apply(activity.applicationContext, drafts)
                }.fold(
                    onSuccess = {
                        appliedConfiguration = it
                        null
                    },
                    onFailure = { it.message ?: "Could not apply the configuration." },
                )
            },
        )
    } else {
        AdsFlySampleScreen(
            activity = activity,
            lifecycleOwner = lifecycleOwner,
            requestSources = configuration.requestSources,
            providerOrder = configuration.providerOrder.map { it.title },
            modifier = modifier,
        )
    }
}
