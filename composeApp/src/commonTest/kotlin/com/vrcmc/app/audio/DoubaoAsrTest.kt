package com.vrcmc.app

import kotlin.test.*
import kotlinx.serialization.json.*

class DoubaoAsrTest {
    private val config = VoiceInputConfig(
        enabled = true,
        provider = VoiceInputProvider.DOUBAO,
        apiKey = "other-secret",
        doubaoApiKey = "voice-secret",
        doubao = DoubaoAsrConfig(
            model = DoubaoAsrModel.SEED_2_0,
            delay = DoubaoAsrDelay.MEDIUM,
            silenceMillis = 480,
            punctuation = false,
        ),
    )

    @Test fun separateCredentialsAndSettings() {
        val stored = StoredTranslationSettings(voiceInput = config).toJson()
        assertFalse("secret" in stored)
        assertFalse("useHotwords" in stored)
        assertFalse("includeReplacements" in stored)
        assertEquals(config.copy(apiKey = "", doubaoApiKey = ""), storedTranslationSettingsFromJson(stored).voiceInput)
        val noKey = config.copy(doubaoApiKey = "")
        assertFalse(noKey.hasServiceConfiguration())
        assertEquals(VoiceTranscriptionFailureReason.DOUBAO_KEY_REQUIRED, voiceInputReadinessFailure(noKey)?.reason)
        assertNull(voiceInputReadinessFailure(config.copy(apiKey = "", model = "", baseUrl = "")))
        val old = storedTranslationSettingsFromJson("""{"voiceInput":{"provider":"DOUBAO"}}""")
        assertEquals(DoubaoAsrModel.SEED_2_5, old.voiceInput.doubao.model)
        assertEquals(DoubaoAsrDelay.LOW, old.voiceInput.doubao.delay)
    }

    @Test fun replacementRulesStayLocalEvenWithLegacySharingEnabled() {
        val legacy = storedTranslationSettingsFromJson(
            """{"voiceInput":{"provider":"DOUBAO","doubao":{"useHotwords":true,"includeReplacements":true}}}"""
        ).voiceInput
        val dictionary = HotwordDictionary(
            replacements = listOf(KeywordReplacement("旧称", "新名")),
            blockedSentences = listOf("禁止"),
            speechHotwords = listOf("千绝", "禁止", " 千绝 ", ""),
        )
        assertEquals("新名", dictionary.process("旧称"))
        for (voice in listOf(legacy, VoiceInputConfig(provider = VoiceInputProvider.DOUBAO))) {
            val request = doubaoSessionRequest(voice, voice.doubao.keywords(dictionary))
            val input = request.getValue("session").jsonObject.getValue("audio").jsonObject.getValue("input").jsonObject
            val hints = input.getValue("transcription").jsonObject.getValue("keywords").jsonArray
            assertEquals(listOf("千绝"), hints.map { it.jsonPrimitive.content })
        }
    }

    @Test fun speechHintsAreAutomaticAndDoNotAlterMessageRules() {
        val dictionary = HotwordDictionary(
            listOf(KeywordReplacement("旧称", " 新名 "), KeywordReplacement("删除", ""),
                KeywordReplacement("别称", "禁止"), KeywordReplacement("维阿", "VRChat")),
            listOf("禁止"),
            listOf("VRChat", "豆包"),
        )
        assertEquals(dictionary, hotwordDictionaryFromJson(dictionary.toJson()))
        assertEquals(emptyList(), hotwordDictionaryFromJson("""{"blockedSentences":["禁止"]}""").speechHotwords)
        assertFails { hotwordDictionaryFromJson("""{"speechHotwords":[1]}""") }
        assertEquals("VRChat", dictionary.process("VRChat"))
        assertNull(dictionary.process("别称"))
        assertEquals(dictionary.speechHotwords, DoubaoAsrConfig().keywords(dictionary))
        val words = config.doubao.keywords(dictionary)
        assertEquals(listOf("VRChat", "豆包"), words)
        val body = doubaoSessionRequest(config, words)
        assertFalse("secret" in body.toString())
        val input = body.getValue("session").jsonObject.getValue("audio").jsonObject.getValue("input").jsonObject
        assertFalse("turn_detection" in input)
        val transcribe = input.getValue("transcription").jsonObject
        assertEquals("medium", transcribe.getValue("delay").jsonPrimitive.content)
        assertEquals(config.doubao.model.id, transcribe.getValue("model").jsonPrimitive.content)
        assertEquals(words, transcribe.getValue("keywords").jsonArray.map { it.jsonPrimitive.content })
        val replacementsOnly = dictionary.copy(speechHotwords = emptyList())
        assertEquals("新名", replacementsOnly.process("旧称"))
        val defaults = doubaoSessionRequest(VoiceInputConfig(), DoubaoAsrConfig().keywords(replacementsOnly)).toString()
        assertTrue(DoubaoAsrModel.SEED_2_5.id in defaults)
        assertFalse("keywords" in defaults)
        assertTrue("enable_accelerate_text" in defaults)
    }

    @Test fun translationPresetAndLanguageCodes() {
        val provider = translationProviders.single { it.id == "doubao_mt" }
        assertEquals(ProviderProtocol.DOUBAO_MT, provider.protocol)
        assertEquals(0, defaultProviderConfig(provider).retryCount)
        assertFalse(provider.isConfigured(defaultProviderConfig(provider)))
        val codes = listOf("en", "zh", "zh-Hant", "ja", "ko", "es", "fr", "de", "ru")
        assertEquals(codes, availableTargetLanguages.map {
            val request = Json.parseToJsonElement(doubaoTranslationRequest(it, "hello")).jsonObject
            assertEquals("hello", request.getValue("text_list").jsonArray.single().jsonPrimitive.content)
            request.getValue("target_language").jsonPrimitive.content
        })
        assertEquals(TranslationResult.Success("你好"), parseDoubaoTranslation(
            """{"code":20000000,"data":{"translation_list":[{"translation":"你好"}]}}"""
        ))
        assertFalse(assertIs<TranslationResult.Failure>(parseDoubaoTranslation("""{"code":45000001}""")).retryable)
        val denied = assertIs<TranslationResult.Failure>(parseDoubaoTranslation(
            """{"message":"[resource_id=volc.speech.mt] requested resource not granted"}""", status = 500
        ))
        assertEquals(TranslationFailureReason.DOUBAO_MT_NOT_GRANTED, denied.reason)
        assertFalse(denied.retryable)
        for (locale in listOf(LocaleStringsEn, LocaleStringsJa, LocaleStringsZhHans, LocaleStringsZhHant)) {
            assertTrue("volc.speech.mt" in locale.translationFailureMessage(denied))
        }
        assertIs<TranslationResult.Failure>(parseDoubaoTranslation("""{"code":20000000,"data":{}}"""))
        assertIs<TranslationResult.Failure>(parseDoubaoTranslation("not json"))
    }
}
