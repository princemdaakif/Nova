package com.nova.aakif.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.LanguageInfo
import com.nova.aakif.data.model.MixedAsrModelVariant
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.SileroVadModelInfo
import com.nova.aakif.data.model.SpeakerModelVariant
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.data.model.formatByteSize
import com.nova.aakif.data.repository.BundleDownloadState
import com.nova.aakif.data.repository.NetworkKind
import com.nova.aakif.ui.i18n.UiStrings
import com.nova.aakif.ui.theme.NovaSuccess
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.voice.ModelComparisonResult

@Composable
fun LanguagesScreen(
    strings: UiStrings,
    settings: NovaSettings,
    packStatuses: Map<String, PackStatus>,
    voskStatuses: Map<String, PackStatus>,
    mixedStatuses: Map<String, PackStatus>,
    speakerStatuses: Map<String, PackStatus> = emptyMap(),
    vadStatus: PackStatus = PackStatus.NotInstalled,
    bundleState: BundleDownloadState = BundleDownloadState(),
    comparisonResults: List<ModelComparisonResult>,
    isComparingModels: Boolean,
    freeStorageBytes: Long,
    onCheckNetwork: () -> NetworkKind = { NetworkKind.WIFI },
    onDownloadRecommendedBundle: () -> Unit = {},
    onCancelRecommendedBundle: () -> Unit = {},
    onDownloadSherpa: (String) -> Unit,
    onVerifySherpa: (String) -> Unit,
    onDeleteSherpa: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onSetActiveSpeechLanguage: (String) -> Unit,
    onDownloadVosk: (VoskVariant) -> Unit,
    onDeleteVosk: (VoskVariant) -> Unit,
    onSelectVoskVariant: (VoskVariant) -> Unit,
    onDownloadMixed: (MixedAsrModelVariant) -> Unit,
    onDeleteMixed: (MixedAsrModelVariant) -> Unit,
    onSelectMixedVariant: (MixedAsrModelVariant) -> Unit,
    onActivateMixedMode: () -> Unit,
    onCompareModels: () -> Unit,
    onToggleGemma: (Boolean) -> Unit,
    onImportGemmaUri: (android.net.Uri, String) -> Unit,
    onClearGemma: () -> Unit,
    onEditCommandsJson: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var filterText by remember { mutableStateOf("") }

    val filteredLanguages = remember(filterText) {
        val q = filterText.trim().lowercase()
        if (q.isEmpty()) {
            LanguageCatalog.allLanguages
        } else {
            LanguageCatalog.allLanguages.filter {
                it.englishName.lowercase().contains(q) ||
                    it.nativeName.lowercase().contains(q) ||
                    it.code.lowercase().contains(q) ||
                    it.script.lowercase().contains(q)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = strings.languagesTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${strings.freeStorageLabel}: ${formatByteSize(freeStorageBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // One-tap Recommended Mixed Bundle (Wi-Fi checked)
        item {
            RecommendedMixedBundleCard(
                voskStatuses = voskStatuses,
                mixedStatuses = mixedStatuses,
                speakerStatuses = speakerStatuses,
                vadStatus = vadStatus,
                bundleState = bundleState,
                onCheckNetwork = onCheckNetwork,
                onDownloadBundle = onDownloadRecommendedBundle,
                onCancelBundle = onCancelRecommendedBundle
            )
        }

        // Mixed Language Mode (English + Hindi + Urdu + Dakhni) & Optional On-Device Gemma
        item {
            MixedLanguageModelsCard(
                settings = settings,
                mixedStatuses = mixedStatuses,
                comparisonResults = comparisonResults,
                isComparing = isComparingModels,
                onDownload = onDownloadMixed,
                onDelete = onDeleteMixed,
                onCancel = onCancelDownload,
                onSelectVariant = onSelectMixedVariant,
                onActivateMixed = onActivateMixedMode,
                onCompareModels = onCompareModels,
                onToggleGemma = onToggleGemma,
                onImportGemmaUri = onImportGemmaUri,
                onClearGemma = onClearGemma
            )
        }

        // Vosk English Offline Wake Word & Fallback STT Card
        item {
            VoskWakePackCard(
                settings = settings,
                voskStatuses = voskStatuses,
                onSelectVariant = onSelectVoskVariant,
                onDownload = onDownloadVosk,
                onDelete = onDeleteVosk,
                onCancel = onCancelDownload
            )
        }

        // Search filter for 23 languages
        item {
            OutlinedTextField(
                value = filterText,
                onValueChange = { filterText = it },
                placeholder = { Text("Search 23 languages (e.g. Hindi, বাংলা, Tamil, Urdu)...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("languages_search_input")
            )
        }

        items(filteredLanguages, key = { it.code }) { lang ->
            val status = packStatuses[lang.code] ?: PackStatus.NotInstalled
            SherpaLanguageCard(
                strings = strings,
                lang = lang,
                status = status,
                isActive = settings.activeSpeechLanguage == lang.code,
                onDownload = { onDownloadSherpa(lang.code) },
                onVerify = { onVerifySherpa(lang.code) },
                onDelete = { onDeleteSherpa(lang.code) },
                onCancel = { onCancelDownload(lang.code) },
                onSetActive = { onSetActiveSpeechLanguage(lang.code) },
                onEditJson = { onEditCommandsJson(lang.code) }
            )
        }
    }
}

@Composable
private fun RecommendedMixedBundleCard(
    voskStatuses: Map<String, PackStatus>,
    mixedStatuses: Map<String, PackStatus>,
    speakerStatuses: Map<String, PackStatus>,
    vadStatus: PackStatus,
    bundleState: BundleDownloadState,
    onCheckNetwork: () -> NetworkKind,
    onDownloadBundle: () -> Unit,
    onCancelBundle: () -> Unit
) {
    var showMobileDataDialog by remember { mutableStateOf(false) }
    var networkWarning by remember { mutableStateOf<String?>(null) }

    val items = remember(voskStatuses, mixedStatuses, speakerStatuses, vadStatus) {
        listOf(
            Triple(
                "Silero VAD",
                SileroVadModelInfo.EXPECTED_BYTES,
                (vadStatus as? PackStatus.Installed)?.verified == true
            ),
            Triple(
                "Vosk English (India)",
                VoskVariant.EN_IN.expectedZipBytes,
                (voskStatuses[VoskVariant.EN_IN.id] as? PackStatus.Installed)?.verified == true
            ),
            Triple(
                "WeSpeaker Voice Lock",
                SpeakerModelVariant.WESPEAKER_RESNET34.expectedBytes,
                (speakerStatuses[SpeakerModelVariant.WESPEAKER_RESNET34.id] as? PackStatus.Installed)?.verified == true
            ),
            Triple(
                MixedAsrModelVariant.HINGLISH_SWIFT.displayName,
                MixedAsrModelVariant.HINGLISH_SWIFT.totalDownloadBytes,
                (mixedStatuses[MixedAsrModelVariant.HINGLISH_SWIFT.id] as? PackStatus.Installed)?.verified == true
            )
        )
    }
    val allInstalled = items.all { it.third }
    val remainingBytes = items.filterNot { it.third }.sumOf { it.second }
    val networkKind = remember(bundleState.active, allInstalled) { onCheckNetwork() }

    if (showMobileDataDialog) {
        AlertDialog(
            onDismissRequest = { showMobileDataDialog = false },
            icon = { Icon(Icons.Filled.SignalCellularAlt, contentDescription = "Mobile data") },
            title = { Text("Download on mobile data?") },
            text = {
                Text(
                    "You are not connected to Wi-Fi. Downloading the remaining Mixed bundle uses about ${formatByteSize(remainingBytes)} of mobile data."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMobileDataDialog = false
                        networkWarning = null
                        onDownloadBundle()
                    },
                    modifier = Modifier.testTag("confirm_mobile_data_bundle")
                ) {
                    Text("Download anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMobileDataDialog = false }) {
                    Text("Wait for Wi-Fi")
                }
            }
        )
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recommended_mixed_bundle_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Recommended Mixed Bundle",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                val (netIcon, netLabel, netColor) = when (networkKind) {
                    NetworkKind.WIFI -> Triple(Icons.Filled.Wifi, "Wi-Fi", NovaSuccess)
                    NetworkKind.METERED -> Triple(Icons.Filled.SignalCellularAlt, "Mobile Data", NovaWarning)
                    NetworkKind.OFFLINE -> Triple(Icons.Filled.WifiOff, "Offline", MaterialTheme.colorScheme.error)
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = netColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(netIcon, contentDescription = netLabel, tint = netColor, modifier = Modifier.size(14.dp))
                        Text(netLabel, style = MaterialTheme.typography.labelSmall, color = netColor)
                    }
                }
            }

            Text(
                text = "One-tap offline setup for English, Hindi, Urdu, and Dakhni with wake word, speaker lock, and fast voice detection. Already-installed packs are skipped automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { (label, bytes, installed) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (installed) Icons.Filled.CheckCircle else Icons.Filled.Download,
                                contentDescription = if (installed) "Installed" else "Pending",
                                tint = if (installed) NovaSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (installed) FontWeight.Medium else FontWeight.Normal
                            )
                        }
                        Text(
                            text = if (installed) "Installed" else formatByteSize(bytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (installed) NovaSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (bundleState.active) {
                LinearProgressIndicator(
                    progress = { bundleState.overallProgress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${bundleState.completedCount + 1}/${bundleState.totalCount} • ${bundleState.currentLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onCancelBundle,
                        modifier = Modifier.testTag("cancel_mixed_bundle_button")
                    ) {
                        Text("Cancel")
                    }
                }
            } else {
                val msg = networkWarning ?: bundleState.error
                if (!msg.isNullOrBlank()) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!bundleState.completedMessage.isNullOrBlank() && allInstalled) {
                    Text(
                        text = bundleState.completedMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = NovaSuccess
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (allInstalled) "All 4 packs installed" else "Remaining: ${formatByteSize(remainingBytes)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (allInstalled) NovaSuccess else MaterialTheme.colorScheme.onSurface
                    )
                    if (!allInstalled) {
                        Button(
                            onClick = {
                                when (onCheckNetwork()) {
                                    NetworkKind.WIFI -> {
                                        networkWarning = null
                                        onDownloadBundle()
                                    }
                                    NetworkKind.METERED -> showMobileDataDialog = true
                                    NetworkKind.OFFLINE -> {
                                        networkWarning = "No internet connection. Connect to Wi-Fi and try again."
                                    }
                                }
                            },
                            modifier = Modifier.testTag("download_mixed_bundle_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download Bundle")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoskWakePackCard(
    settings: NovaSettings,
    voskStatuses: Map<String, PackStatus>,
    onSelectVariant: (VoskVariant) -> Unit,
    onDownload: (VoskVariant) -> Unit,
    onDelete: (VoskVariant) -> Unit,
    onCancel: (String) -> Unit
) {
    val activeVariant = settings.voskVariant
    val status = voskStatuses[activeVariant.id] ?: PackStatus.NotInstalled

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Vosk English Wake Word & Fallback STT",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Used offline for \"${settings.wakeWord}\" detection and as fallback if Android on-device English SpeechRecognizer is unavailable.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoskVariant.entries.forEach { variant ->
                    FilterChip(
                        selected = activeVariant == variant,
                        onClick = { onSelectVariant(variant) },
                        label = { Text(if (variant == VoskVariant.EN_IN) "English (India)" else "English (US)") }
                    )
                }
            }

            when (status) {
                PackStatus.NotInstalled -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Size: ~${formatByteSize(activeVariant.expectedZipBytes)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Button(
                            onClick = { onDownload(activeVariant) },
                            modifier = Modifier.testTag("download_vosk_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download Vosk")
                        }
                    }
                }

                is PackStatus.Downloading -> {
                    LinearProgressIndicator(
                        progress = { status.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${formatByteSize(status.bytesRead)} / ${formatByteSize(status.totalBytes)}")
                        TextButton(onClick = { onCancel(activeVariant.id) }) { Text("Cancel") }
                    }
                }

                is PackStatus.Verifying -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(status.message, style = MaterialTheme.typography.bodyMedium)
                }

                is PackStatus.Installed -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = NovaSuccess)
                            Text("Installed (${formatByteSize(status.sizeBytes)})", color = NovaSuccess)
                        }
                        OutlinedButton(onClick = { onDelete(activeVariant) }) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete")
                        }
                    }
                }

                is PackStatus.Error -> {
                    Text(status.message, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { onDownload(activeVariant) }) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
private fun SherpaLanguageCard(
    strings: UiStrings,
    lang: LanguageInfo,
    status: PackStatus,
    isActive: Boolean,
    onDownload: () -> Unit,
    onVerify: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onSetActive: () -> Unit,
    onEditJson: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lang_card_${lang.code}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${lang.nativeName} • ${lang.englishName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${lang.script} • Pack ${formatByteSize(lang.totalDownloadBytes)}" +
                            if (lang.code == "en") " (Android On-Device + Sherpa)" else " (IndicConformer int8)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isActive) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = strings.activeBadge,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            when (status) {
                is PackStatus.Downloading -> {
                    LinearProgressIndicator(
                        progress = { status.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${(status.progress * 100).toInt()}% • ${formatByteSize(status.bytesRead)}",
                            style = MaterialTheme.typography.labelMedium
                        )
                        TextButton(onClick = onCancel) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.cancel)
                        }
                    }
                }

                is PackStatus.Verifying -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(status.message, style = MaterialTheme.typography.bodyMedium)
                }

                is PackStatus.Installed -> {
                    Text(
                        text = if (status.verified) {
                            "Verified on disk • ${formatByteSize(status.sizeBytes)}"
                        } else {
                            "On disk (needs verify) • ${formatByteSize(status.sizeBytes)}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (status.verified) NovaSuccess else MaterialTheme.colorScheme.error
                    )
                }

                is PackStatus.Error -> {
                    Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                PackStatus.NotInstalled -> Unit
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    PackStatus.NotInstalled, is PackStatus.Error -> {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.testTag("download_pack_${lang.code}")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.download)
                        }
                        if (lang.code == "en" && !isActive) {
                            FilledTonalButton(onClick = onSetActive) {
                                Text(strings.setActive)
                            }
                        }
                    }

                    is PackStatus.Installed -> {
                        if (!isActive) {
                            FilledTonalButton(
                                onClick = onSetActive,
                                modifier = Modifier.testTag("activate_pack_${lang.code}")
                            ) {
                                Text(strings.setActive)
                            }
                        }
                        OutlinedButton(
                            onClick = onVerify,
                            modifier = Modifier.testTag("verify_pack_${lang.code}")
                        ) {
                            Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.verify)
                        }
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_pack_${lang.code}")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.delete)
                        }
                    }

                    else -> Unit
                }

                Spacer(Modifier.weight(1f))

                TextButton(
                    onClick = onEditJson,
                    modifier = Modifier.testTag("edit_json_${lang.code}")
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.editCommands)
                }
            }
        }
    }
}

@Composable
private fun MixedLanguageModelsCard(
    settings: NovaSettings,
    mixedStatuses: Map<String, PackStatus>,
    comparisonResults: List<ModelComparisonResult>,
    isComparing: Boolean,
    onDownload: (MixedAsrModelVariant) -> Unit,
    onDelete: (MixedAsrModelVariant) -> Unit,
    onCancel: (String) -> Unit,
    onSelectVariant: (MixedAsrModelVariant) -> Unit,
    onActivateMixed: () -> Unit,
    onCompareModels: () -> Unit,
    onToggleGemma: (Boolean) -> Unit,
    onImportGemmaUri: (android.net.Uri, String) -> Unit,
    onClearGemma: () -> Unit
) {
    val isMixedActive = settings.activeSpeechLanguage == MIXED_LANGUAGE_CODE
    val gemmaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "gemma_local.task"
            onImportGemmaUri(uri, name)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().testTag("mixed_language_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Mixed Language (EN + HI + UR + Dakhni)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (isMixedActive) {
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Text(
                text = "Understand English, Urdu, Hindi, and Dakhni mixed in one sentence without switching languages. Compare installed Hinglish/Whisper packs against Hindi & Urdu IndicConformer directly on your voice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            MixedAsrModelVariant.entries.forEach { variant ->
                val status = mixedStatuses[variant.id] ?: PackStatus.NotInstalled
                val selected = settings.mixedAsrVariant == variant
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = variant.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatByteSize(variant.totalDownloadBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = variant.benchmarkNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        when (status) {
                            is PackStatus.Downloading -> {
                                LinearProgressIndicator(progress = { status.progress }, modifier = Modifier.fillMaxWidth())
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${(status.progress * 100).toInt()}% • ${formatByteSize(status.bytesRead)}", style = MaterialTheme.typography.labelSmall)
                                    TextButton(onClick = { onCancel(variant.id) }) { Text("Cancel") }
                                }
                            }
                            is PackStatus.Verifying -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(status.message, style = MaterialTheme.typography.bodySmall)
                            }
                            is PackStatus.Installed -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!selected || !isMixedActive) {
                                        FilledTonalButton(onClick = { onSelectVariant(variant) }) {
                                            Text("Use This")
                                        }
                                    } else {
                                        Text("Active ✓", color = NovaSuccess, style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.CenterVertically))
                                    }
                                    OutlinedButton(onClick = { onDelete(variant) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Delete")
                                    }
                                }
                            }
                            is PackStatus.Error -> {
                                Text(status.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                Button(onClick = { onDownload(variant) }) { Text("Retry") }
                            }
                            PackStatus.NotInstalled -> {
                                Button(
                                    onClick = { onDownload(variant) },
                                    modifier = Modifier.testTag("download_${variant.id}")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onActivateMixed,
                    modifier = Modifier.testTag("activate_mixed_mode")
                ) {
                    Text(if (isMixedActive) "Mixed Mode Active" else "Use Mixed Mode")
                }
                OutlinedButton(
                    onClick = onCompareModels,
                    enabled = !isComparing,
                    modifier = Modifier.testTag("compare_asr_models_button")
                ) {
                    Icon(if (isComparing) Icons.Filled.Mic else Icons.Filled.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isComparing) "Listening..." else "Compare Models")
                }
            }

            if (comparisonResults.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("On-Device Comparison Results:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    comparisonResults.forEach { r ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("${r.label} (${r.elapsedMs} ms)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (r.success) "\"${r.transcript.ifBlank { "(empty)" }}\"" else "Error: ${r.error}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (r.success) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            // Optional On-Device Gemma planner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text("Optional On-Device Gemma Planner", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                        Switch(
                            checked = settings.gemmaEnabled,
                            onCheckedChange = onToggleGemma,
                            enabled = settings.gemmaModelPath.isNotBlank()
                        )
                    }
                    Text(
                        text = if (settings.gemmaModelPath.isNotBlank()) {
                            "Local model loaded (${settings.gemmaModelPath.substringAfterLast('/')}). Falls back to rule-based planner if unsure."
                        } else {
                            "No local Gemma .task/.bin model selected. Nova uses its fast built-in rule-based planner offline."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { gemmaPicker.launch(arrayOf("*/*")) }) {
                            Text("Select Local .task Model")
                        }
                        if (settings.gemmaModelPath.isNotBlank()) {
                            TextButton(onClick = onClearGemma) { Text("Remove") }
                        }
                    }
                }
            }
        }
    }
}
