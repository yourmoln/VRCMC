package com.vrcmc.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface LiveOscAction

private data class LiveOriginalUpdate(
    val device: Device,
    val text: String,
    val requiresTranslationIdle: Boolean = false,
) : LiveOscAction

private data class LiveOscBarrier(val completed: CompletableDeferred<Unit>) : LiveOscAction

private data class TypingOscUpdate(val device: Device, val typing: Boolean)

private const val alwaysInterpretationMergeWindowMillis = 2_000L

private data class AlwaysInterpretationBatch(
    val userMessage: ChatMessage,
    val sentAtMillis: Long,
    val deviceAddress: String,
    val phrase: VoicePhrase?,
)

private fun mergeAlwaysInterpretationMessages(previous: String, next: String): String =
    listOf(previous.trim(), next.trim()).filter(String::isNotBlank).joinToString(" ")

private data class ManagedVoiceChunk(
    val generation: Int,
    val config: VoiceInputConfig,
    val chunk: VoiceAudioChunk,
    val recognizedText: String? = null,
)

private data class VoiceSpeechUpdate(
    val generation: Int,
    val sequence: Long,
    val speaking: Boolean,
)

/**
 * Tracks spoken segments whose message has not been dispatched yet. Recognition and
 * translation run after the voice goes quiet, so the VRChat typing status must stay on
 * until the message is actually sent instead of ending with the speech.
 */
internal class VoiceTypingHold {
    private var pendingSegments by mutableIntStateOf(0)

    val active: Boolean
        get() = pendingSegments > 0

    fun onSpeechEnded() {
        pendingSegments++
    }

    /** Releases one segment once its message was dispatched or nothing could be sent. */
    fun onDispatchFinished() {
        pendingSegments = (pendingSegments - 1).coerceAtLeast(0)
    }

    fun reset() {
        pendingSegments = 0
    }

    fun typingActive(
        showTypingStatus: Boolean,
        voiceRecording: Boolean,
        voiceSpeaking: Boolean,
    ): Boolean = showTypingStatus && voiceRecording && (voiceSpeaking || active)
}

@Composable
fun ChatPage(
    state: AppState,
    strings: LocaleStrings,
    onReadAloud: (String, ReadAloudConfig) -> Unit = { _, _ -> },
    visible: Boolean = true,
    animationsEnabled: Boolean = true,
    // Overridable so tests never open a real audio device.
    audioRecorderFactory: () -> AudioRecorder = ::createAudioRecorder,
    doubaoRecognizer: DoubaoRecognizer = ::transcribeDoubao,
) {
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var retryAttempt by remember { mutableIntStateOf(0) }
    var retryLimit by remember { mutableIntStateOf(0) }
    var activeTranslationJob by remember { mutableStateOf<Job?>(null) }
    var activeLoadingMessages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var translationGeneration by remember { mutableIntStateOf(0) }
    var voiceRecording by remember { mutableStateOf(false) }
    var voiceSpeaking by remember { mutableStateOf(false) }
    var voiceTranscribing by remember { mutableStateOf(false) }
    var voiceGeneration by remember { mutableIntStateOf(0) }
    var voiceBaseDraft by remember { mutableStateOf("") }
    var voiceRequestConfig by remember { mutableStateOf<VoiceInputConfig?>(null) }
    var activeVoiceRequestJob by remember { mutableStateOf<Job?>(null) }
    var voicePreview by remember { mutableStateOf("") }
    var managedVoiceCapture by remember { mutableStateOf(false) }
    var livePreviewReady by remember { mutableStateOf(false) }
    var pendingSimultaneousVoiceSend by remember { mutableStateOf(false) }
    var pendingManagedSendText by remember { mutableStateOf<String?>(null) }
    var managedVoiceRestartToken by remember { mutableIntStateOf(0) }
    var lastAlwaysInterpretationBatch by remember {
        mutableStateOf<AlwaysInterpretationBatch?>(null)
    }
    var lastVoiceTypingStatus by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val voiceTypingHold = remember { VoiceTypingHold() }
    val streamingMerger = remember { StreamingTextMerger() }
    val audioRecorder = remember { audioRecorderFactory() }
    val localSpeechStatusFlow = remember(state.voiceInputConfig.localSpeechModel) {
        localSpeechRecognizer.status(state.voiceInputConfig.localSpeechModel)
    }
    val localSpeechStatus by localSpeechStatusFlow.collectAsState()
    val voiceServiceReady = state.voiceInputConfig.enabled && state.voiceInputConfig.hasServiceConfiguration() &&
        (state.voiceInputConfig.provider != VoiceInputProvider.LOCAL_MODEL || localSpeechStatus == LocalSpeechModelStatus.Ready)
    val scope = rememberCoroutineScope()
    val blockedSnackbar = remember { SnackbarHostState() }
    var blockedNotificationJob by remember { mutableStateOf<Job?>(null) }
    val messages = state.messages.toList()
    val active = state.activeDevice()
    val maxInputCharacters =
        if (state.disableDynamicInputLimit) maxChatboxCharacters
        else chatboxInputCharacterLimit(state.translate, state.languages.size)
    val now = currentTimeMillis()
    val clipboard = LocalClipboard.current
    val liveOriginalUpdates = remember { Channel<LiveOscAction>(Channel.UNLIMITED) }
    val typingUpdates = remember { Channel<TypingOscUpdate>(Channel.CONFLATED) }
    val voiceSpeechUpdates = remember { Channel<VoiceSpeechUpdate>(Channel.UNLIMITED) }
    val managedVoiceChunks = remember { Channel<ManagedVoiceChunk>(Channel.UNLIMITED) }
    val timestampVisibility = chatTimestampVisibility(messages.map(ChatMessage::timestamp))
    LaunchedEffect(maxInputCharacters) {
        if (state.chatDraft.length > maxInputCharacters) {
            state.chatDraft = state.chatDraft.take(maxInputCharacters)
        }
    }
    KeepScreenAwake(
        state.interpretationKeepScreenOn &&
            (state.isSimultaneousInterpretationActive || state.isAlwaysInterpretationActive ||
                voiceRecording || voiceTranscribing)
    )

    DisposableEffect(audioRecorder) {
        onDispose {
            activeVoiceRequestJob?.cancel()
            voiceSpeechUpdates.close()
            managedVoiceChunks.close()
            audioRecorder.release()
        }
    }

    LaunchedEffect(voiceServiceReady, state.voiceInputConfig.provider) {
        if (voiceServiceReady && state.voiceInputConfig.provider == VoiceInputProvider.DOUBAO) {
            prepareDoubaoClient()
        }
    }

    LaunchedEffect(state.voiceInputConfig) {
        val current = state.voiceInputConfig
        val previous = voiceRequestConfig
        val captureChanged = previous != null && previous != current && (
            previous.provider == VoiceInputProvider.DOUBAO ||
                previous.vadMinRms != current.vadMinRms
            )
        if (!current.enabled || captureChanged || (previous != null && previous.provider != current.provider)) {
            voiceGeneration++
            activeVoiceRequestJob?.cancel()
            voiceRequestConfig = null
            voicePreview = ""
            audioRecorder.stop()
            voiceRecording = false
            voiceTranscribing = false
            voiceSpeaking = false
            voiceTypingHold.reset()
            if (captureChanged && managedVoiceCapture && voiceServiceReady) managedVoiceRestartToken++
        }
    }

    fun applyVoiceText(text: String) {
        state.chatDraft =
            listOf(voiceBaseDraft, text).filter(String::isNotBlank).joinToString(" ")
                .take(maxInputCharacters)
    }

    fun submitFinalRecognition(wav: ByteArray) {
        val config = voiceRequestConfig ?: return
        val generation = voiceGeneration
        activeVoiceRequestJob?.cancel()
        voicePreview = ""
        voiceTranscribing = true
        activeVoiceRequestJob = scope.launch {
            try {
                when (val result = transcribeVoiceAudio(config, wav, state::addErrorLog)) {
                    is VoiceTranscriptionResult.Success ->
                        if (generation == voiceGeneration) {
                            val finalText = streamingMerger.ingestFinal(result.text)
                            val dispatchedByManagedVoice =
                                pendingSimultaneousVoiceSend ||
                                    (managedVoiceCapture && state.isAlwaysInterpretationActive)
                            // Managed voice results are dispatched directly and must not
                            // overwrite the composer draft, which is reserved for text
                            // the user typed.
                            if (!dispatchedByManagedVoice) applyVoiceText(finalText)
                            error = null
                            if (pendingSimultaneousVoiceSend) {
                                pendingSimultaneousVoiceSend = false
                                pendingManagedSendText = finalText
                            } else if (managedVoiceCapture && state.isAlwaysInterpretationActive) {
                                pendingManagedSendText = finalText
                            }
                        }
                    is VoiceTranscriptionResult.Failure ->
                        if (generation == voiceGeneration) {
                            error = strings.voiceTranscriptionFailureMessage(result)
                            if (
                                managedVoiceCapture &&
                                    (state.isAlwaysInterpretationActive ||
                                        state.isSimultaneousInterpretationActive)
                            ) {
                                managedVoiceRestartToken++
                            }
                        }
                }
            } finally {
                if (generation == voiceGeneration) voiceTranscribing = false
                activeVoiceRequestJob = null
            }
        }
    }

    fun startDoubaoInput(generation: Int, config: VoiceInputConfig, managed: Boolean, continuous: Boolean) {
        var sequence = 0L
        val capture = DoubaoCapture(
            config = config,
            continuous = managed,
            alwaysInterpretation = continuous,
            onSpeechState = { speaking ->
                voiceSpeechUpdates.trySend(VoiceSpeechUpdate(generation, ++sequence, speaking))
            },
            onAutoStop = audioRecorder::stop,
            onNoSpeech = {
                if (continuous) scope.launch {
                    if (generation == voiceGeneration) voiceTypingHold.onDispatchFinished()
                }
            },
            onBacklog = {
                scope.launch { if (generation == voiceGeneration) error = strings.systemAudioTooSlow }
            },
        )
        activeVoiceRequestJob = scope.launch {
            // A VRChat-controlled mic can stay open across pauses. Keep its confirmed
            // phrases in the preview until mute, independent of the editable draft.
            var confirmed = ""
            fun combined(text: String) = listOf(confirmed, text).filter(String::isNotBlank).joinToString(" ")
            try {
                capture.recognize(
                    keywords = { config.doubao.keywords(state.hotwordDictionary) },
                    onPartial = { text ->
                        if (generation == voiceGeneration) voicePreview = combined(text)
                    },
                    onResult = { result, phrase ->
                        if (generation == voiceGeneration) {
                            when (result) {
                                is VoiceTranscriptionResult.Success -> {
                                    error = null
                                    if (continuous) {
                                        managedVoiceChunks.trySend(ManagedVoiceChunk(
                                            generation, config, VoiceAudioChunk(null, 0, isFinal = true, phrase = phrase), result.text,
                                        ))
                                    } else confirmed = combined(result.text)
                                }
                                is VoiceTranscriptionResult.Failure -> {
                                    error = strings.voiceTranscriptionFailureMessage(result)
                                    if (continuous) voiceTypingHold.onDispatchFinished()
                                }
                            }
                            voicePreview = confirmed
                        }
                    },
                    recognize = doubaoRecognizer,
                )
                if (generation != voiceGeneration || continuous) return@launch
                if (confirmed.isEmpty()) {
                    if (!managed && error == null) {
                        error = strings.voiceTranscriptionFailureMessage(
                            VoiceTranscriptionResult.Failure(reason = VoiceTranscriptionFailureReason.NO_AUDIO)
                        )
                    }
                } else if (!managed) {
                    state.chatDraft = listOf(state.chatDraft.trimEnd(), confirmed)
                        .filter(String::isNotBlank).joinToString(" ").take(maxInputCharacters)
                } else if (pendingSimultaneousVoiceSend || state.simultaneousFinalPending) {
                    pendingManagedSendText = confirmed
                }
                pendingSimultaneousVoiceSend = false
            } finally {
                if (generation == voiceGeneration) {
                    voicePreview = ""
                    voiceTranscribing = false
                    voiceRecording = false
                    voiceSpeaking = false
                    if (managed && (state.isAlwaysInterpretationActive || state.isSimultaneousInterpretationActive)) {
                        managedVoiceRestartToken++
                    }
                }
            }
        }
        audioRecorder.start(
            sampleRate = capture.voice.sampleRate,
            maxDurationSeconds = if (managed) 0 else capture.voice.maxSegmentSeconds + 30,
            microphoneId = config.microphoneId,
            onPcmData = capture::accept,
            onStopped = {
                scope.launch {
                    if (generation == voiceGeneration) {
                        voiceRecording = false
                        voiceSpeaking = false
                        voiceTranscribing = true
                    }
                    capture.finish()
                }
            },
            onError = { message ->
                scope.launch {
                    if (generation == voiceGeneration) {
                        voiceGeneration++
                        activeVoiceRequestJob?.cancel()
                        voicePreview = ""
                        voiceRecording = false
                        voiceTranscribing = false
                        voiceSpeaking = false
                        voiceTypingHold.reset()
                        error = message
                    }
                }
            },
        )
    }

    fun startVoiceInput(stopOnSilence: Boolean = true, managed: Boolean = false) {
        val config = state.voiceInputConfig
        val continuous = managed && state.isAlwaysInterpretationActive
        val readinessFailure = voiceInputReadinessFailure(config)
        if (readinessFailure != null) {
            error = strings.voiceTranscriptionFailureMessage(readinessFailure)
            return
        }
        val generation = ++voiceGeneration
        activeVoiceRequestJob?.cancel()
        voicePreview = ""
        voiceBaseDraft = state.chatDraft.trimEnd()
        voiceRequestConfig = config
        managedVoiceCapture = managed
        streamingMerger.reset()
        error = null
        voiceRecording = true
        voiceSpeaking = false
        voiceTranscribing = false
        voiceTypingHold.reset()
        if (config.provider == VoiceInputProvider.DOUBAO) {
            pendingSimultaneousVoiceSend = false
            startDoubaoInput(generation, config, managed, continuous)
            return
        }
        var speechSequence = 0L
        lateinit var processor: VoiceCaptureProcessor
        processor =
            VoiceCaptureProcessor(
                config = config,
                alwaysInterpretation = continuous,
                onSpeechState = { speaking ->
                    voiceSpeechUpdates.trySend(
                        VoiceSpeechUpdate(generation, ++speechSequence, speaking),
                    )
                },
                onPartial = {},
                onFinal = { wav ->
                    if (!continuous) scope.launch {
                        if (generation == voiceGeneration) {
                            voiceRecording = false
                            voiceSpeaking = false
                            submitFinalRecognition(wav)
                        }
                    }
                },
                onNoSpeech = {
                    if (continuous) {
                        // A segment below the speech threshold produces no message.
                        scope.launch {
                            if (generation == voiceGeneration) voiceTypingHold.onDispatchFinished()
                        }
                    } else scope.launch {
                        if (generation == voiceGeneration) {
                            voiceRecording = false
                            voiceSpeaking = false
                            voiceTranscribing = false
                            if (
                                managedVoiceCapture &&
                                    (state.isAlwaysInterpretationActive ||
                                        state.isSimultaneousInterpretationActive)
                            ) {
                                error = null
                                managedVoiceRestartToken++
                            }
                            error = strings.voiceTranscriptionFailureMessage(
                                VoiceTranscriptionResult.Failure(reason = VoiceTranscriptionFailureReason.NO_AUDIO)
                            )
                        }
                    }
                },
                onAutoStop = { if (!continuous) audioRecorder.stop() },
                stopOnSilence = stopOnSilence,
                continuous = continuous,
                // Fun-ASR is an asynchronous file-transcription model; it has no partial
                // response API, so submit one request only after the utterance is complete.
                emitPartials = false,
                onChunk = if (continuous) {
                    { chunk -> managedVoiceChunks.trySend(ManagedVoiceChunk(generation, config, chunk)) }
                } else null,
            )
        audioRecorder.start(
            sampleRate = config.sampleRate,
            maxDurationSeconds = if (continuous) 0 else (config.maxSegmentSeconds + 30).coerceAtMost(60),
            microphoneId = config.microphoneId,
            onPcmData = processor::accept,
            onStopped = {
                processor.finish()
                scope.launch {
                    if (generation == voiceGeneration) {
                        voiceRecording = false
                        voiceSpeaking = false
                        if (continuous && managedVoiceCapture && state.isAlwaysInterpretationActive) {
                            managedVoiceRestartToken++
                        }
                    }
                }
            },
            onError = { message ->
                scope.launch {
                    if (generation != voiceGeneration) return@launch
                    voiceRecording = false
                    voiceTranscribing = false
                    voiceSpeaking = false
                    voiceTypingHold.reset()
                    error = message
                    if (continuous && managedVoiceCapture) {
                        managedVoiceRestartToken++
                    }
                }
            },
        )
    }

    fun toggleVoiceInput() {
        if (voiceRecording) {
            audioRecorder.stop()
            return
        }
        if (requestAudioPermissionIfNeeded(::startVoiceInput)) startVoiceInput()
    }

    fun stopManagedAlwaysCapture() {
        if (!managedVoiceCapture) return
        voiceGeneration++
        activeVoiceRequestJob?.cancel()
        activeVoiceRequestJob = null
        voicePreview = ""
        pendingManagedSendText = null
        while (managedVoiceChunks.tryReceive().isSuccess) { }
        audioRecorder.stop()
        voiceRecording = false
        voiceSpeaking = false
        voiceTranscribing = false
        voiceTypingHold.reset()
        managedVoiceCapture = false
    }

    LaunchedEffect(managedVoiceRestartToken) {
        if (managedVoiceRestartToken == 0) return@LaunchedEffect
        while (voiceRecording || voiceTranscribing) delay(50)
        delay(120)
        if (
            (state.isAlwaysInterpretationActive || state.isSimultaneousInterpretationActive) &&
                state.interpretationVoiceInputEnabled &&
                managedVoiceCapture &&
                !voiceRecording &&
                !voiceTranscribing
        ) {
            startVoiceInput(
                stopOnSilence = !state.isSimultaneousInterpretationActive,
                managed = true,
            )
        }
    }

    LaunchedEffect(state.isSimultaneousInterpretationActive, state.interpretationVoiceInputEnabled, voiceServiceReady, state.voiceInputConfig.provider) {
        if (state.isSimultaneousInterpretationActive && state.interpretationVoiceInputEnabled && voiceServiceReady) {
            if (!voiceRecording && !voiceTranscribing) {
                if (requestAudioPermissionIfNeeded { startVoiceInput(stopOnSilence = false, managed = true) }) {
                    startVoiceInput(stopOnSilence = false, managed = true)
                }
            }
        } else if (managedVoiceCapture && voiceRecording && !state.isAlwaysInterpretationActive) {
            audioRecorder.stop()
        }
    }

    LaunchedEffect(state.isAlwaysInterpretationActive, state.interpretationVoiceInputEnabled, voiceServiceReady, state.voiceInputConfig.provider) {
        if (
            state.isAlwaysInterpretationActive &&
                state.interpretationVoiceInputEnabled &&
                voiceServiceReady &&
                !voiceRecording &&
                !voiceTranscribing
        ) {
            if (requestAudioPermissionIfNeeded { startVoiceInput(stopOnSilence = true, managed = true) }) {
                startVoiceInput(stopOnSilence = true, managed = true)
            }
        } else if (managedVoiceCapture && voiceRecording && !state.isSimultaneousInterpretationActive) {
            audioRecorder.stop()
        }
    }

    LaunchedEffect(state.isAlwaysInterpretationActive) {
        if (!state.isAlwaysInterpretationActive) {
            lastAlwaysInterpretationBatch = null
            voiceTypingHold.reset()
        }
    }

    LaunchedEffect(voiceSpeechUpdates) {
        var latestGeneration = -1
        var latestSequence = -1L
        for (update in voiceSpeechUpdates) {
            if (update.generation != voiceGeneration) continue
            if (update.generation != latestGeneration) {
                latestGeneration = update.generation
                latestSequence = -1L
            }
            if (update.sequence <= latestSequence) continue
            latestSequence = update.sequence
            voiceSpeaking = update.speaking
            if (
                !update.speaking &&
                    voiceRecording &&
                    managedVoiceCapture &&
                    state.isAlwaysInterpretationActive
            ) {
                // Keep the typing status on while recognition and sending run.
                voiceTypingHold.onSpeechEnded()
            }
        }
    }

    LaunchedEffect(state.showTypingStatus, voiceRecording, voiceSpeaking, voiceTypingHold.active, active) {
        val target = active ?: return@LaunchedEffect
        val typing =
            voiceTypingHold.typingActive(
                showTypingStatus = state.showTypingStatus,
                voiceRecording = voiceRecording,
                voiceSpeaking = voiceSpeaking,
            )
        val status = target.address to typing
        if (lastVoiceTypingStatus == status) return@LaunchedEffect
        val hadPreviousStatus = lastVoiceTypingStatus != null
        lastVoiceTypingStatus = status
        if (hadPreviousStatus) typingUpdates.trySend(TypingOscUpdate(target, typing))
    }

    fun removeLoadingMessages(messages: List<ChatMessage>) {
        messages.forEach { message ->
            val index = state.messages.indexOfFirst { it === message }
            if (index >= 0) state.removeMessageAt(index)
        }
    }

    fun cancelActiveTranslation() {
        if (activeTranslationJob == null) return
        translationGeneration++
        activeTranslationJob?.cancel()
        activeTranslationJob = null
        removeLoadingMessages(activeLoadingMessages)
        activeLoadingMessages = emptyList()
        retryAttempt = 0
        retryLimit = 0
        sending = false
    }

    suspend fun sendOutput(target: Device, text: String, live: Boolean = false): Boolean {
        if (!live && text.isNotBlank()) state.recordNonLiveChatboxSend()
        val result = sendChatboxOutput(target, text)
        when (result) {
            ChatboxSendResult.SENT_OVER_LIMIT -> error = strings.messageTooLong
            ChatboxSendResult.FAILED -> error = strings.sendFailed
            ChatboxSendResult.SENT, ChatboxSendResult.EMPTY ->
                if (error == strings.messageTooLong) error = null
        }
        return result == ChatboxSendResult.SENT || result == ChatboxSendResult.SENT_OVER_LIMIT
    }

    fun sendMessage(
        rawText: String,
        clearDraft: Boolean,
        automaticAlwaysInterpretation: Boolean = false,
        voicePhrase: VoicePhrase? = null,
    ): Job? {
        val incomingOriginal = state.hotwordDictionary.process(rawText)
        if (incomingOriginal == null) {
            if (clearDraft) state.chatDraft = ""
            error = null
            if (blockedNotificationJob?.isActive != true) {
                blockedNotificationJob = scope.launch { blockedSnackbar.showSnackbar(strings.sentenceBlocked) }
            }
            return null
        }
        val target = state.activeDevice() ?: return null
        cancelActiveTranslation()
        if (incomingOriginal.isBlank()) {
            if (clearDraft) state.chatDraft = ""
            error = null
            return null
        }
        if (!automaticAlwaysInterpretation) lastAlwaysInterpretationBatch = null
        val sendTimestamp = currentTimeMillis()
        val previousBatch = lastAlwaysInterpretationBatch
        val previousIndex =
            previousBatch?.let { batch ->
                state.messages.indexOfFirst { it === batch.userMessage }
            } ?: -1
        val mergePrevious =
            automaticAlwaysInterpretation &&
                state.isAlwaysInterpretationActive &&
                state.alwaysInterpretationMergeMessages &&
                previousBatch != null &&
                previousBatch.deviceAddress == target.address &&
                previousBatch.phrase === voicePhrase &&
                (voicePhrase != null || sendTimestamp - previousBatch.sentAtMillis in 0 until alwaysInterpretationMergeWindowMillis) &&
                previousIndex >= 0
        val original =
            if (mergePrevious) {
                val previous = previousBatch!!.userMessage.text
                if (voicePhrase != null) mergeSentenceChunk(previous, incomingOriginal, hasOverlap = false)
                else mergeAlwaysInterpretationMessages(previous, incomingOriginal)
            } else incomingOriginal
        val shouldTranslate = state.translate && !shouldSkipTranslation(original)
        if (shouldTranslate && !state.isTranslationApiConfigured) {
            error = strings.apiNotConfiguredTranslation
            return null
        }
        val userMessage = ChatMessage(original, MessageRole.USER, timestamp = sendTimestamp)
        if (mergePrevious) {
            while (
                previousIndex + 1 < state.messages.size &&
                    state.messages[previousIndex + 1].role == MessageRole.ASSISTANT
            ) {
                state.removeMessageAt(previousIndex + 1)
            }
            state.replaceMessage(previousIndex, userMessage)
        } else {
            state.addMessage(userMessage)
        }
        if (automaticAlwaysInterpretation && state.isAlwaysInterpretationActive) {
            lastAlwaysInterpretationBatch =
                AlwaysInterpretationBatch(userMessage, sendTimestamp, target.address, voicePhrase)
        }
        val targetLanguages = state.languages.toList()
        val outputOrder = state.outputOrder.toList()
        val lineBreakOutput = state.lineBreakOutput
        val showOriginalText = state.showOriginalText
        val sendOriginalBeforeTranslation = state.sendOriginalBeforeTranslation
        val readAloudConfig = state.readAloudConfig
        val displayLanguages = outputOrder.filter { it in targetLanguages }
        val translatingText = "$original\n(Translating...)"
        sending = true
        retryAttempt = 0
        retryLimit = state.providerConfig.totalRetryCount(state.provider)
        error = null
        if (clearDraft) state.chatDraft = ""
        val loadingMessages =
            if (shouldTranslate) {
                displayLanguages
                    .map { language ->
                        ChatMessage(
                                "",
                                MessageRole.ASSISTANT,
                                isLoading = true,
                                language = language,
                            )
                            .also(state::addMessage)
                    }
                    .also { activeLoadingMessages = it }
            } else emptyList()
        val provider = state.provider
        val providerConfig = state.providerConfig
        val showTypingStatus = state.showTypingStatus
        val requestGeneration = ++translationGeneration
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    // Voice segments keep the typing status on until the send finishes.
                    if (showTypingStatus && !voiceSpeaking && !voiceTypingHold.active) {
                        sendChatboxTypingOsc(target.address, false, target.receivePort)
                    }
                    if (shouldTranslate && sendOriginalBeforeTranslation) {
                        sendOutput(target, translatingText)
                    }
                    val translations =
                        if (shouldTranslate)
                            coroutineScope {
                                targetLanguages
                                    .map { language ->
                                        async {
                                            language to
                                                translateText(
                                                    provider = provider,
                                                    config = providerConfig,
                                                    targetLanguage = language,
                                                    text = original,
                                                    onRetry = { attempt ->
                                                        retryAttempt = maxOf(retryAttempt, attempt)
                                                    },
                                                    onApiFailure = state::addErrorLog,
                                                )
                                        }
                                    }
                                    .awaitAll()
                            }
                        else emptyList()
                    val failure =
                        translations.firstNotNullOfOrNull { (_, result) ->
                            result as? TranslationResult.Failure
                        }
                    if (failure != null) {
                        removeLoadingMessages(loadingMessages)
                        error = strings.translationFailureMessage(failure)
                        return@launch
                    }
                    val successful =
                        translations
                            .mapNotNull { (language, result) ->
                                (result as? TranslationResult.Success)
                                    ?.text
                                    ?.let { language to it }
                            }
                            .toMap()
                    loadingMessages.forEach { loadingMessage ->
                        val loadingIndex = state.messages.indexOfFirst { it === loadingMessage }
                        if (loadingIndex >= 0) {
                            val language = loadingMessage.language ?: return@forEach
                            val translatedText = successful[language]
                            if (translatedText.isNullOrBlank()) state.removeMessageAt(loadingIndex)
                            else
                                state.replaceMessage(
                                    loadingIndex,
                                    ChatMessage(
                                        translatedText,
                                        MessageRole.ASSISTANT,
                                        timestamp = loadingMessage.timestamp,
                                        language = language,
                                    ),
                                )
                        }
                    }
                    val outgoing =
                        buildTranslationOutput(
                            original,
                            successful,
                            outputOrder,
                            lineBreakOutput,
                            showOriginalText,
                        )
                    if (sendOutput(target, outgoing) && readAloudConfig.enabled) {
                        onReadAloud(
                            readAloudText(readAloudConfig.source, original, successful, outputOrder, outgoing),
                            readAloudConfig,
                        )
                    }
                } finally {
                    if (translationGeneration == requestGeneration) {
                        activeTranslationJob = null
                        activeLoadingMessages = emptyList()
                        retryAttempt = 0
                        retryLimit = 0
                        sending = false
                    }
                }
            }
        activeTranslationJob = job
        job.start()
        return job
    }

    LaunchedEffect(managedVoiceChunks) {
        var generation = -1
        var pendingSpeech = ""
        for (managedChunk in managedVoiceChunks) {
            if (managedChunk.generation != generation) {
                generation = managedChunk.generation
                pendingSpeech = ""
            }
            if (
                managedChunk.generation != voiceGeneration ||
                    !managedVoiceCapture ||
                    !state.isAlwaysInterpretationActive
            ) continue

            val chunk = managedChunk.chunk
            try {
                // A file-length limit or punctuation inside a recognition window
                // must not dispatch half a sentence before the configured pause.
                managedChunk.recognizedText?.let { pendingSpeech = it }
                val wav = chunk.wav
                if (wav != null) {
                    voiceTranscribing = true
                    when (val result = transcribeVoiceAudio(managedChunk.config, wav, state::addErrorLog)) {
                        is VoiceTranscriptionResult.Success ->
                            pendingSpeech = mergeSentenceChunk(pendingSpeech, result.text, chunk.overlapSamples > 0)
                        is VoiceTranscriptionResult.Failure -> {
                            error = strings.voiceTranscriptionFailureMessage(result)
                            pendingSpeech = ""
                        }
                    }
                }
                if (chunk.isFinal) {
                    val text = pendingSpeech
                    pendingSpeech = ""
                    if (
                        text.isNotBlank() &&
                            managedChunk.generation == voiceGeneration &&
                            managedVoiceCapture &&
                            state.isAlwaysInterpretationActive
                    ) {
                        sendMessage(
                            text,
                            // Keep whatever the user typed in the composer untouched.
                            clearDraft = false,
                            automaticAlwaysInterpretation = true,
                            voicePhrase = chunk.phrase,
                        )?.join()
                    }
                }
            } finally {
                if (managedChunk.generation == voiceGeneration) {
                    voiceTranscribing = false
                    if (chunk.isFinal) voiceTypingHold.onDispatchFinished()
                }
            }
        }
    }

    LaunchedEffect(pendingManagedSendText) {
        val text = pendingManagedSendText ?: return@LaunchedEffect
        if (text.isNotBlank()) {
            sendMessage(
                text,
                // Keep whatever the user typed in the composer untouched.
                clearDraft = false,
                automaticAlwaysInterpretation = true,
            )
        }
        if (state.isAlwaysInterpretationActive && managedVoiceCapture) {
            while (voiceRecording || voiceTranscribing) delay(50)
            delay(120)
            if (state.isAlwaysInterpretationActive && managedVoiceCapture && !voiceRecording) {
                startVoiceInput(stopOnSilence = true, managed = true)
            }
        }
        pendingManagedSendText = null
    }

    LaunchedEffect(liveOriginalUpdates) {
        var lastLiveUpdateMillis: Long? = null
        for (action in liveOriginalUpdates) {
            when (action) {
                is LiveOriginalUpdate -> {
                    val cooldown =
                        oscCooldownRemainingMillis(currentTimeMillis(), lastLiveUpdateMillis)
                    if (cooldown > 0) delay(cooldown)
                    var latest = action
                    var barrier: LiveOscBarrier? = null
                    while (true) {
                        when (val next = liveOriginalUpdates.tryReceive().getOrNull()) {
                            null -> break
                            is LiveOriginalUpdate -> latest = next
                            is LiveOscBarrier -> {
                                barrier = next
                                break
                            }
                        }
                    }
                    if (!latest.requiresTranslationIdle || !sending) {
                        val processed = state.hotwordDictionary.replaceKeywords(latest.text)
                        val sent = sendOutput(latest.device, processed, live = true)
                        if (sent) lastLiveUpdateMillis = currentTimeMillis()
                    }
                    barrier?.completed?.complete(Unit)
                }
                is LiveOscBarrier -> action.completed.complete(Unit)
            }
        }
    }

    LaunchedEffect(typingUpdates) {
        var lastTypingUpdateMillis: Long? = null
        for (update in typingUpdates) {
            val cooldown =
                oscCooldownRemainingMillis(currentTimeMillis(), lastTypingUpdateMillis)
            if (cooldown > 0) delay(cooldown)
            var latest = update
            while (true) {
                latest = typingUpdates.tryReceive().getOrNull() ?: break
            }
            if (sendChatboxTypingOsc(latest.device.address, latest.typing, latest.device.receivePort)) {
                lastTypingUpdateMillis = currentTimeMillis()
            } else {
                error = strings.sendFailed
            }
        }
    }

    DisposableEffect(liveOriginalUpdates, typingUpdates) {
        onDispose {
            liveOriginalUpdates.close()
            typingUpdates.close()
        }
    }

    LaunchedEffect(
        state.liveInputPreview,
        state.liveInputPreviewDelaySeconds,
        state.lastNonLiveChatboxSendMillis,
        state.isSimultaneousInterpretationActive,
        sending,
        active,
    ) {
        livePreviewReady = false
        val target = active ?: return@LaunchedEffect
        if (
            !state.liveInputPreview ||
                sending ||
                state.isSimultaneousInterpretationActive
        ) return@LaunchedEffect
        delay(
            liveInputPreviewDelayRemainingMillis(
                currentTimeMillis(),
                state.lastNonLiveChatboxSendMillis,
                state.liveInputPreviewDelaySeconds,
            )
        )
        if (!sending && !state.isSimultaneousInterpretationActive) {
            livePreviewReady = true
            val previewText = state.chatDraft.trim()
            if (previewText.isNotBlank()) {
            liveOriginalUpdates.send(
                LiveOriginalUpdate(target, previewText, requiresTranslationIdle = true)
            )
            }
        }
    }

    LaunchedEffect(
        state.simultaneousFinalPending,
        state.interpretationVoiceInputEnabled,
        state.simultaneousInterpretationSendDelayMillis,
    ) {
        if (state.simultaneousFinalPending) {
            cancelActiveTranslation()
            if (state.interpretationVoiceInputEnabled && managedVoiceCapture) {
                state.consumeSimultaneousFinalRequest()
                pendingSimultaneousVoiceSend = true
                audioRecorder.stop()
                return@LaunchedEffect
            }
            delay(state.simultaneousInterpretationSendDelayMillis.toLong())
            if (
                !state.simultaneousFinalPending ||
                    state.isSimultaneousInterpretationActive ||
                    state.interpretationVoiceInputEnabled
            ) return@LaunchedEffect
            val finalText = state.chatDraft
            val barrier = CompletableDeferred<Unit>()
            liveOriginalUpdates.send(LiveOscBarrier(barrier))
            barrier.await()
            if (finalText.isNotBlank()) sendMessage(finalText, clearDraft = true)
            state.consumeSimultaneousFinalRequest()
        }
    }

    LaunchedEffect(
        state.isAlwaysInterpretationActive,
        state.chatDraft,
        state.alwaysInterpretationDelayMillis,
    ) {
        // The draft holds text typed by the user and must keep auto-sending even while a
        // synced voice input owns the voice pipeline: recognized speech is dispatched
        // through its own channel and never occupies the draft.
        val pendingText = state.chatDraft
        if (state.isAlwaysInterpretationActive && pendingText.isNotBlank()) {
            delay(state.alwaysInterpretationDelayMillis.toLong())
            if (state.isAlwaysInterpretationActive && state.chatDraft == pendingText) {
                sendMessage(
                    pendingText,
                    clearDraft = true,
                    automaticAlwaysInterpretation = true,
                )
            }
        }
    }

    val historyListState = rememberChatHistoryListState(messages)
    if (!visible) return

    val interpreting = state.isSimultaneousInterpretationActive || state.isAlwaysInterpretationActive
    val animationTimeNanos = rememberChatAnimationTime(
        active = animationsEnabled && !state.isAlwaysInterpretationActive &&
            (sending || (state.voiceInputConfig.enabled && voiceTranscribing) ||
                messages.any { it.isLoading })
    )

    Column(Modifier.fillMaxSize().imePadding()) {
        ChatHistoryList(
            messages = messages,
            listState = historyListState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            emptyContent = {
                Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Icon(
                                Icons.Default.ChatBubbleOutline,
                                null,
                                Modifier.padding(14.dp).size(28.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            active?.displayEndpoint() ?: strings.addIp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
        ) { index, message ->
            Column(Modifier.fillMaxWidth()) {
                if (timestampVisibility[index]) {
                    Text(
                        formatChatTime(
                            timestamp = message.timestamp,
                            now = now,
                            yesterdayLabel = strings.yesterday,
                            dayBeforeYesterdayLabel = strings.dayBeforeYesterday,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f),
                        modifier =
                            Modifier.align(Alignment.CenterHorizontally)
                                .padding(bottom = 8.dp),
                    )
                }
                MessageBubble(
                    message = message,
                    strings = strings,
                    retryAttempt = retryAttempt,
                    retryLimit = retryLimit,
                    resendEnabled = active != null && !sending,
                    showJapaneseRomaji = state.showJapaneseRomaji,
                    onCopy = {
                        scope.launch {
                            clipboard.setClipEntry(textClipEntry(message.text))
                        }
                    },
                    onResend = { sendMessage(message.text, clearDraft = false) },
                    animationTimeNanos = animationTimeNanos,
                )
            }
        }

        SnackbarHost(blockedSnackbar)
        ChatComposer(
            input = state.chatDraft,
            voicePreview = voicePreview,
            sending = sending,
            enabled = active != null,
            interpreting = interpreting,
            alwaysInterpretationEnabled = state.alwaysInterpretationEnabled,
            alwaysInterpretationActive = state.isAlwaysInterpretationActive,
            voiceInputEnabled = state.voiceInputConfig.enabled,
            voiceRecording = voiceRecording,
            voiceSpeaking = voiceSpeaking,
            voiceTranscribing = voiceTranscribing,
            maxInputCharacters = maxInputCharacters,
            strings = strings,
            onInputChange = {
                state.chatDraft = it.take(maxInputCharacters)
                error = null
                if (state.showTypingStatus && active != null) {
                    typingUpdates.trySend(TypingOscUpdate(active, state.chatDraft.isNotEmpty()))
                }
                val original = it.trim()
                if (
                    state.isSimultaneousInterpretationActive &&
                        active != null &&
                        original.isNotBlank()
                ) {
                    liveOriginalUpdates.trySend(LiveOriginalUpdate(active, original))
                }
                if (
                    livePreviewReady &&
                        state.liveInputPreview &&
                        !sending &&
                        !state.isSimultaneousInterpretationActive &&
                        active != null
                ) {
                    liveOriginalUpdates.trySend(
                        LiveOriginalUpdate(active, state.chatDraft.trim(), true)
                    )
                }
            },
            onSend = {
                val wasInterpreting = state.isSimultaneousInterpretationActive
                cancelActiveTranslation()
                state.finishSimultaneousInterpretation()
                val finalText = state.chatDraft
                if (wasInterpreting)
                    scope.launch {
                        val barrier = CompletableDeferred<Unit>()
                        liveOriginalUpdates.send(LiveOscBarrier(barrier))
                        barrier.await()
                        sendMessage(finalText, clearDraft = true)
                    }
                else {
                    sendMessage(finalText, clearDraft = true)
                }
            },
            onToggleAlwaysInterpretation = {
                val stopping = state.isAlwaysInterpretationActive
                state.toggleAlwaysInterpretationActive()
                if (stopping) stopManagedAlwaysCapture()
            },
            onToggleVoiceInput = ::toggleVoiceInput,
            animationTimeNanos = animationTimeNanos,
            errorMessage = error,
        )
    }
}
