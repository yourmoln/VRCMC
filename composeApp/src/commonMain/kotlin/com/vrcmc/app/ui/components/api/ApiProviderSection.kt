package com.vrcmc.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
internal fun ApiProviderSection(
    provider: TranslationProvider,
    config: ProviderConfig,
    strings: LocaleStrings,
    onClick: () -> Unit,
) {
    SettingsCard(strings.translationService, Icons.Default.Hub) {
        ProviderRow(provider.pickerOption(strings, config), strings, selectorLabel = strings.provider, onClick = onClick)
        if (provider.keyRequired) {
            Text(
                strings.providerHint(provider),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
