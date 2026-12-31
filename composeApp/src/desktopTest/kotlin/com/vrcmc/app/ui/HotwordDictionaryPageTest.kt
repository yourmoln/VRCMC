package com.vrcmc.app

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

class HotwordDictionaryPageTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun speechHintAndAddEntryShareARow() {
        val state = AppState()
        var language by mutableStateOf<LocaleStrings>(LocaleStringsZhHans)
        var width by mutableStateOf(824.dp)
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.width(width)) { HotwordDictionaryPage(state, language) }
            }
        }
        compose.onNodeWithText(language.speechHotwords, substring = true).performClick()
        for (locale in listOf(LocaleStringsZhHans, LocaleStringsZhHant, LocaleStringsEn, LocaleStringsJa)) {
            for (size in listOf(824, 340)) {
                compose.runOnIdle { language = locale; width = size.dp }
                val hint = compose.onNodeWithText(locale.speechHotwordsHint).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val add = compose.onNodeWithText(locale.addDictionaryEntry).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue(hint.right < add.left && abs(hint.center.y - add.center.y) <= 1f, "hint=$hint add=$add")
                val image = File("build/test-screenshots/hotwords-$size-${locale::class.simpleName}.png")
                image.parentFile.mkdirs()
                ImageIO.write(compose.onRoot().captureToImage().toAwtImage(), "png", image)
            }
        }
        compose.onNodeWithText(language.addDictionaryEntry).performClick()
        compose.onNodeWithText(language.save).assertExists()
    }
}
