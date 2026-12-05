package com.example.engine

import android.util.Log
import com.example.data.local.SubtitleSegmentEntity
import com.example.data.local.VideoItemEntity
import com.example.data.local.VideoRepository
import com.example.model.AppPreferences
import com.example.model.EnginePhase
import com.example.model.PipelineStatus
import com.example.model.TargetLanguage
import com.example.model.VoiceGender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Collections

class RealTimeVideoPipeline(
    private val videoRepository: VideoRepository,
    private val audioExtractor: AudioExtractorEngine,
    private val whisperAsr: WhisperAsrEngine,
    private val translationEngine: OfflineTranslationEngine,
    private val dubbingEngine: OfflineDubbingEngine,
    private val scope: CoroutineScope
) {
    companion object {
        const val WINDOW_MS = 6000L
    }

    private val _status = MutableStateFlow(PipelineStatus())
    val status: StateFlow<PipelineStatus> = _status.asStateFlow()

    private val _isDucking = MutableStateFlow(false)
    val isDucking: StateFlow<Boolean> = _isDucking.asStateFlow()

    private val processedWindowKeys = Collections.synchronizedSet(HashSet<String>())
    private val windowTranscripts = Collections.synchronizedMap(HashMap<String, String>())
    private var liveJob: Job? = null
    private var batchJob: Job? = null
    private var dubJob: Job? = null
    private var lastSpokenWindowKey: String? = null
    private var lastFailedWindowKey: String? = null

    fun resetForVideo(videoId: Long, targetLangCode: String, existingSegments: List<SubtitleSegmentEntity>) {
        stopAll()
        processedWindowKeys.clear()
        windowTranscripts.clear()
        existingSegments.forEach { seg ->
            val key = windowKey(videoId, seg.startMs, targetLangCode)
            processedWindowKeys.add(key)
            if (seg.originalText.isNotBlank()) {
                windowTranscripts[key] = seg.originalText
            }
        }
        lastSpokenWindowKey = null
        lastFailedWindowKey = null
        _status.value = PipelineStatus(
            phase = EnginePhase.IDLE,
            processedWindows = existingSegments.size
        )
    }

    fun onPlaybackTick(
        video: VideoItemEntity,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        prefs: AppPreferences,
        segments: List<SubtitleSegmentEntity>
    ) {
        val currentSeg = segments.firstOrNull { positionMs in it.startMs until it.endMs }
        if (currentSeg != null && currentSeg.translatedText.isNotBlank()) {
            _status.update { it.copy(activeSegmentText = currentSeg.translatedText) }
            if (isPlaying && prefs.dubbingEnabled) {
                val segKey = windowKey(video.id, currentSeg.startMs, prefs.targetLanguage.code)
                if (segKey != lastSpokenWindowKey) {
                    lastSpokenWindowKey = segKey
                    val chosenGender = if (prefs.autoSpeakerGender && currentSeg.speakerGenderCode.isNotBlank()) {
                        VoiceGender.fromCode(currentSeg.speakerGenderCode)
                    } else {
                        prefs.voiceGender
                    }
                    triggerDubbing(
                        text = currentSeg.translatedText,
                        prefs = prefs,
                        speakerGender = chosenGender,
                        windowDurationMs = (currentSeg.endMs - currentSeg.startMs).coerceAtLeast(2000L)
                    )
                }
            }
        } else {
            _status.update { it.copy(activeSegmentText = "") }
        }

        if (!_status.value.isLiveMode || _status.value.isBatchRunning) return
        val currentWinKey = windowKey(video.id, alignWindowStart(positionMs), prefs.targetLanguage.code)
        if (!isPlaying && processedWindowKeys.contains(currentWinKey)) {
            return
        }
        if (lastFailedWindowKey == currentWinKey && _status.value.phase == EnginePhase.ERROR) {
            return
        }

        if (liveJob?.isActive != true) {
            liveJob = scope.launch(Dispatchers.Default) {
                runLookaheadFrom(video, positionMs, durationMs, prefs)
            }
        }
    }

    fun onUserSeek(
        video: VideoItemEntity,
        newPositionMs: Long,
        durationMs: Long,
        prefs: AppPreferences
    ) {
        lastSpokenWindowKey = null
        lastFailedWindowKey = null
        dubJob?.cancel()
        dubbingEngine.stopSpeaking()
        _isDucking.value = false

        if (_status.value.isLiveMode && !_status.value.isBatchRunning) {
            liveJob?.cancel()
            liveJob = scope.launch(Dispatchers.Default) {
                runLookaheadFrom(video, newPositionMs, durationMs, prefs)
            }
        }
    }

    fun toggleLiveMode(enabled: Boolean) {
        _status.update { it.copy(isLiveMode = enabled) }
        if (!enabled) {
            liveJob?.cancel()
        }
    }

    fun startFullVideoBatch(
        video: VideoItemEntity,
        durationMs: Long,
        prefs: AppPreferences
    ) {
        if (durationMs <= 0L) return
        batchJob?.cancel()
        liveJob?.cancel()

        val totalWindows = ((durationMs + WINDOW_MS - 1L) / WINDOW_MS).toInt().coerceAtLeast(1)
        _status.update {
            it.copy(
                isBatchRunning = true,
                totalWindows = totalWindows,
                processedWindows = 0,
                phase = EnginePhase.EXTRACTING_AUDIO
            )
        }

        batchJob = scope.launch(Dispatchers.Default) {
            try {
                for (w in 0 until totalWindows) {
                    if (!isActive) break
                    val startMs = w * WINDOW_MS
                    val endMs = (startMs + WINDOW_MS).coerceAtMost(durationMs)
                    processSingleWindow(video, startMs, endMs, prefs)
                    _status.update { it.copy(processedWindows = w + 1) }
                }
                _status.update { it.copy(isBatchRunning = false, phase = EnginePhase.READY) }
            } catch (ce: CancellationException) {
                _status.update { it.copy(isBatchRunning = false, phase = EnginePhase.IDLE) }
                throw ce
            } catch (e: Exception) {
                _status.update {
                    it.copy(
                        isBatchRunning = false,
                        phase = EnginePhase.ERROR,
                        message = e.message ?: "Batch error"
                    )
                }
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        _status.update { it.copy(isBatchRunning = false, phase = EnginePhase.IDLE) }
    }

    private suspend fun runLookaheadFrom(
        video: VideoItemEntity,
        positionMs: Long,
        durationMs: Long,
        prefs: AppPreferences
    ) {
        val baseStart = alignWindowStart(positionMs)
        // Process current window plus 2 upcoming windows (18s lookahead)
        for (offset in 0..2) {
            val startMs = baseStart + offset * WINDOW_MS
            if (durationMs > 0L && startMs >= durationMs) break
            val endMs = if (durationMs > 0L) (startMs + WINDOW_MS).coerceAtMost(durationMs) else startMs + WINDOW_MS
            val key = windowKey(video.id, startMs, prefs.targetLanguage.code)
            if (processedWindowKeys.contains(key)) continue
            processSingleWindow(video, startMs, endMs, prefs)
        }
    }

    private suspend fun processSingleWindow(
        video: VideoItemEntity,
        startMs: Long,
        endMs: Long,
        prefs: AppPreferences
    ) {
        val key = windowKey(video.id, startMs, prefs.targetLanguage.code)
        if (processedWindowKeys.contains(key)) return

        try {
            if (whisperAsr.resolveInstalledSpec(prefs.whisperTier) == null) {
                _status.update {
                    it.copy(
                        phase = EnginePhase.ERROR,
                        message = "WHISPER_NOT_INSTALLED"
                    )
                }
                return
            }

            _status.update { it.copy(phase = EnginePhase.EXTRACTING_AUDIO, message = "") }
            val chunk = audioExtractor.extractWindow16kMono(
                mediaUriString = video.uriString,
                startMs = startMs,
                durationMs = ((endMs - startMs) + 350L).coerceAtLeast(1000L),
                noiseSuppression = prefs.noiseSuppressionEnabled
            )

            if (chunk.extractionFailed) {
                lastFailedWindowKey = key
                _status.update {
                    it.copy(
                        phase = EnginePhase.ERROR,
                        message = "STREAM_AUDIO_FAILED"
                    )
                }
                return
            }

            if (chunk.isSilent) {
                processedWindowKeys.add(key)
                videoRepository.saveSegment(
                    SubtitleSegmentEntity(
                        videoId = video.id,
                        startMs = startMs,
                        endMs = endMs,
                        detectedLangCode = prefs.sourceLanguage.code,
                        originalText = "",
                        translatedText = "",
                        targetLangCode = prefs.targetLanguage.code
                    )
                )
                _status.update { it.copy(phase = EnginePhase.READY) }
                return
            }

            _status.update { it.copy(phase = EnginePhase.TRANSCRIBING) }
            val asr = whisperAsr.transcribe(
                samples = chunk.samples,
                sampleRate = chunk.sampleRate,
                preferredTier = prefs.whisperTier,
                sourceLanguage = prefs.sourceLanguage
            )

            if (asr.text.isBlank()) {
                processedWindowKeys.add(key)
                _status.update { it.copy(phase = EnginePhase.READY) }
                return
            }

            val prevKey = if (startMs >= WINDOW_MS) {
                windowKey(video.id, startMs - WINDOW_MS, prefs.targetLanguage.code)
            } else null
            val prevText = prevKey?.let { windowTranscripts[it] }.orEmpty()
            val cleanedOriginal = if (prevText.isNotBlank()) {
                WhisperAsrEngine.trimOverlapWithPrevious(prevText, asr.text)
            } else {
                asr.text
            }

            if (cleanedOriginal.isBlank()) {
                processedWindowKeys.add(key)
                _status.update { it.copy(phase = EnginePhase.READY) }
                return
            }

            _status.update { it.copy(phase = EnginePhase.TRANSLATING) }
            val detectedLang: TargetLanguage = prefs.sourceLanguage.toTargetLanguageOrNull()
                ?: translationEngine.detectLanguage(cleanedOriginal, asr.detectedLanguage)

            val translated = translationEngine.translate(
                text = cleanedOriginal,
                sourceLang = detectedLang,
                targetLang = prefs.targetLanguage,
                rawUnfilteredMode = prefs.rawUnfilteredMode,
                wifiOnly = prefs.wifiOnlyDownloads
            )

            val segment = SubtitleSegmentEntity(
                videoId = video.id,
                startMs = startMs,
                endMs = endMs,
                detectedLangCode = detectedLang.code,
                originalText = cleanedOriginal,
                translatedText = translated,
                targetLangCode = prefs.targetLanguage.code,
                speakerGenderCode = chunk.detectedGender?.code ?: ""
            )
            videoRepository.saveSegment(segment)
            windowTranscripts[key] = asr.text
            processedWindowKeys.add(key)

            _status.update {
                it.copy(
                    phase = EnginePhase.READY,
                    detectedLanguage = detectedLang,
                    processedWindows = it.processedWindows + 1
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("RealTimeVideoPipeline", "Window $startMs ms failed", e)
            _status.update {
                it.copy(
                    phase = EnginePhase.ERROR,
                    message = e.message ?: "Processing error"
                )
            }
        }
    }

    private fun triggerDubbing(
        text: String,
        prefs: AppPreferences,
        speakerGender: VoiceGender,
        windowDurationMs: Long
    ) {
        dubJob?.cancel()
        dubJob = scope.launch(Dispatchers.Default) {
            _status.update { it.copy(phase = EnginePhase.SYNTHESIZING_DUB) }
            dubbingEngine.speakDubbed(
                text = text,
                targetLanguage = prefs.targetLanguage,
                voiceGender = speakerGender,
                volume = prefs.dubbingVolume,
                speed = prefs.dubbingSpeed,
                onDuckingChanged = { duck -> _isDucking.value = duck },
                maxWindowMs = windowDurationMs
            )
            _status.update {
                if (it.phase == EnginePhase.SYNTHESIZING_DUB) it.copy(phase = EnginePhase.READY) else it
            }
        }
    }

    fun stopAll() {
        liveJob?.cancel()
        batchJob?.cancel()
        dubJob?.cancel()
        dubbingEngine.stopSpeaking()
        _isDucking.value = false
    }

    private fun alignWindowStart(posMs: Long): Long =
        (posMs.coerceAtLeast(0L) / WINDOW_MS) * WINDOW_MS

    private fun windowKey(videoId: Long, startMs: Long, targetLang: String): String =
        "${videoId}_${startMs}_${targetLang}"
}
