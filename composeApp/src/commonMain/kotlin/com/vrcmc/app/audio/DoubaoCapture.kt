package com.vrcmc.app

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

internal typealias DoubaoRecognizer = suspend (
    VoiceInputConfig, List<String>, ReceiveChannel<ByteArray>, (String) -> Unit,
) -> VoiceTranscriptionResult

/** A single consumer preserves utterance order without waiting for translation on the capture thread. */
internal class DoubaoCapture(
    config: VoiceInputConfig,
    continuous: Boolean,
    onSpeechState: (Boolean) -> Unit,
    onAutoStop: () -> Unit = {},
    onNoSpeech: () -> Unit = {},
    speechDetector: ((ByteArray) -> Boolean)? = null,
    onBacklog: () -> Unit = {},
    alwaysInterpretation: Boolean = false,
) {
    val voice = config.copy(
        sampleRate = 16_000,
        vadActivationMillis = if (speechDetector == null) 120 else 160,
        tailSilenceMillis = config.doubao.silenceMillis,
        maxSegmentSeconds = 25,
    )
    private val streams = Channel<VoiceStream>(3)
    private val processor = VoiceCaptureProcessor(
        config = voice,
        continuous = continuous,
        onSpeechState = onSpeechState,
        onPartial = {},
        onFinal = {},
        onNoSpeech = onNoSpeech,
        onAutoStop = onAutoStop,
        speechDetector = speechDetector,
        alwaysInterpretation = alwaysInterpretation,
        onStream = { stream ->
            if (streams.trySend(stream).isFailure) {
                stream.frames.cancel()
                onBacklog()
                onNoSpeech()
            }
        },
    )

    fun accept(pcm: ByteArray) = processor.accept(pcm)

    fun finish() {
        processor.finish()
        streams.close()
    }

    suspend fun recognize(
        keywords: () -> List<String>,
        onPartial: (String) -> Unit,
        onResult: (VoiceTranscriptionResult, VoicePhrase?) -> Unit,
        recognize: DoubaoRecognizer = ::transcribeDoubao,
    ) {
        try {
            var prefix = ""
            for (stream in streams) {
                val result = recognize(voice, keywords(), stream.frames) { partial ->
                    onPartial(mergeSentenceChunk(prefix, partial, hasOverlap = false))
                }
                if (result is VoiceTranscriptionResult.Success) {
                    val text = mergeSentenceChunk(prefix, result.text, hasOverlap = false)
                    if (stream.continues) {
                        prefix = text
                        onPartial(text)
                        continue
                    }
                    onResult(VoiceTranscriptionResult.Success(text), stream.phrase)
                } else {
                    onResult(result, stream.phrase)
                }
                prefix = ""
            }
        } finally {
            streams.cancel()
        }
    }
}
