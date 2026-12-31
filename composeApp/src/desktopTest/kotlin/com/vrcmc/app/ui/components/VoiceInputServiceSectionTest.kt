package com.vrcmc.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

class VoiceInputServiceSectionTest {
    @get:Rule val compose = createComposeRule()
    private val strings = LocaleStringsZhHans

    @Test
    fun interpretationDelayExplainsSpeechPausesInAllLanguages() {
        var language by mutableStateOf<LocaleStrings>(strings)
        val state = AppState()
        compose.setContent {
            MaterialTheme {
                Surface(Modifier.width(340.dp)) {
                    SimultaneousInterpretationPage(state, language)
                }
            }
        }
        for (locale in listOf(LocaleStringsZhHans, LocaleStringsZhHant, LocaleStringsEn, LocaleStringsJa)) {
            compose.runOnIdle { language = locale }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(locale.alwaysInterpretationDelayHint))
            compose.onNodeWithText(locale.alwaysInterpretationDelayHint).performScrollTo().assertIsDisplayed()
            val output = File("build/test-screenshots/pause-${locale::class.simpleName}.png")
            output.parentFile.mkdirs()
            ImageIO.write(compose.onRoot().captureToImage().toAwtImage(), "png", output)
        }
    }

    @Test
    fun microphoneSensitivityIsSharedAcrossServices() {
        var language by mutableStateOf<LocaleStrings>(strings)
        var config by mutableStateOf(VoiceInputConfig(enabled = true))
        val recognizer = DownloadTestRecognizer()
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(340.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(config, language, { config = it(config) }, localRecognizer = recognizer)
                }
            }
        }
        compose.onNodeWithText(strings.advancedSettings).performScrollTo().performClick()
        compose.onNodeWithContentDescription(strings.voiceSensitivity).performScrollTo().performClick()
        compose.onNodeWithText("${strings.voiceSoft} · 0.003").performClick()
        compose.runOnIdle {
            assertEquals(0.003, config.vadMinRms)
        }
        for (provider in VoiceInputProvider.entries) {
            compose.runOnIdle { config = config.copy(provider = provider) }
            compose.onNodeWithText("0.003").performScrollTo().assertIsDisplayed()
        }
        for (locale in listOf(LocaleStringsZhHans, LocaleStringsZhHant, LocaleStringsEn, LocaleStringsJa)) {
            compose.runOnIdle { language = locale }
            compose.onNodeWithText(locale.voiceThresholdHint).performScrollTo().assertIsDisplayed()
            val output = File("build/test-screenshots/sensitivity-${locale::class.simpleName}.png")
            output.parentFile.mkdirs()
            ImageIO.write(compose.onRoot().captureToImage().toAwtImage(), "png", output)
        }
    }

    @Test
    fun doubaoControlsAndSecretsAreIndependentInAllLanguages() {
        var language by mutableStateOf<LocaleStrings>(strings)
        var config by mutableStateOf(VoiceInputConfig(enabled = true, apiKey = "qwen"))
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(340.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(config, language, { config = it(config) },
                        localRecognizer = UnsupportedLocalSpeechRecognizer)
                }
            }
        }
        compose.onNodeWithContentDescription(strings.voiceInputProvider).performClick()
        compose.onNodeWithText(strings.volcengine).performClick()
        compose.onNodeWithText(strings.qwenApiKey).assertDoesNotExist()
        compose.onNodeWithText("Base URL").assertDoesNotExist()
        compose.onNodeWithText(strings.doubaoKey).performTextInput("voice")
        compose.onNodeWithText(strings.doubaoLow).performClick()
        compose.onNodeWithText(strings.doubaoMedium).performClick()
        compose.onAllNodes(isToggleable()).assertCountEquals(2) // Voice input and punctuation
        compose.runOnIdle {
            assertEquals("voice", config.doubaoApiKey)
            assertEquals("qwen", config.apiKey)
            assertEquals(DoubaoAsrDelay.MEDIUM, config.doubao.delay)
        }
        for (locale in listOf(LocaleStringsZhHans, LocaleStringsZhHant, LocaleStringsEn, LocaleStringsJa)) {
            compose.runOnIdle { language = locale }
            compose.onNodeWithText(locale.doubaoVoice).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(locale.alwaysVoicePauseHint).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(locale.doubaoHotwordsHint).performScrollTo().assertIsDisplayed()
            val output = File("build/test-screenshots/doubao-${locale::class.simpleName}.png")
            output.parentFile.mkdirs()
            ImageIO.write(compose.onRoot().captureToImage().toAwtImage(), "png", output)
        }
    }

    @Test
    fun choosingLocalHidesCloudFieldsAndPreservesCloudSettings() {
        val recognizer = DownloadTestRecognizer()
        val original = VoiceInputConfig(enabled = true, apiKey = "test-key", model = "saved-cloud-model")
        var config by mutableStateOf(original)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(480.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(config, strings, { config = it(config) }, localRecognizer = recognizer)
                }
            }
        }
        compose.onNodeWithContentDescription(strings.voiceInputProvider).performClick()
        compose.onNodeWithText(strings.localModel).performClick()
        compose.onNodeWithText(strings.qwenApiKey).assertDoesNotExist()
        compose.onNodeWithText("Base URL").assertDoesNotExist()
        compose.onNodeWithText(LocalSpeechModel.SENSE_VOICE_SMALL_INT8.displayLabel).assertIsDisplayed()
        compose.runOnIdle { assertEquals(original.copy(provider = VoiceInputProvider.LOCAL_MODEL), config) }
        compose.onNodeWithContentDescription(strings.voiceInputProvider).performClick()
        compose.onNodeWithText(strings.alibabaCloud).performClick()
        compose.onNodeWithText(strings.qwenApiKey).assertIsDisplayed()
        compose.runOnIdle { assertEquals(original, config) }
    }

    @Test
    fun localProviderSelectsTheFirstSupportedModel() {
        val recognizer = DownloadTestRecognizer(setOf(LocalSpeechModel.QWEN3_ASR_0_6B_INT8))
        var config by mutableStateOf(
            VoiceInputConfig(
                enabled = true,
                provider = VoiceInputProvider.QWEN,
                localSpeechModel = LocalSpeechModel.SENSE_VOICE_SMALL_INT8,
            ),
        )
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(480.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(
                        config = config,
                        strings = strings,
                        onUpdate = { config = it(config) },
                        localRecognizer = recognizer,
                    )
                }
            }
        }

        compose.onNodeWithContentDescription(strings.voiceInputProvider).performClick()
        compose.onNodeWithText(strings.localModel).performClick()
        compose.runOnIdle {
            assertEquals(LocalSpeechModel.QWEN3_ASR_0_6B_INT8, config.localSpeechModel)
        }
        compose.onNodeWithText(LocalSpeechModel.QWEN3_ASR_0_6B_INT8.displayLabel).performClick()
        compose.onNodeWithText(LocalSpeechModel.SENSE_VOICE_SMALL_INT8.displayLabel).assertDoesNotExist()
        compose.onNodeWithText(LocalSpeechModel.FUN_ASR_NANO_2512_INT8.displayLabel).assertDoesNotExist()
    }

    @Test
    fun senseVoiceModelIsShownAndDownloadsInt8Model() {
        val recognizer = DownloadTestRecognizer()
        var config by mutableStateOf(
            VoiceInputConfig(enabled = true, provider = VoiceInputProvider.LOCAL_MODEL),
        )
        var requestedModel: LocalSpeechModel? = null
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(480.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(
                        config = config,
                        strings = strings,
                        onUpdate = { config = it(config) },
                        onDownloadLocalModel = { requestedModel = it },
                        localRecognizer = recognizer,
                    )
                }
            }
        }

        compose.onNodeWithText("SenseVoice Small INT8 · 240 MB").assertIsDisplayed()
        compose.onNodeWithText(strings.localModelDownload).performClick()
        compose.runOnIdle {
            assertEquals(LocalSpeechModel.SENSE_VOICE_SMALL_INT8, config.localSpeechModel)
            assertEquals(LocalSpeechModel.SENSE_VOICE_SMALL_INT8, requestedModel)
        }
    }

    @Test
    fun selectingFunAsrNanoUpdatesConfigAndDownloadsModel() {
        val recognizer = DownloadTestRecognizer()
        var config by mutableStateOf(
            VoiceInputConfig(enabled = true, provider = VoiceInputProvider.LOCAL_MODEL),
        )
        var requestedModel: LocalSpeechModel? = null
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(480.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(
                        config = config,
                        strings = strings,
                        onUpdate = { config = it(config) },
                        onDownloadLocalModel = { requestedModel = it },
                        localRecognizer = recognizer,
                    )
                }
            }
        }

        compose.onNodeWithText(LocalSpeechModel.SENSE_VOICE_SMALL_INT8.displayLabel).performClick()
        compose.onNodeWithText(LocalSpeechModel.FUN_ASR_NANO_2512_INT8.displayLabel).performClick()
        compose.onNodeWithText("Fun-ASR-Nano 2512 INT8 · 265 MB").assertIsDisplayed()
        compose.onNodeWithText(strings.funAsrNanoHint).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelDownload).performClick()
        compose.runOnIdle {
            assertEquals(LocalSpeechModel.FUN_ASR_NANO_2512_INT8, config.localSpeechModel)
            assertEquals(LocalSpeechModel.FUN_ASR_NANO_2512_INT8, requestedModel)
        }
    }

    @Test
    fun selectingQwen3AsrUpdatesConfigAndDownloadsModel() {
        val recognizer = DownloadTestRecognizer()
        var config by mutableStateOf(
            VoiceInputConfig(enabled = true, provider = VoiceInputProvider.LOCAL_MODEL),
        )
        var requestedModel: LocalSpeechModel? = null
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(480.dp).verticalScroll(rememberScrollState())) {
                    VoiceInputServiceSection(
                        config = config,
                        strings = strings,
                        onUpdate = { config = it(config) },
                        onDownloadLocalModel = { requestedModel = it },
                        localRecognizer = recognizer,
                    )
                }
            }
        }

        compose.onNodeWithText(LocalSpeechModel.SENSE_VOICE_SMALL_INT8.displayLabel).performClick()
        compose.onNodeWithText(LocalSpeechModel.QWEN3_ASR_0_6B_INT8.displayLabel).performClick()
        compose.onNodeWithText("Qwen3-ASR 0.6B INT8 · 987 MB").assertIsDisplayed()
        compose.onNodeWithText(strings.qwen3AsrHint).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelDownload).performClick()
        compose.runOnIdle {
            assertEquals(LocalSpeechModel.QWEN3_ASR_0_6B_INT8, config.localSpeechModel)
            assertEquals(LocalSpeechModel.QWEN3_ASR_0_6B_INT8, requestedModel)
        }
    }

    @Test
    fun manualDownloadProgressCancelFailureRetryAndCachedStatesAreVisible() {
        var status by mutableStateOf<LocalSpeechModelStatus>(LocalSpeechModelStatus.Missing)
        var downloads = 0
        var cancellations = 0
        compose.setContent {
            MaterialTheme {
                Surface {
                    Column(Modifier.width(480.dp).padding(16.dp)) {
                        LocalSpeechModelSettings(
                            model = LocalSpeechModel.SENSE_VOICE_SMALL_INT8,
                            status = status,
                            supported = true,
                            strings = strings,
                            onModelChange = {},
                            onDownload = { downloads++ },
                            onCancel = { cancellations++ },
                            onDelete = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText(strings.localModelPreparing).assertDoesNotExist()
        compose.onNodeWithText(strings.localModelDownload).performClick()
        compose.runOnIdle {
            assertEquals(1, downloads)
            status = LocalSpeechModelStatus.Downloading(120_000_000, 240_000_000)
        }
        compose.onNodeWithText("正在下载模型 50% · 120 / 240 MB").assertIsDisplayed()
        compose.onNodeWithText(LocalSpeechModel.SENSE_VOICE_SMALL_INT8.displayLabel).assertIsNotEnabled()
        compose.onNodeWithText(strings.localModelCancelDownload).performClick()
        compose.runOnIdle { assertEquals(1, cancellations) }
        val output = File("build/test-screenshots/local-speech-model.png")
        output.parentFile.mkdirs()
        ImageIO.write(compose.onRoot().captureToImage().toAwtImage(), "png", output)
        compose.runOnIdle { status = LocalSpeechModelStatus.Failed("Connection interrupted") }
        compose.onNodeWithText(strings.localModelFailed).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelRetry).performClick()
        compose.runOnIdle {
            assertEquals(2, downloads)
            status = LocalSpeechModelStatus.Downloaded
        }
        compose.onNodeWithText(strings.localModelDownloaded).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelDownload).assertDoesNotExist()
        compose.runOnIdle {
            status = LocalSpeechModelStatus.Ready
        }
        compose.onNodeWithText(strings.localModelReady).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelRetry).assertDoesNotExist()
    }

    @Test
    fun downloadedModelCanBeDeletedWithConfirmation() {
        var status by mutableStateOf<LocalSpeechModelStatus>(LocalSpeechModelStatus.Downloaded)
        var deletions = 0
        compose.setContent {
            MaterialTheme {
                Surface {
                    Column(Modifier.width(480.dp).padding(16.dp)) {
                        LocalSpeechModelSettings(
                            model = LocalSpeechModel.QWEN3_ASR_0_6B_INT8,
                            status = status,
                            supported = true,
                            strings = strings,
                            onModelChange = {},
                            onDownload = {},
                            onCancel = {},
                            onDelete = { deletions++ },
                        )
                    }
                }
            }
        }

        compose.onNodeWithText(strings.localModelDelete).performClick()
        compose.onNodeWithText(strings.localModelDeleteConfirmTitle).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelDeleteConfirmMessage).assertIsDisplayed()
        val output = File("build/test-screenshots/local-speech-model-delete.png")
        output.parentFile.mkdirs()
        ImageIO.write(compose.onAllNodes(isRoot())[1].captureToImage().toAwtImage(), "png", output)
        compose.onNodeWithText(strings.delete).performClick()
        compose.runOnIdle { assertEquals(1, deletions) }

        compose.runOnIdle { status = LocalSpeechModelStatus.Deleting }
        compose.onNodeWithText(strings.localModelDeleting).assertIsDisplayed()
        compose.onNodeWithText(strings.localModelDelete).assertDoesNotExist()
        compose.runOnIdle { status = LocalSpeechModelStatus.Missing }
        compose.onNodeWithText(strings.localModelDownload).assertIsDisplayed()
    }

    @Test
    fun downloadAndCancelRemainAvailableAcrossServiceSwitchDisableAndPageNavigation() {
        val recognizer = DownloadTestRecognizer()
        var config by mutableStateOf(VoiceInputConfig(enabled = true, provider = VoiceInputProvider.LOCAL_MODEL))
        var pageVisible by mutableStateOf(true)
        compose.setContent {
            val scope = rememberCoroutineScope()
            val controller = remember(scope) { LocalSpeechModelController(scope, recognizer) }
            LaunchedEffect(config) { controller.updateConfig(config) }
            MaterialTheme {
                if (pageVisible) {
                    Column(Modifier.width(480.dp).verticalScroll(rememberScrollState())) {
                        VoiceInputServiceSection(
                            config = config,
                            strings = strings,
                            onUpdate = { config = it(config) },
                            onDownloadLocalModel = controller::downloadModel,
                            onCancelLocalModel = controller::cancelDownload,
                            onDeleteLocalModel = controller::deleteModel,
                            localRecognizer = recognizer,
                        )
                    }
                }
            }
        }
        compose.runOnIdle { assertEquals(0, recognizer.downloads) }
        compose.onNodeWithText(strings.localModelDownload).performClick()
        compose.onNodeWithText(strings.localModelCancelDownload).assertIsDisplayed()
        compose.onNodeWithContentDescription(strings.voiceInputProvider).performClick()
        compose.onNodeWithText(strings.alibabaCloud).performClick()
        compose.onNodeWithText(strings.localModelCancelDownload).assertIsDisplayed()
        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText(strings.localModelCancelDownload).assertIsDisplayed()
        compose.runOnIdle { pageVisible = false }
        compose.onNodeWithText(strings.localModelCancelDownload).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, recognizer.downloads)
            assertEquals(0, recognizer.cancellations)
            pageVisible = true
        }
        compose.onNodeWithText(strings.localModelCancelDownload).performClick()
        compose.waitUntil { recognizer.cancellations == 1 }
        compose.onNodeWithText(strings.localModelCancelDownload).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, recognizer.downloads) }
    }

    private class DownloadTestRecognizer(
        override val supportedModels: Set<LocalSpeechModel> = LocalSpeechModel.entries.toSet(),
    ) : LocalSpeechRecognizer by UnsupportedLocalSpeechRecognizer {
        override val supported = true
        private val statuses = LocalSpeechModel.entries.associateWith {
            MutableStateFlow<LocalSpeechModelStatus>(LocalSpeechModelStatus.Missing)
        }
        var downloads = 0
        var cancellations = 0
        override fun status(model: LocalSpeechModel) = statuses.getValue(model)
        override suspend fun downloadModel(model: LocalSpeechModel): Boolean {
            downloads++
            val status = statuses.getValue(model)
            status.value = LocalSpeechModelStatus.Downloading(95_000_000, model.downloadSizeMb * 1_000_000L)
            try {
                awaitCancellation()
            } finally {
                cancellations++
                status.value = LocalSpeechModelStatus.Missing
            }
        }
    }
}
