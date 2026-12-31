package com.vrcmc.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Regression tests for always interpretation with synced voice input: the composer draft
 * is the user's own text and must keep auto-sending even while the managed voice capture
 * is recording.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class ChatPageAlwaysInterpretationVoiceTest {
    @Test
    fun speechEndsOnRealSilenceAndResumingUpdatesThePreviousMessage() = runSkikoComposeUiTest {
        withStoredSettingsRestored {
            val state = doubaoChatState().apply {
                updateAlwaysInterpretationEnabled(true)
                updateAlwaysInterpretationDelayMillis(10_000)
                updateAlwaysInterpretationMergeMessages(true)
                toggleAlwaysInterpretationActive()
            }
            val recorder = FakeAudioRecorder()
            var streams = 0
            showChatPage(state, recorder) { _, _, frames, partial ->
                val phrase = listOf("前半句", "后半句", "新话题")[streams++]
                partial(phrase)
                for (frame in frames) Unit
                VoiceTranscriptionResult.Success(phrase)
            }
            settleFrames()
            runOnUiThread {
                recorder.emitSpeech()
                recorder.emitSilence(11)
            }
            settleFrames()
            onNode(hasSetTextAction()).assertTextEquals("前半句")
            runOnUiThread {
                assertEquals(0, state.messages.size)
                recorder.emitSilence(1) // 360 ms of real silence, independent of keyboard delay
            }
            settleFrames()
            runOnUiThread {
                assertEquals(listOf("前半句"), state.messages.map { it.text })
                recorder.emitSilence(18)
                recorder.emitSpeech()
            }
            settleFrames()
            // The continuation lasts longer than the old two-second send-time window.
            repeat(9) {
                runOnUiThread { recorder.emitSpeech() }
                waitForIdle()
            }
            runOnUiThread { recorder.emitSilence() }
            settleFrames()
            runOnUiThread {
                assertEquals(listOf("前半句后半句"), state.messages.map { it.text })
                recorder.emitSilence(75)
                recorder.emitSpeech()
                recorder.emitSilence()
            }
            settleFrames()
            runOnUiThread {
                assertEquals(listOf("前半句后半句", "新话题"), state.messages.map { it.text })
                assertEquals("", state.chatDraft)
                assertEquals(1, recorder.starts)
            }
        }
    }

    @Test
    fun alwaysModeDoesNotSendPreviewsEvenAfterTheTypingDelay() = runSkikoComposeUiTest {
        withStoredSettingsRestored {
            val state = doubaoChatState().apply {
                updateAlwaysInterpretationEnabled(true)
                updateAlwaysInterpretationDelayMillis(500)
                toggleAlwaysInterpretationActive()
            }
            val recorder = FakeAudioRecorder()
            showChatPage(state, recorder) { _, _, frames, partial ->
                partial("almost")
                for (frame in frames) Unit
                VoiceTranscriptionResult.Success("finished")
            }
            settleFrames()
            runOnUiThread { recorder.emitSpeech() }
            settleFrames()
            onNode(hasSetTextAction()).assertTextEquals("almost")
            runOnUiThread {
                assertEquals("", state.chatDraft)
                assertEquals(0, state.messages.size)
                recorder.emitSilence(17)
            }
            settleFrames()
            onNode(hasSetTextAction()).assert(
                SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
            )
            runOnUiThread {
                assertEquals(listOf("finished"), state.messages.map { it.text })
                assertEquals(1, recorder.starts)
            }
        }
    }

    @Test
    fun vrchatMuteDispatchesConfirmedSpeechAcrossPausesOnce() = runSkikoComposeUiTest {
        withStoredSettingsRestored {
            val state = doubaoChatState().apply {
                updateSimultaneousInterpretationEnabled(true)
                handleVrchatMuteSelf(false)
            }
            val recorder = FakeAudioRecorder()
            var count = 0
            showChatPage(state, recorder) { _, _, frames, partial ->
                partial("…")
                for (frame in frames) Unit
                VoiceTranscriptionResult.Success("phrase${++count}")
            }
            settleFrames()
            runOnUiThread {
                recorder.emitSpeech()
                recorder.emitSilence()
                recorder.emitSpeech()
            }
            settleFrames()
            onNode(hasSetTextAction()).assertTextEquals("phrase1 …")
            runOnUiThread {
                assertEquals(0, state.messages.size)
                state.handleVrchatMuteSelf(true)
            }
            settleFrames()
            runOnUiThread {
                assertEquals(listOf("phrase1 phrase2"), state.messages.map { it.text })
                assertEquals("", state.chatDraft)
            }
        }
    }

    private fun doubaoChatState() = AppState().apply {
        devices.clear()
        messages.clear()
        devices.add(Device("127.0.0.1", receivePort = 59132))
        activeAddress = "127.0.0.1"
        translate = false
        updateHotwordDictionary(HotwordDictionary())
        updateVoiceInputConfig {
            VoiceInputConfig(enabled = true, provider = VoiceInputProvider.DOUBAO, doubaoApiKey = "test")
        }
        updateInterpretationVoiceInputEnabled(true)
    }

    @Test
    fun doubaoPreviewRevisesInsideInputAndKeepsTypedText() = runSkikoComposeUiTest {
        withStoredSettingsRestored {
            val state = doubaoChatState()
            val recorder = FakeAudioRecorder()
            var revise: ((String) -> Unit)? = null
            showChatPage(state, recorder) { _, _, frames, partial ->
                revise = partial
                partial("你号")
                for (frame in frames) Unit
                VoiceTranscriptionResult.Success("你好！")
            }
            settleFrames()
            onNodeWithContentDescription(LocaleStringsEn.startVoiceInput).performClick()
            settleFrames()
            runOnUiThread { recorder.emitSpeech() }
            settleFrames()
            val field = onNode(hasSetTextAction())
            field.assertTextEquals("你号")
            field.performTextInput("draft")
            runOnUiThread { checkNotNull(revise)("你好") }
            settleFrames()
            field.assertTextEquals("draft 你好")
            runOnUiThread { assertEquals("draft", state.chatDraft) }
            onNodeWithContentDescription(LocaleStringsEn.stopVoiceInput).performClick()
            settleFrames()
            field.assertTextEquals("draft 你好！")
            runOnUiThread { assertEquals("draft 你好！", state.chatDraft) }
        }
    }

    @Test
    fun typedDraftAutoSendsWhileSyncedVoiceInputIsRecording() = runSkikoComposeUiTest {
        withStoredSettingsRestored {
            val state = AppState().apply {
                devices.clear()
                messages.clear()
                devices.add(Device("127.0.0.1"))
                activeAddress = "127.0.0.1"
                translate = false
                updateHotwordDictionary(HotwordDictionary())
                updateVoiceInputConfig {
                    it.copy(
                        enabled = true,
                        provider = VoiceInputProvider.QWEN,
                        apiKey = "test-key",
                        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
                        model = "fun-asr",
                    )
                }
                updateInterpretationVoiceInputEnabled(true)
                updateAlwaysInterpretationEnabled(true)
                updateAlwaysInterpretationDelayMillis(500)
                toggleAlwaysInterpretationActive()
            }
            val recorder = FakeAudioRecorder()
            showChatPage(state, recorder)

            // The synced voice input starts a continuous managed capture.
            settleFrames()
            assertEquals(1, recorder.starts)
            assertEquals(0, recorder.lastMaxDurationSeconds)

            runOnUiThread { state.chatDraft = "typed while listening" }
            waitForIdle()
            mainClock.advanceTimeBy(700)
            waitForIdle()

            runOnUiThread {
                assertEquals("", state.chatDraft)
                val message = state.messages.singleOrNull()
                assertEquals(MessageRole.USER, message?.role)
                assertEquals("typed while listening", message?.text)
            }
        }
    }

    private fun SkikoComposeUiTest.showChatPage(
        state: AppState,
        recorder: FakeAudioRecorder,
        recognize: DoubaoRecognizer = { _, _, _, _ -> error("unexpected ASR") },
    ) {
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalWindowInfo provides object : WindowInfo {
                override val isWindowFocused = true
            }) {
                MaterialTheme {
                    ChatPage(
                        state = state,
                        strings = LocaleStringsEn,
                        audioRecorderFactory = { recorder },
                        doubaoRecognizer = recognize,
                    )
                }
            }
        }
    }

    private fun SkikoComposeUiTest.settleFrames() {
        mainClock.advanceTimeBy(1600)
        waitForIdle()
    }

    private class FakeAudioRecorder : AudioRecorder {
        private var onStopped: (() -> Unit)? = null
        private var emit: ((ByteArray) -> Unit)? = null
        fun emitSpeech() {
            checkNotNull(emit)(ByteArray(960 * 10) { if (it % 4 == 1) 60 else 0 })
        }
        fun emitSilence(frames: Int = 15) {
            checkNotNull(emit)(ByteArray(960 * frames))
        }
        var starts = 0
            private set
        var lastMaxDurationSeconds = -1
            private set

        override fun start(
            sampleRate: Int,
            maxDurationSeconds: Int,
            microphoneId: String,
            onPcmData: (ByteArray) -> Unit,
            onStopped: () -> Unit,
            onError: (String) -> Unit,
        ) {
            starts++
            this.onStopped = onStopped
            emit = onPcmData
            lastMaxDurationSeconds = maxDurationSeconds
        }

        override fun stop() {
            val callback = onStopped
            onStopped = null
            callback?.invoke()
        }

        override fun release() = Unit
    }

    /**
     * The test drives AppState through its setters, which persist to the real user
     * storage. Snapshot everything that may be touched and restore it afterwards.
     */
    private fun withStoredSettingsRestored(block: () -> Unit) {
        val translationSettings = loadStoredTranslationSettings()
        val translationSecrets = loadStoredTranslationSecrets()
        val hotwords = loadStoredHotwordDictionary()
        val chatHistory = loadStoredChatHistory()
        val errorLogs = loadStoredErrorLogs()
        val alwaysEnabled = loadStoredAlwaysInterpretationEnabled()
        val alwaysDelay = loadStoredAlwaysInterpretationDelayMillis()
        val simultaneousEnabled = loadStoredSimultaneousInterpretationEnabled()
        try {
            block()
        } finally {
            saveStoredTranslationSettings(translationSettings)
            saveStoredTranslationSecrets(translationSecrets)
            saveStoredHotwordDictionary(hotwords)
            saveStoredChatHistory(chatHistory)
            saveStoredErrorLogs(errorLogs)
            saveStoredAlwaysInterpretationEnabled(alwaysEnabled)
            saveStoredAlwaysInterpretationDelayMillis(alwaysDelay)
            saveStoredSimultaneousInterpretationEnabled(simultaneousEnabled)
        }
    }
}
