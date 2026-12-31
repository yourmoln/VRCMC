package com.vrcmc.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*
import org.junit.Rule
import org.junit.Test

class ProviderPickerTest {
    @get:Rule val compose = createComposeRule()
    private val locales = listOf(LocaleStringsZhHans, LocaleStringsZhHant, LocaleStringsEn, LocaleStringsJa)
    private val doubaoUrl = "https://console.volcengine.com/speech/new/setting/apikeys?projectName=default"
    private val opened = mutableListOf<String>()
    private val handler = object : UriHandler {
        override fun openUri(uri: String) { opened.add(uri) }
    }

    private fun screenshot(name: String) {
        val file = File("build/test-screenshots/providers-$name.png")
        file.parentFile.mkdirs()
        ImageIO.write(compose.onNodeWithTag("providerPicker").captureToImage().toAwtImage(), "png", file)
    }

    @Test fun translationLinksDoNotSelectAndModelSearchStillWorks() {
        var strings by mutableStateOf<LocaleStrings>(LocaleStringsZhHans)
        var selected = "microsoft_edge_web"
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                MaterialTheme {
                    ProviderPickerDialog(
                        translationProviders.map { it.pickerOption(strings, defaultProviderConfig(it)) },
                        selected, strings, onDismiss = {}, onSelect = { selected = it },
                    )
                }
            }
        }
        for (locale in locales) {
            compose.runOnIdle { strings = locale }
            compose.onNodeWithText(locale.microsoft).assertIsSelected()
            compose.onNodeWithText(locale.free).assert(hasText(locale.microsoft))
            compose.onNodeWithText(locale.alibabaCloud).assertIsDisplayed()
            compose.onNodeWithText(locale.volcengine).assertIsDisplayed()
            compose.onAllNodesWithText(locale.getApiKey).assertCountEquals(4)
            screenshot("translation-${locale::class.simpleName}")
        }
        val links = mapOf(
            strings.volcengine to doubaoUrl,
            "DeepSeek" to "https://platform.deepseek.com/api_keys",
            "OpenAI" to "https://platform.openai.com/api-keys",
        )
        for ((provider, url) in links) {
            compose.onNodeWithContentDescription("$provider · ${strings.getApiKey}").performClick()
            compose.runOnIdle {
                assertEquals(url, opened.last())
                assertEquals("microsoft_edge_web", selected)
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("not-a-provider")
        compose.onNodeWithText(strings.noProvidersFound).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("qwen-mt-flash")
        compose.onNodeWithText(strings.volcengine).assertDoesNotExist()
        compose.onNodeWithText(strings.alibabaCloud).performClick()
        compose.runOnIdle { assertEquals("qianwen", selected) }
    }

    @Test fun voicePickerShowsVendorsAndFindsModelsInAllLocales() {
        var strings by mutableStateOf<LocaleStrings>(LocaleStringsZhHans)
        val config = VoiceInputConfig()
        var selected = config.provider
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                MaterialTheme {
                    ProviderPickerDialog(
                        VoiceInputProvider.entries.map { it.pickerOption(strings, config) },
                        selected, strings, onDismiss = {}, onSelect = { selected = it },
                    )
                }
            }
        }
        for (locale in locales) {
            compose.runOnIdle { strings = locale }
            compose.onNodeWithText(locale.alibabaCloud).assertIsSelected()
            compose.onNodeWithText(locale.volcengine).assertIsDisplayed()
            compose.onNodeWithText(locale.localModel).assertIsDisplayed()
            compose.onNodeWithText(locale.free).assertDoesNotExist()
            compose.onAllNodesWithText(locale.getApiKey).assertCountEquals(2)
            screenshot("voice-${locale::class.simpleName}")
        }
        compose.onNodeWithContentDescription("${strings.volcengine} · ${strings.getApiKey}").performClick()
        compose.runOnIdle {
            assertEquals(listOf(doubaoUrl), opened)
            assertEquals(VoiceInputProvider.QWEN, selected)
        }
        compose.onNode(hasSetTextAction()).performTextInput("seed-asr")
        compose.onNodeWithText(strings.alibabaCloud).assertDoesNotExist()
        compose.onNodeWithText(strings.volcengine).performClick()
        compose.runOnIdle { assertEquals(VoiceInputProvider.DOUBAO, selected) }
    }

    @Test fun selectedProviderLinksFollowRegionAndMicrosoftHasNoKeyPrompt() {
        val strings = LocaleStringsZhHans
        var id by mutableStateOf("qianwen")
        var region by mutableStateOf("china")
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                MaterialTheme {
                    val provider = providerById(id)
                    ApiProviderSection(provider, defaultProviderConfig(provider).copy(region = region), strings) {
                        error("Clicking the link should leave the picker closed")
                    }
                }
            }
        }
        for ((name, code) in listOf("china" to "cn-beijing", "singapore" to "ap-southeast-1", "japan" to "ap-northeast-1")) {
            compose.runOnIdle { region = name }
            compose.onNodeWithText(strings.getApiKey).performClick()
            val asr = VoiceInputConfig(region = if (name == "china") "china_mainland" else name)
            compose.runOnIdle {
                assertEquals("https://bailian.console.aliyun.com/$code/model/settings/api-key", opened.last())
                assertEquals(opened.last(), asr.provider.pickerOption(strings, asr).keyUrl)
            }
        }
        compose.runOnIdle { id = "microsoft_edge_web" }
        compose.onNodeWithText(strings.microsoft).assertIsDisplayed()
        compose.onNodeWithText(strings.free).assertIsDisplayed()
        compose.onNodeWithText(strings.getApiKey).assertDoesNotExist()
        compose.onNodeWithText(strings.providerHint(providerById(id))).assertDoesNotExist()
    }
}
