package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import com.example.model.VideoExportMode
import com.example.model.VideoExportState
import com.example.model.VoiceGender
import com.example.ui.components.KeepScreenOnEffect
import com.example.ui.components.SubtitlePresetChips
import com.example.ui.components.computeSubtitleDragFraction
import com.example.ui.components.studioGlassBorder
import com.example.ui.strings.UiStrings
import kotlin.math.roundToInt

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
    isPlaying: Boolean,
    exportState: VideoExportState,
    strings: UiStrings,
    onBackToLibrary: () -> Unit,
    onNavigateToModels: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSourceLanguageChange: (SourceLanguage) -> Unit,
    onTargetLanguageChange: (TargetLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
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
    onExportVideo: (Uri, VideoExportMode) -> Unit,
    onClearExportStatus: () -> Unit,
    buildSrtContent: () -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Keep phone screen awake while watching video, batch translating, or exporting
    KeepScreenOnEffect(enabled = video != null && (isPlaying || pipelineStatus.isBatchRunning || exportState.isExporting))

    LaunchedEffect(exportState.completedMode, exportState.error) {
        if (exportState.completedMode != null) {
            Toast.makeText(context, strings.exportSuccessMsg, Toast.LENGTH_LONG).show()
            onClearExportStatus()
        } else if (exportState.error != null) {
            val msg = if (exportState.error == "NO_SUBTITLES_TO_EXPORT") {
                strings.exportNoSubsMsg
            } else {
                "${strings.exportFailedMsg}: ${exportState.error}"
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            onClearExportStatus()
        }
    }

    if (video == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = studioGlassBorder(),
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(68.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.VideoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    Text(strings.noVideoSelectedTitle, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = strings.noVideoSelectedTip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onBackToLibrary,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("studio_go_library_button")
                    ) {
                        Text(strings.selectVideoFromLibrary)
                    }
                }
            }
        }
        return
    }

    var isFullscreen by remember { mutableStateOf(false) }
    var isExpandedPlayer by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var pendingExportMode by remember { mutableStateOf(VideoExportMode.DUBBED_AND_SUBTITLED) }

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

    val mp4ExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) {
            onExportVideo(uri, pendingExportMode)
        }
    }

    val activeSegment = remember(subtitles, playbackPositionMs) {
        subtitles.firstOrNull { playbackPositionMs in it.startMs until it.endMs }
    }
    val hasTranslatedSegments = remember(subtitles) {
        subtitles.any { it.translatedText.isNotBlank() }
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
                isPlaying = isPlaying,
                strings = strings,
                onToggleFullscreen = { isFullscreen = false },
                onToggleSubtitles = {
                    onSubtitleStyleChange(
                        preferences.subtitleStyle.copy(enabled = !preferences.subtitleStyle.enabled)
                    )
                },
                onSubtitleStyleChange = onSubtitleStyleChange,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Expandable & Pinch-Zoomable Video Surface + Long-Press Draggable Subtitle Overlay
            item {
                val playerBoxModifier = if (isExpandedPlayer) {
                    Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                }
                VideoSurfaceWithSubtitles(
                    exoPlayer = exoPlayer,
                    activeSegment = activeSegment,
                    subtitleStyle = preferences.subtitleStyle,
                    isFullscreen = false,
                    isPlaying = isPlaying,
                    strings = strings,
                    onToggleFullscreen = { isFullscreen = true },
                    onToggleSubtitles = {
                        onSubtitleStyleChange(
                            preferences.subtitleStyle.copy(enabled = !preferences.subtitleStyle.enabled)
                        )
                    },
                    onToggleExpandHeight = { isExpandedPlayer = !isExpandedPlayer },
                    isExpandedPlayer = isExpandedPlayer,
                    onSubtitleStyleChange = onSubtitleStyleChange,
                    modifier = playerBoxModifier.background(Color.Black)
                )
            }

            // 2. Video Title, Awake Badge & Live Processing Status Pill
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isPlaying) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Visibility,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = strings.screenAwakeBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    }

                    val isMissingWhisper = pipelineStatus.phase == EnginePhase.ERROR &&
                        pipelineStatus.message == "WHISPER_NOT_INSTALLED"

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (pipelineStatus.phase == EnginePhase.ERROR) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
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
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    if (exportState.isExporting) {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = exportState.statusDetail,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${(exportState.progress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { exportState.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }
                    }
                }
            }

            // 3. Language Pair, Quick Swap & Export Video / Live / Batch Controls
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = studioGlassBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.sourceLangLabel, style = MaterialTheme.typography.labelLarge)
                            if (preferences.sourceLanguage != SourceLanguage.AUTO) {
                                IconButton(
                                    onClick = onSwapLanguages,
                                    modifier = Modifier.testTag("swap_languages_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SwapHoriz,
                                        contentDescription = strings.swapLanguagesDesc,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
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

                        // Export Center Button (Dubbed MP4 / Burned Subtitled MP4 / Combined MP4 / SRT)
                        Button(
                            onClick = { showExportSheet = true },
                            enabled = !exportState.isExporting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_video_center_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.exportVideoBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Text(
                            text = strings.dragSubHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // 4. Dual Audio Mixer & Dubbing Voice Controls
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = studioGlassBorder(),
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

    if (showExportSheet) {
        val cleanTitle = video.title.substringBeforeLast('.').ifBlank { "osama_video" }
        ExportVideoSheet(
            hasSubtitles = hasTranslatedSegments,
            strings = strings,
            onExportMode = { mode ->
                showExportSheet = false
                if (!hasTranslatedSegments) {
                    Toast.makeText(context, strings.exportNoSubsMsg, Toast.LENGTH_LONG).show()
                } else {
                    pendingExportMode = mode
                    val suffix = when (mode) {
                        VideoExportMode.DUBBED_ONLY -> "dubbed"
                        VideoExportMode.SUBTITLED_BURNED -> "subtitled"
                        VideoExportMode.DUBBED_AND_SUBTITLED -> "dubbed_subtitled"
                    }
                    mp4ExportLauncher.launch("${cleanTitle}_${preferences.targetLanguage.code}_${suffix}.mp4")
                }
            },
            onExportSrt = {
                showExportSheet = false
                if (!hasTranslatedSegments) {
                    Toast.makeText(context, strings.exportNoSubsMsg, Toast.LENGTH_LONG).show()
                } else {
                    srtLauncher.launch("${cleanTitle}_${preferences.targetLanguage.code}.srt")
                }
            },
            onDismiss = { showExportSheet = false }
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
    isPlaying: Boolean,
    strings: UiStrings,
    onToggleFullscreen: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onSubtitleStyleChange: (SubtitleStyle) -> Unit,
    onToggleExpandHeight: (() -> Unit)? = null,
    isExpandedPlayer: Boolean = false,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    // Resize mode cycle: FIT -> FILL -> ZOOM(Crop)
    var resizeModeIndex by remember { mutableIntStateOf(0) }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val resizeMode = when (resizeModeIndex) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
    val resizeLabel = when (resizeModeIndex) {
        1 -> strings.zoomFillLabel
        2 -> strings.zoomCropLabel
        else -> strings.zoomFitLabel
    }

    BoxWithConstraints(modifier = modifier.clip(RoundedCornerShape(0.dp))) {
        val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(180f)
        var subHeightPx by remember { mutableIntStateOf(90) }
        var isDraggingSub by remember { mutableStateOf(false) }
        val baseFraction = remember(subtitleStyle.dragVerticalFraction, subtitleStyle.positionTop) {
            if (subtitleStyle.dragVerticalFraction in 0.04f..0.94f) {
                subtitleStyle.dragVerticalFraction
            } else if (subtitleStyle.positionTop) {
                0.10f
            } else {
                0.82f
            }
        }
        var liveDragFraction by remember(baseFraction) { mutableFloatStateOf(baseFraction) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (pinchScale > 1.05f) {
                                pinchScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                pinchScale = 1.85f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (pinchScale * zoom).coerceIn(1f, 3.0f)
                        pinchScale = nextScale
                        if (nextScale > 1.02f) {
                            val maxPanX = (size.width * (nextScale - 1f)) / 2f
                            val maxPanY = (size.height * (nextScale - 1f)) / 2f
                            panOffset = Offset(
                                x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                            )
                        } else {
                            panOffset = Offset.Zero
                        }
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    val inflated = android.view.LayoutInflater.from(ctx)
                        .inflate(com.example.R.layout.studio_player_view, null, false) as PlayerView
                    inflated.apply {
                        player = exoPlayer
                        useController = true
                        keepScreenOn = true
                        this.resizeMode = resizeMode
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
                    view.keepScreenOn = isPlaying
                    if (view.resizeMode != resizeMode) {
                        view.resizeMode = resizeMode
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pinchScale
                        scaleY = pinchScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            )
        }

        // Quick HUD controls: Reset Zoom, Fit/Fill/Crop, Expand Height, Subtitles, Fullscreen
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pinchScale > 1.05f) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .clickable {
                            pinchScale = 1f
                            panOffset = Offset.Zero
                        }
                        .testTag("reset_video_zoom_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = strings.resetZoomBtn, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text("${String.format("%.1fx", pinchScale)}", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.58f),
                modifier = Modifier
                    .clickable { resizeModeIndex = (resizeModeIndex + 1) % 3 }
                    .testTag("cycle_video_resize_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Filled.AspectRatio, contentDescription = resizeLabel, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(resizeLabel, color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }

            if (onToggleExpandHeight != null && !isFullscreen) {
                IconButton(
                    onClick = onToggleExpandHeight,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.58f))
                        .testTag("expand_player_height_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ZoomOutMap,
                        contentDescription = "Expand video view",
                        tint = if (isExpandedPlayer) MaterialTheme.colorScheme.primary else Color.White
                    )
                }
            }

            IconButton(
                onClick = onToggleSubtitles,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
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
                    .background(Color.Black.copy(alpha = 0.58f))
                    .testTag("toggle_fullscreen_button")
            ) {
                Icon(
                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    contentDescription = "Fullscreen",
                    tint = Color.White
                )
            }
        }

        // Long-Press Draggable Synchronized Subtitle Overlay
        if (subtitleStyle.enabled && activeSegment != null && activeSegment.translatedText.isNotBlank()) {
            val bgColor = Color(subtitleStyle.backgroundColorArgb).copy(alpha = subtitleStyle.backgroundAlpha)
            val txtColor = Color(subtitleStyle.textColorArgb)
            val maxLines = subtitleStyle.maxLines.coerceIn(1, 5)
            val widthFrac = subtitleStyle.maxWidthFraction.coerceIn(0.65f, 1.0f)
            val lineHeightSp = (subtitleStyle.fontSizeSp * subtitleStyle.lineSpacingMultiplier.coerceIn(1.0f, 1.6f)).sp
            val availableTravelPx = (containerHeightPx - subHeightPx - 16f).coerceAtLeast(0f)
            val extraOffsetPx = if (subtitleStyle.dragVerticalFraction < 0f) {
                with(density) { subtitleStyle.verticalOffsetDp.dp.toPx() }
            } else {
                0f
            }
            val yPx = ((availableTravelPx * liveDragFraction) - extraOffsetPx).coerceIn(8f, availableTravelPx.coerceAtLeast(8f))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, yPx.roundToInt()) }
                    .fillMaxWidth(widthFrac)
                    .padding(horizontal = 12.dp)
                    .onSizeChanged { subHeightPx = it.height }
                    .clip(RoundedCornerShape(12.dp))
                    .background(bgColor)
                    .then(
                        if (isDraggingSub) {
                            Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                        } else {
                            Modifier
                        }
                    )
                    .pointerInput(subtitleStyle, containerHeightPx) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                isDraggingSub = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                liveDragFraction = computeSubtitleDragFraction(
                                    currentFraction = liveDragFraction,
                                    positionTop = subtitleStyle.positionTop,
                                    dragDeltaY = dragAmount.y,
                                    containerHeightPx = containerHeightPx
                                )
                            },
                            onDragEnd = {
                                isDraggingSub = false
                                onSubtitleStyleChange(
                                    subtitleStyle.copy(
                                        dragVerticalFraction = liveDragFraction,
                                        positionTop = liveDragFraction < 0.35f,
                                        verticalOffsetDp = 0
                                    )
                                )
                            },
                            onDragCancel = { isDraggingSub = false }
                        )
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("studio_live_subtitle_overlay")
            ) {
                if (isDraggingSub) {
                    Icon(
                        imageVector = Icons.Filled.DragIndicator,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }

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
private fun ExportVideoSheet(
    hasSubtitles: Boolean,
    strings: UiStrings,
    onExportMode: (VideoExportMode) -> Unit,
    onExportSrt: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = strings.exportSheetTitle,
                style = MaterialTheme.typography.titleLarge
            )

            if (!hasSubtitles) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = strings.exportNoSubsMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            ExportOptionCard(
                icon = Icons.Filled.AutoAwesome,
                title = strings.exportDubbedSubtitledMp4,
                subtitle = strings.exportDubbedSubtitledDesc,
                accentColor = MaterialTheme.colorScheme.primary,
                onClick = { onExportMode(VideoExportMode.DUBBED_AND_SUBTITLED) },
                testTag = "export_dubbed_subtitled_mp4"
            )
            ExportOptionCard(
                icon = Icons.Filled.RecordVoiceOver,
                title = strings.exportDubbedMp4,
                subtitle = strings.exportDubbedDesc,
                accentColor = MaterialTheme.colorScheme.secondary,
                onClick = { onExportMode(VideoExportMode.DUBBED_ONLY) },
                testTag = "export_dubbed_mp4"
            )
            ExportOptionCard(
                icon = Icons.Filled.Movie,
                title = strings.exportSubtitledMp4,
                subtitle = strings.exportSubtitledDesc,
                accentColor = MaterialTheme.colorScheme.tertiary,
                onClick = { onExportMode(VideoExportMode.SUBTITLED_BURNED) },
                testTag = "export_subtitled_mp4"
            )
            OutlinedButton(
                onClick = onExportSrt,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_srt_button")
            ) {
                Icon(Icons.Filled.Subtitles, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(strings.exportSrtOnly)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ExportOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = accentColor.copy(alpha = 0.18f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accentColor)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
        Text(strings.subPresetsTitle, style = MaterialTheme.typography.titleSmall)
        SubtitlePresetChips(
            style = style,
            strings = strings,
            onStyleChange = onStyleChange
        )

        if (style.dragVerticalFraction >= 0f) {
            TextButton(
                onClick = { onStyleChange(style.copy(dragVerticalFraction = -1f, verticalOffsetDp = 0, positionTop = false)) },
                modifier = Modifier.testTag("reset_subtitle_position_btn")
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.resetSubPosBtn)
            }
        }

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
            onValueChange = {
                onStyleChange(
                    style.copy(
                        verticalOffsetDp = it.toInt().coerceIn(-40, 90),
                        dragVerticalFraction = -1f
                    )
                )
            },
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
                onCheckedChange = {
                    onStyleChange(style.copy(positionTop = it, dragVerticalFraction = -1f))
                }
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
