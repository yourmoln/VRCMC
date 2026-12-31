package com.vrcmc.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

private val asrRegions = listOf(
    ProviderRegion("singapore", "新加坡（国际）", "https://dashscope-intl.aliyuncs.com/api/v1"),
    ProviderRegion("china_mainland", "中国大陆", "https://dashscope.aliyuncs.com/api/v1"),
    ProviderRegion("japan", "日本（工作空间端点）", ""),
    ProviderRegion("custom", "", ""),
)

private fun ProviderRegion.asrLabel(strings: LocaleStrings) = when (id) {
    "custom" -> strings.customEndpoint
    "china_mainland" -> strings.providerRegionLabel("qianwen", copy(id = "china"))
    else -> strings.providerRegionLabel("qianwen", this)
}

private val localSpeechLanguages = listOf("auto", "zh", "yue", "ja", "en", "ko")

@Composable
internal fun VoiceInputServiceSection(
    config: VoiceInputConfig,
    strings: LocaleStrings,
    onUpdate: ((VoiceInputConfig) -> VoiceInputConfig) -> Unit,
    onDownloadLocalModel: (LocalSpeechModel) -> Unit = {},
    onCancelLocalModel: (LocalSpeechModel) -> Unit = {},
    onDeleteLocalModel: (LocalSpeechModel) -> Unit = {},
    localRecognizer: LocalSpeechRecognizer = localSpeechRecognizer,
) {
    var providerMenu by remember { mutableStateOf(false) }
    val localModelStatusFlow = remember(localRecognizer, config.localSpeechModel) {
        localRecognizer.status(config.localSpeechModel)
    }
    val localModelStatus by localModelStatusFlow.collectAsState()
    val availableProviders = VoiceInputProvider.entries.filter { it != VoiceInputProvider.LOCAL_MODEL || localRecognizer.supported }
    val doubao = config.provider == VoiceInputProvider.DOUBAO
    val showLocalModel = localRecognizer.supported && (
        config.provider == VoiceInputProvider.LOCAL_MODEL ||
            localModelStatus is LocalSpeechModelStatus.Downloading ||
            localModelStatus is LocalSpeechModelStatus.Failed ||
            localModelStatus == LocalSpeechModelStatus.Deleting
        )
    var showKey by remember(config.provider) { mutableStateOf(false) }
    var regionMenu by remember { mutableStateOf(false) }
    var qwenModelMenu by remember { mutableStateOf(false) }
    var languageMenu by remember { mutableStateOf(false) }
    var microphoneMenu by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    val microphones = remember { availableAudioInputDevices() }
    val supportedLocalModels =
        remember(localRecognizer) {
            LocalSpeechModel.entries.filter { it in localRecognizer.supportedModels }
        }
    LaunchedEffect(config.provider, config.localSpeechModel, supportedLocalModels) {
        if (
            config.provider == VoiceInputProvider.LOCAL_MODEL &&
            supportedLocalModels.isNotEmpty() &&
            config.localSpeechModel !in supportedLocalModels
        ) {
            val fallback = supportedLocalModels.first()
            onUpdate { it.copy(localSpeechModel = fallback) }
        }
    }

    SettingsCard(strings.voiceInputService, Icons.Default.RecordVoiceOver) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(strings.enableVoiceInput, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (localRecognizer.supported) strings.voiceInputHint else strings.cloudVoiceInputHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = config.enabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(enabled = enabled) } },
            )
        }
        if (!config.enabled) {
            if (showLocalModel) {
                HorizontalDivider()
                LocalSpeechModelSettings(
                    model = config.localSpeechModel,
                    models = supportedLocalModels,
                    status = localModelStatus,
                    supported = localRecognizer.supported,
                    strings = strings,
                    onModelChange = { model -> onUpdate { it.copy(localSpeechModel = model) } },
                    onDownload = { onDownloadLocalModel(config.localSpeechModel) },
                    onCancel = { onCancelLocalModel(config.localSpeechModel) },
                    onDelete = { onDeleteLocalModel(config.localSpeechModel) },
                )
            }
            return@SettingsCard
        }

        HorizontalDivider()
        ProviderRow(config.provider.pickerOption(strings, config), strings, selectorLabel = strings.voiceInputProvider) {
            providerMenu = true
        }
        if (providerMenu) {
            ProviderPickerDialog(
                options = availableProviders.map { it.pickerOption(strings, config) },
                selectedId = config.provider,
                strings = strings,
                onDismiss = { providerMenu = false },
                onSelect = { provider ->
                    onUpdate { current ->
                        val local = provider == VoiceInputProvider.LOCAL_MODEL
                        current.copy(
                            provider = provider,
                            localSpeechModel = if (local && current.localSpeechModel !in supportedLocalModels) {
                                supportedLocalModels.firstOrNull() ?: current.localSpeechModel
                            } else current.localSpeechModel,
                            language = if (local && current.language !in localSpeechLanguages) "auto" else current.language,
                        )
                    }
                    providerMenu = false
                },
            )
        }
        if (showLocalModel) {
            LocalSpeechModelSettings(
                model = config.localSpeechModel,
                models = supportedLocalModels,
                status = localModelStatus,
                supported = localRecognizer.supported,
                strings = strings,
                onModelChange = { model -> onUpdate { it.copy(localSpeechModel = model) } },
                onDownload = { onDownloadLocalModel(config.localSpeechModel) },
                onCancel = { onCancelLocalModel(config.localSpeechModel) },
                onDelete = { onDeleteLocalModel(config.localSpeechModel) },
            )
        }
        if (config.provider != VoiceInputProvider.LOCAL_MODEL) {
            val key = if (doubao) config.doubaoApiKey else config.apiKey
            OutlinedTextField(
                value = key,
                onValueChange = { value -> onUpdate {
                    if (doubao) it.copy(doubaoApiKey = value) else it.copy(apiKey = value)
                } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(if (doubao) strings.doubaoKey else strings.qwenApiKey) },
                placeholder = { Text(if (doubao) "X-Api-Key" else "sk-...") },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton({ showKey = !showKey }) {
                        Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, strings.showApiKey)
                    }
                },
                isError = key.isBlank(),
                shape = MaterialTheme.shapes.large,
            )
        }
        if (doubao) {
            DoubaoVoiceSettings(config.doubao, strings) { transform ->
                onUpdate { it.copy(doubao = transform(it.doubao)) }
            }
        }
        if (config.provider == VoiceInputProvider.QWEN) {
            Box {
                OutlinedButton(
                    onClick = { regionMenu = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Default.Public, null)
                    Spacer(Modifier.width(8.dp))
                    Text(asrRegions.firstOrNull { it.id == config.region }?.asrLabel(strings) ?: config.region, Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(regionMenu, { regionMenu = false }) {
                    asrRegions.forEach { region ->
                        DropdownMenuItem(
                            text = { Text(region.asrLabel(strings)) },
                            leadingIcon = { if (region.id == config.region) Icon(Icons.Default.Check, null) },
                            onClick = {
                                onUpdate { old ->
                                    old.copy(
                                        region = region.id,
                                        baseUrl =
                                            if (region.baseUrl.isNotBlank()) region.baseUrl
                                            else if (old.region in setOf("japan", "custom")) old.baseUrl
                                            else "",
                                    )
                                }
                                regionMenu = false
                            },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = config.baseUrl,
                onValueChange = { value -> onUpdate { it.copy(baseUrl = value) } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Base URL") },
                leadingIcon = {
                    Icon(
                        if (config.baseUrl.startsWith("https://")) Icons.Default.Lock
                        else Icons.Default.Language,
                        null,
                    )
                },
                isError =
                    config.baseUrl.isBlank() ||
                        (!config.baseUrl.startsWith("https://") &&
                            !config.baseUrl.startsWith("http://")),
                shape = MaterialTheme.shapes.large,
            )
            Box {
                OutlinedTextField(
                    value = config.model,
                    onValueChange = { value -> onUpdate { it.copy(model = value) } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.qwenModel) },
                    trailingIcon = { IconButton({ qwenModelMenu = true }) { Icon(Icons.Default.ArrowDropDown, null) } },
                    isError = config.model.isBlank(),
                    shape = MaterialTheme.shapes.large,
                )
                DropdownMenu(qwenModelMenu, { qwenModelMenu = false }) {
                    listOf("fun-asr").forEach { model ->
                        DropdownMenuItem(
                            text = { Text(model) },
                            leadingIcon = { if (model == config.model) Icon(Icons.Default.Check, null) },
                            onClick = { onUpdate { it.copy(model = model) }; qwenModelMenu = false },
                        )
                    }
                }
            }
        }
        if (!doubao) Box {
            OutlinedButton(
                onClick = { languageMenu = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Icon(Icons.Default.Language, null)
                Spacer(Modifier.width(8.dp))
                Text(strings.qwenLanguage, Modifier.weight(1f))
                Text(config.language.ifBlank { "auto" })
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(languageMenu, { languageMenu = false }) {
                val languages =
                    if (config.provider == VoiceInputProvider.LOCAL_MODEL) localSpeechLanguages
                    else listOf("auto", "zh", "ja", "en", "ko", "de", "fr", "ru")
                languages.forEach { language ->
                    DropdownMenuItem(
                        text = { Text(language) },
                        leadingIcon = { if (language == config.language) Icon(Icons.Default.Check, null) },
                        onClick = { onUpdate { it.copy(language = language) }; languageMenu = false },
                    )
                }
            }
        }
        if (isDesktopAudioPlatform()) {
            Box {
                OutlinedButton(
                    onClick = { microphoneMenu = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Default.Mic, null)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(strings.microphone, style = MaterialTheme.typography.labelSmall)
                        Text(microphones.firstOrNull { it.id == config.microphoneId }?.name ?: strings.systemDefaultMicrophone)
                    }
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(microphoneMenu, { microphoneMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(strings.systemDefaultMicrophone) },
                        leadingIcon = { if (config.microphoneId.isBlank()) Icon(Icons.Default.Check, null) },
                        onClick = { onUpdate { it.copy(microphoneId = "") }; microphoneMenu = false },
                    )
                    microphones.forEach { microphone ->
                        DropdownMenuItem(
                            text = { Text(microphone.name) },
                            leadingIcon = { if (microphone.id == config.microphoneId) Icon(Icons.Default.Check, null) },
                            onClick = { onUpdate { it.copy(microphoneId = microphone.id) }; microphoneMenu = false },
                        )
                    }
                }
            }
        }
        TextButton(onClick = { advanced = !advanced }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Settings, null)
            Spacer(Modifier.width(8.dp))
            Text(strings.advancedSettings, Modifier.weight(1f))
            Icon(if (advanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        if (advanced) {
            if (!doubao) OutlinedTextField(
                value = config.sampleRate.toString(),
                onValueChange = { value -> value.filter(Char::isDigit).toIntOrNull()?.let { rate -> onUpdate { it.copy(sampleRate = rate.coerceIn(8_000, 48_000)) } } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(strings.qwenSampleRate) },
                suffix = { Text("Hz") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = MaterialTheme.shapes.large,
            )
            if (!doubao) OutlinedTextField(
                value = config.maxSegmentSeconds.toString(),
                onValueChange = { value -> value.filter(Char::isDigit).toIntOrNull()?.let { duration -> onUpdate { it.copy(maxSegmentSeconds = duration.coerceIn(1, 60)) } } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(strings.qwenMaxSegment) },
                suffix = { Text("s") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = MaterialTheme.shapes.large,
            )
            if (!doubao) OutlinedTextField(
                value = config.tailSilenceMillis.toString(),
                onValueChange = { value -> value.filter(Char::isDigit).toIntOrNull()?.let { duration -> onUpdate { it.copy(tailSilenceMillis = duration.coerceIn(200, 3_000)) } } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(strings.qwenTailSilence) },
                supportingText = { Text(strings.alwaysVoicePauseHint) },
                suffix = { Text("ms") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = MaterialTheme.shapes.large,
            )
            MicrophoneSensitivitySettings(config, strings, onUpdate)
            OutlinedTextField(
                value = config.vadSpeechRatio.toString(),
                onValueChange = { value -> value.toDoubleOrNull()?.let { ratio -> onUpdate { it.copy(vadSpeechRatio = ratio.coerceIn(0.1, 1.0)) } } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(strings.qwenVadSpeechRatio) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = MaterialTheme.shapes.large,
            )
            if (config.provider != VoiceInputProvider.LOCAL_MODEL) {
                OutlinedTextField(
                    value = config.timeoutSeconds.toString(),
                    onValueChange = { value -> value.filter(Char::isDigit).toIntOrNull()?.let { timeout -> onUpdate { it.copy(timeoutSeconds = timeout.coerceIn(3, 120)) } } },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(strings.qwenTimeout) },
                    suffix = { Text("s") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.large,
                )
            }
        }
    }
}


@Composable
private fun MicrophoneSensitivitySettings(
    config: VoiceInputConfig,
    strings: LocaleStrings,
    onUpdate: ((VoiceInputConfig) -> VoiceInputConfig) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var text by remember(config.vadMinRms) { mutableStateOf(config.vadMinRms.toString()) }
    Box {
        OutlinedTextField(
            value = text,
            onValueChange = { input ->
                // Allow intermediate input such as "0.00" without snapping it to 0.001.
                text = input.replace(',', '.')
                text.toDoubleOrNull()?.takeIf { it in 0.001..0.5 }?.let { rms ->
                    onUpdate { it.copy(vadMinRms = rms) }
                }
            },
            modifier = Modifier.fillMaxWidth().onFocusChanged {
                if (!it.isFocused) text = config.vadMinRms.toString()
            },
            singleLine = true,
            label = { Text(strings.qwenVadMinRms) },
            supportingText = { Text(strings.voiceThresholdHint) },
            trailingIcon = {
                IconButton({ menu = true }) {
                    Icon(Icons.Default.ArrowDropDown, strings.voiceSensitivity)
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = MaterialTheme.shapes.large,
        )
        DropdownMenu(menu, { menu = false }) {
            listOf(0.003 to strings.voiceSoft, 0.008 to strings.voiceNormal, 0.015 to strings.voiceNoisy)
                .forEach { (rms, title) ->
                    DropdownMenuItem(
                        text = { Text("$title · $rms") },
                        leadingIcon = { if (config.vadMinRms == rms) Icon(Icons.Default.Check, null) },
                        onClick = {
                            onUpdate { it.copy(vadMinRms = rms) }
                            menu = false
                        },
                    )
                }
        }
    }
}

@Composable
internal fun LocalSpeechModelSettings(
    model: LocalSpeechModel,
    models: List<LocalSpeechModel> = LocalSpeechModel.entries,
    status: LocalSpeechModelStatus,
    supported: Boolean,
    strings: LocaleStrings,
    onModelChange: (LocalSpeechModel) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    var modelMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember(model) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            OutlinedButton(
                onClick = { modelMenu = true },
                enabled =
                    supported &&
                        status !is LocalSpeechModelStatus.Downloading &&
                        status != LocalSpeechModelStatus.Deleting,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(model.displayLabel, Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(modelMenu, { modelMenu = false }) {
                models.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.displayLabel) },
                        leadingIcon = { if (option == model) Icon(Icons.Default.Check, null) },
                        onClick = {
                            onModelChange(option)
                            modelMenu = false
                        },
                    )
                }
            }
        }
        Text(strings.localModelHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (model == LocalSpeechModel.FUN_ASR_NANO_2512_INT8) {
            Text(
                strings.funAsrNanoHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        } else if (model == LocalSpeechModel.QWEN3_ASR_0_6B_INT8) {
            Text(
                strings.qwen3AsrHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (!supported) {
            Text(strings.localModelUnsupported, color = MaterialTheme.colorScheme.error)
            return@Column
        }
        when (status) {
            LocalSpeechModelStatus.Missing -> {
                OutlinedButton(onClick = onDownload) {
                    Icon(Icons.Default.Download, null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.localModelDownload)
                }
            }
            LocalSpeechModelStatus.Preparing -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(strings.localModelPreparing, style = MaterialTheme.typography.bodySmall)
            }
            LocalSpeechModelStatus.Deleting -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(strings.localModelDeleting, style = MaterialTheme.typography.bodySmall)
            }
            is LocalSpeechModelStatus.Downloading -> {
                val progress = (status.received.toFloat() / status.total.coerceAtLeast(1)).coerceIn(0f, 1f)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("${strings.localModelDownloading} ${(progress * 100).toInt()}% · ${status.received / 1_000_000} / ${status.total / 1_000_000} MB", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onCancel) { Text(strings.localModelCancelDownload) }
            }
            LocalSpeechModelStatus.Downloaded -> Text(strings.localModelDownloaded, color = MaterialTheme.colorScheme.primary)
            LocalSpeechModelStatus.Ready -> Text(strings.localModelReady, color = MaterialTheme.colorScheme.primary)
            is LocalSpeechModelStatus.Failed -> {
                Text(strings.localModelFailed, color = MaterialTheme.colorScheme.error)
                if (status.detail.isNotBlank()) Text(status.detail, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onDownload) {
                    Icon(Icons.Default.Refresh, null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.localModelRetry)
                }
            }
        }
        if (
            status == LocalSpeechModelStatus.Downloaded ||
            status == LocalSpeechModelStatus.Ready ||
            status is LocalSpeechModelStatus.Failed
        ) {
            OutlinedButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Default.DeleteForever, null)
                Spacer(Modifier.width(8.dp))
                Text(strings.localModelDelete)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Default.DeleteForever, null) },
            title = { Text(strings.localModelDeleteConfirmTitle) },
            text = { Text(strings.localModelDeleteConfirmMessage) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(strings.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}
