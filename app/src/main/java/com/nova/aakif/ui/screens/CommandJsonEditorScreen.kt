package com.nova.aakif.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.aakif.data.model.CommandConfig
import com.nova.aakif.data.model.LanguageCatalog
import com.nova.aakif.ui.theme.NovaMonoFont
import com.nova.aakif.ui.theme.NovaSuccess
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandJsonEditorScreen(
    initialLanguageCode: String,
    loadJson: suspend (String) -> String,
    getFilePath: (String) -> String,
    saveJson: suspend (String, String) -> Result<CommandConfig>,
    resetJson: suspend (String) -> Result<CommandConfig>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedCode by remember { mutableStateOf(initialLanguageCode) }
    var jsonText by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(selectedCode) {
        jsonText = loadJson(selectedCode)
        statusText = null
        isError = false
    }

    val currentLang = LanguageCatalog.byCode(selectedCode)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Command Words JSON") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("json_editor_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        OutlinedButton(onClick = { menuExpanded = true }) {
                            Text("${currentLang.englishName} (${currentLang.code})")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            LanguageCatalog.allLanguages.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text("${lang.nativeName} — ${lang.englishName}") },
                                    onClick = {
                                        menuExpanded = false
                                        selectedCode = lang.code
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "File: ${getFilePath(selectedCode)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            statusText?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isError) MaterialTheme.colorScheme.error else NovaSuccess
                )
            }

            OutlinedTextField(
                value = jsonText,
                onValueChange = { jsonText = it },
                textStyle = TextStyle(fontFamily = NovaMonoFont, fontSize = 13.sp, lineHeight = 19.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("json_editor_textfield")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            resetJson(selectedCode)
                                .onSuccess { cfg ->
                                    jsonText = cfg.toPrettyJson()
                                    isError = false
                                    statusText = "Reset ${cfg.englishNameSafe()} commands to default."
                                }
                                .onFailure { err ->
                                    isError = true
                                    statusText = err.message ?: "Reset failed"
                                }
                        }
                    },
                    modifier = Modifier.testTag("json_reset_button")
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Default")
                }

                Spacer(Modifier.weight(1f))

                Button(
                    onClick = {
                        scope.launch {
                            saveJson(selectedCode, jsonText)
                                .onSuccess { cfg ->
                                    jsonText = cfg.toPrettyJson()
                                    isError = false
                                    statusText = "Saved ${cfg.commands.size} command categories."
                                }
                                .onFailure { err ->
                                    isError = true
                                    statusText = "Invalid JSON: ${err.message}"
                                }
                        }
                    },
                    modifier = Modifier.testTag("json_save_button")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Validate & Save")
                }
            }
        }
    }
}

private fun CommandConfig.englishNameSafe(): String = languageName.ifBlank { languageCode }
