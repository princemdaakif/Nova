package com.nova.aakif.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Translate
import com.nova.aakif.R
import com.nova.aakif.data.local.CommandHistoryEntity
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.ui.CommandPreviewResult
import com.nova.aakif.ui.components.LanguagePickerSheet
import com.nova.aakif.ui.i18n.UiStrings
import com.nova.aakif.ui.theme.LocalHighContrast
import com.nova.aakif.ui.theme.LocalLargeTouchControls
import com.nova.aakif.ui.theme.NovaSuccess
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.voice.TtsStatus
import com.nova.aakif.voice.VoiceEngineState
import com.nova.aakif.voice.VoiceUiRuntimeState
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(
    strings: UiStrings,
    settings: NovaSettings,
    voiceState: VoiceUiRuntimeState,
    packStatuses: Map<String, PackStatus>,
    voskStatuses: Map<String, PackStatus> = emptyMap(),
    history: List<CommandHistoryEntity>,
    ttsStatus: TtsStatus,
    isAccessibilityConnected: Boolean,
    voiceLockBadge: String = "",
    commandPreview: CommandPreviewResult? = null,
    onMicTap: () -> Unit,
    onToggleService: () -> Unit,
    onToggleMute: () -> Unit = {},
    onDownloadVosk: () -> Unit = {},
    onCancelVoskDownload: () -> Unit = {},
    onSelectSpeechLanguage: (String) -> Unit,
    onRunTypedCommand: (String) -> Unit,
    onPreviewCommand: (String) -> Unit = {},
    onClearCommandPreview: () -> Unit = {},
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onPickDisambiguation: (Int) -> Unit,
    onOpenLanguages: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenVoiceLock: () -> Unit = {},
    onInstallTtsVoice: () -> Unit,
    onDismissTtsMissing: () -> Unit,
    onDeleteHistoryItem: (Long) -> Unit,
    onEditHistoryItem: (originalHeard: String, correctedCommand: String) -> Unit = { _, _ -> },
    onClearHistory: () -> Unit,
    onDownloadSherpaLanguage: (String) -> Unit = {},
    onReadScreenAloud: () -> Unit = {},
    onRepeatLastReply: () -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    onShowItemNumbers: () -> Unit = {},
    visualizerContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var typedQuery by remember { mutableStateOf("") }
    var showLanguageSheet by remember { mutableStateOf(false) }
    val isHighContrast = LocalHighContrast.current
    val activeLangLabel = if (settings.activeSpeechLanguage == MIXED_LANGUAGE_CODE) {
        "Mixed (EN/HI/UR/Dakhni)"
    } else {
        val activeLang = LanguageCatalog.byCode(settings.activeSpeechLanguage)
        "${activeLang.nativeName} (${activeLang.englishName})"
    }

    val installedLangs = remember(packStatuses) {
        LanguageCatalog.allLanguages.filter { lang ->
            lang.code == "en" || (packStatuses[lang.code] as? PackStatus.Installed)?.verified == true
        }
    }

    if (showLanguageSheet) {
        LanguagePickerSheet(
            activeLanguageCode = settings.activeSpeechLanguage,
            packStatuses = packStatuses,
            onSelectLanguage = onSelectSpeechLanguage,
            onDownloadLanguage = onDownloadSherpaLanguage,
            onOpenLanguageManager = onOpenLanguages,
            onDismiss = { showLanguageSheet = false }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Author credit + Status badge
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_nova_icon),
                        contentDescription = strings.appName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                    )
                    Column {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.authorCredit,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("home_author_credit")
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isAccessibilityConnected) {
                        NovaSuccess.copy(alpha = 0.14f)
                    } else {
                        NovaWarning.copy(alpha = 0.16f)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onOpenSetup() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Accessibility Status",
                            tint = if (isAccessibilityConnected) NovaSuccess else NovaWarning,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isAccessibilityConnected) "Screen Ready" else "Setup Needed",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isAccessibilityConnected) NovaSuccess else NovaWarning
                        )
                    }
                }
            }
        }

        // Mic Hero Card
        item {
            val anyVoskInstalled = voskStatuses.values.any { it is PackStatus.Installed && it.verified }
            val activeVoskStatus = voskStatuses[settings.voskVariant.id] ?: PackStatus.NotInstalled
            MicHeroCard(
                strings = strings,
                settings = settings,
                voiceState = voiceState,
                voiceLockBadge = voiceLockBadge,
                anyVoskInstalled = anyVoskInstalled,
                activeVoskStatus = activeVoskStatus,
                onMicTap = onMicTap,
                onToggleService = onToggleService,
                onToggleMute = onToggleMute,
                onDownloadVosk = onDownloadVosk,
                onCancelVoskDownload = onCancelVoskDownload,
                onOpenVoiceLock = onOpenVoiceLock,
                onOpenLanguages = onOpenLanguages,
                visualizerContent = visualizerContent
            )
        }

        // Screen Reader & Accessibility Quick Helpers Bar
        if (settings.screenReaderHelpersEnabled) {
            item {
                AccessibilityQuickBar(
                    isSpeaking = ttsStatus.isSpeaking,
                    onReadScreenAloud = onReadScreenAloud,
                    onRepeatOrStop = {
                        if (ttsStatus.isSpeaking) onStopSpeaking() else onRepeatLastReply()
                    },
                    onShowItemNumbers = onShowItemNumbers
                )
            }
        }

        // Active Speech Language selector strip (English + 22 scheduled Indian languages)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${strings.speechLanguageLabel}: $activeLangLabel",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                    TextButton(
                        onClick = { showLanguageSheet = true },
                        modifier = Modifier.testTag("home_all_23_languages_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Translate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("All 23")
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all_23_chip") {
                        FilterChip(
                            selected = false,
                            onClick = { showLanguageSheet = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Translate,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("English + 22 Indian") },
                            modifier = Modifier.testTag("speech_chip_all_23")
                        )
                    }
                    items(installedLangs, key = { it.code }) { lang ->
                        FilterChip(
                            selected = settings.activeSpeechLanguage == lang.code,
                            onClick = { onSelectSpeechLanguage(lang.code) },
                            label = { Text("${lang.nativeName} (${lang.code})") },
                            modifier = Modifier.testTag("speech_chip_${lang.code}")
                        )
                    }
                }
            }
        }

        // Pending confirmation card (Call, SMS, WhatsApp, Delete/Pay/Buy)
        voiceState.pendingConfirmation?.let { pending ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = "Confirmation required",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = pending.summary,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onConfirmPending,
                                modifier = Modifier.testTag("confirm_yes_button")
                            ) {
                                Text(strings.confirmYes)
                            }
                            OutlinedButton(
                                onClick = onCancelPending,
                                modifier = Modifier.testTag("confirm_no_button")
                            ) {
                                Text(strings.confirmNo)
                            }
                        }
                    }
                }
            }
        }

        // Disambiguation card ("Which app / contact did you mean?")
        voiceState.disambiguation?.let { disambig ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = disambig.prompt,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        disambig.optionLabels.forEachIndexed { idx, label ->
                            FilledTonalButton(
                                onClick = { onPickDisambiguation(idx + 1) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("disambig_option_${idx + 1}")
                            ) {
                                Text("${idx + 1}. $label")
                            }
                        }
                        TextButton(onClick = onCancelPending) {
                            Text(strings.confirmNo)
                        }
                    }
                }
            }
        }

        // Missing Offline TTS Voice banner
        if (ttsStatus.missingVoiceForLanguage != null) {
            item {
                AnimatedVisibility(visible = true) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = strings.missingTtsTitle,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${strings.missingTtsTitle} (${ttsStatus.missingVoiceForLanguage.orEmpty()})",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = ttsStatus.lastSpokenText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = onInstallTtsVoice,
                                modifier = Modifier.testTag("install_tts_voice_button")
                            ) {
                                Text(strings.installVoice)
                            }
                            IconButton(onClick = onDismissTtsMissing) {
                                Icon(Icons.Filled.Close, contentDescription = "Dismiss")
                            }
                        }
                    }
                }
            }
        }

        // Built-in Text Command Tester (Dry Run planner preview + real Run with confirmations)
        item {
            CommandTesterCard(
                hint = strings.typeCommandHint,
                runLabel = strings.runCommand,
                typedQuery = typedQuery,
                onQueryChange = {
                    typedQuery = it
                    if (it.isBlank()) onClearCommandPreview()
                },
                preview = commandPreview,
                onDryRun = { onPreviewCommand(typedQuery) },
                onRun = {
                    if (typedQuery.isNotBlank()) {
                        onRunTypedCommand(typedQuery)
                        typedQuery = ""
                    }
                },
                onDismissPreview = onClearCommandPreview
            )
        }

        // History header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.historyTitle,
                    style = MaterialTheme.typography.titleLarge
                )
                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_history_button")
                    ) {
                        Text(strings.clearHistory)
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = strings.noHistoryYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(history, key = { it.id }) { item ->
                HistoryRowCard(
                    item = item,
                    onEdit = { corrected -> onEditHistoryItem(item.rawUtterance, corrected) },
                    onDelete = { onDeleteHistoryItem(item.id) }
                )
            }
        }
    }
}

@Composable
private fun CommandTesterCard(
    hint: String,
    runLabel: String,
    typedQuery: String,
    onQueryChange: (String) -> Unit,
    preview: CommandPreviewResult?,
    onDryRun: () -> Unit,
    onRun: () -> Unit,
    onDismissPreview: () -> Unit
) {
    val samples = remember {
        listOf(
            "WhatsApp kholo",
            "Abba ku call karo",
            "وائی فائی بند کرو",
            "Brightness kam karo"
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("command_tester_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Science,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Test a Command",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(samples) { sample ->
                    FilterChip(
                        selected = typedQuery == sample,
                        onClick = { onQueryChange(sample) },
                        label = { Text(sample, maxLines = 1) }
                    )
                }
            }

            OutlinedTextField(
                value = typedQuery,
                onValueChange = onQueryChange,
                placeholder = { Text(hint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onRun() }),
                trailingIcon = {
                    if (typedQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear command")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("typed_command_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDryRun,
                    enabled = typedQuery.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dry_run_command_button")
                ) {
                    Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dry Run")
                }
                Button(
                    onClick = onRun,
                    enabled = typedQuery.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("run_typed_command_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(runLabel)
                }
            }

            if (preview != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("command_preview_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Dry Run Preview (no actions executed)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissPreview) {
                                Icon(Icons.Filled.Close, contentDescription = "Dismiss preview", modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = "Script: ${preview.primaryScript}" +
                                (if (preview.isCodeSwitched) " (Mixed)" else "") +
                                " • TTS: ${preview.ttsLocaleTag}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Cleaned: \"${preview.cleanedText}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (preview.plannedSteps.isEmpty()) {
                            Text(
                                text = "No matching action plan found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = NovaWarning
                            )
                        } else {
                            preview.plannedSteps.forEach { step ->
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MicHeroCard(
    strings: UiStrings,
    settings: NovaSettings,
    voiceState: VoiceUiRuntimeState,
    voiceLockBadge: String,
    anyVoskInstalled: Boolean,
    activeVoskStatus: PackStatus,
    onMicTap: () -> Unit,
    onToggleService: () -> Unit,
    onToggleMute: () -> Unit,
    onDownloadVosk: () -> Unit,
    onCancelVoskDownload: () -> Unit,
    onOpenVoiceLock: () -> Unit,
    onOpenLanguages: () -> Unit,
    visualizerContent: @Composable () -> Unit = {}
) {
    val isHighContrast = LocalHighContrast.current
    val largeTouch = LocalLargeTouchControls.current
    val isCapturing = voiceState.engineState == VoiceEngineState.CAPTURING_COMMAND ||
        voiceState.engineState == VoiceEngineState.PROCESSING
    // Only run the infinite pulse animation during active capture/session so idle scrolling stays 60-120fps.
    val showPulse = isCapturing || voiceState.isSessionActive
    val micContainerSize = if (largeTouch) 152.dp else 136.dp
    val micButtonSize = if (largeTouch) 112.dp else 96.dp

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = if (isHighContrast) BorderStroke(2.dp, MaterialTheme.colorScheme.outline) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHighContrast) 0.dp else 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(micContainerSize)
            ) {
                if (showPulse) {
                    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
                    val pulseScale by pulseTransition.animateFloat(
                        initialValue = 1f,
                        targetValue = if (isCapturing) 1.12f else 1.03f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = if (isCapturing) 650 else 1600, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulseScale"
                    )
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(
                                    alpha = if (isCapturing) 0.22f else 0.12f
                                )
                            )
                    )
                } else if (voiceState.isServiceRunning) {
                    // Static armed halo (zero animation overhead while waiting for "Nova")
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(micButtonSize)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary
                                )
                            )
                        )
                        .clickable { onMicTap() }
                        .testTag("home_mic_button")
                ) {
                    Icon(
                        imageVector = if (isCapturing) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                        contentDescription = strings.tapToSpeak,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(if (largeTouch) 48.dp else 42.dp)
                    )
                }
            }

            Text(
                text = if (isCapturing) strings.listening else voiceState.statusDetail,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )

            // Live offline voice assistant visualizer (Vosk + Sherpa-ONNX status & reactive waveform)
            visualizerContent()

            if (voiceState.partialTranscript.isNotBlank()) {
                Text(
                    text = "\"${voiceState.partialTranscript}\"",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (voiceState.lastCleanedTranscript.isNotBlank() || voiceState.lastResponse.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (voiceState.lastCleanedTranscript.isNotBlank()) {
                        Text(
                            text = "You: \"${voiceState.lastCleanedTranscript}\"",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    if (voiceState.lastResponse.isNotBlank()) {
                        Text(
                            text = "Nova: ${voiceState.lastResponse}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (voiceLockBadge.isNotBlank() || voiceState.lastVoiceBadge.isNotBlank()) {
                val badgeText = voiceState.lastVoiceBadge.ifBlank { voiceLockBadge }
                val isWarnBadge = badgeText.contains("Unsure") ||
                    badgeText.contains("Re-enroll") ||
                    badgeText.contains("mismatch", ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isWarnBadge) {
                        NovaWarning.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onOpenVoiceLock() }
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isWarnBadge) {
                            NovaWarning
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (voiceState.isPausedForCall || voiceState.isSessionActive) {
                val pillText = if (voiceState.isPausedForCall) {
                    "Listening paused during phone call"
                } else {
                    "Session active • ${voiceState.sessionSecondsRemaining}s (say \"bas\" to stop)"
                }
                val isCall = voiceState.isPausedForCall
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isCall) NovaWarning.copy(alpha = 0.16f) else NovaSuccess.copy(alpha = 0.15f),
                    modifier = Modifier.testTag("home_session_badge")
                ) {
                    Text(
                        text = pillText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCall) NovaWarning else NovaSuccess,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Foreground Wake Word Service controls (Start/Stop + Joyride-style Mute/Unmute)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (voiceState.isServiceRunning) {
                    FilledTonalButton(
                        onClick = onToggleMute,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (voiceState.isMicMuted) {
                                NovaWarning.copy(alpha = 0.24f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                        ),
                        modifier = Modifier.testTag("toggle_mute_mic_button")
                    ) {
                        Icon(
                            imageVector = if (voiceState.isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = null,
                            tint = if (voiceState.isMicMuted) NovaWarning else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (voiceState.isMicMuted) "Unmute" else "Mute")
                    }
                }

                FilledTonalButton(
                    onClick = onToggleService,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (voiceState.isServiceRunning) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ),
                    modifier = Modifier.testTag("toggle_wake_service_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.isServiceRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (voiceState.isServiceRunning) {
                            strings.stopWakeService
                        } else {
                            "${strings.startWakeService} (\"${settings.wakeWord}\")"
                        }
                    )
                }
            }

            if (!anyVoskInstalled) {
                val sizeMb = settings.voskVariant.expectedZipBytes / (1024L * 1024L)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_vosk_missing_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (activeVoskStatus) {
                            is PackStatus.Downloading -> {
                                val pct = (activeVoskStatus.progress * 100).toInt().coerceIn(0, 100)
                                Text(
                                    text = "Downloading offline wake pack… $pct%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LinearProgressIndicator(
                                    progress = { activeVoskStatus.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = onCancelVoskDownload,
                                        modifier = Modifier.testTag("home_cancel_vosk_download_btn")
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }
                            is PackStatus.Verifying -> {
                                Text(
                                    text = activeVoskStatus.message.ifBlank { "Setting up wake pack…" },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            is PackStatus.Error -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = activeVoskStatus.message.ifBlank { "Wake pack download failed." },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onDownloadVosk,
                                        modifier = Modifier.testTag("home_retry_vosk_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry (~${sizeMb} MB)")
                                    }
                                    TextButton(onClick = onOpenLanguages) {
                                        Text("More Packs")
                                    }
                                }
                            }
                            else -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = NovaWarning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Install the one-time offline wake pack (~${sizeMb} MB) so \"${settings.wakeWord}\" activates hands-free.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onDownloadVosk,
                                        modifier = Modifier.testTag("home_download_vosk_cta")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Download Now")
                                    }
                                    TextButton(
                                        onClick = onOpenLanguages,
                                        modifier = Modifier.testTag("home_open_packs_for_vosk_btn")
                                    ) {
                                        Text("Languages")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessibilityQuickBar(
    isSpeaking: Boolean,
    onReadScreenAloud: () -> Unit,
    onRepeatOrStop: () -> Unit,
    onShowItemNumbers: () -> Unit
) {
    val isHighContrast = LocalHighContrast.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isHighContrast) 2.dp else 1.dp,
            color = if (isHighContrast) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("accessibility_quick_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AccessibilityNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Accessibility & Screen Reader Helpers",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onReadScreenAloud,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("a11y_read_screen_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Read", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onRepeatOrStop,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("a11y_repeat_stop_btn")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Filled.Stop else Icons.Filled.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSpeaking) "Stop" else "Repeat", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onShowItemNumbers,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("a11y_numbers_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FormatListNumbered,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Numbers", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun HistoryRowCard(
    item: CommandHistoryEntity,
    onEdit: (String) -> Unit,
    onDelete: () -> Unit
) {
    var showEditDialog by remember(item.id) { mutableStateOf(false) }
    var draftText by remember(item.id, item.rawUtterance) { mutableStateOf(item.rawUtterance) }

    val timeText = remember(item.timestampMs) {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.timestampMs))
    }

    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Fix & Learn Command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Edit what you actually meant. Nova will remember the correction locally and re-run it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        label = { Text("Corrected command") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_history_input_${item.id}")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = draftText.trim()
                        if (trimmed.isNotEmpty()) {
                            onEdit(trimmed)
                        }
                        showEditDialog = false
                    },
                    enabled = draftText.trim().isNotEmpty(),
                    modifier = Modifier.testTag("save_edit_history_${item.id}")
                ) {
                    Text("Save & Run")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (item.succeeded) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = if (item.succeeded) "Succeeded" else "Failed",
                tint = if (item.succeeded) NovaSuccess else NovaWarning,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.cleanedUtterance.ifBlank { item.rawUtterance },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.actionSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.languageCode.uppercase()} • ${item.engineUsed} • $timeText",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            IconButton(
                onClick = {
                    draftText = item.rawUtterance
                    showEditDialog = true
                },
                modifier = Modifier.testTag("edit_history_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Edit and learn command",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_history_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "Delete history entry",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
