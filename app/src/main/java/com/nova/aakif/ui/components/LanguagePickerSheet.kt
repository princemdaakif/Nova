package com.nova.aakif.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.data.model.LanguageInfo
import com.nova.aakif.data.model.MIXED_LANGUAGE_CODE
import com.nova.aakif.data.model.PackStatus
import com.nova.aakif.data.model.formatByteSize
import com.nova.aakif.ui.theme.LocalHighContrast
import com.nova.aakif.ui.theme.NovaSuccess

/**
 * Searchable bottom sheet exposing English + all 22 scheduled Indian languages
 * (23 languages total) plus Mixed EN/HI/UR/Dakhni mode directly from the main dashboard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagePickerSheet(
    activeLanguageCode: String,
    packStatuses: Map<String, PackStatus>,
    onSelectLanguage: (String) -> Unit,
    onDownloadLanguage: (String) -> Unit,
    onOpenLanguageManager: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val isHighContrast = LocalHighContrast.current

    val filteredLanguages = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            LanguageCatalog.allLanguages
        } else {
            LanguageCatalog.allLanguages.filter { lang ->
                lang.englishName.lowercase().contains(q) ||
                    lang.nativeName.lowercase().contains(q) ||
                    lang.code.lowercase().contains(q) ||
                    lang.script.lowercase().contains(q)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("language_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        imageVector = Icons.Filled.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "English + 22 Indian Languages",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "All speech packs run offline via Sherpa-ONNX & Vosk",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_language_sheet_btn")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close language picker")
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search Hindi, தமிழ், اردو, Marathi...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("language_search_input")
            )

            // Quick Mixed EN/HI/UR/Dakhni option
            val mixedSelected = activeLanguageCode == MIXED_LANGUAGE_CODE
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (mixedSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isHighContrast) 1f else 0.55f)
                },
                border = if (mixedSelected || isHighContrast) {
                    BorderStroke(1.5.dp, if (mixedSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                } else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectLanguage(MIXED_LANGUAGE_CODE)
                        onDismiss()
                    }
                    .testTag("sheet_select_mixed_mode")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mixed (EN / HI / UR / Dakhni)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Auto code-switching via Whisper / Hinglish Sherpa-ONNX",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (mixedSelected) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = NovaSuccess)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredLanguages, key = { it.code }) { lang ->
                    LanguageSheetRow(
                        lang = lang,
                        status = packStatuses[lang.code] ?: PackStatus.NotInstalled,
                        selected = activeLanguageCode == lang.code,
                        onSelect = {
                            onSelectLanguage(lang.code)
                            onDismiss()
                        },
                        onDownload = {
                            onDownloadLanguage(lang.code)
                        }
                    )
                }

                item {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenLanguageManager()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .heightIn(min = 48.dp)
                            .testTag("sheet_open_pack_manager_btn")
                    ) {
                        Text("Open Full Offline Model Manager")
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageSheetRow(
    lang: LanguageInfo,
    status: PackStatus,
    selected: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit
) {
    val isHighContrast = LocalHighContrast.current
    val isInstalled = lang.code == "en" || (status as? PackStatus.Installed)?.verified == true
    val isDownloading = status is PackStatus.Downloading

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected || isHighContrast) 1.5.dp else 1.dp,
            color = when {
                selected -> MaterialTheme.colorScheme.primary
                isHighContrast -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (isInstalled) onSelect() else onDownload()
            }
            .testTag("sheet_lang_${lang.code}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${lang.nativeName} • ${lang.englishName}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val badge = buildString {
                    append(lang.script)
                    if (lang.isRtl) append(" • RTL")
                    append(" • ")
                    append(
                        when {
                            lang.code == "en" -> "Built-in / Vosk"
                            isInstalled -> "Offline Ready"
                            isDownloading -> "Downloading ${(status.progress * 100).toInt()}%"
                            else -> formatByteSize(lang.totalDownloadBytes)
                        }
                    )
                }
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isInstalled) NovaSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Active language",
                    tint = NovaSuccess,
                    modifier = Modifier.size(22.dp)
                )
            } else if (!isInstalled && !isDownloading) {
                FilledTonalButton(
                    onClick = onDownload,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sheet_download_${lang.code}")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Get")
                }
            }
        }
    }
}
