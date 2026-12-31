package com.vrcmc.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun DoubaoVoiceSettings(
    config: DoubaoAsrConfig,
    strings: LocaleStrings,
    update: ((DoubaoAsrConfig) -> DoubaoAsrConfig) -> Unit,
) {
    Text(strings.doubaoVoiceHint, style = MaterialTheme.typography.bodySmall)
    DoubaoOption(strings.model, config.model, DoubaoAsrModel.entries, { it.label }) { model ->
        update { it.copy(model = model) }
    }
    DoubaoOption(strings.doubaoDelay, config.delay, DoubaoAsrDelay.entries, {
        when (it) {
            DoubaoAsrDelay.LOW -> strings.doubaoLow
            DoubaoAsrDelay.MEDIUM -> strings.doubaoMedium
            DoubaoAsrDelay.HIGH -> strings.doubaoHigh
        }
    }) { delay -> update { it.copy(delay = delay) } }
    DoubaoOption(strings.doubaoPause, config.silenceMillis, listOf(240, 360, 480, 720, 900, 1200), { "$it ms" }) { ms ->
        update { it.copy(silenceMillis = ms) }
    }
    Text(strings.alwaysVoicePauseHint, style = MaterialTheme.typography.bodySmall)
    DoubaoSwitch(strings.doubaoPunctuation, config.punctuation) { enabled ->
        update { it.copy(punctuation = enabled) }
    }
    Text(strings.doubaoHotwordsHint, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun DoubaoSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun <T> DoubaoOption(title: String, selected: T, choices: List<T>, label: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Text(title, Modifier.weight(1.15f))
            Spacer(Modifier.width(8.dp))
            Text(label(selected), Modifier.weight(1f), textAlign = TextAlign.End)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    leadingIcon = { if (option == selected) Icon(Icons.Default.Check, null) },
                    onClick = { onSelect(option); expanded = false },
                )
            }
        }
    }
}
