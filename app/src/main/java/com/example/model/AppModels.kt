package com.example.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.serialization.Serializable

@Serializable
data class SubtitleStyle(
    val fontSizeSp: Float = 18f,
    val textColorArgb: Int = Color.White.toArgb(),
    val backgroundColorArgb: Int = Color.Black.toArgb(),
    val backgroundAlpha: Float = 0.72f,
    val positionTop: Boolean = false,
    val showBilingual: Boolean = true,
    val boldShadow: Boolean = true,
    val enabled: Boolean = true,
    val maxLines: Int = 3,
    val lineSpacingMultiplier: Float = 1.2f,
    val maxWidthFraction: Float = 0.92f,
    val verticalOffsetDp: Int = 0,
    val dragVerticalFraction: Float = -1f
)

enum class VideoExportMode {
    DUBBED_ONLY,
    SUBTITLED_BURNED,
    DUBBED_AND_SUBTITLED
}

data class VideoExportState(
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val statusDetail: String = "",
    val error: String? = null,
    val completedMode: VideoExportMode? = null
)

enum class EnginePhase {
    IDLE,
    EXTRACTING_AUDIO,
    TRANSCRIBING,
    TRANSLATING,
    SYNTHESIZING_DUB,
    READY,
    ERROR
}

data class PipelineStatus(
    val phase: EnginePhase = EnginePhase.IDLE,
    val detectedLanguage: TargetLanguage? = null,
    val activeSegmentText: String = "",
    val processedWindows: Int = 0,
    val totalWindows: Int = 0,
    val message: String = "",
    val isLiveMode: Boolean = true,
    val isBatchRunning: Boolean = false
)

data class AppPreferences(
    val uiLanguage: AppUiLanguage = AppUiLanguage.AR,
    val sourceLanguage: SourceLanguage = SourceLanguage.AUTO,
    val targetLanguage: TargetLanguage = TargetLanguage.ARABIC,
    val voiceGender: VoiceGender = VoiceGender.MALE,
    val autoSpeakerGender: Boolean = true,
    val noiseSuppressionEnabled: Boolean = true,
    val whisperTier: WhisperTier = WhisperTier.TINY,
    val originalVolume: Float = 0.85f,
    val dubbingVolume: Float = 1.0f,
    val dubbingEnabled: Boolean = true,
    val autoDucking: Boolean = true,
    val dubbingSpeed: Float = 1.05f,
    val rawUnfilteredMode: Boolean = true,
    val wifiOnlyDownloads: Boolean = false,
    val subtitleStyle: SubtitleStyle = SubtitleStyle()
)
