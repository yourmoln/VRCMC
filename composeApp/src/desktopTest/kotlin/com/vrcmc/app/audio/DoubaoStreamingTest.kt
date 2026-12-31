package com.vrcmc.app

import kotlin.io.encoding.Base64
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*

class DoubaoStreamingTest {
    private val config = VoiceInputConfig(provider = VoiceInputProvider.DOUBAO, doubaoApiKey = "test")

    @Test fun alwaysModeKeepsEveryFrameAcrossSessionLimitsAndNaturalPauses() = runBlocking {
        val states = mutableListOf<Boolean>()
        val capture = DoubaoCapture(
            config.copy(vadMinRms = 0.003, doubao = DoubaoAsrConfig(silenceMillis = 3_000)),
            continuous = true, onSpeechState = states::add, alwaysInterpretation = true,
        )
        val input = ByteArray(960) { if (it % 4 == 1) 60 else 0 }
        val silent = ByteArray(960)
        val finals = mutableListOf<String>()
        val previews = mutableListOf<String>()
        var sessions = 0
        var voiced = 0
        var quiet = 0
        val job = launch {
            capture.recognize({ emptyList() }, previews::add, { result, _ ->
                finals += assertIs<VoiceTranscriptionResult.Success>(result).text
            }) { _, _, frames, partial ->
                val text = if (++sessions == 1) "第一段" else "第二段"
                partial(text)
                for (frame in frames) {
                    if (frame.contentEquals(silent)) quiet++ else voiced++
                }
                VoiceTranscriptionResult.Success(text)
            }
        }
        repeat(85) {
            repeat(10) { capture.accept(input) }
            yield()
        }
        repeat(98) { capture.accept(silent) }
        yield()
        assertTrue(finals.isEmpty())
        assertEquals(listOf(true), states)
        repeat(10) { capture.accept(input) }
        repeat(100) { capture.accept(silent) }
        capture.finish()
        job.join()
        assertEquals(listOf(true, false), states)
        assertEquals(2, sessions)
        assertEquals(860, voiced)
        assertEquals(98 + 100, quiet)
        assertEquals("第一段第二段", previews.last())
        assertEquals(listOf("第一段第二段"), finals)
    }

    @Test fun streamsOnceAndRevisesBeforeClosing() = runBlocking {
        val frames = Channel<ByteArray>(8)
        val responses = Channel<String>(8)
        val sent = mutableListOf<String>()
        val previews = mutableListOf<String>()
        val audio = byteArrayOf(0, 1, 2, 3)
        frames.send(audio)
        val result = async {
            doubaoExchange(config, emptyList(), frames, previews::add, send = { payload ->
                val event = Json.parseToJsonElement(payload).jsonObject
                val type = event.getValue("type").jsonPrimitive.content
                sent += type
                when (type) {
                    "input_audio_buffer.append" -> {
                        assertContentEquals(audio, Base64.decode(event.getValue("audio").jsonPrimitive.content))
                        for (text in listOf("你号", "你好")) {
                            responses.send("""{"type":"conversation.item.input_audio_transcription.partial","item_id":"1","partial_transcript":"$text"}""")
                        }
                    }
                    "session.close" -> {
                        responses.send("""{"type":"conversation.item.input_audio_transcription.completed","item_id":"1","transcript":"你好。"}""")
                        responses.send("""{"type":"session.closed"}""")
                    }
                }
            }, receive = { responses.receive() })
        }
        yield()
        assertEquals(listOf("session.create"), sent)
        responses.send("""{"type":"session.created"}""")
        withTimeout(1000) { while (previews.size < 2) yield() }
        assertEquals(listOf("你号", "你好"), previews)
        assertFalse(result.isCompleted)
        frames.close()
        assertEquals(VoiceTranscriptionResult.Success("你好。"), result.await())
        assertEquals(listOf("session.create", "input_audio_buffer.append", "session.close"), sent)
    }

    @Test fun silenceCostsNothingAndEachVoicedFrameIsSentOnlyOnce() = runBlocking {
        val capture = DoubaoCapture(config, continuous = true, onSpeechState = {})
        val input = ByteArray(960) { index ->
            val sample = (8000 * sin(2 * PI * 200 * (index / 2) / 16000)).toInt()
            (sample shr ((index % 2) * 8)).toByte()
        }
        val lengths = mutableListOf<Int>()
        val silent = ByteArray(input.size)
        val job = launch {
            capture.recognize({ emptyList() }, {}, { _, _ -> }, recognize = { _, _, frames, _ ->
                var count = 0
                var quiet = 0
                for (frame in frames) {
                    if (frame.contentEquals(silent)) quiet++ else {
                        assertContentEquals(input, frame)
                        count++
                    }
                }
                // Five lead-in frames and twelve trailing frames at a 360 ms pause.
                assertEquals(17, quiet)
                lengths.add(count)
                VoiceTranscriptionResult.Success("ok")
            })
        }
        repeat(100) { capture.accept(silent) }
        repeat(2) { capture.accept(input) }
        repeat(100) { capture.accept(silent) }
        repeat(2) {
            repeat(40) { capture.accept(input) }
            repeat(100) { capture.accept(silent) }
        }
        capture.finish()
        job.join()
        assertEquals(listOf(40, 40), lengths)
    }

    @Test fun systemAudioRevisesInPlaceAndOnlyTranslatesFinals() = runBlocking {
        val provider = providerById("doubao_mt")
        val captions = mutableListOf<SystemAudioCaption>()
        val translations = mutableListOf<String>()
        SystemAudioListeningSession(
            transcribe = { _, _ -> fail("must never upload the file") },
            translate = { _, _, _, text -> translations += text; TranslationResult.Success("hello") },
            recognizeDoubao = { _, words, frames, onPartial ->
                assertEquals(listOf("豆包"), words)
                onPartial("你")
                onPartial("你好")
                for (frame in frames) assertEquals(1024, frame.size)
                VoiceTranscriptionResult.Success("你好。")
            }
        ).run(
            SystemAudioListeningSettings(config, provider, defaultProviderConfig(provider), listOf("English"), listOf("豆包")),
            SystemAudioCapture { _, emit ->
                emit(ByteArray(1024 * 12) { if (it % 4 == 1) 40 else 0 } + ByteArray(1024 * 30))
            },
            LocaleStringsEn, captions::add, {}, speechDetector = { true }
        )
        assertEquals(listOf("你", "你好", "你好。", "你好。"), captions.map { it.original })
        assertEquals(1, captions.distinctBy { it.id }.size)
        assertEquals(listOf("你好。"), translations)
        assertEquals(listOf("English" to "hello"), captions.last().translations)
    }
}
