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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.nova.aakif.data.local.UserDictionaryData
import com.nova.aakif.data.local.UserDictionaryDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyWordsScreen(
    dictionary: UserDictionaryData,
    onAddNickname: (nickname: String, contactName: String, phone: String) -> Unit,
    onRemoveNickname: (String) -> Unit,
    onAddPhrase: (phrase: String, meaning: String) -> Unit,
    onRemovePhrase: (String) -> Unit,
    onResetDefaultPhrases: () -> Unit,
    onAddCorrection: (heard: String, corrected: String) -> Unit,
    onRemoveCorrection: (String) -> Unit,
    onBack: () -> Unit
) {
    var nickInput by remember { mutableStateOf("") }
    var contactInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }

    var phraseInput by remember { mutableStateOf("") }
    var meaningSelected by remember { mutableStateOf(UserDictionaryDefaults.canonicalMeanings.first()) }
    var meaningExpanded by remember { mutableStateOf(false) }

    var heardInput by remember { mutableStateOf("") }
    var correctedInput by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Words & Dakhni") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("my_words_back")) {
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
                    text = "Everything here stays privately on your phone. Map family nicknames, add your own Dakhni/Urdu/Hindi phrases, and teach Nova your corrections.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Contact Nicknames
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Contacts, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Contact Nicknames", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedTextField(
                            value = nickInput,
                            onValueChange = { nickInput = it },
                            label = { Text("Nickname (e.g. Abba, Ammi)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("nickname_input")
                        )
                        OutlinedTextField(
                            value = contactInput,
                            onValueChange = { contactInput = it },
                            label = { Text("Saved Contact Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("nickname_contact_input")
                        )
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it },
                            label = { Text("Phone Number (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (nickInput.isNotBlank() && contactInput.isNotBlank()) {
                                    onAddNickname(nickInput, contactInput, phoneInput)
                                    nickInput = ""
                                    contactInput = ""
                                    phoneInput = ""
                                }
                            },
                            modifier = Modifier.testTag("add_nickname_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Nickname")
                        }
                    }
                }
            }

            items(dictionary.nicknames, key = { "nick_${it.nickname}" }) { entry ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("\"${entry.nickname}\" → ${entry.contactName}", fontWeight = FontWeight.SemiBold)
                            if (entry.phoneNumber.isNotBlank()) {
                                Text(entry.phoneNumber, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { onRemoveNickname(entry.nickname) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete nickname")
                        }
                    }
                }
            }

            // 2. Custom Dakhni & Mixed Phrases
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("My Dakhni & Mixed Phrases", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = onResetDefaultPhrases) {
                                Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                        OutlinedTextField(
                            value = phraseInput,
                            onValueChange = { phraseInput = it },
                            label = { Text("Spoken phrase (e.g. nikal do, chalo kholko)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("dakhni_phrase_input")
                        )
                        ExposedDropdownMenuBox(
                            expanded = meaningExpanded,
                            onExpandedChange = { meaningExpanded = !meaningExpanded }
                        ) {
                            OutlinedTextField(
                                value = meaningSelected,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Action meaning") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = meaningExpanded) },
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = meaningExpanded,
                                onDismissRequest = { meaningExpanded = false }
                            ) {
                                UserDictionaryDefaults.canonicalMeanings.forEach { m ->
                                    DropdownMenuItem(
                                        text = { Text(m) },
                                        onClick = {
                                            meaningSelected = m
                                            meaningExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (phraseInput.isNotBlank()) {
                                    onAddPhrase(phraseInput, meaningSelected)
                                    phraseInput = ""
                                }
                            },
                            modifier = Modifier.testTag("add_phrase_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Phrase")
                        }
                    }
                }
            }

            items(dictionary.customPhrases, key = { "phr_${it.phrase}" }) { entry ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("\"${entry.phrase}\" → ${entry.meaning}", modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemovePhrase(entry.phrase) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete phrase")
                        }
                    }
                }
            }

            // 3. Remembered Corrections
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Remembered Corrections", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "If Nova often mishears a word, map what it heard to what you actually said.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = heardInput,
                            onValueChange = { heardInput = it },
                            label = { Text("Nova heard (e.g. wats up)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = correctedInput,
                            onValueChange = { correctedInput = it },
                            label = { Text("Actual word (e.g. WhatsApp)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (heardInput.isNotBlank() && correctedInput.isNotBlank()) {
                                    onAddCorrection(heardInput, correctedInput)
                                    heardInput = ""
                                    correctedInput = ""
                                }
                            },
                            modifier = Modifier.testTag("add_correction_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Correction")
                        }
                    }
                }
            }

            items(dictionary.corrections, key = { "corr_${it.heard}" }) { entry ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("\"${entry.heard}\" → \"${entry.corrected}\"", modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemoveCorrection(entry.heard) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete correction")
                        }
                    }
                }
            }
        }
    }
}
