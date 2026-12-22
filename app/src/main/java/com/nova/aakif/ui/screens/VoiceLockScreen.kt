package com.nova.aakif.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.SileroVadModelInfo
import com.nova.aakif.data.model.SpeakerModelVariant
import com.nova.aakif.data.model.formatByteSize
import com.nova.aakif.ui.theme.NovaSuccess
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.voice.BiometricGate
import com.nova.aakif.voice.VoiceMatchDecision
import com.nova.aakif.voice.VoiceMatchResult
import com.nova.aakif.voice.VoiceProfileSummary
import kotlinx.coroutines.launch

private data class EnrollPrompt(
    val id: String,
    val title: String,
    val sampleText: String,
    val isNoisy: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceLockScreen(
    settings: NovaSettings,
    profileSummary: VoiceProfileSummary,
    speakerStatuses: Map<String, PackStatus>,
    vadStatus: PackStatus,
    isRecording: Boolean,
    recordingLevel: Float,
    lastTestResult: VoiceMatchResult?,
    onDownloadSpeakerModel: (SpeakerModelVariant) -> Unit,
    onDeleteSpeakerModel: (SpeakerModelVariant) -> Unit,
    onSelectSpeakerModel: (SpeakerModelVariant) -> Unit,
    onDownloadVad: () -> Unit,
    onCancelDownload: (String) -> Unit,
    onRecordEmbedding: suspend () -> Result<FloatArray>,
    onSaveProfile: (List<String>, List<FloatArray>, List<FloatArray>, (Boolean, String) -> Unit) -> Unit,
    onTestVoice: () -> Unit,
    onToggleVoiceLock: (Boolean) -> Unit,
    onChangeStrictness: (Float) -> Unit,
    onDeleteProfile: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()

    var settingsUnlocked by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var isErrorNotice by remember { mutableStateOf(false) }

    var showEnrollWizard by remember { mutableStateOf(!profileSummary.enrolled || settings.voiceProfileNeedsReenroll) }
    val selectedLangs = remember {
        mutableStateListOf<String>().apply {
            add("en")
            if (settings.activeSpeechLanguage != "en") add(settings.activeSpeechLanguage)
        }
    }
    val quietEmbeddings = remember { mutableStateListOf<FloatArray>() }
    val noisyEmbeddings = remember { mutableStateListOf<FloatArray>() }
    val completedPromptIds = remember { mutableStateListOf<String>() }

    val activeModel = settings.speakerModelVariant
    val activeModelStatus = speakerStatuses[activeModel.id] ?: PackStatus.NotInstalled
    val isModelInstalled = activeModelStatus is PackStatus.Installed && activeModelStatus.verified

    val enrollPrompts = remember(settings.wakeWord) {
        listOf(
            EnrollPrompt("q1", "Quiet — Trigger word", "\"${settings.wakeWord}\"", false),
            EnrollPrompt("q2", "Quiet — Sentence 1", "\"Open WhatsApp and show numbers\"", false),
            EnrollPrompt("q3", "Quiet — Sentence 2", "\"Yes, confirm my request\"", false),
            EnrollPrompt("n1", "Noisy — Trigger word", "\"${settings.wakeWord}\" (with background noise)", true),
            EnrollPrompt("n2", "Noisy — Sentence", "\"Turn on Wi-Fi and raise brightness\" (noisy room)", true)
        )
    }

    fun requireAuth(reason: String, action: () -> Unit) {
        if (settingsUnlocked) {
            action()
            return
        }
        if (activity == null) {
            isErrorNotice = true
            statusNotice = "Authentication prompt unavailable."
            return
        }
        BiometricGate.authenticate(
            activity = activity,
            title = "Unlock Voice Lock Settings",
            subtitle = reason,
            onSuccess = {
                settingsUnlocked = true
                isErrorNotice = false
                statusNotice = "Identity verified."
                action()
            },
            onError = { err ->
                isErrorNotice = true
                statusNotice = err
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Voice Only") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("voice_lock_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Status Banner
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            settings.voiceProfileNeedsReenroll && profileSummary.enrolled ->
                                MaterialTheme.colorScheme.tertiaryContainer
                            settings.voiceLockEnabled && profileSummary.enrolled ->
                                MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (settings.voiceProfileNeedsReenroll && profileSummary.enrolled) {
                                    Icons.Filled.Warning
                                } else {
                                    Icons.Filled.Shield
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = when {
                                    settings.voiceProfileNeedsReenroll && profileSummary.enrolled ->
                                        "Re-enrollment Required"
                                    profileSummary.enrolled && settings.voiceLockEnabled ->
                                        "Voice Lock Active"
                                    profileSummary.enrolled ->
                                        "Voice Profile Ready (Lock Paused)"
                                    else -> "Not Enrolled Yet"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (settings.voiceProfileNeedsReenroll && profileSummary.enrolled) {
                                "Your trigger word changed to \"${settings.wakeWord}\". Re-record your voice samples so Nova verifies the new wake phrase."
                            } else if (profileSummary.enrolled) {
                                "Trigger: \"${profileSummary.triggerWord}\" • ${profileSummary.totalSamples} samples (${profileSummary.quietSampleCount} quiet, ${profileSummary.noisySampleCount} noisy) • Encrypted on device."
                            } else {
                                "Nova verifies your voice on the wake word, every command, and every confirmation (including \"Yes\"). Other voices are silently ignored."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Note: Risky actions (calls, messages, deleting, security settings) also require your phone to be unlocked.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }

            statusNotice?.let { notice ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isErrorNotice) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            NovaSuccess.copy(alpha = 0.14f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = notice,
                            color = if (isErrorNotice) MaterialTheme.colorScheme.onErrorContainer else NovaSuccess,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Speaker Embedding Model Card + Silero VAD
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Offline Speaker Model",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpeakerModelVariant.entries.forEach { variant ->
                                FilterChip(
                                    selected = settings.speakerModelVariant == variant,
                                    onClick = { onSelectSpeakerModel(variant) },
                                    label = {
                                        Text(
                                            if (variant == SpeakerModelVariant.WESPEAKER_RESNET34) "ResNet34 (25 MB)"
                                            else "TitaNet (38 MB)"
                                        )
                                    }
                                )
                            }
                        }

                        when (activeModelStatus) {
                            PackStatus.NotInstalled, is PackStatus.Error -> {
                                if (activeModelStatus is PackStatus.Error) {
                                    Text(activeModelStatus.message, color = MaterialTheme.colorScheme.error)
                                }
                                Button(
                                    onClick = { onDownloadSpeakerModel(activeModel) },
                                    modifier = Modifier.testTag("download_speaker_model_button")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download ${formatByteSize(activeModel.expectedBytes)}")
                                }
                            }
                            is PackStatus.Downloading -> {
                                LinearProgressIndicator(progress = { activeModelStatus.progress }, modifier = Modifier.fillMaxWidth())
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${(activeModelStatus.progress * 100).toInt()}% • ${formatByteSize(activeModelStatus.bytesRead)}")
                                    TextButton(onClick = { onCancelDownload(activeModel.id) }) { Text("Cancel") }
                                }
                            }
                            is PackStatus.Verifying -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(activeModelStatus.message)
                            }
                            is PackStatus.Installed -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = NovaSuccess)
                                        Text("Installed (${formatByteSize(activeModelStatus.sizeBytes)})", color = NovaSuccess)
                                    }
                                    TextButton(onClick = { onDeleteSpeakerModel(activeModel) }) { Text("Delete") }
                                }
                            }
                        }

                        // Compact Silero VAD download row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Silero VAD (${formatByteSize(SileroVadModelInfo.EXPECTED_BYTES)})", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = if (vadStatus is PackStatus.Installed) "Installed — skips silence & noise" else "Recommended for better noise filtering",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (vadStatus is PackStatus.Installed) NovaSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (vadStatus !is PackStatus.Installed) {
                                TextButton(
                                    onClick = onDownloadVad,
                                    modifier = Modifier.testTag("download_vad_button")
                                ) {
                                    Text("Get")
                                }
                            }
                        }
                    }
                }
            }

            // Protected Controls (Require Fingerprint or Screen Lock)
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
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (settingsUnlocked) Icons.Filled.Lock else Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text("Protected Voice Lock Controls", style = MaterialTheme.typography.titleMedium)
                            }
                            if (!settingsUnlocked) {
                                TextButton(
                                    onClick = { requireAuth("Confirm identity to modify Voice Lock.") {} },
                                    modifier = Modifier.testTag("unlock_voice_lock_settings")
                                ) {
                                    Text("Unlock")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Voice Lock", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "Silently ignore other voices on wake word & commands",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.voiceLockEnabled,
                                enabled = profileSummary.enrolled && isModelInstalled,
                                onCheckedChange = { target ->
                                    requireAuth("Verify identity to change Voice Lock.") {
                                        onToggleVoiceLock(target)
                                    }
                                },
                                modifier = Modifier.testTag("switch_voice_lock_enabled")
                            )
                        }

                        Column {
                            Text(
                                text = "Strictness: ${(settings.voiceLockStrictness * 100).toInt()}% (higher = stricter)",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Slider(
                                value = settings.voiceLockStrictness,
                                onValueChange = { value ->
                                    if (settingsUnlocked) {
                                        onChangeStrictness(value)
                                    }
                                },
                                onValueChangeFinished = {
                                    if (!settingsUnlocked) {
                                        requireAuth("Verify identity to adjust strictness.") {}
                                    }
                                },
                                valueRange = 0.40f..0.85f,
                                modifier = Modifier.testTag("slider_voice_lock_strictness")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    requireAuth("Verify identity to re-record your voice profile.") {
                                        quietEmbeddings.clear()
                                        noisyEmbeddings.clear()
                                        completedPromptIds.clear()
                                        showEnrollWizard = true
                                    }
                                },
                                modifier = Modifier.testTag("rerecord_profile_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Re-record")
                            }
                            OutlinedButton(
                                onClick = {
                                    requireAuth("Verify identity to delete your encrypted voice profile.") {
                                        onDeleteProfile()
                                        showEnrollWizard = true
                                    }
                                },
                                enabled = profileSummary.enrolled,
                                modifier = Modifier.testTag("delete_profile_button")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Delete Profile")
                            }
                        }
                    }
                }
            }

            // Test My Voice Card
            if (profileSummary.enrolled && isModelInstalled) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Test My Voice", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (isRecording) {
                                LinearProgressIndicator(progress = { recordingLevel }, modifier = Modifier.fillMaxWidth())
                            }
                            lastTestResult?.let { res ->
                                val tint = when (res.decision) {
                                    VoiceMatchDecision.MATCH -> NovaSuccess
                                    VoiceMatchDecision.UNSURE -> NovaWarning
                                    else -> MaterialTheme.colorScheme.error
                                }
                                Text(
                                    text = "${res.message} (threshold ${(res.threshold * 100).toInt()}%)",
                                    color = tint,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            FilledTonalButton(
                                onClick = onTestVoice,
                                enabled = !isRecording,
                                modifier = Modifier.testTag("test_my_voice_button")
                            ) {
                                Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isRecording) "Listening..." else "Speak to Test")
                            }
                        }
                    }
                }
            }

            // Enrollment Wizard
            if (showEnrollWizard) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Enroll Your Voice",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Choose your languages and record both quiet and noisy clips. Only encrypted embeddings are saved locally.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(LanguageCatalog.allLanguages, key = { it.code }) { lang ->
                                    val sel = lang.code in selectedLangs
                                    FilterChip(
                                        selected = sel,
                                        onClick = {
                                            if (sel && selectedLangs.size > 1) selectedLangs.remove(lang.code)
                                            else if (!sel) selectedLangs.add(lang.code)
                                        },
                                        label = { Text("${lang.nativeName} (${lang.code})") }
                                    )
                                }
                            }

                            if (isRecording) {
                                LinearProgressIndicator(progress = { recordingLevel }, modifier = Modifier.fillMaxWidth())
                            }

                            enrollPrompts.forEach { prompt ->
                                val done = prompt.id in completedPromptIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (done) NovaSuccess.copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prompt.title, style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                prompt.sampleText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        FilledTonalButton(
                                            enabled = isModelInstalled && !isRecording,
                                            onClick = {
                                                scope.launch {
                                                    val res = onRecordEmbedding()
                                                    res.onSuccess { emb ->
                                                        if (prompt.isNoisy) noisyEmbeddings.add(emb)
                                                        else quietEmbeddings.add(emb)
                                                        if (prompt.id !in completedPromptIds) {
                                                            completedPromptIds.add(prompt.id)
                                                        }
                                                        isErrorNotice = false
                                                        statusNotice = "Captured ${prompt.title}."
                                                    }.onFailure { err ->
                                                        isErrorNotice = true
                                                        statusNotice = err.message ?: "Recording failed."
                                                    }
                                                }
                                            },
                                            modifier = Modifier.testTag("enroll_btn_${prompt.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.Mic,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (done) "Redo" else "Record")
                                        }
                                    }
                                }
                            }

                            Button(
                                enabled = (quietEmbeddings.size + noisyEmbeddings.size) >= 2 && isModelInstalled,
                                onClick = {
                                    onSaveProfile(
                                        selectedLangs.toList(),
                                        quietEmbeddings.toList(),
                                        noisyEmbeddings.toList()
                                    ) { ok, msg ->
                                        isErrorNotice = !ok
                                        statusNotice = msg
                                        if (ok) showEnrollWizard = false
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("save_voice_profile_button")
                            ) {
                                Text("Encrypt & Save Voice Profile (${quietEmbeddings.size + noisyEmbeddings.size}/5)")
                            }
                        }
                    }
                }
            }
        }
    }
}
