package ir.nelinapp.myapplication

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun AdsFlyConfigurationScreen(
    onApply: (List<SampleProviderDraft>) -> String?,
    modifier: Modifier = Modifier,
) {
    val drafts = remember {
        mutableStateListOf<SampleProviderDraft>().apply {
            addAll(SampleTestAds.defaults)
        }
    }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.adsfly_configuration_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.adsfly_configuration_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.adsfly_manifest_credentials),
                    style = MaterialTheme.typography.titleMedium,
                )
                CredentialLine("AdMob App ID", SampleTestAds.ADMOB_APP_ID)
                CredentialLine("Tapsell App Key", SampleTestAds.TAPSELL_APP_KEY)
                Text(
                    text = stringResource(R.string.adsfly_manifest_credentials_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        drafts.forEachIndexed { index, draft ->
            ProviderEditor(
                priority = index + 1,
                draft = draft,
                canMoveUp = index > 0,
                canMoveDown = index < drafts.lastIndex,
                onDraftChange = { drafts[index] = it },
                onMoveUp = {
                    val item = drafts.removeAt(index)
                    drafts.add(index - 1, item)
                },
                onMoveDown = {
                    val item = drafts.removeAt(index)
                    drafts.add(index + 1, item)
                },
            )
        }

        error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Button(
            onClick = { error = onApply(drafts.toList()) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.adsfly_apply_configuration))
        }

        Text(
            text = stringResource(R.string.adsfly_configuration_locked_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CredentialLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProviderEditor(
    priority: Int,
    draft: SampleProviderDraft,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDraftChange: (SampleProviderDraft) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = draft.provider.title,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(R.string.adsfly_priority, priority),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = draft.enabled,
                    onCheckedChange = { onDraftChange(draft.copy(enabled = it)) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.adsfly_move_up))
                }
                OutlinedButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.adsfly_move_down))
                }
            }

            AdIdField(
                label = stringResource(R.string.adsfly_banner_id),
                value = draft.bannerId,
                enabled = draft.enabled,
                onValueChange = { onDraftChange(draft.copy(bannerId = it)) },
            )
            AdIdField(
                label = stringResource(R.string.adsfly_native_id),
                value = draft.nativeId,
                enabled = draft.enabled,
                onValueChange = { onDraftChange(draft.copy(nativeId = it)) },
            )
            AdIdField(
                label = stringResource(R.string.adsfly_interstitial_id),
                value = draft.interstitialId,
                enabled = draft.enabled,
                onValueChange = { onDraftChange(draft.copy(interstitialId = it)) },
            )
            AdIdField(
                label = stringResource(R.string.adsfly_rewarded_id),
                value = draft.rewardedId,
                enabled = draft.enabled,
                onValueChange = { onDraftChange(draft.copy(rewardedId = it)) },
            )
        }
    }
}

@Composable
private fun AdIdField(
    label: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        singleLine = true,
    )
}
