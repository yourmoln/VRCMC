package com.vrcmc.app

interface LocaleStrings {
    val systemAudioListening: String get() = "Listening…"
    val systemAudioWindowOpacity: String get() = "Window opacity"
    val steamVrOverlay: String get() = "SteamVR overlay"
    val steamVrOverlayPosition: String get() = "Overlay position"
    val steamVrOverlaySize: String get() = "Overlay size"
    val steamVrOverlayDefaultSize: String get() = "100% (Default)"
    val steamVrOverlayFontSize: String get() = "Font size"
    val steamVrOverlayDefaultFontSize: String get() = "100% (Default)"
    val steamVrOverlaySizeHint: String get() = "Resizing keeps the text size and bottom-center hand alignment; use font size to adjust the text independently."
    val steamVrOverlayFontSizeHint: String get() = "Adjust the subtitle text size without changing the overlay size or anchor."
    val steamVrOverlayLeftHand: String get() = "Left hand"
    val steamVrOverlayRightHand: String get() = "Right hand"
    val steamVrOverlayScreenCenter: String get() = "Screen center"
    val steamVrOverlayHint: String get() = "Show subtitles in SteamVR. Shares the window opacity; hand positions follow the controller, and screen center follows your headset."
    val steamVrOverlayUnavailable: String get() = "SteamVR overlay is unavailable. Start SteamVR and connect your headset; reconnecting automatically."
    val steamVrOverlayWaitingForController: String get() = "SteamVR overlay is waiting for the selected controller."
    val minimizeWindow: String get() = "Minimize"
    val closeWindow: String get() = "Close"
    val systemAudioSourceLanguage: String get() = "Spoken language"
    val systemAudioAutomaticLanguage: String get() = "Auto"
    val systemAudioVadFailed: String get() = "Local speech detection could not start. Check the error logs."
    val systemAudioWaitingForSentence: String get() = "Recording · waiting for the sentence to end…"
    val listenToOthers: String get() = "Listen to others"
    val stopListeningToOthers: String get() = "Stop listening"
    val systemAudioHint: String get() = "Listening to the default Windows playback device. Choose the spoken and target languages in this window's settings."
    val systemAudioFailed: String get() = "Could not capture system audio. Check the playback device, then close and reopen this window."
    val systemAudioTooSlow: String get() = "Recognition or translation is slow. Older queued audio was skipped; listening continues."
    val readAloudClearSearch: String get() = "Clear search"
    val readAloudNoVoices: String get() = "No matching voices. Try another name or language."
    val readAloudSelectedVoice: String get() = "Selected voice"
    val readAloudFemaleVoice: String get() = "Female"
    val readAloudMaleVoice: String get() = "Male"
    val readAloudRefreshDevices: String get() = "Refresh devices"
    val readAloud: String get() = "Read aloud"
    val enableReadAloud: String get() = "Enable read aloud"
    val readAloudHint: String get() = "When enabled, sent messages are read aloud using Edge TTS. Text is sent to Microsoft for speech synthesis."
    val readAloudContent: String get() = "Read aloud content"
    val readAloudOriginal: String get() = "Original text"
    val readAloudTranslation: String get() = "Translations only"
    val readAloudOutgoing: String get() = "Final sent text"
    val readAloudVoice: String get() = "Voice"
    val searchReadAloudVoice: String get() = "Search voice or language"
    val readAloudOutputDevice: String get() = "Playback device"
    val readAloudSystemDefault: String get() = "System default"
    val readAloudDeviceUnavailable: String get() = "Selected device unavailable; reconnect it or select another device."
    val readAloudRefresh: String get() = "Refresh"
    val readAloudPreview: String get() = "Preview"
    val readAloudStop: String get() = "Stop"
    val readAloudSample: String get() = "Hello, this is a read aloud preview."
    val readAloudVoicesFailed: String get() = "Could not load voices. Refresh to retry; the saved voice can still be used."
    val readAloudFailed: String get() = "Read aloud failed. Check your network, voice and playback device."
    val hotwordDictionary: String get() = "Hotword dictionary"
    val keywordReplacement: String get() = "Keyword replacement"
    val sentenceBlocking: String get() = "Sentence blocking"
    val keyword: String get() = "Keyword"
    val replacementTarget: String get() = "Replacement"
    val blockedSentence: String get() = "Blocked sentence"
    val addDictionaryEntry: String get() = "Add entry"
    val editDictionaryEntry: String get() = "Edit entry"
    val importJson: String get() = "Import JSON"
    val exportJson: String get() = "Export JSON"
    val importJsonFile: String get() = "Import JSON file"
    val exportJsonFile: String get() = "Export JSON file"
    val invalidDictionaryJson: String get() = "Invalid dictionary JSON"
    val dictionarySaved: String get() = "Saved"
    val dictionaryImported: String get() = "Imported"
    val dictionaryExported: String get() = "Exported"
    val dictionarySaveFailed: String get() = "Could not save dictionary"
    val emptyDictionary: String get() = "No entries"
    val duplicateDictionaryEntry: String get() = "This entry already exists"
    val sentenceBlocked: String get() = "Blocked"
    val replaceDictionaryTitle: String get() = "Replace dictionary?"
    val replaceDictionaryMessage: String get() = "Import will replace both current lists."
    val quickStart: String get() = "Quick start"
    val quickStartQwen: String
    val quickStartTranslation: String get() = "Configure translation"
    val useFreeBingTranslation: String get() = "Use free Bing translation"
    val quickStartBingHint: String get() = "Translate chat text for free without an API Key or account top-up."
    val bingConfigureSuccess: String get() = "Free Bing translation is configured and enabled."
    val quickStartVrc: String get() = "Configure VRC"
    val quickStartDevice: String get() = "Add computer"
    val quickStartQwenIntro: String
    val autoConfigure: String get() = "Test and configure automatically"
    val autoConfiguring: String get() = "Testing qwen-mt-plus..."
    val autoConfigureSuccess: String get() = "Qwen translation and voice input are ready."
    val skipQwenConfiguration: String get() = "Skip Qwen configuration"
    val continueToVrc: String get() = "Continue to VRC configuration"
    val vrcConfigured: String get() = "VRC is configured, continue"
    val computerIpGuide: String get() = "On the computer running VRChat, right-click the network icon in the system tray, open Network & Internet settings, select Properties, and find the IPv4 address. Then add it below."
    val computerIpPlaceholder: String get() = "For example: 192.168.1.100"
    val addAndFinish: String get() = "Add device and finish"
    val quickStartComplete: String get() = "Setup complete. You can now use VRCMC."
    val stepProgress: String get() = "Step %d of 3"
    val lineBreakOutput: String get() = "Line breaks"
    val enableLineBreakOutput: String get() = "Put each language on a new line"
    val lineBreakOutputHint: String get() = "When disabled, the second item in the display order is enclosed in parentheses."
    val originalTextOutput: String get() = "Original text"
    val showOriginalText: String get() = "Show original text"
    val showOriginalTextHint: String get() = "When disabled, the original text is hidden after the translation is ready."
    val chat: String
    val devices: String
    val api: String
    val settings: String
    val done: String
    val theme: String
    val preferences: String
    val disableDynamicInputLimit: String get() = "Disable dynamic input limit"
    val disableAutomaticUpdateCheck: String get() = "Disable automatic update checks"
    val showTypingStatus: String get() = "Show typing status in VRChat"
    val liveInputPreview: String get() = "Show input text live in VRChat"
    val liveInputPreviewDelay: String get() = "Refresh after the last send"
    val chatbox: String
    val addDevice: String
    val activeDevice: String
    val send: String
    val typeMessage: String
    val addIp: String
    val sendFailed: String
    val apiConfiguration: String
    val openMenu: String
    val selectDevice: String
    val deleteDevice: String
    val deviceAddress: String
    val defaultPortHint: String
    val invalidDeviceAddress: String
    val cancel: String
    val translationAssistant: String
    val translating: String
    val recognizing: String get() = "识别中..."

    fun translatingRetry(attempt: Int, limit: Int): String

    val deviceManagement: String
    val editDevice: String
    val ipAddress: String
    val receivePort: String
    val sendPort: String
    val save: String
    val noDevices: String
    val deviceIpHint: String
    val scanNetwork: String
    val scanningNetwork: String
    val scanResults: String
    val noScanResults: String
    val unknownDeviceName: String
    val alreadyAdded: String
    val copyMessage: String
    val resendMessage: String
    val appearance: String
    val language: String
    val showJapaneseRomaji: String
    val japaneseDictionaryDownloading: String
    val japaneseDictionaryDownloadFailed: String
    val retryJapaneseDictionaryDownload: String
    val systemTheme: String
    val lightTheme: String
    val darkTheme: String
    val themeMode: String
    val themeColor: String
    val colorBlue: String
    val colorPurple: String
    val colorPink: String
    val colorOrange: String
    val colorGreen: String
    val colorCyan: String
    val configureVrc: String
    val configureVrcIntro: String
    val steamStep1: String
    val steamStep2: String
    val steamStep3: String
    val oscLaunchCommand: String
    val copyCommand: String
    val commandCopied: String
    val refreshIp: String
    val selectLanIp: String
    val currentLanIp: String
    val lanIpUnavailable: String
    val localhostOscNote: String
    val remoteOscNote: String
    val oscMenuNote: String get() = "请在 VRChat 圆盘菜单中启用 OSC 功能。"
    val yesterday: String
    val dayBeforeYesterday: String
    val clearHistory: String
    val clearHistoryTitle: String
    val clearHistoryMessage: String
    val delete: String
    val messageTooLong: String
    val apiNotConfiguredTranslation: String get() = "未配置翻译 API，无法使用翻译。"
    val apiNotConfiguredVoiceInput: String get() = "未配置语音输入 API，无法使用语音输入。"
    val voiceInputServiceRequired: String get() = "请先启用语音输入服务。"
    val translationLlm: String
    val provider: String
    val customCompatible: String
    val compatibleProtocol: String get() = "Compatible protocol"
    val openAiCompatible: String get() = "OpenAI-compatible"
    val anthropicCompatible: String get() = "Anthropic-compatible"
    val apiKey: String
    val targetLanguage: String
    val translateBeforeSending: String
    val testConnection: String
    val testing: String
    val connectionFailed: String
    val connected: String
    val originalAndTranslationSent: String
    val apiSettingsSubtitle: String
    val translationService: String
    val credentialsAndEndpoint: String
    val modelAndLanguage: String
    val translationBehavior: String
    val apiKeyOptional: String
    val showApiKey: String
    val apiKeyRequired: String
    val customEndpoint: String
    val baseUrlHint: String
    val model: String
    val chooseModel: String
    val customModelPreserved: String
    val fallbackModel: String
    val enableFallbackModel: String
    val fallbackModelHint: String
    val fallbackRetryCount: String
    val fallbackRetryCountHint: String
    val enableBingFallback: String
    val bingFallbackHint: String
    val translateBehaviorHint: String
    val advancedSettings: String
    val requestTimeout: String
    val timeoutHint: String
    val sendOriginalBeforeTranslation: String
    val sendOriginalBeforeTranslationHint: String
    val retryCount: String
    val retryCountHint: String
    val customHeaders: String
    val customHeadersHint: String
    val streamingResponse: String
    val streamingHint: String
    val connectionSuccessful: String
    val connectionFailedTitle: String
    val chooseProvider: String
    val alibabaCloud: String
    val volcengine: String
    val microsoft: String
    val getApiKey: String
    val noProvidersFound: String
    val searchProvider: String
    val free: String
    val chooseLanguage: String
    val twoLanguageHint: String
    val languageSettings: String
    val selectedLanguages: String
    val displayOrder: String
    val effectPreview: String
    val originalText: String
    val moveUp: String
    val moveDown: String
    val simultaneousInterpretation: String
    val enableSimultaneousInterpretation: String
    val simultaneousInterpretationInputHint: String
    val interpretationVoiceInput: String get() = "同步开启语音输入"
    val interpretationVoiceInputHint: String get() = "解释模式会自动使用应用内语音识别，不会改变输入法的语音输入。"
    val simultaneousInterpretationHint: String
    val simultaneousInterpretationSendDelay: String
    val simultaneousInterpretationSendDelayHint: String
    val listeningPort: String
    val listenerReady: String
    val listenerStopped: String
    val listenerFailed: String
    val interpreting: String
    val alwaysInterpretation: String
    val enableAlwaysInterpretation: String
    val alwaysInterpretationHint: String
    val startAlwaysInterpretation: String
    val stopAlwaysInterpretation: String
    val alwaysInterpretationDelay: String
    val alwaysInterpretationDelayHint: String
    val alwaysInterpretationMergeMessages: String
    val alwaysInterpretationMergeMessagesHint: String

    val keepScreenOn: String get() = "防止熄屏"
    val keepScreenOnHint: String get() = "传译运行期间保持屏幕常亮"

    fun seconds(value: String): String

    val aboutApp: String
    val version: String
    val repository: String
    val checkForUpdates: String
    val checkingForUpdates: String
    val alreadyLatestVersion: String
    val updateCheckFailed: String
    val updateAvailable: String
    val updateNow: String
    val updateDownload: String
    val later: String
    val ignoreThisVersion: String
    val errorLogs: String
    val noErrorLogs: String
    val clearErrorLogs: String
    val clearErrorLogsMessage: String

    val voiceInputService: String get() = "语音输入服务"
    val enableVoiceInput: String get() = "启用语音输入"
    val voiceInputHint: String get() = "选择云端或本地模型，将录音转换为文字"
    val cloudVoiceInputHint: String
    val doubaoSpeechLanguage: String
    val doubaoVoice: String
    val doubaoKey: String
    val doubaoVoiceHint: String
    val doubaoDelay: String
    val doubaoLow: String
    val doubaoMedium: String
    val doubaoHigh: String
    val doubaoPunctuation: String
    val doubaoPause: String
    val alwaysVoicePauseHint: String
    val speechHotwords: String
    val speechHotwordsHint: String
    val doubaoHotwordsHint: String
    val doubaoTranslation: String
    val doubaoTranslationHint: String
    val voiceInputProvider: String get() = "识别服务"
    val localModel: String get() = "本地模型"
    val localModelHint: String get() = "手动下载所选多语言模型后，可按句离线识别，无需 API Key。切换页面、识别服务或关闭语音输入不会中断下载，点击“取消下载”可停止。翻译仍使用已配置的翻译服务。指定识别语言可降低延迟。"
    val funAsrNanoHint: String get() = "Fun-ASR-Nano 在复杂场景下更稳健，但会占用更多内存，识别速度也可能较慢。"
    val qwen3AsrHint: String get() = "Qwen3-ASR 0.6B 支持多种语言和中文方言，在复杂噪声下更稳健，但模型更大，首次加载和识别可能更慢。"
    val localModelDownload: String get() = "下载模型"
    val localModelCancelDownload: String get() = "取消下载"
    val localModelDelete: String get() = "删除模型"
    val localModelDeleteConfirmTitle: String get() = "删除已下载模型？"
    val localModelDeleteConfirmMessage: String get() = "将删除该本地模型的全部文件。之后需要重新下载才能离线识别。"
    val localModelDownloaded: String get() = "模型已下载，启用本地模型后即可识别"
    val localModelPreparing: String get() = "正在准备本地模型…"
    val localModelDeleting: String get() = "正在删除模型…"
    val localModelDownloading: String get() = "正在下载模型"
    val localModelReady: String get() = "模型已就绪，可离线识别"
    val localModelFailed: String get() = "本地模型准备失败，请检查网络或磁盘空间后重试。"
    val localModelRetry: String get() = "重试"
    val localModelUnsupported: String get() = "本地识别仅在 Windows x64 或 Android ARM64 设备上可用"
    val localModelNotReady: String get() = "请在 API → 语音输入服务中选择本地模型，点击“下载模型”，完成后启用语音输入。"
    val localRecognitionFailed: String get() = "本地语音识别失败"
    val qwenApiKey: String get() = "DashScope API Key"
    val qwenRegion: String get() = "区域"
    val qwenLanguage: String get() = "识别语言"
    val qwenModel: String get() = "模型"
    val qwenSampleRate: String get() = "采样率"
    val qwenMaxSegment: String get() = "最长录音"
    val qwenTailSilence: String get() = "尾部静音"
    val qwenVadMinRms: String get() = "最低语音音量（RMS）"
    val voiceSensitivity: String
    val voiceSoft: String
    val voiceNormal: String
    val voiceNoisy: String
    val voiceThresholdHint: String
    val qwenVadSpeechRatio: String get() = "语音帧比例"
    val qwenPartialInterval: String get() = "实时识别间隔"
    val qwenTimeout: String get() = "请求超时"
    val startVoiceInput: String get() = "开始语音输入"
    val stopVoiceInput: String get() = "停止语音输入"
    val transcribingVoiceInput: String get() = "正在识别语音..."
    val voiceWaitingForSpeech: String get() = "正在等待说话…"
    val voiceSpeechDetected: String get() = "检测到语音，正在实时识别…"

    val microphone: String get() = "Microphone"
    val systemDefaultMicrophone: String get() = "System default microphone"

    fun translationFailureMessage(failure: TranslationResult.Failure): String

    fun voiceTranscriptionFailureMessage(failure: VoiceTranscriptionResult.Failure): String

    fun providerHint(provider: TranslationProvider): String

    fun providerRegionLabel(providerId: String, region: ProviderRegion): String
}
