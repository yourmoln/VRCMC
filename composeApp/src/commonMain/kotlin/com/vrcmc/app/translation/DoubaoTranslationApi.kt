package com.vrcmc.app

import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.json.*

internal fun doubaoTranslationRequest(language: String, text: String): String = buildJsonObject {
    put("target_language", when (val code = languageCode(language)) {
        "zh-CN" -> "zh"
        "zh-TW" -> "zh-Hant"
        else -> code
    })
    putJsonArray("text_list") { add(text) }
}.toString()

internal fun parseDoubaoTranslation(raw: String, status: Int = 200): TranslationResult {
    val root = runCatching { translationJson.parseToJsonElement(raw).jsonObject }.getOrNull()
    // An unprovisioned resource can return HTTP 500. Retrying cannot grant access.
    val message = (root?.get("message") as? JsonPrimitive)?.contentOrNull.orEmpty()
    if (message.contains("resource not granted", ignoreCase = true)) {
        return TranslationResult.Failure(reason = TranslationFailureReason.DOUBAO_MT_NOT_GRANTED)
    }
    if (status !in 200..299) return responseFailure(status, "")
    val code = (root?.get("code") as? JsonPrimitive)?.intOrNull
        ?: return TranslationResult.Failure(reason = TranslationFailureReason.RESPONSE_PARSE_FAILED)
    if (code != 20000000) return TranslationResult.Failure("volc.speech.mt ($code)", retryable = code == 55000001)
    val translations = (root["data"] as? JsonObject)?.get("translation_list") as? JsonArray
    val item = translations?.firstOrNull() as? JsonObject
    val translation = (item?.get("translation") as? JsonPrimitive)?.contentOrNull?.trim()
    return if (translation.isNullOrBlank()) TranslationResult.Failure(reason = TranslationFailureReason.EMPTY_RESPONSE)
    else TranslationResult.Success(translation)
}

@OptIn(ExperimentalUuidApi::class)
internal suspend fun requestDoubaoTranslation(
    provider: TranslationProvider,
    config: ProviderConfig,
    language: String,
    text: String,
    onApiFailure: (String) -> Unit,
): TranslationResult {
    val response = doubaoClient.post(provider.defaultBaseUrl) {
        timeout { requestTimeoutMillis = config.timeoutMillis() }
        header("X-Api-Key", config.apiKey.trim())
        header("X-Api-Resource-Id", provider.defaultModel)
        header("X-Api-Request-Id", Uuid.random().toString())
        contentType(ContentType.Application.Json)
        setBody(doubaoTranslationRequest(language, text))
    }
    val result = parseDoubaoTranslation(response.body<String>(), response.status.value)
    if (result is TranslationResult.Failure) onApiFailure("Doubao MT: ${result.message.ifBlank { result.reason.name }}")
    return result
}
