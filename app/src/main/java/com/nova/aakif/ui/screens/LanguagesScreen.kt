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
import com.nova.aakif.data.local.NovaSettings
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.LanguageInfo
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.VoskVariant
import com.nova.aakif.data.model.formatByteSize
import com.nova.aakif.ui.i18n.UiStrings
import com.nova.aakif.ui.theme.NovaSuccess

@Composable
fun LanguagesScreen(
    strings: UiStrings,
    settings: NovaSettings,
    packStatuses: Map<String, PackStatus>,
    voskStatuses: Map<String, PackStatus>,
    freeStorageBytes: Long,
    onDownloadSherpa: (String) -> Unit,
    onVerifySherpa: (String) -> Unit,
    onDeleteSherpa: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onSetActiveSpeechLanguage: (String) -> Unit,
    onDownloadVosk: (VoskVariant) -> Unit,
    onDeleteVosk: (VoskVariant) -> Unit,
    onSelectVoskVariant: (VoskVariant) -> Unit,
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
