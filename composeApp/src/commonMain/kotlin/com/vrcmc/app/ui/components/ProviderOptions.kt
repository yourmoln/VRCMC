package com.vrcmc.app

private const val doubaoKeyUrl = "https://console.volcengine.com/speech/new/setting/apikeys?projectName=default"

internal fun dashScopeKeyUrl(region: String): String {
    val consoleRegion = when (region) {
        "china", "china_mainland" -> "cn-beijing"
        "singapore" -> "ap-southeast-1"
        "japan" -> "ap-northeast-1"
        else -> return "https://help.aliyun.com/zh/model-studio/get-api-key"
    }
    return "https://bailian.console.aliyun.com/$consoleRegion/model/settings/api-key"
}

internal data class ProviderOption<T : Any>(
    val id: T,
    val name: String,
    val detail: String,
    val keyUrl: String? = null,
    val badge: String? = null,
    val keywords: List<String> = emptyList(),
) {
    fun matches(query: String): Boolean =
        name.contains(query, ignoreCase = true) || detail.contains(query, ignoreCase = true) ||
            keywords.any { it.contains(query, ignoreCase = true) }
}

private val alibabaNames = listOf("Alibaba Cloud", "DashScope", "Qwen", "通义千问", "通義千問", "阿里云百炼", "阿里雲百鍊")
private val volcengineNames = listOf("Volcengine", "Doubao", "火山引擎", "豆包")

internal fun TranslationProvider.pickerOption(strings: LocaleStrings, config: ProviderConfig): ProviderOption<String> {
    val aliases = listOf(id, label, protocol.displayName(), config.model) + models
    val model = config.model.ifBlank { defaultModel }
    return when (id) {
        "qianwen" -> ProviderOption(
            id, strings.alibabaCloud, model, dashScopeKeyUrl(config.region), keywords = aliases + alibabaNames,
        )
        "doubao_mt" -> ProviderOption(
            id, strings.volcengine, strings.doubaoTranslation, doubaoKeyUrl, keywords = aliases + volcengineNames,
        )
        "microsoft_edge_web" -> ProviderOption(
            id, strings.microsoft, "Edge Web (Bing)", badge = strings.free, keywords = aliases + listOf("微软", "微軟"),
        )
        "deepseek" -> ProviderOption(id, "DeepSeek", model, "https://platform.deepseek.com/api_keys", keywords = aliases)
        "openai" -> ProviderOption(id, "OpenAI", model, "https://platform.openai.com/api-keys", keywords = aliases)
        customCompatibleProviderId -> ProviderOption(
            id, strings.customCompatible, effectiveProtocol(config).displayName(),
            keywords = aliases + listOf(strings.compatibleProtocol, strings.openAiCompatible, strings.anthropicCompatible),
        )
        else -> ProviderOption(id, label, effectiveProtocol(config).displayName(), keywords = aliases)
    }
}

internal fun VoiceInputProvider.pickerOption(strings: LocaleStrings, config: VoiceInputConfig) = when (this) {
    VoiceInputProvider.QWEN -> ProviderOption(
        this, strings.alibabaCloud, config.model.takeUnless { it.isBlank() || it == "fun-asr" } ?: "Fun-ASR",
        dashScopeKeyUrl(config.region), keywords = alibabaNames + "Fun-ASR",
    )
    VoiceInputProvider.DOUBAO -> ProviderOption(
        this, strings.volcengine, strings.doubaoVoice, doubaoKeyUrl,
        keywords = volcengineNames + DoubaoAsrModel.entries.flatMap { listOf(it.label, it.id) },
    )
    VoiceInputProvider.LOCAL_MODEL -> ProviderOption(
        this, strings.localModel, config.localSpeechModel.displayName,
    )
}
