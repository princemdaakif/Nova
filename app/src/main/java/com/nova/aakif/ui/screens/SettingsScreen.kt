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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsSuggest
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
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.ui.i18n.UiStrings
import com.nova.aakif.ui.theme.NovaSuccess
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.update.UpdateUiState
import com.nova.aakif.voice.VoiceProfileSummary
import com.nova.aakif.voice.WakeWordVocabResult
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider

@Composable
fun SettingsScreen(
    strings: UiStrings,
    settings: NovaSettings,
    voiceProfileSummary: VoiceProfileSummary,
    vadStatus: PackStatus,
    loadedRamSummary: String,
    wakeVocabResult: WakeWordVocabResult,
    onWakePhraseDraftChanged: (String) -> Unit,
    onSaveWakePhrase: (String) -> Unit,
    onSelectUiLanguage: (String) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleSpeakResponses: (Boolean) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit,
    onVadSensitivityChanged: (Float) -> Unit,
    onPauseTimeoutChanged: (Long) -> Unit,
    onToggleContinuousSession: (Boolean) -> Unit,
    onSessionTimeoutChanged: (Int) -> Unit,
    onDownloadVad: () -> Unit,
    onUnloadUnusedModels: () -> Unit,
    onOpenVoiceLock: () -> Unit,
    onOpenMyWords: () -> Unit,
    onOpenTools: () -> Unit,
    updateState: UpdateUiState,
    configuredRepo: String,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onOpenCommandJsonEditor: (String) -> Unit,
    onOpenSetupChecklist: () -> Unit,
    onSpeechRateChanged: (Float) -> Unit = {},
    onSpeechPitchChanged: (Float) -> Unit = {},
    onToggleHaptics: (Boolean) -> Unit = {},
    onToggleAudioChimes: (Boolean) -> Unit = {},
    onToggleVerboseAnnouncements: (Boolean) -> Unit = {},
    onToggleLargeTouchControls: (Boolean) -> Unit = {},
    onToggleScreenReaderHelpers: (Boolean) -> Unit = {},
    onTestVoiceFeedback: () -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val talkBackActive = remember(context) {
        val am = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        am?.isTouchExplorationEnabled == true
    }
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
                    if (voiceProfileSummary.enrolled) {
                        Text(
                            text = "Changing the trigger word requires re-enrolling My Voice Only.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // My Voice Only (Speaker Verification) Entry Card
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
                        Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("My Voice Only (Speaker Verification)", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = when {
                            settings.voiceProfileNeedsReenroll && voiceProfileSummary.enrolled ->
                                "Trigger word changed — re-enrollment required."
                            settings.voiceLockEnabled && voiceProfileSummary.enrolled ->
                                "Active • Encrypted on device • Strictness ${(settings.voiceLockStrictness * 100).toInt()}%"
                            voiceProfileSummary.enrolled ->
                                "Profile enrolled (Voice Lock currently paused)."
                            else -> "Enroll your voice so Nova ignores other speakers."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (settings.voiceProfileNeedsReenroll && voiceProfileSummary.enrolled) {
                            NovaWarning
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Button(
                        onClick = onOpenVoiceLock,
                        modifier = Modifier.testTag("open_voice_lock_button")
                    ) {
                        Text(if (voiceProfileSummary.enrolled) "Manage Voice Lock" else "Enroll My Voice")
                    }
                }
            }
        }

        // My Words & Dakhni Dictionary Card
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
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("My Words & Dakhni", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Map family nicknames (like Abba, Ammi) to contacts, add your own Dakhni phrases, and review remembered corrections.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenMyWords,
                        modifier = Modifier.testTag("open_my_words_button")
                    ) {
                        Text("Manage My Words")
                    }
                }
            }
        }

        // Routines, Notes & App Aliases Card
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
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Routines, Notes & App Aliases", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Create custom multi-step voice routines, per-app shortcuts (like \"insta\" for Instagram), and manage offline notes and reminders.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenTools,
                        modifier = Modifier.testTag("open_tools_button")
                    ) {
                        Text("Open Tools & Routines")
                    }
                }
            }
        }

        // Speech & Speed (VAD Sensitivity, Pause Time, RAM Unload)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Speech & Speed (VAD)", style = MaterialTheme.typography.titleMedium)
                    }

                    Column {
                        Text(
                            text = "Voice Sensitivity: ${(settings.vadSensitivity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Lower for noisy rooms; higher for quiet rooms or soft speech.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.vadSensitivity,
                            onValueChange = onVadSensitivityChanged,
                            valueRange = 0.15f..0.90f,
                            modifier = Modifier.testTag("slider_vad_sensitivity")
                        )
                    }

                    Column {
                        val pauseSec = settings.pauseTimeoutMs / 1000f
                        Text(
                            text = "Pause Wait Time: ${String.format(java.util.Locale.US, "%.1f", pauseSec)}s",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Waits before ending capture so pauses or \"umm, ahh\" don't cut you off.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.pauseTimeoutMs.toFloat(),
                            onValueChange = { onPauseTimeoutChanged(it.toLong()) },
                            valueRange = 800f..3500f,
                            modifier = Modifier.testTag("slider_pause_timeout")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (vadStatus !is PackStatus.Installed) {
                            OutlinedButton(onClick = onDownloadVad) {
                                Text("Get Silero VAD")
                            }
                        } else {
                            Text("Silero VAD Ready", color = NovaSuccess, style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.weight(1f))
                        OutlinedButton(
                            onClick = onUnloadUnusedModels,
                            modifier = Modifier.testTag("unload_models_button")
                        ) {
                            Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Free RAM")
                        }
                    }
                    if (loadedRamSummary.isNotBlank()) {
                        Text(
                            text = loadedRamSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }

        // Continuous Listening Session Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Continuous Listening", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Stay in session after opening apps",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.continuousSessionEnabled,
                            onCheckedChange = onToggleContinuousSession,
                            modifier = Modifier.testTag("switch_continuous_session")
                        )
                    }
                    Column {
                        Text(
                            text = "Session Silence Timeout: ${settings.sessionTimeoutSeconds}s",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Say \"bas\", \"stop\", or \"band karo\" to end early. Auto-ends when screen locks and pauses during phone calls.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.sessionTimeoutSeconds.toFloat(),
                            onValueChange = { onSessionTimeoutChanged(it.toInt()) },
                            valueRange = 10f..120f,
                            steps = 10,
                            enabled = settings.continuousSessionEnabled,
                            modifier = Modifier.testTag("slider_session_timeout")
                        )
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
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.HIGH_CONTRAST_DARK,
                            onClick = { onSelectThemeMode(ThemeMode.HIGH_CONTRAST_DARK) },
                            leadingIcon = { Icon(Icons.Filled.Contrast, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("High Contrast Dark") },
                            modifier = Modifier.testTag("theme_hc_dark")
                        )
                        FilterChip(
                            selected = settings.themeMode == ThemeMode.HIGH_CONTRAST_LIGHT,
                            onClick = { onSelectThemeMode(ThemeMode.HIGH_CONTRAST_LIGHT) },
                            leadingIcon = { Icon(Icons.Filled.Contrast, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("High Contrast Light") },
                            modifier = Modifier.testTag("theme_hc_light")
                        )
                    }
                }
            }
        }

        // Accessibility & Voice Feedback Controls tailored for disabled users
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("accessibility_settings_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.AccessibilityNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Accessibility & Voice Feedback", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = if (talkBackActive) "TalkBack ON" else "TalkBack OFF",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (talkBackActive) NovaSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column {
                        Text(
                            text = "Voice Speed: ${String.format(java.util.Locale.US, "%.2fx", settings.speechRate)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = settings.speechRate,
                            onValueChange = onSpeechRateChanged,
                            valueRange = 0.6f..1.6f,
                            modifier = Modifier.testTag("slider_speech_rate")
                        )
                    }

                    Column {
                        Text(
                            text = "Voice Pitch: ${String.format(java.util.Locale.US, "%.2fx", settings.speechPitch)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = settings.speechPitch,
                            onValueChange = onSpeechPitchChanged,
                            valueRange = 0.7f..1.4f,
                            modifier = Modifier.testTag("slider_speech_pitch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onTestVoiceFeedback,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_voice_feedback_button")
                        ) {
                            Text("Test Voice")
                        }
                        OutlinedButton(
                            onClick = onStopSpeaking,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("stop_voice_feedback_button")
                        ) {
                            Text("Stop Voice")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Vibration cues (wake, confirm, error)", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.hapticFeedbackEnabled,
                            onCheckedChange = onToggleHaptics,
                            modifier = Modifier.testTag("switch_haptics")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Audio wake chimes", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.audioChimesEnabled,
                            onCheckedChange = onToggleAudioChimes,
                            modifier = Modifier.testTag("switch_audio_chimes")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Detailed spoken confirmations", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.verboseAnnouncements,
                            onCheckedChange = onToggleVerboseAnnouncements,
                            modifier = Modifier.testTag("switch_verbose_announcements")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Larger touch controls (motor assist)", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.largeTouchControls,
                            onCheckedChange = onToggleLargeTouchControls,
                            modifier = Modifier.testTag("switch_large_touch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Screen reader quick bar on Home", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.screenReaderHelpersEnabled,
                            onCheckedChange = onToggleScreenReaderHelpers,
                            modifier = Modifier.testTag("switch_screen_reader_helpers")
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
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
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

        // In-App Updates Card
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
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("In-App Updates", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = when {
                            BuildConfig.DEBUG ->
                                "Installed: v${BuildConfig.VERSION_NAME} (Debug/Test build) • In-app updater is disabled in debug builds."
                            configuredRepo.isNotBlank() ->
                                "Installed: v${BuildConfig.VERSION_NAME} • Source: $configuredRepo (signature verified before install)."
                            else ->
                                "Installed: v${BuildConfig.VERSION_NAME} • GitHub repository not set in this build. Push via GitHub Actions to enable updates."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto update (daily check)", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = if (BuildConfig.DEBUG) false else settings.autoUpdateEnabled,
                            onCheckedChange = onToggleAutoUpdate,
                            enabled = !BuildConfig.DEBUG,
                            modifier = Modifier.testTag("switch_auto_update")
                        )
                    }
                    when (updateState) {
                        is UpdateUiState.Idle -> Unit
                        is UpdateUiState.Checking -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Checking latest GitHub release...", style = MaterialTheme.typography.labelMedium)
                        }
                        is UpdateUiState.UpToDate -> {
                            Text(
                                "Up to date (v${updateState.currentVersion}).",
                                color = NovaSuccess,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        is UpdateUiState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { updateState.progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Downloading Nova v${updateState.version} (${(updateState.progress * 100).toInt()}%)...",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        is UpdateUiState.Installing -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Verifying signature & installing v${updateState.version}...", style = MaterialTheme.typography.labelMedium)
                        }
                        is UpdateUiState.ReadyPrompt -> {
                            Text(updateState.message, color = NovaWarning, style = MaterialTheme.typography.bodySmall)
                        }
                        is UpdateUiState.Unavailable -> {
                            Text(updateState.message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        is UpdateUiState.Error -> {
                            Text(updateState.message, color = NovaWarning, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedButton(
                        onClick = onCheckUpdatesNow,
                        enabled = !BuildConfig.DEBUG && updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading,
                        modifier = Modifier.testTag("check_updates_button")
                    ) {
                        Text(if (BuildConfig.DEBUG) "Disabled in debug build" else "Check now")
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
                        text = "Nova v${BuildConfig.VERSION_NAME} • Offline ASR: sherpa-onnx (AI4Bharat IndicConformer, Oriserve Hinglish Whisper & OpenAI Whisper multilingual via NiranjanYadavIN/indicconformer-sherpa-onnx), Alpha Cephei Vosk & optional MediaPipe Gemma.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}
