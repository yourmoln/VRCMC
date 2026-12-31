package com.vrcmc.app

import java.nio.file.Path
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.*
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

class QuietVoiceCaptureTest {
    private val silence = ByteArray(960)
    private fun tone(peak: Double) = ByteArray(960) { index ->
        val sample = (32767 * peak * sin(2 * PI * 200 * (index / 2) / 16000)).toInt()
        (sample shr ((index % 2) * 8)).toByte()
    }

    private fun record(
        provider: VoiceInputProvider,
        continuous: Boolean = false,
        threshold: Double = 0.003,
        feed: VoiceCaptureProcessor.() -> Unit,
    ): List<ByteArray> {
        val streaming = provider == VoiceInputProvider.DOUBAO
        val output = mutableListOf<ByteArray>()
        val streams = mutableListOf<ReceiveChannel<ByteArray>>()
        val processor = VoiceCaptureProcessor(
            config = VoiceInputConfig(
                provider = provider, vadMinRms = threshold, tailSilenceMillis = 360,
                vadActivationMillis = if (streaming) 120 else 200,
            ),
            onSpeechState = {},
            onPartial = { fail("No repeat uploads") },
            onFinal = { output.add(it.copyOfRange(44, it.size)) },
            onNoSpeech = {},
            onAutoStop = {},
            continuous = continuous,
            alwaysInterpretation = continuous,
            emitPartials = false,
            onStream = if (streaming) { stream -> streams.add(stream.frames) } else null,
            onChunk = if (continuous && !streaming) { chunk ->
                chunk.wav?.let { output.add(it.copyOfRange(44, it.size)) }
            } else null,
        )
        processor.feed()
        processor.finish()
        for (stream in streams) {
            var pcm = ByteArray(0)
            runBlocking { for (frame in stream) pcm += frame }
            output.add(pcm)
        }
        return output
    }

    @Test fun alwaysModeResumesAfterABreathAndOnlyEmitsOneFinalFile() {
        for (provider in listOf(VoiceInputProvider.QWEN, VoiceInputProvider.LOCAL_MODEL)) {
            val chunks = mutableListOf<VoiceAudioChunk>()
            val processor = VoiceCaptureProcessor(
                config = VoiceInputConfig(provider = provider, vadMinRms = 0.003),
                onSpeechState = {}, onPartial = {}, onFinal = { fail() }, onNoSpeech = {}, onAutoStop = { fail() },
                continuous = true, emitPartials = false, onChunk = chunks::add, alwaysInterpretation = true,
            )
            repeat(210) { processor.accept(tone(0.04)) }
            repeat(18) { processor.accept(silence) }
            assertTrue(chunks.none { it.isFinal })
            repeat(10) { processor.accept(tone(0.002)) }
            repeat(23) { processor.accept(silence) }
            assertTrue(chunks.none { it.isFinal })
            processor.accept(silence)
            assertEquals(2, chunks.size)
            assertTrue(chunks.last().isFinal)
            assertEquals(44 + (21 + 10 + 18 + 10 + 24) * 960, checkNotNull(chunks.last().wav).size)
            assertSame(chunks.first().phrase, chunks.last().phrase)
        }
    }

    @Test fun quietVowelsAndUnvoicedConsonantsAreNotPauses() {
        val weakVowels = List(26) { tone(if (it % 3 == 0) 0.001 else 0.00072) }
        val fricatives = List(27) { index ->
            ByteArray(960) { i ->
                val sample = (if (index % 2 == 0) 150 else 90) * (if (i % 8 < 4) -1 else 1)
                (sample shr ((i % 2) * 8)).toByte()
            }
        }
        val speech = List(10) { tone(0.03) } + weakVowels + fricatives + List(8) { tone(0.012) }
        for (provider in VoiceInputProvider.entries) {
            val states = mutableListOf<Boolean>()
            val processor = VoiceCaptureProcessor(
                config = VoiceInputConfig(provider = provider, vadMinRms = 0.003, tailSilenceMillis = 360),
                onSpeechState = states::add, onPartial = {}, onFinal = {}, onNoSpeech = {}, onAutoStop = { fail() },
                continuous = true, alwaysInterpretation = true, emitPartials = false,
                onStream = if (provider == VoiceInputProvider.DOUBAO) { _ -> } else null,
            )
            speech.forEach(processor::accept)
            repeat(11) { processor.accept(silence) }
            assertEquals(listOf(true), states, provider.name)
            processor.accept(silence)
            assertEquals(listOf(true, false), states, provider.name)
        }
    }

    @Test fun quietSpeechAtRecorderStartupUsesConfiguredThreshold() {
        for (provider in VoiceInputProvider.entries) {
            val recorded = record(provider) { repeat(10) { accept(tone(0.006)) } }
            assertEquals(1, recorded.size, provider.name)
            assertEquals(9600, recorded.single().size, provider.name)
        }
    }

    @Test fun preservesSoftEndsAndTheLastIncompleteFrameOnManualStop() {
        val quiet = tone(0.002)
        val middle = tone(0.04)
        val tail = tone(0.0009)
        val samples = List(14) { quiet }.joinFrames() + List(9) { middle }.joinFrames() +
            List(8) { tail }.joinFrames() + tail.copyOf(512)
        for (provider in VoiceInputProvider.entries) {
            val result = record(provider) { accept(samples) }
            assertContentEquals(samples, result.single(), provider.name)
        }
    }

    @Test fun softerFinalSyllablesDoNotTriggerAnEarlyStopOrSplit() {
        val quiet = tone(0.002)
        val middle = tone(0.04)
        val spoken = List(14) { quiet }.joinFrames() + List(9) { middle }.joinFrames() +
            List(17) { quiet }.joinFrames() + List(6) { middle }.joinFrames()
        for (provider in VoiceInputProvider.entries) {
            for (continuous in listOf(false, true)) {
                val result = record(provider, continuous) {
                    repeat(100) { accept(silence) }
                    accept(spoken)
                    repeat(25) { accept(silence) }
                }
                assertEquals(1, result.size, "$provider continuous=$continuous")
                val audio = result.single()
                val first = audio.indices.step(960).first { audio[it + 2] != 0.toByte() }
                assertTrue(audio.size >= first + spoken.size, "$provider dropped speech")
                assertContentEquals(spoken, audio.copyOfRange(first, first + spoken.size), provider.name)
            }
        }
    }

    @Test fun greetingRetainsTheWholeNameAndAllTwelveTrailingFrames() {
        val original = greetingFixture()
        // The final vowel ends at 1.65 s in this fixture. All 360 ms of the
        // endpoint window must reach the recognizer in their original order.
        val expected = original.copyOfRange(0, 2010 * 32)
        for (provider in VoiceInputProvider.entries) {
            val pcm = record(provider, continuous = true) { accept(original) }.single()
            assertContentEquals(expected, pcm, provider.name)
        }
    }

    @Test fun fadingNameIsNotCountedAsThePauseEvenWithRoomNoise() {
        val cuts = mutableListOf<String>()
        // Lower the entire recording and fade only the last two syllables.
        // The last vowel is now below the old 0.00035 release gate.
        for ((hum, hiss) in listOf(0.0 to 0.0, 0.0012 to 0.0, 0.0012 to 0.00015)) {
            for (gapMs in listOf(0, 180, 300, 330)) {
                val original = quietGreeting(hum, gapMs, hiss)
                val end = (3_000 + gapMs + 1_620) * 32
                val firstWord = (3_000 + 150) * 32
                for (provider in VoiceInputProvider.entries) {
                    for (continuous in listOf(true, false)) {
                        val bytes = record(provider, continuous) { accept(original) }.single()
                        val context = "$provider always=$continuous hum=$hum hiss=$hiss gap=$gapMs"
                        val firstFrame = original.copyOfRange(firstWord, firstWord + 960)
                        val start = bytes.indices.step(960).firstOrNull { offset ->
                            bytes.copyOfRange(offset, offset + 960).contentEquals(firstFrame)
                        }
                        assertNotNull(start, context)
                        val capturedEnd = firstWord + bytes.size - start
                        val pause = (capturedEnd - end) / 32
                        if (pause !in 360..510) cuts += "$context time after last vowel: $pause ms"
                        assertContentEquals(original.copyOfRange(firstWord, capturedEnd), bytes.copyOfRange(start, bytes.size), context)
                    }
                }
            }
        }
        assertTrue(cuts.isEmpty(), cuts.joinToString("\n"))
    }

    @Test fun softChineseSpeechPreservesBothPhrasesIncludingSibilants() {
        val pcm = chineseSpeechFixture(quiet = true)
        for (provider in VoiceInputProvider.entries) {
            val phrases = record(provider, continuous = true) { accept(pcm) }
            assertEquals(2, phrases.size, provider.name)
            // Check the exact PCM bytes on either side of the
            // loud vowels. A short sibilant in "时" must not mask the final "别".
            for ((index, span) in listOf(150..1770, 2250..3570).withIndex()) {
                val expected = pcm.copyOfRange(span.first * 32, span.last * 32)
                val audio = phrases[index]
                val start = audio.indices.step(960).firstOrNull { offset ->
                    audio.size - offset >= expected.size &&
                        audio.copyOfRange(offset, offset + 960).contentEquals(expected.copyOf(960))
                }
                assertNotNull(start, "$provider clipped phrase $index")
                assertContentEquals(expected, audio.copyOfRange(start, start + expected.size), provider.name)
            }
        }
    }

    @Test fun quietFinalVowelBeyondAFileBoundaryIsStillTranscribed() {
        val last = quietGreeting(0.0, 0).copyOfRange(4320 * 32, 5200 * 32)
        for (provider in listOf(VoiceInputProvider.QWEN, VoiceInputProvider.LOCAL_MODEL)) {
            assertTrue(record(provider, continuous = true) { accept(last) }.isEmpty())
            val chunks = record(provider, continuous = true) {
                val voice = tone(0.03)
                repeat(200) { accept(voice) } // six seconds, the default file limit
                accept(last)
            }
            assertEquals(2, chunks.size, provider.name)
            val overlap = 21 * 960
            assertContentEquals(last.copyOf(300 * 32), chunks.last().copyOfRange(overlap, overlap + 300 * 32))
        }
    }

    @Test fun cachedModelsTranscribeQuietSpeech() = runBlocking {
        assumeTrue(System.getenv("VRCMC_QUIET_LOCAL_TEST") == "1")
        val phrases = record(VoiceInputProvider.LOCAL_MODEL, continuous = true) {
            accept(chineseSpeechFixture(quiet = true))
        }
        val stores = LocalSpeechModel.entries.associateWith { model ->
            val directory = when (model) {
                LocalSpeechModel.SENSE_VOICE_SMALL_INT8 -> "sensevoice-test"
                LocalSpeechModel.FUN_ASR_NANO_2512_INT8 -> "funasr-test"
                LocalSpeechModel.QWEN3_ASR_0_6B_INT8 -> "qwen3-asr-test"
            }
            model.createStore(Path.of("..", "build", directory, model.modelFileName()))
        }.filterValues { it.isComplete() }
        assertTrue(stores.isNotEmpty())
        val recognizer = JvmLocalSpeechRecognizer(stores, supported = true, createEngine = ::createDesktopLocalSpeechEngine)
        try {
            for (model in stores.keys) {
                assertTrue(recognizer.prepare(model), recognizer.status(model).value.toString())
                for ((index, phrase) in phrases.withIndex()) {
                    val result = assertIs<VoiceTranscriptionResult.Success>(
                        recognizer.transcribe(model, pcm16ToWav(phrase, 16_000), "zh"),
                    )
                    println("$model quiet: ${result.text}")
                    val expected = listOf("这是语音识别测试", "静音时不识别")
                    assertEquals(expected[index], result.text.filter(Char::isLetter), model.name)
                }
            }
        } finally {
            recognizer.release()
        }
    }

    @Test fun everySampleFromActivationThroughEndpointIsUnmodified() {
        val body = List(10) { tone(0.02) }.joinFrames()
        val weak = List(11) { tone(0.00035) }.joinFrames()
        val ending = List(8) { tone(0.005) }.joinFrames()
        val tail = List(12) { tone(0.00025) }.joinFrames()
        val expected = body + weak + ending + tail
        for (provider in VoiceInputProvider.entries) {
            val captured = record(provider, continuous = true) {
                accept(expected)
                repeat(100) { accept(silence) }
            }
            assertContentEquals(expected, captured.single(), provider.name)
        }
    }

    @Test fun aQuietBackgroundAloneCannotStartOrSustainAStream() {
        val background = tone(0.002)
        for (provider in VoiceInputProvider.entries) {
            for (leadIn in listOf(0, 100)) {
                val result = record(provider, continuous = true) {
                    repeat(leadIn) { accept(background) }
                    repeat(10) { accept(tone(0.04)) }
                    repeat(100) { accept(background) }
                }
                assertEquals(1, result.size, provider.name)
                assertTrue(result.single().size < 50 * 960, "$provider leadIn=$leadIn")
            }
        }
    }

    private fun List<ByteArray>.joinFrames() = fold(ByteArray(0)) { pcm, frame -> pcm + frame }
}

internal fun quietGreeting(hum: Double, gapMs: Int, hiss: Double = 0.0): ByteArray {
    val greeting = greetingFixture()
    val samples = ByteArray(3_000 * 32) + greeting.copyOfRange(0, 1080 * 32) +
        ByteArray(gapMs * 32) + greeting.copyOfRange(1080 * 32, greeting.size)
    val random = kotlin.random.Random(37)
    for (i in samples.indices step 2) {
        val value = (samples[i].toInt() and 255) or (samples[i + 1].toInt() shl 8)
        val fade = ((i / 32 - 4020) / 60.0).coerceIn(0.0, 1.0)
        val noise = 32768 * (hum * sin(i * PI * 100.0 / 16000.0) + hiss * random.nextDouble(-1.0, 1.0))
        val scaled = (value * (0.12 * (1.0 - fade) + 0.005 * fade) + noise).roundToInt()
        samples[i] = scaled.toByte()
        samples[i + 1] = (scaled shr 8).toByte()
    }
    return samples
}
