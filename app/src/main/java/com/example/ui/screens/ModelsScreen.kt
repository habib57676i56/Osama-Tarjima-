package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AiModelSpec
import com.example.model.AppUiLanguage
import com.example.model.ModelCatalog
import com.example.model.ModelDownloadState
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.example.model.WhisperTier
import com.example.ui.strings.UiStrings

@Composable
fun ModelsScreen(
    uiLanguage: AppUiLanguage,
    activeWhisperTier: WhisperTier,
    modelStates: Map<String, ModelDownloadState>,
    storageUsedBytes: Long,
    totalRamGb: Int,
    strings: UiStrings,
    onSelectWhisperTier: (WhisperTier) -> Unit,
    onDownloadModel: (AiModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteModel: (AiModelSpec) -> Unit,
    onTestVoice: (TargetLanguage, VoiceGender, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Summary Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = strings.modelsHeaderTitle,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Text(strings.storageUsedLabel, style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            text = "${storageUsedBytes / (1024 * 1024)} MB",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Column {
                                        Text("RAM", style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            text = "~$totalRamGb GB",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. Whisper ASR Models
            item {
                SectionHeading(icon = Icons.Filled.GraphicEq, title = strings.whisperSectionTitle)
            }
            items(ModelCatalog.whisperModels, key = { it.id }) { spec ->
                val state = modelStates[spec.id] ?: ModelDownloadState(spec.id)
                val isSelected = spec.whisperTier == activeWhisperTier
                ModelItemCard(
                    spec = spec,
                    state = state,
                    uiLanguage = uiLanguage,
                    strings = strings,
                    isActiveSelection = isSelected,
                    onSelect = { spec.whisperTier?.let(onSelectWhisperTier) },
                    onDownload = { onDownloadModel(spec) },
                    onCancel = { onCancelDownload(spec.id) },
                    onDelete = { onDeleteModel(spec) }
                )
            }

            // 2. ML Kit Offline Translation Packs
            item {
                SectionHeading(icon = Icons.Filled.CloudDownload, title = strings.translateSectionTitle)
            }
            items(ModelCatalog.mlKitLanguagePacks, key = { it.id }) { spec ->
                val state = modelStates[spec.id] ?: ModelDownloadState(spec.id)
                ModelItemCard(
                    spec = spec,
                    state = state,
                    uiLanguage = uiLanguage,
                    strings = strings,
                    isActiveSelection = false,
                    onSelect = null,
                    onDownload = { onDownloadModel(spec) },
                    onCancel = { onCancelDownload(spec.id) },
                    onDelete = { onDeleteModel(spec) }
                )
            }

            // 3. Piper VITS Neural Dubbing Voices
            item {
                SectionHeading(icon = Icons.Filled.RecordVoiceOver, title = strings.piperSectionTitle)
            }
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = strings.arabicFemaleNote,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            items(ModelCatalog.piperVoiceModels, key = { it.id }) { spec ->
                val state = modelStates[spec.id] ?: ModelDownloadState(spec.id)
                ModelItemCard(
                    spec = spec,
                    state = state,
                    uiLanguage = uiLanguage,
                    strings = strings,
                    isActiveSelection = false,
                    onSelect = null,
                    onDownload = { onDownloadModel(spec) },
                    onCancel = { onCancelDownload(spec.id) },
                    onDelete = { onDeleteModel(spec) },
                    onTestVoice = {
                        val lang = spec.language ?: TargetLanguage.ENGLISH
                        val gender = spec.voiceGender ?: VoiceGender.MALE
                        val sample = when (lang) {
                            TargetLanguage.ARABIC -> strings.testVoiceSampleAr
                            TargetLanguage.ENGLISH -> strings.testVoiceSampleEn
                            TargetLanguage.RUSSIAN -> strings.testVoiceSampleRu
                        }
                        onTestVoice(lang, gender, sample)
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionHeading(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String
) {
    Row(
        modifier = Modifier.padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun ModelItemCard(
    spec: AiModelSpec,
    state: ModelDownloadState,
    uiLanguage: AppUiLanguage,
    strings: UiStrings,
    isActiveSelection: Boolean,
    onSelect: (() -> Unit)?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onTestVoice: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isActiveSelection && state.isInstalled) 1.5.dp else 1.dp,
            color = if (isActiveSelection && state.isInstalled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("model_card_${spec.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = spec.title(uiLanguage),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = spec.subtitle(uiLanguage),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "~${spec.approxSizeMb} MB",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (state.isDownloading) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.statusDetail.ifBlank { strings.downloadingLabel },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        IconButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("cancel_model_${spec.id}")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = strings.cancel)
                        }
                    }
                }
            } else {
                state.error?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.isInstalled) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isActiveSelection) strings.activeLabel else "OK",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }

                        if (onSelect != null && !isActiveSelection) {
                            FilledTonalButton(
                                onClick = onSelect,
                                modifier = Modifier.testTag("select_model_${spec.id}")
                            ) {
                                Text(strings.useModelBtn)
                            }
                        }

                        if (onTestVoice != null) {
                            FilledTonalButton(
                                onClick = onTestVoice,
                                modifier = Modifier.testTag("test_voice_${spec.id}")
                            ) {
                                Text(strings.testVoiceBtn)
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_model_${spec.id}")
                        ) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = strings.deleteBtn,
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("download_model_${spec.id}")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.downloadBtn)
                        }

                        if (onTestVoice != null) {
                            OutlinedButton(
                                onClick = onTestVoice,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("test_system_voice_${spec.id}")
                            ) {
                                Text(strings.testVoiceBtn)
                            }
                        }
                    }
                }
            }
        }
    }
}
