package com.vrcmc.app

import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.header
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlin.io.encoding.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.serialization.json.*

private const val doubaoUrl = "wss://openspeech.bytedance.com/api/v3/speech-to-text/realtime"
private const val transcriptionEvent = "conversation.item.input_audio_transcription"

internal val doubaoClient by lazy {
    createSpeechHttpClient {
        followRedirects = false
        install(WebSockets)
        install(HttpTimeout) { connectTimeoutMillis = 10_000 }
    }
}

// Initialize the HTTP engine off the UI thread. No request or socket is opened here.
internal suspend fun prepareDoubaoClient() = withContext(Dispatchers.Default) {
    doubaoClient
    Unit
}

internal fun DoubaoAsrConfig.keywords(dictionary: HotwordDictionary): List<String> {
    val blocked = dictionary.blockedSentences.toSet()
    // Low latency keeps the first 100 tokens (tokenized by the server).
    return dictionary.speechHotwords.asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it !in blocked }
        .distinct()
        .take(if (delay == DoubaoAsrDelay.LOW) 100 else 5_000)
        .toList()
}

internal fun doubaoSessionRequest(config: VoiceInputConfig, keywords: List<String>) = buildJsonObject {
    val options = config.doubao
    put("type", "session.create")
    putJsonObject("session") {
        put("type", "transcription")
        putJsonObject("audio") {
            putJsonObject("input") {
                putJsonObject("format") {
                    put("type", "pcm")
                    put("rate", config.sampleRate)
                }
                putJsonObject("transcription") {
                    put("model", options.model.id)
                    put("delay", options.delay.name.lowercase())
                    if (keywords.isNotEmpty()) {
                        putJsonArray("keywords") { keywords.forEach(::add) }
                    }
                }
                // Manual segmentation: local VAD decides the endpoint, avoiding a second wait.
            }
        }
    }
    putJsonObject("extension") {
        putJsonObject("request") {
            put("enable_punc", options.punctuation)
            if (options.delay == DoubaoAsrDelay.LOW) {
                put("enable_accelerate_text", true)
                put("accelerate_score", 0.2)
            }
        }
    }
}

private class DoubaoFailure(val code: String) : Exception()

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal suspend fun doubaoExchange(
    config: VoiceInputConfig,
    keywords: List<String>,
    frames: ReceiveChannel<ByteArray>,
    onPartial: (String) -> Unit,
    send: suspend (String) -> Unit,
    receive: suspend () -> String,
): VoiceTranscriptionResult = coroutineScope {
    val timeout = config.timeoutSeconds.coerceIn(3, 120) * 1_000L
    suspend fun nextEvent(): JsonObject {
        val event = Json.parseToJsonElement(receive()).jsonObject
        when (event.string("type")) {
            "error", "session.failed" -> {
                // Never log raw responses, which could echo credentials, vocabulary or audio.
                val code = (event["error"] as? JsonObject)?.string("code").orEmpty()
                throw DoubaoFailure(code.take(80).filter { it.isLetterOrDigit() || it in "_-." })
            }
        }
        return event
    }

    send(doubaoSessionRequest(config, keywords).toString())
    withTimeout(timeout) { check(nextEvent().string("type") == "session.created") }
    val reader = async {
        val completed = linkedMapOf<String, String>()
        while (true) {
            val event = nextEvent()
            val itemId = event.string("item_id")
            when (event.string("type")) {
                "$transcriptionEvent.partial" -> if (itemId !in completed) {
                    // The event is a full, revisable hypothesis for this item.
                    onPartial(completed.values.joinToString("") + event.string("partial_transcript"))
                }
                "$transcriptionEvent.completed" -> completed[itemId] = event.string("transcript")
                "session.closed" -> break
            }
        }
        completed.values.joinToString("").trim()
    }
    for (pcm in frames) {
        send(buildJsonObject {
            put("type", "input_audio_buffer.append")
            put("audio", Base64.encode(pcm))
        }.toString())
    }
    // Closing a manual session commits even a short tail. Do not commit or upload it twice.
    send("""{"type":"session.close"}""")
    val text = withTimeout(timeout) { reader.await() }
    if (text.isBlank()) VoiceTranscriptionResult.Failure(reason = VoiceTranscriptionFailureReason.EMPTY_RESPONSE)
    else VoiceTranscriptionResult.Success(text)
}

internal suspend fun transcribeDoubao(
    config: VoiceInputConfig,
    keywords: List<String>,
    frames: ReceiveChannel<ByteArray>,
    onPartial: (String) -> Unit,
): VoiceTranscriptionResult {
    if (config.doubaoApiKey.isBlank()) {
        frames.cancel()
        return VoiceTranscriptionResult.Failure(reason = VoiceTranscriptionFailureReason.DOUBAO_KEY_REQUIRED)
    }
    val timeout = config.timeoutSeconds.coerceIn(3, 120) * 1_000L
    return try {
        val socket = withTimeout(timeout) {
            doubaoClient.webSocketSession(urlString = doubaoUrl) {
                header("X-Api-Key", config.doubaoApiKey.trim())
            }
        }
        try {
            withTimeout(config.maxSegmentSeconds * 1_000L + timeout * 2) {
                doubaoExchange(config, keywords, frames, onPartial,
                    send = { socket.send(Frame.Text(it)) },
                    receive = { (socket.incoming.receive() as Frame.Text).readText() },
                )
            }
        } finally {
            socket.cancel()
        }
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        val detail = when (error) {
            is DoubaoFailure -> error.code
            else -> error::class.simpleName.orEmpty()
        }
        VoiceTranscriptionResult.Failure(detail, VoiceTranscriptionFailureReason.NETWORK_REQUEST_FAILED)
    } finally {
        frames.cancel()
    }
}

// Adapter for the app's fixed PCM16 WAV format. Live recording always feeds PCM directly.
internal suspend fun transcribeDoubaoWav(config: VoiceInputConfig, wav: ByteArray): VoiceTranscriptionResult {
    if (wav.size <= 44) return VoiceTranscriptionResult.Failure(reason = VoiceTranscriptionFailureReason.NO_AUDIO)
    val frames = Channel<ByteArray>(Channel.UNLIMITED)
    val frameSize = config.sampleRate * 30 / 1_000 * 2
    for (offset in 44 until wav.size step frameSize) {
        frames.trySend(wav.copyOfRange(offset, minOf(wav.size, offset + frameSize)))
    }
    frames.close()
    return transcribeDoubao(config, emptyList(), frames) {}
}
