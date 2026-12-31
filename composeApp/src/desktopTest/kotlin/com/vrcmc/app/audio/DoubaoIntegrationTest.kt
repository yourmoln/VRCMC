package com.vrcmc.app

import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import javax.sound.sampled.AudioSystem
import kotlinx.coroutines.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class DoubaoIntegrationTest {
    @Test
    fun liveRecognitionWithSpeechHints() {
        val key = System.getenv("VRCMC_DOUBAO_ASR_KEY").orEmpty()
        assumeTrue(key.isNotBlank())
        val softEnding = System.getenv("VRCMC_DOUBAO_GREETING") == "soft"
        val greeting = softEnding || System.getenv("VRCMC_DOUBAO_GREETING") == "1"
        val quiet = !greeting && System.getenv("VRCMC_DOUBAO_QUIET") == "1"
        val always = greeting || System.getenv("VRCMC_DOUBAO_ALWAYS") == "1"
        val fixture = when {
            softEnding -> quietGreeting(hum = 0.0012, gapMs = 180)
            greeting -> greetingFixture()
            else -> chineseSpeechFixture(quiet)
        }
        val pcm = if (always && !greeting) {
            // Add a one-second breath to the existing gap and allow the last phrase to finish.
            fixture.copyOfRange(0, 64_000) + ByteArray(32_000) +
                fixture.copyOfRange(64_000, fixture.size) + ByteArray(48_000)
        } else fixture
        val config = VoiceInputConfig(
            provider = VoiceInputProvider.DOUBAO,
            vadMinRms = if (quiet || greeting) 0.003 else VoiceInputConfig().vadMinRms,
            doubaoApiKey = key,
            doubao = DoubaoAsrConfig(
                model = System.getenv("VRCMC_DOUBAO_ASR_MODEL")?.let(DoubaoAsrModel::valueOf)
                    ?: DoubaoAsrConfig().model,
            ),
        )
        val dictionary = HotwordDictionary(speechHotwords = if (greeting) listOf("千绝") else listOf("语音识别", "静音"))
        runBlocking {
            prepareDoubaoClient()
            val start = TimeSource.Monotonic.markNow()
            val starts = ArrayDeque<TimeSource.Monotonic.ValueTimeMark>()
            var first = true
            val capture = DoubaoCapture(config, continuous = true, onSpeechState = { speaking ->
                if (speaking) starts.addLast(TimeSource.Monotonic.markNow())
            }, alwaysInterpretation = always)
            val phrases = mutableSetOf<VoicePhrase?>()
            val partials = mutableListOf<String>()
            val results = mutableListOf<String>()
            val job = launch {
                capture.recognize(
                    keywords = { config.doubao.keywords(dictionary) },
                    onPartial = {
                        if (first && it.isNotBlank()) {
                            println("First preview ${starts.first().elapsedNow()} after detection, ${start.elapsedNow()} from start")
                            first = false
                        }
                        partials += it
                    },
                    onResult = { resultValue, phrase ->
                        starts.removeFirst()
                        first = true
                        phrases.add(phrase)
                        val result = assertIs<VoiceTranscriptionResult.Success>(resultValue, resultValue.toString())
                        println("Final after ${start.elapsedNow()}: ${result.text}")
                        results += result.text
                    },
                )
            }
            for (offset in pcm.indices step 960) {
                val end = minOf(offset + 960, pcm.size)
                delay((end / 32L - start.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L))
                capture.accept(pcm.copyOfRange(offset, end))
            }
            capture.finish()
            job.join()
            assertTrue(partials.any(String::isNotBlank))
            if (greeting) {
                val words = results.single().filter(Char::isLetter)
                assertTrue(words == "晚上好呀千绝", words)
                return@runBlocking
            }
            if (always) {
                assertTrue(results.size == 2, "Silence should still result in two prompt transcriptions")
                assertTrue(phrases.size == 1 && null !in phrases, "Expected one message")
            }
            assertTrue(results.joinToString("").contains("语音识别"))
            if (quiet) {
                val words = results.joinToString("").filter(Char::isLetter)
                assertTrue(words.startsWith("这是") && words.endsWith("不识别"), words)
            }
        }
    }

    @Test
    fun machineTranslation() {
        val key = System.getenv("VRCMC_DOUBAO_MT_KEY").orEmpty()
        assumeTrue(key.isNotBlank())
        val provider = providerById("doubao_mt")
        val config = defaultProviderConfig(provider).copy(apiKey = key)
        val result = runBlocking { translateText(provider, config, "English", "你好") }
        val translation = assertIs<TranslationResult.Success>(result, result.toString()).text
        assertTrue(translation.isNotBlank())
        println("Translation: $translation")
    }
}

internal fun greetingFixture(): ByteArray =
    AudioSystem.getAudioInputStream(checkNotNull(DoubaoIntegrationTest::class.java.getResource("/audio/greeting-zh.wav")))
        .use { it.readBytes() }

internal fun chineseSpeechFixture(quiet: Boolean): ByteArray {
    val pcm = AudioSystem.getAudioInputStream(checkNotNull(DoubaoIntegrationTest::class.java.getResource("/audio/speech-zh.wav")))
        .use { it.readBytes() }
    if (quiet) {
        // Attenuate the two phrases, especially their first and last syllables.
        for (i in pcm.indices step 2) {
            val sample = (pcm[i].toInt() and 255) or (pcm[i + 1].toInt() shl 8)
            val gain = when (i / 32) {
                in 520..1_350, in 2_630..3_240 -> 0.12
                else -> 0.025
            }
            val value = (sample * gain).toInt()
            pcm[i] = value.toByte()
            pcm[i + 1] = (value shr 8).toByte()
        }
    }
    return pcm
}
