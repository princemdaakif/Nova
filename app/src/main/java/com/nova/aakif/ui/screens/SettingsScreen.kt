package com.nova.aakif.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nova.aakif.BuildConfig
import com.nova.aakif.R
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.local.ThemeMode
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.ui.i18n.UiStrings
import com.nova.aakif.ui.theme.NovaSuccess
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.voice.WakeWordVocabResult

@Composable
fun SettingsScreen(
    strings: UiStrings,
    settings: NovaSettings,
    wakeVocabResult: WakeWordVocabResult,
    onWakePhraseDraftChanged: (String) -> Unit,
    onSaveWakePhrase: (String) -> Unit,
    onSelectUiLanguage: (String) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleSpeakResponses: (Boolean) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit,
    onOpenCommandJsonEditor: (String) -> Unit,
    onOpenSetupChecklist: () -> Unit,
    modifier: Modifier = Modifier
) {
    var wakeDraft by remember(settings.wakeWord) { mutableStateOf(settings.wakeWord) }
    var uiLangMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(wakeDraft, settings.voskVariant) {
        onWakePhraseDraftChanged(wakeDraft)
    }

    val currentUiLang = LanguageCatalog.byCode(settings.uiLanguage)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Wake Word Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(strings.wakeWordLabel, style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        value = wakeDraft,
                        onValueChange = {
                            wakeDraft = it
                            onWakePhraseDraftChanged(it)
                        },
                        singleLine = true,
                        label = { Text("Wake Phrase") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wake_word_input")
                    )

                    if (!wakeVocabResult.modelInstalled) {
                        Text(
                            text = "Vosk English model is not downloaded yet — vocabulary check will run once downloaded in Languages.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!wakeVocabResult.allWordsInVocabulary) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = "Vocabulary warning", tint = NovaWarning)
                            Text(
                                text = "Not in Vosk vocabulary: ${wakeVocabResult.missingWords.joinToString(", ")}. Choose standard English words so offline wake detection works reliably.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NovaWarning,
                                modifier = Modifier.testTag("wake_vocab_warning")
                            )
                        }
                    } else {
                        Text(
                            text = "All words matched in offline Vosk vocabulary.",
                            style = MaterialTheme.typography.labelLarge,
                            color = NovaSuccess
                        )
                    }

                    Button(
                        onClick = { onSaveWakePhrase(wakeDraft) },
                        enabled = wakeDraft.trim().isNotEmpty(),
                        modifier = Modifier.testTag("save_wake_word_button")
                    ) {
                        Text(strings.saveWakeWord)
                    }
                }
            }
        }

        // UI Language & Theme
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(strings.uiLanguageLabel, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${currentUiLang.nativeName} (${currentUiLang.englishName})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Box {
                            OutlinedButton(
                                onClick = { uiLangMenuExpanded = true },
                                modifier = Modifier.testTag("ui_language_picker")
                            ) {
                                Text(currentUiLang.code.uppercase())
                            }
                            DropdownMenu(
                                expanded = uiLangMenuExpanded,
                                onDismissRequest = { uiLangMenuExpanded = false }
                            ) {
                                LanguageCatalog.allLanguages.forEach { lang ->
                                    DropdownMenuItem(
                                        text = { Text("${lang.nativeName} — ${lang.englishName} (${lang.code})") },
                                        onClick = {
                                            uiLangMenuExpanded = false
                                            onSelectUiLanguage(lang.code)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Text(strings.themeLabel, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.SYSTEM,
                            onClick = { onSelectThemeMode(ThemeMode.SYSTEM) },
                            leadingIcon = { Icon(Icons.Filled.SettingsSuggest, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("System") },
                            modifier = Modifier.testTag("theme_system")
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.LIGHT,
                            onClick = { onSelectThemeMode(ThemeMode.LIGHT) },
                            leadingIcon = { Icon(Icons.Filled.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Light") },
                            modifier = Modifier.testTag("theme_light")
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.DARK,
                            onClick = { onSelectThemeMode(ThemeMode.DARK) },
                            leadingIcon = { Icon(Icons.Filled.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Dark") },
                            modifier = Modifier.testTag("theme_dark")
                        )
                    }
                }
            }
        }

        // Behavior Toggles & Tools
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(strings.speakResponsesLabel, style = MaterialTheme.typography.bodyLarge)
                        }
                        Switch(
                            checked = settings.speakResponses,
                            onCheckedChange = onToggleSpeakResponses,
                            modifier = Modifier.testTag("switch_speak_responses")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(strings.startOnBootLabel, style = MaterialTheme.typography.bodyLarge)
                        }
                        Switch(
                            checked = settings.startOnBoot,
                            onCheckedChange = onToggleStartOnBoot,
                            modifier = Modifier.testTag("switch_start_on_boot")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onOpenCommandJsonEditor(settings.activeSpeechLanguage) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_json_editor_button")
                        ) {
                            Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.editCommands)
                        }
                        OutlinedButton(
                            onClick = onOpenSetupChecklist,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Permissions")
                        }
                    }
                }
            }
        }

        // About & Privacy Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_nova_privacy),
                        contentDescription = strings.privacyCardTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = NovaSuccess)
                        Text(
                            text = strings.privacyCardTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = strings.privacyCardBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = strings.authorCredit,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("about_author_credit")
                    )
                    Text(
                        text = "Nova v${BuildConfig.VERSION_NAME} • Offline ASR: sherpa-onnx (AI4Bharat IndicConformer int8 via NiranjanYadavIN/indicconformer-sherpa-onnx) & Alpha Cephei Vosk.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}
