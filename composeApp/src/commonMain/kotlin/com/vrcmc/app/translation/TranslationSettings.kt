package com.vrcmc.app

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.serialization.json.*

data class StoredTranslationSettings(
    val providerId: String = defaultTranslationProviderId,
    val translate: Boolean = false,
    val sendOriginalBeforeTranslation: Boolean = true,
    val targetLanguages: List<String> = listOf("English"),
    val outputOrder: List<String> = targetLanguages + originalOutputKey,
    val lineBreakOutput: Boolean = true,
    val showOriginalText: Boolean = true,
    val showJapaneseRomaji: Boolean = false,
    val configs: Map<String, ProviderConfig> = emptyMap(),
    val voiceInput: VoiceInputConfig = VoiceInputConfig(),
    val readAloud: ReadAloudConfig = ReadAloudConfig(),
    val systemAudioLanguages: SystemAudioLanguageConfig = SystemAudioLanguageConfig(),
    val interpretationVoiceInputEnabled: Boolean = false,
    val disableDynamicInputLimit: Boolean = false,
    val disableAutomaticUpdateCheck: Boolean = false,
    val showTypingStatus: Boolean = true,
    val liveInputPreview: Boolean = false,
    val liveInputPreviewDelaySeconds: Int = 8,
    val alwaysInterpretationMergeMessages: Boolean = true,
)

data class VoiceInputConfig(
    val enabled: Boolean = false,
    val provider: VoiceInputProvider = VoiceInputProvider.QWEN,
    val localSpeechModel: LocalSpeechModel = LocalSpeechModel.SENSE_VOICE_SMALL_INT8,
    val apiKey: String = "",
    val region: String = "singapore",
    val baseUrl: String = "https://dashscope-intl.aliyuncs.com/api/v1",
    val model: String = "fun-asr",
    val language: String = "ja",
    val microphoneId: String = "",
    val sampleRate: Int = 16_000,
    val maxSegmentSeconds: Int = 6,
    val tailSilenceMillis: Int = 700,
    val vadActivationMillis: Int = 200,
    val vadMinRms: Double = 0.008,
    val vadSpeechRatio: Double = 0.6,
    val partialIntervalMillis: Int = 500,
    val partialMinSpeechMillis: Int = 450,
    val timeoutSeconds: Int = 25,
    val doubaoApiKey: String = "",
    val doubao: DoubaoAsrConfig = DoubaoAsrConfig(),
)

enum class DoubaoAsrModel(val id: String, val label: String) {
    SEED_2_0("seed-asr-realtime-2.0", "Seed-ASR 2.0"),
    SEED_2_5("seed-asr-realtime-2.5-261225", "Seed-ASR 2.5"),
}

enum class DoubaoAsrDelay { LOW, MEDIUM, HIGH }

data class DoubaoAsrConfig(
    val model: DoubaoAsrModel = DoubaoAsrModel.SEED_2_5,
    val delay: DoubaoAsrDelay = DoubaoAsrDelay.LOW,
    val silenceMillis: Int = 360,
    val punctuation: Boolean = true,
)

data class ProviderSecrets(val apiKey: String = "", val customHeaders: String = "")

fun StoredTranslationSettings.toJson(): String =
    buildJsonObject {
            put("provider", providerId)
            put("translate", translate)
            put("sendOriginalBeforeTranslation", sendOriginalBeforeTranslation)
            putJsonArray("targetLanguages") { targetLanguages.take(2).forEach(::add) }
            putJsonArray("outputOrder") {
                normalizeOutputOrder(targetLanguages, outputOrder).forEach(::add)
            }
            put("lineBreakOutput", lineBreakOutput)
            put("showOriginalText", showOriginalText)
            put("showJapaneseRomaji", showJapaneseRomaji)
            putJsonObject("configs") {
                configs.forEach { (id, value) ->
                    putJsonObject(id) {
                        put("baseUrl", value.baseUrl)
                        put("model", value.model)
                        put("region", value.region)
                        put("timeout", value.timeoutSeconds)
                        put("streaming", value.streaming)
                        put("retries", value.retryCount)
                        put("fallbackModel", value.fallbackModel)
                        put("fallbackRetries", value.fallbackRetryCount)
                        put("fallbackEnabled", value.fallbackEnabled)
                        put("bingFallbackEnabled", value.bingFallbackEnabled)
                        put("protocol", value.protocol.name)
                    }
                }
            }
            putJsonObject("voiceInput") {
                put("enabled", voiceInput.enabled)
                put("provider", voiceInput.provider.name)
                put("localSpeechModel", voiceInput.localSpeechModel.serializedName)
                put("region", voiceInput.region)
                put("baseUrl", voiceInput.baseUrl)
                put("model", voiceInput.model)
                put("language", voiceInput.language)
                put("microphoneId", voiceInput.microphoneId)
                put("sampleRate", voiceInput.sampleRate)
                put("maxSegmentSeconds", voiceInput.maxSegmentSeconds)
                put("tailSilenceMillis", voiceInput.tailSilenceMillis)
                put("vadActivationMillis", voiceInput.vadActivationMillis)
                put("vadMinRms", voiceInput.vadMinRms)
                put("vadSpeechRatio", voiceInput.vadSpeechRatio)
                put("partialIntervalMillis", voiceInput.partialIntervalMillis)
                put("partialMinSpeechMillis", voiceInput.partialMinSpeechMillis)
                put("timeout", voiceInput.timeoutSeconds)
                putJsonObject("doubao") {
                    val options = voiceInput.doubao
                    put("model", options.model.id)
                    put("delay", options.delay.name)
                    put("silenceMillis", options.silenceMillis)
                    put("punctuation", options.punctuation)
                }
            }
            put("interpretationVoiceInputEnabled", interpretationVoiceInputEnabled)
            putJsonObject("systemAudioLanguages") {
                put("sourceLanguage", systemAudioLanguages.sourceLanguage)
                put("targetLanguage", systemAudioLanguages.targetLanguage)
                put("opacityPercent", systemAudioLanguages.normalized().opacityPercent)
                put("steamVrOverlayEnabled", systemAudioLanguages.steamVrOverlayEnabled)
                put("steamVrOverlayPosition", systemAudioLanguages.steamVrOverlayPosition.name)
                put("steamVrOverlayScalePercent", systemAudioLanguages.normalized().steamVrOverlayScalePercent)
                put("steamVrOverlayFontSizePercent", systemAudioLanguages.normalized().steamVrOverlayFontSizePercent)
            }
            putJsonObject("readAloud") {
                put("enabled", readAloud.enabled)
                put("source", readAloud.source.name)
                put("voice", readAloud.voice)
                put("outputDeviceId", readAloud.outputDeviceId)
            }
            put("disableDynamicInputLimit", disableDynamicInputLimit)
            put("disableAutomaticUpdateCheck", disableAutomaticUpdateCheck)
            put("showTypingStatus", showTypingStatus)
            put("liveInputPreview", liveInputPreview)
            put("liveInputPreviewDelaySeconds", liveInputPreviewDelaySeconds)
            put("alwaysInterpretationMergeMessages", alwaysInterpretationMergeMessages)
        }
        .toString()

fun Map<String, ProviderSecrets>.toSecretsJson(): String =
    buildJsonObject {
            forEach { (id, value) ->
                if (value.apiKey.isNotBlank() || value.customHeaders.isNotBlank()) {
                    putJsonObject(id) {
                        put("apiKey", value.apiKey)
                        put("headers", value.customHeaders)
                    }
                }
            }
        }
        .toString()

fun storedProviderSecretsFromJson(value: String): Map<String, ProviderSecrets> =
    runCatching {
            if (value.isBlank()) return emptyMap()
            Json.parseToJsonElement(value).jsonObject.mapValues { (_, element) ->
                element.jsonObject.let { obj ->
                    ProviderSecrets(
                        apiKey = obj["apiKey"]?.jsonPrimitive?.content.orEmpty(),
                        customHeaders = obj["headers"]?.jsonPrimitive?.content.orEmpty(),
                    )
                }
            }
        }
        .getOrDefault(emptyMap())

fun storedTranslationSettingsFromJson(value: String): StoredTranslationSettings =
    runCatching {
            val root = Json.parseToJsonElement(value).jsonObject
            val configs =
                root["configs"]
                    ?.jsonObject
                    ?.mapValues { (_, element) ->
                        element.jsonObject.let { obj ->
                            ProviderConfig(
                                apiKey = obj["apiKey"]?.jsonPrimitive?.content.orEmpty(),
                                baseUrl = obj["baseUrl"]?.jsonPrimitive?.content.orEmpty(),
                                model = obj["model"]?.jsonPrimitive?.content.orEmpty(),
                                region = obj["region"]?.jsonPrimitive?.content.orEmpty(),
                                timeoutSeconds = obj["timeout"]?.jsonPrimitive?.intOrNull ?: 20,
                                customHeaders = obj["headers"]?.jsonPrimitive?.content.orEmpty(),
                                streaming = obj["streaming"]?.jsonPrimitive?.booleanOrNull ?: false,
                                retryCount =
                                    (obj["retries"]?.jsonPrimitive?.intOrNull ?: 5).coerceIn(0, 10),
                                fallbackModel =
                                    obj["fallbackModel"]?.jsonPrimitive?.content.orEmpty(),
                                fallbackRetryCount =
                                    (obj["fallbackRetries"]?.jsonPrimitive?.intOrNull ?: 3)
                                        .coerceIn(0, 10),
                                fallbackEnabled =
                                    obj["fallbackEnabled"]?.jsonPrimitive?.booleanOrNull ?: false,
                                bingFallbackEnabled =
                                    obj["bingFallbackEnabled"]?.jsonPrimitive?.booleanOrNull ?: false,
                                protocol =
                                    ProviderProtocol.entries.firstOrNull {
                                        it.name == obj["protocol"]?.jsonPrimitive?.contentOrNull
                                    } ?: ProviderProtocol.OPENAI,
                            )
                        }
                    }
                    .orEmpty()
            val languages =
                root["targetLanguages"]
                    ?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    ?.take(2)
                    ?: listOf(root["targetLanguage"]?.jsonPrimitive?.contentOrNull ?: "English")
            val selectedLanguages = languages.ifEmpty { listOf("English") }
            val storedOrder =
                root["outputOrder"]
                    ?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
            StoredTranslationSettings(
                providerId = root["provider"]?.jsonPrimitive?.content ?: defaultTranslationProviderId,
                translate = root["translate"]?.jsonPrimitive?.booleanOrNull ?: false,
                sendOriginalBeforeTranslation =
                    root["sendOriginalBeforeTranslation"]?.jsonPrimitive?.booleanOrNull ?: true,
                targetLanguages = selectedLanguages,
                outputOrder = normalizeOutputOrder(selectedLanguages, storedOrder),
                lineBreakOutput =
                    root["lineBreakOutput"]?.jsonPrimitive?.booleanOrNull ?: true,
                showOriginalText =
                    root["showOriginalText"]?.jsonPrimitive?.booleanOrNull ?: true,
                showJapaneseRomaji =
                    (root["showJapaneseRomaji"] as? JsonPrimitive)?.booleanOrNull ?: false,
                configs = configs,
                systemAudioLanguages = (root["systemAudioLanguages"] as? JsonObject)?.let { obj ->
                    SystemAudioLanguageConfig(
                        sourceLanguage = (obj["sourceLanguage"] as? JsonPrimitive)?.contentOrNull ?: "auto",
                        targetLanguage = (obj["targetLanguage"] as? JsonPrimitive)?.contentOrNull ?: "简体中文",
                        opacityPercent = (obj["opacityPercent"] as? JsonPrimitive)?.intOrNull ?: SystemAudioLanguageConfig().opacityPercent,
                        steamVrOverlayEnabled = (obj["steamVrOverlayEnabled"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        steamVrOverlayPosition = SteamVrOverlayPosition.entries.firstOrNull {
                            it.name == (obj["steamVrOverlayPosition"] as? JsonPrimitive)?.contentOrNull
                        } ?: SteamVrOverlayPosition.LEFT_HAND,
                        steamVrOverlayScalePercent = (obj["steamVrOverlayScalePercent"] as? JsonPrimitive)?.intOrNull ?: 100,
                        steamVrOverlayFontSizePercent =
                            (obj["steamVrOverlayFontSizePercent"] as? JsonPrimitive)?.intOrNull ?: 100,
                    ).normalized()
                } ?: SystemAudioLanguageConfig(),
                readAloud = (root["readAloud"] as? JsonObject)?.let { obj ->
                    ReadAloudConfig(
                        enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        source = ReadAloudSource.entries.firstOrNull {
                            it.name == (obj["source"] as? JsonPrimitive)?.contentOrNull
                        } ?: ReadAloudSource.ORIGINAL,
                        voice = (obj["voice"] as? JsonPrimitive)?.contentOrNull
                            ?.takeIf { it.isNotBlank() } ?: ReadAloudConfig().voice,
                        outputDeviceId = (obj["outputDeviceId"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    )
                } ?: ReadAloudConfig(),
                voiceInput =
                    root["voiceInput"]?.jsonObject?.let { obj ->
                        VoiceInputConfig(
                            enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull ?: false,
                            provider = VoiceInputProvider.fromStoredName(
                                (obj["provider"] as? JsonPrimitive)?.contentOrNull,
                            ),
                            localSpeechModel = LocalSpeechModel.fromSerializedName(
                                ((obj["localSpeechModel"] ?: obj["localWhisperModel"]) as? JsonPrimitive)
                                    ?.contentOrNull,
                            ),
                            region = obj["region"]?.jsonPrimitive?.contentOrNull ?: "singapore",
                            baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull
                                ?: "https://dashscope-intl.aliyuncs.com/api/v1",
                            model = normalizeVoiceInputModel(obj["model"]?.jsonPrimitive?.contentOrNull),
                            language = obj["language"]?.jsonPrimitive?.contentOrNull ?: "ja",
                            microphoneId = obj["microphoneId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            sampleRate = (obj["sampleRate"]?.jsonPrimitive?.intOrNull ?: 16_000)
                                .coerceIn(8_000, 48_000),
                            maxSegmentSeconds =
                                (obj["maxSegmentSeconds"]?.jsonPrimitive?.intOrNull ?: 6)
                                    .coerceIn(1, 60),
                            tailSilenceMillis =
                                (obj["tailSilenceMillis"]?.jsonPrimitive?.intOrNull ?: 700)
                                    .coerceIn(200, 3_000),
                            vadActivationMillis =
                                (obj["vadActivationMillis"]?.jsonPrimitive?.intOrNull ?: 200)
                                    .coerceIn(60, 1_000),
                            vadMinRms =
                                (obj["vadMinRms"]?.jsonPrimitive?.doubleOrNull ?: 0.008)
                                    .coerceIn(0.001, 0.5),
                            vadSpeechRatio =
                                (obj["vadSpeechRatio"]?.jsonPrimitive?.doubleOrNull ?: 0.6)
                                    .coerceIn(0.1, 1.0),
                            partialIntervalMillis =
                                (obj["partialIntervalMillis"]?.jsonPrimitive?.intOrNull ?: 500)
                                    .coerceIn(250, 2_000),
                            partialMinSpeechMillis =
                                (obj["partialMinSpeechMillis"]?.jsonPrimitive?.intOrNull ?: 450)
                                    .coerceIn(200, 2_000),
                            timeoutSeconds = (obj["timeout"]?.jsonPrimitive?.intOrNull ?: 25)
                                .coerceIn(3, 120),
                            doubao = (obj["doubao"] as? JsonObject)?.let { options ->
                                fun value(name: String) = options[name] as? JsonPrimitive
                                val defaults = DoubaoAsrConfig()
                                DoubaoAsrConfig(
                                    model = DoubaoAsrModel.entries.firstOrNull { it.id == value("model")?.contentOrNull }
                                        ?: defaults.model,
                                    delay = DoubaoAsrDelay.entries.firstOrNull { it.name == value("delay")?.contentOrNull }
                                        ?: defaults.delay,
                                    silenceMillis = value("silenceMillis")?.intOrNull?.coerceIn(200, 3_000)
                                        ?: defaults.silenceMillis,
                                    punctuation = value("punctuation")?.booleanOrNull ?: defaults.punctuation,
                                )
                            } ?: DoubaoAsrConfig(),
                        )
                    } ?: VoiceInputConfig(),
                interpretationVoiceInputEnabled =
                    root["interpretationVoiceInputEnabled"]?.jsonPrimitive?.booleanOrNull ?: false,
                disableDynamicInputLimit =
                    root["disableDynamicInputLimit"]?.jsonPrimitive?.booleanOrNull ?: false,
                disableAutomaticUpdateCheck =
                    root["disableAutomaticUpdateCheck"]?.jsonPrimitive?.booleanOrNull ?: false,
                showTypingStatus = root["showTypingStatus"]?.jsonPrimitive?.booleanOrNull ?: true,
                liveInputPreview =
                    root["liveInputPreview"]?.jsonPrimitive?.booleanOrNull ?: false,
                liveInputPreviewDelaySeconds =
                    (root["liveInputPreviewDelaySeconds"]?.jsonPrimitive?.intOrNull ?: 8)
                        .coerceIn(0, 30),
                alwaysInterpretationMergeMessages =
                    root["alwaysInterpretationMergeMessages"]?.jsonPrimitive?.booleanOrNull
                        ?: true,
            )
        }
        .getOrDefault(StoredTranslationSettings())

private fun normalizeVoiceInputModel(value: String?): String =
    value?.trim().orEmpty().let { model ->
        when {
            model.isBlank() -> "fun-asr"
            model == "qwen3-asr-flash-2026-02-10" || model == "qwen3-asr-flash" -> "fun-asr"
            else -> model
        }
    }

fun initialProviderConfigs(
    stored: Map<String, ProviderConfig>,
    secrets: Map<String, ProviderSecrets> = emptyMap(),
) =
    mutableStateMapOf<String, ProviderConfig>().apply {
        allTranslationProviders.forEach { provider ->
            val value = stored[provider.id] ?: defaultProviderConfig(provider)
            val protected = secrets[provider.id]
            put(
                provider.id,
                value.copy(
                    apiKey = protected?.apiKey ?: value.apiKey,
                    customHeaders = protected?.customHeaders ?: value.customHeaders,
                ),
            )
        }
    }
