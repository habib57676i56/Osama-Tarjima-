package com.example.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoItemEntity
import com.example.engine.SrtExporter
import com.example.model.AppPreferences
import com.example.model.EnginePhase
import com.example.model.PipelineStatus
import com.example.model.SourceLanguage
import com.example.model.SubtitleStyle
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import com.example.ui.strings.UiStrings

@OptIn(UnstableApi::class)
@Composable
fun StudioPlayerScreen(
    exoPlayer: ExoPlayer,
    video: VideoItemEntity?,
    subtitles: List<SubtitleSegmentEntity>,
    preferences: AppPreferences,
    pipelineStatus: PipelineStatus,
    playbackPositionMs: Long,
    playbackDurationMs: Long,
    strings: UiStrings,
    onBackToLibrary: () -> Unit,
    onNavigateToModels: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSourceLanguageChange: (SourceLanguage) -> Unit,
    onTargetLanguageChange: (TargetLanguage) -> Unit,
    onVoiceGenderChange: (VoiceGender) -> Unit,
    onAutoSpeakerGenderChange: (Boolean) -> Unit,
    onNoiseSuppressionChange: (Boolean) -> Unit,
    onDubbingEnabledChange: (Boolean) -> Unit,
    onAutoDuckingChange: (Boolean) -> Unit,
    onOriginalVolumeChange: (Float) -> Unit,
    onDubbingVolumeChange: (Float) -> Unit,
    onDubbingSpeedChange: (Float) -> Unit,
    onSubtitleStyleChange: (SubtitleStyle) -> Unit,
    onToggleLiveMode: (Boolean) -> Unit,
    onStartFullBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    buildSrtContent: () -> String,
    modifier: Modifier = Modifier
) {
    if (video == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(52.dp)
                    )
                    Text(strings.noVideoSelectedTitle, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = strings.noVideoSelectedTip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onBackToLibrary,
                        modifier = Modifier.testTag("studio_go_library_button")
                    ) {
                        Text(strings.selectVideoFromLibrary)
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    var isFullscreen by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    val srtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-subrip")
    ) { uri ->
        if (uri != null) {
            try {
                val srt = buildSrtContent()
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(srt.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, strings.srtExportedMsg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Export error", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val activeSegment = remember(subtitles, playbackPositionMs) {
        subtitles.firstOrNull { playbackPositionMs in it.startMs until it.endMs }
    }

    if (isFullscreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VideoSurfaceWithSubtitles(
                exoPlayer = exoPlayer,
                activeSegment = activeSegment,
                subtitleStyle = preferences.subtitleStyle,
                isFullscreen = true,
                onToggleFullscreen = { isFullscreen = false },
                onToggleSubtitles = {
                    onSubtitleStyleChange(
                        preferences.subtitleStyle.copy(enabled = !preferences.subtitleStyle.enabled)
                    )
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Video Player Surface + Live Subtitle Overlay
            item {
                VideoSurfaceWithSubtitles(
                    exoPlayer = exoPlayer,
                    activeSegment = activeSegment,
                    subtitleStyle = preferences.subtitleStyle,
                    isFullscreen = false,
                    onToggleFullscreen = { isFullscreen = true },
                    onToggleSubtitles = {
                        onSubtitleStyleChange(
                            preferences.subtitleStyle.copy(enabled = !preferences.subtitleStyle.enabled)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                )
            }

            // 2. Video Title & Live Processing Status Pill
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val isMissingWhisper = pipelineStatus.phase == EnginePhase.ERROR &&
                        pipelineStatus.message == "WHISPER_NOT_INSTALLED"

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (pipelineStatus.phase == EnginePhase.ERROR) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isMissingWhisper) Modifier.clickable { onNavigateToModels() } else Modifier
                            )
                            .testTag("pipeline_status_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = if (pipelineStatus.phase == EnginePhase.ERROR) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.phaseLabel(pipelineStatus.phase, pipelineStatus.message),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            pipelineStatus.detectedLanguage?.let { det ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = det.code.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (pipelineStatus.isBatchRunning && pipelineStatus.totalWindows > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (pipelineStatus.processedWindows.toFloat() / pipelineStatus.totalWindows.toFloat())
                                    .coerceIn(0f, 1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    }
                }
            }

            // 3. Language Pair & Live/Batch Action Controls
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(strings.sourceLangLabel, style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SourceLanguage.entries.forEach { src ->
                                FilterChip(
                                    selected = preferences.sourceLanguage == src,
                                    onClick = { onSourceLanguageChange(src) },
                                    label = { Text(strings.sourceLabel(src), maxLines = 1) },
                                    modifier = Modifier.testTag("source_lang_${src.code}")
                                )
                            }
                        }

                        Text(strings.targetLangLabel, style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TargetLanguage.entries.forEach { tgt ->
                                FilterChip(
                                    selected = preferences.targetLanguage == tgt,
                                    onClick = { onTargetLanguageChange(tgt) },
                                    label = { Text(tgt.label(preferences.uiLanguage), maxLines = 1) },
                                    modifier = Modifier.testTag("target_lang_${tgt.code}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.liveSyncMode, style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = pipelineStatus.isLiveMode,
                                onCheckedChange = onToggleLiveMode,
                                modifier = Modifier.testTag("live_sync_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (pipelineStatus.isBatchRunning) {
                                Button(
                                    onClick = onCancelBatch,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("stop_batch_button")
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.stopBatch)
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onStartFullBatch,
                                    enabled = playbackDurationMs > 0L,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pre_translate_button")
                                ) {
                                    Icon(Icons.Filled.ClosedCaption, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.preTranslateAll, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            OutlinedButton(
                                onClick = { showSubtitleSheet = true },
                                modifier = Modifier.testTag("subtitle_style_button")
                            ) {
                                Icon(Icons.Filled.Subtitles, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(strings.subtitleStyleBtn, maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val cleanTitle = video.title.substringBeforeLast('.').ifBlank { "subtitles" }
                                srtLauncher.launch("${cleanTitle}_${preferences.targetLanguage.code}.srt")
                            },
                            enabled = subtitles.any { it.translatedText.isNotBlank() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_srt_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.exportSrtBtn)
                        }
                    }
                }
            }

            // 4. Dual Audio Mixer & Dubbing Voice Controls
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(strings.dubbingLabel, style = MaterialTheme.typography.titleMedium)
                            }
                            Switch(
                                checked = preferences.dubbingEnabled,
                                onCheckedChange = onDubbingEnabledChange,
                                modifier = Modifier.testTag("dubbing_enabled_switch")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = preferences.voiceGender == VoiceGender.MALE,
                                onClick = { onVoiceGenderChange(VoiceGender.MALE) },
                                label = { Text(strings.voiceMale) },
                                modifier = Modifier.testTag("voice_male_chip")
                            )
                            FilterChip(
                                selected = preferences.voiceGender == VoiceGender.FEMALE,
                                onClick = { onVoiceGenderChange(VoiceGender.FEMALE) },
                                label = { Text(strings.voiceFemale) },
                                modifier = Modifier.testTag("voice_female_chip")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.autoSpeakerGenderLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = preferences.autoSpeakerGender,
                                onCheckedChange = onAutoSpeakerGenderChange,
                                modifier = Modifier.testTag("auto_speaker_gender_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.noiseSuppressionLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = preferences.noiseSuppressionEnabled,
                                onCheckedChange = onNoiseSuppressionChange,
                                modifier = Modifier.testTag("noise_suppression_switch")
                            )
                        }

                        // Original Video Audio Slider
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    onOriginalVolumeChange(if (preferences.originalVolume > 0.05f) 0f else 0.85f)
                                },
                                modifier = Modifier.testTag("mute_original_button")
                            ) {
                                Icon(
                                    imageVector = if (preferences.originalVolume <= 0.05f) {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    },
                                    contentDescription = strings.originalAudioVol
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${strings.originalAudioVol}: ${(preferences.originalVolume * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Slider(
                                    value = preferences.originalVolume,
                                    onValueChange = onOriginalVolumeChange,
                                    valueRange = 0f..1f,
                                    modifier = Modifier.testTag("original_volume_slider")
                                )
                            }
                        }

                        // Dubbing Volume Slider
                        Column {
                            Text(
                                text = "${strings.dubbingAudioVol}: ${(preferences.dubbingVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Slider(
                                value = preferences.dubbingVolume,
                                onValueChange = onDubbingVolumeChange,
                                valueRange = 0f..1f,
                                modifier = Modifier.testTag("dubbing_volume_slider")
                            )
                        }

                        // Dubbing Speed Slider
                        Column {
                            Text(
                                text = "${strings.dubbingSpeed}: ${String.format("%.2fx", preferences.dubbingSpeed)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Slider(
                                value = preferences.dubbingSpeed,
                                onValueChange = onDubbingSpeedChange,
                                valueRange = 0.75f..1.4f,
                                modifier = Modifier.testTag("dubbing_speed_slider")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.autoDucking, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(
                                checked = preferences.autoDucking,
                                onCheckedChange = onAutoDuckingChange,
                                modifier = Modifier.testTag("auto_ducking_switch")
                            )
                        }
                    }
                }
            }

            // 5. Synchronized Transcript Timeline
            item {
                Text(
                    text = strings.transcriptTitle,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            val visibleSegments = subtitles.filter { it.translatedText.isNotBlank() || it.originalText.isNotBlank() }
            if (visibleSegments.isEmpty()) {
                item {
                    Text(
                        text = strings.noSubtitlesYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            } else {
                items(visibleSegments, key = { it.id }) { seg ->
                    val isCurrent = playbackPositionMs in seg.startMs until seg.endMs
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clickable { onSeekTo(seg.startMs) }
                            .testTag("transcript_segment_${seg.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val genderBadge = when (seg.speakerGenderCode) {
                                VoiceGender.FEMALE.code -> "  •  ♀"
                                VoiceGender.MALE.code -> "  •  ♂"
                                else -> ""
                            }
                            Text(
                                text = SrtExporter.formatSrtTime(seg.startMs).substringBefore(',') +
                                    "  •  " + seg.detectedLangCode.uppercase() + genderBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            val translatedRtl = containsArabic(seg.translatedText)
                            CompositionLocalProvider(
                                LocalLayoutDirection provides if (translatedRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                            ) {
                                Text(
                                    text = seg.translatedText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (seg.originalText.isNotBlank() && seg.originalText != seg.translatedText) {
                                val origRtl = containsArabic(seg.originalText)
                                CompositionLocalProvider(
                                    LocalLayoutDirection provides if (origRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                ) {
                                    Text(
                                        text = seg.originalText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSubtitleSheet) {
        SubtitleCustomizerSheet(
            style = preferences.subtitleStyle,
            strings = strings,
            onStyleChange = onSubtitleStyleChange,
            onDismiss = { showSubtitleSheet = false }
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurfaceWithSubtitles(
    exoPlayer: ExoPlayer,
    activeSegment: SubtitleSegmentEntity?,
    subtitleStyle: SubtitleStyle,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleSubtitles: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Quick Show/Hide Subtitles + Fullscreen controls
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onToggleSubtitles,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("toggle_subtitles_overlay_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.ClosedCaption,
                    contentDescription = "Toggle subtitles",
                    tint = if (subtitleStyle.enabled) Color.White else Color.White.copy(alpha = 0.42f)
                )
            }
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .testTag("toggle_fullscreen_button")
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = "Fullscreen",
                    tint = Color.White
                )
            }
        }

        // Synchronized Subtitle Overlay
        if (subtitleStyle.enabled && activeSegment != null && activeSegment.translatedText.isNotBlank()) {
            val align = if (subtitleStyle.positionTop) Alignment.TopCenter else Alignment.BottomCenter
            val padBottom = if (subtitleStyle.positionTop) {
                16.dp
            } else {
                (46 + subtitleStyle.verticalOffsetDp).coerceIn(4, 180).dp
            }
            val padTop = if (subtitleStyle.positionTop) {
                (46 + subtitleStyle.verticalOffsetDp).coerceIn(4, 180).dp
            } else {
                16.dp
            }
            val bgColor = Color(subtitleStyle.backgroundColorArgb).copy(alpha = subtitleStyle.backgroundAlpha)
            val txtColor = Color(subtitleStyle.textColorArgb)
            val maxLines = subtitleStyle.maxLines.coerceIn(1, 5)
            val widthFrac = subtitleStyle.maxWidthFraction.coerceIn(0.65f, 1.0f)
            val lineHeightSp = (subtitleStyle.fontSizeSp * subtitleStyle.lineSpacingMultiplier.coerceIn(1.0f, 1.6f)).sp

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(align)
                    .fillMaxWidth(widthFrac)
                    .padding(start = 12.dp, end = 12.dp, top = padTop, bottom = padBottom)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                val rtl = containsArabic(activeSegment.translatedText)
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    Text(
                        text = activeSegment.translatedText,
                        color = txtColor,
                        fontSize = subtitleStyle.fontSizeSp.sp,
                        lineHeight = lineHeightSp,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (subtitleStyle.boldShadow) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            shadow = if (subtitleStyle.boldShadow) {
                                Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 3f)
                            } else {
                                null
                            }
                        )
                    )
                }

                if (subtitleStyle.showBilingual &&
                    activeSegment.originalText.isNotBlank() &&
                    activeSegment.originalText != activeSegment.translatedText
                ) {
                    Spacer(Modifier.height(3.dp))
                    val origRtl = containsArabic(activeSegment.originalText)
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (origRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                    ) {
                        Text(
                            text = activeSegment.originalText,
                            color = txtColor.copy(alpha = 0.8f),
                            fontSize = (subtitleStyle.fontSizeSp * 0.78f).sp,
                            maxLines = maxLines.coerceAtMost(3),
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleCustomizerSheet(
    style: SubtitleStyle,
    strings: UiStrings,
    onStyleChange: (SubtitleStyle) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            SubtitleStyleControls(
                style = style,
                strings = strings,
                onStyleChange = onStyleChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun SubtitleStyleControls(
    style: SubtitleStyle,
    strings: UiStrings,
    onStyleChange: (SubtitleStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.subEnabledToggle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = style.enabled,
                onCheckedChange = { onStyleChange(style.copy(enabled = it)) },
                modifier = Modifier.testTag("subtitle_enabled_switch")
            )
        }

        Text("${strings.subFontSize}: ${style.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = style.fontSizeSp,
            onValueChange = { onStyleChange(style.copy(fontSizeSp = it)) },
            valueRange = 14f..32f,
            modifier = Modifier.testTag("subtitle_font_size_slider")
        )

        Text("${strings.subMaxLines}: ${style.maxLines}", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = style.maxLines.toFloat(),
            onValueChange = { onStyleChange(style.copy(maxLines = it.toInt().coerceIn(1, 5))) },
            valueRange = 1f..5f,
            steps = 3,
            modifier = Modifier.testTag("subtitle_max_lines_slider")
        )

        Text(
            text = "${strings.subLineSpacing}: ${String.format("%.2fx", style.lineSpacingMultiplier)}",
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = style.lineSpacingMultiplier,
            onValueChange = { onStyleChange(style.copy(lineSpacingMultiplier = it)) },
            valueRange = 1.0f..1.6f,
            modifier = Modifier.testTag("subtitle_line_spacing_slider")
        )

        Text("${strings.subMaxWidth}: ${(style.maxWidthFraction * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = style.maxWidthFraction,
            onValueChange = { onStyleChange(style.copy(maxWidthFraction = it)) },
            valueRange = 0.65f..1.0f,
            modifier = Modifier.testTag("subtitle_max_width_slider")
        )

        Text("${strings.subVerticalOffset}: ${style.verticalOffsetDp} dp", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = style.verticalOffsetDp.toFloat(),
            onValueChange = { onStyleChange(style.copy(verticalOffsetDp = it.toInt().coerceIn(-40, 90))) },
            valueRange = -40f..90f,
            modifier = Modifier.testTag("subtitle_vertical_offset_slider")
        )

        Text("${strings.subBgOpacity}: ${(style.backgroundAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = style.backgroundAlpha,
            onValueChange = { onStyleChange(style.copy(backgroundAlpha = it)) },
            valueRange = 0f..1f,
            modifier = Modifier.testTag("subtitle_bg_alpha_slider")
        )

        Text(strings.subTextColor, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val colors = listOf(
                Color.White,
                Color(0xFFFDE047), // Cinema yellow
                Color(0xFF22D3EE), // Cyan
                Color(0xFFA7F3D0)  // Mint
            )
            colors.forEach { c ->
                val colorInt = android.graphics.Color.argb(
                    (c.alpha * 255).toInt(),
                    (c.red * 255).toInt(),
                    (c.green * 255).toInt(),
                    (c.blue * 255).toInt()
                )
                Surface(
                    shape = CircleShape,
                    color = c,
                    border = BorderStroke(
                        width = if (style.textColorArgb == colorInt) 3.dp else 1.dp,
                        color = if (style.textColorArgb == colorInt) MaterialTheme.colorScheme.primary else Color.Gray
                    ),
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onStyleChange(style.copy(textColorArgb = colorInt)) }
                ) {}
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.subPositionTop, style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = style.positionTop,
                onCheckedChange = { onStyleChange(style.copy(positionTop = it)) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.subBilingual, style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = style.showBilingual,
                onCheckedChange = { onStyleChange(style.copy(showBilingual = it)) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.subBoldShadow, style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = style.boldShadow,
                onCheckedChange = { onStyleChange(style.copy(boldShadow = it)) }
            )
        }
    }
}

private fun containsArabic(text: String): Boolean {
    return text.any { ch ->
        val block = Character.UnicodeBlock.of(ch)
        block == Character.UnicodeBlock.ARABIC ||
            block == Character.UnicodeBlock.ARABIC_SUPPLEMENT ||
            block == Character.UnicodeBlock.ARABIC_EXTENDED_A ||
            block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A ||
            block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B
    }
}
