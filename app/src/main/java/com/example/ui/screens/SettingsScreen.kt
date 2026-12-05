package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GTranslate
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.data.local.CustomGlossaryEntity
import com.example.model.AppPreferences
import com.example.model.AppUiLanguage
import com.example.model.SubtitleStyle
import com.example.model.TargetLanguage
import com.example.ui.components.studioGlassBorder
import com.example.ui.strings.UiStrings

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    glossaryEntries: List<CustomGlossaryEntity>,
    strings: UiStrings,
    onUiLanguageChange: (AppUiLanguage) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onRawUnfilteredChange: (Boolean) -> Unit,
    onAutoSpeakerGenderChange: (Boolean) -> Unit,
    onNoiseSuppressionChange: (Boolean) -> Unit,
    onSubtitleStyleChange: (SubtitleStyle) -> Unit,
    onAddGlossaryEntry: (String, String, TargetLanguage, TargetLanguage) -> Unit,
    onDeleteGlossaryEntry: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var sourceTerm by remember { mutableStateOf("") }
    var targetTerm by remember { mutableStateOf("") }
    var glossarySourceLang by remember { mutableStateOf(TargetLanguage.ENGLISH) }
    var glossaryTargetLang by remember { mutableStateOf(TargetLanguage.ARABIC) }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = strings.settingsTitle,
                    style = MaterialTheme.typography.headlineSmall
                )
            }

            // 1. UI Language & Download Preferences
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = studioGlassBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.uiLanguageLabel, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppUiLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = preferences.uiLanguage == lang,
                                    onClick = { onUiLanguageChange(lang) },
                                    label = { Text(lang.displayName) },
                                    modifier = Modifier.testTag("ui_lang_${lang.code}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.wifiOnlyLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Switch(
                                checked = preferences.wifiOnlyDownloads,
                                onCheckedChange = onWifiOnlyChange,
                                modifier = Modifier.testTag("wifi_only_switch")
                            )
                        }
                    }
                }
            }

            // 2. Raw Unfiltered Translation Mode & Custom Glossary
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = studioGlassBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.GTranslate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text(strings.rawModeTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = strings.rawModeDesc,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = preferences.rawUnfilteredMode,
                                onCheckedChange = onRawUnfilteredChange,
                                modifier = Modifier.testTag("raw_unfiltered_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.autoSpeakerGenderLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = preferences.autoSpeakerGender,
                                onCheckedChange = onAutoSpeakerGenderChange,
                                modifier = Modifier.testTag("settings_auto_speaker_gender_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.noiseSuppressionLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = preferences.noiseSuppressionEnabled,
                                onCheckedChange = onNoiseSuppressionChange,
                                modifier = Modifier.testTag("settings_noise_suppression_switch")
                            )
                        }
                    }
                }
            }

            // 3. Custom Raw / Slang Glossary Adder
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = studioGlassBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(strings.glossaryTitle, style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TargetLanguage.entries.forEach { l ->
                                FilterChip(
                                    selected = glossarySourceLang == l,
                                    onClick = { glossarySourceLang = l },
                                    label = { Text(l.code.uppercase()) }
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            TargetLanguage.entries.forEach { l ->
                                FilterChip(
                                    selected = glossaryTargetLang == l,
                                    onClick = { glossaryTargetLang = l },
                                    label = { Text(l.code.uppercase()) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = sourceTerm,
                            onValueChange = { sourceTerm = it },
                            label = { Text(strings.sourceTermHint) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glossary_source_input")
                        )
                        OutlinedTextField(
                            value = targetTerm,
                            onValueChange = { targetTerm = it },
                            label = { Text(strings.targetTermHint) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("glossary_target_input")
                        )
                        Button(
                            onClick = {
                                if (sourceTerm.isNotBlank() && targetTerm.isNotBlank()) {
                                    onAddGlossaryEntry(sourceTerm, targetTerm, glossarySourceLang, glossaryTargetLang)
                                    sourceTerm = ""
                                    targetTerm = ""
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_glossary_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.addBtn)
                        }
                    }
                }
            }

            if (glossaryEntries.isEmpty()) {
                item {
                    Text(
                        text = strings.glossaryEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            } else {
                items(glossaryEntries, key = { it.id }) { entry ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${entry.sourceLangCode.uppercase()} → ${entry.targetLangCode.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "${entry.sourceTerm}  =  ${entry.targetTranslation}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            IconButton(onClick = { onDeleteGlossaryEntry(entry.id) }) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = strings.deleteBtn,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            // 4. Default Subtitle Style Section
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = studioGlassBorder()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text(strings.subtitleStyleBtn, style = MaterialTheme.typography.titleMedium)
                        }
                        SubtitleStyleControls(
                            style = preferences.subtitleStyle,
                            strings = strings,
                            onStyleChange = onSubtitleStyleChange
                        )
                    }
                }
            }

            // 5. Honest Offline Engine Info Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(strings.honestInfoTitle, style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = strings.honestInfoBody,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
