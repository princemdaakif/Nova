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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import com.nova.aakif.data.local.NovaLocalToolsData
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsAndRoutinesScreen(
    toolsData: NovaLocalToolsData,
    onAddRoutine: (trigger: String, steps: String) -> Unit,
    onRemoveRoutine: (String) -> Unit,
    onAddAppAlias: (alias: String, appName: String) -> Unit,
    onRemoveAppAlias: (String) -> Unit,
    onAddNote: (String) -> Unit,
    onRemoveNote: (String) -> Unit,
    onRemoveReminder: (String) -> Unit,
    onBack: () -> Unit
) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    var routineTrigger by remember { mutableStateOf("") }
    var routineSteps by remember { mutableStateOf("") }
    var aliasInput by remember { mutableStateOf("") }
    var aliasAppInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Routines, Notes & Aliases") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tools_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "All routines, notes, reminders, and app shortcuts are stored locally on your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Custom Multi-Step Voice Routines
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Custom Voice Routines", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = routineTrigger,
                            onValueChange = { routineTrigger = it },
                            label = { Text("Trigger phrase (e.g. morning mode)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("routine_trigger_input")
                        )
                        OutlinedTextField(
                            value = routineSteps,
                            onValueChange = { routineSteps = it },
                            label = { Text("Steps separated by commas (e.g. brightness 70%, wifi on, open WhatsApp)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth().testTag("routine_steps_input")
                        )
                        Button(
                            onClick = {
                                if (routineTrigger.isNotBlank() && routineSteps.isNotBlank()) {
                                    onAddRoutine(routineTrigger, routineSteps)
                                    routineTrigger = ""
                                    routineSteps = ""
                                }
                            },
                            modifier = Modifier.testTag("add_routine_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Routine")
                        }
                    }
                }
            }
            items(toolsData.routines, key = { "rou_${it.id}" }) { r ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("\"${r.triggerPhrase}\"", fontWeight = FontWeight.SemiBold)
                            Text(r.stepsRaw, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onRemoveRoutine(r.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete routine")
                        }
                    }
                }
            }

            // 2. Per-App Voice Shortcuts / Aliases
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Per-App Voice Aliases", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = aliasInput,
                            onValueChange = { aliasInput = it },
                            label = { Text("Spoken shortcut (e.g. insta, video app)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("alias_input")
                        )
                        OutlinedTextField(
                            value = aliasAppInput,
                            onValueChange = { aliasAppInput = it },
                            label = { Text("Actual app name (e.g. Instagram, YouTube)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("alias_app_input")
                        )
                        Button(
                            onClick = {
                                if (aliasInput.isNotBlank() && aliasAppInput.isNotBlank()) {
                                    onAddAppAlias(aliasInput, aliasAppInput)
                                    aliasInput = ""
                                    aliasAppInput = ""
                                }
                            },
                            modifier = Modifier.testTag("add_alias_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Alias")
                        }
                    }
                }
            }
            items(toolsData.appAliases, key = { "alias_${it.alias}" }) { a ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("\"${a.alias}\" → ${a.appName}", modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemoveAppAlias(a.alias) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete alias")
                        }
                    }
                }
            }

            // 3. Offline Notes
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Offline Notes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "Say \"note likho buy milk\" or \"read my notes\" anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = noteInput,
                            onValueChange = { noteInput = it },
                            label = { Text("Quick note") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("note_input")
                        )
                        Button(
                            onClick = {
                                if (noteInput.isNotBlank()) {
                                    onAddNote(noteInput)
                                    noteInput = ""
                                }
                            },
                            modifier = Modifier.testTag("add_note_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Note")
                        }
                    }
                }
            }
            items(toolsData.notes, key = { "note_${it.id}" }) { n ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(n.text)
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(n.createdMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        IconButton(onClick = { onRemoveNote(n.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete note")
                        }
                    }
                }
            }

            // 4. Scheduled Reminders
            if (toolsData.reminders.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Offline Reminders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
                items(toolsData.reminders, key = { "rem_${it.id}" }) { rem ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rem.text, fontWeight = FontWeight.Medium)
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(rem.triggerAtMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRemoveReminder(rem.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Cancel reminder")
                            }
                        }
                    }
                }
            }
        }
    }
}
