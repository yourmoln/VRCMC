package com.vrcmc.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun <T : Any> ProviderPickerDialog(
    options: List<ProviderOption<T>>,
    selectedId: T,
    strings: LocaleStrings,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val search = query.trim()
    val filtered = if (search.isEmpty()) options else options.filter { it.matches(search) }
    // Desktop dialogs install their own URI handler. Use the same one as the settings page.
    val uriHandler = LocalUriHandler.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.widthIn(max = 540.dp).fillMaxWidth(.94f).heightIn(max = 600.dp).testTag("providerPicker"),
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        strings.chooseProvider,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onDismiss) { Icon(Icons.Default.Close, strings.done) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    query,
                    { query = it },
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    placeholder = { Text(strings.searchProvider) },
                    shape = CircleShape,
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (filtered.isEmpty()) item {
                        Text(strings.noProvidersFound, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(filtered, key = { it.id }) { option ->
                        CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                            ProviderRow(option, strings, selected = option.id == selectedId) { onSelect(option.id) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProviderRow(
    option: ProviderOption<*>,
    strings: LocaleStrings,
    selectorLabel: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val selector = selectorLabel != null
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .semantics { if (!selector) this.selected = selected },
        color = when {
            selector -> colors.secondaryContainer.copy(alpha = .55f)
            selected -> colors.primaryContainer
            else -> colors.surface
        },
        shape = MaterialTheme.shapes.large,
        border = if (selector) BorderStroke(1.dp, colors.outlineVariant) else null,
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clearAndSetSemantics {}) {
                ProviderAvatar(option.name)
                if (selected) {
                    Surface(Modifier.align(Alignment.BottomEnd), shape = CircleShape, color = colors.surface) {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp), tint = colors.primary)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        option.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (option.badge != null) {
                        Surface(
                            modifier = Modifier.align(Alignment.CenterVertically),
                            color = colors.primary,
                            contentColor = colors.onPrimary,
                            shape = CircleShape,
                        ) {
                            Text(
                                option.badge,
                                Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                Text(option.detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (option.keyUrl != null) ProviderKeyLink(option.name, option.keyUrl, strings)
            if (selector) Icon(Icons.Default.UnfoldMore, selectorLabel)
        }
    }
}

@Composable
private fun ProviderKeyLink(provider: String, url: String, strings: LocaleStrings) {
    val handler = LocalUriHandler.current
    var showUrl by remember(url) { mutableStateOf(false) }
    val label = "$provider · ${strings.getApiKey}"
    TextButton(
        onClick = {
            try {
                handler.openUri(url)
            } catch (_: IllegalArgumentException) {
                showUrl = true
            }
        },
        modifier = Modifier.semantics { contentDescription = label },
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(strings.getApiKey, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
    }
    if (showUrl) {
        AlertDialog(
            onDismissRequest = { showUrl = false },
            title = { Text(label) },
            text = { SelectionContainer { Text(url) } },
            confirmButton = { TextButton({ showUrl = false }) { Text(strings.done) } },
        )
    }
}

@Composable
internal fun ProviderAvatar(label: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Text(
                label.take(1).uppercase(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@Composable
internal fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(9.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            content()
        }
    }
}

internal fun ProviderProtocol.displayName() =
    when (this) {
        ProviderProtocol.OPENAI -> "OpenAI-compatible"
        ProviderProtocol.ANTHROPIC -> "Anthropic Messages"
        ProviderProtocol.GOOGLE_WEB -> "Public Web API"
        ProviderProtocol.MICROSOFT_EDGE_WEB -> "Microsoft Edge Web API"
        ProviderProtocol.MYMEMORY -> "Translation Memory API"
        ProviderProtocol.DEEPL -> "DeepL REST API"
        ProviderProtocol.DOUBAO_MT -> "volc.speech.mt"
        ProviderProtocol.LIBRE -> "LibreTranslate REST API"
    }
